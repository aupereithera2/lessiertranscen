package net.minecraft.lessiertranscen;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import net.minecraft.world.entity.*;

/** MC health/death contracts and the separately switchable CFLH allReturn. */
public final class nativecore_TranscenPatch
{
    private static volatile boolean transcenInstalled;
    private record TranscenClassKey(ClassLoader loader,String name)
    {}
    private static final Set<TranscenClassKey> TRANSCEN_SEEN=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.CompletableFuture<Void> TRANSCEN_BOOT=new java.util.concurrent.CompletableFuture<>();
    static final void transcenAwait()
    {
        try
        {TRANSCEN_BOOT.join();}catch(Throwable failure)
        {nativecore_AvatarDefense1.transcenFatal("await mandatory defense readiness",failure);}
    }
    private static final Set<Class<?>> TRANSCEN_READY=Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final Set<Class<?>> TRANSCEN_SKIP_RETRANSFORM=Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final Map<TranscenClassKey, long[]> EMITTED_FINGERPRINTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Set<String> STORAGE_OWNERS = Set.of(
            "net/minecraft/world/level/entity/EntityLookup",
            "net/minecraft/world/level/entity/EntityTickList",
            "net/minecraft/server/level/ChunkMap",
            "net/minecraft/world/level/entity/PersistentEntitySectionManager",
            "net/minecraft/world/level/entity/EntitySectionStorage",
            "net/minecraft/world/level/entity/EntitySection",
            "net/minecraft/server/level/ServerLevel",
            "net/minecraft/util/ClassInstanceMultiMap");
    private static final Set<String> STORAGE_FIELDS = Set.of(
            "byId", "f_156807_", "byUuid", "f_156808_", "active", "f_156903_",
            "entityMap", "f_140150_", "knownUuids", "f_157491_", "visibleEntityStorage", "f_157494_",
            "sectionStorage", "f_157495_", "sections", "f_156852_", "storage", "f_156827_",
            "entityManager", "f_143244_", "entityTickList", "f_143243_", "navigatingMobs", "f_143246_",
            "allInstances", "f_13529_", "byClass", "f_13527_");

    private static final long[] fingerprintBytes(byte[] bytes) {
        long h1 = 0xcbf29ce484222325L;
        long h2 = 0x84222325cbf29ce4L;
        int len = bytes.length;
        for (int i = 0; i < len; i++) {
            long b = bytes[i] & 0xFFL;
            h1 = (h1 ^ b) * 0x100000001b3L;
            h2 = (h2 ^ (b + i)) * 0x100000001b3L;
        }
        return new long[] {len, h1, h2};
    }

