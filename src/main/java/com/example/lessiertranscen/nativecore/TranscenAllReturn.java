package com.example.lessiertranscen.nativecore;

import com.example.lessiertranscen.TranscenMod;
import java.nio.file.*;
import java.util.*;
import net.minecraftforge.fml.ModList;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Reversible primitive/void early returns, installed only by our existing CFLH. */
public final class TranscenAllReturn {
    public static volatile boolean transcenActive;
    private static volatile boolean transcenServer,transcenClient;
    private static volatile Set<String> transcenClasses=Set.of();
    private static final Set<String> TRANSCEN_STARTUP_TYPES=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final StackWalker TRANSCEN_STACK=StackWalker.getInstance();
    private static final Set<String> TRANSCEN_LIFECYCLE=Set.of(
        "getHealth","m_21223_","getMaxHealth","m_21233_","isAlive","m_6084_","isDeadOrDying","m_21224_",
        "hurt","m_6469_","setHealth","m_21153_","heal","m_5634_","die","m_6667_",
        "remove","m_142687_","setRemoved","m_142467_","isRemoved","m_213877_","discard","m_146870_",
        "removeAfterChangingDimensions","m_6089_","tick","m_8119_","baseTick","m_6153_","tickServer","m_5705_",
        "renderLevel","m_109599_","defineSynchedData","m_8097_");
    private static final String TRANSCEN_OWNER="com/example/lessiertranscen/nativecore/TranscenAllReturn";
    private TranscenAllReturn(){}
    /** Explicitly authorized GeckoLib compatibility: animation/model library, not mod entities. */
    public static boolean transcenVisualLibrary(String name){return name.startsWith("software/bernie/geckolib/");}
    /** Startup/service-layer transformers cannot link game-layer handlers. */
    public static boolean transcenGameLoader(ClassLoader loader){
        for(ClassLoader current=loader;current!=null;current=current.getParent())if(current==TranscenAllReturn.class.getClassLoader())return true;
        return false;
    }
    private static boolean transcenStartupApi(Class<?> type){
        if(type.getClassLoader()==null)return false;
        String owner=type.getName();if(owner.startsWith("net.minecraft.")||owner.startsWith("net.minecraftforge."))return false;
        var module=type.getModule();if(!module.isNamed()&&transcenGameLoader(type.getClassLoader()))return false;String name=module.getName();
        if(name!=null&&(name.startsWith("java.")||name.startsWith("jdk.")))return false;
        return module.getLayer()!=TranscenAllReturn.class.getModule().getLayer();
    }
    public static boolean transcenRuntimeType(Class<?> type){
        if(!transcenGameLoader(type.getClassLoader())||transcenStartupApi(type))return false;
        for(Class<?> parent=type.getSuperclass();parent!=null;parent=parent.getSuperclass())if(transcenStartupApi(parent))return false;
        for(var api:type.getInterfaces())if(transcenStartupApi(api))return false;
        return true;
    }
    public static void transcenStartupType(String name){TRANSCEN_STARTUP_TYPES.add(name);}
    public static boolean transcenServerActive(){return transcenServer;}
    public static void transcenSet(boolean client,boolean value){
        if(value)TranscenWeave.transcenAwait();
        if(client)transcenClient=value;else transcenServer=value;transcenActive=transcenServer||transcenClient;
    }
    public static void transcenPrepare(){
        var classes=new HashSet<String>();
        for(var file:ModList.get().getModFiles()){
            if(file.getMods().stream().anyMatch(mod->mod.getModId().equals(TranscenMod.MODID)||mod.getModId().equals("minecraft")||mod.getModId().equals("forge")||mod.getModId().equals("geckolib")))continue;
            Path root=file.getFile().findResource("");
            try(var paths=Files.walk(root)){
                paths.filter(path->path.getFileName()!=null&&path.getFileName().toString().endsWith(".class")).forEach(path->{
                    String name=root.relativize(path).toString().replace('\\','/');
                    classes.add(name.substring(0,name.length()-6));
                });
            }catch(java.io.IOException failure){throw new IllegalStateException("Cannot index mod class ownership: "+file.getFile().getFileName(),failure);}
        }
        transcenClasses=Set.copyOf(classes);
        for(var type:TranscenNative.loadedClasses())if(transcenStartupApi(type))TRANSCEN_STARTUP_TYPES.add(type.getName().replace('.','/'));
        System.out.println("[lessiertranscen] Indexed "+transcenClasses.size()+" foreign class entries once; class hooks use in-memory membership checks");
    }
    public static boolean transcenForeign(String name){
        if(transcenVisualLibrary(name))return false;
        if(name.startsWith("com/example/lessiertranscen/")||name.startsWith("net/minecraft/")||name.startsWith("net/minecraftforge/"))return false;
        return transcenClasses.contains(name);
    }
    /** Keep data construction and byte serialization intact; gameplay handlers remain guarded. */
    public static boolean transcenBlocked(){
        if(!transcenActive)return false;
        return !TRANSCEN_STACK.walk(frames->frames.anyMatch(TranscenAllReturn::transcenInfrastructure));
    }
    private static boolean transcenInfrastructure(StackWalker.StackFrame frame){
        String owner=frame.getClassName();
        if(frame.getMethodName().equals("<init>")&&(owner.equals("net.minecraft.world.entity.Entity")||owner.equals("net.minecraft.world.entity.LivingEntity")||owner.equals("net.minecraft.world.entity.Mob")))return true;
        if(owner.equals("net.minecraft.network.PacketEncoder")||owner.equals("net.minecraft.network.PacketDecoder"))return true;
        if(!owner.equals("net.minecraftforge.network.simple.IndexedMessageCodec"))return false;
        // tryDecode also dispatches gameplay handlers: NEVER bypass its entire call tree.
        if(frame.getMethodName().equals("tryEncode"))return true;
        String descriptor=frame.getDescriptor();
        return descriptor.equals("(Lnet/minecraft/network/FriendlyByteBuf;Ljava/util/function/Function;)Ljava/lang/Object;")
            ||descriptor.equals("(Ljava/lang/Object;ILjava/util/function/BiConsumer;)V");
    }
    public static boolean transcenGuard(ClassNode node){
        if(!transcenForeign(node.name)||transcenPicture(node.superName)||node.interfaces.stream().anyMatch(TranscenAllReturn::transcenPicture))return false;
        if(TRANSCEN_STARTUP_TYPES.contains(node.name)||(node.superName!=null&&TRANSCEN_STARTUP_TYPES.contains(node.superName))||node.interfaces.stream().anyMatch(TRANSCEN_STARTUP_TYPES::contains))return false;
        // A mixed gameplay/client helper no longer exempts its entire class.
        // Only that method's vanilla rendering signature is preserved.
        boolean changed=false;
        boolean channel=node.fields.stream().anyMatch(field->field.desc.startsWith("Lnet/minecraftforge/network/"));
        for(var method:node.methods){
            if(method.desc.contains("Lnet/minecraft/client/")||method.desc.contains("Lcom/mojang/blaze3d/"))continue;
            if(TRANSCEN_LIFECYCLE.contains(method.name)||method.name.startsWith("access$"))continue;
            if(method.name.startsWith("<")||(method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0||method.instructions.size()==0)continue;
            if(Set.of("equals","hashCode","toString","clone","finalize").contains(method.name))continue;
            int sort=Type.getReturnType(method.desc).getSort();if(sort>=Type.ARRAY)continue;
            if(channel&&method.desc.equals("(Ljava/lang/String;)Z"))continue;
            boolean already=false;for(var insn:method.instructions)if(insn instanceof MethodInsnNode call&&call.owner.equals(TRANSCEN_OWNER)&&call.name.equals("transcenBlocked"))already=true;
            if(already)continue;
            var patch=new InsnList();var resume=new LabelNode();
            patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TRANSCEN_OWNER,"transcenBlocked","()Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));
            switch(sort){
                case Type.VOID->patch.add(new InsnNode(Opcodes.RETURN));
                case Type.LONG->{patch.add(new InsnNode(Opcodes.LCONST_0));patch.add(new InsnNode(Opcodes.LRETURN));}
                case Type.FLOAT->{patch.add(new InsnNode(Opcodes.FCONST_0));patch.add(new InsnNode(Opcodes.FRETURN));}
                case Type.DOUBLE->{patch.add(new InsnNode(Opcodes.DCONST_0));patch.add(new InsnNode(Opcodes.DRETURN));}
                default->{patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(Opcodes.IRETURN));}
            }
            patch.add(resume);if((node.version&65535)>=50)patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
            method.instructions.insert(patch);changed=true;
        }
        return changed;
    }
    private static boolean transcenPicture(String name){return name!=null&&(name.startsWith("net/minecraft/client/")||name.startsWith("com/mojang/blaze3d/"));}
}
