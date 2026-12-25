package net.minecraftforge.lessiertranscen;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Repairs dead pure-load operands left by a deleted cancellation callback, not its effects. */
public final class TranscenFrameRepair
{
    private static final Map<ClassLoader,Map<String,String[]>> TRANSCEN_TYPES=Collections.synchronizedMap(new IdentityHashMap<>());
    private static boolean transcenIndexed;
    private static final ThreadLocal<Map<Class<?>,byte[][]>> TRANSCEN_CAPTURE=new ThreadLocal<>();
    private static final ThreadLocal<Class<?>> TRANSCEN_CURRENT=new ThreadLocal<>();
    private static final ThreadLocal<Boolean> FORCE_RECOMPUTE_FRAMES=new ThreadLocal<>();
    static final boolean isForceRecomputeFrames()
    {return Boolean.TRUE.equals(FORCE_RECOMPUTE_FRAMES.get());}
    private static final ThreadLocal<List<Class<?>>> TRANSCEN_SCOPES=ThreadLocal.withInitial(new java.util.function.Supplier<List<Class<?>>>()
    {
        @Override
        public final List<Class<?>> get()
        {return new ArrayList<>();}
    });
    private TranscenFrameRepair()
    {}
    /** Metadata-only frame writer shared by narrowly scoped constructor rewrites. */
    static final ClassWriter transcenFrameWriter(ClassReader reader,ClassLoader loader)
    {return new TranscenWriter(reader,loader);}
    static final void transcenWarm()
    {new Analyzer<>(new BasicVerifier());ClassReader reader=new ClassReader(transcenOwnBytes());ClassNode own=new ClassNode();reader.accept(own,ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);new TranscenVerifier(own,new TranscenWriter(reader,TranscenFrameRepair.class.getClassLoader()));}
    private static final byte[] transcenOwnBytes()
    {
        byte[] direct=boot_Boot2.readCleanOwnClassBytes("net/minecraftforge/lessiertranscen/TranscenFrameRepair");
        if(direct!=null&&direct.length>=16)return direct;
        try(InputStream input=TranscenFrameRepair.class.getResourceAsStream("TranscenFrameRepair.class"))
        {return input.readAllBytes();}catch(IOException failure)
        {throw new IllegalStateException(failure);}
    }
    private static final synchronized void transcenPrepare()
    {
        if(transcenIndexed)return;
        Class<?>[] loaded=TranscenNative.loadedClasses();if(loaded==null)throw new IllegalStateException("Cannot index loaded verification hierarchy");
        for(Class<?> type:loaded)
        {
            if(type.isArray()||type.isPrimitive())continue;
            Class<?> parent=type.getSuperclass();Class<?>[] interfaces=type.getInterfaces();String[] shape=new String[interfaces.length+2];
            shape[0]=parent==null?null:Type.getInternalName(parent);shape[1]=type.isInterface()?"I":"C";
            for(int i=0;i<interfaces.length;i++)shape[i+2]=Type.getInternalName(interfaces[i]);
            transcenMap(type.getClassLoader()).put(Type.getInternalName(type),shape);
        }
        transcenIndexed=true;
    }
    static final boolean transcenSingle(Class<?> type)
    {
        transcenPrepare();TRANSCEN_CAPTURE.set(new LinkedHashMap<>());
        try
        {
            boolean ok=TranscenNative.retransform(type);
            if(!ok)
            {
                String fail=TranscenNative.retransformFailure();
                if(fail!=null&&(fail.contains("jvmtiError=62")||fail.contains("jvmtiError=60")||fail.contains("jvmtiError=113")))
                {
                    // Layer 2: discard corrupted StackMapTables from upstream/downstream transformers and recompute cleanly.
                    FORCE_RECOMPUTE_FRAMES.set(Boolean.TRUE);
                    try
                    {
                        ok=TranscenNative.retransform(type);
                    }finally
                    {
                        FORCE_RECOMPUTE_FRAMES.remove();
                    }
                    // Layer 3: if instruction stream itself was corrupted before we saw it, rebuild from clean resource via RedefineClasses.
                    if(!ok)
                    {
                        FORCE_RECOMPUTE_FRAMES.set(Boolean.TRUE);
                        try
                        {
                            ok=TranscenPatch.tryRedefineFromCleanResource(type);
                        }finally
                        {
                            FORCE_RECOMPUTE_FRAMES.remove();
                        }
                    }
                }
            }
            if(!ok)transcenDump();
            return ok;
        }finally
        {transcenClearCapture();}
    }
    static final boolean transcenBatch(Class<?>[] types)
    {
        transcenPrepare();TRANSCEN_CAPTURE.set(new LinkedHashMap<>());
        try
        {boolean ok=TranscenNative.retransformBatch(types);if(!ok)transcenDump();return ok;}finally
        {transcenClearCapture();}
    }
    static final boolean transcenBatchQuiet(Class<?>[] types)
    {
        transcenPrepare();
        return TranscenNative.retransformBatch(types);
    }
    static final void transcenCaptureInput(ClassLoader loader,Class<?> type,byte[] bytes)
    {
        if(type!=null&&!type.isArray()&&!type.isPrimitive())
        {
            Class<?> parent=type.getSuperclass();Class<?>[] interfaces=type.getInterfaces();String[] shape=new String[interfaces.length+2];
            shape[0]=parent==null?null:Type.getInternalName(parent);shape[1]=type.isInterface()?"I":"C";
            for(int i=0;i<interfaces.length;i++)shape[i+2]=Type.getInternalName(interfaces[i]);
            Map<String,String[]> map=transcenMap(type.getClassLoader());
            map.put(Type.getInternalName(type),shape);
            if(bytes!=null&&bytes.length>=8)
            {
                try
                {map.put(new ClassReader(bytes).getClassName(),shape);}catch(Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenFrameRepair.java:114", ignored); }
            }
        }
        Map<Class<?>,byte[][]> images=TRANSCEN_CAPTURE.get();if(images==null)return;
        TRANSCEN_SCOPES.get().add(TRANSCEN_CURRENT.get());TRANSCEN_CURRENT.remove();
        if(type!=null)
        {TRANSCEN_CURRENT.set(type);images.put(type,new byte[][]{bytes,null,null});}
    }
    static final void transcenCaptureOutput(byte[] bytes)
    {
        if(TRANSCEN_CAPTURE.get()==null)return;transcenCaptureStage(2,bytes);
        List<Class<?>> scopes=TRANSCEN_SCOPES.get();Class<?> previous=scopes.remove(scopes.size()-1);if(previous==null)TRANSCEN_CURRENT.remove();else TRANSCEN_CURRENT.set(previous);
    }
    private static final void transcenCaptureStage(int stage,byte[] bytes)
    {
        Map<Class<?>,byte[][]> images=TRANSCEN_CAPTURE.get();Class<?> type=TRANSCEN_CURRENT.get();if(images!=null&&type!=null)images.get(type)[stage]=bytes;
    }
    private static final void transcenClearCapture()
    {TRANSCEN_CAPTURE.remove();TRANSCEN_CURRENT.remove();TRANSCEN_SCOPES.remove();}
    private static final void transcenDump()
    {
        try
        {
            java.nio.file.Path game=net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get();if(game==null)game=java.nio.file.Path.of(System.getProperty("user.dir"));
            java.nio.file.Path root=game.resolve("logs").resolve("lessiertranscen-failed-classes").resolve("failure-"+System.nanoTime());java.nio.file.Files.createDirectories(root);
            java.nio.file.Files.writeString(root.resolve("failure.txt"),TranscenNative.retransformFailure()+"\nthread="+Thread.currentThread().getName()+"\n");
            String[] names={"00-vm-input.class","05-repaired-input.class","99-submitted-output.class"};
            for(Map.Entry<Class<?>,byte[][]> entry:TRANSCEN_CAPTURE.get().entrySet())
            {
                java.nio.file.Path folder=root.resolve(Type.getInternalName(entry.getKey())+"-"+Integer.toHexString(System.identityHashCode(entry.getKey().getClassLoader())));java.nio.file.Files.createDirectories(folder);
                for(int i=0;i<names.length;i++)if(entry.getValue()[i]!=null)java.nio.file.Files.write(folder.resolve(names[i]),entry.getValue()[i]);
            }
            
        }catch(IOException|RuntimeException failure)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenFrameRepair.java:148", failure); }
    }
    static final byte[] transcenNormalize(ClassLoader loader,Class<?> type,byte[] bytes)
    {
        byte[] result=transcenRepair(loader,TranscenRecords.transcenNormalize(loader,type,bytes));transcenCaptureStage(1,result);return result;
    }
    private static final byte[] transcenRepair(ClassLoader loader,byte[] bytes)
    {
        ClassReader reader=new ClassReader(bytes);
        if(!InterceptedWhitelist.isForeignResource(loader,reader.getClassName())||!AllReturnClass.transcenGameLoader(loader)||AllReturnClass.transcenVisualLibrary(reader.getClassName()))return bytes;
        ClassNode node=new ClassNode();reader.accept(node,ClassReader.SKIP_FRAMES);
        TranscenWriter hierarchy=new TranscenWriter(reader,loader);
        Map<String,MethodNode> repaired=new LinkedHashMap<>();int loads=0;
        for(MethodNode method:node.methods)
        {
            if((method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
            Set<AbstractInsnNode> orphaned=Collections.newSetFromMap(new IdentityHashMap<>());
            for(AbstractInsnNode ins:method.instructions.toArray())
            {
                if(!(ins instanceof MethodInsnNode))continue;
                MethodInsnNode call=(MethodInsnNode)ins;
                if(!call.desc.equals("()Z")||(call.getOpcode()!=Opcodes.INVOKEVIRTUAL&&call.getOpcode()!=Opcodes.INVOKEINTERFACE))continue;
                AbstractInsnNode branch=transcenNext(ins);
                if(!(branch instanceof JumpInsnNode))continue;
                JumpInsnNode jump=(JumpInsnNode)branch;
                if(jump.getOpcode()!=Opcodes.IFEQ||!transcenTerminalArm(method,jump))continue;
                AbstractInsnNode previous=ins.getPrevious();
                if(!(previous instanceof VarInsnNode))continue;
                VarInsnNode receiver=(VarInsnNode)previous;
                if(receiver.getOpcode()!=Opcodes.ALOAD)continue;
                for(AbstractInsnNode cursor=receiver.getPrevious();cursor instanceof VarInsnNode;cursor=cursor.getPrevious())
                {
                    VarInsnNode load=(VarInsnNode)cursor;
                    if(!transcenPureLoad(load.getOpcode()))break;
                    orphaned.add(cursor);
                }
            }
            if(orphaned.isEmpty())continue;
            try
            {new Analyzer<>(new TranscenVerifier(node,hierarchy)).analyze(node.name,method);continue;}
            catch(AnalyzerException invalid)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenFrameRepair.java:189", invalid); 
                for(AbstractInsnNode load:orphaned)method.instructions.remove(load);
                try
                {new Analyzer<>(new TranscenVerifier(node,hierarchy)).analyze(node.name,method);}
                catch(AnalyzerException remaining)
                {throw new IllegalStateException("Invalid callback operand flow cannot be safely repaired: "+node.name+"."+method.name+method.desc,remaining);}
                repaired.put(method.name+method.desc,method);loads+=orphaned.size();
            }
        }
        if(repaired.isEmpty())return bytes;
        ClassWriter writer=new TranscenWriter(reader,loader);
        reader.accept(new ClassVisitor(Opcodes.ASM9,writer)
        {
            @Override public final MethodVisitor visitMethod(int access,String name,String desc,String signature,String[] exceptions)
            {
                MethodVisitor sink=super.visitMethod(access,name,desc,signature,exceptions);MethodNode replacement=repaired.get(name+desc);
                if(replacement==null)return sink;
                replacement.accept(sink);return null;
            }
        },0);
        byte[] result=writer.toByteArray();
        
        return result;
    }
    private static final boolean transcenPureLoad(int op)
    {return op>=Opcodes.ILOAD&&op<=Opcodes.ALOAD;}
    private static final boolean transcenTerminalArm(MethodNode method,JumpInsnNode branch)
    {
        if(method.instructions.indexOf(branch.label)<=method.instructions.indexOf(branch))return false;
        Type type=Type.getReturnType(method.desc);int wanted=type.getSort()==Type.VOID?Opcodes.RETURN:type.getOpcode(Opcodes.IRETURN);
        boolean terminal=false;
        for(AbstractInsnNode p=branch.getNext();p!=branch.label;p=p.getNext())
        {
            if(p==null)return false;if(p.getOpcode()<0)continue;
            if(terminal||p instanceof JumpInsnNode||p instanceof TableSwitchInsnNode||p instanceof LookupSwitchInsnNode)return false;
            if(p.getOpcode()>=Opcodes.IRETURN&&p.getOpcode()<=Opcodes.RETURN)
            {if(p.getOpcode()!=wanted)return false;terminal=true;}
        }
        return terminal;
    }
    private static final AbstractInsnNode transcenNext(AbstractInsnNode node)
    {do
    {node=node.getNext();}while(node!=null&&node.getOpcode()<0);return node;}
    private static final Map<String,String[]> transcenMap(ClassLoader loader)
    {
        synchronized(TRANSCEN_TYPES)
        {
            Map<String,String[]> existing=TRANSCEN_TYPES.get(loader);
            if(existing==null)
            {
                existing=new ConcurrentHashMap<>();
                TRANSCEN_TYPES.put(loader,existing);
            }
            return existing;
        }
    }
    private static final List<Type> transcenInterfaceTypes(List<String> interfaces)
    {
        List<Type> types=new ArrayList<>(interfaces.size());
        for(String iface:interfaces)types.add(Type.getObjectType(iface));
        return types;
    }
    private static final class TranscenVerifier extends SimpleVerifier
    {
        private final TranscenWriter hierarchy;
        TranscenVerifier(ClassNode node,TranscenWriter hierarchy)
        {
            super(Opcodes.ASM9,Type.getObjectType(node.name),node.superName==null?null:Type.getObjectType(node.superName),transcenInterfaceTypes(node.interfaces),(node.access&Opcodes.ACC_INTERFACE)!=0);this.hierarchy=hierarchy;
        }
        @Override protected final boolean isInterface(Type type)
        {return type.getSort()==Type.OBJECT&&!type.equals(BasicInterpreter.NULL_TYPE)&&TranscenWriter.shape(hierarchy, type.getInternalName())[1].equals("I");}
        @Override protected final Type getSuperClass(Type type)
        {
            if(type.getSort()==Type.ARRAY)return Type.getType(Object.class);
            if(type.getSort()!=Type.OBJECT||type.equals(BasicInterpreter.NULL_TYPE))return null;
            String parent=TranscenWriter.shape(hierarchy, type.getInternalName())[0];return parent==null?null:Type.getObjectType(parent);
        }
        @Override protected final boolean isAssignableFrom(Type target,Type source)
        {
            if(target.equals(source))return true;
            boolean reference=target.getSort()==Type.OBJECT||target.getSort()==Type.ARRAY;
            if(source.equals(BasicInterpreter.NULL_TYPE))return reference;
            if(!reference||target.equals(BasicInterpreter.NULL_TYPE)||source.getSort()!=Type.OBJECT&&source.getSort()!=Type.ARRAY)return false;
            return TranscenWriter.assignable(hierarchy, target.getInternalName(),source.getInternalName());
        }
        @Override protected final Class<?> getClass(Type type)
        {throw new IllegalStateException("Reflective verifier lookup is not permitted inside class transformation: "+type);}
    }
    /** The writer resolves metadata, never Class.forName/initialization inside the class-load callback. */
    private static final class TranscenWriter extends ClassWriter
    {
        private final ClassLoader loader;
        TranscenWriter(ClassReader reader,ClassLoader loader)
        {super(reader,ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);this.loader=loader;}
        private static final String[] shape(TranscenWriter self, String name)
        {
            for(ClassLoader current=self.loader;;current=current==null?null:current.getParent())
            {
                String[] shape=transcenMap(current).get(name);if(shape!=null)return shape;if(current==null)break;
            }
            byte[] cleanBytes = name.startsWith("net/minecraftforge/lessiertranscen/")
                    ? boot_Boot2.readCleanOwnClassBytes(name)
                    : InterceptedWhitelist.readCleanWhitelistedBytes(null, name);
            if (cleanBytes != null && cleanBytes.length >= 16)
            {
                ClassReader r=new ClassReader(cleanBytes);String[] interfaces=r.getInterfaces(),shape=new String[interfaces.length+2];shape[0]=r.getSuperName();shape[1]=(r.getAccess()&Opcodes.ACC_INTERFACE)!=0?"I":"C";System.arraycopy(interfaces,0,shape,2,interfaces.length);transcenMap(self.loader).put(name,shape);return shape;
            }
            try(InputStream input=self.loader==null?ClassLoader.getSystemResourceAsStream(name+".class"):self.loader.getResourceAsStream(name+".class"))
            {
                if(input==null)throw new IllegalStateException("Missing verification hierarchy metadata: "+name);
                ClassReader r=new ClassReader(input);String[] interfaces=r.getInterfaces(),shape=new String[interfaces.length+2];shape[0]=r.getSuperName();shape[1]=(r.getAccess()&Opcodes.ACC_INTERFACE)!=0?"I":"C";System.arraycopy(interfaces,0,shape,2,interfaces.length);transcenMap(self.loader).put(name,shape);return shape;
            }catch(IOException failure)
            {throw new IllegalStateException("Cannot read verification hierarchy: "+name,failure);}
        }
        private static final boolean reference(String desc)
        {return desc.startsWith("L")||desc.startsWith("[");}
        private static final String component(String array)
        {String c=array.substring(1);return c.startsWith("L")?c.substring(1,c.length()-1):c;}
        private static final boolean assignable(TranscenWriter self, String target,String source)
        {
            java.util.Objects.requireNonNull(self);
            if(target.equals(source)||target.equals("java/lang/Object"))return true;
            if(source.startsWith("["))
            {
                if(target.equals("java/lang/Cloneable")||target.equals("java/io/Serializable"))return true;
                if(!target.startsWith("["))return false;
                String a=target.substring(1),b=source.substring(1);return reference(a)&&reference(b)&&assignable(self, component(target),component(source));
            }
            if(target.startsWith("["))return false;
            Set<String> seen=new HashSet<>();Deque<String> todo=new ArrayDeque<>();todo.add(source);
            while(!todo.isEmpty())
            {String type=todo.remove();if(!seen.add(type))continue;if(type.equals(target))return true;String[] shape=shape(self, type);if(shape[0]!=null)todo.add(shape[0]);for(int i=2;i<shape.length;i++)todo.add(shape[i]);}return false;
        }
        @Override protected final String getCommonSuperClass(String a,String b)
        {
            if(assignable(this, a,b))return a;if(assignable(this, b,a))return b;
            if(a.startsWith("[")&&b.startsWith("[")&&reference(a.substring(1))&&reference(b.substring(1)))
            {String common=getCommonSuperClass(component(a),component(b));return "["+(common.startsWith("[")?common:"L"+common+";");}
            if(a.startsWith("[")||b.startsWith("[")||shape(this, a)[1].equals("I")||shape(this, b)[1].equals("I"))return "java/lang/Object";
            do
            {a=shape(this, a)[0];}while(a!=null&&!assignable(this, a,b));return a==null?"java/lang/Object":a;
        }
    }
}
