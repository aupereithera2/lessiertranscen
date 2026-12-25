package net.minecraftforge.lessiertranscen;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import net.minecraft.world.entity.*;

/** MC health/death contracts and the separately switchable CFLH allReturn. */
public final class TranscenPatch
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
        {AvatarDefense1.transcenFatal("await mandatory defense readiness",failure);}
    }
    private static final Set<Class<?>> TRANSCEN_READY=Collections.newSetFromMap(new TranscenWeakIdentityMap<>());
    private static final Set<Class<?>> TRANSCEN_SKIP_RETRANSFORM=Collections.newSetFromMap(new TranscenWeakIdentityMap<>());
    private static final ThreadLocal<Class<?>> DEOPT_RETRANSFORM_TARGET = new ThreadLocal<Class<?>>();
    private static final ThreadLocal<Class<?>> CLEAN_REDEFINE_TARGET = new ThreadLocal<Class<?>>();
    private static final Map<TranscenClassKey, long[]> EMITTED_FINGERPRINTS = new java.util.concurrent.ConcurrentHashMap<>();

    static final boolean tryRedefineFromCleanResource(Class<?> type) {
        if (type == null || type.isHidden() || type.isArray() || type.isPrimitive() || !transcenInstalled) {
            return false;
        }
        ClassLoader loader = type.getClassLoader();
        String slash = type.getName().replace('.', '/');
        byte[] cleanBytes = InterceptedWhitelist.isOwn(type)
                ? boot_Boot2.readCleanOwnClassBytes(slash)
                : InterceptedWhitelist.readCleanWhitelistedBytes(type, slash);
        if (cleanBytes == null) {
            String res = slash + ".class";
            try (java.io.InputStream in = loader == null
                    ? ClassLoader.getSystemResourceAsStream(res)
                    : loader.getResourceAsStream(res)) {
                if (in != null) {
                    cleanBytes = in.readAllBytes();
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:40", ignored); 
                return false;
            }
        }
        if (cleanBytes == null || cleanBytes.length < 16) {
            return false;
        }
        byte[] rebuilt;
        try {
            byte[] patched = transcenRewriteCore(loader, type, cleanBytes, false);
            rebuilt = patched != null ? patched : cleanBytes;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:50", ignored); 
            return false;
        }
        Class<?> prev = CLEAN_REDEFINE_TARGET.get();
        CLEAN_REDEFINE_TARGET.set(type);
        try {
            return TranscenNative.redefine(type, rebuilt);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:57", ignored); 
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
            return TranscenNative.retransformForDeopt(type);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:79", ignored); 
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
            "net/minecraft/world/level/entity/LevelEntityGetterAdapter",
            "net/minecraft/server/level/ServerLevel",
            "net/minecraft/util/ClassInstanceMultiMap");
    private static final Set<String> STORAGE_FIELDS = Set.of(
            "byId", "f_156807_", "byUuid", "f_156808_", "active", "f_156903_",
            "entityMap", "f_140150_", "knownUuids", "f_157491_", "visibleEntityStorage", "f_157494_",
            "sectionStorage", "f_157495_", "f_156941_", "visibleEntities", "f_156940_",
            "sections", "f_156852_", "sectionIds", "f_156853_", "storage", "f_156827_",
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
    private TranscenPatch()
    {}
    static final synchronized void transcenStart()
    {
        if(transcenInstalled)return;
        try
        {
        AvatarDefense1.transcenOpen();AvatarDefense1.transcenPhase("INDEXING");
        // Resolve ASM and handler classes before enabling the recursive VM class-load callback.
        new ClassNode();new ClassWriter(0);new InsnList();Class.forName("net.minecraftforge.lessiertranscen.InterceptedWhitelist");Class.forName("net.minecraftforge.lessiertranscen.VanillaClassRestorer");Class.forName("net.minecraftforge.lessiertranscen.AntiByteCodeModifying");AllReturnClass.transcenPrepare();Class.forName("net.minecraftforge.lessiertranscen.boot_DirectMemory");Class.forName("net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass");Class.forName("net.minecraftforge.lessiertranscen.boot_UnsafeInterceptor");Class.forName("net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass");Class.forName("net.minecraftforge.lessiertranscen.AvatarKillselfClass");Class.forName("net.minecraftforge.lessiertranscen.AvatarEntityGetterClass");Class.forName("net.minecraftforge.lessiertranscen.AvatarLevelDefenseClass");Class.forName("net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass");Class.forName("net.minecraftforge.lessiertranscen.TranscenAuthority");Class.forName("net.minecraftforge.lessiertranscen.HealthFieldAnalyser");
        TranscenFrameRepair.transcenWarm();FirstProtect.transcenWarm();
        BootGateBridge.wire();
        if(!TranscenNative.install(TranscenPatch.class))throw new IllegalStateException("Native class-load health protection unavailable");
        transcenInstalled=true;AvatarDefense1.transcenPhase("NATIVE_INSTALLED");transcenRequired(Entity.class);transcenEnsure(net.minecraft.world.entity.monster.Zombie.class);transcenEnsure(LivingEntity.class);transcenRequired(net.minecraft.network.syncher.SynchedEntityData.class);transcenRequired(net.minecraft.world.level.entity.EntityTickList.class);
        HealthClampAgent.startJvmtiSweep();
        final Class<?>[] loaded=TranscenNative.loadedClasses();
        if(loaded==null)throw new IllegalStateException("JVMTI loaded-class enumeration failed");
        transcenVerifyOwnLoaded(loaded);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(boot_AliceHotSpot.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(boot_DirectMemory.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AntiByteCodeModifying.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(TranscenNative.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(TranscenHolderProtect.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarRessurectClass.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarEntityDefenseClass.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(net.minecraftforge.lessiertranscen.boot_UnsafeInterceptor.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.protectClassMetadata(AvatarLevelDefenseClass.class);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.neutralizeForeignManagerHooks();
        AvatarDefense1.transcenEvent("LOADED_CLASSES","count="+loaded.length);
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
                    ||name.equals("net.minecraft.client.particle.ParticleEngine")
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
        AvatarDefense1.transcenPhase("PREPARING_CLASSES");
        transcenRecheck(loaded);
        final Class<?>[] refreshed=TranscenNative.loadedClasses();
        VanillaClassRestorer.indexLoadedClasses(refreshed);
        ConstMethodPatcher.neuterKakikuHotspots(refreshed);
        AvatarAbsoluteKillClass.warmupIndex();
        AvatarLevelDefenseClass.neuterCommandEventPermanent();
        AntiByteCodeModifying.scanLoadedOwnClasses(refreshed);
        boot_KlassptrAvatarClass.protectCoreMethodSlots();
        AvatarDefense1.transcenPhase("READY");
        TRANSCEN_BOOT.complete(null);
        }catch(Throwable failure)
        {TRANSCEN_BOOT.completeExceptionally(failure);AvatarDefense1.transcenFatal("install mandatory native/class guards",failure);}
    }

    private static final byte[] transcenReadCleanOwnBytes(ClassLoader loader, String ownName) {
        byte[] direct = boot_Boot2.readCleanOwnClassBytes(ownName);
        if (direct != null) {
            return direct;
        }
        String res = ownName + ".class";
        ClassLoader ownLoader = TranscenPatch.class.getClassLoader();
        try (java.io.InputStream stream = ownLoader != null ? ownLoader.getResourceAsStream(res) : null) {
            if (stream != null) {
                return stream.readAllBytes();
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:229", ignored); 
        }
        if (loader != null && loader != ownLoader) {
            try (java.io.InputStream stream = loader.getResourceAsStream(res)) {
                if (stream != null) {
                    return stream.readAllBytes();
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:236", ignored); 
            }
        }
        return null;
    }

    private static final void transcenVerifyOwnLoaded(Class<?>[] loaded) {
        List<Class<?>> ownTypes = new ArrayList<Class<?>>();
        List<byte[]> cleanPayloads = new ArrayList<byte[]>();
        java.util.Map<String, byte[]> dmCleanMap = null;
        try {
            ClassLoader ownLoader = TranscenPatch.class.getClassLoader();
            for (int i = 0; i < loaded.length; i++) {
                Class<?> type = loaded[i];
                if (type == null || type.isArray() || type.isPrimitive() || type.isInterface() || type.isHidden()) {
                    continue;
                }
                if (type.getClassLoader() != ownLoader) {
                    continue;
                }
                String name = type.getName();
                if (!InterceptedWhitelist.isOwn(type)
                        || name.contains("/0x") || name.contains("+0x")
                        || name.contains("$$Lambda") || name.contains("$Lambda$")
                        || name.contains("$Proxy")) {
                    continue;
                }
                String internal = name.replace('.', '/');
                byte[] clean;
                if (internal.equals("net/minecraftforge/lessiertranscen/boot_DirectMemory")
                        || internal.startsWith("net/minecraftforge/lessiertranscen/boot_DirectMemory$")
                        || internal.equals("net/minecraftforge/lessiertranscen/boot_VaultKey")
                        || internal.startsWith("net/minecraftforge/lessiertranscen/boot_VaultKey$")) {
                    if (dmCleanMap == null) {
                        dmCleanMap = boot_Stage0.extractCleanDirectMemoryClasses(TranscenPatch.class);
                    }
                    clean = dmCleanMap != null ? dmCleanMap.get(internal) : null;
                    if (clean == null) {
                        clean = transcenReadCleanOwnBytes(type.getClassLoader(), internal);
                    }
                } else {
                    clean = transcenReadCleanOwnBytes(type.getClassLoader(), internal);
                }
                if (clean != null && clean.length >= 16) {
                    ownTypes.add(type);
                    cleanPayloads.add(clean);
                }
            }
            if (!ownTypes.isEmpty()) {
                Class<?>[] typeArr = ownTypes.toArray(new Class<?>[0]);
                byte[][] bytesArr = cleanPayloads.toArray(new byte[0][]);
                boolean batchOk = TranscenNative.redefineOwnBatch(typeArr, bytesArr);
                if (!batchOk) {
                    for (int i = 0; i < typeArr.length; i++) {
                        TranscenNative.redefineOwn(typeArr[i], bytesArr[i]);
                    }
                }
                boot_DirectMemory.verifyStubLocks();
            }
        } finally {
            if (dmCleanMap != null) {
                for (byte[] b : dmCleanMap.values()) {
                    if (b != null) {
                        java.util.Arrays.fill(b, (byte) 0);
                    }
                }
            }
        }
    }
    private static final void transcenRequired(Class<?> type)
    {
        if(TRANSCEN_SKIP_RETRANSFORM.contains(type))return;
        AvatarDefense1.transcenEvent("CLASS_BEGIN",AvatarDefense1.transcenType(type));
        if(!TranscenFrameRepair.transcenSingle(type))
        {
            TRANSCEN_SKIP_RETRANSFORM.add(type);
            AvatarDefense1.transcenEvent("RETRANSFORM_SKIP",AvatarDefense1.transcenType(type)+"; "+TranscenNative.retransformFailure());
            return;
        }
        AvatarDefense1.transcenEvent("CLASS_READY",AvatarDefense1.transcenType(type));
    }
    private static final void transcenRecheck(Class<?>[] loaded)
    {
        HealthFieldAnalyser.scanLoaded(loaded);
        int protectedClasses=0;List<Class<?>> batch=new ArrayList<>();
        for(Class<?> type:loaded)
        {

            String name=type.getName();
            if(AllReturnClass.transcenVisualLibrary(name))
            {
                AvatarDefense1.transcenDetail("GECKOLIB_COMPAT_SKIP",name);continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(type.getClassLoader(),name.replace('.','/')))||TRANSCEN_SKIP_RETRANSFORM.contains(type))continue;
            if(type.isArray()||type.isPrimitive()||type.isHidden()||type.getClassLoader()==null||InterceptedWhitelist.isNonGameLayerLoader(type.getClassLoader())||name.contains("/0x")||name.contains("+0x")||InterceptedWhitelist.isOwn(type)||InterceptedWhitelist.isJdkOrLibrary(type)||(InterceptedWhitelist.isForge(type)&&!name.startsWith("net.minecraftforge.server.command.")))continue;
            if(!transcenModernType(type))continue;
            if(InterceptedWhitelist.isForeign(type))
            {
                try
                {
                    TranscenRecords.transcenPrepare(type);
                }catch(LinkageError|RuntimeException failure)
                {
                    TRANSCEN_SKIP_RETRANSFORM.add(type);
                    AvatarDefense1.transcenEvent("RETRANSFORM_SKIP",AvatarDefense1.transcenType(type)+"; recordPrepare="+failure);
                    continue;
                }
                batch.add(type);if(batch.size()==64)
                {protectedClasses+=transcenBatch(batch);batch.clear();}continue;
            }
            try {
                String slashName = name.replace('.', '/');
                byte[] inspectBytes = InterceptedWhitelist.readCleanWhitelistedBytes(type, slashName);
                if (inspectBytes == null) {
                    try (java.io.InputStream stream = type.getResourceAsStream("/" + slashName + ".class")) {
                        if (stream != null) {
                            inspectBytes = stream.readAllBytes();
                        }
                    }
                }
                if (inspectBytes == null) {
                    AvatarDefense1.transcenDetail("INSPECT_NO_RESOURCE", AvatarDefense1.transcenType(type));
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
                            if((call.getOpcode()==Opcodes.INVOKEVIRTUAL||call.getOpcode()==Opcodes.INVOKEINTERFACE||call.getOpcode()==Opcodes.INVOKESTATIC)&&HealthClampAgent.isWatchedCall(call.owner,call.name,call.desc))
                            {
                                needsRewrite=true;break;
                            }
                        }
                        if(instruction instanceof InvokeDynamicInsnNode)
                        {
                            InvokeDynamicInsnNode indy=(InvokeDynamicInsnNode)instruction;
                            if(indy.bsm!=null&&"java/lang/invoke/LambdaMetafactory".equals(indy.bsm.getOwner())
                                    &&indy.bsmArgs!=null&&indy.bsmArgs.length>=2&&indy.bsmArgs[1] instanceof Handle)
                            {
                                Handle impl=(Handle)indy.bsmArgs[1];
                                if((impl.getTag()==Opcodes.H_INVOKEVIRTUAL||impl.getTag()==Opcodes.H_INVOKEINTERFACE)
                                        &&HealthClampAgent.isWatchedCall(impl.getOwner(),impl.getName(),impl.getDesc()))
                                {
                                    needsRewrite=true;break;
                                }
                            }
                        }
                    }
                    if(needsRewrite)break;
                }
                if(needsRewrite)batch.add(type);
            }catch(java.io.IOException|LinkageError|RuntimeException failure)
            {
                TRANSCEN_SKIP_RETRANSFORM.add(type);
                AvatarDefense1.transcenEvent("RETRANSFORM_SKIP",AvatarDefense1.transcenType(type)+"; inspect="+failure);
                continue;
            }
            if(batch.contains(type))
            {
                try
                {
                    TranscenRecords.transcenPrepare(type);
                }catch(LinkageError|RuntimeException failure)
                {
                    batch.remove(type);
                    TRANSCEN_SKIP_RETRANSFORM.add(type);
                    AvatarDefense1.transcenEvent("RETRANSFORM_SKIP",AvatarDefense1.transcenType(type)+"; recordPrepare="+failure);
                    continue;
                }
            }
            if(batch.size()>=64)
            {protectedClasses+=transcenBatch(batch);batch.clear();}
        }
        protectedClasses+=transcenBatch(batch);
        
    }
    private static final boolean isClassUnlinkable(Class<?> type)
    {
        try
        {
            ClassLoader cl = type.getClassLoader();
            long[] methods = boot_AliceHotSpot.listMethods(type);
            if (methods != null)
            {
                for (int i = 0; i < methods.length; i++)
                {
                    String desc = boot_AliceHotSpot.getMethodDesc(methods[i]);
                    if (desc != null && !desc.isEmpty())
                    {
                        java.lang.invoke.MethodType.fromMethodDescriptorString(desc, cl);
                    }
                }
            }
            boot_AliceHotSpot.getDeclaredFieldsBypass(type);
            return false;
        }catch(LinkageError | TypeNotPresentException ignored)
        {
            return true;
        }catch(Throwable ignored)
        {
            return false;
        }
    }
    private static final int transcenBatch(List<Class<?>> batch)
    {
        if(batch.isEmpty())return 0;
        long started=System.nanoTime();
        for(Class<?> type:batch)AvatarDefense1.transcenDetail("BATCH_MEMBER",AvatarDefense1.transcenType(type));
        if(TranscenFrameRepair.transcenBatchQuiet(batch.toArray(new Class<?>[0])))
        {AvatarDefense1.transcenEvent("BATCH_READY","count="+batch.size()+" elapsedMs="+(System.nanoTime()-started)/1_000_000L);return batch.size();}
        String batchErr=TranscenNative.retransformFailure();
        AvatarDefense1.transcenEvent("BATCH_FAILED","count="+batch.size()+" error="+batchErr+"; checking individual classes");
        List<Class<?>> remaining=batch;
        if(batchErr!=null&&batchErr.contains("jvmtiError=21"))
        {
            List<Class<?>> linkable=new ArrayList<>(batch.size());
            int skipped=0;
            for(Class<?> type:batch)
            {
                if(isClassUnlinkable(type))
                {
                    TRANSCEN_SKIP_RETRANSFORM.add(type);
                    AvatarDefense1.transcenEvent("RETRANSFORM_SKIP",AvatarDefense1.transcenType(type)+"; unlinkable(jvmtiError=21)");
                    skipped++;
                }else
                {
                    linkable.add(type);
                }
            }
            if(linkable.isEmpty())return 0;
            if(skipped>0&&TranscenFrameRepair.transcenBatchQuiet(linkable.toArray(new Class<?>[0])))
            {
                AvatarDefense1.transcenEvent("BATCH_READY","count="+linkable.size()+" skipped="+skipped+" elapsedMs="+(System.nanoTime()-started)/1_000_000L);
                return linkable.size();
            }
            remaining=linkable;
        }
        int changed=0;for(Class<?> type:remaining)
        {
            AvatarDefense1.transcenEvent("RETRY_CLASS",AvatarDefense1.transcenType(type));
            if(TranscenFrameRepair.transcenSingle(type))changed++;
            else
            {
                TRANSCEN_SKIP_RETRANSFORM.add(type);
                AvatarDefense1.transcenEvent("RETRANSFORM_SKIP",AvatarDefense1.transcenType(type)+"; "+TranscenNative.retransformFailure());
            }
        }
        return changed;
    }
    static final void transcenEnsure(Class<?> type)
    {
        if(!transcenInstalled)return;
        try
        {for(Class<?> clazz=type;clazz!=null&&LivingEntity.class.isAssignableFrom(clazz);clazz=clazz.getSuperclass())if(!TRANSCEN_READY.contains(clazz))
        {
            if(ConstMethodPatcher.isClassNeutered(clazz))
            {TRANSCEN_READY.add(clazz);continue;}
            if(clazz.isHidden()||!TranscenNative.isModifiable(clazz))
            {
                String className=clazz.getName();
                boolean trueHidden=className.contains("+0x")||className.contains("/0x");
                if(!InterceptedWhitelist.isTrustedOrOwn(clazz))
                {
                    if(!trueHidden&&!TRANSCEN_SKIP_RETRANSFORM.contains(clazz))
                    {
                        if(TranscenFrameRepair.transcenSingle(clazz))
                        {
                            TRANSCEN_READY.add(clazz);
                            continue;
                        }
                        TRANSCEN_SKIP_RETRANSFORM.add(clazz);
                    }
                    if(AllReturnClass.transcenActive)
                    {
                        ConstMethodPatcher.neuterEntityClass(clazz);
                        TRANSCEN_READY.add(clazz);
                    }
                }
                continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(clazz.getClassLoader(),clazz.getName().replace('.','/'))))
            {TRANSCEN_READY.add(clazz);continue;}
            transcenRequired(clazz);TRANSCEN_READY.add(clazz);
        }}catch(Throwable failure)
        {AvatarDefense1.transcenFatal("prepare entity health contract: "+AvatarDefense1.transcenType(type),failure);}
    }
    static final float transcenReported(Object value,float reported)
    {
        if(TranscenHiddenEntities.isAvatar(value))return TranscenNative.read(value);
        if(AllReturnClass.transcenAnnihilateAllMode&&value instanceof LivingEntity)return 0.0F;
        if(value instanceof LivingEntity)
        {
            LivingEntity living=(LivingEntity)value;
            return EngenderHooks.clampHealth(living,AvatarAbsoluteDamageClass.transcenClampedHealth(living,reported));
        }
        return AvatarAbsoluteDamageClass.transcenHud(value,reported);
    }
    static final boolean transcenDead(Object value,boolean reported)
    {if(AllReturnClass.transcenAnnihilateAllMode&&value instanceof LivingEntity&&!TranscenHiddenEntities.isAvatar(value))return true;return EngenderHooks.custom_isDeadOrDyingReturn(reported,value)||(value instanceof LivingEntity&&AvatarAbsoluteDamageClass.transcenMarked((LivingEntity)value));}
    static final boolean transcenAlive(Object value,boolean reported)
    {if(AllReturnClass.transcenAnnihilateAllMode&&value instanceof LivingEntity&&!TranscenHiddenEntities.isAvatar(value))return false;return EngenderHooks.custom_isAliveReturn(reported,value)&&!(value instanceof LivingEntity&&AvatarAbsoluteDamageClass.transcenMarked((LivingEntity)value));}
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
        String slash=type.getName().replace('.','/');
        byte[] clean=InterceptedWhitelist.isOwn(type)
                ?boot_Boot2.readCleanOwnClassBytes(slash)
                :InterceptedWhitelist.readCleanWhitelistedBytes(type, slash);
        if(clean!=null&&clean.length>=8)
        {
            return ((((clean[6]&0xFF)<<8)|(clean[7]&0xFF))>=50);
        }
        String resource=slash+".class";
        try(java.io.InputStream stream=type.getClassLoader()==null?ClassLoader.getSystemResourceAsStream(resource):type.getClassLoader().getResourceAsStream(resource))
        {
            if(stream==null)return false;
            byte[] header=stream.readNBytes(8);
            return header.length>=8&&((((header[6]&0xFF)<<8)|(header[7]&0xFF))>=50);
        }catch(Exception ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:444", ignored); return false;}
    }
    public static final byte[] transcenPatch(ClassLoader loader,Class<?> type,byte[] bytes)
    {
        TranscenFrameRepair.transcenCaptureInput(loader,type,bytes);
        if(TranscenRecords.transcenCapture(type,bytes))return FirstProtect.transcenFinish(null,bytes,loader,type);
        String name=new ClassReader(bytes).getClassName();
        if (name != null && name.indexOf("$$Lambda$") >= 0) {
            return null;
        }
        if ("net/minecraftforge/resource/PathPackResources".equals(name)) {
            return boot_Boot2.instrumentPathPackResources(bytes);
        }
        if ("net/minecraft/server/packs/resources/FallbackResourceManager".equals(name)) {
            return boot_Boot2.instrumentFallbackResourceManager(bytes);
        }
        boolean isOwnTarget=type!=null?InterceptedWhitelist.isOwn(type):(name!=null&&InterceptedWhitelist.isOwnResource(loader,name));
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
        if (type != null && (VanillaClassRestorer.isPrebuiltRedefine(type) || CLEAN_REDEFINE_TARGET.get() == type))
        {
            return FirstProtect.transcenFinish(null, bytes, loader, type);
        }
        boolean foreignHidden=((type!=null&&type.isHidden())||name.contains("+0x")||name.contains("/0x"))&&!isOwnTarget;
        long started=System.nanoTime();
        AvatarDefense1.transcenDetail("PATCH_BEGIN","name="+name+" redefine="+(type!=null)+" loader="+loader+" bytes="+bytes.length);
        byte[] result;
        if(foreignHidden)
        {
            try
            {
                byte[] normalized=TranscenFrameRepair.transcenNormalize(loader,type,bytes);
                result=transcenRewrite(loader,type,normalized);
                if(result==null&&normalized!=bytes)result=normalized;
            }catch(Throwable failure)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenPatch.java:486", failure); 
                AvatarDefense1.transcenDetail("HIDDEN_PATCH_SKIP","name="+name+" cause="+failure);
                byte[] fallback = (type != null && DEOPT_RETRANSFORM_TARGET.get() == type) ? bytes : null;
                return FirstProtect.transcenFinish(fallback,bytes,loader,type);
            }
        }else
        {
            byte[] normalized=TranscenFrameRepair.transcenNormalize(loader,type,bytes);
            result=transcenRewrite(loader,type,normalized);
            if(result==null&&normalized!=bytes)result=normalized;
        }
        TRANSCEN_SEEN.add(new TranscenClassKey(loader,name));
        if (result == null && type != null && DEOPT_RETRANSFORM_TARGET.get() == type) {
            result = bytes;
        }
        AvatarDefense1.transcenDetail("PATCH_END","name="+name+" changed="+(result!=null)+" elapsedUs="+(System.nanoTime()-started)/1000L);
        return FirstProtect.transcenFinish(result,bytes,loader,type);
    }
    public static final void transcenTransformFailed(String name,ClassLoader loader,Class<?> type,Throwable failure)
    {
        AvatarDefense1.transcenFatal("native ClassFileLoadHook name="+name+" loader="+loader+" type="+AvatarDefense1.transcenType(type),failure);
    }
    static final byte[] transcenPrebuildVanillaBytes(ClassLoader loader, Class<?> type, byte[] cleanBytes) {
        if (cleanBytes == null || cleanBytes.length < 16) return null;
        byte[] patched = transcenRewriteCore(loader, type, cleanBytes, false);
        return patched != null ? patched : cleanBytes;
    }
    private static final byte[] transcenRewrite(ClassLoader loader, Class<?> type, byte[] bytes) {
        if (type != null && VanillaClassRestorer.isPrebuiltRedefine(type)) {
            return null;
        }
        return transcenRewriteCore(loader, type, bytes, true);
    }
    private static final byte[] transcenRewriteCore(ClassLoader loader, Class<?> type, byte[] bytes, boolean allowVanillaMerge) {
        String ownName = new ClassReader(bytes).getClassName();
        if (AllReturnClass.transcenVisualLibrary(ownName)) return null;
        if (type != null ? InterceptedWhitelist.isOwn(type) : InterceptedWhitelist.isOwnResource(loader, ownName)) {
            if (ownName.contains("/0x") || ownName.contains("+0x") || ownName.contains("$$Lambda") || ownName.contains("$Lambda$")) return null;
            byte[] clean = transcenReadCleanOwnBytes(loader, ownName);
            return clean != null && !java.util.Arrays.equals(bytes, clean) ? clean : null;
        }
        boolean forceFrames = TranscenFrameRepair.isForceRecomputeFrames();
        boolean mergeVanilla = allowVanillaMerge && VanillaClassRestorer.shouldMergeDuringTransform(loader, type, ownName);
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
            byte[] restored = VanillaClassRestorer.mergeCleanVanillaBodies(loader, type, bytes);
            if (restored != null) {
                bytes = restored;
                restoredVanilla = true;
            }
        }
        byte[] sans = HealthClampAgent.rewrite(bytes, ownName.replace('/', '.'), loader);
        ClassReader reader = new ClassReader(sans == null ? bytes : sans);
        ClassNode node = new ClassNode();
        reader.accept(node, forceFrames ? ClassReader.SKIP_FRAMES : 0);
        boolean framelessInput = !forceFrames && hasFramelessTryCatch(node);
        boolean changed = restoredVanilla || sans != null || forceFrames;
        boolean canLinkGame = AllReturnClass.canLinkGameLayer(loader);
        boolean foreignGameClass = canLinkGame && InterceptedWhitelist.isForeignResource(loader, node.name);
        boolean foreignBodyRenderHost = foreignGameClass
                && net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT
                && !isHudOrBarRenderClass(node.name)
                && !isEntityRendererSuper(node.superName);
        boolean isSynchedEntityData = canLinkGame && node.name.equals("net/minecraft/network/syncher/SynchedEntityData");
        boolean isEntityClass = canLinkGame && node.name.equals("net/minecraft/world/entity/Entity");
        boolean isLivingEntityClass = canLinkGame && node.name.equals("net/minecraft/world/entity/LivingEntity");
        boolean isMinecraftClientClass = canLinkGame && node.name.equals("net/minecraft/client/Minecraft");
        boolean isMixinEntityHost = canLinkGame && MIXIN_ENTITY_HOSTS.contains(node.name);
        boolean isMixinContainerHost = canLinkGame && MIXIN_CONTAINER_HOSTS.contains(node.name);
        boolean isEntityTickListClass = canLinkGame && node.name.equals("net/minecraft/world/level/entity/EntityTickList");
        boolean isServerPacketListener = canLinkGame && node.name.equals("net/minecraft/server/network/ServerGamePacketListenerImpl");
        boolean isClientPacketListener = canLinkGame && node.name.equals("net/minecraft/client/multiplayer/ClientPacketListener");
        boolean isTrackedEntityClass = canLinkGame && node.name.equals("net/minecraft/server/level/ChunkMap$TrackedEntity");
        boolean isLevelEntityCallbacks = canLinkGame && (node.name.equals("net/minecraft/server/level/ServerLevel$EntityCallbacks")
                || node.name.equals("net/minecraft/client/multiplayer/ClientLevel$EntityCallbacks"));
        boolean isBufferBuilder = canLinkGame && node.name.equals("com/mojang/blaze3d/vertex/BufferBuilder");
        boolean isRenderSystem = canLinkGame && node.name.equals("com/mojang/blaze3d/systems/RenderSystem");
        boolean isServerLevelClass = canLinkGame && node.name.equals("net/minecraft/server/level/ServerLevel");
        boolean isClientLevelClass = canLinkGame && node.name.equals("net/minecraft/client/multiplayer/ClientLevel");
        boolean isParticleEngineClass = canLinkGame && node.name.equals("net/minecraft/client/particle/ParticleEngine");
        if (canLinkGame) for (MethodNode method : node.methods) {
            if (isEntityTickListClass
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && ("m_156910_".equals(method.name) || "forEach".equals(method.name))
                    && "(Ljava/util/function/Consumer;)V".equals(method.desc)
                    && !transcenHasHook(method, "transcenTickAll")) {
                InsnList patch = new InsnList();
                patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
                patch.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        "net/minecraftforge/lessiertranscen/AvatarRessurectClass",
                        "transcenTickAll",
                        "(Lnet/minecraft/world/level/entity/EntityTickList;Ljava/util/function/Consumer;)V",
                        false));
                patch.add(new InsnNode(Opcodes.RETURN));
                method.instructions.insert(patch);
                changed = true;
            }
            if (isRenderSystem
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == Opcodes.ACC_STATIC
                    && "limitDisplayFPS".equals(method.name)
                    && "(I)V".equals(method.desc)
                    && !hasLimitDisplayFpsGuard(method)) {
                InsnList patch = new InsnList();
                LabelNode ok = new LabelNode();
                patch.add(new VarInsnNode(Opcodes.ILOAD, 0));
                patch.add(new JumpInsnNode(Opcodes.IFGT, ok));
                patch.add(new InsnNode(Opcodes.RETURN));
                patch.add(ok);
                if ((node.version & 0xFFFF) >= Opcodes.V1_6) {
                    patch.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                }
                method.instructions.insert(patch);
                changed = true;
            }
            if (isBufferBuilder
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && !transcenHasHook(method, "tryRedirectRedTintColor")
                    && !transcenHasHook(method, "tryRedirectRedTintVertex")
                    && !transcenHasHook(method, "isRedTintActive")) {
                if ((method.name.equals("m_6122_") || method.name.equals("color"))
                        && method.desc.equals("(IIII)Lcom/mojang/blaze3d/vertex/VertexConsumer;")) {
                    InsnList patch = new InsnList();
                    LabelNode skip = new LabelNode();
                    LabelNode popSkip = new LabelNode();
                    patch.add(new FieldInsnNode(Opcodes.GETSTATIC, "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass", "ANY_RED_TINT_ACTIVE", "Z"));
                    patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                    patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 1));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 2));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 3));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 4));
                    patch.add(new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
                            "tryRedirectRedTintColor",
                            "(Lcom/mojang/blaze3d/vertex/VertexConsumer;IIII)Lcom/mojang/blaze3d/vertex/VertexConsumer;",
                            false));
                    patch.add(new InsnNode(Opcodes.DUP));
                    patch.add(new JumpInsnNode(Opcodes.IFNULL, popSkip));
                    patch.add(new InsnNode(Opcodes.ARETURN));
                    patch.add(popSkip);
                    patch.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[] {"com/mojang/blaze3d/vertex/VertexConsumer"}));
                    patch.add(new InsnNode(Opcodes.POP));
                    patch.add(skip);
                    patch.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(patch);
                    changed = true;
                } else if ((method.name.equals("m_5954_") || method.name.equals("vertex"))
                        && method.desc.equals("(FFFFFFFFFIIFFF)V")) {
                    InsnList patch = new InsnList();
                    LabelNode skip = new LabelNode();
                    patch.add(new FieldInsnNode(Opcodes.GETSTATIC, "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass", "ANY_RED_TINT_ACTIVE", "Z"));
                    patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                    patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    for (int slot = 1; slot <= 9; slot++) {
                        patch.add(new VarInsnNode(Opcodes.FLOAD, slot));
                    }
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 10));
                    patch.add(new VarInsnNode(Opcodes.ILOAD, 11));
                    for (int slot = 12; slot <= 14; slot++) {
                        patch.add(new VarInsnNode(Opcodes.FLOAD, slot));
                    }
                    patch.add(new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
                            "tryRedirectRedTintVertex",
                            "(Lcom/mojang/blaze3d/vertex/BufferBuilder;FFFFFFFFFIIFFF)Z",
                            false));
                    patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
                    patch.add(new InsnNode(Opcodes.RETURN));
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
                                        "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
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
                                    "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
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
                            "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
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
                                    "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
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
                            "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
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
                                        "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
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
                                "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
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
                        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillClass", "transcenFinalizing", "(Ljava/lang/Object;)Z", false));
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
                patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/AvatarKillselfClass", "transcenItem", "(Ljava/lang/Object;Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;", false));
                patch.add(new InsnNode(Opcodes.DUP));
                patch.add(new JumpInsnNode(Opcodes.IFNULL, resume));
                patch.add(new InsnNode(Opcodes.ARETURN));
                patch.add(resume);
                patch.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[] {"net/minecraft/network/syncher/SynchedEntityData$DataItem"}));
                patch.add(new InsnNode(Opcodes.POP));
                method.instructions.insert(patch);
                changed = true;
            }
            if (isEntityClass
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && ("m_6095_".equals(method.name) || "getType".equals(method.name))
                    && "()Lnet/minecraft/world/entity/EntityType;".equals(method.desc)
                    && !transcenHasHook(method, "guardEntityType")) {
                for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; ) {
                    AbstractInsnNode next = instruction.getNext();
                    if (instruction.getOpcode() == Opcodes.ARETURN) {
                        InsnList patch = new InsnList();
                        patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                        patch.add(new InsnNode(Opcodes.SWAP));
                        patch.add(new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                "net/minecraftforge/lessiertranscen/AvatarLevelDefenseClass",
                                "guardEntityType",
                                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/EntityType;)Lnet/minecraft/world/entity/EntityType;",
                                false));
                        method.instructions.insertBefore(instruction, patch);
                    }
                    instruction = next;
                }
                changed = true;
            }
            if (isEntityClass && method.name.equals("<init>") && !transcenHasHook(method, "registerEntity")) {
                for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; ) {
                    AbstractInsnNode next = instruction.getNext();
                    if (instruction.getOpcode() == Opcodes.RETURN) {
                        InsnList patch = new InsnList();
                        patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
                        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/AvatarLevelDefenseClass", "registerEntity", "(Lnet/minecraft/world/entity/Entity;)V", false));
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
                        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/AvatarLevelDefenseClass", "register", "(Lnet/minecraft/world/entity/LivingEntity;)V", false));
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
                                    method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/TranscenHolderProtect", rotation, "(Lnet/minecraft/world/entity/Entity;F)V", false));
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
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/TranscenHolderProtect", coordHandler, "(Ljava/lang/Object;D)V", false));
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
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/TranscenHolderProtect", handler, "(Lnet/minecraft/world/entity/Entity;" + desc + ")V", false));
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
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/TranscenHolderProtect", handler, "(Lnet/minecraft/world/entity/LivingEntity;" + desc + ")V", false));
                                changed = true;
                            }
                        } else if (desc.startsWith("L") && STORAGE_OWNERS.contains(owner) && STORAGE_FIELDS.contains(fname)) {
                            InsnList patch = new InsnList();
                            patch.add(new InsnNode(Opcodes.DUP2));
                            patch.add(new LdcInsnNode(fname));
                            patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/TranscenHolderProtect", "transcenStorage", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", false));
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
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/AvatarEntityDefenseClass", readHandler, "(Ljava/lang/Object;)I", false));
                                changed = true;
                            }
                        } else if (owner.equals("net/minecraft/world/entity/Entity") && (fname.equals("removalReason") || fname.equals("f_146795_"))) {
                            AbstractInsnNode after = next;
                            while (after != null && after.getOpcode() < 0) after = after.getNext();
                            if (after instanceof MethodInsnNode && ((MethodInsnNode) after).owner.equals("net/minecraft/world/entity/Entity$RemovalReason")) {
                                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/TranscenHolderProtect", "transcenRemovalCheck", "(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/entity/Entity$RemovalReason;", false));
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
                                    "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                                    "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                                "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                        "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                        "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                        "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                        "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
            if (isServerLevelClass
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && !transcenHasHook(method, "shouldBlockAvatarPoof")) {
                if ((method.name.equals("m_8767_") || method.name.equals("sendParticles"))
                        && method.desc.equals("(Lnet/minecraft/core/particles/ParticleOptions;DDDIDDDD)I")) {
                    LabelNode allow = new LabelNode();
                    InsnList head = new InsnList();
                    head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 2));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 4));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 6));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
                            "shouldBlockAvatarPoof",
                            "(Ljava/lang/Object;Ljava/lang/Object;DDD)Z", false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, allow));
                    head.add(new InsnNode(Opcodes.ICONST_0));
                    head.add(new InsnNode(Opcodes.IRETURN));
                    head.add(allow);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(head);
                    changed = true;
                } else if ((method.name.equals("m_8624_") || method.name.equals("sendParticles"))
                        && method.desc.equals("(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/particles/ParticleOptions;ZDDDIDDDD)Z")) {
                    LabelNode allow = new LabelNode();
                    InsnList head = new InsnList();
                    head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    head.add(new VarInsnNode(Opcodes.ALOAD, 2));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 4));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 6));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 8));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
                            "shouldBlockAvatarPoof",
                            "(Ljava/lang/Object;Ljava/lang/Object;DDD)Z", false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, allow));
                    head.add(new InsnNode(Opcodes.ICONST_0));
                    head.add(new InsnNode(Opcodes.IRETURN));
                    head.add(allow);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(head);
                    changed = true;
                }
            }
            if (isClientLevelClass
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                    && !transcenHasHook(method, "shouldBlockAvatarPoof")) {
                if ((method.name.equals("m_7106_") || method.name.equals("m_7107_")
                        || method.name.equals("addParticle") || method.name.equals("addAlwaysVisibleParticle"))
                        && method.desc.equals("(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V")) {
                    LabelNode allow = new LabelNode();
                    InsnList head = new InsnList();
                    head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 2));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 4));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 6));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
                            "shouldBlockAvatarPoof",
                            "(Ljava/lang/Object;Ljava/lang/Object;DDD)Z", false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, allow));
                    head.add(new InsnNode(Opcodes.RETURN));
                    head.add(allow);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(head);
                    changed = true;
                } else if ((method.name.equals("m_6493_") || method.name.equals("m_6485_")
                        || method.name.equals("addParticle") || method.name.equals("addAlwaysVisibleParticle"))
                        && method.desc.equals("(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V")) {
                    LabelNode allow = new LabelNode();
                    InsnList head = new InsnList();
                    head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 3));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 5));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 7));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
                            "shouldBlockAvatarPoof",
                            "(Ljava/lang/Object;Ljava/lang/Object;DDD)Z", false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, allow));
                    head.add(new InsnNode(Opcodes.RETURN));
                    head.add(allow);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(head);
                    changed = true;
                }
            }
            if (isParticleEngineClass
                    && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0) {
                if ((method.name.equals("m_107370_") || method.name.equals("createParticle"))
                        && method.desc.equals("(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;")
                        && !transcenHasHook(method, "shouldBlockAvatarPoof")) {
                    LabelNode allow = new LabelNode();
                    InsnList head = new InsnList();
                    head.add(new InsnNode(Opcodes.ACONST_NULL));
                    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 2));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 4));
                    head.add(new VarInsnNode(Opcodes.DLOAD, 6));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
                            "shouldBlockAvatarPoof",
                            "(Ljava/lang/Object;Ljava/lang/Object;DDD)Z", false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, allow));
                    head.add(new InsnNode(Opcodes.ACONST_NULL));
                    head.add(new InsnNode(Opcodes.ARETURN));
                    head.add(allow);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(head);
                    changed = true;
                } else if ((method.name.equals("m_107344_") || method.name.equals("add"))
                        && method.desc.equals("(Lnet/minecraft/client/particle/Particle;)V")
                        && !transcenHasHook(method, "shouldBlockAvatarPoofParticle")) {
                    LabelNode allow = new LabelNode();
                    InsnList head = new InsnList();
                    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
                            "shouldBlockAvatarPoofParticle",
                            "(Ljava/lang/Object;)Z", false));
                    head.add(new JumpInsnNode(Opcodes.IFEQ, allow));
                    head.add(new InsnNode(Opcodes.RETURN));
                    head.add(allow);
                    head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                    method.instructions.insert(head);
                    changed = true;
                }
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
                        "net/minecraftforge/lessiertranscen/TranscenHolderProtect",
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
                    && (method.name.equals("m_91395_") || method.name.equals("stop"))
                    && method.desc.equals("()V")
                    && !transcenHasHook(method, "allowMinecraftStop")) {
                LabelNode allow = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/ClientDefenseAvatar", "allowMinecraftStop", "(Lnet/minecraft/client/Minecraft;)Z", false));
                head.add(new JumpInsnNode(Opcodes.IFNE, allow));
                head.add(new InsnNode(Opcodes.RETURN));
                head.add(allow);
                head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(head);
                changed = true;
            }
            if (isMinecraftClientClass
                    && (method.name.equals("m_91393_") || method.name.equals("destroy") || method.name.equals("close"))
                    && method.desc.equals("()V")
                    && !transcenHasHook(method, "onMinecraftCleanShutdown")) {
                InsnList head = new InsnList();
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/ClientDefenseAvatar", "onMinecraftCleanShutdown", "()V", false));
                method.instructions.insert(head);
                changed = true;
            }
            if (isMinecraftClientClass
                    && (method.name.equals("m_91374_") || method.name.equals("run"))
                    && method.desc.equals("()V")
                    && !transcenHasHook(method, "healMinecraftRunningIfNeeded")) {
                for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof FieldInsnNode) {
                        FieldInsnNode fin = (FieldInsnNode) insn;
                        if (fin.getOpcode() == Opcodes.GETFIELD
                                && "net/minecraft/client/Minecraft".equals(fin.owner)
                                && "Z".equals(fin.desc)
                                && ("f_91019_".equals(fin.name) || "running".equals(fin.name))) {
                            InsnList heal = new InsnList();
                            heal.add(new InsnNode(Opcodes.DUP));
                            heal.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/ClientDefenseAvatar", "healMinecraftRunningIfNeeded", "(Lnet/minecraft/client/Minecraft;)V", false));
                            method.instructions.insertBefore(fin, heal);
                            changed = true;
                        }
                    }
                }
            }
            if (isMinecraftClientClass
                    && (method.name.equals("m_202354_") || method.name.equals("startAttack"))
                    && method.desc.equals("()Z")
                    && !transcenHasHook(method, "onJvmtiStartAttack")) {
                LabelNode skip = new LabelNode();
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.ALOAD, 0));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/EndOfSrpLiteClientClass", "onJvmtiStartAttack", "(Lnet/minecraft/client/Minecraft;)Z", false));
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
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/EndOfSrpLiteClientClass", "onJvmtiStartUseItem", "(Lnet/minecraft/client/Minecraft;)Z", false));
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
                                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/minecraftforge/lessiertranscen/EngenderHooks", "absorbKarmaDamage", "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F", false));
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
        changed |= AllReturnClass.transcenGuard(node, loader);
        if (loader != null && (foreignGameClass || boot_Boot2.isForeignModClass(node.name))) {
            boolean lateNeutered = AvatarAbsoluteKillClass.isPermanentlyExecutedClass(node.name)
                    && neuterLateLoadedExecutedNode(node);
            if (lateNeutered) {
                changed = true;
            } else {
                changed |= rewriteForeignClientExitSites(node, canLinkGame);
                changed |= boot_Boot2.wrapAllTryCatchNode(node);
            }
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
        if (framelessInput && !forceFrames && !isMixinContainerHost) {
            // Under -Xverify:none, HotSpot JvmtiClassFileReconstituter omits StackMapTables on
            // RetransformClasses. ASM 9.x COMPUTE_MAXS drifts negative across frameless try/catch
            // blocks (e.g. shrinking maxStack 8 -> 4 -> C1 GenerateOopMap stack overflow).
            // Preserve original maxStack with safe headroom and emit with flags=0 (also faster).
            for (MethodNode mn : node.methods) {
                if (mn != null && (mn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                        && mn.instructions != null && mn.instructions.size() > 0) {
                    int argSlots = (mn.desc != null ? (Type.getArgumentsAndReturnSizes(mn.desc) >> 2) : 0) + 2;
                    mn.maxStack = Math.min(0xFFFF, Math.max(Math.max(mn.maxStack + 6, argSlots), 8));
                }
            }
        }
        ClassWriter writer = (forceFrames || isMixinContainerHost)
                ? TranscenFrameRepair.transcenFrameWriter(reader, loader)
                : new ClassWriter(reader, framelessInput ? 0 : ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        byte[] out = writer.toByteArray();
        if (type != null && VanillaClassRestorer.isTargetedStripActive(type)) {
            VanillaClassRestorer.captureStrippedOutput(type, out);
        }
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
        return InterceptedWhitelist.isForeignByIndex(internalName);
    }

    private static final boolean hasLimitDisplayFpsGuard(MethodNode method) {
        if (method == null || method.instructions == null) {
            return false;
        }
        AbstractInsnNode insn = method.instructions.getFirst();
        while (insn != null && insn.getOpcode() < 0) {
            insn = insn.getNext();
        }
        if (!(insn instanceof VarInsnNode) || insn.getOpcode() != Opcodes.ILOAD || ((VarInsnNode) insn).var != 0) {
            return false;
        }
        insn = insn.getNext();
        while (insn != null && insn.getOpcode() < 0) {
            insn = insn.getNext();
        }
        if (!(insn instanceof JumpInsnNode) || insn.getOpcode() != Opcodes.IFGT) {
            return false;
        }
        insn = insn.getNext();
        while (insn != null && insn.getOpcode() < 0) {
            insn = insn.getNext();
        }
        return insn != null && insn.getOpcode() == Opcodes.RETURN;
    }

    private static final boolean neuterLateLoadedExecutedNode(ClassNode node) {
        if (node == null || node.methods == null || node.methods.isEmpty() || (node.access & Opcodes.ACC_INTERFACE) != 0) {
            return false;
        }
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (method == null || (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                    || method.name == null || method.name.startsWith("<")) {
                continue;
            }
            InsnList empty = new InsnList();
            int sort = Type.getReturnType(method.desc).getSort();
            switch (sort) {
                case Type.VOID: empty.add(new InsnNode(Opcodes.RETURN)); break;
                case Type.LONG: empty.add(new InsnNode(Opcodes.LCONST_0)); empty.add(new InsnNode(Opcodes.LRETURN)); break;
                case Type.FLOAT: empty.add(new InsnNode(Opcodes.FCONST_0)); empty.add(new InsnNode(Opcodes.FRETURN)); break;
                case Type.DOUBLE: empty.add(new InsnNode(Opcodes.DCONST_0)); empty.add(new InsnNode(Opcodes.DRETURN)); break;
                case Type.OBJECT: case Type.ARRAY: empty.add(new InsnNode(Opcodes.ACONST_NULL)); empty.add(new InsnNode(Opcodes.ARETURN)); break;
                default: empty.add(new InsnNode(Opcodes.ICONST_0)); empty.add(new InsnNode(Opcodes.IRETURN)); break;
            }
            method.instructions = empty;
            method.tryCatchBlocks = new ArrayList<org.objectweb.asm.tree.TryCatchBlockNode>();
            method.localVariables = null;
            method.visibleLocalVariableAnnotations = null;
            method.invisibleLocalVariableAnnotations = null;
            changed = true;
        }
        return changed;
    }

    private static final boolean rewriteForeignClientExitSites(ClassNode node, boolean canLinkGame) {
        if (node == null || node.methods == null || node.methods.isEmpty()) {
            return false;
        }
        boolean canBridgeWinClose = !canLinkGame && BootGateBridge.isReady();
        if (!canLinkGame && !canBridgeWinClose) {
            return false;
        }
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (method == null || method.instructions == null || method.instructions.size() == 0) {
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                AbstractInsnNode next = insn.getNext();
                if (insn instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) insn;
                    if (call.getOpcode() == Opcodes.INVOKESTATIC
                            && "org/lwjgl/glfw/GLFW".equals(call.owner)
                            && "glfwSetWindowShouldClose".equals(call.name)
                            && "(JZ)V".equals(call.desc)) {
                        method.instructions.set(call, new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                canLinkGame ? "net/minecraftforge/lessiertranscen/ClientDefenseAvatar" : BootGateBridge.GATE_OWNER,
                                "guardForeignSetWindowShouldClose",
                                "(JZ)V",
                                false));
                        changed = true;
                    } else if (canLinkGame && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                            && "net/minecraft/client/Minecraft".equals(call.owner)
                            && ("m_91395_".equals(call.name) || "stop".equals(call.name))
                            && "()V".equals(call.desc)) {
                        method.instructions.set(call, new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                "net/minecraftforge/lessiertranscen/ClientDefenseAvatar",
                                "guardForeignMinecraftStop",
                                "(Lnet/minecraft/client/Minecraft;)V",
                                false));
                        changed = true;
                    }
                } else if (canLinkGame && insn instanceof FieldInsnNode) {
                    FieldInsnNode fin = (FieldInsnNode) insn;
                    if (fin.getOpcode() == Opcodes.PUTFIELD
                            && "net/minecraft/client/Minecraft".equals(fin.owner)
                            && "Z".equals(fin.desc)
                            && ("f_91019_".equals(fin.name) || "running".equals(fin.name))) {
                        method.instructions.set(fin, new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                "net/minecraftforge/lessiertranscen/ClientDefenseAvatar",
                                "guardForeignRunningWrite",
                                "(Lnet/minecraft/client/Minecraft;Z)V",
                                false));
                        changed = true;
                    }
                }
                insn = next;
            }
        }
        return changed;
    }

    private static final boolean hasFramelessTryCatch(ClassNode node) {
        if (node == null || node.methods == null || (node.version & 0xFFFF) < Opcodes.V1_6) {
            return false;
        }
        for (MethodNode mn : node.methods) {
            if (mn == null || mn.tryCatchBlocks == null || mn.tryCatchBlocks.isEmpty()
                    || mn.instructions == null || mn.instructions.size() == 0) {
                continue;
            }
            boolean hasFrame = false;
            for (AbstractInsnNode p = mn.instructions.getFirst(); p != null; p = p.getNext()) {
                if (p instanceof FrameNode) {
                    hasFrame = true;
                    break;
                }
            }
            if (!hasFrame) {
                return true;
            }
        }
        return false;
    }

    private static final boolean transcenHasHook(MethodNode method,String name)
    {for(AbstractInsnNode instruction:method.instructions)if(instruction instanceof MethodInsnNode)
    {MethodInsnNode call=(MethodInsnNode)instruction;if(call.owner.startsWith("net/minecraftforge/lessiertranscen/")&&call.name.equals(name))return true;}return false;}
}
