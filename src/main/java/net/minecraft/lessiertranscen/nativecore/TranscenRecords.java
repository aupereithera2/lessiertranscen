package net.minecraft.lessiertranscen.nativecore;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.fml.loading.FMLPaths;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.RecordComponentNode;

/** Repairs Record metadata only; the incoming methods and their constant-pool indices survive. */
public final class TranscenRecords {
    private record TranscenKey(ClassLoader loader,String name) {}
    private record TranscenImage(List<RecordComponentNode> components,String origin) {}
    private record TranscenSlice(int start,int end) {}
    private static final Map<TranscenKey,TranscenImage> TRANSCEN_IMAGES=new ConcurrentHashMap<>();
    private static final ThreadLocal<TranscenProbe> TRANSCEN_PROBE=new ThreadLocal<>();
    private static final class TranscenProbe{final Class<?> type;byte[] bytes;TranscenProbe(Class<?> type){this.type=type;}}
    private TranscenRecords() {}

    /** Called outside the native callback, so resolving component types cannot bypass load guards. */
    public static final void transcenPrepare(Class<?> type) {
        if(!type.isRecord())return;
        String name=type.getName().replace('.','/');
        var key=new TranscenKey(type.getClassLoader(),name);
        var image=TRANSCEN_IMAGES.get(key);
        if(image==null) {
            try(var stream=type.getResourceAsStream("/"+name+".class")) {
                if(stream!=null)image=transcenRead(new ClassReader(stream.readAllBytes()),"verified class resource");
                else{
                    var probe=new TranscenProbe(type);TRANSCEN_PROBE.set(probe);
                    try{if(!TranscenNative.retransform(type)||probe.bytes==null)throw new IllegalStateException("Record metadata capture failed: "+name+" "+TranscenNative.retransformFailure());}
                    finally{TRANSCEN_PROBE.remove();}
                    var reader=new ClassReader(probe.bytes);var slice=transcenRecordSlice(probe.bytes,reader);
                    if(slice==null)throw new IllegalStateException("Captured Record lacks component metadata: "+name);
                    transcenValidateRecord(probe.bytes,reader,slice);image=transcenRead(reader,"verified VM retransformation capture");
                }
            }catch(IOException failure) {
                throw new IllegalStateException("Cannot read Record metadata: "+name,failure);
            }
        }
        var actual=type.getRecordComponents();
        if(actual==null||actual.length!=image.components.size())
            throw new IllegalStateException("Loaded Record/resource component count differs: "+name);
        for(int i=0;i<actual.length;i++) {
            var component=actual[i];var saved=image.components.get(i);
            if(!component.getName().equals(saved.name)||!Type.getDescriptor(component.getType()).equals(saved.descriptor)
                    ||!Objects.equals(component.getGenericSignature(),saved.signature))
                throw new IllegalStateException("Loaded Record/resource component differs: "+name+" index="+i);
        }
        TRANSCEN_IMAGES.putIfAbsent(key,image);
        TranscenDefense.transcenDetail("RECORD_METADATA_READY","name="+name+" components="+actual.length+" origin="+image.origin);
    }
    /** Metadata-only probe; the normal mandatory rewrite still follows preparation. */
    static final boolean transcenCapture(Class<?> type,byte[] bytes){var probe=TRANSCEN_PROBE.get();if(probe==null||probe.type!=type)return false;probe.bytes=bytes.clone();return true;}

    static final byte[] transcenNormalize(ClassLoader loader,Class<?> type,byte[] incoming) {
        if(type!=null&&!type.isRecord())return incoming;
        return transcenNormalize(loader,type,incoming,new ClassReader(incoming));
    }