    private static final boolean sameFingerprint(long[] a, long[] b) {
        return a != null && b != null && a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
    }
    private nativecore_TranscenPatch()
    {}
    static final synchronized void transcenStart()
    {
        if(transcenInstalled)return;
        try
        {
        nativecore_AvatarDefense1.transcenOpen();nativecore_AvatarDefense1.transcenPhase("INDEXING");
        // Resolve ASM and handler classes before enabling the recursive VM class-load callback.
        new ClassNode();new ClassWriter(0);new InsnList();Class.forName("net.minecraft.lessiertranscen.nativecore_InterceptedWhitelist");Class.forName("net.minecraft.lessiertranscen.nativecore_VanillaClassRestorer");nativecore_AllReturnClass.transcenPrepare();Class.forName("net.minecraft.lessiertranscen.boot_KlassptrAvatarClass");Class.forName("net.minecraft.lessiertranscen.boot_UnsafeInterceptor");Class.forName("net.minecraft.lessiertranscen.AvatarAbsoluteKillClass");Class.forName("net.minecraft.lessiertranscen.AvatarKillselfClass");Class.forName("net.minecraft.lessiertranscen.AvatarEntityGetterClass");Class.forName("net.minecraft.lessiertranscen.AvatarLevelDefenseClass");Class.forName("net.minecraft.lessiertranscen.AvatarEntityDefenseClass");Class.forName("net.minecraft.lessiertranscen.TranscenAuthority");Class.forName("net.minecraft.lessiertranscen.nativecore_TranscenProvenance");Class.forName("net.minecraft.lessiertranscen.nativecore_HealthFieldAnalyser");
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(nativecore_TranscenNative.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(nativecore_TranscenHolderProtect.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarRessurectClass.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarEntityDefenseClass.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(net.minecraft.lessiertranscen.boot_UnsafeInterceptor.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarLevelDefenseClass.class);
        nativecore_TranscenFrameRepair.transcenWarm();nativecore_FirstProtect.transcenWarm();
        if(!nativecore_TranscenNative.install(nativecore_TranscenPatch.class))throw new IllegalStateException("Native class-load health protection unavailable");
        transcenInstalled=true;nativecore_AvatarDefense1.transcenPhase("NATIVE_INSTALLED");transcenRequired(Entity.class);transcenEnsure(net.minecraft.world.entity.monster.Zombie.class);transcenEnsure(LivingEntity.class);transcenRequired(net.minecraft.network.syncher.SynchedEntityData.class);transcenRequired(net.minecraft.world.level.entity.EntityTickList.class);
        nativecore_HealthClampAgent.startJvmtiSweep();
        final Class<?>[] loaded=nativecore_TranscenNative.loadedClasses();
        if(loaded==null)throw new IllegalStateException("JVMTI loaded-class enumeration failed");
        transcenVerifyOwnLoaded(loaded);
        nativecore_AvatarDefense1.transcenEvent("LOADED_CLASSES","count="+loaded.length);
        for(Class<?> type:loaded) {
            String name=type.getName();
            if(name.equals("net.minecraft.client.Minecraft")
                    ||name.equals("net.minecraft.client.multiplayer.ClientPacketListener")
                    ||name.equals("net.minecraftforge.client.gui.overlay.VanillaGuiOverlay")
                    ||name.equals("net.minecraft.client.renderer.entity.EntityRenderDispatcher")
                    ||name.equals("net.minecraft.client.renderer.GameRenderer")
                    ||name.equals("net.minecraft.client.gui.components.BossHealthOverlay")
                    ||name.equals("net.minecraft.server.MinecraftServer")
                    ||name.equals("net.minecraft.client.renderer.LevelRenderer")
                    ||name.equals("net.minecraft.world.level.entity.PersistentEntitySectionManager")
                    ||name.equals("net.minecraft.world.level.entity.TransientEntitySectionManager")
                    ||name.equals("net.minecraft.world.level.entity.LevelEntityGetterAdapter")
                    ||name.equals("net.minecraftforge.client.gui.overlay.ForgeGui")
                    ||name.equals("net.minecraft.client.gui.Gui")
                    ||name.equals("net.minecraft.client.gui.GuiGraphics")
                    ||name.equals("net.minecraft.client.renderer.entity.LivingEntityRenderer")
                    ||name.equals("net.minecraft.world.level.entity.EntityLookup")
                    ||name.equals("net.minecraft.world.level.entity.EntitySection")
                    ||name.equals("net.minecraft.world.level.entity.EntitySectionStorage")
                    ||name.equals("net.minecraft.util.ClassInstanceMultiMap")
                    ||name.equals("net.minecraft.client.multiplayer.ClientLevel")
                    ||name.equals("net.minecraft.client.multiplayer.ClientLevel$EntityCallbacks")
                    ||name.equals("net.minecraft.server.level.ServerLevel")
                    ||name.equals("net.minecraft.server.level.ServerLevel$EntityCallbacks")
                    ||name.equals("net.minecraft.world.level.Level")
                    ||name.equals("net.minecraft.world.level.chunk.LevelChunk")
                    ||name.equals("net.minecraft.world.level.chunk.LevelChunkSection")
                    ||name.equals("net.minecraft.world.BossEvent")
                    ||name.equals("net.minecraft.server.level.ServerBossEvent")
                    ||name.equals("net.minecraft.commands.arguments.selector.EntitySelector")
                    ||name.equals("net.minecraftforge.server.command.EntityCommand")
                    ||name.equals("net.minecraftforge.server.command.EntityCommand$EntityListCommand")) {
                transcenRequired(type);
            }
        }
        nativecore_AvatarDefense1.transcenPhase("PREPARING_CLASSES");
        net.minecraft.lessiertranscen.boot_AliceHotSpot.spawnNativeDaemon("LessierTranscen-class-guards",new Runnable()
        {
            @Override
            public final void run()
            {
                try
                {transcenRecheck(loaded);nativecore_ConstMethodPatcher.neuterKakikuHotspots(nativecore_TranscenNative.loadedClasses());AvatarAbsoluteKillClass.warmupIndex();nativecore_AvatarDefense1.transcenPhase("READY");TRANSCEN_BOOT.complete(null);}
                catch(Throwable failure)
                {TRANSCEN_BOOT.completeExceptionally(failure);nativecore_AvatarDefense1.transcenFatal("prepare mandatory class guards",failure);}
            }
        },Thread.NORM_PRIORITY-1);
        }catch(Throwable failure)
        {nativecore_AvatarDefense1.transcenFatal("install mandatory native/class guards",failure);}
    }
    private static final byte[] transcenReadCleanOwnBytes(ClassLoader loader,String ownName)
    {
        String res=ownName+".class";
        ClassLoader ownLoader=nativecore_TranscenPatch.class.getClassLoader();
        try(java.io.InputStream stream=ownLoader!=null?ownLoader.getResourceAsStream(res):null)
        {
            if(stream!=null)return stream.readAllBytes();
        }catch(Throwable ignored)
        {}
        if(loader!=null&&loader!=ownLoader)
        {
            try(java.io.InputStream stream=loader.getResourceAsStream(res))
            {
                if(stream!=null)return stream.readAllBytes();
            }catch(Throwable ignored)
            {}
        }
        return null;
    }
    private static final void transcenVerifyOwnLoaded(Class<?>[] loaded)
    {
        for(Class<?> type:loaded)
        {
            if(type==null||type.isArray()||type.isPrimitive()||type.isInterface()||type.isHidden())continue;
            String name=type.getName();
            if(!nativecore_InterceptedWhitelist.isOwn(type)||name.contains("/0x")||name.contains("+0x")||name.contains("$$Lambda")||name.contains("$Lambda$"))continue;
            boolean tampered=false;
            try
            {
                for(long methodPtr:net.minecraft.lessiertranscen.boot_AliceHotSpot.listMethods(type))
                {
                    String methodName=net.minecraft.lessiertranscen.boot_AliceHotSpot.getMethodName(methodPtr);
                    if(methodName!=null&&(methodName.startsWith("handler$")||methodName.startsWith("redirect$")||methodName.startsWith("modifyArg$")||methodName.startsWith("modifyVariable$")||methodName.startsWith("wrapOperation$")||methodName.startsWith("localvar$")))
                    {
                        tampered=true;break;
                    }
                }
            }catch(Throwable ignored)
            {}
            if(tampered)
            {
                byte[] clean=transcenReadCleanOwnBytes(type.getClassLoader(),name.replace('.','/'));
                if(clean!=null)nativecore_TranscenNative.redefine(type,clean);
            }
        }
    }
    private static final void transcenRequired(Class<?> type)
    {
        nativecore_AvatarDefense1.transcenEvent("CLASS_BEGIN",nativecore_AvatarDefense1.transcenType(type));
        if(!nativecore_TranscenFrameRepair.transcenSingle(type))throw new IllegalStateException("Required class guard failed: "+nativecore_AvatarDefense1.transcenType(type)+"; "+nativecore_TranscenNative.retransformFailure());
        nativecore_AvatarDefense1.transcenEvent("CLASS_READY",nativecore_AvatarDefense1.transcenType(type));
    }
    private static final void transcenRecheck(Class<?>[] loaded)
    {
        nativecore_HealthFieldAnalyser.scanLoaded(loaded);
        int protectedClasses=0;List<Class<?>> batch=new ArrayList<>();
        for(Class<?> type:loaded)
        {

            String name=type.getName();
            if(nativecore_AllReturnClass.transcenVisualLibrary(name))
            {
                nativecore_AvatarDefense1.transcenDetail("GECKOLIB_COMPAT_SKIP",name);continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(type.getClassLoader(),name.replace('.','/'))))continue;
            if(type.isArray()||type.isPrimitive()||type.isHidden()||type.getClassLoader()==null||name.contains("/0x")||name.contains("+0x")||nativecore_InterceptedWhitelist.isOwn(type)||nativecore_InterceptedWhitelist.isJdkOrLibrary(type)||(nativecore_InterceptedWhitelist.isForge(type)&&!name.startsWith("net.minecraftforge.server.command.")))continue;
            if(!transcenModernType(type))continue;
            if(nativecore_InterceptedWhitelist.isForeign(type))
            {
                nativecore_TranscenRecords.transcenPrepare(type);
                batch.add(type);if(batch.size()==64)
                {protectedClasses+=transcenBatch(batch);batch.clear();}continue;
            }
            try(java.io.InputStream stream=type.getResourceAsStream("/"+name.replace('.','/')+".class"))
            {
                if(stream==null)
                {nativecore_AvatarDefense1.transcenDetail("INSPECT_NO_RESOURCE",nativecore_AvatarDefense1.transcenType(type));continue;}ClassNode node=new ClassNode();new ClassReader(stream.readAllBytes()).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                boolean needsRewrite=false;
                for(MethodNode method:node.methods)
                {
                    for(AbstractInsnNode instruction:method.instructions)
                    {
                        if(instruction instanceof FieldInsnNode)
                        {
                            FieldInsnNode field=(FieldInsnNode)instruction;
                            if(field.getOpcode()==Opcodes.PUTFIELD&&((field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("position")||field.name.equals("f_19825_")||field.name.equals("deltaMovement")||field.name.equals("f_19827_")||field.name.equals("removalReason")||field.name.equals("f_146795_")||field.name.equals("levelCallback")||field.name.equals("f_146801_")||field.name.equals("canUpdate")))||(field.desc.equals("D")&&(field.name.equals("f_19854_")||field.name.equals("f_19855_")||field.name.equals("f_19856_")||field.name.equals("f_19790_")||field.name.equals("f_19791_")||field.name.equals("f_19792_")||((field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity"))&&(field.name.equals("xo")||field.name.equals("yo")||field.name.equals("zo")||field.name.equals("xOld")||field.name.equals("yOld")||field.name.equals("zOld")))))||(field.owner.equals("net/minecraft/world/entity/LivingEntity")&&(field.name.equals("hurtTime")||field.name.equals("f_20916_")||field.name.equals("hurtDuration")||field.name.equals("f_20917_")||field.name.equals("deathTime")||field.name.equals("f_20919_")||field.name.equals("dead")||field.name.equals("f_20890_")))))
                            {
                                needsRewrite=true;break;
                            }
                            if(field.getOpcode()==Opcodes.GETFIELD&&field.desc.equals("I")&&((field.owner.equals("net/minecraft/world/entity/LivingEntity")&&(field.name.equals("hurtTime")||field.name.equals("deathTime")))||field.name.equals("f_20916_")||field.name.equals("f_20919_")))
                            {
                                needsRewrite=true;break;
                            }
                        }
                        if(instruction instanceof MethodInsnNode)
                        {
                            MethodInsnNode call=(MethodInsnNode)instruction;
                            if((call.getOpcode()==Opcodes.INVOKEVIRTUAL||call.getOpcode()==Opcodes.INVOKEINTERFACE||call.getOpcode()==Opcodes.INVOKESTATIC)&&nativecore_HealthClampAgent.isWatchedCall(call.owner,call.name,call.desc))
                            {
                                needsRewrite=true;break;
                            }
                        }
                    }
                    if(needsRewrite)break;
                }
                if(needsRewrite)batch.add(type);
            }catch(java.io.IOException|RuntimeException failure)
            {throw new IllegalStateException("Cannot inspect mandatory entity writes in "+nativecore_AvatarDefense1.transcenType(type),failure);}
            if(batch.contains(type))nativecore_TranscenRecords.transcenPrepare(type);
            if(batch.size()>=64)
            {protectedClasses+=transcenBatch(batch);batch.clear();}
        }
        protectedClasses+=transcenBatch(batch);
        
    }
    private static final int transcenBatch(List<Class<?>> batch)
    {
        if(batch.isEmpty())return 0;
        long started=System.nanoTime();
        for(Class<?> type:batch)nativecore_AvatarDefense1.transcenDetail("BATCH_MEMBER",nativecore_AvatarDefense1.transcenType(type));
        if(nativecore_TranscenFrameRepair.transcenBatch(batch.toArray(new Class<?>[0])))
        {nativecore_AvatarDefense1.transcenEvent("BATCH_READY","count="+batch.size()+" elapsedMs="+(System.nanoTime()-started)/1_000_000L);return batch.size();}
        nativecore_AvatarDefense1.transcenEvent("BATCH_FAILED","count="+batch.size()+" error="+nativecore_TranscenNative.retransformFailure()+"; checking individual classes");
        int changed=0;for(Class<?> type:batch)
        {nativecore_AvatarDefense1.transcenEvent("RETRY_CLASS",nativecore_AvatarDefense1.transcenType(type));if(nativecore_TranscenFrameRepair.transcenSingle(type))changed++;else throw new IllegalStateException("Cannot prepare existing class guard: "+nativecore_AvatarDefense1.transcenType(type)+"; "+nativecore_TranscenNative.retransformFailure());}
        return changed;
    }
    static final void transcenEnsure(Class<?> type)
    {
        if(!transcenInstalled)return;
        try
        {for(Class<?> clazz=type;clazz!=null&&LivingEntity.class.isAssignableFrom(clazz);clazz=clazz.getSuperclass())if(!TRANSCEN_READY.contains(clazz))
        {
            if(nativecore_ConstMethodPatcher.isClassNeutered(clazz))
            {TRANSCEN_READY.add(clazz);continue;}
            if(clazz.isHidden()||!nativecore_TranscenNative.isModifiable(clazz))
            {
                String className=clazz.getName();
                boolean trueHidden=className.contains("+0x")||className.contains("/0x");
                if(!nativecore_InterceptedWhitelist.isTrustedOrOwn(clazz))
                {
                    if(!trueHidden&&!TRANSCEN_SKIP_RETRANSFORM.contains(clazz))
                    {
                        if(nativecore_TranscenFrameRepair.transcenSingle(clazz))
                        {
                            TRANSCEN_READY.add(clazz);
                            continue;
                        }
                        TRANSCEN_SKIP_RETRANSFORM.add(clazz);
                    }
                    if(nativecore_AllReturnClass.transcenActive)
                    {
                        nativecore_ConstMethodPatcher.neuterEntityClass(clazz);
                        TRANSCEN_READY.add(clazz);
                    }
                }
                continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(clazz.getClassLoader(),clazz.getName().replace('.','/'))))
            {TRANSCEN_READY.add(clazz);continue;}
            transcenRequired(clazz);TRANSCEN_READY.add(clazz);
        }}catch(Throwable failure)
        {nativecore_AvatarDefense1.transcenFatal("prepare entity health contract: "+nativecore_AvatarDefense1.transcenType(type),failure);}
    }
    static final float transcenReported(Object value,float reported)
    {
        if(TranscenHiddenEntities.isAvatar(value))return nativecore_TranscenNative.read(value);
        if(value instanceof LivingEntity)
        {
            LivingEntity living=(LivingEntity)value;
            return nativecore_EngenderHooks.clampHealth(living,AvatarAbsoluteDamageClass.transcenClampedHealth(living,reported));
        }
        return AvatarAbsoluteDamageClass.transcenHud(value,reported);
    }
    static final boolean transcenDead(Object value,boolean reported)
    {return nativecore_EngenderHooks.custom_isDeadOrDyingReturn(reported,value)||(value instanceof LivingEntity&&AvatarAbsoluteDamageClass.transcenMarked((LivingEntity)value));}
    static final boolean transcenAlive(Object value,boolean reported)
    {return nativecore_EngenderHooks.custom_isAliveReturn(reported,value)&&!(value instanceof LivingEntity&&AvatarAbsoluteDamageClass.transcenMarked((LivingEntity)value));}
    static final boolean transcenTick(Object value)
    {
        if(AvatarAbsoluteKillClass.transcenStopped(value))return false;
        if(value instanceof net.minecraft.world.entity.player.Player)
        {
            net.minecraft.world.entity.player.Player player=(net.minecraft.world.entity.player.Player)value;
            if(player instanceof net.minecraft.server.level.ServerPlayer||player.isLocalPlayer())return true;
        }
        if(!(value instanceof Entity))return true;
        Entity entity=(Entity)value;
        return !AvatarAbsoluteDamageClass.transcenMarkedEntity(entity)&&!TranscenAnnihilation.transcenDoomed(entity);
    }
    private static final boolean transcenModernType(Class<?> type)
    {
        String resource=type.getName().replace('.','/')+".class";
        try(java.io.InputStream stream=type.getClassLoader()==null?ClassLoader.getSystemResourceAsStream(resource):type.getClassLoader().getResourceAsStream(resource))
        {
            if(stream==null)return false;
            byte[] header=stream.readNBytes(8);
            return header.length>=8&&((((header[6]&0xFF)<<8)|(header[7]&0xFF))>=50);
        }catch(Exception ignored)
        {return false;}
    }
    public static final byte[] transcenPatch(ClassLoader loader,Class<?> type,byte[] bytes)
    {
        nativecore_TranscenFrameRepair.transcenCaptureInput(loader,type,bytes);
        if(nativecore_TranscenRecords.transcenCapture(type,bytes))return nativecore_FirstProtect.transcenFinish(null,bytes,loader,type);
        String name=new ClassReader(bytes).getClassName();
        boolean isOwnTarget=type!=null?nativecore_InterceptedWhitelist.isOwn(type):nativecore_InterceptedWhitelist.isOwnResource(loader,name);
        boolean foreignHidden=((type!=null&&type.isHidden())||name.contains("+0x")||name.contains("/0x"))&&!isOwnTarget;
        long started=System.nanoTime();
        nativecore_AvatarDefense1.transcenDetail("PATCH_BEGIN","name="+name+" redefine="+(type!=null)+" loader="+loader+" bytes="+bytes.length);
        byte[] result;
        if(foreignHidden)
        {
            try
            {
                byte[] normalized=nativecore_TranscenFrameRepair.transcenNormalize(loader,type,bytes);
                result=transcenRewrite(loader,type,normalized);
                if(result==null&&normalized!=bytes)result=normalized;
            }catch(Throwable failure)
            {
                nativecore_AvatarDefense1.transcenDetail("HIDDEN_PATCH_SKIP","name="+name+" cause="+failure);
                return nativecore_FirstProtect.transcenFinish(null,bytes,loader,type);
            }
        }else
        {
            byte[] normalized=nativecore_TranscenFrameRepair.transcenNormalize(loader,type,bytes);
            result=transcenRewrite(loader,type,normalized);
            if(result==null&&normalized!=bytes)result=normalized;
        }
        TRANSCEN_SEEN.add(new TranscenClassKey(loader,name));
        nativecore_AvatarDefense1.transcenDetail("PATCH_END","name="+name+" changed="+(result!=null)+" elapsedUs="+(System.nanoTime()-started)/1000L);
        return nativecore_FirstProtect.transcenFinish(result,bytes,loader,type);
    }
    public static final void transcenTransformFailed(String name,ClassLoader loader,Class<?> type,Throwable failure)
    {
        nativecore_AvatarDefense1.transcenFatal("native ClassFileLoadHook name="+name+" loader="+loader+" type="+nativecore_AvatarDefense1.transcenType(type),failure);
    }
    private static final byte[] transcenRewrite(ClassLoader loader, Class<?> type, byte[] bytes) {
        String ownName = new ClassReader(bytes).getClassName();
        if (nativecore_AllReturnClass.transcenVisualLibrary(ownName)) return null;
        if (type != null ? nativecore_InterceptedWhitelist.isOwn(type) : nativecore_InterceptedWhitelist.isOwnResource(loader, ownName)) {
            if (ownName.contains("/0x") || ownName.contains("+0x") || ownName.contains("$$Lambda") || ownName.contains("$Lambda$")) return null;
            byte[] clean = transcenReadCleanOwnBytes(loader, ownName);
            return clean != null && !java.util.Arrays.equals(bytes, clean) ? clean : null;
        }
        boolean mergeVanilla = nativecore_VanillaClassRestorer.shouldMergeDuringTransform(loader, type, ownName);
        TranscenClassKey cacheKey = new TranscenClassKey(loader, ownName);
        long[] inputFp = null;
        if (!mergeVanilla && type != null) {
            inputFp = fingerprintBytes(bytes);
            if (sameFingerprint(EMITTED_FINGERPRINTS.get(cacheKey), inputFp)) {
                return null;
            }
        }
        boolean restoredVanilla = false;
        if (mergeVanilla) {
            byte[] restored = nativecore_VanillaClassRestorer.mergeCleanVanillaBodies(loader, type, bytes);
            if (restored != null) {
                bytes = restored;
                restoredVanilla = true;
            }
        }
        byte[] sans = nativecore_HealthClampAgent.rewrite(bytes, ownName.replace('/', '.'), loader);
        ClassReader reader = new ClassReader(sans == null ? bytes : sans);
        ClassNode node = new ClassNode();
        reader.accept(node, 0);
        boolean changed = restoredVanilla || sans != null;
        boolean foreignGameClass = nativecore_InterceptedWhitelist.isForeignResource(loader, node.name) && nativecore_AllReturnClass.transcenGameLoader(loader);
        boolean isSynchedEntityData = node.name.equals("net/minecraft/network/syncher/SynchedEntityData");
        boolean isEntityClass = node.name.equals("net/minecraft/world/entity/Entity");
        boolean isLivingEntityClass = node.name.equals("net/minecraft/world/entity/LivingEntity");
        for (MethodNode method : node.methods) {
            if (foreignGameClass
                    && (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && !method.name.startsWith("<")
                    && Type.getReturnType(method.desc).getSort() == Type.VOID
                    && !transcenHasHook(method, "transcenFinalizing")) {
                List<Integer> slots = new ArrayList<>();
                int slot = 0;
                if ((method.access & Opcodes.ACC_STATIC) == 0) {
                    slots.add(0);
                    slot = 1;
                }
                for (Type argument : Type.getArgumentTypes(method.desc)) {
                    if (argument.getSort() == Type.OBJECT || argument.getSort() == Type.ARRAY) slots.add(slot);
                    slot += argument.getSize();
                }
                if (!slots.isEmpty()) {
                    InsnList patch = new InsnList();
                    for (int argument : slots) {
                        LabelNode resume = new LabelNode();
                        patch.add(new VarInsnNode(Opcodes.ALOAD, argument));
                        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillClass", "transcenFinalizing", "(Ljava/lang/Object;)Z", false));
                        patch.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                        patch.add(new InsnNode(Opcodes.RETURN));
                        patch.add(resume);
                        patch.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    }
                    method.instructions.insert(patch);
                    changed = true;
                }
            }
            if (isSynchedEntityData
                    && method.desc.equals("(Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;")
                    && !transcenHasHook(method, "transcenItem")) {
                InsnList patch = new InsnList();
                LabelNode resume = new LabelNode();
                patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
                patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarKillselfClass", "transcenItem", "(Ljava/lang/Object;Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;", false));
                patch.add(new InsnNode(Opcodes.DUP));
                patch.add(new JumpInsnNode(Opcodes.IFNULL, resume));
                patch.add(new InsnNode(Opcodes.ARETURN));
                patch.add(resume);
                patch.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[] {"net/minecraft/network/syncher/SynchedEntityData$DataItem"}));
                patch.add(new InsnNode(Opcodes.POP));
                method.instructions.insert(patch);
                changed = true;
            }
            if (isEntityClass && method.name.equals("<init>") && !transcenHasHook(method, "registerEntity")) {
                for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; ) {
                    AbstractInsnNode next = instruction.getNext();
                    if (instruction.getOpcode() == Opcodes.RETURN) {
                        InsnList patch = new InsnList();
                        patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarLevelDefenseClass", "registerEntity", "(Lnet/minecraft/world/entity/Entity;)V", false));
                        method.instructions.insertBefore(instruction, patch);
                    }
                    instruction = next;
                }
                changed = true;
            }
            if (isLivingEntityClass && method.name.equals("<init>") && !transcenHasHook(method, "register")) {
                for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; ) {
                    AbstractInsnNode next = instruction.getNext();
                    if (instruction.getOpcode() == Opcodes.RETURN) {
                        InsnList patch = new InsnList();
                        patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarLevelDefenseClass", "register", "(Lnet/minecraft/world/entity/LivingEntity;)V", false));
                        method.instructions.insertBefore(instruction, patch);
                    }
                    instruction = next;
                }
                changed = true;
            }
            // Single-pass FieldInsnNode rewrite (replaces 7 separate instructions.toArray() passes).
            for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; ) {
                AbstractInsnNode next = instruction.getNext();
                if (instruction instanceof FieldInsnNode) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    int op = field.getOpcode();
                    if (op == Opcodes.PUTFIELD) {
                        String desc = field.desc;
                        String owner = field.owner;
                        String fname = field.name;
                        if (desc.equals("F")) {
                            if (owner.equals("net/minecraft/world/entity/Entity")
                                    || owner.equals("net/minecraft/world/entity/LivingEntity")
                                    || owner.equals("net/minecraft/world/entity/monster/Zombie")) {
                                String rotation;
                                switch (fname) {
                                    case "yRot": case "f_19857_": rotation = "transcenYaw"; break;
                                    case "xRot": case "f_19858_": rotation = "transcenPitch"; break;
                                    case "yHeadRot": case "f_20885_": rotation = "transcenHead"; break;
                                    case "yBodyRot": case "f_20883_": rotation = "transcenBody"; break;
                                    case "yRotO": case "f_19859_": rotation = "transcenOldYaw"; break;
                                    case "xRotO": case "f_19860_": rotation = "transcenOldPitch"; break;
                                    case "yHeadRotO": case "f_20886_": rotation = "transcenOldHead"; break;
                                    case "yBodyRotO": case "f_20884_": rotation = "transcenOldBody"; break;
                                    default: rotation = null; break;
                                }
                                if (rotation != null) {
                                    method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect", rotation, "(Lnet/minecraft/world/entity/Entity;F)V", false));
                                    changed = true;
                                }
                            }
                        } else if (desc.equals("D")) {
                            boolean entityOwner = owner.equals("net/minecraft/world/entity/Entity")
                                    || owner.equals("net/minecraft/world/entity/LivingEntity")
                                    || owner.equals("net/minecraft/world/entity/Mob")
                                    || owner.equals("net/minecraft/world/entity/player/Player");
                            String coordHandler;
                            switch (fname) {
                                case "f_19854_": coordHandler = "transcenXo"; break;
                                case "f_19855_": coordHandler = "transcenYo"; break;
                                case "f_19856_": coordHandler = "transcenZo"; break;
                                case "f_19790_": coordHandler = "transcenXOld"; break;
                                case "f_19791_": coordHandler = "transcenYOld"; break;
                                case "f_19792_": coordHandler = "transcenZOld"; break;
                                case "xo": coordHandler = entityOwner ? "transcenXo" : null; break;
                                case "yo": coordHandler = entityOwner ? "transcenYo" : null; break;
                                case "zo": coordHandler = entityOwner ? "transcenZo" : null; break;
                                case "xOld": coordHandler = entityOwner ? "transcenXOld" : null; break;
                                case "yOld": coordHandler = entityOwner ? "transcenYOld" : null; break;
                                case "zOld": coordHandler = entityOwner ? "transcenZOld" : null; break;
                                default: coordHandler = null; break;
                            }
                            if (coordHandler != null) {
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect", coordHandler, "(Ljava/lang/Object;D)V", false));
                                changed = true;
                            }
                        } else if (owner.equals("net/minecraft/world/entity/Entity")) {
                            String handler = null;
                            if (fname.equals("removalReason") || fname.equals("f_146795_")) handler = "transcenRemoval";
                            else if (fname.equals("levelCallback") || fname.equals("f_146801_")) handler = "transcenCallback";
                            else if (fname.equals("isAddedToWorld")) handler = "transcenAdded";
                            else if (fname.equals("canUpdate")) handler = "transcenCanUpdate";
                            else if (fname.equals("valid")) handler = "transcenValid";
                            else if (fname.equals("position") || fname.equals("f_19825_")) handler = "transcenPosition";
                            else if (fname.equals("blockPosition") || fname.equals("f_19826_")) handler = "transcenBlockPosition";
                            else if (fname.equals("chunkPosition") || fname.equals("f_185933_")) handler = "transcenChunkPosition";
                            else if (fname.equals("bb") || fname.equals("f_19828_")) handler = "transcenBox";
                            else if (fname.equals("uuid") || fname.equals("f_19820_")) handler = "transcenUuid";
                            else if (fname.equals("stringUUID") || fname.equals("f_19821_")) handler = "transcenUuidString";
                            else if (fname.equals("deltaMovement") || fname.equals("f_19827_")) handler = "transcenDeltaMovement";
                            if (handler != null) {
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect", handler, "(Lnet/minecraft/world/entity/Entity;" + desc + ")V", false));
                                changed = true;
                            }
                        } else if (owner.equals("net/minecraft/world/entity/LivingEntity") || owner.equals("net/minecraft/world/entity/monster/Zombie")) {
                            String handler = null;
                            if (desc.equals("I")) {
                                if (fname.equals("hurtTime") || fname.equals("f_20916_")) handler = "transcenHurtTime";
                                else if (fname.equals("hurtDuration") || fname.equals("f_20917_")) handler = "transcenHurtDuration";
                                else if (fname.equals("deathTime") || fname.equals("f_20919_")) handler = "transcenDeathTime";
                            } else if (desc.equals("Z") && (fname.equals("dead") || fname.equals("f_20890_"))) {
                                handler = "transcenDeadField";
                            }
                            if (handler != null) {
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect", handler, "(Lnet/minecraft/world/entity/LivingEntity;" + desc + ")V", false));
                                changed = true;
                            }
                        } else if (desc.startsWith("L") && STORAGE_OWNERS.contains(owner) && STORAGE_FIELDS.contains(fname)) {
                            InsnList patch = new InsnList();
                            patch.add(new InsnNode(Opcodes.DUP2));
                            patch.add(new LdcInsnNode(fname));
                            patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect", "transcenStorage", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", false));
                            patch.add(new InsnNode(Opcodes.SWAP));
                            patch.add(new InsnNode(Opcodes.POP));
                            patch.add(new TypeInsnNode(Opcodes.CHECKCAST, Type.getType(desc).getInternalName()));
                            method.instructions.insertBefore(field, patch);
                            changed = true;
                        }
                    } else if (op == Opcodes.GETFIELD) {
                        String desc = field.desc;
                        String owner = field.owner;
                        String fname = field.name;
                        if (desc.equals("I")) {
                            boolean livingOwner = owner.equals("net/minecraft/world/entity/LivingEntity")
                                    || owner.equals("net/minecraft/world/entity/Mob")
                                    || owner.equals("net/minecraft/world/entity/PathfinderMob")
                                    || owner.equals("net/minecraft/world/entity/monster/Zombie");
                            String readHandler = null;
                            if (fname.equals("f_20919_") || (livingOwner && fname.equals("deathTime"))) readHandler = "readDeathTime";
                            else if (fname.equals("f_20916_") || (livingOwner && fname.equals("hurtTime"))) readHandler = "readHurtTime";
                            if (readHandler != null) {
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarEntityDefenseClass", readHandler, "(Ljava/lang/Object;)I", false));
                                changed = true;
                            }
                        } else if (owner.equals("net/minecraft/world/entity/Entity") && (fname.equals("removalReason") || fname.equals("f_146795_"))) {
                            AbstractInsnNode after = next;
                            while (after != null && after.getOpcode() < 0) after = after.getNext();
                            if (after instanceof MethodInsnNode && ((MethodInsnNode) after).owner.equals("net/minecraft/world/entity/Entity$RemovalReason")) {
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect", "transcenRemovalCheck", "(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/entity/Entity$RemovalReason;", false));
                                changed = true;
                            }
                        }
                    }
                }
                instruction = next;
            }
            if ((method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
            if (isLivingEntityClass
                    && method.desc.equals("(Lnet/minecraft/world/damagesource/DamageSource;F)V")
                    && (method.name.equals("actuallyHurt") || method.name.equals("m_6475_"))) {
                boolean found = false;
                for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("absorbKarmaDamage")) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                        if (insn instanceof MethodInsnNode) {
                            MethodInsnNode call = (MethodInsnNode) insn;
                            if (call.name.equals("getAbsorptionAmount") || call.name.equals("m_6103_")) {
                                AbstractInsnNode before = insn.getPrevious();
                                while (before != null && !(before instanceof VarInsnNode && ((VarInsnNode) before).getOpcode() == Opcodes.FLOAD && ((VarInsnNode) before).var == 2)) {
                                    before = before.getPrevious();
                                }
                                if (before != null) {
                                    InsnList patch = new InsnList();
                                    patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                                    patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
                                    patch.add(new VarInsnNode(Opcodes.FLOAD, 2));
                                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/nativecore_EngenderHooks", "absorbKarmaDamage", "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F", false));
                                    patch.add(new VarInsnNode(Opcodes.FSTORE, 2));
                                    method.instructions.insertBefore(before, patch);
                                    changed = true;
                                }
                                break;
                            }
                        }
                    }
                }
            }
        }
        changed |= nativecore_TranscenProvenance.transcenApply(node, loader);
        changed |= nativecore_AllReturnClass.transcenGuard(node, loader);
        if (!changed) {
            EMITTED_FINGERPRINTS.put(cacheKey, inputFp != null ? inputFp : fingerprintBytes(bytes));
            return null;
        }
        if (node.version < 50) return null;
        if (node.sourceFile == null || node.sourceFile.isEmpty()) {
            int slash = node.name != null ? node.name.lastIndexOf('/') : -1;
            String simple = node.name == null ? "Unknown" : (slash >= 0 ? node.name.substring(slash + 1) : node.name);
            int dollar = simple.indexOf('$');
            if (dollar > 0) simple = simple.substring(0, dollar);
            node.sourceFile = simple + ".java";
        }
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        byte[] out = writer.toByteArray();
        EMITTED_FINGERPRINTS.put(cacheKey, fingerprintBytes(out));
        return out;
    }
    private static final boolean transcenHasHook(MethodNode method,String name)
    {for(AbstractInsnNode instruction:method.instructions)if(instruction instanceof MethodInsnNode)
    {MethodInsnNode call=(MethodInsnNode)instruction;if(call.owner.startsWith("net/minecraft/lessiertranscen/")&&call.name.equals(name))return true;}return false;}
}
