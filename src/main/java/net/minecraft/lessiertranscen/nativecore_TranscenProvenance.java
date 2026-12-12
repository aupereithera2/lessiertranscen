package net.minecraft.lessiertranscen;

import java.util.Set;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** The same reference/task observation, without expanding every site into spill/reload code. */
public final class nativecore_TranscenProvenance
{
    private static final String TRANSCEN_TRACE="net/minecraft/lessiertranscen/AvatarAbsoluteKillClass";
    private static final String TRANSCEN_BRIDGE="net/minecraft/lessiertranscen/nativecore_TranscenFlowBridge";
    private static final Handle TRANSCEN_BOOTSTRAP=new Handle(Opcodes.H_INVOKESTATIC,TRANSCEN_BRIDGE,"transcenBootstrap",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;ILjava/lang/Class;)Ljava/lang/invoke/CallSite;",false);
    private static final Set<String> TRANSCEN_TASKS=Set.of("execute","submit","schedule","scheduleAtFixedRate","scheduleWithFixedDelay","thenRun","thenRunAsync","runAsync","supplyAsync","thenApply","thenApplyAsync","thenAccept","thenAcceptAsync","whenComplete","whenCompleteAsync","thenCompose","thenComposeAsync","handle","handleAsync","thenCombine");
    private static final Set<String> TRANSCEN_TASK_TYPES=Set.of("Ljava/lang/Runnable;","Ljava/util/concurrent/Callable;","Ljava/util/function/Supplier;","Ljava/util/function/Consumer;","Ljava/util/function/Function;","Ljava/util/function/BiConsumer;","Ljava/util/function/BiFunction;");
    private static final java.util.Map<String,String> TRANSCEN_WRAPPERS=java.util.Map.of("Ljava/lang/Runnable;","transcenRunnable","Ljava/util/concurrent/Callable;","transcenCallable","Ljava/util/function/Supplier;","transcenSupplier","Ljava/util/function/Consumer;","transcenConsumer","Ljava/util/function/Function;","transcenFunction","Ljava/util/function/BiConsumer;","transcenBiConsumer","Ljava/util/function/BiFunction;","transcenBiFunction");
    private nativecore_TranscenProvenance()
    {}
    static final boolean transcenApply(ClassNode node,ClassLoader loader)
    {
        // Pre-invokedynamic classfiles keep the same hooks using bounded, reusable scratch slots.
        if((node.version&0xffff)<Opcodes.V1_7)return transcenLegacy(node,loader);
        if(node.name.contains("+0x")||node.name.contains("/0x"))return false;
        if(!nativecore_InterceptedWhitelist.isForeignResource(loader,node.name)||!nativecore_AllReturnClass.transcenGameLoader(loader)||nativecore_AllReturnClass.transcenVisualLibrary(node.name))return false;
        boolean changed=false;
        for(MethodNode method:node.methods)
        {
            if(method.name.startsWith("<")||(method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
            boolean exists=false;
            for(AbstractInsnNode instruction:method.instructions)
            {
                if((instruction instanceof MethodInsnNode&&((MethodInsnNode)instruction).owner.equals(TRANSCEN_TRACE))
                        ||(instruction instanceof InvokeDynamicInsnNode&&((InvokeDynamicInsnNode)instruction).bsm.getOwner().equals(TRANSCEN_BRIDGE)))
                        {
                    exists=true;break;
                }
            }
            if(exists)continue;
            for(AbstractInsnNode instruction:method.instructions.toArray())
            {
                if(instruction instanceof FieldInsnNode)
                {
                    FieldInsnNode field=(FieldInsnNode)instruction;
                    if(!transcenReference(Type.getType(field.desc)))continue;
                    int opcode=field.getOpcode();
                    if(opcode!=Opcodes.PUTFIELD&&opcode!=Opcodes.PUTSTATIC)continue;
                    boolean instance=opcode==Opcodes.PUTFIELD;
                    String desc=instance?"(L"+field.owner+";"+field.desc+")V":"("+field.desc+")V";
                    Handle original=new Handle(instance?Opcodes.H_PUTFIELD:Opcodes.H_PUTSTATIC,field.owner,field.name,field.desc,false);
                    method.instructions.set(field,transcenSite(desc,original,instance?1:2,Type.getObjectType(field.owner)));
                    changed=true;
                }else if(instruction.getOpcode()==Opcodes.AASTORE)
                {
                    String desc="([Ljava/lang/Object;ILjava/lang/Object;)V";
                    Handle original=new Handle(Opcodes.H_INVOKESTATIC,TRANSCEN_BRIDGE,"transcenArrayStore",desc,false);
                    method.instructions.set(instruction,transcenSite(desc,original,1,Type.getType(Object.class)));
                    changed=true;
                }else if(instruction instanceof MethodInsnNode)
                {
                    MethodInsnNode call=(MethodInsnNode)instruction;
                    if(call.name.equals("<init>"))continue;
                    Type[] args=Type.getArgumentTypes(call.desc);boolean wrap=TRANSCEN_TASKS.contains(call.name);
                    boolean put=(call.name.equals("put")||call.name.equals("putIfAbsent")||call.name.equals("add")||call.name.equals("offer"))&&args.length>0&&transcenReference(args[args.length-1])&&call.getOpcode()!=Opcodes.INVOKESTATIC;
                    boolean task=false;for(Type arg:args)if(wrap&&TRANSCEN_TASK_TYPES.contains(arg.getDescriptor()))task=true;
                    if(!task&&!put)continue;
                    int tag;
                    switch(call.getOpcode())
                    {
                        case Opcodes.INVOKESTATIC: tag=Opcodes.H_INVOKESTATIC; break;
                        case Opcodes.INVOKESPECIAL: tag=Opcodes.H_INVOKESPECIAL; break;
                        case Opcodes.INVOKEINTERFACE: tag=Opcodes.H_INVOKEINTERFACE; break;
                        default: tag=Opcodes.H_INVOKEVIRTUAL; break;
                    }
                    String desc=call.desc;
                    if(call.getOpcode()!=Opcodes.INVOKESTATIC)
                    {
                        // A special handle's receiver is the lookup class, not the superclass.
                        String receiver=call.getOpcode()==Opcodes.INVOKESPECIAL?node.name:call.owner;
                        desc="(L"+receiver+";"+desc.substring(1);
                    }
                    method.instructions.set(call,transcenSite(desc,new Handle(tag,call.owner,call.name,call.desc,call.itf),(put?1:0)|(task?4:0)|(call.getOpcode()!=Opcodes.INVOKESTATIC?8:0),Type.getType(Object.class)));
                    changed=true;
                }
            }
        }
        return changed;
    }
    private static final boolean transcenReference(Type type)
    {return type.getSort()==Type.OBJECT||type.getSort()==Type.ARRAY;}
    private static final InvokeDynamicInsnNode transcenSite(String desc,Handle original,int flags,Type owner)
    {
        return new InvokeDynamicInsnNode("transcenFlow",desc,TRANSCEN_BOOTSTRAP,original,flags,owner);
    }
    private static final boolean transcenLegacy(ClassNode node,ClassLoader loader)
    {
        if(node.name.contains("+0x")||node.name.contains("/0x"))return false;
        if(!nativecore_InterceptedWhitelist.isForeignResource(loader,node.name)||!nativecore_AllReturnClass.transcenGameLoader(loader)||nativecore_AllReturnClass.transcenVisualLibrary(node.name))return false;
        boolean changed=false;
        for(MethodNode method:node.methods)
        {
            if(method.name.startsWith("<")||(method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
            boolean exists=false;for(AbstractInsnNode instruction:method.instructions)if(instruction instanceof MethodInsnNode&&((MethodInsnNode)instruction).owner.equals(TRANSCEN_TRACE))
            {exists=true;break;}if(exists)continue;
            int scratch=method.maxLocals;
            for(AbstractInsnNode instruction:method.instructions.toArray())
            {
                if(instruction instanceof FieldInsnNode)
                {
                    FieldInsnNode field=(FieldInsnNode)instruction;
                    if(field.getOpcode()==Opcodes.PUTFIELD&&(field.desc.startsWith("L")||field.desc.startsWith("[")))
                    {
                        InsnList patch=new InsnList();patch.add(new InsnNode(Opcodes.DUP2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TRANSCEN_TRACE,"transcenLink","(Ljava/lang/Object;Ljava/lang/Object;)V",false));method.instructions.insertBefore(field,patch);changed=true;
                    }else if(field.getOpcode()==Opcodes.PUTSTATIC&&(field.desc.startsWith("L")||field.desc.startsWith("[")))
                    {
                        InsnList patch=new InsnList();patch.add(new InsnNode(Opcodes.DUP));patch.add(new LdcInsnNode(Type.getObjectType(field.owner)));patch.add(new InsnNode(Opcodes.SWAP));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TRANSCEN_TRACE,"transcenLink","(Ljava/lang/Object;Ljava/lang/Object;)V",false));method.instructions.insertBefore(field,patch);changed=true;
                    }
                }else if(instruction.getOpcode()==Opcodes.AASTORE)
                {
                    int value=scratch,index=scratch+1,array=scratch+2;method.maxLocals=Math.max(method.maxLocals,scratch+3);InsnList patch=new InsnList();
                    patch.add(new VarInsnNode(Opcodes.ASTORE,value));patch.add(new VarInsnNode(Opcodes.ISTORE,index));patch.add(new VarInsnNode(Opcodes.ASTORE,array));patch.add(new VarInsnNode(Opcodes.ALOAD,array));patch.add(new VarInsnNode(Opcodes.ALOAD,value));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TRANSCEN_TRACE,"transcenLink","(Ljava/lang/Object;Ljava/lang/Object;)V",false));patch.add(new VarInsnNode(Opcodes.ALOAD,array));patch.add(new VarInsnNode(Opcodes.ILOAD,index));patch.add(new VarInsnNode(Opcodes.ALOAD,value));method.instructions.insertBefore(instruction,patch);changed=true;
                }else if(instruction instanceof MethodInsnNode)
                {
                    MethodInsnNode call=(MethodInsnNode)instruction;
                    if(call.name.equals("<init>"))continue;
                    Type[] args=Type.getArgumentTypes(call.desc);boolean wrap=TRANSCEN_TASKS.contains(call.name);
                    boolean put=(call.name.equals("put")||call.name.equals("putIfAbsent")||call.name.equals("add")||call.name.equals("offer"))&&args.length>0&&(args[args.length-1].getSort()==Type.OBJECT||args[args.length-1].getSort()==Type.ARRAY)&&call.getOpcode()!=Opcodes.INVOKESTATIC;
                    boolean task=false;for(Type arg:args)if(wrap&&TRANSCEN_WRAPPERS.containsKey(arg.getDescriptor()))task=true;
                    if(!task&&!put)continue;
                    int next=scratch;InsnList patch=new InsnList();int[] slots=new int[args.length];for(int i=args.length-1;i>=0;i--)
                    {slots[i]=next;next+=args[i].getSize();patch.add(new VarInsnNode(args[i].getOpcode(Opcodes.ISTORE),slots[i]));}
                    int owner=-1;if(call.getOpcode()!=Opcodes.INVOKESTATIC)
                    {owner=next++;patch.add(new VarInsnNode(Opcodes.ASTORE,owner));}
                    method.maxLocals=Math.max(method.maxLocals,next);
                    if(put)
                    {patch.add(new VarInsnNode(Opcodes.ALOAD,owner));patch.add(new VarInsnNode(Opcodes.ALOAD,slots[args.length-1]));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TRANSCEN_TRACE,"transcenLink","(Ljava/lang/Object;Ljava/lang/Object;)V",false));}
                    if(owner>=0)patch.add(new VarInsnNode(Opcodes.ALOAD,owner));
                    for(int i=0;i<args.length;i++)
                    {
                        patch.add(new VarInsnNode(args[i].getOpcode(Opcodes.ILOAD),slots[i]));String desc=args[i].getDescriptor();
                        if(wrap&&TRANSCEN_WRAPPERS.containsKey(desc))
                        {
                            patch.add(new InsnNode(Opcodes.DUP));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/AvatarAbsoluteKillClass","transcenDiscoverTask","(Ljava/lang/Object;)V",false));
                            patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TRANSCEN_TRACE,TRANSCEN_WRAPPERS.get(desc),"("+desc+")"+desc,false));
                        }
                    }
                    method.instructions.insertBefore(call,patch);changed=true;
                }
            }
        }
        return changed;
    }
}