    static final byte[] transcenNormalize(ClassLoader loader,Class<?> type,byte[] incoming,ClassReader reader) {
        if(!"java/lang/Record".equals(reader.getSuperName()))return incoming;
        String name=reader.getClassName();var key=new TranscenKey(loader,name);
        var slice=transcenRecordSlice(incoming,reader);
        if(slice==null) {
            if(type!=null&&type.isRecord())throw new IllegalStateException("Loaded Record lost its Record attribute: "+name);
            return incoming;
        }
        var saved=TRANSCEN_IMAGES.get(key);
        RuntimeException malformed;
        try {
            transcenValidateRecord(incoming,reader,slice);
            var current=transcenRead(reader,"intact class-load input");
            if(saved==null||transcenSameShape(saved,current)) {
                TRANSCEN_IMAGES.put(key,current);
                return incoming;
            }
            malformed=new IllegalArgumentException("Record component shape differs from the saved loaded shape");
        }catch(IndexOutOfBoundsException|IllegalArgumentException failure) {
            malformed=failure;
        }
        // Never substitute the resource's methods: only its verified component metadata is used.
        if(saved==null) {
            transcenDump(name,"incoming",incoming);
            throw new IllegalStateException("No intact metadata snapshot for malformed Record "+name,malformed);
        }
        for(var component:saved.components)if(component.attrs!=null&&!component.attrs.isEmpty()) {
            transcenDump(name,"incoming",incoming);
            throw new IllegalStateException("Cannot safely remap unknown Record component attributes: "+name+" component="+component.name,malformed);
        }
        byte[] repaired=transcenRebuild(incoming,reader,slice,saved);
        var checked=transcenRead(new ClassReader(repaired),"normalized Record input");
        if(!transcenSameShape(saved,checked))throw new IllegalStateException("Record normalization changed component shape: "+name);
        transcenDump(name,"incoming",incoming);transcenDump(name,"normalized",repaired);
        TranscenDefense.transcenEvent("RECORD_REPAIRED","name="+name+" components="+saved.components.size()
                +" origin="+saved.origin+" inputBytes="+incoming.length+" outputBytes="+repaired.length
                +" incomingMethodsPreserved=true cause="+malformed);
        return repaired;
    }

