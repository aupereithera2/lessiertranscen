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
    private static final ThreadLocal<Class<?>> DEOPT_RETRANSFORM_TARGET = new ThreadLocal<Class<?>>();
    private static final ThreadLocal<Class<?>> CLEAN_REDEFINE_TARGET = new ThreadLocal<Class<?>>();
    private static final Map<TranscenClassKey, long[]> EMITTED_FINGERPRINTS = new java.util.concurrent.ConcurrentHashMap<>();

    static final boolean tryRedefineFromCleanResource(Class<?> type) {
        if (type == null || type.isHidden() || type.isArray() || type.isPrimitive() || !transcenInstalled) {
            return false;
        }
        ClassLoader loader = type.getClassLoader();
        String res = type.getName().replace('.', '/') + ".class";
        byte[] cleanBytes = null;
        try (java.io.InputStream in = loader == null
                ? ClassLoader.getSystemResourceAsStream(res)
                : loader.getResourceAsStream(res)) {
            if (in != null) {
                cleanBytes = in.readAllBytes();
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:40", ignored); 
            return false;
        }
        if (cleanBytes == null || cleanBytes.length < 16) {
            return false;
        }
        byte[] rebuilt;
        try {
            byte[] patched = transcenRewriteCore(loader, type, cleanBytes, false);
            rebuilt = patched != null ? patched : cleanBytes;
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:50", ignored); 
            return false;
        }
        Class<?> prev = CLEAN_REDEFINE_TARGET.get();
        CLEAN_REDEFINE_TARGET.set(type);
        try {
            return nativecore_TranscenNative.redefine(type, rebuilt);
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:57", ignored); 
            return false;
        } finally {
            if (prev == null) {
                CLEAN_REDEFINE_TARGET.remove();
            } else {
                CLEAN_REDEFINE_TARGET.set(prev);
            }
        }
    }

    static final boolean retransformDeopt(Class<?> type) {
        // Hidden classes use synthetic "+0x..." internal names in HotSpot's ConstantPool;
        // JVMTI RetransformClasses reconstitutes those self-references and causes NoClassDefFoundError.
        // ConstMethodPatcher handles hidden classes via MethodDecompiler + live VEP + BCI 0 patching.
        if (type == null || type.isHidden() || !transcenInstalled) {
            return false;
        }
        Class<?> prev = DEOPT_RETRANSFORM_TARGET.get();
        DEOPT_RETRANSFORM_TARGET.set(type);
        try {
            return nativecore_TranscenNative.retransformForDeopt(type);
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:79", ignored); 
            return false;
        } finally {
            if (prev == null) {
                DEOPT_RETRANSFORM_TARGET.remove();
            } else {
                DEOPT_RETRANSFORM_TARGET.set(prev);
            }
        }
    }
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
    private static final Set<String> MIXIN_ENTITY_HOSTS = Set.of(
            "net/minecraft/world/entity/Entity",
            "net/minecraft/world/entity/LivingEntity",
            "net/minecraft/world/entity/Mob",
            "net/minecraft/world/entity/monster/Zombie");
    private static final Set<String> MIXIN_CONTAINER_HOSTS = Set.of(
            "net/minecraft/world/level/entity/EntityLookup",
            "net/minecraft/world/level/entity/EntitySection",
            "net/minecraft/world/level/entity/EntitySectionStorage",
            "net/minecraft/world/level/entity/EntityTickList",
            "net/minecraft/world/level/entity/PersistentEntitySectionManager",
            "net/minecraft/world/level/entity/TransientEntitySectionManager",
            "net/minecraft/world/level/entity/LevelEntityGetterAdapter",
            "net/minecraft/world/level/Level",
            "net/minecraft/server/level/ServerLevel",
            "net/minecraft/client/multiplayer/ClientLevel",
            "net/minecraft/commands/arguments/selector/EntitySelector",
            "net/minecraft/server/level/ChunkMap",
            "net/minecraft/util/ClassInstanceMultiMap");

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
        new ClassNode();new ClassWriter(0);new InsnList();Class.forName("net.minecraft.lessiertranscen.nativecore_InterceptedWhitelist");Class.forName("net.minecraft.lessiertranscen.nativecore_VanillaClassRestorer");Class.forName("net.minecraft.lessiertranscen.AntiByteCodeModifying");nativecore_AllReturnClass.transcenPrepare();Class.forName("net.minecraft.lessiertranscen.boot_KlassptrAvatarClass");Class.forName("net.minecraft.lessiertranscen.boot_UnsafeInterceptor");Class.forName("net.minecraft.lessiertranscen.AvatarAbsoluteKillClass");Class.forName("net.minecraft.lessiertranscen.AvatarKillselfClass");Class.forName("net.minecraft.lessiertranscen.AvatarEntityGetterClass");Class.forName("net.minecraft.lessiertranscen.AvatarLevelDefenseClass");Class.forName("net.minecraft.lessiertranscen.AvatarEntityDefenseClass");Class.forName("net.minecraft.lessiertranscen.TranscenAuthority");Class.forName("net.minecraft.lessiertranscen.nativecore_HealthFieldAnalyser");
        nativecore_TranscenFrameRepair.transcenWarm();nativecore_FirstProtect.transcenWarm();
        if(!nativecore_TranscenNative.install(nativecore_TranscenPatch.class))throw new IllegalStateException("Native class-load health protection unavailable");
        transcenInstalled=true;nativecore_AvatarDefense1.transcenPhase("NATIVE_INSTALLED");transcenRequired(Entity.class);transcenEnsure(net.minecraft.world.entity.monster.Zombie.class);transcenEnsure(LivingEntity.class);transcenRequired(net.minecraft.network.syncher.SynchedEntityData.class);transcenRequired(net.minecraft.world.level.entity.EntityTickList.class);
        nativecore_HealthClampAgent.startJvmtiSweep();
        final Class<?>[] loaded=nativecore_TranscenNative.loadedClasses();
        if(loaded==null)throw new IllegalStateException("JVMTI loaded-class enumeration failed");
        transcenVerifyOwnLoaded(loaded);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(boot_AliceHotSpot.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(nativecore_TranscenNative.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(nativecore_TranscenHolderProtect.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarRessurectClass.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarEntityDefenseClass.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(net.minecraft.lessiertranscen.boot_UnsafeInterceptor.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarLevelDefenseClass.class);
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.neutralizeForeignManagerHooks();
        nativecore_AvatarDefense1.transcenEvent("LOADED_CLASSES","count="+loaded.length);
        for(Class<?> type:loaded) {
            String name=type.getName();
            if(name.equals("net.minecraft.client.Minecraft")
                    ||name.equals("net.minecraft.client.multiplayer.ClientPacketListener")
                    ||name.equals("net.minecraft.server.network.ServerGamePacketListenerImpl")
                    ||name.equals("net.minecraft.server.level.ChunkMap")
                    ||name.equals("net.minecraft.server.level.ChunkMap$TrackedEntity")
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
                    ||name.equals("com.mojang.blaze3d.vertex.BufferBuilder")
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
                    ||name.equals("net.minecraft.commands.Commands")
                    ||name.equals("com.mojang.brigadier.tree.CommandNode")
                    ||name.equals("net.minecraftforge.eventbus.ListenerList")
                    ||name.equals("net.minecraft.commands.arguments.selector.EntitySelector")
                    ||name.equals("net.minecraft.commands.arguments.MessageArgument")
                    ||name.equals("net.minecraft.commands.arguments.MessageArgument$Part")
                    ||name.equals("net.minecraft.commands.arguments.EntityArgument")
                    ||name.equals("net.minecraftforge.server.command.EntityCommand")
                    ||name.equals("net.minecraftforge.server.command.EntityCommand$EntityListCommand")) {
                transcenRequired(type);
            }
        }
        nativecore_AvatarDefense1.transcenPhase("PREPARING_CLASSES");
        transcenRecheck(loaded);
        nativecore_VanillaClassRestorer.indexLoadedClasses(nativecore_TranscenNative.loadedClasses());
        nativecore_ConstMethodPatcher.neuterKakikuHotspots(nativecore_TranscenNative.loadedClasses());
        AvatarAbsoluteKillClass.warmupIndex();
        AvatarLevelDefenseClass.neuterCommandEventPermanent();
        AntiByteCodeModifying.scanLoadedOwnClasses(nativecore_TranscenNative.loadedClasses());
        nativecore_AvatarDefense1.transcenPhase("READY");
        TRANSCEN_BOOT.complete(null);
        }catch(Throwable failure)
        {TRANSCEN_BOOT.completeExceptionally(failure);nativecore_AvatarDefense1.transcenFatal("install mandatory native/class guards",failure);}
    }
    private static final byte[] transcenReadCleanOwnBytes(ClassLoader loader, String ownName) {
        byte[] direct = boot_Boot2.readCleanOwnClassBytes(ownName);
        if (direct != null) {
            return direct;
        }
        String res = ownName + ".class";
        ClassLoader ownLoader = nativecore_TranscenPatch.class.getClassLoader();
        try (java.io.InputStream stream = ownLoader != null ? ownLoader.getResourceAsStream(res) : null) {
            if (stream != null) {
                return stream.readAllBytes();
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:229", ignored); 
        }
        if (loader != null && loader != ownLoader) {
            try (java.io.InputStream stream = loader.getResourceAsStream(res)) {
                if (stream != null) {
                    return stream.readAllBytes();
                }
            } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:236", ignored); 
            }
        }
        return null;
    }

    private static final void transcenVerifyOwnLoaded(Class<?>[] loaded) {
        List<Class<?>> ownTypes = new ArrayList<Class<?>>();
        List<byte[]> cleanPayloads = new ArrayList<byte[]>();
        for (int i = 0; i < loaded.length; i++) {
            Class<?> type = loaded[i];
            if (type == null || type.isArray() || type.isPrimitive() || type.isInterface() || type.isHidden()) {
                continue;
            }
            // Never redefine IWP/native bootstrap classes whose Method* slots or CodeCache stubs are bound directly.
            if (type == nativecore_TranscenNative.class
                    || type == boot_Boot2.class
                    || type == boot_TranscenEarlyWindowProvider_aafj.class
                    || type == boot_AliceHotSpot.class) {
                continue;
            }
            String name = type.getName();
            if (name.startsWith("net.minecraft.lessiertranscen.boot_AliceHotSpot$")) {
                continue;
            }
            if (!nativecore_InterceptedWhitelist.isOwn(type)
                    || name.contains("/0x") || name.contains("+0x")
                    || name.contains("$$Lambda") || name.contains("$Lambda$")) {
                continue;
            }
            byte[] clean = transcenReadCleanOwnBytes(type.getClassLoader(), name.replace('.', '/'));
            if (clean != null) {
                ownTypes.add(type);
                cleanPayloads.add(clean);
            }
        }
        if (!ownTypes.isEmpty()) {
            nativecore_TranscenNative.redefineOwnBatch(
                    ownTypes.toArray(new Class<?>[0]),
                    cleanPayloads.toArray(new byte[0][]));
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
            if(type.isArray()||type.isPrimitive()||type.isHidden()||type.getClassLoader()==null||nativecore_InterceptedWhitelist.isNonGameLayerLoader(type.getClassLoader())||name.contains("/0x")||name.contains("+0x")||nativecore_InterceptedWhitelist.isOwn(type)||nativecore_InterceptedWhitelist.isJdkOrLibrary(type)||(nativecore_InterceptedWhitelist.isForge(type)&&!name.startsWith("net.minecraftforge.server.command.")))continue;
            if(!transcenModernType(type))continue;
            if(nativecore_InterceptedWhitelist.isForeign(type))
            {
                nativecore_TranscenRecords.transcenPrepare(type);
                batch.add(type);if(batch.size()==64)
                {protectedClasses+=transcenBatch(batch);batch.clear();}continue;
            }
            try {
                String slashName = name.replace('.', '/');
                byte[] inspectBytes = nativecore_InterceptedWhitelist.isMinecraft(type)
                        ? nativecore_InterceptedWhitelist.readCleanMinecraftBytes(slashName)
                        : null;
                if (inspectBytes == null) {
                    try (java.io.InputStream stream = type.getResourceAsStream("/" + slashName + ".class")) {
                        if (stream != null) {
                            inspectBytes = stream.readAllBytes();
                        }
                    }
                }
                if (inspectBytes == null) {
                    nativecore_AvatarDefense1.transcenDetail("INSPECT_NO_RESOURCE", nativecore_AvatarDefense1.transcenType(type));
                    continue;
                }
                ClassNode node = new ClassNode();
                new ClassReader(inspectBytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                boolean needsRewrite=false;
                for(MethodNode method:node.methods)
                {
                    for(AbstractInsnNode instruction:method.instructions)
                    {
                        if(instruction instanceof FieldInsnNode)
                        {
                            FieldInsnNode field=(FieldInsnNode)instruction;
                            if(field.getOpcode()==Opcodes.PUTFIELD&&((field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("position")||field.name.equals("f_19825_")||field.name.equals("deltaMovement")||field.name.equals("f_19827_")||field.name.equals("removalReason")||field.name.equals("f_146795_")||field.name.equals("levelCallback")||field.name.equals("f_146801_")||field.name.equals("canUpdate")||field.name.equals("level")||field.name.equals("f_19853_")||field.name.equals("noPhysics")||field.name.equals("f_19794_")))||(field.desc.equals("D")&&(field.name.equals("f_19854_")||field.name.equals("f_19855_")||field.name.equals("f_19856_")||field.name.equals("f_19790_")||field.name.equals("f_19791_")||field.name.equals("f_19792_")||((field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity"))&&(field.name.equals("xo")||field.name.equals("yo")||field.name.equals("zo")||field.name.equals("xOld")||field.name.equals("yOld")||field.name.equals("zOld")))))||(field.owner.equals("net/minecraft/world/entity/LivingEntity")&&(field.name.equals("hurtTime")||field.name.equals("f_20916_")||field.name.equals("hurtDuration")||field.name.equals("f_20917_")||field.name.equals("deathTime")||field.name.equals("f_20919_")||field.name.equals("dead")||field.name.equals("f_20890_")))))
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
        { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:444", ignored); return false;}
    }
    public static final byte[] transcenPatch(ClassLoader loader,Class<?> type,byte[] bytes)
    {
        nativecore_TranscenFrameRepair.transcenCaptureInput(loader,type,bytes);
        if(nativecore_TranscenRecords.transcenCapture(type,bytes))return nativecore_FirstProtect.transcenFinish(null,bytes,loader,type);
        String name=new ClassReader(bytes).getClassName();
        if (name != null && name.indexOf("$$Lambda$") >= 0) {
            return null;
        }
        if ("net/minecraftforge/resource/PathPackResources".equals(name)) {
            return boot_Boot2.instrumentPathPackResources(bytes);
        }
        boolean isOwnTarget=type!=null?nativecore_InterceptedWhitelist.isOwn(type):(name!=null&&(name.startsWith("net/minecraft/lessiertranscen/")||nativecore_InterceptedWhitelist.isOwnResource(loader,name)));
        if (isOwnTarget && name != null
                && !name.contains("/0x") && !name.contains("+0x")
                && !name.contains("$$Lambda") && !name.contains("$Lambda$")) {
            byte[] clean = transcenReadCleanOwnBytes(loader, name);
            if (clean != null) {
                TRANSCEN_SEEN.add(new TranscenClassKey(loader, name));
                if (!java.util.Arrays.equals(bytes, clean)) {
                    return clean;
                }
                return (type != null && DEOPT_RETRANSFORM_TARGET.get() == type) ? clean : null;
            }
        }
        if (type != null && (nativecore_VanillaClassRestorer.isPrebuiltRedefine(type) || CLEAN_REDEFINE_TARGET.get() == type))
        {
            return nativecore_FirstProtect.transcenFinish(null, bytes, loader, type);
        }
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
            { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenPatch.java:486", failure); 
                nativecore_AvatarDefense1.transcenDetail("HIDDEN_PATCH_SKIP","name="+name+" cause="+failure);
                byte[] fallback = (type != null && DEOPT_RETRANSFORM_TARGET.get() == type) ? bytes : null;
                return nativecore_FirstProtect.transcenFinish(fallback,bytes,loader,type);
            }
        }else
        {
            byte[] normalized=nativecore_TranscenFrameRepair.transcenNormalize(loader,type,bytes);
            result=transcenRewrite(loader,type,normalized);
            if(result==null&&normalized!=bytes)result=normalized;
        }
        TRANSCEN_SEEN.add(new TranscenClassKey(loader,name));
        if (result == null && type != null && DEOPT_RETRANSFORM_TARGET.get() == type) {
            result = bytes;
        }
        nativecore_AvatarDefense1.transcenDetail("PATCH_END","name="+name+" changed="+(result!=null)+" elapsedUs="+(System.nanoTime()-started)/1000L);
        return nativecore_FirstProtect.transcenFinish(result,bytes,loader,type);
    }
    public static final void transcenTransformFailed(String name,ClassLoader loader,Class<?> type,Throwable failure)
    {
        nativecore_AvatarDefense1.transcenFatal("native ClassFileLoadHook name="+name+" loader="+loader+" type="+nativecore_AvatarDefense1.transcenType(type),failure);
    }
    static final byte[] transcenPrebuildVanillaBytes(ClassLoader loader, Class<?> type, byte[] cleanBytes) {
        if (cleanBytes == null || cleanBytes.length < 16) return null;
        byte[] patched = transcenRewriteCore(loader, type, cleanBytes, false);
        return patched != null ? patched : cleanBytes;
    }
    private static final byte[] transcenRewrite(ClassLoader loader, Class<?> type, byte[] bytes) {
        if (type != null && nativecore_VanillaClassRestorer.isPrebuiltRedefine(type)) {
            return null;
        }
        return transcenRewriteCore(loader, type, bytes, true);
    }
    private static final byte[] transcenRewriteCore(ClassLoader loader, Class<?> type, byte[] bytes, boolean allowVanillaMerge) {
        String ownName = new ClassReader(bytes).getClassName();
        if (nativecore_AllReturnClass.transcenVisualLibrary(ownName)) return null;
        if (type != null ? nativecore_InterceptedWhitelist.isOwn(type) : nativecore_InterceptedWhitelist.isOwnResource(loader, ownName)) {
            if (ownName.contains("/0x") || ownName.contains("+0x") || ownName.contains("$$Lambda") || ownName.contains("$Lambda$")) return null;
            byte[] clean = transcenReadCleanOwnBytes(loader, ownName);
            return clean != null && !java.util.Arrays.equals(bytes, clean) ? clean : null;
        }
        boolean forceFrames = nativecore_TranscenFrameRepair.isForceRecomputeFrames();
        boolean mergeVanilla = allowVanillaMerge && nativecore_VanillaClassRestorer.shouldMergeDuringTransform(loader, type, ownName);
        TranscenClassKey cacheKey = new TranscenClassKey(loader, ownName);
        long[] inputFp = null;
        if (allowVanillaMerge && !mergeVanilla && !forceFrames && type != null && DEOPT_RETRANSFORM_TARGET.get() != type) {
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
        reader.accept(node, forceFrames ? ClassReader.SKIP_FRAMES : 0);
        boolean changed = restoredVanilla || sans != null || forceFrames;
        boolean foreignGameClass = nativecore_InterceptedWhitelist.isForeignResource(loader, node.name) && nativecore_AllReturnClass.transcenGameLoader(loader);
        boolean foreignBodyRenderHost = foreignGameClass
                && net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT
                && !isHudOrBarRenderClass(node.name)
                && !isEntityRendererSuper(node.superName);
        boolean isSynchedEntityData = node.name.equals("net/minecraft/network/syncher/SynchedEntityData");
        boolean isEntityClass = node.name.equals("net/minecraft/world/entity/Entity");
        boolean isLivingEntityClass = node.name.equals("net/minecraft/world/entity/LivingEntity");
        boolean isMinecraftClientClass = node.name.equals("net/minecraft/client/Minecraft");
        boolean isMixinEntityHost = MIXIN_ENTITY_HOSTS.contains(node.name);
        boolean isMixinContainerHost = MIXIN_CONTAINER_HOSTS.contains(node.name);
        boolean isEntityTickListClass = node.name.equals("net/minecraft/world/level/entity/EntityTickList");
        boolean isServerPacketListener = node.name.equals("net/minecraft/server/network/ServerGamePacketListenerImpl");
        boolean isClientPacketListener = node.name.equals("net/minecraft/client/multiplayer/ClientPacketListener");
        boolean isTrackedEntityClass = node.name.equals("net/minecraft/server/level/ChunkMap$TrackedEntity");
        boolean isLevelEntityCallbacks = node.name.equals("net/minecraft/server/level/ServerLevel$EntityCallbacks")
                || node.name.equals("net/minecraft/client/multiplayer/ClientLevel$EntityCallbacks");
        boolean isBufferBuilder = node.name.equals("com/mojang/blaze3d/vertex/BufferBuilder");
        for (MethodNode method : node.methods) {
            if (isBufferBuilder
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && !transcenHasHook(method, "isRedTintActive")) {
                if ((method.name.equals("m_6122_") || method.name.equals("color"))
                        && method.desc.equals("(IIII)Lcom/mojang/blaze3d/vertex/VertexConsumer;")) {
                    InsnList patch = new InsnList();
                    LabelNode skip = new LabelNode();
                    patch.add(new FieldInsnNode(Opcodes.GETSTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "ANY_RED_TINT_ACTIVE", "Z"));
                    patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "isRedTintActive", "()Z", false));
                    patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 1));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "tintRedR", "(I)I", false));
                    patch.add(new VarInsnNode(Opcodes.ISTORE, 1));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 2));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "tintRedGB", "(I)I", false));
                    patch.add(new VarInsnNode(Opcodes.ISTORE, 2));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 3));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "tintRedGB", "(I)I", false));
                    patch.add(new VarInsnNode(Opcodes.ISTORE, 3));
                    patch.add(skip);
                    patch.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(patch);
                    changed = true;
                } else if ((method.name.equals("m_5954_") || method.name.equals("vertex"))
                        && method.desc.equals("(FFFFFFFFFIIFFF)V")) {
                    InsnList patch = new InsnList();
                    LabelNode skip = new LabelNode();
                    patch.add(new FieldInsnNode(Opcodes.GETSTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "ANY_RED_TINT_ACTIVE", "Z"));
                    patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "isRedTintActive", "()Z", false));
                    patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                    patch.add(new VarInsnNode(Opcodes.FLOAD, 4));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "tintRedRF", "(F)F", false));
                    patch.add(new VarInsnNode(Opcodes.FSTORE, 4));
                    patch.add(new VarInsnNode(Opcodes.FLOAD, 5));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "tintRedGBF", "(F)F", false));
                    patch.add(new VarInsnNode(Opcodes.FSTORE, 5));
                    patch.add(new VarInsnNode(Opcodes.FLOAD, 6));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "tintRedGBF", "(F)F", false));
                    patch.add(new VarInsnNode(Opcodes.FSTORE, 6));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass", "hurtOverlayPacked", "()I", false));
                    patch.add(new VarInsnNode(Opcodes.ISTORE, 10));
                    patch.add(skip);
                    patch.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(patch);
                    changed = true;
                }
            }
            if (foreignBodyRenderHost
                    && (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && !method.name.startsWith("<")) {
                // Inject 3D world-space tumble + GPU diff red-tint ONLY into methods that BOTH upload
                // Matrix4f.get(float[]) AND perform an actual in-process OpenGL / native draw call
                // (never mutates separate D3D11/overlay camera validators or non-GL matrices).
                boolean hasGlOrNativeDrawCall = false;
                for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode) {
                        MethodInsnNode mi = (MethodInsnNode) insn;
                        if (mi.owner.startsWith("org/lwjgl/opengl/GL")
                                || (!mi.owner.startsWith("net/minecraft/")
                                        && !mi.owner.startsWith("com/mojang/")
                                        && !mi.owner.startsWith("org/joml/")
                                        && !mi.owner.startsWith("java/")
                                        && (mi.name.startsWith("draw") || mi.name.startsWith("render")))) {
                            hasGlOrNativeDrawCall = true;
                            break;
                        }
                    }
                }
                boolean hasMat4Upload = false;
                if (hasGlOrNativeDrawCall && !transcenHasHook(method, "tumbleForeignMatrix4f")) {
                    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                        AbstractInsnNode next = insn.getNext();
                        if (insn instanceof MethodInsnNode) {
                            MethodInsnNode mi = (MethodInsnNode) insn;
                            if (mi.getOpcode() == Opcodes.INVOKEVIRTUAL
                                    && "org/joml/Matrix4f".equals(mi.owner)
                                    && "get".equals(mi.name)
                                    && "([F)[F".equals(mi.desc)) {
                                InsnList matPatch = new InsnList();
                                matPatch.add(new org.objectweb.asm.tree.LdcInsnNode(node.name));
                                matPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                        "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass",
                                        "tumbleForeignMatrix4f",
                                        "([FLjava/lang/String;)[F",
                                        false));
                                method.instructions.insert(mi, matPatch);
                                hasMat4Upload = true;
                                changed = true;
                            }
                        }
                        insn = next;
                    }
                }
                if (hasMat4Upload
                        && Type.getReturnType(method.desc).getSort() == Type.VOID
                        && !transcenHasHook(method, "enterForeignNativeDraw")) {
                    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                        AbstractInsnNode next = insn.getNext();
                        int op = insn.getOpcode();
                        if (op == Opcodes.RETURN || op == Opcodes.ATHROW) {
                            InsnList exitPatch = new InsnList();
                            exitPatch.add(new org.objectweb.asm.tree.LdcInsnNode(node.name));
                            exitPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                    "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass",
                                    "exitForeignNativeDraw",
                                    "(Ljava/lang/String;)V",
                                    false));
                            method.instructions.insertBefore(insn, exitPatch);
                        }
                        insn = next;
                    }
                    InsnList enterPatch = new InsnList();
                    enterPatch.add(new org.objectweb.asm.tree.LdcInsnNode(node.name));
                    enterPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass",
                            "enterForeignNativeDraw",
                            "(Ljava/lang/String;)V",
                            false));
                    method.instructions.insert(enterPatch);
                    changed = true;
                }
                // Inject red-tint scope into independent foreign RenderLevelStageEvent handlers.
                if ("(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V".equals(method.desc)
                        && !transcenHasHook(method, "enterForeignRenderStage")) {
                    int eventSlot = (method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
                    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                        AbstractInsnNode next = insn.getNext();
                        int op = insn.getOpcode();
                        if (op == Opcodes.RETURN || op == Opcodes.ATHROW) {
                            InsnList exitPatch = new InsnList();
                            exitPatch.add(new org.objectweb.asm.tree.LdcInsnNode(node.name));
                            exitPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                    "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass",
                                    "exitForeignRenderStage",
                                    "(Ljava/lang/String;)V",
                                    false));
                            method.instructions.insertBefore(insn, exitPatch);
                        }
                        insn = next;
                    }
                    InsnList enterPatch = new InsnList();
                    enterPatch.add(new org.objectweb.asm.tree.LdcInsnNode(node.name));
                    enterPatch.add(new VarInsnNode(Opcodes.ALOAD, eventSlot));
                    enterPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass",
                            "enterForeignRenderStage",
                            "(Ljava/lang/String;Ljava/lang/Object;)V",
                            false));
                    method.instructions.insert(enterPatch);
                    changed = true;
                }
            }
            if (foreignBodyRenderHost
                    && (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && !method.name.startsWith("<")
                    && !transcenHasHook(method, "enterForeignRender")) {
                int retSort = Type.getReturnType(method.desc).getSort();
                if (retSort == Type.VOID || retSort == Type.BOOLEAN) {
                    int stateSlot = -1;
                    int poseSlot = -1;
                    int bufSlot = -1;
                    int argSlot = (method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
                    for (Type argument : Type.getArgumentTypes(method.desc)) {
                        if (argument.getSort() == Type.OBJECT) {
                            String internal = argument.getInternalName();
                            if ("com/mojang/blaze3d/vertex/PoseStack".equals(internal)) {
                                if (poseSlot < 0) {
                                    poseSlot = argSlot;
                                }
                            } else if ("net/minecraft/client/renderer/MultiBufferSource".equals(internal)) {
                                if (bufSlot < 0) {
                                    bufSlot = argSlot;
                                }
                            } else if (stateSlot < 0 && isForeignRenderStateType(internal)) {
                                stateSlot = argSlot;
                            }
                        }
                        argSlot += argument.getSize();
                    }
                    if (stateSlot >= 0 && poseSlot >= 0) {
                        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                            AbstractInsnNode next = insn.getNext();
                            int op = insn.getOpcode();
                            if (op == Opcodes.RETURN || op == Opcodes.IRETURN || op == Opcodes.ATHROW) {
                                InsnList exitPatch = new InsnList();
                                exitPatch.add(new VarInsnNode(Opcodes.ALOAD, stateSlot));
                                exitPatch.add(new VarInsnNode(Opcodes.ALOAD, poseSlot));
                                exitPatch.add(bufSlot >= 0 ? new VarInsnNode(Opcodes.ALOAD, bufSlot) : new InsnNode(Opcodes.ACONST_NULL));
                                exitPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                        "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass",
                                        "exitForeignRender",
                                        "(Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
                                        false));
                                method.instructions.insertBefore(insn, exitPatch);
                            }
                            insn = next;
                        }
                        InsnList enterPatch = new InsnList();
                        enterPatch.add(new VarInsnNode(Opcodes.ALOAD, stateSlot));
                        enterPatch.add(new VarInsnNode(Opcodes.ALOAD, poseSlot));
                        enterPatch.add(bufSlot >= 0 ? new VarInsnNode(Opcodes.ALOAD, bufSlot) : new InsnNode(Opcodes.ACONST_NULL));
                        enterPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                "net/minecraft/lessiertranscen/AvatarAbsoluteKillRenderClass",
                                "enterForeignRender",
                                "(Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
                                false));
                        method.instructions.insert(enterPatch);
                        changed = true;
                    }
                }
            }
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
                            else if (fname.equals("type") || fname.equals("f_19847_")) handler = "guardEntityType";
                            else if (desc.equals("Lnet/minecraft/world/level/Level;") && (fname.equals("level") || fname.equals("f_19853_"))) handler = "transcenLevel";
                            else if (desc.equals("Z") && (fname.equals("noPhysics") || fname.equals("f_19794_"))) handler = "transcenNoPhysics";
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
            if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && method.instructions.size() > 0
                    && isMixinContainerHost
                    && method.name.startsWith("handler$")
                    && !method.name.contains("$lessiertranscen$")
                    && method.desc.endsWith(")V")
                    && !transcenHasHook(method, "enterMixinCirGuard")
                    && !transcenHasHook(method, "enterMixinListGuard")
                    && !transcenHasHook(method, "isProtectedLookupArg")
                    && !transcenHasHook(method, "isProtectedEntityId")
                    && !transcenHasHook(method, "hasProtectedAvatarInTickList")) {
                boolean isStaticHandler = (method.access & Opcodes.ACC_STATIC) != 0;
                int argSlot = isStaticHandler ? 0 : 1;
                int cirSlot = -1;
                int listSlot = -1;
                boolean hasConsumerParam = false;
                List<Integer> lookupObjSlots = null;
                for (Type argType : Type.getArgumentTypes(method.desc)) {
                    if (argType.getSort() == Type.OBJECT) {
                        String internal = argType.getInternalName();
                        if ("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable".equals(internal)) {
                            if (cirSlot < 0) {
                                cirSlot = argSlot;
                            }
                        } else if ("java/util/List".equals(internal)) {
                            if (listSlot < 0) {
                                listSlot = argSlot;
                            }
                        } else if ("java/util/function/Consumer".equals(internal)) {
                            hasConsumerParam = true;
                        } else if ("net/minecraft/world/entity/Entity".equals(internal)
                                || "net/minecraft/world/level/entity/EntityAccess".equals(internal)
                                || "java/lang/Object".equals(internal)
                                || "java/util/UUID".equals(internal)) {
                            if (lookupObjSlots == null) {
                                lookupObjSlots = new ArrayList<>(2);
                            }
                            lookupObjSlots.add(argSlot);
                        }
                    }
                    argSlot += argType.getSize();
                }
                int singleIntLookupSlot = (cirSlot >= 0
                        && method.desc.equals("(ILorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"))
                        ? (isStaticHandler ? 0 : 1)
                        : -1;
                if (cirSlot >= 0) {
                    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                        AbstractInsnNode next = insn.getNext();
                        int op = insn.getOpcode();
                        if (op == Opcodes.RETURN || op == Opcodes.ATHROW) {
                            InsnList exitPatch = new InsnList();
                            exitPatch.add(isStaticHandler ? new InsnNode(Opcodes.ACONST_NULL) : new VarInsnNode(Opcodes.ALOAD, 0));
                            exitPatch.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
                            exitPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                    "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                                    "exitMixinCirGuard",
                                    "(Ljava/lang/Object;Ljava/lang/Object;)V",
                                    false));
                            method.instructions.insertBefore(insn, exitPatch);
                        }
                        insn = next;
                    }
                } else if (listSlot >= 0) {
                    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                        AbstractInsnNode next = insn.getNext();
                        int op = insn.getOpcode();
                        if (op == Opcodes.RETURN || op == Opcodes.ATHROW) {
                            InsnList exitPatch = new InsnList();
                            exitPatch.add(new VarInsnNode(Opcodes.ALOAD, listSlot));
                            exitPatch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                    "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                                    "exitMixinListGuard",
                                    "(Ljava/lang/Object;)V",
                                    false));
                            method.instructions.insertBefore(insn, exitPatch);
                        }
                        insn = next;
                    }
                }
                InsnList head = new InsnList();
                if (isEntityTickListClass && !isStaticHandler && hasConsumerParam) {
                    LabelNode resume = new LabelNode();
                    head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                            "hasProtectedAvatarInTickList",
                            "(Ljava/lang/Object;)Z",
                            false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                    head.add(new InsnNode(Opcodes.RETURN));
                    head.add(resume);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                }
                if (singleIntLookupSlot >= 0) {
                    LabelNode resume = new LabelNode();
                    head.add(new VarInsnNode(Opcodes.ILOAD, singleIntLookupSlot));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                            "isProtectedEntityId",
                            "(I)Z",
                            false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                    head.add(new InsnNode(Opcodes.RETURN));
                    head.add(resume);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                }
                if (lookupObjSlots != null) {
                    for (int i = 0; i < lookupObjSlots.size(); i++) {
                        LabelNode resume = new LabelNode();
                        head.add(new VarInsnNode(Opcodes.ALOAD, lookupObjSlots.get(i)));
                        head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                                "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                                "isProtectedLookupArg",
                                "(Ljava/lang/Object;)Z",
                                false));
                        head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                        head.add(new InsnNode(Opcodes.RETURN));
                        head.add(resume);
                        head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    }
                }
                if (cirSlot >= 0) {
                    LabelNode resume = new LabelNode();
                    head.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                            "enterMixinCirGuard",
                            "(Ljava/lang/Object;)Z",
                            false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                    head.add(new InsnNode(Opcodes.RETURN));
                    head.add(resume);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                } else if (listSlot >= 0) {
                    head.add(new VarInsnNode(Opcodes.ALOAD, listSlot));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                            "enterMixinListGuard",
                            "(Ljava/lang/Object;)V",
                            false));
                }
                if (head.size() > 0) {
                    method.instructions.insert(head);
                    changed = true;
                }
            }
            if ((method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
            if (isMixinEntityHost
                    && method.instructions.size() > 0
                    && method.name.startsWith("handler$")
                    && !method.name.contains("$lessiertranscen$")
                    && method.desc.endsWith(")V")
                    && !transcenHasHook(method, "transcenProtected")) {
                LabelNode resume = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                        "transcenProtected",
                        "(Ljava/lang/Object;)Z",
                        false));
                head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                head.add(new InsnNode(Opcodes.RETURN));
                head.add(resume);
                head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(head);
                changed = true;
            }
            if (isServerPacketListener
                    && (method.name.equals("send") || method.name.equals("m_9829_") || method.name.equals("m_243119_"))
                    && (method.desc.equals("(Lnet/minecraft/network/protocol/Packet;)V")
                            || method.desc.equals("(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V"))
                    && !transcenHasHook(method, "filterRemoveEntitiesPacket")) {
                LabelNode resume = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                        "filterRemoveEntitiesPacket",
                        "(Lnet/minecraft/network/protocol/Packet;)Lnet/minecraft/network/protocol/Packet;",
                        false));
                head.add(new InsnNode(Opcodes.DUP));
                head.add(new JumpInsnNode(Opcodes.IFNONNULL, resume));
                head.add(new InsnNode(Opcodes.POP));
                head.add(new InsnNode(Opcodes.RETURN));
                head.add(resume);
                head.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[] {"net/minecraft/network/protocol/Packet"}));
                head.add(new VarInsnNode(Opcodes.ASTORE, 1));
                method.instructions.insert(head);
                changed = true;
            }
            if (isClientPacketListener
                    && (method.name.equals("handleRemoveEntities") || method.name.equals("m_182047_"))
                    && method.desc.equals("(Lnet/minecraft/network/protocol/game/ClientboundRemoveEntitiesPacket;)V")
                    && !transcenHasHook(method, "filterRemoveEntitiesPacket")) {
                LabelNode resume = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                        "filterRemoveEntitiesPacket",
                        "(Lnet/minecraft/network/protocol/Packet;)Lnet/minecraft/network/protocol/Packet;",
                        false));
                head.add(new InsnNode(Opcodes.DUP));
                head.add(new JumpInsnNode(Opcodes.IFNONNULL, resume));
                head.add(new InsnNode(Opcodes.POP));
                head.add(new InsnNode(Opcodes.RETURN));
                head.add(resume);
                head.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[] {"net/minecraft/network/protocol/Packet"}));
                head.add(new TypeInsnNode(Opcodes.CHECKCAST, "net/minecraft/network/protocol/game/ClientboundRemoveEntitiesPacket"));
                head.add(new VarInsnNode(Opcodes.ASTORE, 1));
                method.instructions.insert(head);
                changed = true;
            }
            if (isTrackedEntityClass
                    && (method.name.equals("broadcastRemoved") || method.name.equals("m_140482_"))
                    && method.desc.equals("()V")
                    && !transcenHasHook(method, "isTrackedEntityProtected")) {
                LabelNode resume = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                        "isTrackedEntityProtected",
                        "(Ljava/lang/Object;)Z",
                        false));
                head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                head.add(new InsnNode(Opcodes.RETURN));
                head.add(resume);
                head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(head);
                changed = true;
            }
            if (isLevelEntityCallbacks
                    && (method.name.equals("onTrackingEnd") || method.name.equals("m_141983_")
                            || method.name.equals("onTickingEnd") || method.name.equals("m_141981_")
                            || method.name.equals("onDestroyed") || method.name.equals("m_141986_"))
                    && (method.desc.equals("(Lnet/minecraft/world/entity/Entity;)V")
                            || method.desc.equals("(Ljava/lang/Object;)V"))
                    && !transcenHasHook(method, "transcenProtected")) {
                LabelNode resume = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "net/minecraft/lessiertranscen/nativecore_TranscenHolderProtect",
                        "transcenProtected",
                        "(Ljava/lang/Object;)Z",
                        false));
                head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
                head.add(new InsnNode(Opcodes.RETURN));
                head.add(resume);
                head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(head);
                changed = true;
            }
            if (isMinecraftClientClass
                    && (method.name.equals("m_202354_") || method.name.equals("startAttack"))
                    && method.desc.equals("()Z")
                    && !transcenHasHook(method, "onJvmtiStartAttack")) {
                LabelNode skip = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/EndOfSrpLiteClientClass", "onJvmtiStartAttack", "(Lnet/minecraft/client/Minecraft;)Z", false));
                head.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                head.add(new InsnNode(Opcodes.ICONST_0));
                head.add(new InsnNode(Opcodes.IRETURN));
                head.add(skip);
                head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(head);
                changed = true;
            }
            if (isMinecraftClientClass
                    && (method.name.equals("m_91277_") || method.name.equals("startUseItem"))
                    && method.desc.equals("()V")
                    && !transcenHasHook(method, "onJvmtiStartUseItem")) {
                LabelNode skip = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraft/lessiertranscen/EndOfSrpLiteClientClass", "onJvmtiStartUseItem", "(Lnet/minecraft/client/Minecraft;)Z", false));
                head.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                head.add(new InsnNode(Opcodes.RETURN));
                head.add(skip);
                head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(head);
                changed = true;
            }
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
        changed |= nativecore_AllReturnClass.transcenGuard(node, loader);
        if (loader != null && (foreignGameClass || boot_Boot2.isForeignModClass(node.name))) {
            changed |= boot_Boot2.wrapAllTryCatchNode(node);
        }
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
        ClassWriter writer = forceFrames
                ? nativecore_TranscenFrameRepair.transcenFrameWriter(reader, loader)
                : new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        byte[] out = writer.toByteArray();
        EMITTED_FINGERPRINTS.put(cacheKey, fingerprintBytes(out));
        return out;
    }
    private static final boolean isEntityRendererSuper(String superName) {
        if (superName == null) {
            return false;
        }
        return superName.startsWith("net/minecraft/client/renderer/")
                || superName.startsWith("software/bernie/geckolib/renderer/")
                || superName.contains("EntityRenderer")
                || superName.contains("MobRenderer")
                || superName.contains("RenderLayer");
    }

    private static final boolean isHudOrBarRenderClass(String internalName) {
        if (internalName == null) {
            return true;
        }
        int slash = internalName.lastIndexOf('/');
        String simple = slash >= 0 ? internalName.substring(slash + 1) : internalName;
        return simple.contains("Health") || simple.contains("Bar") || simple.contains("Hud")
                || simple.contains("HUD") || simple.contains("Gui") || simple.contains("GUI")
                || simple.contains("Overlay") || simple.contains("Screen") || simple.contains("Tooltip");
    }

    private static final boolean isForeignRenderStateType(String internalName) {
        if (internalName == null) {
            return false;
        }
        return !internalName.startsWith("net/minecraft/")
                && !internalName.startsWith("com/mojang/")
                && !internalName.startsWith("net/minecraftforge/")
                && !internalName.startsWith("java/")
                && !internalName.startsWith("javax/")
                && !internalName.startsWith("org/")
                && !internalName.startsWith("com/google/")
                && !internalName.startsWith("it/unimi/");
    }

    private static final boolean transcenHasHook(MethodNode method,String name)
    {for(AbstractInsnNode instruction:method.instructions)if(instruction instanceof MethodInsnNode)
    {MethodInsnNode call=(MethodInsnNode)instruction;if(call.owner.startsWith("net/minecraft/lessiertranscen/")&&call.name.equals(name))return true;}return false;}
}
