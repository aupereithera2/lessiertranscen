package com.example.lessiertranscen.nativecore;
import com.example.lessiertranscen.entity.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import net.minecraft.world.entity.*;

/** MC health/death contracts and the separately switchable CFLH allReturn. */
public final class TranscenWeave {
    private static volatile boolean transcenInstalled;
    private record TranscenClassKey(ClassLoader loader,String name){}
    private static final Set<TranscenClassKey> TRANSCEN_SEEN=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.CompletableFuture<Void> TRANSCEN_BOOT=new java.util.concurrent.CompletableFuture<>();
    public static void transcenAwait(){TRANSCEN_BOOT.join();}
    private static final Set<Class<?>> TRANSCEN_READY=Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private TranscenWeave(){}
    public static synchronized void transcenStart(){
        if(transcenInstalled)return;
        // Resolve ASM and handler classes before enabling the recursive VM class-load callback.
        new ClassNode();new ClassWriter(0);new InsnList();TranscenAllReturn.transcenPrepare();
        if(!TranscenNative.install(TranscenWeave.class))throw new IllegalStateException("Native class-load health protection unavailable");
        transcenInstalled=true;System.out.println("[lessiertranscen] Native AES-GCM health and class-load guards active");TranscenNative.retransform(Entity.class);transcenEnsure(TranscenZombieAvatar.class);transcenEnsure(LivingEntity.class);
        var loaded=TranscenNative.loadedClasses();
        for(var type:loaded){String name=type.getName();if(name.equals("net.minecraft.client.renderer.GameRenderer")||name.equals("net.minecraft.client.gui.components.BossHealthOverlay")||name.equals("net.minecraft.server.MinecraftServer")||name.equals("net.minecraft.client.renderer.LevelRenderer")||name.equals("net.minecraft.world.level.entity.PersistentEntitySectionManager"))TranscenNative.retransform(type);}
        var worker=new Thread(()->{try{transcenRecheck(loaded);TRANSCEN_BOOT.complete(null);}catch(Throwable failure){TRANSCEN_BOOT.completeExceptionally(failure);System.err.println("[lessiertranscen] Class guard preparation failed");failure.printStackTrace();}},"LessierTranscen-class-guards");
        worker.setDaemon(true);worker.setPriority(Thread.NORM_PRIORITY-1);worker.start();
    }
    private static void transcenRecheck(Class<?>[] loaded){
        int protectedClasses=0;var batch=new ArrayList<Class<?>>();
        for(var type:loaded){
            if(!TranscenAllReturn.transcenRuntimeType(type))continue;
            String name=type.getName();
            if(TranscenAllReturn.transcenVisualLibrary(name.replace('.','/')))continue;
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(type.getClassLoader(),name.replace('.','/'))))continue;
            if(type.isArray()||type.isPrimitive()||type.isHidden()||type.getClassLoader()==null||name.startsWith("java.")||name.startsWith("jdk.")||name.startsWith("sun.")||name.startsWith("cpw.")||name.startsWith("net.minecraftforge.")||name.startsWith("org.spongepowered.")||name.startsWith("org.objectweb.")||name.startsWith("com.example.lessiertranscen.nativecore."))continue;
            if(TranscenAllReturn.transcenForeign(name.replace('.','/'))){
                batch.add(type);if(batch.size()==64){protectedClasses+=transcenBatch(batch);batch.clear();}continue;
            }
            try(var stream=type.getResourceAsStream("/"+name.replace('.','/')+".class")){
                if(stream==null)continue;var node=new ClassNode();new ClassReader(stream.readAllBytes()).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                boolean writes=false;
                for(var method:node.methods)for(var instruction:method.instructions)if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("position")||field.name.equals("f_19825_")||field.name.equals("removalReason")||field.name.equals("f_146795_")||field.name.equals("levelCallback")||field.name.equals("f_146801_")))writes=true;
                if(writes)batch.add(type);
            }catch(java.io.IOException|RuntimeException failure){System.err.println("[lessiertranscen] Cannot inspect vanilla entity writes in "+name+": "+failure);}
            if(batch.size()>=64){protectedClasses+=transcenBatch(batch);batch.clear();}
        }
        protectedClasses+=transcenBatch(batch);
        System.out.println("[lessiertranscen] Class guards ready: "+protectedClasses+" preloaded classes prepared in batches; full allReturn coverage ready");
    }
    private static int transcenBatch(List<Class<?>> batch){
        if(batch.isEmpty())return 0;
        if(TranscenNative.retransformBatch(batch.toArray(Class<?>[]::new)))return batch.size();
        int changed=0;for(var type:batch){if(TranscenNative.retransform(type))changed++;else throw new IllegalStateException("Cannot prepare existing class guard: "+type.getName()+"; "+TranscenNative.retransformFailure());}
        return changed;
    }
    public static void transcenEnsure(Class<?> type){
        if(!transcenInstalled)return;
        for(Class<?> c=type;c!=null&&LivingEntity.class.isAssignableFrom(c);c=c.getSuperclass())if(TRANSCEN_READY.add(c)&&!TranscenNative.retransform(c)){
            if(!c.isHidden())throw new IllegalStateException("Cannot protect MC health contract in "+c.getName());
        }
    }
    public static float transcenReported(Object value,float reported){
        if(value instanceof TranscenZombieAvatar)return TranscenNative.read(value);
        return value instanceof LivingEntity living?EngenderHooks.clampHealth(living,TranscenSeverance.transcenClampedHealth(living,reported)):TranscenZeroBars.transcenHud(value,reported);
    }
    public static boolean transcenDead(Object value,boolean reported){return EngenderHooks.custom_isDeadOrDyingReturn(reported,value)||value instanceof LivingEntity living&&TranscenSeverance.transcenMarked(living);}
    public static boolean transcenAlive(Object value,boolean reported){return EngenderHooks.custom_isAliveReturn(reported,value)&&!(value instanceof LivingEntity living&&TranscenSeverance.transcenMarked(living));}
    public static boolean transcenTick(Object value){return !(value instanceof LivingEntity living)||!TranscenSeverance.transcenMarked(living);}
    public static byte[] transcenWeave(ClassLoader loader,Class<?> type,byte[] bytes){
        String name=new ClassReader(bytes).getClassName();
        if(TranscenAllReturn.transcenVisualLibrary(name))return null;
        if(!TranscenAllReturn.transcenGameLoader(loader)||type!=null&&!TranscenAllReturn.transcenRuntimeType(type)){TranscenAllReturn.transcenStartupType(name);return null;}
        byte[] result=transcenRewrite(loader,type,bytes);
        TRANSCEN_SEEN.add(new TranscenClassKey(loader,name));
        return result;
    }
    private static byte[] transcenRewrite(ClassLoader loader,Class<?> type,byte[] bytes){
        String ownName=new ClassReader(bytes).getClassName();
        if(ownName.startsWith("com/example/lessiertranscen/client/TranscenBossGuard")||ownName.startsWith("com/example/lessiertranscen/entity/TranscenBossRegistry")){
            try(var stream=loader.getResourceAsStream(ownName+".class")){if(stream!=null)return stream.readAllBytes();}catch(java.io.IOException failure){throw new IllegalStateException("Cannot restore own boss guard",failure);}
        }
        byte[] sans=HealthClampAgent.rewrite(bytes,new ClassReader(bytes).getClassName().replace('/','.'),loader);
        var reader=new ClassReader(sans==null?bytes:sans);var node=new ClassNode();reader.accept(node,0);boolean changed=sans!=null;
        for(var method:node.methods){
            if(node.name.equals("net/minecraft/world/level/entity/PersistentEntitySectionManager")&&(method.access&Opcodes.ACC_STATIC)==0&&(method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;)Z")||method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z"))&&!transcenHasHook(method,"transcenAllowAdd")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/entity/TranscenManifestation","transcenAllowAdd","(Lnet/minecraft/world/level/entity/EntityAccess;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/LevelRenderer")&&method.desc.equals("(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V")&&!transcenHasHook(method,"transcenSkyDirect")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)method.instructions.insertBefore(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/client/TranscenManifestVisual","transcenSkyDirect","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/server/MinecraftServer")&&method.desc.equals("(Ljava/util/function/BooleanSupplier;)V")&&(method.name.equals("tickServer")||method.name.equals("m_5705_"))&&!transcenHasHook(method,"transcenServer")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN){var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/entity/TranscenManifestation","transcenServer","(Lnet/minecraft/server/MinecraftServer;)V",false));method.instructions.insertBefore(instruction,patch);}changed=true;
            }
            if(node.name.equals("net/minecraft/server/MinecraftServer")&&method.desc.equals("()V")&&(method.name.equals("stopServer")||method.name.equals("m_7041_"))&&!transcenHasHook(method,"transcenEnd")){
                method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/entity/TranscenManifestation","transcenEnd","()V",false));changed=true;
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.desc.equals("F")&&(field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("com/example/lessiertranscen/entity/TranscenZombieAvatar"))){
                String rotation=switch(field.name){case "yRot","f_19857_"->"transcenYaw";case "xRot","f_19858_"->"transcenPitch";case "yHeadRot","f_20885_"->"transcenHead";case "yBodyRot","f_20883_"->"transcenBody";case "yRotO","f_19859_"->"transcenOldYaw";case "xRotO","f_19860_"->"transcenOldPitch";case "yHeadRotO","f_20886_"->"transcenOldHead";case "yBodyRotO","f_20884_"->"transcenOldBody";default->null;};
                if(rotation!=null){method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/TranscenTopology",rotation,"(Lnet/minecraft/world/entity/Entity;F)V",false));changed=true;}
            }
            if(node.name.equals("net/minecraft/client/gui/components/BossHealthOverlay")&&method.desc.equals("(Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)V")&&!transcenHasHook(method,"transcenPacket")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/entity/TranscenBossRegistry","transcenPacket","(Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/GameRenderer")&&method.desc.equals("(FJZ)V")&&!transcenHasHook(method,"transcenFrame")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)method.instructions.insertBefore(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/client/TranscenBossGuard","transcenFrame","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/client/gui/components/BossHealthOverlay")&&method.desc.equals("(Lnet/minecraft/client/gui/GuiGraphics;)V")&&!transcenHasHook(method,"transcenOffset")){
                for(var instruction:method.instructions.toArray())if(instruction instanceof IntInsnNode value&&value.operand==12){method.instructions.insert(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/client/TranscenBossGuard","transcenOffset","(I)I",false));changed=true;break;}
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.desc.startsWith("L")&&(
                field.owner.equals("net/minecraft/world/level/entity/EntityLookup")||field.owner.equals("net/minecraft/world/level/entity/EntityTickList")||field.owner.equals("net/minecraft/server/level/ChunkMap")||field.owner.equals("net/minecraft/world/level/entity/PersistentEntitySectionManager")||field.owner.equals("net/minecraft/server/level/ServerLevel")||field.owner.equals("net/minecraft/util/ClassInstanceMultiMap"))&&Set.of("byId","f_156807_","byUuid","f_156808_","active","f_156903_","entityMap","f_140150_","knownUuids","f_157491_","navigatingMobs","f_143246_","allInstances","f_13529_","byClass","f_13527_").contains(field.name)){
                var patch=new InsnList();patch.add(new InsnNode(Opcodes.DUP2));patch.add(new LdcInsnNode(field.name));
                patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/TranscenTopology","transcenStorage","(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;",false));
                patch.add(new InsnNode(Opcodes.SWAP));patch.add(new InsnNode(Opcodes.POP));patch.add(new TypeInsnNode(Opcodes.CHECKCAST,Type.getType(field.desc).getInternalName()));
                method.instructions.insertBefore(field,patch);changed=true;
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.GETFIELD&&field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("removalReason")||field.name.equals("f_146795_"))){
                var next=field.getNext();while(next!=null&&next.getOpcode()<0)next=next.getNext();
                if(next instanceof MethodInsnNode call&&call.owner.equals("net/minecraft/world/entity/Entity$RemovalReason")){
                    method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/TranscenTopology","transcenRemovalCheck","(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/entity/Entity$RemovalReason;",false));changed=true;
                }
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.owner.equals("net/minecraft/world/entity/Entity")){
                String handler=null;
                if(field.name.equals("removalReason")||field.name.equals("f_146795_"))handler="transcenRemoval";
                if(field.name.equals("levelCallback")||field.name.equals("f_146801_"))handler="transcenCallback";
                if(field.name.equals("isAddedToWorld"))handler="transcenAdded";
                if(field.name.equals("valid"))handler="transcenValid";
                if(field.name.equals("position")||field.name.equals("f_19825_"))handler="transcenPosition";
                if(field.name.equals("blockPosition")||field.name.equals("f_19826_"))handler="transcenBlockPosition";
                if(field.name.equals("chunkPosition")||field.name.equals("f_185933_"))handler="transcenChunkPosition";
                if(field.name.equals("bb")||field.name.equals("f_19828_"))handler="transcenBox";
                if(handler!=null){method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/TranscenTopology",handler,"(Lnet/minecraft/world/entity/Entity;"+field.desc+")V",false));changed=true;}
            }
            if((method.access&(Opcodes.ACC_STATIC|Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
            boolean health=method.desc.equals("()F")&&(method.name.equals("getHealth")||method.name.equals("m_21223_"));
            boolean dead=method.desc.equals("()Z")&&(method.name.equals("isDeadOrDying")||method.name.equals("m_21224_"));
            boolean alive=method.desc.equals("()Z")&&(method.name.equals("isAlive")||method.name.equals("m_6084_"));
            boolean tick=method.desc.equals("()V")&&(method.name.equals("tick")||method.name.equals("m_8119_")||method.name.equals("m_8119_Z"));
            if(node.name.equals("net/minecraft/world/entity/LivingEntity")&&method.desc.equals("(Lnet/minecraft/world/damagesource/DamageSource;F)V")&&(method.name.equals("actuallyHurt")||method.name.equals("m_6475_"))){
                boolean found=false;for(var insn:method.instructions.toArray())if(insn instanceof MethodInsnNode call&&call.name.equals("absorbKarmaDamage"))found=true;
                if(!found)for(var insn:method.instructions.toArray())if(insn instanceof MethodInsnNode call&&(call.name.equals("getAbsorptionAmount")||call.name.equals("m_6103_"))){
                    AbstractInsnNode before=insn.getPrevious();while(before!=null&&!(before instanceof VarInsnNode load&&load.getOpcode()==Opcodes.FLOAD&&load.var==2))before=before.getPrevious();
                    if(before!=null){var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.FLOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/EngenderHooks","absorbKarmaDamage","(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F",false));patch.add(new VarInsnNode(Opcodes.FSTORE,2));method.instructions.insertBefore(before,patch);changed=true;}break;
                }
            }
            if(!health&&!dead&&!alive&&!tick)continue;
            if(health&&node.name.equals("com/example/lessiertranscen/entity/TranscenZombieAvatar")){
                method.instructions.clear();method.tryCatchBlocks.clear();if(method.localVariables!=null)method.localVariables.clear();
                method.instructions.add(new VarInsnNode(Opcodes.ALOAD,0));method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/TranscenNative","read","(Ljava/lang/Object;)I",false));method.instructions.add(new InsnNode(Opcodes.I2F));method.instructions.add(new InsnNode(Opcodes.FRETURN));changed=true;continue;
            }
            String handler=health?"transcenReported":dead?"transcenDead":alive?"transcenAlive":"transcenTick";
            boolean present=false;for(var insn:method.instructions.toArray())if(insn instanceof MethodInsnNode call&&call.owner.equals("com/example/lessiertranscen/nativecore/TranscenWeave")&&call.name.equals(handler))present=true;
            if(present)continue;
            if(tick){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/TranscenWeave",handler,"(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);
            }else for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==(health?Opcodes.FRETURN:Opcodes.IRETURN)){
                var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new InsnNode(Opcodes.SWAP));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/TranscenWeave",handler,health?"(Ljava/lang/Object;F)F":"(Ljava/lang/Object;Z)Z",false));method.instructions.insertBefore(instruction,patch);
            }
            changed=true;
        }
        changed|=TranscenAllReturn.transcenGuard(node);
        if(!changed)return null;
        var writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);node.accept(writer);return writer.toByteArray();
    }
    private static boolean transcenHasHook(MethodNode method,String name){for(var instruction:method.instructions)if(instruction instanceof MethodInsnNode call&&call.owner.startsWith("com/example/lessiertranscen/")&&call.name.equals(name))return true;return false;}
}
