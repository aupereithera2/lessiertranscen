package net.minecraft.lessiertranscen;

import java.util.*;
import net.minecraft.world.entity.Entity;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Keeps vanilla initial writes in their constructor; never treats a null world as a global exemption. */
public final class nativecore_FirstProtect
{
    private static final String TRANSCEN_ENTITY="net/minecraft/world/entity/Entity";
    private static final String TRANSCEN_WORLD="Lnet/minecraft/world/level/Level;";
    private static final String TRANSCEN_CALLBACK="net/minecraft/world/level/entity/EntityInLevelCallback";
    private static final String TRANSCEN_CALLBACK_DESC="L"+TRANSCEN_CALLBACK+";";
    private static final String HOLDER_PROTECT_CLASS="net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect";
    private static final String TRANSCEN_WRITE_DESC="(L"+TRANSCEN_ENTITY+";"+TRANSCEN_CALLBACK_DESC+")V";
    private nativecore_FirstProtect()
    {}
    static final void transcenWarm()
    {new ClassNode();}
    static final byte[] transcenFinish(byte[] output,byte[] input,ClassLoader loader,Class<?> type)
    {
        byte[] result=output;
        if(type==Entity.class)
        {byte[] candidate=output==null?input:output;byte[] restored=transcenRestore(loader,candidate);if(restored!=candidate)result=restored;}
        nativecore_TranscenFrameRepair.transcenCaptureOutput(result);
        return result;
    }
    private static final byte[] transcenRestore(ClassLoader loader,byte[] bytes)
    {
        ClassReader reader=new ClassReader(bytes);if(!reader.getClassName().equals(TRANSCEN_ENTITY))return bytes;
        ClassNode node=new ClassNode();reader.accept(node,0);
        String callbackField=null,worldField=null;
        for(FieldNode field:node.fields)
        {
            if((field.access&Opcodes.ACC_STATIC)!=0)continue;
            if(field.desc.equals(TRANSCEN_CALLBACK_DESC)&&(field.name.equals("levelCallback")||field.name.equals("f_146801_")))callbackField=field.name;
            if(field.desc.equals(TRANSCEN_WORLD)&&(field.name.equals("level")||field.name.equals("f_19853_")))worldField=field.name;
        }
        if(callbackField==null||worldField==null)throw new IllegalStateException("Cannot bind vanilla constructor initialization fields");
        Map<String,MethodNode> changed=new LinkedHashMap<>();int sites=0;
        for(MethodNode method:node.methods)
        {
            if(!method.name.equals("<init>"))continue;
            AbstractInsnNode firstWorldWrite=null;
            for(AbstractInsnNode instruction:method.instructions)
            {
                if(instruction instanceof FieldInsnNode)
                {
                    FieldInsnNode field=(FieldInsnNode)instruction;
                    if(field.getOpcode()==Opcodes.PUTFIELD&&field.owner.equals(TRANSCEN_ENTITY)&&field.name.equals(worldField)&&field.desc.equals(TRANSCEN_WORLD))
                    {firstWorldWrite=instruction;break;}
                }
            }
            if(firstWorldWrite==null)continue; // Unknown construction shape stays fully guarded.
            for(AbstractInsnNode instruction:method.instructions.toArray())
            {
                if(instruction==firstWorldWrite)break;
                if(!(instruction instanceof MethodInsnNode))continue;
                MethodInsnNode call=(MethodInsnNode)instruction;
                if(call.getOpcode()!=Opcodes.INVOKESTATIC||!call.owner.equals(HOLDER_PROTECT_CLASS)||!call.name.equals("transcenCallback")||!call.desc.equals(TRANSCEN_WRITE_DESC))continue;
                // A later transformer may have routed our already-gated PUTFIELD back through the
                // ordinary writer. Keep the existing checks instead of nesting or losing them.
                if(transcenGuardedInitializer(call,callbackField,worldField))
                {
                    method.instructions.set(call,new FieldInsnNode(Opcodes.PUTFIELD,TRANSCEN_ENTITY,callbackField,TRANSCEN_CALLBACK_DESC));
                    sites++;changed.put(method.name+method.desc,method);continue;
                }
                AbstractInsnNode value=transcenPrevious(call),receiver=value==null?null:transcenPrevious(value);
                if(!(value instanceof FieldInsnNode)||!(receiver instanceof VarInsnNode))continue;
                FieldInsnNode constant=(FieldInsnNode)value;
                VarInsnNode self=(VarInsnNode)receiver;
                if(constant.getOpcode()!=Opcodes.GETSTATIC||!constant.owner.equals(TRANSCEN_CALLBACK)||!constant.desc.equals(TRANSCEN_CALLBACK_DESC)||!Set.of("NULL","f_156799_").contains(constant.name)||self.getOpcode()!=Opcodes.ALOAD||self.var!=0)continue;
                LabelNode guarded=new LabelNode(),resume=new LabelNode();InsnList patch=new InsnList();
                // The original receiver/value stay on the stack throughout these checks.
                patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new FieldInsnNode(Opcodes.GETFIELD,TRANSCEN_ENTITY,callbackField,TRANSCEN_CALLBACK_DESC));patch.add(new JumpInsnNode(Opcodes.IFNONNULL,guarded));
                patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new FieldInsnNode(Opcodes.GETFIELD,TRANSCEN_ENTITY,worldField,TRANSCEN_WORLD));patch.add(new JumpInsnNode(Opcodes.IFNONNULL,guarded));
                patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOLDER_PROTECT_CLASS,"transcenProtected","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,guarded));
                patch.add(new FieldInsnNode(Opcodes.PUTFIELD,TRANSCEN_ENTITY,callbackField,TRANSCEN_CALLBACK_DESC));patch.add(new JumpInsnNode(Opcodes.GOTO,resume));
                patch.add(guarded);patch.add(new MethodInsnNode(call.getOpcode(),call.owner,call.name,call.desc,call.itf));patch.add(resume);
                method.instructions.insertBefore(call,patch);method.instructions.remove(call);sites++;changed.put(method.name+method.desc,method);
            }
            if(changed.containsKey(method.name+method.desc))for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FrameNode)method.instructions.remove(instruction);
        }
        if(changed.isEmpty())return bytes;
        ClassWriter writer=nativecore_TranscenFrameRepair.transcenFrameWriter(reader,loader);
        reader.accept(new ClassVisitor(Opcodes.ASM9,writer)
        {
            @Override public final MethodVisitor visitMethod(int access,String name,String desc,String signature,String[] exceptions)
            {MethodVisitor sink=super.visitMethod(access,name,desc,signature,exceptions);MethodNode replacement=changed.get(name+desc);if(replacement==null)return sink;replacement.accept(sink);return null;}
        },0);
        
        return writer.toByteArray();
    }
    private static final boolean transcenGuardedInitializer(MethodInsnNode call,String callback,String world)
    {
        AbstractInsnNode[] prior=new AbstractInsnNode[11];AbstractInsnNode cursor=call;
        for(int i=0;i<prior.length;i++)
        {cursor=transcenPrevious(cursor);if(cursor==null)return false;prior[i]=cursor;}
        if(!(prior[0] instanceof JumpInsnNode)||!(prior[3] instanceof JumpInsnNode)||!(prior[6] instanceof JumpInsnNode))return false;
        JumpInsnNode protectedJump=(JumpInsnNode)prior[0];
        JumpInsnNode worldJump=(JumpInsnNode)prior[3];
        JumpInsnNode callbackJump=(JumpInsnNode)prior[6];
        if(protectedJump.getOpcode()!=Opcodes.IFNE
                ||worldJump.getOpcode()!=Opcodes.IFNONNULL
                ||callbackJump.getOpcode()!=Opcodes.IFNONNULL
                ||protectedJump.label!=worldJump.label||protectedJump.label!=callbackJump.label)return false;
        if(!(prior[1] instanceof MethodInsnNode))return false;
        MethodInsnNode check=(MethodInsnNode)prior[1];
        if(check.getOpcode()!=Opcodes.INVOKESTATIC||!check.owner.equals(HOLDER_PROTECT_CLASS)||!check.name.equals("transcenProtected")||!check.desc.equals("(Ljava/lang/Object;)Z"))return false;
        for(int idx:new int[]{2,5,8,10})
        {
            if(!(prior[idx] instanceof VarInsnNode))return false;
            VarInsnNode self=(VarInsnNode)prior[idx];
            if(self.getOpcode()!=Opcodes.ALOAD||self.var!=0)return false;
        }
        if(!transcenField(prior[4],Opcodes.GETFIELD,TRANSCEN_ENTITY,world,TRANSCEN_WORLD)||!transcenField(prior[7],Opcodes.GETFIELD,TRANSCEN_ENTITY,callback,TRANSCEN_CALLBACK_DESC))return false;
        if(!(prior[9] instanceof FieldInsnNode))return false;
        FieldInsnNode value=(FieldInsnNode)prior[9];
        if(value.getOpcode()!=Opcodes.GETSTATIC||!value.owner.equals(TRANSCEN_CALLBACK)||!value.desc.equals(TRANSCEN_CALLBACK_DESC)||!Set.of("NULL","f_156799_").contains(value.name))return false;
        AbstractInsnNode next=transcenNext(call),fallback=transcenNext(protectedJump.label);
        if(!(next instanceof JumpInsnNode)||!(fallback instanceof MethodInsnNode))return false;
        JumpInsnNode jump=(JumpInsnNode)next;
        MethodInsnNode original=(MethodInsnNode)fallback;
        return jump.getOpcode()==Opcodes.GOTO
                &&original.getOpcode()==Opcodes.INVOKESTATIC&&original.owner.equals(call.owner)&&original.name.equals(call.name)&&original.desc.equals(call.desc)
                &&transcenNext(fallback)==transcenNext(jump.label);
    }
    private static final boolean transcenField(AbstractInsnNode node,int opcode,String owner,String name,String desc)
    {
        if(!(node instanceof FieldInsnNode))return false;
        FieldInsnNode field=(FieldInsnNode)node;
        return field.getOpcode()==opcode&&field.owner.equals(owner)&&field.name.equals(name)&&field.desc.equals(desc);
    }
    private static final AbstractInsnNode transcenNext(AbstractInsnNode node)
    {do
    {node=node.getNext();}while(node!=null&&node.getOpcode()<0);return node;}
    private static final AbstractInsnNode transcenPrevious(AbstractInsnNode node)
    {do
    {node=node.getPrevious();}while(node!=null&&node.getOpcode()<0);return node;}
}
