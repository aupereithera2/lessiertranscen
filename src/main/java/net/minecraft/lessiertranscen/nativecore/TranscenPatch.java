package net.minecraft.lessiertranscen.nativecore;
import net.minecraft.lessiertranscen.entity.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import net.minecraft.world.entity.*;

/** MC health/death contracts and the separately switchable CFLH allReturn. */
public final class TranscenPatch {
    private static volatile boolean transcenInstalled;
    private record TranscenClassKey(ClassLoader loader,String name){}
    private static final Set<TranscenClassKey> TRANSCEN_SEEN=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.CompletableFuture<Void> TRANSCEN_BOOT=new java.util.concurrent.CompletableFuture<>();
    public static final void transcenAwait(){
        try{TRANSCEN_BOOT.join();}catch(Throwable failure){TranscenDefense.transcenFatal("await mandatory defense readiness",failure);}
    }
    private static final Set<Class<?>> TRANSCEN_READY=Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final Set<Class<?>> TRANSCEN_SKIP_RETRANSFORM=Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private TranscenPatch(){}
    public static final synchronized void transcenStart(){
        if(transcenInstalled)return;
        try{
        TranscenDefense.transcenOpen();TranscenDefense.transcenPhase("INDEXING");
        // Resolve ASM and handler classes before enabling the recursive VM class-load callback.
        new ClassNode();new ClassWriter(0);new InsnList();TranscenAllReturn.transcenPrepare();Class.forName("net.minecraft.lessiertranscen.boot.TranscenKlassGuard");Class.forName("net.minecraft.lessiertranscen.boot.UnsafeInterceptor");Class.forName("net.minecraft.lessiertranscen.entity.TranscenTrace");Class.forName("net.minecraft.lessiertranscen.entity.TranscenClosure");Class.forName("net.minecraft.lessiertranscen.entity.TranscenMirrors");Class.forName("net.minecraft.lessiertranscen.entity.TranscenDissolution");Class.forName("net.minecraft.lessiertranscen.entity.TranscenSight");Class.forName("net.minecraft.lessiertranscen.entity.TranscenSightCalls");Class.forName("net.minecraft.lessiertranscen.entity.TranscenEntityCalls");Class.forName("net.minecraft.lessiertranscen.entity.TranscenLivingIndex");Class.forName("net.minecraft.lessiertranscen.entity.TranscenAuthority");Class.forName("net.minecraft.lessiertranscen.nativecore.TranscenProvenance");Class.forName("net.minecraft.lessiertranscen.nativecore.TranscenCustomHealth");
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(TranscenNative.class);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(TranscenTopology.class);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(TranscenAnchor.class);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(TranscenPresence.class);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(net.minecraft.lessiertranscen.boot.TranscenKlassGuard.class);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(net.minecraft.lessiertranscen.boot.UnsafeInterceptor.class);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(TranscenEntityCalls.class);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.protectClassMetadata(TranscenSightCalls.class);
        TranscenFrameRepair.transcenWarm();TranscenConstruction.transcenWarm();
        if(!TranscenNative.install(TranscenPatch.class))throw new IllegalStateException("Native class-load health protection unavailable");
        transcenInstalled=true;TranscenDefense.transcenPhase("NATIVE_INSTALLED");transcenRequired(Entity.class);transcenEnsure(net.minecraft.world.entity.monster.Zombie.class);transcenEnsure(LivingEntity.class);transcenRequired(net.minecraft.network.syncher.SynchedEntityData.class);transcenRequired(net.minecraft.world.level.entity.EntityTickList.class);
        HealthClampAgent.startJvmtiSweep();
        var loaded=TranscenNative.loadedClasses();
        if(loaded==null)throw new IllegalStateException("JVMTI loaded-class enumeration failed");
        transcenVerifyOwnLoaded(loaded);
        TranscenDefense.transcenEvent("LOADED_CLASSES","count="+loaded.length);
        for(var type:loaded){String name=type.getName();if(name.equals("net.minecraft.client.renderer.entity.EntityRenderDispatcher")||name.equals("net.minecraft.client.renderer.GameRenderer")||name.equals("net.minecraft.client.gui.components.BossHealthOverlay")||name.equals("net.minecraft.server.MinecraftServer")||name.equals("net.minecraft.client.renderer.LevelRenderer")||name.equals("net.minecraft.world.level.entity.PersistentEntitySectionManager")||name.equals("net.minecraft.world.level.entity.TransientEntitySectionManager")||name.equals("net.minecraft.world.level.entity.LevelEntityGetterAdapter")||name.equals("net.minecraftforge.client.gui.overlay.ForgeGui")||name.equals("net.minecraft.client.renderer.entity.LivingEntityRenderer")||name.equals("net.minecraft.world.level.entity.EntityLookup")||name.equals("net.minecraft.world.level.entity.EntitySection")||name.equals("net.minecraft.world.level.entity.EntitySectionStorage")||name.equals("net.minecraft.util.ClassInstanceMultiMap")||name.equals("net.minecraft.client.multiplayer.ClientLevel")||name.equals("net.minecraft.server.level.ServerLevel")||name.equals("net.minecraft.world.level.Level")||name.equals("net.minecraft.world.level.chunk.LevelChunk")||name.equals("net.minecraft.world.level.chunk.LevelChunkSection")||name.equals("net.minecraft.world.BossEvent")||name.equals("net.minecraft.server.level.ServerBossEvent")||name.equals("net.minecraft.commands.arguments.selector.EntitySelector")||name.equals("net.minecraftforge.server.command.EntityCommand")||name.equals("net.minecraftforge.server.command.EntityCommand$EntityListCommand"))transcenRequired(type);}
        TranscenDefense.transcenPhase("PREPARING_CLASSES");
        net.minecraft.lessiertranscen.boot.AliceHotSpot.spawnNativeDaemon("LessierTranscen-class-guards",()->{try{transcenRecheck(loaded);ConstMethodPatcher.neuterKakikuHotspots(TranscenNative.loadedClasses());TranscenRefScrubber.warmupIndex();TranscenDefense.transcenPhase("READY");TRANSCEN_BOOT.complete(null);}catch(Throwable failure){TRANSCEN_BOOT.completeExceptionally(failure);TranscenDefense.transcenFatal("prepare mandatory class guards",failure);}},Thread.NORM_PRIORITY-1);
        }catch(Throwable failure){TranscenDefense.transcenFatal("install mandatory native/class guards",failure);}
    }
    private static final byte[] transcenReadCleanOwnBytes(ClassLoader loader,String ownName){
        String res=ownName+".class";
        ClassLoader ownLoader=TranscenPatch.class.getClassLoader();
        try(var stream=ownLoader!=null?ownLoader.getResourceAsStream(res):null){
            if(stream!=null)return stream.readAllBytes();
        }catch(Throwable ignored){}
        if(loader!=null&&loader!=ownLoader){
            try(var stream=loader.getResourceAsStream(res)){
                if(stream!=null)return stream.readAllBytes();
            }catch(Throwable ignored){}
        }
        return null;
    }
    private static final void transcenVerifyOwnLoaded(Class<?>[] loaded){
        for(Class<?> type:loaded){
            if(type==null||type.isArray()||type.isPrimitive()||type.isInterface()||type.isHidden())continue;
            String name=type.getName();
            if(!name.startsWith("net.minecraft.lessiertranscen.")||name.contains("/0x")||name.contains("+0x")||name.contains("$$Lambda")||name.contains("$Lambda$"))continue;
            boolean tampered=false;
            try{
                for(long m:net.minecraft.lessiertranscen.boot.AliceHotSpot.listMethods(type)){
                    String mn=net.minecraft.lessiertranscen.boot.AliceHotSpot.getMethodName(m);
                    if(mn!=null&&(mn.startsWith("handler$")||mn.startsWith("redirect$")||mn.startsWith("modifyArg$")||mn.startsWith("modifyVariable$")||mn.startsWith("wrapOperation$")||mn.startsWith("localvar$"))){
                        tampered=true;break;
                    }
                }
            }catch(Throwable ignored){}
            if(tampered){
                byte[] clean=transcenReadCleanOwnBytes(type.getClassLoader(),name.replace('.','/'));
                if(clean!=null)TranscenNative.redefine(type,clean);
            }
        }
    }
    private static final void transcenRequired(Class<?> type){
        TranscenDefense.transcenEvent("CLASS_BEGIN",TranscenDefense.transcenType(type));
        if(!TranscenFrameRepair.transcenSingle(type))throw new IllegalStateException("Required class guard failed: "+TranscenDefense.transcenType(type)+"; "+TranscenNative.retransformFailure());
        TranscenDefense.transcenEvent("CLASS_READY",TranscenDefense.transcenType(type));
    }
    private static final void transcenRecheck(Class<?>[] loaded){
        TranscenCustomHealth.scanLoaded(loaded);
        int protectedClasses=0;var batch=new ArrayList<Class<?>>();
        for(var type:loaded){

            String name=type.getName();
            if(TranscenAllReturn.transcenVisualLibrary(name)){
                TranscenDefense.transcenDetail("GECKOLIB_COMPAT_SKIP",name);continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(type.getClassLoader(),name.replace('.','/'))))continue;
            if(type.isArray()||type.isPrimitive()||type.isHidden()||type.getClassLoader()==null||name.contains("/0x")||name.contains("+0x")||name.startsWith("java.")||name.startsWith("jdk.")||name.startsWith("sun.")||name.startsWith("com.sun.")||name.startsWith("cpw.")||(name.startsWith("net.minecraftforge.")&&!name.startsWith("net.minecraftforge.server.command."))||name.startsWith("org.spongepowered.")||name.startsWith("org.objectweb.")||name.startsWith("com.ibm.icu.")||name.startsWith("it.unimi.dsi.")||name.startsWith("com.github.tartaricacid.touhoulittlemaid.libs.")||name.startsWith("net.minecraft.lessiertranscen."))continue;
            if(!transcenModernType(type))continue;
            if(TranscenAllReturn.transcenForeign(name.replace('.','/'))){
                TranscenRecords.transcenPrepare(type);
                batch.add(type);if(batch.size()==64){protectedClasses+=transcenBatch(batch);batch.clear();}continue;
            }
            try(var stream=type.getResourceAsStream("/"+name.replace('.','/')+".class")){
                if(stream==null){TranscenDefense.transcenDetail("INSPECT_NO_RESOURCE",TranscenDefense.transcenType(type));continue;}var node=new ClassNode();new ClassReader(stream.readAllBytes()).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                boolean needsRewrite=false;
                for(var method:node.methods){
                    for(var instruction:method.instructions){
                        if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&((field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("position")||field.name.equals("f_19825_")||field.name.equals("deltaMovement")||field.name.equals("f_19827_")||field.name.equals("removalReason")||field.name.equals("f_146795_")||field.name.equals("levelCallback")||field.name.equals("f_146801_")||field.name.equals("canUpdate")))||(field.desc.equals("D")&&(field.name.equals("f_19854_")||field.name.equals("f_19855_")||field.name.equals("f_19856_")||field.name.equals("f_19790_")||field.name.equals("f_19791_")||field.name.equals("f_19792_")||((field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity"))&&(field.name.equals("xo")||field.name.equals("yo")||field.name.equals("zo")||field.name.equals("xOld")||field.name.equals("yOld")||field.name.equals("zOld")))))||(field.owner.equals("net/minecraft/world/entity/LivingEntity")&&(field.name.equals("hurtTime")||field.name.equals("f_20916_")||field.name.equals("hurtDuration")||field.name.equals("f_20917_")||field.name.equals("deathTime")||field.name.equals("f_20919_")||field.name.equals("dead")||field.name.equals("f_20890_"))))) {
                            needsRewrite=true;break;
                        }
                        if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.GETFIELD&&field.desc.equals("I")&&((field.owner.equals("net/minecraft/world/entity/LivingEntity")&&(field.name.equals("hurtTime")||field.name.equals("deathTime")))||field.name.equals("f_20916_")||field.name.equals("f_20919_"))){
                            needsRewrite=true;break;
                        }
                        if(instruction instanceof MethodInsnNode call&&(call.getOpcode()==Opcodes.INVOKEVIRTUAL||call.getOpcode()==Opcodes.INVOKEINTERFACE||call.getOpcode()==Opcodes.INVOKESTATIC)&&HealthClampAgent.isWatchedCall(call.owner,call.name,call.desc)){
                            needsRewrite=true;break;
                        }
                    }
                    if(needsRewrite)break;
                }
                if(needsRewrite)batch.add(type);
            }catch(java.io.IOException|RuntimeException failure){throw new IllegalStateException("Cannot inspect mandatory entity writes in "+TranscenDefense.transcenType(type),failure);}
            if(batch.contains(type))TranscenRecords.transcenPrepare(type);
            if(batch.size()>=64){protectedClasses+=transcenBatch(batch);batch.clear();}
        }
        protectedClasses+=transcenBatch(batch);
        
    }
    private static final int transcenBatch(List<Class<?>> batch){
        if(batch.isEmpty())return 0;
        long started=System.nanoTime();
        for(var type:batch)TranscenDefense.transcenDetail("BATCH_MEMBER",TranscenDefense.transcenType(type));
        if(TranscenFrameRepair.transcenBatch(batch.toArray(Class<?>[]::new))){TranscenDefense.transcenEvent("BATCH_READY","count="+batch.size()+" elapsedMs="+(System.nanoTime()-started)/1_000_000L);return batch.size();}
        TranscenDefense.transcenEvent("BATCH_FAILED","count="+batch.size()+" error="+TranscenNative.retransformFailure()+"; checking individual classes");
        int changed=0;for(var type:batch){TranscenDefense.transcenEvent("RETRY_CLASS",TranscenDefense.transcenType(type));if(TranscenFrameRepair.transcenSingle(type))changed++;else throw new IllegalStateException("Cannot prepare existing class guard: "+TranscenDefense.transcenType(type)+"; "+TranscenNative.retransformFailure());}
        return changed;
    }
    public static final void transcenEnsure(Class<?> type){
        if(!transcenInstalled)return;
        try{for(Class<?> c=type;c!=null&&LivingEntity.class.isAssignableFrom(c);c=c.getSuperclass())if(!TRANSCEN_READY.contains(c)){
            if(ConstMethodPatcher.isClassNeutered(c)){TRANSCEN_READY.add(c);continue;}
            if(c.isHidden()||!TranscenNative.isModifiable(c)){
                String cn=c.getName();
                boolean trueHidden=cn.contains("+0x")||cn.contains("/0x");
                if(!cn.startsWith("net.minecraft.")&&!cn.startsWith("net.minecraft.lessiertranscen.")){
                    if(!trueHidden&&!TRANSCEN_SKIP_RETRANSFORM.contains(c)){
                        if(TranscenFrameRepair.transcenSingle(c)){
                            TRANSCEN_READY.add(c);
                            continue;
                        }
                        TRANSCEN_SKIP_RETRANSFORM.add(c);
                    }
                    if(TranscenAllReturn.transcenActive){
                        ConstMethodPatcher.neuterEntityClass(c);
                        TRANSCEN_READY.add(c);
                    }
                }
                continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(c.getClassLoader(),c.getName().replace('.','/')))){TRANSCEN_READY.add(c);continue;}
            transcenRequired(c);TRANSCEN_READY.add(c);
        }}catch(Throwable failure){TranscenDefense.transcenFatal("prepare entity health contract: "+TranscenDefense.transcenType(type),failure);}
    }
    public static final float transcenReported(Object value,float reported){
        if(value instanceof TranscenAvatarContract)return TranscenNative.read(value);
        return value instanceof LivingEntity living?EngenderHooks.clampHealth(living,TranscenSeverance.transcenClampedHealth(living,reported)):TranscenZeroBars.transcenHud(value,reported);
    }
    public static final boolean transcenDead(Object value,boolean reported){return EngenderHooks.custom_isDeadOrDyingReturn(reported,value)||value instanceof LivingEntity living&&TranscenSeverance.transcenMarked(living);}
    public static final boolean transcenAlive(Object value,boolean reported){return EngenderHooks.custom_isAliveReturn(reported,value)&&!(value instanceof LivingEntity living&&TranscenSeverance.transcenMarked(living));}
    public static final boolean transcenTick(Object value){if(TranscenClosure.transcenStopped(value))return false;return value instanceof net.minecraft.world.entity.player.Player player&&(player instanceof net.minecraft.server.level.ServerPlayer||player.isLocalPlayer())||!(value instanceof Entity entity)||!TranscenSeverance.transcenMarkedEntity(entity)&&!TranscenAnnihilation.transcenDoomed(entity);}
    private static final boolean transcenModernType(Class<?> type){
        String resource=type.getName().replace('.','/')+".class";
        try(var stream=type.getClassLoader()==null?ClassLoader.getSystemResourceAsStream(resource):type.getClassLoader().getResourceAsStream(resource)){
            if(stream==null)return false;
            byte[] header=stream.readNBytes(8);
            return header.length>=8&&((((header[6]&0xFF)<<8)|(header[7]&0xFF))>=50);
        }catch(Exception ignored){return false;}
    }
    public static final byte[] transcenPatch(ClassLoader loader,Class<?> type,byte[] bytes){
        TranscenFrameRepair.transcenCaptureInput(loader,type,bytes);
        if(TranscenRecords.transcenCapture(type,bytes))return TranscenConstruction.transcenFinish(null,bytes,loader,type);
        String name=new ClassReader(bytes).getClassName();
        boolean foreignHidden=((type!=null&&type.isHidden())||name.contains("+0x")||name.contains("/0x"))&&!name.startsWith("net/minecraft/lessiertranscen/");
        long started=System.nanoTime();
        TranscenDefense.transcenDetail("PATCH_BEGIN","name="+name+" redefine="+(type!=null)+" loader="+loader+" bytes="+bytes.length);
        byte[] result;
        if(foreignHidden){
            try{
                byte[] normalized=TranscenFrameRepair.transcenNormalize(loader,type,bytes);
                result=transcenRewrite(loader,type,normalized);
                if(result==null&&normalized!=bytes)result=normalized;
            }catch(Throwable failure){
                TranscenDefense.transcenDetail("HIDDEN_PATCH_SKIP","name="+name+" cause="+failure);
                return TranscenConstruction.transcenFinish(null,bytes,loader,type);
            }
        }else{
            byte[] normalized=TranscenFrameRepair.transcenNormalize(loader,type,bytes);
            result=transcenRewrite(loader,type,normalized);
            if(result==null&&normalized!=bytes)result=normalized;
        }
        TRANSCEN_SEEN.add(new TranscenClassKey(loader,name));
        TranscenDefense.transcenDetail("PATCH_END","name="+name+" changed="+(result!=null)+" elapsedUs="+(System.nanoTime()-started)/1000L);
        return TranscenConstruction.transcenFinish(result,bytes,loader,type);
    }
    public static final void transcenTransformFailed(String name,ClassLoader loader,Class<?> type,Throwable failure){
        TranscenDefense.transcenFatal("native ClassFileLoadHook name="+name+" loader="+loader+" type="+TranscenDefense.transcenType(type),failure);
    }
    private static final byte[] transcenRewrite(ClassLoader loader,Class<?> type,byte[] bytes){
        String ownName=new ClassReader(bytes).getClassName();
        if(TranscenAllReturn.transcenVisualLibrary(ownName))return null;
        if(ownName.startsWith("net/minecraft/lessiertranscen/")){
            if(ownName.contains("/0x")||ownName.contains("+0x")||ownName.contains("$$Lambda")||ownName.contains("$Lambda$"))return null;
            byte[] clean=transcenReadCleanOwnBytes(loader,ownName);
            return clean!=null&&!java.util.Arrays.equals(bytes,clean)?clean:null;
        }
        byte[] sans=HealthClampAgent.rewrite(bytes,new ClassReader(bytes).getClassName().replace('/','.'),loader);
        var reader=new ClassReader(sans==null?bytes:sans);var node=new ClassNode();reader.accept(node,0);boolean changed=sans!=null;
        for(var method:node.methods){
            if(TranscenAllReturn.transcenForeign(node.name)&&TranscenAllReturn.transcenGameLoader(loader)&&(method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))==0&&!method.name.startsWith("<")&&Type.getReturnType(method.desc).getSort()==Type.VOID&&!transcenHasHook(method,"transcenFinalizing")){
                // A static reinsertion helper has no receiver: inspect its object arguments too.
                var slots=new ArrayList<Integer>();int slot=0;if((method.access&Opcodes.ACC_STATIC)==0){slots.add(0);slot=1;}
                for(var argument:Type.getArgumentTypes(method.desc)){if(argument.getSort()==Type.OBJECT||argument.getSort()==Type.ARRAY)slots.add(slot);slot+=argument.getSize();}
                var patch=new InsnList();for(int argument:slots){var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,argument));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenClosure","transcenFinalizing","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));}if(!slots.isEmpty()){method.instructions.insert(patch);changed=true;}
            }
            if(node.name.equals("net/minecraft/network/syncher/SynchedEntityData")&&method.desc.equals("(Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;")&&!transcenHasHook(method,"transcenItem")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenDissolution","transcenItem","(Ljava/lang/Object;Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;",false));patch.add(new InsnNode(Opcodes.DUP));patch.add(new JumpInsnNode(Opcodes.IFNULL,resume));patch.add(new InsnNode(Opcodes.ARETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{"net/minecraft/network/syncher/SynchedEntityData$DataItem"}));patch.add(new InsnNode(Opcodes.POP));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/entity/EntityRenderDispatcher")
                    &&method.desc.equals("(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
                    &&(method.name.equals("render")||method.name.equals("m_114384_"))){
                transcenInstallRenderer(method);changed=true;continue;
            }
            if(node.name.equals("net/minecraftforge/client/gui/overlay/ForgeGui")&&method.desc.equals("(Lnet/minecraft/client/gui/GuiGraphics;F)V")&&(method.name.equals("render")||method.name.equals("m_280421_"))&&!transcenHasHook(method,"transcenRender")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.FLOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenVanillaHud","transcenRender","(Lnet/minecraft/client/gui/Gui;Lnet/minecraft/client/gui/GuiGraphics;F)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/entity/LivingEntityRenderer")&&method.desc.equals("(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")){
                if(!transcenHasHook(method,"transcenTint")){
                    var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenAnnihilation","transcenTint","(Lnet/minecraft/world/entity/LivingEntity;)V",false));method.instructions.insert(patch);changed=true;
                }
                if(!transcenHasHook(method,"afterRenderPre")){
                    for(var insn:method.instructions.toArray()){
                        if(insn instanceof MethodInsnNode call&&call.owner.equals("net/minecraftforge/eventbus/api/IEventBus")&&call.name.equals("post")&&call.desc.equals("(Lnet/minecraftforge/eventbus/api/Event;)Z")){
                            var after=new InsnList();after.add(new VarInsnNode(Opcodes.ALOAD,1));after.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenClientDefense","afterRenderPre","(ZLnet/minecraft/world/entity/LivingEntity;)Z",false));method.instructions.insert(call,after);changed=true;break;
                        }
                    }
                }
            }
            if(node.name.equals("net/minecraft/client/renderer/entity/LivingEntityRenderer")&&method.desc.equals("(Lnet/minecraft/world/entity/LivingEntity;F)I")&&(method.name.equals("getOverlayCoords")||method.name.equals("m_115338_"))&&!transcenHasHook(method,"shouldForceCleanOverlay")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenClientDefense","shouldForceCleanOverlay","(Lnet/minecraft/world/entity/LivingEntity;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new FieldInsnNode(Opcodes.GETSTATIC,"net/minecraft/lessiertranscen/client/TranscenClientDefense","CLEAN_OVERLAY","I"));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/multiplayer/ClientLevel")&&method.desc.equals("(ILnet/minecraft/world/entity/Entity$RemovalReason;)V")&&(method.name.equals("removeEntity")||method.name.equals("m_171642_"))&&!transcenHasHook(method,"allowClientRemove")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ILOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenClientDefense","allowClientRemove","(Lnet/minecraft/client/multiplayer/ClientLevel;I)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/entity/EntitySectionStorage")&&method.desc.equals("(J)V")&&(method.name.equals("remove")||method.name.equals("m_156897_"))&&!transcenHasHook(method,"transcenSectionRemoveAllowed")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.LLOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenTopology","transcenSectionRemoveAllowed","(Lnet/minecraft/world/level/entity/EntitySectionStorage;J)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            boolean banHook=(method.access&Opcodes.ACC_STATIC)==0&&(
                ((node.name.equals("net/minecraft/world/level/entity/EntityLookup")||node.name.equals("net/minecraft/world/level/entity/EntitySection"))&&method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;)V")&&(method.name.equals("add")||method.name.equals("m_156814_")||method.name.equals("m_156833_")))
                ||(node.name.equals("net/minecraft/util/ClassInstanceMultiMap")&&method.desc.equals("(Ljava/lang/Object;)Z")&&method.name.equals("add"))
                ||(node.name.equals("net/minecraft/client/multiplayer/ClientLevel")&&method.desc.equals("(ILnet/minecraft/world/entity/Entity;)V")&&(method.name.equals("addEntity")||method.name.equals("m_104739_"))));
            if(node.name.equals("net/minecraft/world/level/entity/EntityTickList")&&method.desc.equals("(Lnet/minecraft/world/entity/Entity;)V")&&(method.name.equals("add")||method.name.equals("m_156908_")))banHook=true;
            if(node.name.equals("net/minecraft/world/entity/LivingEntity")&&method.name.equals("<init>")&&!transcenHasHook(method,"register")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN){
                    var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenLivingIndex","register","(Lnet/minecraft/world/entity/LivingEntity;)V",false));
                    method.instructions.insertBefore(instruction,patch);
                }
                changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/LevelRenderer")&&(method.name.equals("renderLevel")||method.name.equals("m_109599_"))&&!transcenHasHook(method,"transcenFrame")){
                method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenClientClosure","transcenFrame","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/LevelRenderer")&&(method.name.equals("renderLevel")||method.name.equals("m_109599_"))&&method.desc.equals("(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V")&&!transcenHasHook(method,"renderAllMissing")){
                boolean seenEntityRender=false;
                for(var instruction:method.instructions.toArray()){
                    if(instruction instanceof MethodInsnNode call){
                        if(call.name.equals("renderEntity")||call.name.equals("m_109517_")){seenEntityRender=true;continue;}
                        if(seenEntityRender&&call.owner.equals("net/minecraft/client/renderer/MultiBufferSource$BufferSource")&&(call.name.equals("endBatch")||call.name.equals("m_109912_"))&&call.desc.equals("(Lnet/minecraft/client/renderer/RenderType;)V")){
                            var patch=new InsnList();
                            patch.add(new VarInsnNode(Opcodes.ALOAD,1));
                            patch.add(new VarInsnNode(Opcodes.FLOAD,2));
                            patch.add(new VarInsnNode(Opcodes.ALOAD,6));
                            patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenDirectRenderer","renderAllMissing","(Lcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/client/Camera;)V",false));
                            method.instructions.insert(call,patch);
                            changed=true;break;
                        }
                    }
                }
            }
            if(banHook&&!transcenHasHook(method,"transcenClosureGate")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,node.name.equals("net/minecraft/client/multiplayer/ClientLevel")?2:1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenClosure","transcenClosureGate","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));if(method.desc.endsWith("Z"))patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(method.desc.endsWith("Z")?Opcodes.IRETURN:Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(banHook&&!transcenHasHook(method,"transcenRefuse")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,node.name.equals("net/minecraft/client/multiplayer/ClientLevel")?2:1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenAnnihilation","transcenRefuse","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));if(method.desc.endsWith("Z"))patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(method.desc.endsWith("Z")?Opcodes.IRETURN:Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/entity/PersistentEntitySectionManager")&&(method.access&Opcodes.ACC_STATIC)==0&&(method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;)Z")||method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z"))&&!transcenHasHook(method,"transcenAllowAdd")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenManifestation","transcenAllowAdd","(Lnet/minecraft/world/level/entity/EntityAccess;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/LevelRenderer")&&method.desc.equals("(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V")&&!transcenHasHook(method,"transcenSkyDirect")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)method.instructions.insertBefore(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenManifestVisual","transcenSkyDirect","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/server/level/ServerLevel")&&method.desc.equals("(Ljava/util/function/BooleanSupplier;)V")&&(method.name.equals("tick")||method.name.equals("m_8793_"))&&!transcenHasHook(method,"transcenEnsureTicked")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN){var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenAnchor","transcenEnsureTicked","(Lnet/minecraft/world/level/Level;)V",false));method.instructions.insertBefore(instruction,patch);}changed=true;
            }
            if(node.name.equals("net/minecraft/client/multiplayer/ClientLevel")&&method.desc.equals("()V")&&(method.name.equals("tickEntities")||method.name.equals("m_104804_"))&&!transcenHasHook(method,"transcenEnsureTicked")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN){var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenAnchor","transcenEnsureTicked","(Lnet/minecraft/world/level/Level;)V",false));method.instructions.insertBefore(instruction,patch);}changed=true;
            }
            if(node.name.equals("net/minecraft/server/MinecraftServer")&&method.desc.equals("(Ljava/util/function/BooleanSupplier;)V")&&(method.name.equals("tickServer")||method.name.equals("m_5705_"))&&!transcenHasHook(method,"transcenServer")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN){var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenManifestation","transcenServer","(Lnet/minecraft/server/MinecraftServer;)V",false));method.instructions.insertBefore(instruction,patch);}changed=true;
            }
            if(node.name.equals("net/minecraft/server/MinecraftServer")&&method.desc.equals("()V")&&(method.name.equals("stopServer")||method.name.equals("m_7041_"))&&!transcenHasHook(method,"transcenEnd")){
                method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenManifestation","transcenEnd","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/Level")&&method.desc.equals("(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z")&&(method.name.equals("setBlock")||method.name.equals("m_6933_"))&&!transcenHasHook(method,"blockLevelSet")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.ALOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/block/EternalIceBlock","blockLevelSet","(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/chunk/LevelChunk")&&method.desc.equals("(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;")&&(method.name.equals("setBlockState")||method.name.equals("m_6978_"))&&!transcenHasHook(method,"blockChunkSet")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.ALOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/block/EternalIceBlock","blockChunkSet","(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.ACONST_NULL));patch.add(new InsnNode(Opcodes.ARETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/chunk/LevelChunkSection")&&method.desc.equals("(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;")&&(method.name.equals("setBlockState")||method.name.equals("m_62991_"))&&!transcenHasHook(method,"blockSectionSet")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ILOAD,1));patch.add(new VarInsnNode(Opcodes.ILOAD,2));patch.add(new VarInsnNode(Opcodes.ILOAD,3));patch.add(new VarInsnNode(Opcodes.ALOAD,4));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/block/EternalIceBlock","blockSectionSet","(Lnet/minecraft/world/level/chunk/LevelChunkSection;IIILnet/minecraft/world/level/block/state/BlockState;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.ACONST_NULL));patch.add(new InsnNode(Opcodes.ARETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if((node.name.equals("net/minecraft/server/level/ServerBossEvent")||node.name.equals("net/minecraft/world/BossEvent"))&&method.desc.equals("(F)V")&&(method.name.equals("setProgress")||method.name.equals("m_142711_"))&&!transcenHasHook(method,"clampProgress")){
                var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.FLOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenBossSync","clampProgress","(Lnet/minecraft/world/BossEvent;F)F",false));patch.add(new VarInsnNode(Opcodes.FSTORE,1));method.instructions.insert(patch);changed=true;
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.desc.equals("F")&&(field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/monster/Zombie"))){
                String rotation=switch(field.name){case "yRot","f_19857_"->"transcenYaw";case "xRot","f_19858_"->"transcenPitch";case "yHeadRot","f_20885_"->"transcenHead";case "yBodyRot","f_20883_"->"transcenBody";case "yRotO","f_19859_"->"transcenOldYaw";case "xRotO","f_19860_"->"transcenOldPitch";case "yHeadRotO","f_20886_"->"transcenOldHead";case "yBodyRotO","f_20884_"->"transcenOldBody";default->null;};
                if(rotation!=null){method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenTopology",rotation,"(Lnet/minecraft/world/entity/Entity;F)V",false));changed=true;}
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&(field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/monster/Zombie"))){
                String handler=null;
                if(field.desc.equals("I")&&(field.name.equals("hurtTime")||field.name.equals("f_20916_")))handler="transcenHurtTime";
                else if(field.desc.equals("I")&&(field.name.equals("hurtDuration")||field.name.equals("f_20917_")))handler="transcenHurtDuration";
                else if(field.desc.equals("I")&&(field.name.equals("deathTime")||field.name.equals("f_20919_")))handler="transcenDeathTime";
                else if(field.desc.equals("Z")&&(field.name.equals("dead")||field.name.equals("f_20890_")))handler="transcenDeadField";
                if(handler!=null){method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenTopology",handler,"(Lnet/minecraft/world/entity/LivingEntity;"+field.desc+")V",false));changed=true;}
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.GETFIELD&&field.desc.equals("I")){
                boolean livingOwner=field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/Mob")||field.owner.equals("net/minecraft/world/entity/PathfinderMob")||field.owner.equals("net/minecraft/world/entity/monster/Zombie");
                String readHandler=null;
                if(field.name.equals("f_20919_")||(livingOwner&&field.name.equals("deathTime")))readHandler="readDeathTime";
                else if(field.name.equals("f_20916_")||(livingOwner&&field.name.equals("hurtTime")))readHandler="readHurtTime";
                if(readHandler!=null){method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenEntityCalls",readHandler,"(Ljava/lang/Object;)I",false));changed=true;}
            }
            if(node.name.equals("net/minecraft/client/gui/components/BossHealthOverlay")&&method.desc.equals("(Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)V")&&!transcenHasHook(method,"transcenPacket")){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenBossRegistry","transcenPacket","(Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/GameRenderer")&&method.desc.equals("(FJZ)V")&&!transcenHasHook(method,"transcenFrame")){
                for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)method.instructions.insertBefore(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenBossGuard","transcenFrame","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/client/gui/components/BossHealthOverlay")&&method.desc.equals("(Lnet/minecraft/client/gui/GuiGraphics;)V")&&!transcenHasHook(method,"transcenOffset")){
                for(var instruction:method.instructions.toArray())if(instruction instanceof IntInsnNode value&&value.operand==12){method.instructions.insert(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/TranscenBossGuard","transcenOffset","(I)I",false));changed=true;break;}
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.desc.startsWith("L")&&(
                field.owner.equals("net/minecraft/world/level/entity/EntityLookup")||field.owner.equals("net/minecraft/world/level/entity/EntityTickList")||field.owner.equals("net/minecraft/server/level/ChunkMap")||field.owner.equals("net/minecraft/world/level/entity/PersistentEntitySectionManager")||field.owner.equals("net/minecraft/world/level/entity/EntitySectionStorage")||field.owner.equals("net/minecraft/world/level/entity/EntitySection")||field.owner.equals("net/minecraft/server/level/ServerLevel")||field.owner.equals("net/minecraft/util/ClassInstanceMultiMap"))&&Set.of("byId","f_156807_","byUuid","f_156808_","active","f_156903_","entityMap","f_140150_","knownUuids","f_157491_","visibleEntityStorage","f_157494_","sectionStorage","f_157495_","sections","f_156852_","storage","f_156827_","entityManager","f_143244_","entityTickList","f_143243_","navigatingMobs","f_143246_","allInstances","f_13529_","byClass","f_13527_").contains(field.name)){
                var patch=new InsnList();patch.add(new InsnNode(Opcodes.DUP2));patch.add(new LdcInsnNode(field.name));
                patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenTopology","transcenStorage","(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;",false));
                patch.add(new InsnNode(Opcodes.SWAP));patch.add(new InsnNode(Opcodes.POP));patch.add(new TypeInsnNode(Opcodes.CHECKCAST,Type.getType(field.desc).getInternalName()));
                method.instructions.insertBefore(field,patch);changed=true;
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.GETFIELD&&field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("removalReason")||field.name.equals("f_146795_"))){
                var next=field.getNext();while(next!=null&&next.getOpcode()<0)next=next.getNext();
                if(next instanceof MethodInsnNode call&&call.owner.equals("net/minecraft/world/entity/Entity$RemovalReason")){
                    method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenTopology","transcenRemovalCheck","(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/entity/Entity$RemovalReason;",false));changed=true;
                }
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.owner.equals("net/minecraft/world/entity/Entity")){
                String handler=null;
                if(field.name.equals("removalReason")||field.name.equals("f_146795_"))handler="transcenRemoval";
                if(field.name.equals("levelCallback")||field.name.equals("f_146801_"))handler="transcenCallback";
                if(field.name.equals("isAddedToWorld"))handler="transcenAdded";
                if(field.name.equals("canUpdate"))handler="transcenCanUpdate";
                if(field.name.equals("valid"))handler="transcenValid";
                if(field.name.equals("position")||field.name.equals("f_19825_"))handler="transcenPosition";
                if(field.name.equals("blockPosition")||field.name.equals("f_19826_"))handler="transcenBlockPosition";
                if(field.name.equals("chunkPosition")||field.name.equals("f_185933_"))handler="transcenChunkPosition";
                if(field.name.equals("bb")||field.name.equals("f_19828_"))handler="transcenBox";
                if(field.name.equals("deltaMovement")||field.name.equals("f_19827_"))handler="transcenDeltaMovement";
                if(handler!=null){method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenTopology",handler,"(Lnet/minecraft/world/entity/Entity;"+field.desc+")V",false));changed=true;}
            }
            for(var instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode field&&field.getOpcode()==Opcodes.PUTFIELD&&field.desc.equals("D")){
                boolean entityOwner=field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/Mob")||field.owner.equals("net/minecraft/world/entity/player/Player");
                String coordHandler=switch(field.name){
                    case "f_19854_"->"transcenXo";
                    case "f_19855_"->"transcenYo";
                    case "f_19856_"->"transcenZo";
                    case "f_19790_"->"transcenXOld";
                    case "f_19791_"->"transcenYOld";
                    case "f_19792_"->"transcenZOld";
                    case "xo"->entityOwner?"transcenXo":null;
                    case "yo"->entityOwner?"transcenYo":null;
                    case "zo"->entityOwner?"transcenZo":null;
                    case "xOld"->entityOwner?"transcenXOld":null;
                    case "yOld"->entityOwner?"transcenYOld":null;
                    case "zOld"->entityOwner?"transcenZOld":null;
                    default->null;
                };
                if(coordHandler!=null){method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenTopology",coordHandler,"(Ljava/lang/Object;D)V",false));changed=true;}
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
                    if(before!=null){var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.FLOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/EngenderHooks","absorbKarmaDamage","(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F",false));patch.add(new VarInsnNode(Opcodes.FSTORE,2));method.instructions.insertBefore(before,patch);changed=true;}break;
                }
            }
            if(!health&&!dead&&!alive&&!tick)continue;
            if(!tick&&!transcenHasHook(method,"transcenForcedZero")){
                var entry=new InsnList();var normal=new LabelNode();entry.add(new VarInsnNode(Opcodes.ALOAD,0));
                entry.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenSeverance","transcenForcedZero","(Ljava/lang/Object;)Z",false));
                entry.add(new JumpInsnNode(Opcodes.IFEQ,normal));entry.add(new InsnNode(health?Opcodes.FCONST_0:dead?Opcodes.ICONST_1:Opcodes.ICONST_0));
                entry.add(new InsnNode(health?Opcodes.FRETURN:Opcodes.IRETURN));entry.add(normal);entry.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
                method.instructions.insert(entry);changed=true;
            }
            String handler=health?"transcenReported":dead?"transcenDead":alive?"transcenAlive":"transcenTick";
            boolean present=false;for(var insn:method.instructions.toArray())if(insn instanceof MethodInsnNode call&&call.owner.equals("net/minecraft/lessiertranscen/nativecore/TranscenPatch")&&call.name.equals(handler))present=true;
            if(present)continue;
            if(tick){
                var patch=new InsnList();var resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenPatch",handler,"(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);
            }else for(var instruction:method.instructions.toArray())if(instruction.getOpcode()==(health?Opcodes.FRETURN:Opcodes.IRETURN)){
                var patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new InsnNode(Opcodes.SWAP));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenPatch",handler,health?"(Ljava/lang/Object;F)F":"(Ljava/lang/Object;Z)Z",false));method.instructions.insertBefore(instruction,patch);
            }
            changed=true;
        }
        changed|=TranscenProvenance.transcenApply(node,loader);
        changed|=TranscenAllReturn.transcenGuard(node,loader);
        if(!changed)return null;
        if(node.version<50)return null;
        var writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);node.accept(writer);return writer.toByteArray();
    }
    private static final void transcenInstallRenderer(MethodNode target){
        String resource="/net/minecraft/lessiertranscen/client/TranscenSeverRender.class";
        try(var stream=TranscenPatch.class.getResourceAsStream(resource)){
            if(stream==null)throw new IllegalStateException("Independent render template unavailable");
            var template=new ClassNode();new ClassReader(stream.readAllBytes()).accept(template,0);
            for(var source:template.methods)if(source.name.equals("transcenRender")){
                int calls=0;
                for(var insn:source.instructions)if(insn instanceof MethodInsnNode call&&call.owner.equals("net/minecraft/client/renderer/entity/EntityRenderer")&&(call.name.equals("render")||call.name.equals("m_7392_")))calls++;
                if(calls!=2)throw new IllegalStateException("Render template must retain both vanilla renderer call sites: "+calls);
                target.instructions=source.instructions;target.tryCatchBlocks=source.tryCatchBlocks;
                target.localVariables=source.localVariables;target.maxStack=source.maxStack;target.maxLocals=source.maxLocals;
                target.visibleLocalVariableAnnotations=source.visibleLocalVariableAnnotations;target.invisibleLocalVariableAnnotations=source.invisibleLocalVariableAnnotations;
                TranscenDefense.transcenEvent("ENTITY_RENDER_REPLACED","Java ASM; independent implementation; vanilla render calls="+calls);
                return;
            }
            throw new IllegalStateException("Independent renderer entry not found");
        }catch(java.io.IOException failure){throw new IllegalStateException("Cannot read independent render template",failure);}
    }
    private static final boolean transcenHasHook(MethodNode method,String name){for(var instruction:method.instructions)if(instruction instanceof MethodInsnNode call&&call.owner.startsWith("net/minecraft/lessiertranscen/")&&call.name.equals(name))return true;return false;}
}
