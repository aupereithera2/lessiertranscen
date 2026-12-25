package net.minecraftforge.lessiertranscen;

import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import jdk.internal.misc.Unsafe;

/**
 * High-frequency (5 ms) + on-access {@code oopDesc::_metadata._compressed_klass} guard for
 * protected Avatar entities and active {@code ServerLevel}/{@code ClientLevel} instances,
 * plus protected native HotSpot metadata range tracking and stack-local static-field self-healing.
 */
public final class boot_KlassptrAvatarClass
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    public static final long NARROW_KLASS_OFFSET = boot_AliceHotSpot.oopDesc_compressed_klass_offset;
    static final boolean COMPRESSED_KLASS = detectCompressedClassPointers();
    private static final long GUARD_PERIOD_MS = 5L;

    private record Entry(Object target, int narrowKlass, boolean avatar)
    {}
    private record MethodSlot(long slotAddr, long expectedPtr)
    {}

    private static final Object SNAPSHOT_LOCK = new Object();
    static volatile int SNAPSHOT_REV = 2;
    static volatile int METHOD_SLOTS_REV = 2;
    static volatile int PROTECTED_RANGES_REV = 2;
    static final java.util.concurrent.ConcurrentMap<Object, Class<?>> CORE_SINGLETONS =
            new TranscenWeakIdentityMap<>();
    private static volatile Entry[] SNAPSHOT = new Entry[0];
    private static volatile Entry[] AVATAR_SNAPSHOT = new Entry[0];
    private static volatile Entry[] LEVEL_SNAPSHOT = new Entry[0];
    private static volatile MethodSlot[] METHOD_SLOTS = new MethodSlot[0];
    private static final AtomicBoolean DAEMON_STARTED = new AtomicBoolean();
    private static volatile Thread guardThreadRef;
    private static volatile long daemonSpawnedNs;

    private static volatile int serverLevelNarrowKlass;
    private static volatile int clientLevelNarrowKlass;
    private static volatile int avatarNarrowKlass;
    private static volatile long[] avatarSelfRefOffsets;
    private static volatile int objectNarrowKlass;
    private static volatile int intArrayNarrowKlass;
    private static final ConcurrentHashMap<Class<?>, Integer> NARROW_KLASS_CACHE = new ConcurrentHashMap<>();

    private static final Set<Class<?>> PROTECTED_META_CLASSES = ConcurrentHashMap.newKeySet();
    private static volatile long[] PROTECTED_RANGES = new long[0]; // pairs of [start, end)

    private boot_KlassptrAvatarClass()
    {}

    private static final boolean detectCompressedClassPointers()
    {
        try
        {
            com.sun.management.HotSpotDiagnosticMXBean bean = ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class);
            if (bean != null)
            {
                return Boolean.parseBoolean(bean.getVMOption("UseCompressedClassPointers").getValue());
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:59", ignored); }
        return NARROW_KLASS_OFFSET == 8L;
    }

    static final int canonicalNarrowKlass(Class<?> cls)
    {
        if (!COMPRESSED_KLASS || cls == null) return 0;
        Integer cached = NARROW_KLASS_CACHE.get(cls);
        if (cached != null) return cached;
        try
        {
            Object sample = cls == int[].class ? new int[0] : boot_DirectMemory.directAllocateInstance(cls);
            int narrowKlass = boot_DirectMemory.directGetObjInt(sample, NARROW_KLASS_OFFSET);
            if (narrowKlass != 0) NARROW_KLASS_CACHE.put(cls, narrowKlass);
            return narrowKlass;
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:75", ignored); 
            return 0;
        }
    }

    /**
     * In-place downgrades a third-party subclass of a standard JDK/fastutil collection or map
     * back to its concrete standard superclass by rewriting {@code oopDesc::_compressed_klass}
     * (with a G1GC-safe HotSpot filler object in any trailing subclass-field gap).
     */
    static final boolean downgradeForeignCollection(Object target)
    {
        if (target == null || !COMPRESSED_KLASS) return false;
        Class<?> cls = target.getClass();
        if (InterceptedWhitelist.isTrustedOrOwn(cls))
                {
            return false;
        }
        Class<?> base = cls.getSuperclass();
        while (base != null && base != Object.class)
        {
            String baseName = base.getName();
            if ((baseName.startsWith("java.util.") || baseName.startsWith("it.unimi.dsi.fastutil."))
                    && !java.lang.reflect.Modifier.isAbstract(base.getModifiers()))
                    {
                break;
            }
            base = base.getSuperclass();
        }
        if (base == null || base == Object.class) return false;
        try
        {
            long subKlass = boot_AliceHotSpot.getKlass(cls);
            long baseKlass = boot_AliceHotSpot.getKlass(base);
            if (subKlass <= 0x10000L || baseKlass <= 0x10000L) return false;
            int subSize = boot_DirectMemory.directGetInt(subKlass + boot_AliceHotSpot.Klass_layout_helper_offset);
            int baseSize = boot_DirectMemory.directGetInt(baseKlass + boot_AliceHotSpot.Klass_layout_helper_offset);
            if (subSize <= 0 || baseSize <= 0 || subSize < baseSize || (subSize & 7) != 0 || (baseSize & 7) != 0)
            {
                return false;
            }
            int gap = subSize - baseSize;
            if (gap != 0 && gap < 16)
            {
                // 8-byte gap cannot hold a minimum 16-byte HotSpot filler object safely for G1GC.
                return false;
            }
            int baseNk = canonicalNarrowKlass(base);
            if (baseNk == 0) return false;
            if (gap >= 16)
            {
                int objNk = objectNarrowKlass;
                if (objNk == 0)
                {
                    objNk = canonicalNarrowKlass(Object.class);
                    objectNarrowKlass = objNk;
                }
                int arrNk = intArrayNarrowKlass;
                if (arrNk == 0)
                {
                    arrNk = canonicalNarrowKlass(int[].class);
                    intArrayNarrowKlass = arrNk;
                }
                if (objNk == 0 || (gap >= 24 && arrNk == 0)) return false;
                for (long off = baseSize; off < subSize; off += 8L)
                {
                    boot_DirectMemory.directPutObjLong(target, off, 0L);
                }
                boot_DirectMemory.directPutObjLong(target, baseSize, 1L);
                if (gap == 16)
                {
                    boot_DirectMemory.directPutObjInt(target, baseSize + 8L, objNk);
                } else
                {
                    boot_DirectMemory.directPutObjInt(target, baseSize + 8L, arrNk);
                    boot_DirectMemory.directPutObjInt(target, baseSize + 12L, (gap - 16) >>> 2);
                }
                boot_DirectMemory.directStoreFence();
            }
            boot_DirectMemory.directPutObjIntVolatile(target, NARROW_KLASS_OFFSET, baseNk);
            return true;
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:159", ignored); 
            return false;
        }
    }

    static final Class<?> canonicalVanillaSuperclass(Class<?> cls) {
        if (cls == null) {
            return null;
        }
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            if ((InterceptedWhitelist.isMinecraft(cur) || InterceptedWhitelist.isForge(cur))
                    && !InterceptedWhitelist.isOwn(cur)
                    && !java.lang.reflect.Modifier.isAbstract(cur.getModifiers())) {
                return cur;
            }
        }
        return null;
    }

    /**
     * In-place downgrades a hijacked vanilla singleton back to its canonical vanilla superclass
     * by rewriting {@code oopDesc::_compressed_klass} (with a G1GC-safe filler if extra fields exist).
     */
    static final boolean downgradeToSuperclass(Object target, Class<?> base) {
        if (target == null || base == null || !COMPRESSED_KLASS) {
            return false;
        }
        Class<?> cls = target.getClass();
        if (cls == base) {
            return false;
        }
        if (!base.isAssignableFrom(cls) || InterceptedWhitelist.isOwn(cls)) {
            return false;
        }
        try {
            long subKlass = boot_AliceHotSpot.getKlass(cls);
            long baseKlass = boot_AliceHotSpot.getKlass(base);
            if (subKlass <= 0x10000L || baseKlass <= 0x10000L) {
                return false;
            }
            int subSize = boot_DirectMemory.directGetInt(subKlass + boot_AliceHotSpot.Klass_layout_helper_offset);
            int baseSize = boot_DirectMemory.directGetInt(baseKlass + boot_AliceHotSpot.Klass_layout_helper_offset);
            if (subSize <= 0 || baseSize <= 0 || subSize < baseSize || (subSize & 7) != 0 || (baseSize & 7) != 0) {
                return false;
            }
            int gap = subSize - baseSize;
            if (gap != 0 && gap < 16) {
                return false;
            }
            int baseNk = canonicalNarrowKlass(base);
            if (baseNk == 0) {
                return false;
            }
            if (gap >= 16) {
                try {
                    java.lang.reflect.Field[] subFields = boot_AliceHotSpot.getDeclaredFieldsBypass(cls);
                    java.lang.reflect.Field[] baseFields = boot_AliceHotSpot.getDeclaredFieldsBypass(base);
                    if (subFields != null && baseFields != null) {
                        for (int si = 0; si < subFields.length; si++) {
                            java.lang.reflect.Field sf = subFields[si];
                            if (sf == null || java.lang.reflect.Modifier.isStatic(sf.getModifiers()) || sf.getType().isPrimitive()) {
                                continue;
                            }
                            for (int bi = 0; bi < baseFields.length; bi++) {
                                java.lang.reflect.Field bf = baseFields[bi];
                                if (bf != null && !java.lang.reflect.Modifier.isStatic(bf.getModifiers())
                                        && sf.getName().equals(bf.getName()) && sf.getType() == bf.getType()) {
                                    Object shadowVal = boot_DirectMemory.directGetReference(target, boot_DirectMemory.directObjectFieldOffset(sf));
                                    if (shadowVal != null) {
                                        boot_DirectMemory.directPutReference(target, boot_DirectMemory.directObjectFieldOffset(bf), shadowVal);
                                    }
                                    break;
                                }
                            }
                        }
                    }
                } catch (Throwable ignoredShadow) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:237", ignoredShadow); 
                }
                int objNk = objectNarrowKlass;
                if (objNk == 0) {
                    objNk = canonicalNarrowKlass(Object.class);
                    objectNarrowKlass = objNk;
                }
                int arrNk = intArrayNarrowKlass;
                if (arrNk == 0) {
                    arrNk = canonicalNarrowKlass(int[].class);
                    intArrayNarrowKlass = arrNk;
                }
                if (objNk == 0 || (gap >= 24 && arrNk == 0)) {
                    return false;
                }
                for (long off = baseSize; off < subSize; off += 8L) {
                    boot_DirectMemory.directPutObjLong(target, off, 0L);
                }
                boot_DirectMemory.directPutObjLong(target, baseSize, 1L);
                if (gap == 16) {
                    boot_DirectMemory.directPutObjInt(target, baseSize + 8L, objNk);
                } else {
                    boot_DirectMemory.directPutObjInt(target, baseSize + 8L, arrNk);
                    boot_DirectMemory.directPutObjInt(target, baseSize + 12L, (gap - 16) >>> 2);
                }
                boot_DirectMemory.directStoreFence();
            }
            boot_DirectMemory.directPutObjIntVolatile(target, NARROW_KLASS_OFFSET, baseNk);
            return true;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:266", ignored); 
            return false;
        }
    }

    static final void registerCoreSingleton(Object target, Class<?> expectedBase) {
        if (target == null || !COMPRESSED_KLASS) {
            return;
        }
        Class<?> curCls = target.getClass();
        Class<?> canonical;
        if (expectedBase == null) {
            canonical = canonicalVanillaSuperclass(curCls);
        } else if (curCls != expectedBase && expectedBase.isAssignableFrom(curCls)
                && !InterceptedWhitelist.isForeign(curCls) && !InterceptedWhitelist.isOwn(curCls)) {
            canonical = curCls;
        } else {
            canonical = expectedBase;
        }
        if (canonical == null) {
            return;
        }
        if (curCls != canonical) {
            downgradeToSuperclass(target, canonical);
        }
        if (CORE_SINGLETONS.putIfAbsent(target, canonical) == null) {
            ensureDaemon();
        }
    }

    private static final java.util.concurrent.ConcurrentMap<Object, Class<?>> INITIAL_CLASS_SNAPSHOTS =
            new TranscenWeakIdentityMap<>();

    static
    {
        TranscenHolderProtect.registerProtectedContainer(CORE_SINGLETONS);
        TranscenHolderProtect.registerProtectedContainer(INITIAL_CLASS_SNAPSHOTS);
        TranscenHolderProtect.registerProtectedContainer(PROTECTED_META_CLASSES);
        TranscenHolderProtect.registerProtectedContainer(NARROW_KLASS_CACHE);
    }

    private static final boolean isUsableSnapshotClass(Class<?> cls) {
        if (cls == null || cls.isInterface() || java.lang.reflect.Modifier.isAbstract(cls.getModifiers())) {
            return false;
        }
        return !InterceptedWhitelist.isForeign(cls);
    }

    private static final void recordSnapshot(Object obj) {
        if (obj == null || !COMPRESSED_KLASS) {
            return;
        }
        Class<?> cls = obj.getClass();
        if (isUsableSnapshotClass(cls)) {
            INITIAL_CLASS_SNAPSHOTS.putIfAbsent(obj, cls);
        }
    }

    static final void captureServerSnapshots(net.minecraft.server.MinecraftServer server) {
        if (server == null || !COMPRESSED_KLASS) {
            return;
        }
        try {
            recordSnapshot(server);
            net.minecraft.commands.Commands cmds = server.getCommands();
            if (cmds != null) {
                recordSnapshot(cmds);
                recordSnapshot(cmds.getDispatcher());
            }
            for (net.minecraft.server.level.ServerLevel lvl : server.getAllLevels()) {
                if (lvl == null) {
                    continue;
                }
                recordSnapshot(lvl);
                if (lvl.entityManager != null) {
                    recordSnapshot(lvl.entityManager);
                    net.minecraft.world.level.entity.EntityLookup<?> lookup = lvl.entityManager.visibleEntityStorage;
                    if (lookup != null) {
                        recordSnapshot(lookup);
                        recordSnapshot(lookup.byId);
                        recordSnapshot(lookup.byUuid);
                        Object rawSrc = TranscenHolderProtect.unwrapTranscenIdsSource(lookup.byId);
                        if (rawSrc != null) {
                            recordSnapshot(rawSrc);
                        }
                    }
                    recordSnapshot(lvl.entityManager.getEntityGetter());
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:338", ignored); 
        }
    }

    private static final Class<?> resolveCleanExpectedClass(Object obj, Class<?> fallbackBase) {
        Class<?> snap = obj != null ? INITIAL_CLASS_SNAPSHOTS.get(obj) : null;
        if (isUsableSnapshotClass(snap)) {
            return snap;
        }
        return fallbackBase;
    }

    static final boolean hasActiveAvatar() {
        Entry[] snap = AVATAR_SNAPSHOT;
        for (int i = 0; i < snap.length; i++) {
            Entry e = snap[i];
            if (e != null && e.target != null) {
                return true;
            }
        }
        return false;
    }

    static final void restoreServerSingletons(net.minecraft.server.MinecraftServer server) {
        restoreServerSingletons(server, false);
    }

    static final void restoreServerSingletons(net.minecraft.server.MinecraftServer server, boolean force) {
        if (server == null || !COMPRESSED_KLASS || (!force && !hasActiveAvatar() && !AllReturnClass.transcenActive && !AllReturnClass.transcenServer)) {
            return;
        }
        try {
            Class<?> serverBase = resolveCleanExpectedClass(server, canonicalVanillaSuperclass(server.getClass()));
            if (serverBase != null) {
                registerCoreSingleton(server, serverBase);
            }
            net.minecraft.commands.Commands cmds = server.getCommands();
            if (cmds != null) {
                com.mojang.brigadier.CommandDispatcher<?> disp = cmds.getDispatcher();
                if (disp != null) {
                    registerCoreSingleton(disp, resolveCleanExpectedClass(disp, com.mojang.brigadier.CommandDispatcher.class));
                }
            }
            for (net.minecraft.server.level.ServerLevel lvl : server.getAllLevels()) {
                if (lvl == null) {
                    continue;
                }
                registerCoreSingleton(lvl, resolveCleanExpectedClass(lvl, net.minecraft.server.level.ServerLevel.class));
                if (lvl.entityManager != null) {
                    registerCoreSingleton(lvl.entityManager, resolveCleanExpectedClass(lvl.entityManager, net.minecraft.world.level.entity.PersistentEntitySectionManager.class));
                    net.minecraft.world.level.entity.EntityLookup<?> lookup = lvl.entityManager.visibleEntityStorage;
                    if (lookup != null) {
                        registerCoreSingleton(lookup, resolveCleanExpectedClass(lookup, net.minecraft.world.level.entity.EntityLookup.class));
                        if (lookup.byId != null) {
                            Class<?> byIdSnap = INITIAL_CLASS_SNAPSHOTS.get(lookup.byId);
                            if (isUsableSnapshotClass(byIdSnap)) {
                                registerCoreSingleton(lookup.byId, byIdSnap);
                            } else {
                                downgradeForeignCollection(lookup.byId);
                            }
                            Object rawSrc = TranscenHolderProtect.unwrapTranscenIdsSource(lookup.byId);
                            if (rawSrc != null) {
                                Class<?> srcSnap = resolveCleanExpectedClass(rawSrc, it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap.class);
                                registerCoreSingleton(rawSrc, srcSnap);
                            }
                        }
                        if (lookup.byUuid != null) {
                            Class<?> byUuidSnap = INITIAL_CLASS_SNAPSHOTS.get(lookup.byUuid);
                            if (isUsableSnapshotClass(byUuidSnap)) {
                                registerCoreSingleton(lookup.byUuid, byUuidSnap);
                            } else {
                                downgradeForeignCollection(lookup.byUuid);
                            }
                        }
                    }
                    if (lvl.entityManager.sectionStorage != null) {
                        net.minecraft.world.level.entity.EntitySectionStorage<?> ss = lvl.entityManager.sectionStorage;
                        registerCoreSingleton(ss, resolveCleanExpectedClass(ss, net.minecraft.world.level.entity.EntitySectionStorage.class));
                        downgradeSectionStorageCollections(ss);
                    }
                    net.minecraft.world.level.entity.LevelEntityGetter<?> getter = lvl.entityManager.getEntityGetter();
                    if (getter instanceof net.minecraft.world.level.entity.LevelEntityGetterAdapter) {
                        registerCoreSingleton(getter, resolveCleanExpectedClass(getter, net.minecraft.world.level.entity.LevelEntityGetterAdapter.class));
                    }
                }
                if (lvl.entityTickList != null) {
                    registerCoreSingleton(lvl.entityTickList, resolveCleanExpectedClass(lvl.entityTickList, net.minecraft.world.level.entity.EntityTickList.class));
                    downgradeTickListCollections(lvl.entityTickList);
                }
                if (lvl.getChunkSource() != null) {
                    registerCoreSingleton(lvl.getChunkSource(), net.minecraft.server.level.ServerChunkCache.class);
                    if (lvl.getChunkSource().chunkMap != null) {
                        registerCoreSingleton(lvl.getChunkSource().chunkMap, net.minecraft.server.level.ChunkMap.class);
                    }
                }
                TranscenHolderProtect.registerWorldStores(lvl);
            }
            if (server.getPlayerList() != null) {
                registerCoreSingleton(server.getPlayerList(), null);
                for (net.minecraft.server.level.ServerPlayer sp : server.getPlayerList().getPlayers()) {
                    if (sp == null) {
                        continue;
                    }
                    registerCoreSingleton(sp, net.minecraft.server.level.ServerPlayer.class);
                    if (sp.gameMode != null) {
                        registerCoreSingleton(sp.gameMode, net.minecraft.server.level.ServerPlayerGameMode.class);
                    }
                    if (sp.connection != null) {
                        registerCoreSingleton(sp.connection, net.minecraft.server.network.ServerGamePacketListenerImpl.class);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:420", ignored); 
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean NEUTRALIZE_RUNNING = new java.util.concurrent.atomic.AtomicBoolean();
    private static volatile long lastNeutralizeNs;
    private static final long NEUTRALIZE_COOLDOWN_NS = 2_000_000_000L;
    private static final java.util.concurrent.ConcurrentMap<Class<?>, Boolean> SCANNED_HOOK_CLASSES =
            new TranscenWeakIdentityMap<>();
    private static final java.util.concurrent.ConcurrentMap<Class<?>, java.lang.reflect.Field[]> CANDIDATE_HOOK_FIELDS =
            new TranscenWeakIdentityMap<>();

    static final void neutralizeForeignManagerHooksAsync() {
        long now = System.nanoTime();
        if ((now - lastNeutralizeNs) < NEUTRALIZE_COOLDOWN_NS) {
            return;
        }
        if (!NEUTRALIZE_RUNNING.compareAndSet(false, true)) {
            return;
        }
        lastNeutralizeNs = now;
        boot_AliceHotSpot.spawnNativeDaemon("lt-mgr-hook-scan", new Runnable() {
            @Override
            public final void run() {
                try {
                    neutralizeForeignManagerHooksSync();
                } finally {
                    NEUTRALIZE_RUNNING.set(false);
                }
            }
        }, Thread.NORM_PRIORITY);
    }

    static final void neutralizeForeignManagerHooks() {
        neutralizeForeignManagerHooksAsync();
    }

    private static final void downgradeSectionStorageCollections(net.minecraft.world.level.entity.EntitySectionStorage<?> ss) {
        if (ss == null) return;
        if (ss.sections != null && !TranscenHolderProtect.isOverlayLongMap(ss.sections)) {
            downgradeForeignCollection(ss.sections);
        }
        if (ss.sectionIds != null && !TranscenHolderProtect.isOverlayLongSet(ss.sectionIds)) {
            downgradeForeignCollection(ss.sectionIds);
        }
        try {
            if (ss.sections != null) {
                for (Object secObj : ss.sections.values()) {
                    if (secObj instanceof net.minecraft.world.level.entity.EntitySection<?>) {
                        net.minecraft.world.level.entity.EntitySection<?> sec =
                                (net.minecraft.world.level.entity.EntitySection<?>) secObj;
                        if (sec.storage != null) {
                            if (sec.storage.byClass != null) {
                                downgradeForeignCollection(sec.storage.byClass);
                            }
                            if (sec.storage.allInstances != null) {
                                downgradeForeignCollection(sec.storage.allInstances);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static final void downgradeTickListCollections(net.minecraft.world.level.entity.EntityTickList list) {
        if (list == null) return;
        if (list.active != null && !TranscenHolderProtect.isOverlayIds(list.active)) {
            downgradeForeignCollection(list.active);
        }
        if (list.passive != null && !TranscenHolderProtect.isOverlayIds(list.passive)) {
            downgradeForeignCollection(list.passive);
        }
    }

    static final void downgradeClientStores(net.minecraft.client.multiplayer.ClientLevel world) {
        if (world == null || !COMPRESSED_KLASS) return;
        try {
            net.minecraft.world.level.entity.TransientEntitySectionManager<?> mgr = world.entityStorage;
            if (mgr != null) {
                if (mgr.entityStorage != null) {
                    if (mgr.entityStorage.byId != null && !TranscenHolderProtect.isOverlayIds(mgr.entityStorage.byId)) {
                        downgradeForeignCollection(mgr.entityStorage.byId);
                    }
                    if (mgr.entityStorage.byUuid != null && !TranscenHolderProtect.isOverlayMap(mgr.entityStorage.byUuid)) {
                        downgradeForeignCollection(mgr.entityStorage.byUuid);
                    }
                }
                if (mgr.sectionStorage != null) {
                    downgradeSectionStorageCollections(mgr.sectionStorage);
                }
            }
            if (world.tickingEntities != null) {
                downgradeTickListCollections(world.tickingEntities);
            }
        } catch (Throwable ignored) {
        }
    }

    private static final void neutralizeForeignManagerHooksSync() {
        try {
            List<Class<?>> incremental = boot_AliceHotSpot.collectNewLoadedClassesDirect(SCANNED_HOOK_CLASSES.keySet());
            Class<?>[] loadedFallback = null;
            if (incremental == null) {
                loadedFallback = TranscenNative.loadedClasses();
                if (loadedFallback == null) {
                    return;
                }
            } else if (incremental.isEmpty()) {
                return;
            }
            Class<?> tesm = net.minecraft.world.level.entity.TransientEntitySectionManager.class;
            Class<?> pesm = net.minecraft.world.level.entity.PersistentEntitySectionManager.class;
            int total = incremental != null ? incremental.size() : loadedFallback.length;
            for (int i = 0; i < total; i++) {
                Class<?> cls = incremental != null ? incremental.get(i) : loadedFallback[i];
                if (cls == null || cls.isArray() || cls.isPrimitive() || cls.isInterface()) {
                    continue;
                }
                if (SCANNED_HOOK_CLASSES.putIfAbsent(cls, Boolean.TRUE) != null) {
                    continue;
                }
                if (InterceptedWhitelist.isTrustedOrOwn(cls)) {
                    continue;
                }
                java.lang.reflect.Field[] fields;
                try {
                    fields = boot_AliceHotSpot.getDeclaredFieldsBypass(cls);
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:443", ignored); 
                    continue;
                }
                if (fields == null || fields.length == 0) {
                    continue;
                }
                List<java.lang.reflect.Field> matching = null;
                for (int j = 0; j < fields.length; j++) {
                    java.lang.reflect.Field f = fields[j];
                    if (f == null || !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    Class<?> ft = f.getType();
                    if (ft != Class.class && ft != java.lang.invoke.MethodHandle.class && ft != Object.class) {
                        continue;
                    }
                    if (matching == null) {
                        matching = new ArrayList<java.lang.reflect.Field>(4);
                    }
                    matching.add(f);
                }
                if (matching != null) {
                    CANDIDATE_HOOK_FIELDS.put(cls, matching.toArray(new java.lang.reflect.Field[0]));
                }
            }
            for (java.lang.reflect.Field[] fields : CANDIDATE_HOOK_FIELDS.values()) {
                for (int j = 0; j < fields.length; j++) {
                    java.lang.reflect.Field f = fields[j];
                    try {
                        Object base = boot_DirectMemory.directStaticFieldBase(f);
                        long off = boot_DirectMemory.directStaticFieldOffset(f);
                        Object val = boot_DirectMemory.directGetReferenceVolatile(base, off);
                        if (val instanceof Class<?>) {
                            Class<?> targetCls = (Class<?>) val;
                            if ((tesm.isAssignableFrom(targetCls) || pesm.isAssignableFrom(targetCls))
                                    && !InterceptedWhitelist.isTrustedOrOwn(targetCls)) {
                                boot_DirectMemory.directPutReferenceVolatile(base, off, Object.class);
                            }
                        } else if (val instanceof java.lang.invoke.MethodHandle) {
                            java.lang.invoke.MethodHandle mh = (java.lang.invoke.MethodHandle) val;
                            java.lang.invoke.MethodType mt = mh.type();
                            Class<?> ret = mt.returnType();
                            if ((tesm.isAssignableFrom(ret) || pesm.isAssignableFrom(ret))
                                    && mt.parameterCount() == 1
                                    && (mt.parameterType(0) == tesm || mt.parameterType(0) == pesm)) {
                                java.lang.invoke.MethodHandle idMh = java.lang.invoke.MethodHandles.identity(mt.parameterType(0)).asType(mt);
                                boot_DirectMemory.directPutReferenceVolatile(base, off, idMh);
                            }
                        }
                    } catch (Throwable ignoredField) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:479", ignoredField); 
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:483", ignored); 
        }
    }

    static final void restoreAllCoreSingletons() {
        neutralizeForeignManagerHooksAsync();
        try {
            restoreServerSingletons(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(), true);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:491", ignored); 
        }
        try {
            if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
                ClientDefenseAvatar.guardClientSingletons();
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:497", ignored); 
        }
        restoreAllFast();
    }

    private static final int canonicalLevelNarrowKlass(boolean client)
    {
        if (client)
        {
            int narrowKlass = clientLevelNarrowKlass;
            if (narrowKlass != 0) return narrowKlass;
            try
            {
                narrowKlass = canonicalNarrowKlass(Class.forName("net.minecraft.client.multiplayer.ClientLevel", false, boot_KlassptrAvatarClass.class.getClassLoader()));
                if (narrowKlass != 0) clientLevelNarrowKlass = narrowKlass;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:512", ignored); }
            return narrowKlass;
        } else
        {
            int narrowKlass = serverLevelNarrowKlass;
            if (narrowKlass != 0) return narrowKlass;
            try
            {
                narrowKlass = canonicalNarrowKlass(Class.forName("net.minecraft.server.level.ServerLevel", false, boot_KlassptrAvatarClass.class.getClassLoader()));
                if (narrowKlass != 0) serverLevelNarrowKlass = narrowKlass;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:523", ignored); }
            return narrowKlass;
        }
    }

    /** Records native metadata address ranges (Klass, Method, ConstMethod) of a protected class. */
    static final void protectClassMetadata(Class<?> cls)
    {
        if (cls == null || !PROTECTED_META_CLASSES.add(cls)) return;
        try
        {
            List<Long> spans = new ArrayList<>();
            long klass = boot_AliceHotSpot.getKlass(cls);
            if (klass > 0x10000L)
            {
                spans.add(klass);
                spans.add(klass + 0x400L);
            }
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (long method : methods)
            {
                if (method <= 0x10000L) continue;
                spans.add(method);
                spans.add(method + Math.max(boot_AliceHotSpot.Method_SIZE, 96L));
                if (boot_AliceHotSpot.Method_constMethod_offset > 0)
                {
                    long constMethod = boot_DirectMemory.directGetAddress(method + boot_AliceHotSpot.Method_constMethod_offset);
                    if (constMethod > 0x10000L)
                    {
                        int codeSize = boot_AliceHotSpot.getCodeSize(constMethod);
                        spans.add(constMethod);
                        spans.add(constMethod + Math.max(boot_AliceHotSpot.ConstMethod_SIZE, 48L) + Math.max(codeSize, 0) + 64L);
                    }
                }
            }
            if (!spans.isEmpty())
            {
                synchronized (PROTECTED_META_CLASSES)
                {
                    int seq = PROTECTED_RANGES_REV;
                    PROTECTED_RANGES_REV = seq + 1;
                    long[] prev = PROTECTED_RANGES;
                    long[] next = Arrays.copyOf(prev, prev.length + spans.size());
                    for (int i = 0; i < spans.size(); i++)
                    {
                        next[prev.length + i] = spans.get(i);
                    }
                    TranscenHolderProtect.registerProtectedArray(next);
                    PROTECTED_RANGES = next;
                    PROTECTED_RANGES_REV = seq + 2;
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:572", ignored); }
    }

    static final boolean isProtectedNativeAddress(long addr, long len)
    {
        if (addr <= 0x10000L) return false;
        long[] ranges = PROTECTED_RANGES;
        long end = addr + Math.max(len, 1L);
        for (int i = 0; i + 1 < ranges.length; i += 2)
        {
            if (addr < ranges[i + 1] && end > ranges[i])
            {
                return true;
            }
        }
        return false;
    }

    private static final void healCoreThreadPriorities()
    {
        try
        {
            ThreadGroup group = Thread.currentThread().getThreadGroup();
            if (group == null) return;
            while (group.getParent() != null)
            {
                group = group.getParent();
            }
            int est = Math.max(64, group.activeCount() + 32);
            Thread[] threads = new Thread[est];
            int count = group.enumerate(threads, true);
            for (int i = 0; i < count; i++)
            {
                Thread t = threads[i];
                if (t == null || !t.isAlive()) continue;
                if (ReflectionInterceptor.isProtectedPriorityThread(t)
                        && t.getPriority() < Thread.NORM_PRIORITY)
                {
                    String name = t.getName();
                    int targetPrio = "lt-stall-watch".equals(name)
                            ? Thread.MAX_PRIORITY
                            : ("lt-klass-guard".equals(name) || "lt-avatar-driver".equals(name))
                                    ? (Thread.NORM_PRIORITY + 1)
                                    : Thread.NORM_PRIORITY;
                    t.setPriority(targetPrio);
                }
            }
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:healPrio", ignored);
        }
    }

    static final void ensureGuardAlive()
    {
        if (!COMPRESSED_KLASS) return;
        Thread t = guardThreadRef;
        if (t != null && t.isAlive()) return;
        if (DAEMON_STARTED.get())
        {
            if (t != null || (System.nanoTime() - daemonSpawnedNs) > 2_000_000_000L)
            {
                guardThreadRef = null;
                DAEMON_STARTED.set(false);
            } else
            {
                return;
            }
        }
        ensureDaemon();
    }

    private static final void resolveStaticRefSlot(
            Class<?> owner, String fieldName,
            List<Object> bases, List<Long> offsets, List<Object> goldens)
    {
        try
        {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(owner))
            {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && fieldName.equals(f.getName()))
                {
                    Object base = boot_DirectMemory.directStaticFieldBase(f);
                    long off = boot_DirectMemory.directStaticFieldOffset(f);
                    if (base != null && off >= 0L)
                    {
                        bases.add(base);
                        offsets.add(Long.valueOf(off));
                        goldens.add(boot_DirectMemory.directGetReferenceVolatile(base, off));
                    }
                    return;
                }
            }
        } catch (Throwable ignored)
        {
        }
    }

    private static final void resolveSeqlockArraySlot(
            Class<?> owner, String revFieldName, String arrFieldName,
            List<Object> revBases, List<Long> revOffsets,
            List<Object> arrBases, List<Long> arrOffsets)
    {
        try
        {
            Object rBase = null;
            long rOff = -1L;
            Object aBase = null;
            long aOff = -1L;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(owner))
            {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                String fn = f.getName();
                if (revFieldName.equals(fn))
                {
                    rBase = boot_DirectMemory.directStaticFieldBase(f);
                    rOff = boot_DirectMemory.directStaticFieldOffset(f);
                } else if (arrFieldName.equals(fn))
                {
                    aBase = boot_DirectMemory.directStaticFieldBase(f);
                    aOff = boot_DirectMemory.directStaticFieldOffset(f);
                }
            }
            if (rBase != null && rOff >= 0L && aBase != null && aOff >= 0L)
            {
                revBases.add(rBase);
                revOffsets.add(Long.valueOf(rOff));
                arrBases.add(aBase);
                arrOffsets.add(Long.valueOf(aOff));
            }
        } catch (Throwable ignored)
        {
        }
    }

    private static final void ensureDaemon()
    {
        if (!COMPRESSED_KLASS || !DAEMON_STARTED.compareAndSet(false, true)) return;
        daemonSpawnedNs = System.nanoTime();
        boot_AliceHotSpot.spawnNativeDaemon("lt-klass-guard", new Runnable()
        {
            @Override
            public final void run()
            {
                guardThreadRef = Thread.currentThread();
                // Thread-stack-local shadow copies of critical static fields (unreachable by heap/static JNI wipers).
                List<Object> fixedBaseList = new ArrayList<>(32);
                List<Long> fixedOffList = new ArrayList<>(32);
                List<Object> fixedGoldenList = new ArrayList<>(32);
                resolveStaticRefSlot(boot_AliceHotSpot.class, "UNSAFE", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(boot_KlassptrAvatarClass.class, "UNSAFE", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(boot_KlassptrAvatarClass.class, "CORE_SINGLETONS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(boot_KlassptrAvatarClass.class, "INITIAL_CLASS_SNAPSHOTS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(boot_KlassptrAvatarClass.class, "PROTECTED_META_CLASSES", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(boot_KlassptrAvatarClass.class, "NARROW_KLASS_CACHE", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHolderProtect.class, "STORE_UNSAFE", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHolderProtect.class, "PROTECTED_STORES", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHolderProtect.class, "PROTECTED_INTERNAL_ARRAYS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHolderProtect.class, "PROTECTED_INTERNAL_CONTAINERS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHiddenEntities.class, "IDENTITIES", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHiddenEntities.class, "avatarClass", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHiddenEntities.class, "fireballClass", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHiddenEntities.class, "arrowClass", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHiddenEntities.class, "killerPotionClass", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(TranscenHiddenEntities.class, "lightningClass", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AvatarRessurectClass.class, "TRANSCEN_TICK_WORLDS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AvatarRessurectClass.class, "CLIENT_RESYNC_IDS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AvatarRessurectClass.class, "TRANSCEN_TICKED_STEP", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AvatarRessurectClass.class, "TRANSCEN_TICKED_WALL", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AvatarEntityGetterClass.class, "TRANSCEN_CONTEXT", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AvatarEntityGetterClass.class, "TRANSCEN_LOOKUPS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AvatarEntityGetterClass.class, "TRANSCEN_SECTIONS", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AntiByteCodeModifying.class, "SHIELDED_CLASSES", fixedBaseList, fixedOffList, fixedGoldenList);
                resolveStaticRefSlot(AntiByteCodeModifying.class, "SHIELDED_METHOD_PTRS", fixedBaseList, fixedOffList, fixedGoldenList);

                final int fixedCount = fixedBaseList.size();
                final Object[] fixedBases = fixedBaseList.toArray(new Object[0]);
                final long[] fixedOffsets = new long[fixedCount];
                final Object[] fixedGoldens = fixedGoldenList.toArray(new Object[0]);
                for (int i = 0; i < fixedCount; i++) fixedOffsets[i] = fixedOffList.get(i).longValue();

                List<Object> seqRevBaseList = new ArrayList<>(16);
                List<Long> seqRevOffList = new ArrayList<>(16);
                List<Object> seqArrBaseList = new ArrayList<>(16);
                List<Long> seqArrOffList = new ArrayList<>(16);
                resolveSeqlockArraySlot(boot_KlassptrAvatarClass.class, "SNAPSHOT_REV", "AVATAR_SNAPSHOT", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(boot_KlassptrAvatarClass.class, "SNAPSHOT_REV", "LEVEL_SNAPSHOT", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(boot_KlassptrAvatarClass.class, "SNAPSHOT_REV", "SNAPSHOT", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(boot_KlassptrAvatarClass.class, "METHOD_SLOTS_REV", "METHOD_SLOTS", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(boot_KlassptrAvatarClass.class, "PROTECTED_RANGES_REV", "PROTECTED_RANGES", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AvatarRessurectClass.class, "RECORDS_REV", "RECORDS", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AvatarRessurectClass.class, "RECORDS_REV", "PROTECTED_ID_SNAPSHOT", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AvatarRessurectClass.class, "RECORDS_REV", "PROTECTED_UUID_SNAPSHOT", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AvatarEntityGetterClass.class, "LEVEL_ARRAY_REV", "LEVEL_ARRAY", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AntiByteCodeModifying.class, "GUARDS_REV", "CONSTANT_LOCKS", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AntiByteCodeModifying.class, "GUARDS_REV", "COMPLEX_GUARDS", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AntiByteCodeModifying.class, "GUARDS_REV", "CLASS_GUARDS", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AntiByteCodeModifying.class, "GUARDS_REV", "CORE_COMPLEX_GUARDS", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);
                resolveSeqlockArraySlot(AntiByteCodeModifying.class, "GUARDS_REV", "CORE_CLASS_GUARDS", seqRevBaseList, seqRevOffList, seqArrBaseList, seqArrOffList);

                final int seqCount = seqArrBaseList.size();
                final Object[] seqRevBases = seqRevBaseList.toArray(new Object[0]);
                final long[] seqRevOffsets = new long[seqCount];
                final Object[] seqArrBases = seqArrBaseList.toArray(new Object[0]);
                final long[] seqArrOffsets = new long[seqCount];
                final int[] seqLastRevs = new int[seqCount];
                final Object[] seqShadows = new Object[seqCount];
                for (int i = 0; i < seqCount; i++)
                {
                    seqRevOffsets[i] = seqRevOffList.get(i).longValue();
                    seqArrOffsets[i] = seqArrOffList.get(i).longValue();
                }

                int tick = 0;
                while (true)
                {
                    try
                    {
                        // 1. Heal fixed/write-once static references from stack-local golden shadow
                        for (int i = 0; i < fixedCount; i++)
                        {
                            Object cur = boot_DirectMemory.directGetReferenceVolatile(fixedBases[i], fixedOffsets[i]);
                            Object expected = fixedGoldens[i];
                            if (expected == null)
                            {
                                if (cur != null) fixedGoldens[i] = cur;
                            } else if (cur != expected)
                            {
                                boot_DirectMemory.directPutReferenceVolatile(fixedBases[i], fixedOffsets[i], expected);
                            }
                        }
                        // 2. Heal seqlocked volatile snapshot arrays from stack-local shadow
                        for (int i = 0; i < seqCount; i++)
                        {
                            int lastRev = seqLastRevs[i];
                            int r1 = boot_DirectMemory.directGetObjIntVolatile(seqRevBases[i], seqRevOffsets[i]);
                            if (r1 >= lastRev && (r1 & 1) != 0)
                            {
                                continue; // legitimate write in progress
                            }
                            Object cur = boot_DirectMemory.directGetReferenceVolatile(seqArrBases[i], seqArrOffsets[i]);
                            int r2 = boot_DirectMemory.directGetObjIntVolatile(seqRevBases[i], seqRevOffsets[i]);
                            if (r1 != r2)
                            {
                                continue; // concurrent legitimate write
                            }
                            if (r1 > lastRev && cur != null)
                            {
                                seqLastRevs[i] = r1;
                                seqShadows[i] = cur;
                            } else
                            {
                                Object shadow = seqShadows[i];
                                if (shadow != null && cur != shadow)
                                {
                                    boot_DirectMemory.directPutReferenceVolatile(seqArrBases[i], seqArrOffsets[i], shadow);
                                }
                                if (r1 < lastRev)
                                {
                                    boot_DirectMemory.directPutObjIntVolatile(seqRevBases[i], seqRevOffsets[i], lastRev);
                                }
                            }
                        }
                        restoreAllFast();
                        int t = ++tick;
                        if ((t & 1) == 0)
                        {
                            AntiByteCodeModifying.verifyAndHealIncremental(4);
                        }
                        if ((t & 127) == 0)
                        {
                            healCoreThreadPriorities();
                        }
                        if ((t % 1000) == 0)
                        {
                            AntiByteCodeModifying.scanLoadedOwnClassesThrottled(5000L);
                        }
                        Thread.sleep(GUARD_PERIOD_MS);
                    } catch (InterruptedException interrupted)
                    {
                        // Clear interrupt flag and continue: never allow generic thread-interrupters to kill the guard.
                        Thread.interrupted();
                    } catch (Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:609", ignored); }
                }
            }
        }, Thread.NORM_PRIORITY + 1);
    }

    private static final void rebuildCombinedSnapshotLocked()
    {
        Entry[] av = AVATAR_SNAPSHOT;
        Entry[] lv = LEVEL_SNAPSHOT;
        Entry[] all = new Entry[av.length + lv.length];
        System.arraycopy(av, 0, all, 0, av.length);
        System.arraycopy(lv, 0, all, av.length, lv.length);
        SNAPSHOT = all;
    }

    private static final boolean containsTarget(Entry[] arr, Object target)
    {
        for (int i = 0; i < arr.length; i++)
        {
            Entry e = arr[i];
            if (e != null && e.target == target) return true;
        }
        return false;
    }

    private static final Entry[] appendEntry(Entry[] arr, Entry entry)
    {
        Entry[] next = Arrays.copyOf(arr, arr.length + 1);
        next[arr.length] = entry;
        return next;
    }

    private static final Entry[] removeEntry(Entry[] arr, Object target)
    {
        int idx = -1;
        for (int i = 0; i < arr.length; i++)
        {
            Entry e = arr[i];
            if (e != null && e.target == target) { idx = i; break; }
        }
        if (idx < 0) return arr;
        if (arr.length == 1) return new Entry[0];
        Entry[] next = new Entry[arr.length - 1];
        System.arraycopy(arr, 0, next, 0, idx);
        System.arraycopy(arr, idx + 1, next, idx, arr.length - idx - 1);
        return next;
    }

    /** Zero-allocation, lock-free 10ms sweep over all tracked Avatars, Levels, and native dispatch slots. */
    private static final void restoreAllFast()
    {
        MethodSlot[] slots = METHOD_SLOTS;
        for (int i = 0; i < slots.length; i++)
        {
            MethodSlot slot = slots[i];
            if (slot == null) continue;
            if (slot.slotAddr != 0L && slot.expectedPtr != 0L && boot_DirectMemory.directGetLong(slot.slotAddr) != slot.expectedPtr)
            {
                boot_DirectMemory.directPutLong(slot.slotAddr, slot.expectedPtr);
            }
        }
        if (!COMPRESSED_KLASS) return;
        boolean active = hasActiveAvatar();
        Entry[] snap = active ? SNAPSHOT : AVATAR_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry entry = snap[i];
            if (entry == null) continue;
            Object target = entry.target;
            if (target == null) continue;
            int expected = entry.narrowKlass;
            if (expected != 0 && boot_DirectMemory.directGetObjInt(target, NARROW_KLASS_OFFSET) != expected)
            {
                boot_DirectMemory.directPutObjInt(target, NARROW_KLASS_OFFSET, expected);
            }
            if (entry.avatar)
            {
                restoreAvatarSelfRefs(target);
            }
        }
        if (active && !CORE_SINGLETONS.isEmpty()) {
            for (Map.Entry<Object, Class<?>> coreEntry : CORE_SINGLETONS.entrySet()) {
                Object target = coreEntry.getKey();
                Class<?> expected = coreEntry.getValue();
                if (target != null && expected != null && target.getClass() != expected) {
                    downgradeToSuperclass(target, expected);
                }
            }
        }
    }

    private static final void captureAvatarSelfRefs(Object avatar)
    {
        if (avatarSelfRefOffsets != null || avatar == null) return;
        List<Long> found = new ArrayList<>(4);
        try
        {
            for (Class<?> clazz = avatar.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass())
            {
                if (clazz.isHidden()) continue;
                for (java.lang.reflect.Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz))
                {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    try
                    {
                        long off = boot_DirectMemory.directObjectFieldOffset(field);
                        if (boot_DirectMemory.directGetReference(avatar, off) == avatar)
                        {
                            found.add(Long.valueOf(off));
                        }
                    } catch (Throwable ignoredField)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:704", ignoredField); }
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:708", ignored); 
        } finally
        {
            long[] arr = new long[found.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = found.get(i).longValue();
            avatarSelfRefOffsets = arr;
        }
    }

    private static final void restoreAvatarSelfRefs(Object target)
    {
        long[] offs = avatarSelfRefOffsets;
        if (offs == null) return;
        for (int i = 0; i < offs.length; i++)
        {
            long off = offs[i];
            if (boot_DirectMemory.directGetReference(target, off) != target)
            {
                boot_DirectMemory.directPutReference(target, off, target);
            }
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean CORE_SLOTS_REGISTERED =
            new java.util.concurrent.atomic.AtomicBoolean();
    private static int disarmedNativeSlotCount;
    private static final int MAX_DISARMED_NATIVE_SLOTS = 64;

    /** Protects a HotSpot {@code Method::_native_function} or {@code _from_compiled_entry} pointer slot every 10ms. */
    static final synchronized void protectMethodSlot(long slotAddr, long expectedPtr)
    {
        if (slotAddr == 0L || expectedPtr == 0L) return;
        MethodSlot[] prev = METHOD_SLOTS;
        for (MethodSlot slot : prev)
        {
            if (slot != null && slot.slotAddr == slotAddr && slot.expectedPtr == expectedPtr) return;
        }
        int seq = METHOD_SLOTS_REV;
        METHOD_SLOTS_REV = seq + 1;
        MethodSlot[] next = Arrays.copyOf(prev, prev.length + 1);
        next[prev.length] = new MethodSlot(slotAddr, expectedPtr);
        METHOD_SLOTS = next;
        METHOD_SLOTS_REV = seq + 2;
        ensureDaemon();
    }

    static final synchronized void protectMethodSlotsBatch(long[] pairs)
    {
        if (pairs == null || pairs.length < 2) return;
        MethodSlot[] prev = METHOD_SLOTS;
        List<MethodSlot> toAdd = new ArrayList<>(pairs.length / 2);
        for (int i = 0; i + 1 < pairs.length; i += 2)
        {
            long addr = pairs[i];
            long exp = pairs[i + 1];
            if (addr == 0L || exp == 0L) continue;
            boolean exists = false;
            for (MethodSlot s : prev)
            {
                if (s != null && s.slotAddr == addr && s.expectedPtr == exp) { exists = true; break; }
            }
            if (!exists)
            {
                toAdd.add(new MethodSlot(addr, exp));
            }
        }
        if (toAdd.isEmpty()) return;
        int seq = METHOD_SLOTS_REV;
        METHOD_SLOTS_REV = seq + 1;
        MethodSlot[] next = Arrays.copyOf(prev, prev.length + toAdd.size());
        for (int i = 0; i < toAdd.size(); i++)
        {
            next[prev.length + i] = toAdd.get(i);
        }
        METHOD_SLOTS = next;
        METHOD_SLOTS_REV = seq + 2;
        ensureDaemon();
    }

    static final synchronized void protectDisarmedNativeSlot(long slotAddr, long expectedPtr)
    {
        if (slotAddr == 0L || expectedPtr == 0L || disarmedNativeSlotCount >= MAX_DISARMED_NATIVE_SLOTS) return;
        MethodSlot[] prev = METHOD_SLOTS;
        for (MethodSlot slot : prev)
        {
            if (slot != null && slot.slotAddr == slotAddr) return;
        }
        disarmedNativeSlotCount++;
        protectMethodSlot(slotAddr, expectedPtr);
    }

    static final synchronized void unprotectMethodSlot(long slotAddr)
    {
        if (slotAddr == 0L) return;
        MethodSlot[] prev = METHOD_SLOTS;
        int idx = -1;
        for (int i = 0; i < prev.length; i++)
        {
            if (prev[i] != null && prev[i].slotAddr == slotAddr) { idx = i; break; }
        }
        if (idx < 0) return;
        int seq = METHOD_SLOTS_REV;
        METHOD_SLOTS_REV = seq + 1;
        MethodSlot[] next = new MethodSlot[prev.length - 1];
        if (idx > 0) System.arraycopy(prev, 0, next, 0, idx);
        if (idx + 1 < prev.length) System.arraycopy(prev, idx + 1, next, idx, prev.length - idx - 1);
        METHOD_SLOTS = next;
        METHOD_SLOTS_REV = seq + 2;
        if (disarmedNativeSlotCount > 0) disarmedNativeSlotCount--;
    }

    static final void protectCoreMethodSlots()
    {
        if (!CORE_SLOTS_REGISTERED.compareAndSet(false, true)) return;
        try
        {
            long[] pairs = boot_DirectMemory.getLockedStubEntrySlots();
            if (pairs != null && pairs.length >= 2)
            {
                protectMethodSlotsBatch(pairs);
            }
        } catch (Throwable ignored)
        {
        }
    }

    static final void registerAvatar(Object avatar)
    {
        if (avatar == null || !COMPRESSED_KLASS) return;
        int narrowKlass = avatarNarrowKlass;
        if (narrowKlass == 0)
        {
            Class<?> cls = avatar.getClass();
            if (InterceptedWhitelist.isOwn(cls))
            {
                narrowKlass = boot_DirectMemory.directGetObjInt(avatar, NARROW_KLASS_OFFSET);
                if (narrowKlass != 0)
                {
                    avatarNarrowKlass = narrowKlass;
                    protectClassMetadata(cls);
                }
            }
        }
        if (narrowKlass == 0) narrowKlass = boot_DirectMemory.directGetObjInt(avatar, NARROW_KLASS_OFFSET);
        if (narrowKlass == 0) return;
        captureAvatarSelfRefs(avatar);
        if (!containsTarget(AVATAR_SNAPSHOT, avatar))
        {
            boolean added = false;
            synchronized (SNAPSHOT_LOCK)
            {
                if (!containsTarget(AVATAR_SNAPSHOT, avatar))
                {
                    int seq = SNAPSHOT_REV;
                    SNAPSHOT_REV = seq + 1;
                    AVATAR_SNAPSHOT = appendEntry(AVATAR_SNAPSHOT, new Entry(avatar, narrowKlass, true));
                    rebuildCombinedSnapshotLocked();
                    SNAPSHOT_REV = seq + 2;
                    added = true;
                }
            }
            if (added)
            {
                ensureDaemon();
            }
        }
    }

    static final void unregisterAvatar(Object avatar)
    {
        if (avatar == null) return;
        synchronized (SNAPSHOT_LOCK)
        {
            Entry[] cur = AVATAR_SNAPSHOT;
            Entry[] next = removeEntry(cur, avatar);
            if (next != cur)
            {
                int seq = SNAPSHOT_REV;
                SNAPSHOT_REV = seq + 1;
                AVATAR_SNAPSHOT = next;
                rebuildCombinedSnapshotLocked();
                SNAPSHOT_REV = seq + 2;
                if (AVATAR_SNAPSHOT.length == 0 && !AllReturnClass.transcenActive) {
                    CORE_SINGLETONS.clear();
                }
            }
        }
    }

    static final void registerLevel(Object level) {
        if (level == null || !COMPRESSED_KLASS) {
            return;
        }
        if (containsTarget(LEVEL_SNAPSHOT, level)) {
            return;
        }
        neutralizeForeignManagerHooks();
        String cls = level.getClass().getName();
        int narrowKlass = 0;
        if (cls.equals("net.minecraft.server.level.ServerLevel"))
        {
            narrowKlass = boot_DirectMemory.directGetObjInt(level, NARROW_KLASS_OFFSET);
            if (narrowKlass != 0 && serverLevelNarrowKlass == 0) serverLevelNarrowKlass = narrowKlass;
        } else if (cls.equals("net.minecraft.client.multiplayer.ClientLevel"))
        {
            narrowKlass = boot_DirectMemory.directGetObjInt(level, NARROW_KLASS_OFFSET);
            if (narrowKlass != 0 && clientLevelNarrowKlass == 0) clientLevelNarrowKlass = narrowKlass;
        } else if (level instanceof net.minecraft.world.level.Level)
        {
            net.minecraft.world.level.Level mcLevel = (net.minecraft.world.level.Level) level;
            // Even if a Level's klassPtr was swapped before first registration, recover canonical narrow_klass.
            narrowKlass = canonicalLevelNarrowKlass(mcLevel.isClientSide);
        }
        if (narrowKlass == 0) return;
        boolean added = false;
        synchronized (SNAPSHOT_LOCK)
        {
            if (!containsTarget(LEVEL_SNAPSHOT, level))
            {
                int seq = SNAPSHOT_REV;
                SNAPSHOT_REV = seq + 1;
                LEVEL_SNAPSHOT = appendEntry(LEVEL_SNAPSHOT, new Entry(level, narrowKlass, false));
                rebuildCombinedSnapshotLocked();
                SNAPSHOT_REV = seq + 2;
                added = true;
            }
        }
        if (added)
        {
            ensureDaemon();
        }
    }

    static final void unregisterLevel(Object level)
    {
        if (level == null) return;
        synchronized (SNAPSHOT_LOCK)
        {
            Entry[] cur = LEVEL_SNAPSHOT;
            Entry[] next = removeEntry(cur, level);
            if (next != cur)
            {
                int seq = SNAPSHOT_REV;
                SNAPSHOT_REV = seq + 1;
                LEVEL_SNAPSHOT = next;
                rebuildCombinedSnapshotLocked();
                SNAPSHOT_REV = seq + 2;
            }
        }
    }

    /** Lock-free identity-check of an Avatar and immediate {@code narrow_klass} restore if tampered. */
    static final boolean ensureAvatarKlass(Object target)
    {
        if (target == null) return false;
        Entry[] snap = AVATAR_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry entry = snap[i];
            if (entry != null && entry.target == target)
            {
                if (COMPRESSED_KLASS)
                {
                    int narrowKlass = entry.narrowKlass;
                    if (narrowKlass != 0 && boot_DirectMemory.directGetObjInt(target, NARROW_KLASS_OFFSET) != narrowKlass)
                    {
                        boot_DirectMemory.directPutObjInt(target, NARROW_KLASS_OFFSET, narrowKlass);
                    }
                }
                restoreAvatarSelfRefs(target);
                return true;
            }
        }
        return false;
    }

    /** Lock-free identity-check of a Level and immediate {@code narrow_klass} restore if tampered. */
    static final boolean ensureLevelKlass(Object target)
    {
        if (target == null) return false;
        Entry[] snap = LEVEL_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry entry = snap[i];
            if (entry != null && entry.target == target)
            {
                if (COMPRESSED_KLASS)
                {
                    int narrowKlass = entry.narrowKlass;
                    if (narrowKlass != 0 && boot_DirectMemory.directGetObjInt(target, NARROW_KLASS_OFFSET) != narrowKlass)
                    {
                        boot_DirectMemory.directPutObjInt(target, NARROW_KLASS_OFFSET, narrowKlass);
                    }
                }
                return true;
            }
        }
        return false;
    }

    static final boolean isProtectedTarget(Object target)
    {
        if (target == null) return false;
        if (isOwnOrAvatarTarget(target)) {
            return true;
        }
        if (!hasActiveAvatar() && !AllReturnClass.transcenActive) {
            return false;
        }
        Entry[] snap = LEVEL_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry e = snap[i];
            if (e != null && e.target == target) return true;
        }
        if (CORE_SINGLETONS.containsKey(target)) {
            return true;
        }
        if (target instanceof net.minecraft.world.level.Level
                || target instanceof net.minecraft.server.MinecraftServer
                || target instanceof net.minecraft.world.level.entity.PersistentEntitySectionManager
                || target instanceof net.minecraft.world.level.entity.EntityLookup
                || target instanceof net.minecraft.world.level.entity.LevelEntityGetterAdapter
                || target instanceof com.mojang.brigadier.CommandDispatcher) {
            return true;
        }
        try {
            if (TranscenMod.AVATAR.isPresent() && target == TranscenMod.AVATAR.get()) {
                return true;
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_KlassptrAvatarClass.java:905", ignored); 
        }
        return false;
    }

    static final boolean isRegisteredAvatar(Object target) {
        if (target == null) {
            return false;
        }
        Entry[] snap = AVATAR_SNAPSHOT;
        for (int i = 0; i < snap.length; i++) {
            Entry e = snap[i];
            if (e != null && e.target == target) {
                return true;
            }
        }
        return false;
    }

    static final boolean isOwnOrAvatarTarget(Object target)
    {
        if (target == null) return false;
        Entry[] snap = AVATAR_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry e = snap[i];
            if (e != null && e.target == target) return true;
        }
        if (target instanceof Class)
        {
            Class<?> clazz = (Class<?>) target;
            while (clazz.isArray()) clazz = clazz.getComponentType();
            if (net.minecraftforge.lessiertranscen.InterceptedWhitelist.isOwn(clazz)) return true;
        }
        Class<?> cls = target.getClass();
        if (cls.isArray())
        {
            Class<?> comp = cls.getComponentType();
            while (comp != null && comp.isArray()) comp = comp.getComponentType();
            if (comp != null && net.minecraftforge.lessiertranscen.InterceptedWhitelist.isOwn(comp)) return true;
        }
        return net.minecraftforge.lessiertranscen.InterceptedWhitelist.isOwn(cls);
    }

    static final boolean isHeaderOffset(long offset)
    {
        return offset >= 0L && offset <= NARROW_KLASS_OFFSET + 4L;
    }
}
