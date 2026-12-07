package net.minecraft.lessiertranscen.nativecore;

import java.util.*;
import net.minecraft.world.entity.Entity;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Keeps vanilla initial writes in their constructor; never treats a null world as a global exemption. */
public final class TranscenConstruction {
    private static final String TRANSCEN_ENTITY="net/minecraft/world/entity/Entity";
    private static final String TRANSCEN_WORLD="Lnet/minecraft/world/level/Level;";
    private static final String TRANSCEN_CALLBACK="net/minecraft/world/level/entity/EntityInLevelCallback";
    private static final String TRANSCEN_CALLBACK_DESC="L"+TRANSCEN_CALLBACK+";";
    private static final String TRANSCEN_TOPOLOGY="net/minecraft/lessiertranscen/nativecore/TranscenTopology";
    private static final String TRANSCEN_WRITE_DESC="(L"+TRANSCEN_ENTITY+";"+TRANSCEN_CALLBACK_DESC+")V";
    private TranscenConstruction(){}
    static final void transcenWarm(){new ClassNode();}
    static final byte[] transcenFinish(byte[] output,byte[] input,ClassLoader loader,Class<?> type){
        byte[] result=output;
        if(type==Entity.class){byte[] candidate=output==null?input:output;byte[] restored=transcenRestore(loader,candidate);if(restored!=candidate)result=restored;}
        TranscenFrameRepair.transcenCaptureOutput(result);
        return result;
    }
    private static final byte[] transcenRestore(ClassLoader loader,byte[] bytes){
        ClassReader reader=new ClassReader(bytes);if(!reader.getClassName().equals(TRANSCEN_ENTITY))return bytes;
        ClassNode node=new ClassNode();reader.accept(node,0);
        String callbackField=null,worldField=null;
        for(FieldNode field:node.fields){
            if((field.access&Opcodes.ACC_STATIC)!=0)continue;
            if(field.desc.equals(TRANSCEN_CALLBACK_DESC)&&(field.name.equals("levelCallback")||field.name.equals("f_146801_")))callbackField=field.name;
            if(field.desc.equals(TRANSCEN_WORLD)&&(field.name.equals("level")||field.name.equals("f_19853_")))worldField=field.name;
        }
        if(callbackField==null||worldField==null)throw new IllegalStateException("Cannot bind vanilla constructor initialization fields");
        Map<String,MethodNode> changed=new LinkedHashMap<>();int sites=0;
        for(MethodNode method:node.methods){
            if(!method.name.equals("<init>"))continue;
            AbstractInsnNode firstWorldWrite=null;
            for(AbstractInsnNode instruction:method.instructions)if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.owner.equals(TRANSCEN_ENTITY)&&field.name.equals(worldField)&&field.desc.equals(TRANSCEN_WORLD)){firstWorldWrite=instruction;break;}
            if(firstWorldWrite==null)continue; // Unknown construction shape stays fully guarded.
            for(AbstractInsnNode instruction:method.instructions.toArray()){
                if(instruction==firstWorldWrite)break;
                if(!(instruction instanceof MethodInsnNode call)||call.getOpcode()!=Opcodes.INVOKESTATIC||!call.owner.equals(TRANSCEN_TOPOLOGY)||!call.name.equals("transcenCallback")||!call.desc.equals(TRANSCEN_WRITE_DESC))continue;
                // A later transformer may have routed our already-gated PUTFIELD back through the
                // ordinary writer. Keep the existing checks instead of nesting or losing them.
                if(transcenGuardedInitializer(call,callbackField,worldField)){
                    method.instructions.set(call,new FieldInsnNode(Opcodes.PUTFIELD,TRANSCEN_ENTITY,callbackField,TRANSCEN_CALLBACK_DESC));
                    sites++;changed.put(method.name+method.desc,method);continue;
                }
                AbstractInsnNode value=transcenPrevious(call),receiver=value==null?null:transcenPrevious(value);
                if(!(value instanceof FieldInsnNode constant)||constant.getOpcode()!=Opcodes.GETSTATIC||!constant.owner.equals(TRANSCEN_CALLBACK)||!constant.desc.equals(TRANSCEN_CALLBACK_DESC)||!Set.of("NULL","f_156799_").contains(constant.name)||!(receiver instanceof VarInsnNode self)||self.getOpcode()!=Opcodes.ALOAD||self.var!=0)continue;
                LabelNode guarded=new LabelNode(),resume=new LabelNode();InsnList patch=new InsnList();
                // The original receiver/value stay on the stack throughout these checks.
                patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new FieldInsnNode(Opcodes.GETFIELD,TRANSCEN_ENTITY,callbackField,TRANSCEN_CALLBACK_DESC));patch.add(new JumpInsnNode(Opcodes.IFNONNULL,guarded));
                patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new FieldInsnNode(Opcodes.GETFIELD,TRANSCEN_ENTITY,worldField,TRANSCEN_WORLD));patch.add(new JumpInsnNode(Opcodes.IFNONNULL,guarded));
                patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TRANSCEN_TOPOLOGY,"transcenProtected","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,guarded));
                patch.add(new FieldInsnNode(Opcodes.PUTFIELD,TRANSCEN_ENTITY,callbackField,TRANSCEN_CALLBACK_DESC));patch.add(new JumpInsnNode(Opcodes.GOTO,resume));
                patch.add(guarded);patch.add(new MethodInsnNode(call.getOpcode(),call.owner,call.name,call.desc,call.itf));patch.add(resume);
                method.instructions.insertBefore(call,patch);method.instructions.remove(call);sites++;changed.put(method.name+method.desc,method);
            }
            if(changed.containsKey(method.name+method.desc))for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FrameNode)method.instructions.remove(instruction);
        }
        if(changed.isEmpty())return bytes;
        ClassWriter writer=TranscenFrameRepair.transcenFrameWriter(reader,loader);
        reader.accept(new ClassVisitor(Opcodes.ASM9,writer){
            @Override public final MethodVisitor visitMethod(int access,String name,String desc,String signature,String[] exceptions){MethodVisitor sink=super.visitMethod(access,name,desc,signature,exceptions);MethodNode replacement=changed.get(name+desc);if(replacement==null)return sink;replacement.accept(sink);return null;}
        },0);
        System.out.println("[lessiertranscen] Constructor initialization context installed: sites="+sites+"; existing/registered instances and runtime writes retain guards");
        return writer.toByteArray();
    }
    private static final boolean transcenGuardedInitializer(MethodInsnNode call,String callback,String world){
        AbstractInsnNode[] p=new AbstractInsnNode[11];AbstractInsnNode at=call;
        for(int i=0;i<p.length;i++){at=transcenPrevious(at);if(at==null)return false;p[i]=at;}
        if(!(p[0] instanceof JumpInsnNode protectedJump)||protectedJump.getOpcode()!=Opcodes.IFNE
                ||!(p[3] instanceof JumpInsnNode worldJump)||worldJump.getOpcode()!=Opcodes.IFNONNULL
                ||!(p[6] instanceof JumpInsnNode callbackJump)||callbackJump.getOpcode()!=Opcodes.IFNONNULL
                ||protectedJump.label!=worldJump.label||protectedJump.label!=callbackJump.label)return false;
        if(!(p[1] instanceof MethodInsnNode check)||check.getOpcode()!=Opcodes.INVOKESTATIC||!check.owner.equals(TRANSCEN_TOPOLOGY)||!check.name.equals("transcenProtected")||!check.desc.equals("(Ljava/lang/Object;)Z"))return false;
        for(int i:new int[]{2,5,8,10})if(!(p[i] instanceof VarInsnNode self)||self.getOpcode()!=Opcodes.ALOAD||self.var!=0)return false;
        if(!transcenField(p[4],Opcodes.GETFIELD,TRANSCEN_ENTITY,world,TRANSCEN_WORLD)||!transcenField(p[7],Opcodes.GETFIELD,TRANSCEN_ENTITY,callback,TRANSCEN_CALLBACK_DESC))return false;
        if(!(p[9] instanceof FieldInsnNode value)||value.getOpcode()!=Opcodes.GETSTATIC||!value.owner.equals(TRANSCEN_CALLBACK)||!value.desc.equals(TRANSCEN_CALLBACK_DESC)||!Set.of("NULL","f_156799_").contains(value.name))return false;
        AbstractInsnNode next=transcenNext(call),fallback=transcenNext(protectedJump.label);
        return next instanceof JumpInsnNode jump&&jump.getOpcode()==Opcodes.GOTO&&fallback instanceof MethodInsnNode original
                &&original.getOpcode()==Opcodes.INVOKESTATIC&&original.owner.equals(call.owner)&&original.name.equals(call.name)&&original.desc.equals(call.desc)
                &&transcenNext(fallback)==transcenNext(jump.label);
    }
    private static final boolean transcenField(AbstractInsnNode node,int opcode,String owner,String name,String desc){return node instanceof FieldInsnNode field&&field.getOpcode()==opcode&&field.owner.equals(owner)&&field.name.equals(name)&&field.desc.equals(desc);}
    private static final AbstractInsnNode transcenNext(AbstractInsnNode node){do{node=node.getNext();}while(node!=null&&node.getOpcode()<0);return node;}
    private static final AbstractInsnNode transcenPrevious(AbstractInsnNode node){do{node=node.getPrevious();}while(node!=null&&node.getOpcode()<0);return node;}
}
