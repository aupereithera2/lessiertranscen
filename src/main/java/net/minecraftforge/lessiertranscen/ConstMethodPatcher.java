package net.minecraftforge.lessiertranscen;

import jdk.internal.misc.Unsafe;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reversible in-place HotSpot ConstMethod bytecode + VEP + access-flag patcher and on-demand
 * {@link MethodDecompiler} trigger.
 *
 * <p>Primary kill/erasure engine for ALL third-party mod entity classes (both hidden and regular),
 * with JVMTI retained as fallback. Every class-level mutation is tracked and automatically restored
 * once erasure finishes, when {@code allReturn} deactivates, or immediately when a fresh legitimate
 * entity of the same class is spawned so killed mod bosses can always be summoned again.</p>
 */
public final class ConstMethodPatcher
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final long AUTO_RESTORE_DELAY_MS = 1000L;

    private record MethodPatchRecord(
            long method,
            long constMethod,
            long bcAddr,
            byte[] origBytecode,
            int origAccessFlags,
            long uepAddr,
            byte[] origUepBytes,
            long vepAddr,
            byte[] origVepBytes,
            long origI2iEntry,
            long origFromInterpEntry,
            long origFromCompiledEntry)
            {}

    private record NativePatchRecord(long method, long origNativePtr)
    {}

    private record VtablePatchRecord(long slotAddr, long origMethod, String name, String desc)
    {}

    private record EntryHookRecord(long method, long i2iStub, long interpStub, long compiledStub)
    {}

    private static final class ClassPatchRecord
    {
        final List<MethodPatchRecord> methods = new ArrayList<>();
        final List<NativePatchRecord> natives = new ArrayList<>();
        final List<VtablePatchRecord> vtableSlots = new ArrayList<>();
        volatile long lastNeuteredAtMs;
        volatile boolean fromAllReturn;
        volatile boolean permanent;
    }

    private static final Map<Class<?>, ClassPatchRecord> PATCHED_CLASSES = new ConcurrentHashMap<>();
    private static final Set<Class<?>> RETRANSFORMED_DEOPT_ONCE = ConcurrentHashMap.newKeySet();
    private static final Object RETRANSFORM_LOCK = new Object();
    private static final Set<String> BANNED_ENTITY_TYPE_IDS = ConcurrentHashMap.newKeySet();
    private static final Set<Long> PATCHED_CONST_METHODS = ConcurrentHashMap.newKeySet();
    private static final Set<Long> PATCHED_VTABLE_SLOTS = ConcurrentHashMap.newKeySet();
    private static final Map<Long, Long> ORIGINAL_NATIVE_POINTERS = new ConcurrentHashMap<>();
    private static final Set<Long> HOOKED_ENTRY_METHODS = ConcurrentHashMap.newKeySet();
    private static final Set<Long> REVERSIBLE_HOOKED_ENTRIES = ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.CopyOnWriteArrayList<EntryHookRecord> HOOKED_ALLRETURN_ENTRIES =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Strong class references keep Metaspace Method* pointers alive while permanent re-stamping runs. */
    private static final Set<Class<?>> HOOKED_ENTRY_CLASSES = java.util.Collections.synchronizedSet(
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Class<?>, Boolean>()));
    private static final java.util.concurrent.atomic.AtomicBoolean ENTRY_RESTAMP_DAEMON_STARTED =
            new java.util.concurrent.atomic.AtomicBoolean();
    private static volatile int pendingFastRestampTicks;
    private static volatile long lastAutoRestoreCheckMs;

    private static final void ensureEntryRestampSweeper() {
        if (!ENTRY_RESTAMP_DAEMON_STARTED.compareAndSet(false, true)) {
            return;
        }
        boot_AliceHotSpot.spawnNativeDaemon("lt-entry-restamp", new Runnable() {
            @Override
            public final void run() {
                while (true) {
                    try {
                        int fast = pendingFastRestampTicks;
                        if (fast > 0) {
                            pendingFastRestampTicks = fast - 1;
                            Thread.sleep(50L);
                        } else {
                            Thread.sleep(2000L);
                        }
                        restampAllReturnEntries();
                    } catch (InterruptedException interrupted) {
                        Thread.interrupted();
                    } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:98", ignored); 
                    }
                }
            }
        }, Thread.NORM_PRIORITY);
    }

    static final void triggerEntryRestampBurst() {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED
                || (HOOKED_ALLRETURN_ENTRIES.isEmpty() && !InterpreterDispatchHook.isActive())) {
            return;
        }
        pendingFastRestampTicks = 15;
        ensureEntryRestampSweeper();
    }

    private static final boolean hookThreeEntriesCustom(
            Class<?> cls, Class<?> extraRefCls, long method, long i2iStub, long interpStub, long compStub) {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED || method == 0L
                || i2iStub == 0L || interpStub == 0L || compStub == 0L) {
            return false;
        }
        boot_AliceHotSpot.antiOptimization(method);
        UNSAFE.putLong(method + boot_AliceHotSpot.Method_i2i_entry_offset, i2iStub);
        UNSAFE.putLong(method + boot_AliceHotSpot.Method_from_interpreted_entry_offset, interpStub);
        UNSAFE.putLong(method + boot_AliceHotSpot.Method_from_compiled_entry_offset, compStub);
        UNSAFE.fullFence();
        REVERSIBLE_HOOKED_ENTRIES.remove(method);
        if (cls != null) {
            HOOKED_ENTRY_CLASSES.add(cls);
        }
        if (extraRefCls != null) {
            HOOKED_ENTRY_CLASSES.add(extraRefCls);
        }
        if (HOOKED_ENTRY_METHODS.add(method)) {
            HOOKED_ALLRETURN_ENTRIES.add(new EntryHookRecord(method, i2iStub, interpStub, compStub));
            ensureEntryRestampSweeper();
            return true;
        }
        return false;
    }

    private static final boolean hookThreeEntries(Class<?> cls, long method, char ret, boolean returnTrueBool) {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED || method == 0L) {
            return false;
        }
        long[] stubs = boot_AliceHotSpot.entryHookStubsFor(ret, returnTrueBool);
        if (stubs == null || stubs.length < 3) {
            return false;
        }
        return hookThreeEntriesCustom(cls, null, method, stubs[0], stubs[1], stubs[2]);
    }

    /**
     * Ultra-conservative reversible 3-entry hook for temporary (normal) execution ONLY:
     * snapshots and hooks ONLY after {@code Method::_code == 0} and {@code _from_interpreted_entry == _i2i_entry},
     * guaranteeing the saved original entries are permanent interpreter + c2i adapter addresses (never a live nmethod).
     */
    private static final long[] tryHookThreeEntriesReversible(long method, char ret, boolean returnTrueBool) {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED || method == 0L) {
            return null;
        }
        if (HOOKED_ENTRY_METHODS.contains(method) || REVERSIBLE_HOOKED_ENTRIES.contains(method)) {
            return null;
        }
        if (MethodDecompiler.hasCompiledCode(method)) {
            return null;
        }
        long i2iOff = boot_AliceHotSpot.Method_i2i_entry_offset;
        long interpOff = boot_AliceHotSpot.Method_from_interpreted_entry_offset;
        long compOff = boot_AliceHotSpot.Method_from_compiled_entry_offset;
        long origI2i = UNSAFE.getLong(method + i2iOff);
        long origInterp = UNSAFE.getLong(method + interpOff);
        long origComp = UNSAFE.getLong(method + compOff);
        if (origI2i <= 0x10000L || origComp <= 0x10000L || origInterp != origI2i) {
            return null;
        }
        if (MethodDecompiler.hasCompiledCode(method)) {
            return null;
        }
        long[] stubs = boot_AliceHotSpot.entryHookStubsFor(ret, returnTrueBool);
        if (stubs == null || stubs.length < 3 || stubs[0] == 0L || stubs[1] == 0L || stubs[2] == 0L) {
            return null;
        }
        if (origI2i == stubs[0] || origComp == stubs[2]) {
            return null;
        }
        boot_AliceHotSpot.antiOptimization(method);
        UNSAFE.putLong(method + i2iOff, stubs[0]);
        UNSAFE.putLong(method + interpOff, stubs[1]);
        UNSAFE.putLong(method + compOff, stubs[2]);
        UNSAFE.fullFence();
        REVERSIBLE_HOOKED_ENTRIES.add(method);
        return new long[]{origI2i, origInterp, origComp};
    }

    static final void restampAllReturnEntries() {
        InterpreterDispatchHook.restamp();
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED || HOOKED_ALLRETURN_ENTRIES.isEmpty()) {
            return;
        }
        long i2iOff = boot_AliceHotSpot.Method_i2i_entry_offset;
        long interpOff = boot_AliceHotSpot.Method_from_interpreted_entry_offset;
        long compOff = boot_AliceHotSpot.Method_from_compiled_entry_offset;
        boolean touched = false;
        for (int i = 0, n = HOOKED_ALLRETURN_ENTRIES.size(); i < n; i++) {
            EntryHookRecord hr = HOOKED_ALLRETURN_ENTRIES.get(i);
            long m = hr.method;
            if (!boot_AliceHotSpot.isValidMethodPtr(m)) {
                continue;
            }
            if (UNSAFE.getLong(m + i2iOff) != hr.i2iStub
                    || UNSAFE.getLong(m + interpOff) != hr.interpStub
                    || UNSAFE.getLong(m + compOff) != hr.compiledStub) {
                boot_AliceHotSpot.antiOptimization(m);
                UNSAFE.putLong(m + i2iOff, hr.i2iStub);
                UNSAFE.putLong(m + interpOff, hr.interpStub);
                UNSAFE.putLong(m + compOff, hr.compiledStub);
                touched = true;
            }
        }
        if (touched) {
            UNSAFE.fullFence();
        }
    }

    private static final String normalizeCodeLocation(java.net.URL url) {
        if (url == null) return null;
        try {
            java.nio.file.Path p = java.nio.file.Paths.get(url.toURI()).toAbsolutePath().normalize();
            return p.toString().replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:224", ignored); 
            return url.toString().replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
        }
    }

    private static final Set<String> resolveTargetModIds(java.util.Collection<Class<?>> victimClasses) {
        Set<String> modIds = new java.util.HashSet<>();
        if (victimClasses == null || victimClasses.isEmpty()) {
            return modIds;
        }
        Set<String> victimLocations = new java.util.HashSet<>();
        for (Class<?> cls : victimClasses) {
            if (cls == null || isProtectedOrVanilla(cls)) continue;
            try {
                java.security.ProtectionDomain pd = cls.getProtectionDomain();
                java.security.CodeSource cs = pd == null ? null : pd.getCodeSource();
                String loc = normalizeCodeLocation(cs == null ? null : cs.getLocation());
                if (loc != null && !loc.isEmpty()) {
                    victimLocations.add(loc);
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:244", ignored); 
            }
        }
        if (victimLocations.isEmpty()) {
            return modIds;
        }
        try {
            net.minecraftforge.fml.ModList modList = net.minecraftforge.fml.ModList.get();
            if (modList != null) {
                for (net.minecraftforge.forgespi.language.IModFileInfo fileInfo : modList.getModFiles()) {
                    if (fileInfo == null || fileInfo.getFile() == null || fileInfo.getFile().getFilePath() == null) {
                        continue;
                    }
                    String modPath = fileInfo.getFile().getFilePath().toAbsolutePath().normalize()
                            .toString().replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
                    boolean matched = false;
                    for (String vLoc : victimLocations) {
                        if (vLoc.equals(modPath) || vLoc.endsWith("/" + modPath) || modPath.endsWith("/" + vLoc)) {
                            matched = true;
                            break;
                        }
                    }
                    if (!matched) continue;
                    for (net.minecraftforge.forgespi.language.IModInfo modInfo : fileInfo.getMods()) {
                        if (modInfo == null) continue;
                        String id = modInfo.getModId();
                        if (id == null) continue;
                        String lower = id.toLowerCase(java.util.Locale.ROOT);
                        if (lower.length() >= 2
                                && !"minecraft".equals(lower)
                                && !"forge".equals(lower)
                                && !"lessiertranscen".equals(lower)
                                && !"geckolib".equals(lower)
                                && !"entryhookmod".equals(lower)) {
                            modIds.add(lower);
                        }
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:283", ignored); 
        }
        return modIds;
    }

    private static final int nextJvmTypeEnd(String desc, int start, int limit) {
        int i = start;
        while (i < limit && desc.charAt(i) == '[') i++;
        if (i >= limit) return -1;
        if (desc.charAt(i) == 'L') {
            int semi = desc.indexOf(';', i + 1);
            return (semi > i && semi < limit) ? (semi + 1) : -1;
        }
        return i + 1;
    }

    private static final long[] tryBuildMixinPassThroughStub(String name, String desc, boolean isStatic) {
        if (!(name.startsWith("localvar$") || name.startsWith("modify$")
                || name.startsWith("modifyReturnValue$") || name.startsWith("constant$"))) {
            return null;
        }
        int close = desc.indexOf(')');
        if (close <= 1 || close + 1 >= desc.length()) return null;
        String retDesc = desc.substring(close + 1);
        if ("V".equals(retDesc)) return null;
        int pos = 1;
        int firstEnd = nextJvmTypeEnd(desc, pos, close);
        if (firstEnd <= pos || firstEnd > close) return null;
        if (!desc.regionMatches(pos, retDesc, 0, retDesc.length()) || (firstEnd - pos) != retDesc.length()) {
            return null;
        }
        int totalSlots = isStatic ? 0 : 1;
        while (pos < close) {
            char c = desc.charAt(pos);
            int end = nextJvmTypeEnd(desc, pos, close);
            if (end <= pos || end > close) return null;
            totalSlots += (c == 'J' || c == 'D') ? 2 : 1;
            pos = end;
        }
        char rc = retDesc.charAt(0);
        int retKind = rc == 'F' ? 1 : (rc == 'D' ? 2 : (rc == 'J' ? 3 : 0));
        return boot_AliceHotSpot.getOrCreatePassThroughStub(isStatic, retKind, totalSlots);
    }

    private static final boolean matchesTargetModMixin(String methodName, Set<String> targetModIds) {
        String lower = methodName.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("$lessiertranscen$") || lower.contains("$forge$") || lower.contains("$minecraft$")) {
            return false;
        }
        for (String modId : targetModIds) {
            if (lower.contains("$" + modId + "$")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Surgical Layer-3 reinforced execution: disarms ONLY the target victim mod's Mixins woven into
     * vanilla/Forge classes (leaving all other mods' Mixins untouched) via 3-entry VOID / Pass-Through stubs.
     */
    static final int disarmTargetModMixinsPermanent(
            java.util.Collection<Class<?>> victimClasses, Set<Class<?>> modifiedHostsOut) {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED) {
            return 0;
        }
        Set<String> targetModIds = resolveTargetModIds(victimClasses);
        if (targetModIds.isEmpty()) {
            return 0;
        }
        Class<?>[] loaded = TranscenNative.loadedClasses();
        if (loaded == null || loaded.length == 0) {
            return 0;
        }
        long[] voidStubs = boot_AliceHotSpot.entryHookStubsFor('V', false);
        if (voidStubs == null || voidStubs.length < 3) {
            return 0;
        }
        int disarmed = 0;
        for (int i = 0; i < loaded.length; i++) {
            Class<?> host = loaded[i];
            if (host == null || host.isInterface() || host.isPrimitive() || host.isArray()) continue;
            String hostName = host.getName();
            if (!(hostName.startsWith("net.minecraft.")
                    || hostName.startsWith("com.mojang.")
                    || hostName.startsWith("net.minecraftforge."))) {
                continue;
            }
            if (hostName.startsWith("net.minecraftforge.lessiertranscen.")) continue;
            try {
                long[] methods = boot_AliceHotSpot.listMethods(host);
                boolean hostTouched = false;
                for (int m = 0; m < methods.length; m++) {
                    long methodPtr = methods[m];
                    if (methodPtr == 0L || HOOKED_ENTRY_METHODS.contains(methodPtr)) continue;
                    int acc = boot_AliceHotSpot.getMethodAccessFlags(methodPtr);
                    if ((acc & Modifier.ABSTRACT) != 0) continue;
                    String name = boot_AliceHotSpot.getMethodName(methodPtr);
                    if (name.isEmpty()) continue;
                    boolean isHandler = name.startsWith("handler$");
                    boolean isModifier = !isHandler && (name.startsWith("localvar$")
                            || name.startsWith("modify$")
                            || name.startsWith("modifyReturnValue$")
                            || name.startsWith("constant$"));
                    if (!isHandler && !isModifier) continue;
                    if (!matchesTargetModMixin(name, targetModIds)) continue;
                    String desc = boot_AliceHotSpot.getMethodDesc(methodPtr);
                    if (desc.isEmpty()) continue;
                    if (isHandler
                            && desc.endsWith(")V")
                            && desc.contains("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo")) {
                        if (hookThreeEntriesCustom(host, null, methodPtr, voidStubs[0], voidStubs[1], voidStubs[2])) {
                            disarmed++;
                            hostTouched = true;
                        }
                    } else if (isModifier) {
                        boolean isStatic = (acc & Modifier.STATIC) != 0;
                        long[] pt = tryBuildMixinPassThroughStub(name, desc, isStatic);
                        if (pt != null && hookThreeEntriesCustom(host, null, methodPtr, pt[0], pt[1], pt[2])) {
                            disarmed++;
                            hostTouched = true;
                        }
                    }
                }
                if (hostTouched && modifiedHostsOut != null) {
                    modifiedHostsOut.add(host);
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:410", ignored); 
            }
        }
        return disarmed;
    }

    /**
     * Layer-4 reinforced execution flush: single-safepoint batch deopt of all non-bootstrap callers
     * (evicting C2-inlined static foreign calls) followed by immediate + burst 3-entry re-stamping.
     */
    static final void flushReinforcedDeoptAndRestamp(java.util.Collection<Class<?>> newlyPatched) {
        Class<?>[] loaded = TranscenNative.loadedClasses();
        Set<Class<?>> modified = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Class<?>, Boolean>());
        if (newlyPatched != null) {
            for (Class<?> c : newlyPatched) {
                if (c != null) modified.add(c);
            }
        }
        Set<Class<?>> callers = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Class<?>, Boolean>());
        if (loaded != null) {
            for (int i = 0; i < loaded.length; i++) {
                Class<?> c = loaded[i];
                if (c != null && !c.isPrimitive() && !c.isArray() && c.getClassLoader() != null
                        && c != MethodDecompiler.class
                        && c != boot_AliceHotSpot.class
                        && !InterceptedWhitelist.isOwn(c)
                        && !modified.contains(c)) {
                    callers.add(c);
                }
            }
        }
        if (!modified.isEmpty() || !callers.isEmpty()) {
            MethodDecompiler.tryDecompileClassesBatch(modified, callers);
        }
        InterpreterDispatchHook.activateIfNeeded();
        restampAllReturnEntries();
        triggerEntryRestampBurst();
    }

    private static volatile boolean deathStubsResolved;
    private static volatile long deathStubFalse;
    private static volatile long deathStubTrue;
    private static volatile long deathStubZeroFloat;
    private static volatile long deathStubVoid;

    /** Virtual Method* targets installed ONLY into permanently banned foreign subclass vtables. */
    private static final class DeathVtableStubs
    {
        public boolean alwaysFalse() { return false; }
        public boolean alwaysTrue() { return true; }
        public float alwaysZeroFloat() { return 0.0F; }
        public void noopVoid() {}
    }

    private static final boolean ensureDeathVtableStubs()
    {
        if (deathStubsResolved)
        {
            return deathStubFalse != 0L && deathStubTrue != 0L;
        }
        synchronized (DeathVtableStubs.class)
        {
            if (deathStubsResolved)
            {
                return deathStubFalse != 0L && deathStubTrue != 0L;
            }
            try
            {
                // Force full class linking and c2i/i2c entry initialization before reading Method* pointers.
                DeathVtableStubs warmup = new DeathVtableStubs();
                if (warmup.alwaysFalse() || !warmup.alwaysTrue() || warmup.alwaysZeroFloat() != 0.0F)
                {
                    return false;
                }
                warmup.noopVoid();
                long[] methods = boot_AliceHotSpot.listMethods(DeathVtableStubs.class);
                for (long m : methods)
                {
                    if (m == 0L) continue;
                    String name = boot_AliceHotSpot.getMethodName(m);
                    String desc = boot_AliceHotSpot.getMethodDesc(m);
                    if ("alwaysFalse".equals(name) && "()Z".equals(desc))
                    {
                        boot_AliceHotSpot.antiOptimization(m);
                        deathStubFalse = m;
                    } else if ("alwaysTrue".equals(name) && "()Z".equals(desc))
                    {
                        boot_AliceHotSpot.antiOptimization(m);
                        deathStubTrue = m;
                    } else if ("alwaysZeroFloat".equals(name) && "()F".equals(desc))
                    {
                        boot_AliceHotSpot.antiOptimization(m);
                        deathStubZeroFloat = m;
                    } else if ("noopVoid".equals(name) && "()V".equals(desc))
                    {
                        boot_AliceHotSpot.antiOptimization(m);
                        deathStubVoid = m;
                    }
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:506", ignored); 
            }
            deathStubsResolved = true;
            return deathStubFalse != 0L && deathStubTrue != 0L;
        }
    }

    /** Identity/geometry/lookup getters that must keep returning real data so erasure & world cleanup work. */
    private static final Set<String> SAFE_ENTITY_GETTERS = Set.of(
            "getUUID", "m_20148_",
            "getStringUUID", "m_20149_",
            "getId", "m_19879_",
            "getType", "m_6095_",
            "level", "m_9236_",
            "getCommandSenderWorld", "m_20193_",
            "getServer", "m_20194_",
            "position", "m_20182_",
            "getX", "m_20185_",
            "getY", "m_20186_",
            "getZ", "m_20189_",
            "getYRot", "m_146908_",
            "getXRot", "m_146909_",
            "getDeltaMovement", "m_20184_",
            "getBoundingBox", "m_20191_",
            "getBoundingBoxForCulling", "m_6921_",
            "shouldRender", "m_6000_",
            "shouldRenderAtSqrDistance", "m_6783_",
            "getDimensions", "m_6972_",
            "getPose", "m_20089_",
            "getEyeHeight", "m_20192_",
            "getEyePosition", "m_146892_",
            "blockPosition", "m_20183_",
            "getOnPos", "m_20099_",
            "chunkPosition", "m_146902_",
            "getName", "m_7755_",
            "getDisplayName", "m_5446_",
            "getCustomName", "m_7770_",
            "hasCustomName", "m_8077_",
            "getTypeName", "m_5677_",
            "getEntityData", "m_20088_",
            "getAttributes", "m_21204_",
            "getAttribute", "m_21051_",
            "getMaxHealth", "m_21233_",
            "getCombatTracker", "m_21231_",
            "getPersistentData",
            "defineSynchedData", "m_8097_",
            "getAgeProperty", "m_7959_",
            "getShapeProperty", "m_7978_",
            "getStateDefinition", "m_49965_",
            "getShape", "m_5940_",
            "getCollisionShape", "m_5939_",
            "getOcclusionShape", "m_7952_",
            "getBlockSupportShape", "m_7947_",
            "getInteractionShape", "m_6079_",
            "getVisualShape", "m_5909_",
            "getFluidState", "m_5888_",
            "toString", "hashCode", "equals", "getClass"
    );

    static final boolean isSafeEntityGetter(String name)
    {
        return name != null && SAFE_ENTITY_GETTERS.contains(name);
    }

    private static final Set<String> TRUE_DEATH_METHODS = Set.of(
            "isDeadOrDying", "m_21224_",
            "isRemoved", "m_213877_"
    );

    /** Vanilla engine classes whose hijacked foreign subclasses must delegate virtual overrides back to super. */
    private static final Set<String> CORE_VANILLA_HOSTS = Set.of(
            "net.minecraft.client.Minecraft",
            "net.minecraft.client.renderer.GameRenderer",
            "net.minecraft.client.renderer.LevelRenderer",
            "net.minecraft.client.renderer.ItemInHandRenderer",
            "net.minecraft.client.renderer.entity.EntityRenderDispatcher",
            "net.minecraft.client.renderer.entity.ItemRenderer",
            "net.minecraft.client.renderer.block.BlockRenderDispatcher",
            "net.minecraft.client.gui.Gui",
            "net.minecraftforge.client.gui.overlay.ForgeGui",
            "net.minecraft.client.gui.GuiGraphics",
            "net.minecraft.client.gui.screens.Screen",
            "net.minecraft.client.MouseHandler",
            "net.minecraft.client.KeyboardHandler",
            "net.minecraft.client.multiplayer.MultiPlayerGameMode",
            "net.minecraft.client.multiplayer.ClientLevel",
            "net.minecraft.client.multiplayer.ClientPacketListener",
            "net.minecraft.client.player.LocalPlayer",
            "net.minecraft.client.particle.ParticleEngine",
            "net.minecraft.client.sounds.SoundManager",
            "net.minecraft.client.sounds.SoundEngine",
            "com.mojang.blaze3d.platform.Window",
            "com.mojang.blaze3d.pipeline.RenderTarget",
            "com.mojang.blaze3d.pipeline.MainTarget",
            "com.mojang.blaze3d.vertex.BufferBuilder",
            "net.minecraft.server.MinecraftServer",
            "net.minecraft.server.dedicated.DedicatedServer",
            "net.minecraft.client.server.IntegratedServer",
            "net.minecraft.server.players.PlayerList",
            "net.minecraft.client.server.IntegratedPlayerList",
            "net.minecraft.server.level.ServerLevel",
            "net.minecraft.server.level.ServerPlayer",
            "net.minecraft.server.level.ServerPlayerGameMode",
            "net.minecraft.server.level.ServerChunkCache",
            "net.minecraft.server.level.ChunkMap",
            "net.minecraft.server.network.ServerGamePacketListenerImpl",
            "net.minecraft.world.level.Level",
            "net.minecraft.world.level.entity.PersistentEntitySectionManager",
            "net.minecraft.world.level.entity.TransientEntitySectionManager",
            "net.minecraft.world.level.entity.EntityLookup",
            "net.minecraft.world.level.entity.EntitySectionStorage",
            "net.minecraft.world.level.entity.EntityTickList",
            "net.minecraft.world.level.entity.LevelEntityGetterAdapter"
    );

    private static final boolean isCoreVanillaHost(Class<?> cls) {
        return cls != null && CORE_VANILLA_HOSTS.contains(cls.getName());
    }

    private static final boolean IS_X64 = detectX64();

    private static final boolean detectX64() {
        String arch = System.getProperty("os.arch", "").toLowerCase(java.util.Locale.ROOT);
        return arch.contains("amd64") || arch.contains("x86_64");
    }

    private static final boolean hasAnyCompiledMethod(List<long[]> items) {
        for (int i = 0; i < items.size(); i++) {
            if (MethodDecompiler.hasCompiledCode(items.get(i)[0])) {
                return true;
            }
        }
        return false;
    }

    private static final void drainCompiledMethods(Class<?> cls, Class<?> safeSuper, List<long[]> items, boolean hadVtable) {
        boolean flushed;
        if (hadVtable) {
            flushed = MethodDecompiler.tryDecompileHierarchy(cls, safeSuper, false);
        } else {
            flushed = MethodDecompiler.tryDecompile(cls);
        }
        if (!flushed || !hasAnyCompiledMethod(items)) {
            return;
        }
        Thread.yield();
        if (hasAnyCompiledMethod(items)) {
            MethodDecompiler.tryDecompile(cls);
        }
    }

    private static final byte[] earlyReturnVepStub(String desc, boolean returnTrueBool) {
        if (desc == null) {
            return null;
        }
        int close = desc.indexOf(')');
        if (close < 0 || close + 1 >= desc.length()) {
            return null;
        }
        char ret = desc.charAt(close + 1);
        switch (ret) {
            case 'V':
                return new byte[]{(byte) 0xC3};
            case 'Z':
                if (returnTrueBool) {
                    return new byte[]{(byte) 0xB8, 0x01, 0x00, 0x00, 0x00, (byte) 0xC3};
                }
                return new byte[]{0x31, (byte) 0xC0, (byte) 0xC3};
            case 'B':
            case 'C':
            case 'S':
            case 'I':
            case 'J':
            case 'L':
            case '[':
                return new byte[]{0x31, (byte) 0xC0, (byte) 0xC3};
            case 'F':
                return new byte[]{0x0F, 0x57, (byte) 0xC0, (byte) 0xC3};
            case 'D':
                return new byte[]{0x66, 0x0F, 0x57, (byte) 0xC0, (byte) 0xC3};
            default:
                return null;
        }
    }

    private static final Object[] patchLiveNMethodFallback(long method, String desc, boolean returnTrueBool) {
        if (!IS_X64 || !boot_AliceHotSpot.isValidMethodPtr(method) || boot_AliceHotSpot.Method_code_offset <= 0L) {
            return null;
        }
        long nmethod = UNSAFE.getLong(method + boot_AliceHotSpot.Method_code_offset);
        if (!boot_AliceHotSpot.isValidLiveNMethod(nmethod, method)) {
            return null;
        }
        byte[] stub = earlyReturnVepStub(desc, returnTrueBool);
        if (stub == null || stub.length == 0) {
            return null;
        }
        long uep = boot_AliceHotSpot.nmethod_entry_point_offset > 0L
                ? UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_entry_point_offset) : 0L;
        byte[] origUep = null;
        if (uep > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(uep)) {
            origUep = boot_AliceHotSpot.readBytes(uep, stub.length);
            boot_AliceHotSpot.putBytes(uep, stub);
        } else {
            uep = 0L;
        }
        long vep = boot_AliceHotSpot.nmethod_verified_entry_point_offset > 0L
                ? UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_verified_entry_point_offset) : 0L;
        byte[] origVep = null;
        if (vep > 0x10000L && vep != uep && boot_AliceHotSpot.isInsideCodeCache(vep)) {
            origVep = boot_AliceHotSpot.readBytes(vep, stub.length);
            boot_AliceHotSpot.putBytes(vep, stub);
        } else {
            vep = 0L;
        }
        UNSAFE.fullFence();
        if (uep == 0L && vep == 0L) {
            return null;
        }
        return new Object[]{Long.valueOf(uep), origUep, Long.valueOf(vep), origVep};
    }

    private static final void restoreLiveNMethodEntry(MethodPatchRecord methodPatch) {
        if (!IS_X64 || methodPatch == null || boot_AliceHotSpot.Method_code_offset <= 0L
                || !boot_AliceHotSpot.isValidMethodPtr(methodPatch.method)) {
            return;
        }
        long uepAddr = methodPatch.uepAddr;
        byte[] origUep = methodPatch.origUepBytes;
        long vepAddr = methodPatch.vepAddr;
        byte[] origVep = methodPatch.origVepBytes;
        if ((uepAddr == 0L || origUep == null) && (vepAddr == 0L || origVep == null)) {
            return;
        }
        long nmethod = UNSAFE.getLong(methodPatch.method + boot_AliceHotSpot.Method_code_offset);
        if (!boot_AliceHotSpot.isValidLiveNMethod(nmethod, methodPatch.method)) {
            return;
        }
        boolean restoredAny = false;
        if (uepAddr != 0L && origUep != null && boot_AliceHotSpot.nmethod_entry_point_offset > 0L) {
            long curUep = UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_entry_point_offset);
            if (curUep == uepAddr && boot_AliceHotSpot.isInsideCodeCache(uepAddr)) {
                boot_AliceHotSpot.putBytes(uepAddr, origUep);
                restoredAny = true;
            }
        }
        if (vepAddr != 0L && origVep != null && boot_AliceHotSpot.nmethod_verified_entry_point_offset > 0L) {
            long curVep = UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_verified_entry_point_offset);
            if (curVep == vepAddr && boot_AliceHotSpot.isInsideCodeCache(vepAddr)) {
                boot_AliceHotSpot.putBytes(vepAddr, origVep);
                restoredAny = true;
            }
        }
        if (restoredAny) {
            UNSAFE.fullFence();
        }
    }

    public static final boolean SUPPORTED = boot_AliceHotSpot.Method_constMethod_offset > 0
            && boot_AliceHotSpot.ConstMethod_SIZE > 0
            && boot_AliceHotSpot.ConstMethod_code_size_offset > 0;

    /** Permanently early-returns a single target method via Unsafe ConstMethod bytecode patch (no Mixin, JIT-inlinable). */
    static final boolean neuterSpecificMethod(Class<?> cls, String methodName, String desc, byte[] patch) {
        if (cls == null || methodName == null || patch == null || !SUPPORTED) {
            return false;
        }
        return neuterSpecificMethodsBatch(
                cls,
                java.util.Collections.singletonList(methodName),
                java.util.Collections.singletonList(desc),
                java.util.Collections.singletonList(patch)) > 0;
    }

    /**
     * Permanently early-returns a batch of target methods on {@code cls} with at most ONE initial
     * {@code retransformDeopt(cls)} before reading live {@code Method*} pointers, preventing
     * repeated {@code RedefineClasses} from freeing Metaspace {@code Method*} blocks mid-scan or
     * reverting earlier in-place {@code ConstMethod} patches via HotSpot's {@code _cached_class_file}.
     */
    static final int neuterSpecificMethodsBatch(
            Class<?> cls,
            List<String> methodNames,
            List<String> descs,
            List<byte[]> patches) {
        if (cls == null || methodNames == null || patches == null || methodNames.isEmpty()
                || methodNames.size() != patches.size() || !SUPPORTED) {
            return 0;
        }
        try {
            int reqCount = methodNames.size();
            boolean needsPatch = false;
            long[] probeMethods = boot_AliceHotSpot.listMethods(cls);
            for (int m = 0; m < probeMethods.length && !needsPatch; m++) {
                long methodPtr = probeMethods[m];
                if (methodPtr == 0L) {
                    continue;
                }
                String curName = boot_AliceHotSpot.getMethodName(methodPtr);
                if (curName.isEmpty()) {
                    continue;
                }
                String curDesc = null;
                for (int r = 0; r < reqCount; r++) {
                    String wantedName = methodNames.get(r);
                    byte[] wantedPatch = patches.get(r);
                    if (wantedName == null || wantedPatch == null || !wantedName.equals(curName)) {
                        continue;
                    }
                    String wantedDesc = (descs != null && r < descs.size()) ? descs.get(r) : null;
                    if (wantedDesc != null) {
                        if (curDesc == null) {
                            curDesc = boot_AliceHotSpot.getMethodDesc(methodPtr);
                        }
                        if (!wantedDesc.equals(curDesc)) {
                            continue;
                        }
                    }
                    long cm = UNSAFE.getAddress(methodPtr + boot_AliceHotSpot.Method_constMethod_offset);
                    if (cm > 0x10000L && !PATCHED_CONST_METHODS.contains(cm)) {
                        needsPatch = true;
                        break;
                    }
                }
            }
            if (!needsPatch) {
                return 0;
            }
            boolean retransformed = false;
            if (!RETRANSFORMED_DEOPT_ONCE.contains(cls)) {
                synchronized (RETRANSFORM_LOCK) {
                    if (!RETRANSFORMED_DEOPT_ONCE.contains(cls)) {
                        retransformed = TranscenPatch.retransformDeopt(cls);
                        if (retransformed) {
                            RETRANSFORMED_DEOPT_ONCE.add(cls);
                        }
                    }
                }
            }
            ClassPatchRecord rec = getOrCreatePatchRecord(cls);
            rec.lastNeuteredAtMs = System.currentTimeMillis();
            rec.permanent = true;
            List<long[]> targets = new ArrayList<long[]>(reqCount);
            List<String> targetDescs = new ArrayList<String>(reqCount);
            List<byte[]> targetPatches = new ArrayList<byte[]>(reqCount);
            synchronized (rec) {
                long[] methods = boot_AliceHotSpot.listMethods(cls);
                for (int m = 0; m < methods.length; m++) {
                    long methodPtr = methods[m];
                    if (methodPtr == 0L) {
                        continue;
                    }
                    String curName = boot_AliceHotSpot.getMethodName(methodPtr);
                    if (curName.isEmpty()) {
                        continue;
                    }
                    String curDesc = null;
                    byte[] matchedPatch = null;
                    for (int r = 0; r < reqCount; r++) {
                        String wantedName = methodNames.get(r);
                        byte[] wantedPatch = patches.get(r);
                        if (wantedName == null || wantedPatch == null || !wantedName.equals(curName)) {
                            continue;
                        }
                        String wantedDesc = (descs != null && r < descs.size()) ? descs.get(r) : null;
                        if (curDesc == null) {
                            curDesc = boot_AliceHotSpot.getMethodDesc(methodPtr);
                        }
                        if (wantedDesc != null && !wantedDesc.equals(curDesc)) {
                            continue;
                        }
                        matchedPatch = wantedPatch;
                        break;
                    }
                    if (matchedPatch == null) {
                        continue;
                    }
                    long constMethod = UNSAFE.getAddress(methodPtr + boot_AliceHotSpot.Method_constMethod_offset);
                    if (constMethod <= 0x10000L || PATCHED_CONST_METHODS.contains(constMethod)) {
                        continue;
                    }
                    long bcAddr = boot_AliceHotSpot.getBytecodeAddress(constMethod);
                    int codeSize = boot_AliceHotSpot.getCodeSize(constMethod);
                    if (bcAddr == 0L || codeSize < matchedPatch.length) {
                        continue;
                    }
                    int origAcc = boot_AliceHotSpot.getMethodAccessFlags(methodPtr);
                    boot_AliceHotSpot.antiOptimization(methodPtr);
                    targets.add(new long[]{methodPtr, constMethod, bcAddr, origAcc});
                    targetDescs.add(curDesc != null ? curDesc : "");
                    targetPatches.add(matchedPatch);
                }
            }
            if (targets.isEmpty()) {
                return 0;
            }
            if (!retransformed || hasAnyCompiledMethod(targets)) {
                drainCompiledMethods(cls, null, targets, false);
            }
            int patchedCount = 0;
            boolean needPostDeopt = false;
            synchronized (rec) {
                boolean patchedLiveFallback = false;
                for (int i = 0; i < targets.size(); i++) {
                    long[] target = targets.get(i);
                    if (MethodDecompiler.hasCompiledCode(target[0])) {
                        patchLiveNMethodFallback(target[0], targetDescs.get(i), false);
                        patchedLiveFallback = true;
                    }
                }
                if (patchedLiveFallback) {
                    UNSAFE.fullFence();
                    Thread.yield();
                }
                for (int i = 0; i < targets.size(); i++) {
                    long[] target = targets.get(i);
                    boolean stillCompiled = MethodDecompiler.hasCompiledCode(target[0]);
                    byte[] aligned = alignedPatchBytes(target[2], boot_AliceHotSpot.getCodeSize(target[1]), targetPatches.get(i));
                    boot_AliceHotSpot.putBytes(target[2], aligned);
                    UNSAFE.fullFence();
                    PATCHED_CONST_METHODS.add(target[1]);
                    patchedCount++;
                    if (stillCompiled) {
                        needPostDeopt = true;
                    } else {
                        boot_AliceHotSpot.restoreMethodCompilable(target[0], (int) target[3]);
                    }
                }
            }
            if (needPostDeopt) {
                MethodDecompiler.tryDecompile(cls);
            }
            return patchedCount;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:911", ignored); 
            return 0;
        }
    }

    static final void neuterKakikuHotspots(Class<?>[] loaded)
    {
        if (!SUPPORTED || loaded == null) return;
        for (Class<?> loadedClass : loaded)
        {
            if (loadedClass != null && "kakiku.pig2mod.MyHelper".equals(loadedClass.getName()))
            {
                neuterSpecificMethod(loadedClass, "onEntityJoinWorld", null, new byte[]{(byte) 0xB1});
                return;
            }
        }
    }

    static final void neuterKakikuHotspots(ClassLoader loader)
    {
        if (!SUPPORTED) return;
        for (ClassLoader currentLoader = loader != null ? loader : ConstMethodPatcher.class.getClassLoader(); currentLoader != null; currentLoader = currentLoader.getParent())
        {
            Class<?> helper = boot_AliceHotSpot.findLoadedClass(currentLoader, "kakiku.pig2mod.MyHelper");
            if (helper != null)
            {
                neuterSpecificMethod(helper, "onEntityJoinWorld", null, new byte[]{(byte) 0xB1});
                return;
            }
        }
    }

    public static final boolean VTABLE_SUPPORTED = boot_AliceHotSpot.InstanceKlass_SIZE > 0
            && boot_AliceHotSpot.Klass_vtable_len_offset > 0
            && boot_AliceHotSpot.vtableEntry_SIZE > 0;

    private ConstMethodPatcher()
    {}

    static final boolean isClassNeutered(Class<?> cls)
    {
        if (cls == null || PATCHED_CLASSES.isEmpty()) return false;
        for (Class<?> cur = cls; cur != null && !isProtectedOrVanilla(cur); cur = cur.getSuperclass())
        {
            if (PATCHED_CLASSES.containsKey(cur)) return true;
        }
        return false;
    }

    private static final boolean isClassPermanentlyNeutered(Class<?> cls)
    {
        if (cls == null || PATCHED_CLASSES.isEmpty()) return false;
        for (Class<?> cur = cls; cur != null && !isProtectedOrVanilla(cur); cur = cur.getSuperclass())
        {
            ClassPatchRecord rec = PATCHED_CLASSES.get(cur);
            if (rec != null && rec.permanent) return true;
        }
        return false;
    }

    static final String entityTypeKeyOf(net.minecraft.world.entity.Entity entity)
    {
        if (entity == null) return null;
        try
        {
            net.minecraft.world.entity.EntityType<?> type = entity.getType();
            if (type == null) return null;
            net.minecraft.resources.ResourceLocation key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(type);
            if (key != null) return key.toString();
            return type.toString();
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:981", ignored); 
            return null;
        }
    }

    private static final void banEntityTypePermanent(net.minecraft.world.entity.Entity entity)
    {
        if (entity == null || AvatarAbsoluteDamageClass.transcenIgnored(entity)
                || TranscenHiddenEntities.isAvatar(entity)
                || InterceptedWhitelist.isOwn(entity.getClass()))
        {
            return;
        }
        String key = entityTypeKeyOf(entity);
        if (key != null && !key.isEmpty() && !"minecraft:player".equals(key) && !key.startsWith("lessiertranscen:"))
        {
            BANNED_ENTITY_TYPE_IDS.add(key);
        }
    }

    static final void banEntityTypeIdsPermanent(java.util.Collection<String> typeIds)
    {
        if (typeIds == null || typeIds.isEmpty()) return;
        for (String key : typeIds)
        {
            if (key != null && !key.isEmpty() && !"minecraft:player".equals(key) && !key.startsWith("lessiertranscen:"))
            {
                BANNED_ENTITY_TYPE_IDS.add(key);
            }
        }
    }

    static final boolean hasPermanentBans()
    {
        return !BANNED_ENTITY_TYPE_IDS.isEmpty() || !PATCHED_CLASSES.isEmpty();
    }

    static final boolean isEntityPermanentlyBanned(Object candidate)
    {
        if (PATCHED_CLASSES.isEmpty() && BANNED_ENTITY_TYPE_IDS.isEmpty()) return false;
        if (!(candidate instanceof net.minecraft.world.entity.Entity)) return false;
        net.minecraft.world.entity.Entity entity = (net.minecraft.world.entity.Entity) candidate;
        if (AvatarAbsoluteDamageClass.transcenIgnored(entity)
                || TranscenHiddenEntities.isAvatar(entity)
                || InterceptedWhitelist.isOwn(entity.getClass()))
        {
            return false;
        }
        if (isClassPermanentlyNeutered(entity.getClass())) return true;
        if (!BANNED_ENTITY_TYPE_IDS.isEmpty())
        {
            String key = entityTypeKeyOf(entity);
            if (key != null && BANNED_ENTITY_TYPE_IDS.contains(key)) return true;
        }
        return false;
    }

    private static final List<Class<?>> collectForeignHierarchyTopDown(Class<?> cls) {
        List<Class<?>> chain = new ArrayList<>(4);
        for (Class<?> cur = cls; cur != null && !isProtectedOrVanilla(cur); cur = cur.getSuperclass()) {
            chain.add(cur);
        }
        java.util.Collections.reverse(chain);
        return chain;
    }

    /**
     * Primary reversible neutering for ANY third-party mod entity class (hidden OR regular) and its
     * non-vanilla superclasses (processed superclass-first to keep vtable pointers fresh).
     */
    static final int neuterEntityClass(Class<?> cls) {
        if (cls == null || !SUPPORTED) {
            return 0;
        }
        int total = 0;
        List<Class<?>> chain = collectForeignHierarchyTopDown(cls);
        for (int i = 0; i < chain.size(); i++) {
            total += neuterSingleClassInternal(chain.get(i), true, false, false, false);
        }
        return total;
    }

    /**
     * Permanent reinforced-execution neutering for an entity class hierarchy: never auto-restores
     * after 1s, and omits the no-JIT {@code antiOptimization} flags so HotSpot C1/C2 can freely
     * JIT-compile and inline the emptied early-return methods.
     */
    static final int neuterEntityClassPermanent(Class<?> cls) {
        return neuterEntityClassPermanent(cls, false);
    }

    static final int neuterEntityClassPermanent(Class<?> cls, boolean disarmNatives) {
        if (cls == null || !SUPPORTED) {
            return 0;
        }
        int total = 0;
        List<Class<?>> chain = collectForeignHierarchyTopDown(cls);
        for (int i = 0; i < chain.size(); i++) {
            total += neuterSingleClassInternal(chain.get(i), true, disarmNatives, false, true);
        }
        return total;
    }

    static final void neuterLoadedClassesByNamePermanent(List<String> classNames) {
        if (!SUPPORTED || classNames == null || classNames.isEmpty()) {
            return;
        }
        java.util.HashSet<String> wanted = new java.util.HashSet<String>(classNames);
        java.util.HashSet<String> wantedHiddenBases = null;
        for (int i = 0; i < classNames.size(); i++) {
            String n = classNames.get(i);
            int slash = n == null ? -1 : n.indexOf('/');
            if (slash > 0) {
                if (wantedHiddenBases == null) wantedHiddenBases = new java.util.HashSet<String>(4);
                wantedHiddenBases.add(n.substring(0, slash));
            }
        }
        Class<?>[] loaded = TranscenNative.loadedClasses();
        if (loaded == null) {
            return;
        }
        List<Class<?>> matched = new ArrayList<>();
        for (int i = 0; i < loaded.length; i++) {
            Class<?> c = loaded[i];
            if (c == null) continue;
            String cn = c.getName();
            boolean hit = wanted.contains(cn);
            if (!hit && wantedHiddenBases != null) {
                int slash = cn.indexOf('/');
                if (slash > 0 && wantedHiddenBases.contains(cn.substring(0, slash))) {
                    hit = true;
                }
            }
            if (hit && !AvatarAbsoluteKillClass.isVanillaPlayerOrUiHookClass(c)) {
                neuterEntityClassPermanent(c, true);
                matched.add(c);
            }
        }
        if (!matched.isEmpty()) {
            Set<Class<?>> modified = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Class<?>, Boolean>());
            modified.addAll(matched);
            disarmTargetModMixinsPermanent(matched, modified);
            flushReinforcedDeoptAndRestamp(modified);
        }
    }

    /**
     * Neutering for any foreign class during active {@code allReturn} (processed superclass-first),
     * additionally disarming foreign {@code native} JNI entry points via {@code boot_AliceHotSpot.setNativePointer}.
     */
    static final class DeferredBytecodeBatch {
        final ClassPatchRecord rec;
        final Class<?> cls;
        final List<long[]> pendingBytecodes;
        final List<String> pendingDescs;

        DeferredBytecodeBatch(
                ClassPatchRecord rec,
                Class<?> cls,
                List<long[]> pendingBytecodes,
                List<String> pendingDescs) {
            this.rec = rec;
            this.cls = cls;
            this.pendingBytecodes = pendingBytecodes;
            this.pendingDescs = pendingDescs;
        }
    }

    static final int neuterForeignClass(Class<?> cls) {
        return neuterForeignClass(cls, null);
    }

    static final int neuterForeignClass(Class<?> cls, Set<Class<?>> batchDeoptTargets) {
        return neuterForeignClassDeferred(cls, batchDeoptTargets, null);
    }

    static final int neuterForeignClassDeferred(
            Class<?> cls,
            Set<Class<?>> batchDeoptTargets,
            List<DeferredBytecodeBatch> deferredBytecodes) {
        if (cls == null || !SUPPORTED) {
            return 0;
        }
        if (isProtectedOrVanilla(cls)) {
            return 0;
        }
        int total = 0;
        boolean disarmNatives = AllReturnClass.transcenActive;
        List<Class<?>> chain = collectForeignHierarchyTopDown(cls);
        for (int i = 0; i < chain.size(); i++) {
            total += neuterSingleClassInternal(chain.get(i), true, disarmNatives, true, true, batchDeoptTargets, deferredBytecodes);
        }
        return total;
    }

    /**
     * Commits deferred BCI-0 early-return bytecode writes AFTER a shared batch {@code VM_Deoptimize}
     * safepoint has invalidated all compiled callees and callers. Any method that somehow still retains
     * a live compiled {@code nmethod} is skipped so {@code ConstMethod} bytecode is never mutated while
     * C1/C2 frames or inline sites could still resolve {@code Bytecode_invoke} against it (its 3-entry
     * CodeCache hook is already active).
     */
    static final int commitDeferredBytecodes(List<DeferredBytecodeBatch> batches, boolean deoptFlushed) {
        if (batches == null || batches.isEmpty() || !SUPPORTED) {
            return 0;
        }
        int patched = 0;
        for (int b = 0; b < batches.size(); b++) {
            DeferredBytecodeBatch batch = batches.get(b);
            if (batch == null || batch.rec == null || batch.pendingBytecodes == null || batch.pendingBytecodes.isEmpty()) {
                continue;
            }
            synchronized (batch.rec) {
                try {
                    for (int i = 0; i < batch.pendingBytecodes.size(); i++) {
                        long[] item = batch.pendingBytecodes.get(i);
                        String desc = batch.pendingDescs.get(i);
                        boolean returnTrue = item[2] != 0L;
                        if (!deoptFlushed || MethodDecompiler.hasCompiledCode(item[0])) {
                            if (MethodDecompiler.hasCompiledCode(item[0])
                                    && patchLiveNMethodFallback(item[0], desc, returnTrue) != null) {
                                patched++;
                            }
                            continue;
                        }
                        if (neuterMethodPtr(batch.rec, item[0], desc, (int) item[1], returnTrue, null, null)) {
                            patched++;
                        }
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:commitDeferredBytecodes", ignored);
                }
            }
        }
        return patched;
    }

    /**
     * Reversible HotSpot vtable/itable superclass fallback for Object-returning overrides on any
     * loaded foreign class during {@code allReturn} (zero JVMTI, zero bytecode mutation).
     * Pass {@code deferDeopt = true} when batching many classes, then call
     * {@link MethodDecompiler#tryDecompileClassesBatch(java.util.Collection, boolean)} once.
     */
    private static final ClassPatchRecord getOrCreatePatchRecord(Class<?> cls)
    {
        ClassPatchRecord existing = PATCHED_CLASSES.get(cls);
        if (existing != null) return existing;
        ClassPatchRecord created = new ClassPatchRecord();
        ClassPatchRecord raced = PATCHED_CLASSES.putIfAbsent(cls, created);
        return raced != null ? raced : created;
    }

    static final int neuterForeignVtableObjects(Class<?> cls, boolean deferDeopt)
    {
        if (cls == null || !VTABLE_SUPPORTED) return 0;
        if (cls.isInterface() || cls.isPrimitive() || cls.isArray()) return 0;
        if (isProtectedOrVanilla(cls)) return 0;
        ClassPatchRecord rec = getOrCreatePatchRecord(cls);
        rec.lastNeuteredAtMs = System.currentTimeMillis();
        rec.fromAllReturn = true;
        rec.permanent = true;
        int patched = 0;
        synchronized (rec)
        {
            try
            {
                Class<?> safeSuper = findNearestSafeSuperclass(cls);
                if (safeSuper != null)
                {
                    patched = neuterVtableObjectOverridesInternal(rec, cls, safeSuper, true);
                    if (patched > 0 && !deferDeopt)
                    {
                        decompileHierarchy(cls, safeSuper);
                    }
                }
                if (patched == 0 && rec.methods.isEmpty() && rec.natives.isEmpty() && rec.vtableSlots.isEmpty())
                {
                    PATCHED_CLASSES.remove(cls, rec);
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1171", ignored); 
            }
        }
        return patched;
    }

    /** Restores a previously neutered entity class (and its non-vanilla superclasses) for fresh spawns. */
    static final int restoreClass(Class<?> cls)
    {
        if (cls == null || PATCHED_CLASSES.isEmpty()) return 0;
        int restored = 0;
        for (Class<?> cur = cls; cur != null && !isProtectedOrVanilla(cur); cur = cur.getSuperclass())
        {
            restored += restoreSingleClass(cur, false);
        }
        return restored;
    }

    /** Restores non-permanent patched classes (e.g. on world unload / server stop); allReturn patches are permanent. */
    static final void restoreAll() {
        List<Class<?>> vtableRestored = new ArrayList<>();
        for (Map.Entry<Class<?>, ClassPatchRecord> entry : new ArrayList<>(PATCHED_CLASSES.entrySet())) {
            ClassPatchRecord rec = entry.getValue();
            if (rec.permanent || rec.fromAllReturn) {
                continue;
            }
            boolean hadVtable = !rec.vtableSlots.isEmpty() || !rec.methods.isEmpty();
            int restoredCount = restoreSingleClass(entry.getKey(), true);
            if (restoredCount > 0 && hadVtable) {
                vtableRestored.add(entry.getKey());
            }
        }
        if (!vtableRestored.isEmpty()) {
            MethodDecompiler.tryDecompileClassesBatch(vtableRestored, true);
            for (Class<?> restoredClass : vtableRestored) {
                MethodDecompiler.resetClass(restoredClass);
            }
        }
        restoreDanglingNativePointers();
    }

    /**
     * Periodic zero-cost auto-restore check: restores temporary entity-kill classes after delay
     * once no pending death/annihilation instances remain. Permanent / allReturn patches never restore.
     */
    static final void tickAutoRestore() {
        if (PATCHED_CLASSES.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastAutoRestoreCheckMs < 400L) {
            return;
        }
        lastAutoRestoreCheckMs = now;
        for (Map.Entry<Class<?>, ClassPatchRecord> entry : new ArrayList<>(PATCHED_CLASSES.entrySet())) {
            Class<?> cls = entry.getKey();
            ClassPatchRecord rec = entry.getValue();
            if (rec.permanent || rec.fromAllReturn) {
                continue;
            }
            if (now - rec.lastNeuteredAtMs < AUTO_RESTORE_DELAY_MS) {
                continue;
            }
            if (TranscenAnnihilation.hasPendingOfClass(cls) || AvatarAbsoluteDamageClass.hasPendingOfClass(cls)) {
                rec.lastNeuteredAtMs = now;
                continue;
            }
            restoreSingleClass(cls, false);
        }
    }

    private static final int restoreSingleClass(Class<?> cls, boolean deferDeopt)
    {
        ClassPatchRecord existing = PATCHED_CLASSES.get(cls);
        if (existing != null && existing.permanent) return 0;
        ClassPatchRecord rec = PATCHED_CLASSES.remove(cls);
        if (rec == null) return 0;
        if (rec.permanent)
        {
            PATCHED_CLASSES.putIfAbsent(cls, rec);
            return 0;
        }
        int restored = 0;
        boolean needHierarchyDeopt = false;
        Class<?> safeSuper = null;
        synchronized (rec) {
            boolean hadMethods = !rec.methods.isEmpty();
            for (MethodPatchRecord methodPatch : rec.methods) {
                try {
                    boot_AliceHotSpot.putBytes(methodPatch.bcAddr, methodPatch.origBytecode);
                    UNSAFE.fullFence();
                    if (methodPatch.origI2iEntry != 0L
                            && methodPatch.origFromInterpEntry != 0L
                            && methodPatch.origFromCompiledEntry != 0L
                            && !HOOKED_ENTRY_METHODS.contains(methodPatch.method)
                            && boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED) {
                        UNSAFE.putLong(methodPatch.method + boot_AliceHotSpot.Method_i2i_entry_offset, methodPatch.origI2iEntry);
                        UNSAFE.putLong(methodPatch.method + boot_AliceHotSpot.Method_from_interpreted_entry_offset, methodPatch.origFromInterpEntry);
                        UNSAFE.putLong(methodPatch.method + boot_AliceHotSpot.Method_from_compiled_entry_offset, methodPatch.origFromCompiledEntry);
                        UNSAFE.fullFence();
                        REVERSIBLE_HOOKED_ENTRIES.remove(methodPatch.method);
                    }
                    boot_AliceHotSpot.restoreMethodCompilable(methodPatch.method, methodPatch.origAccessFlags);
                    restoreLiveNMethodEntry(methodPatch);
                    PATCHED_CONST_METHODS.remove(methodPatch.constMethod);
                    restored++;
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1278", ignored); 
                }
            }
            rec.methods.clear();
            for (NativePatchRecord nativePatch : rec.natives) {
                try {
                    if (nativePatch.method != 0L && nativePatch.origNativePtr != 0L) {
                        boot_AliceHotSpot.setNativePointer(nativePatch.method, nativePatch.origNativePtr);
                    }
                    ORIGINAL_NATIVE_POINTERS.remove(nativePatch.method);
                    restored++;
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1289", ignored); 
                }
            }
            rec.natives.clear();
            boolean hadVtable = !rec.vtableSlots.isEmpty();
            for (VtablePatchRecord vtablePatch : rec.vtableSlots) {
                try {
                    if (vtablePatch.slotAddr != 0L) {
                        long liveMethod = findCurrentVirtualMethod(cls, vtablePatch.name, vtablePatch.desc);
                        long restoreTarget = liveMethod != 0L ? liveMethod : vtablePatch.origMethod;
                        if (restoreTarget != 0L) {
                            boot_AliceHotSpot.setMethodAtSlot(vtablePatch.slotAddr, restoreTarget);
                        }
                    }
                    PATCHED_VTABLE_SLOTS.remove(vtablePatch.slotAddr);
                    restored++;
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1305", ignored); 
                }
            }
            rec.vtableSlots.clear();
            MethodDecompiler.resetClass(cls);
            if (!deferDeopt && (hadMethods || hadVtable)) {
                safeSuper = findNearestSafeSuperclass(cls);
                needHierarchyDeopt = true;
            }
        }
        if (needHierarchyDeopt) {
            MethodDecompiler.tryDecompileHierarchy(cls, safeSuper, true);
            resetHierarchy(cls, safeSuper);
        }
        return restored;
    }

    private static final void restoreDanglingNativePointers()
    {
        if (ORIGINAL_NATIVE_POINTERS.isEmpty()) return;
        for (java.util.Iterator<Map.Entry<Long, Long>> iterator = ORIGINAL_NATIVE_POINTERS.entrySet().iterator(); iterator.hasNext(); )
        {
            Map.Entry<Long, Long> entry = iterator.next();
            long method = entry.getKey();
            long original = entry.getValue();
            if (method != 0L && original != 0L)
            {
                boot_AliceHotSpot.setNativePointer(method, original);
            }
            iterator.remove();
        }
    }

    private static final boolean isProtectedOrVanilla(Class<?> cls)
    {
        if (cls == null) return true;
        return InterceptedWhitelist.isTrustedOrOwn(cls) || AllReturnClass.transcenVisualLibrary(cls.getName());
    }

    private static final int neuterSingleClassInternal(
            Class<?> cls,
            boolean entitySafeMode,
            boolean disarmNativeMethods,
            boolean markAllReturn,
            boolean permanent) {
        return neuterSingleClassInternal(cls, entitySafeMode, disarmNativeMethods, markAllReturn, permanent, null);
    }

    private static final int neuterSingleClassInternal(
            Class<?> cls,
            boolean entitySafeMode,
            boolean disarmNativeMethods,
            boolean markAllReturn,
            boolean permanent,
            Set<Class<?>> batchDeoptTargets) {
        return neuterSingleClassInternal(
                cls, entitySafeMode, disarmNativeMethods, markAllReturn, permanent, batchDeoptTargets, null);
    }

    private static final int neuterSingleClassInternal(
            Class<?> cls,
            boolean entitySafeMode,
            boolean disarmNativeMethods,
            boolean markAllReturn,
            boolean permanent,
            Set<Class<?>> batchDeoptTargets,
            List<DeferredBytecodeBatch> deferredBytecodes) {
        ClassPatchRecord rec = getOrCreatePatchRecord(cls);
        rec.lastNeuteredAtMs = System.currentTimeMillis();
        if (markAllReturn) {
            rec.fromAllReturn = true;
        }
        boolean upgradedToPermanent = false;
        if (permanent && !rec.permanent) {
            rec.permanent = true;
            upgradedToPermanent = true;
        }
        int patched = 0;
        boolean usePermanentEntryHook = markAllReturn || permanent;
        List<long[]> pendingBytecodes = new ArrayList<>();
        List<String> pendingDescs = new ArrayList<>();
        List<long[]> pendingEntryHooks = usePermanentEntryHook ? new ArrayList<>() : null;
        Class<?> safeSuper = null;
        int vtablePatched = 0;
        boolean retransformed = false;
        // Never invoke JVMTI RetransformClasses (VM_RedefineClasses) during allReturn or when any
        // class in the hierarchy already has in-place ConstMethod/vtable edits: HotSpot's
        // VM_RedefineClasses::adjust_method_entries walks hierarchy vtables/itables at safepoint
        // and segfaults on already-mutated metadata. MethodDecompiler + live VEP stubs handle deopt safely.
        boolean hierarchyPatched = false;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            if (PATCHED_CLASSES.containsKey(cur) && cur != cls) {
                hierarchyPatched = true;
                break;
            }
        }
        boolean shouldDeopt = !markAllReturn
                && !hierarchyPatched
                && rec.methods.isEmpty()
                && permanent
                && !RETRANSFORMED_DEOPT_ONCE.contains(cls)
                && hasUnpatchedBytecodeTarget(cls, entitySafeMode);
        if (shouldDeopt) {
            synchronized (RETRANSFORM_LOCK) {
                boolean stillNeedsDeopt = rec.methods.isEmpty()
                        && !RETRANSFORMED_DEOPT_ONCE.contains(cls)
                        && hasUnpatchedBytecodeTarget(cls, entitySafeMode);
                if (stillNeedsDeopt) {
                    retransformed = TranscenPatch.retransformDeopt(cls);
                    if (retransformed) {
                        RETRANSFORMED_DEOPT_ONCE.add(cls);
                    }
                }
            }
        }
        boolean hasRetainedCompiled = false;
        synchronized (rec) {
            try {
                if (upgradedToPermanent && !usePermanentEntryHook) {
                    // Re-enable JIT compilation/inlining on any methods previously patched with antiOptimization
                    for (int m = 0; m < rec.methods.size(); m++) {
                        MethodPatchRecord existingPatch = rec.methods.get(m);
                        boot_AliceHotSpot.restoreMethodCompilable(existingPatch.method, existingPatch.origAccessFlags);
                    }
                    MethodDecompiler.resetClass(cls);
                }
                long[] methods = boot_AliceHotSpot.listMethods(cls);
                if (pendingEntryHooks != null) {
                    // Pre-register all primitive/void non-native targets into the global interpreter
                    // dispatch table before writing any per-class Method* or ConstMethod metadata.
                    for (long method : methods) {
                        if (method == 0L) {
                            continue;
                        }
                        int acc = boot_AliceHotSpot.getMethodAccessFlags(method);
                        if ((acc & (Modifier.ABSTRACT | Modifier.NATIVE)) != 0) {
                            continue;
                        }
                        String name = boot_AliceHotSpot.getMethodName(method);
                        if (name.isEmpty() || "<init>".equals(name) || "<clinit>".equals(name)) {
                            continue;
                        }
                        if (entitySafeMode && SAFE_ENTITY_GETTERS.contains(name)) {
                            continue;
                        }
                        String desc = boot_AliceHotSpot.getMethodDesc(method);
                        int close = desc.indexOf(')');
                        if (close < 0 || close + 1 >= desc.length()) {
                            continue;
                        }
                        char ret = desc.charAt(close + 1);
                        if (entitySafeMode && (ret == 'L' || ret == '[')) {
                            continue;
                        }
                        boolean returnTrue = entitySafeMode && TRUE_DEATH_METHODS.contains(name) && ret == 'Z';
                        InterpreterDispatchHook.registerMethod(method, ret, returnTrue);
                    }
                }
                for (long method : methods) {
                    if (method == 0) {
                        continue;
                    }
                    int acc = boot_AliceHotSpot.getMethodAccessFlags(method);
                    if ((acc & Modifier.ABSTRACT) != 0) {
                        continue;
                    }
                    String name = boot_AliceHotSpot.getMethodName(method);
                    if (name.isEmpty() || "<init>".equals(name) || "<clinit>".equals(name)) {
                        continue;
                    }
                    if (entitySafeMode && SAFE_ENTITY_GETTERS.contains(name)) {
                        continue;
                    }
                    String desc = boot_AliceHotSpot.getMethodDesc(method);
                    if (desc.isEmpty()) {
                        continue;
                    }

                    int close = desc.indexOf(')');
                    if (close < 0 || close + 1 >= desc.length()) {
                        continue;
                    }
                    char ret = desc.charAt(close + 1);
                    if (entitySafeMode && (ret == 'L' || ret == '[')) {
                        // Under AllReturn, prevent C1/C2 from compiling retained Object-returning foreign
                        // methods whose lazy inner/helper classes cannot load once foreign loaders are
                        // neutered (avoids JDK 17 C2 SubTypeCheckNode::sub null deref on unloaded ciKlass).
                        if (markAllReturn) {
                            boot_AliceHotSpot.antiOptimization(method);
                            if (!hasRetainedCompiled && MethodDecompiler.hasCompiledCode(method)) {
                                hasRetainedCompiled = true;
                            }
                        }
                        continue;
                    }

                    boolean returnTrue = entitySafeMode && TRUE_DEATH_METHODS.contains(name) && ret == 'Z';

                    if ((acc & Modifier.NATIVE) != 0) {
                        if (disarmNativeMethods && disarmNativeMethodPtr(rec, method, ret)) {
                            patched++;
                        }
                        if (pendingEntryHooks != null && !HOOKED_ENTRY_METHODS.contains(method)) {
                            boot_AliceHotSpot.antiOptimization(method);
                            pendingEntryHooks.add(new long[]{method, (long) ret, returnTrue ? 1L : 0L});
                        }
                        continue;
                    }

                    if (pendingEntryHooks != null && !HOOKED_ENTRY_METHODS.contains(method)) {
                        boot_AliceHotSpot.antiOptimization(method);
                        pendingEntryHooks.add(new long[]{method, (long) ret, returnTrue ? 1L : 0L});
                    }

                    long constMethod = UNSAFE.getAddress(method + boot_AliceHotSpot.Method_constMethod_offset);
                    if (constMethod == 0 || PATCHED_CONST_METHODS.contains(constMethod)) {
                        continue;
                    }

                    // Always hold antiOptimization during the deopt -> BCI 0 overwrite window
                    // so C1/C2 cannot recompile old bytecode underneath putBytes.
                    boot_AliceHotSpot.antiOptimization(method);
                    pendingBytecodes.add(new long[]{method, acc, returnTrue ? 1L : 0L});
                    pendingDescs.add(desc);
                }
                safeSuper = (VTABLE_SUPPORTED && !cls.isInterface() && !cls.isPrimitive() && !cls.isArray())
                        ? findNearestSafeSuperclass(cls) : null;
                if (safeSuper != null) {
                    vtablePatched = neuterVtableObjectOverridesInternal(rec, cls, safeSuper, entitySafeMode);
                    patched += vtablePatched;
                }
                if (rec.permanent && entitySafeMode && VTABLE_SUPPORTED
                        && !cls.isInterface() && !cls.isPrimitive() && !cls.isArray() && !isProtectedOrVanilla(cls)) {
                    int deathStubs = neuterVtableDeathStubsInternal(rec, cls);
                    vtablePatched += deathStubs;
                    patched += deathStubs;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1489", ignored); 
            }
        }
        boolean hasPendingEntries = pendingEntryHooks != null && !pendingEntryHooks.isEmpty();
        boolean hasCompiled = hasRetainedCompiled
                || hasAnyCompiledMethod(pendingBytecodes)
                || (hasPendingEntries && hasAnyCompiledMethod(pendingEntryHooks))
                || hasOsrNMethod(cls);
        boolean needsHierarchyMark = (!retransformed && (!pendingBytecodes.isEmpty() || hasPendingEntries)) || vtablePatched > 0;
        boolean deferBytecodeWrites = deferredBytecodes != null;
        if (deferBytecodeWrites) {
            if (batchDeoptTargets != null && (hasCompiled || needsHierarchyMark)) {
                batchDeoptTargets.add(cls);
                if (vtablePatched > 0 && safeSuper != null && safeSuper != Object.class) {
                    batchDeoptTargets.add(safeSuper);
                }
            }
        } else if (hasCompiled || (batchDeoptTargets == null && needsHierarchyMark)) {
            drainCompiledMethods(cls, safeSuper, pendingBytecodes, vtablePatched > 0);
        } else if (batchDeoptTargets != null && needsHierarchyMark) {
            batchDeoptTargets.add(cls);
            if (vtablePatched > 0 && safeSuper != null && safeSuper != Object.class) {
                batchDeoptTargets.add(safeSuper);
            }
        }
        boolean needPostDeopt = false;
        synchronized (rec) {
            try {
                if (deferBytecodeWrites) {
                    if (!pendingBytecodes.isEmpty()) {
                        deferredBytecodes.add(new DeferredBytecodeBatch(rec, cls, pendingBytecodes, pendingDescs));
                    }
                } else {
                    boolean patchedLiveFallback = false;
                    Object[][] liveFallbacks = new Object[pendingBytecodes.size()][];
                    for (int i = 0; i < pendingBytecodes.size(); i++) {
                        long[] item = pendingBytecodes.get(i);
                        if (MethodDecompiler.hasCompiledCode(item[0])) {
                            liveFallbacks[i] = patchLiveNMethodFallback(item[0], pendingDescs.get(i), item[2] != 0L);
                            patchedLiveFallback = true;
                        }
                    }
                    if (patchedLiveFallback) {
                        UNSAFE.fullFence();
                        Thread.yield();
                    }
                    for (int i = 0; i < pendingBytecodes.size(); i++) {
                        long[] item = pendingBytecodes.get(i);
                        boolean stillCompiled = MethodDecompiler.hasCompiledCode(item[0]);
                        long[] reversibleOrigEntries = null;
                        if (!usePermanentEntryHook && !stillCompiled) {
                            String pDesc = pendingDescs.get(i);
                            int pClose = pDesc != null ? pDesc.indexOf(')') : -1;
                            if (pClose >= 0 && pClose + 1 < pDesc.length()) {
                                reversibleOrigEntries = tryHookThreeEntriesReversible(
                                        item[0], pDesc.charAt(pClose + 1), item[2] != 0L);
                            }
                        }
                        if (neuterMethodPtr(rec, item[0], pendingDescs.get(i), (int) item[1], item[2] != 0L, liveFallbacks[i], reversibleOrigEntries)) {
                            patched++;
                            if (stillCompiled) {
                                needPostDeopt = true;
                            } else if (rec.permanent && !usePermanentEntryHook) {
                                // Release temporary antiOptimization now that BCI 0 is safely patched
                                // and no old nmethod remains, so HotSpot can JIT the early-return stub.
                                boot_AliceHotSpot.restoreMethodCompilable(item[0], (int) item[1]);
                            }
                        } else {
                            if (reversibleOrigEntries != null) {
                                UNSAFE.putLong(item[0] + boot_AliceHotSpot.Method_i2i_entry_offset, reversibleOrigEntries[0]);
                                UNSAFE.putLong(item[0] + boot_AliceHotSpot.Method_from_interpreted_entry_offset, reversibleOrigEntries[1]);
                                UNSAFE.putLong(item[0] + boot_AliceHotSpot.Method_from_compiled_entry_offset, reversibleOrigEntries[2]);
                                UNSAFE.fullFence();
                                REVERSIBLE_HOOKED_ENTRIES.remove(item[0]);
                            }
                            if (rec.permanent && !usePermanentEntryHook && !stillCompiled) {
                                boot_AliceHotSpot.restoreMethodCompilable(item[0], (int) item[1]);
                            }
                        }
                    }
                }
                if (hasPendingEntries) {
                    for (int i = 0; i < pendingEntryHooks.size(); i++) {
                        long[] entryItem = pendingEntryHooks.get(i);
                        if (hookThreeEntries(cls, entryItem[0], (char) entryItem[1], entryItem[2] != 0L)) {
                            patched++;
                        }
                    }
                }
                if (patched == 0 && rec.methods.isEmpty() && rec.natives.isEmpty() && rec.vtableSlots.isEmpty()
                        && (!deferBytecodeWrites || pendingBytecodes.isEmpty())) {
                    PATCHED_CLASSES.remove(cls, rec);
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1566", ignored); 
            }
        }
        if (needPostDeopt) {
            MethodDecompiler.tryDecompile(cls);
        }
        if (hasPendingEntries) {
            for (int i = 0; i < pendingEntryHooks.size(); i++) {
                long[] entryItem = pendingEntryHooks.get(i);
                hookThreeEntries(cls, entryItem[0], (char) entryItem[1], entryItem[2] != 0L);
            }
        }
        if (batchDeoptTargets == null && usePermanentEntryHook) {
            InterpreterDispatchHook.activateIfNeeded();
        }
        return patched;
    }

    private static final void resetHierarchy(Class<?> cls, Class<?> safeSuper)
    {
        MethodDecompiler.resetClass(cls);
        if (safeSuper != null && safeSuper != Object.class)
        {
            MethodDecompiler.resetClass(safeSuper);
        }
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            for (Class<?> iface : cur.getInterfaces())
            {
                MethodDecompiler.resetClass(iface);
            }
            if (cur == safeSuper) break;
        }
    }

    private static final void decompileHierarchy(Class<?> cls, Class<?> safeSuper)
    {
        MethodDecompiler.tryDecompileHierarchy(cls, safeSuper, false);
    }

    private static final Class<?> findNearestSafeSuperclass(Class<?> cls)
    {
        if (cls == null) return null;
        for (Class<?> cur = cls.getSuperclass(); cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            if (isProtectedOrVanilla(cur))
            {
                return cur;
            }
        }
        return null;
    }

    private static final int neuterVtableObjectOverridesInternal(
            ClassPatchRecord rec, Class<?> cls, Class<?> safeSuper, boolean entitySafeMode) {
        long subIk = boot_AliceHotSpot.getKlass(cls);
        long superIk = boot_AliceHotSpot.getKlass(safeSuper);
        if (subIk == 0L || superIk == 0L) {
            return 0;
        }
        int subVlen = boot_AliceHotSpot.getVtableLength(subIk);
        int superVlen = boot_AliceHotSpot.getVtableLength(superIk);
        int limit = Math.min(subVlen, superVlen);
        if (limit <= 0) {
            return 0;
        }
        boolean coreHost = isCoreVanillaHost(safeSuper);
        int patched = 0;
        for (int i = 0; i < limit; i++) {
            long subSlot = boot_AliceHotSpot.getVtableSlotAddress(subIk, i);
            long superSlot = boot_AliceHotSpot.getVtableSlotAddress(superIk, i);
            long subMethod = boot_AliceHotSpot.getMethodAtSlot(subSlot);
            long superMethod = boot_AliceHotSpot.getMethodAtSlot(superSlot);
            if (subMethod == 0L || superMethod == 0L || subMethod == superMethod) {
                continue;
            }
            if (PATCHED_VTABLE_SLOTS.contains(subSlot)) {
                continue;
            }

            int superAcc = boot_AliceHotSpot.getMethodAccessFlags(superMethod);
            if ((superAcc & (Modifier.ABSTRACT | Modifier.PRIVATE | Modifier.STATIC)) != 0) {
                continue;
            }

            String subName = boot_AliceHotSpot.getMethodName(subMethod);
            if (subName.isEmpty() || "<init>".equals(subName) || "<clinit>".equals(subName)) {
                continue;
            }
            if ("defineSynchedData".equals(subName) || "m_8097_".equals(subName)) {
                continue;
            }
            if (!coreHost && entitySafeMode && SAFE_ENTITY_GETTERS.contains(subName)) {
                continue;
            }

            String subDesc = boot_AliceHotSpot.getMethodDesc(subMethod);
            int close = subDesc.indexOf(')');
            if (close < 0 || close + 1 >= subDesc.length()) {
                continue;
            }
            char ret = subDesc.charAt(close + 1);
            if (!coreHost && ret != 'L' && ret != '[') {
                continue;
            }

            if (!subName.equals(boot_AliceHotSpot.getMethodName(superMethod))
                    || !subDesc.equals(boot_AliceHotSpot.getMethodDesc(superMethod))) {
                continue;
            }

            boot_AliceHotSpot.setMethodAtSlot(subSlot, superMethod);
            PATCHED_VTABLE_SLOTS.add(subSlot);
            rec.vtableSlots.add(new VtablePatchRecord(subSlot, subMethod, subName, subDesc));
            patched++;

            long[] itSlots = boot_AliceHotSpot.findItableSlotsForMethod(subIk, subMethod);
            for (long itSlot : itSlots) {
                if (PATCHED_VTABLE_SLOTS.add(itSlot)) {
                    boot_AliceHotSpot.setMethodAtSlot(itSlot, superMethod);
                    rec.vtableSlots.add(new VtablePatchRecord(itSlot, subMethod, subName, subDesc));
                    patched++;
                }
            }

            if (rec.permanent && IS_X64 && boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED && !HOOKED_ENTRY_METHODS.contains(subMethod)) {
                int subAcc = boot_AliceHotSpot.getMethodAccessFlags(subMethod);
                int forbidMask = Modifier.ABSTRACT | Modifier.PRIVATE | Modifier.STATIC | 0x0040 | 0x1000;
                if ((subAcc & forbidMask) == 0 && (superAcc & forbidMask) == 0) {
                    long[] triple = boot_AliceHotSpot.getOrCreateSuperTrampoline(superMethod);
                    if (triple != null) {
                        hookThreeEntriesCustom(cls, safeSuper, subMethod, triple[0], triple[1], triple[2]);
                    }
                }
            }
        }
        return patched;
    }

    /**
     * Part B: patches ONLY the permanently-banned foreign subclass's OWN InstanceKlass vtable slots
     * for inherited death/lifecycle virtual methods (isAlive/m_6084_, isDeadOrDying/m_21224_,
     * getHealth/m_21223_, tick/m_8119_, aiStep/m_8107_, baseTick/m_6075_) without ever mutating
     * vanilla Entity/LivingEntity superclasses.
     */
    private static final int neuterVtableDeathStubsInternal(ClassPatchRecord rec, Class<?> cls)
    {
        if (!ensureDeathVtableStubs()) return 0;
        long subIk = boot_AliceHotSpot.getKlass(cls);
        if (subIk == 0L) return 0;
        int subVlen = boot_AliceHotSpot.getVtableLength(subIk);
        if (subVlen <= 0) return 0;
        int patched = 0;
        for (int i = 0; i < subVlen; i++)
        {
            long subSlot = boot_AliceHotSpot.getVtableSlotAddress(subIk, i);
            if (PATCHED_VTABLE_SLOTS.contains(subSlot)) continue;
            long curMethod = boot_AliceHotSpot.getMethodAtSlot(subSlot);
            if (curMethod == 0L) continue;
            String name = boot_AliceHotSpot.getMethodName(curMethod);
            String desc = boot_AliceHotSpot.getMethodDesc(curMethod);
            long stub = 0L;
            if ("()Z".equals(desc))
            {
                if ("isAlive".equals(name) || "m_6084_".equals(name))
                {
                    stub = deathStubFalse;
                } else if ("isDeadOrDying".equals(name) || "m_21224_".equals(name))
                {
                    stub = deathStubTrue;
                }
            } else if ("()F".equals(desc))
            {
                if ("getHealth".equals(name) || "m_21223_".equals(name))
                {
                    stub = deathStubZeroFloat;
                }
            } else if ("()V".equals(desc))
            {
                if ("tick".equals(name) || "m_8119_".equals(name)
                        || "aiStep".equals(name) || "m_8107_".equals(name)
                        || "baseTick".equals(name) || "m_6075_".equals(name))
                {
                    stub = deathStubVoid;
                }
            }
            if (stub == 0L || curMethod == stub) continue;
            boot_AliceHotSpot.setMethodAtSlot(subSlot, stub);
            PATCHED_VTABLE_SLOTS.add(subSlot);
            rec.vtableSlots.add(new VtablePatchRecord(subSlot, curMethod, name, desc));
            patched++;
            long[] itSlots = boot_AliceHotSpot.findItableSlotsForMethod(subIk, curMethod);
            for (long itSlot : itSlots)
            {
                if (PATCHED_VTABLE_SLOTS.add(itSlot))
                {
                    boot_AliceHotSpot.setMethodAtSlot(itSlot, stub);
                    rec.vtableSlots.add(new VtablePatchRecord(itSlot, curMethod, name, desc));
                    patched++;
                }
            }
        }
        return patched;
    }

    private static final boolean disarmNativeMethodPtr(ClassPatchRecord rec, long method, char ret)
    {
        if (method == 0L || ORIGINAL_NATIVE_POINTERS.containsKey(method)) return false;
        long current = boot_AliceHotSpot.getNativePointer(method);
        if (current == 0L) return false;
        long stub = boot_AliceHotSpot.nativeEarlyReturnStubAddress(ret);
        if (stub == 0L || current == stub) return false;
        ORIGINAL_NATIVE_POINTERS.putIfAbsent(method, current);
        rec.natives.add(new NativePatchRecord(method, current));
        boot_AliceHotSpot.setNativePointer(method, stub);
        return true;
    }

    private static final boolean neuterMethodPtr(
            ClassPatchRecord rec, long method, String desc, int origAccessFlags, boolean returnTrueBool, Object[] liveFallback, long[] reversibleOrigEntries)
            {
        if (method == 0 || desc == null || !SUPPORTED) return false;
        long constMethod = UNSAFE.getAddress(method + boot_AliceHotSpot.Method_constMethod_offset);
        if (constMethod == 0) return false;
        if (PATCHED_CONST_METHODS.contains(constMethod)) return false;

        long bcAddr = boot_AliceHotSpot.getBytecodeAddress(constMethod);
        int codeSize = boot_AliceHotSpot.getCodeSize(constMethod);
        if (bcAddr == 0 || codeSize <= 0) return false;

        byte[] patch = returnTrueBool ? new byte[]{(byte) 0x04, (byte) 0xAC} : earlyReturnBytecodes(desc);
        if (patch == null || codeSize < patch.length) {
            return false;
        }

        byte[] aligned = alignedPatchBytes(bcAddr, codeSize, patch);
        byte[] origHeader = boot_AliceHotSpot.readBytes(bcAddr, aligned.length);
        boot_AliceHotSpot.putBytes(bcAddr, aligned);
        UNSAFE.fullFence();

        long uepAddr = 0L;
        byte[] origUep = null;
        long vepAddr = 0L;
        byte[] origVep = null;
        if (liveFallback != null && liveFallback.length == 4) {
            uepAddr = ((Long) liveFallback[0]).longValue();
            origUep = (byte[]) liveFallback[1];
            vepAddr = ((Long) liveFallback[2]).longValue();
            origVep = (byte[]) liveFallback[3];
        }
        long origI2i = (reversibleOrigEntries != null && reversibleOrigEntries.length == 3) ? reversibleOrigEntries[0] : 0L;
        long origInterp = (reversibleOrigEntries != null && reversibleOrigEntries.length == 3) ? reversibleOrigEntries[1] : 0L;
        long origComp = (reversibleOrigEntries != null && reversibleOrigEntries.length == 3) ? reversibleOrigEntries[2] : 0L;

        PATCHED_CONST_METHODS.add(constMethod);
        rec.methods.add(new MethodPatchRecord(
                method, constMethod, bcAddr, origHeader, origAccessFlags,
                uepAddr, origUep, vepAddr, origVep,
                origI2i, origInterp, origComp));
        return true;
    }

    /** Resolves the current non-obsolete virtual Method* for (name, desc) walking cls -> superclasses. */
    private static final long findCurrentVirtualMethod(Class<?> cls, String name, String desc) {
        if (cls == null || name == null || desc == null) {
            return 0L;
        }
        for (Class<?> cur = cls; cur != null; cur = cur.getSuperclass()) {
            try {
                long[] methods = boot_AliceHotSpot.listMethods(cur);
                for (int i = 0; i < methods.length; i++) {
                    long m = methods[i];
                    if (m == 0L) {
                        continue;
                    }
                    int acc = boot_AliceHotSpot.getMethodAccessFlags(m);
                    if ((acc & (Modifier.PRIVATE | Modifier.STATIC)) != 0) {
                        continue;
                    }
                    if (name.equals(boot_AliceHotSpot.getMethodName(m))
                            && desc.equals(boot_AliceHotSpot.getMethodDesc(m))) {
                        return m;
                    }
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1844", ignored); 
            }
        }
        return 0L;
    }

    private static final boolean hasOsrNMethod(Class<?> cls) {
        if (cls == null || cls.isPrimitive() || cls.isArray()
                || boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset <= 0L) {
            return false;
        }
        try {
            long ik = boot_AliceHotSpot.getKlass(cls);
            if (!boot_AliceHotSpot.isInstanceKlassLinked(ik)) {
                return false;
            }
            long osrNm = UNSAFE.getLong(ik + boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset);
            return boot_AliceHotSpot.isValidLiveNMethod(osrNm, 0L);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1857", ignored); 
            return false;
        }
    }

    private static final boolean hasAnyCompiledBytecodeTarget(Class<?> cls, boolean entitySafeMode) {
        if (hasOsrNMethod(cls)) {
            return true;
        }
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (int i = 0; i < methods.length; i++) {
                long method = methods[i];
                if (method == 0L || !MethodDecompiler.hasCompiledCode(method)) {
                    continue;
                }
                int acc = boot_AliceHotSpot.getMethodAccessFlags(method);
                if ((acc & (Modifier.ABSTRACT | Modifier.NATIVE)) != 0) {
                    continue;
                }
                String name = boot_AliceHotSpot.getMethodName(method);
                if (name.isEmpty() || "<init>".equals(name) || "<clinit>".equals(name)) {
                    continue;
                }
                if (entitySafeMode && SAFE_ENTITY_GETTERS.contains(name)) {
                    continue;
                }
                String desc = boot_AliceHotSpot.getMethodDesc(method);
                int close = desc.indexOf(')');
                if (close < 0 || close + 1 >= desc.length()) {
                    continue;
                }
                char ret = desc.charAt(close + 1);
                if (entitySafeMode && (ret == 'L' || ret == '[')) {
                    continue;
                }
                long cm = UNSAFE.getAddress(method + boot_AliceHotSpot.Method_constMethod_offset);
                if (cm != 0L && !PATCHED_CONST_METHODS.contains(cm)) {
                    return true;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1898", ignored); 
        }
        return false;
    }

    private static final boolean hasUnpatchedBytecodeTarget(Class<?> cls, boolean entitySafeMode) {
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (int i = 0; i < methods.length; i++) {
                long method = methods[i];
                if (method == 0L) {
                    continue;
                }
                int acc = boot_AliceHotSpot.getMethodAccessFlags(method);
                if ((acc & (Modifier.ABSTRACT | Modifier.NATIVE)) != 0) {
                    continue;
                }
                String name = boot_AliceHotSpot.getMethodName(method);
                if (name.isEmpty() || "<init>".equals(name) || "<clinit>".equals(name)) {
                    continue;
                }
                if (entitySafeMode && SAFE_ENTITY_GETTERS.contains(name)) {
                    continue;
                }
                String desc = boot_AliceHotSpot.getMethodDesc(method);
                int close = desc.indexOf(')');
                if (close < 0 || close + 1 >= desc.length()) {
                    continue;
                }
                char ret = desc.charAt(close + 1);
                if (entitySafeMode && (ret == 'L' || ret == '[')) {
                    continue;
                }
                long cm = UNSAFE.getAddress(method + boot_AliceHotSpot.Method_constMethod_offset);
                if (cm != 0L && !PATCHED_CONST_METHODS.contains(cm)) {
                    return true;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ConstMethodPatcher.java:1936", ignored); 
        }
        return false;
    }

    /**
     * Pads a BCI-0 early-return stub with {@code 0x00} ({@code nop}) up to the next original JVM
     * instruction boundary so HotSpot's BytecodeStream and MethodData profiler never desynchronize.
     */
    private static final byte[] alignedPatchBytes(long bcAddr, int codeSize, byte[] patch) {
        int boundary = 0;
        while (boundary < patch.length) {
            int len = bytecodeInsnLength(bcAddr, codeSize, boundary);
            if (len <= 0 || boundary + len > codeSize) {
                return patch;
            }
            boundary += len;
        }
        if (boundary == patch.length) {
            return patch;
        }
        byte[] padded = new byte[boundary];
        System.arraycopy(patch, 0, padded, 0, patch.length);
        return padded;
    }

    private static final int bytecodeInsnLength(long bcAddr, int codeSize, int pos) {
        if (pos < 0 || pos >= codeSize) {
            return -1;
        }
        int op = UNSAFE.getByte(bcAddr + pos) & 0xFF;
        if (op <= 15 || (op >= 26 && op <= 53) || (op >= 59 && op <= 131)
                || (op >= 133 && op <= 152) || (op >= 172 && op <= 177)
                || op == 190 || op == 191 || op == 194 || op == 195) {
            return 1;
        }
        if (op == 16 || op == 18 || (op >= 21 && op <= 25) || (op >= 54 && op <= 58)
                || op == 169 || op == 188) {
            return 2;
        }
        if (op == 17 || op == 19 || op == 20 || op == 132
                || (op >= 153 && op <= 168) || (op >= 178 && op <= 184)
                || op == 187 || op == 189 || op == 192 || op == 193
                || op == 198 || op == 199) {
            return 3;
        }
        if (op == 197) {
            return 4;
        }
        if (op == 185 || op == 186 || op == 200 || op == 201) {
            return 5;
        }
        return -1;
    }

    private static final byte[] earlyReturnBytecodes(String desc)
    {
        int close = desc.indexOf(')');
        if (close < 0 || close + 1 >= desc.length()) return null;
        char ret = desc.charAt(close + 1);
        switch (ret)
        {
            case 'V':
                return new byte[]{(byte) 0xB1}; // return
            case 'Z':
            case 'B':
            case 'C':
            case 'S':
            case 'I':
                return new byte[]{(byte) 0x03, (byte) 0xAC}; // iconst_0; ireturn
            case 'J':
                return new byte[]{(byte) 0x09, (byte) 0xAD}; // lconst_0; lreturn
            case 'F':
                return new byte[]{(byte) 0x0B, (byte) 0xAE}; // fconst_0; freturn
            case 'D':
                return new byte[]{(byte) 0x0E, (byte) 0xAF}; // dconst_0; dreturn
            case 'L':
            case '[':
                return new byte[]{(byte) 0x01, (byte) 0xB0}; // aconst_null; areturn
            default:
                return null;
        }
    }
}