    private static final TranscenImage transcenRead(ClassReader reader,String origin) {
        var components=new ArrayList<RecordComponentNode>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public final RecordComponentVisitor visitRecordComponent(String name,String descriptor,String signature) {
                if(name==null||descriptor==null)throw new IllegalArgumentException("Invalid Record component name/descriptor");
                int sort=Type.getType(descriptor).getSort();
                if(sort==Type.VOID||sort==Type.METHOD)throw new IllegalArgumentException("Invalid Record component descriptor: "+descriptor);
                var node=new RecordComponentNode(name,descriptor,signature);components.add(node);return node;
            }
        },ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        return new TranscenImage(List.copyOf(components),origin);
    }

    private static final boolean transcenSameShape(TranscenImage first,TranscenImage second) {
        if(first.components.size()!=second.components.size())return false;
        for(int i=0;i<first.components.size();i++) {
            var a=first.components.get(i);var b=second.components.get(i);
            if(!Objects.equals(a.name,b.name)||!Objects.equals(a.descriptor,b.descriptor)||!Objects.equals(a.signature,b.signature))return false;
        }
        return true;
    }

    private static final byte[] transcenRebuild(byte[] incoming,ClassReader reader,TranscenSlice oldRecord,TranscenImage image) {
        // Seeding with the incoming reader keeps every existing constant-pool entry at its index.
        // ASM then interns the source metadata strings/annotation constants into that same pool.
        var metadata=new ClassWriter(reader,0);
        metadata.visit(reader.readInt(4),reader.getAccess()|Opcodes.ACC_RECORD,reader.getClassName(),null,reader.getSuperName(),reader.getInterfaces());
        for(var component:image.components)component.accept(metadata);
        metadata.visitEnd();byte[] carrier=metadata.toByteArray();var carrierReader=new ClassReader(carrier);
        var newRecord=transcenRecordSlice(carrier,carrierReader);
        if(newRecord==null||carrierReader.header<reader.header||!Arrays.equals(incoming,10,reader.header,carrier,10,reader.header))
            throw new IllegalStateException("Record metadata writer did not preserve the incoming constant pool");
        var output=new ByteArrayOutputStream();
        output.write(incoming,0,8); // original magic and version
        output.write(carrier,8,carrierReader.header-8); // original pool plus appended metadata constants
        output.write(incoming,reader.header,oldRecord.start-reader.header);
        output.write(carrier,newRecord.start,newRecord.end-newRecord.start);
        output.write(incoming,oldRecord.end,incoming.length-oldRecord.end);
        byte[] repaired=output.toByteArray();var repairedReader=new ClassReader(repaired);
        var repairedRecord=transcenRecordSlice(repaired,repairedReader);
        if(repairedRecord==null
                ||!Arrays.equals(incoming,reader.header,oldRecord.start,repaired,repairedReader.header,repairedRecord.start)
                ||!Arrays.equals(incoming,oldRecord.end,incoming.length,repaired,repairedRecord.end,repaired.length))
            throw new IllegalStateException("Record repair altered bytes outside the Record attribute/constant pool");
        return repaired;
    }

    /** Locates the class attribute without parsing possibly malformed component attributes. */
    private static final TranscenSlice transcenRecordSlice(byte[] bytes,ClassReader reader) {
        int offset=transcenAdvance(bytes,reader.header,6);
        int interfaces=transcenU2(bytes,offset);offset=transcenAdvance(bytes,offset,2+interfaces*2);
        offset=transcenSkipMembers(bytes,offset);offset=transcenSkipMembers(bytes,offset);
        int count=transcenU2(bytes,offset);offset=transcenAdvance(bytes,offset,2);
        char[] chars=new char[reader.getMaxStringLength()];TranscenSlice found=null;
        for(int i=0;i<count;i++) {
            transcenAdvance(bytes,offset,6);String name=reader.readUTF8(offset,chars);
            int end=transcenAdvance(bytes,offset+6,transcenLength(bytes,offset+2));
            if("Record".equals(name)) {
                if(found!=null)throw new IllegalArgumentException("Duplicate Record attribute");
                found=new TranscenSlice(offset,end);
            }
            offset=end;
        }
        if(offset!=bytes.length)throw new IllegalArgumentException("Class attributes do not consume the input byte array");
        return found;
    }
    private static final int transcenSkipMembers(byte[] bytes,int offset) {
        int count=transcenU2(bytes,offset);offset=transcenAdvance(bytes,offset,2);
        for(int i=0;i<count;i++) {
            transcenAdvance(bytes,offset,8);int attributes=transcenU2(bytes,offset+6);offset+=8;
            for(int a=0;a<attributes;a++) {
                transcenAdvance(bytes,offset,6);offset=transcenAdvance(bytes,offset+6,transcenLength(bytes,offset+2));
            }
        }
        return offset;
    }
    private static final void transcenValidateRecord(byte[] bytes,ClassReader reader,TranscenSlice record) {
        int offset=record.start+6;int count=transcenU2(bytes,offset);offset+=2;
        char[] chars=new char[reader.getMaxStringLength()];
        for(int i=0;i<count;i++) {
            if((long)offset+6>record.end)throw new IllegalArgumentException("Truncated Record component header");
            if(reader.readUTF8(offset,chars)==null||reader.readUTF8(offset+2,chars)==null)
                throw new IllegalArgumentException("Invalid Record component constant-pool reference");
            int attributes=transcenU2(bytes,offset+4);offset+=6;
            for(int a=0;a<attributes;a++) {
                if((long)offset+6>record.end)throw new IllegalArgumentException("Truncated Record component attribute header");
                if(reader.readUTF8(offset,chars)==null)throw new IllegalArgumentException("Invalid Record attribute name");
                int length=transcenLength(bytes,offset+2);
                if((long)offset+6+length>record.end)
                    throw new IllegalArgumentException("Record component attribute exceeds Record boundary: offset="+offset+" length="+length+" end="+record.end);
                offset+=6+length;
            }
        }
        if(offset!=record.end)throw new IllegalArgumentException("Record component lengths do not match the Record attribute length");
    }
    private static final int transcenU2(byte[] bytes,int offset) {
        transcenAdvance(bytes,offset,2);return (bytes[offset]&255)<<8|(bytes[offset+1]&255);
    }
    private static final int transcenLength(byte[] bytes,int offset) {
        transcenAdvance(bytes,offset,4);
        long length=((long)(bytes[offset]&255)<<24)|((long)(bytes[offset+1]&255)<<16)|((long)(bytes[offset+2]&255)<<8)|(bytes[offset+3]&255);
        if(length>Integer.MAX_VALUE)throw new IllegalArgumentException("Class attribute length exceeds the input range");
        return (int)length;
    }
    private static final int transcenAdvance(byte[] bytes,int offset,int length) {
        if(offset<0||length<0||(long)offset+length>bytes.length)throw new IllegalArgumentException("Class structure exceeds input bounds: offset="+offset+" length="+length+" bytes="+bytes.length);
        return offset+length;
    }
    private static final void transcenDump(String name,String kind,byte[] bytes) {
        try {
            var folder=FMLPaths.GAMEDIR.get().resolve("logs/lessiertranscen-record-dumps");Files.createDirectories(folder);
            String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            String filename=name.replaceAll("[^A-Za-z0-9_$-]","_")+"-"+kind+"-"+hash+".class";
            var file=folder.resolve(filename);if(!Files.exists(file))Files.write(file,bytes);
            TranscenDefense.transcenDetail("RECORD_DUMP",file.toAbsolutePath().toString());
        }catch(IOException|NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Cannot save Record compatibility diagnostics for "+name,failure);
        }
    }
}
