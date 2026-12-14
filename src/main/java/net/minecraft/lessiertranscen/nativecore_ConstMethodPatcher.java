package net.minecraft.lessiertranscen;

import jdk.internal.misc.Unsafe;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reversible in-place HotSpot ConstMethod bytecode + VEP + access-flag patcher and on-demand
 * {@link nativecore_MethodDecompiler} trigger.
 *
 * <p>Primary kill/erasure engine for ALL third-party mod entity classes (both hidden and regular),
 * with JVMTI retained as fallback. Every class-level mutation is tracked and automatically restored
 * once erasure finishes, when {@code allReturn} deactivates, or immediately when a fresh legitimate
 * entity of the same class is spawned so killed mod bosses can always be summoned again.</p>
 */
public final class nativecore_ConstMethodPatcher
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
            byte[] origVepBytes)
            {}

    private record NativePatchRecord(long method, long origNativePtr)
    {}

    private record VtablePatchRecord(long slotAddr, long origMethod, String name, String desc)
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
    private static volatile long lastAutoRestoreCheckMs;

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
            {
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
            "net.minecraft.server.MinecraftServer",
            "net.minecraft.server.dedicated.DedicatedServer",
            "net.minecraft.client.server.IntegratedServer",
            "net.minecraft.world.level.Level",
            "net.minecraft.server.level.ServerLevel",
            "net.minecraft.client.multiplayer.ClientLevel",
            "net.minecraft.world.entity.player.Player",
            "net.minecraft.client.player.LocalPlayer",
            "net.minecraft.server.level.ServerPlayer",
            "net.minecraft.client.multiplayer.ClientPacketListener",
            "net.minecraft.server.network.ServerGamePacketListenerImpl",
            "net.minecraft.client.renderer.entity.EntityRenderDispatcher",
            "net.minecraft.world.level.entity.PersistentEntitySectionManager",
            "net.minecraft.world.level.entity.TransientEntitySectionManager",
            "net.minecraft.world.level.entity.EntityLookup"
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
            if (nativecore_MethodDecompiler.hasCompiledCode(items.get(i)[0])) {
                return true;
            }
        }
        return false;
    }

    private static final void drainCompiledMethods(Class<?> cls, Class<?> safeSuper, List<long[]> items, boolean hadVtable) {
        boolean flushed;
        if (hadVtable) {
            flushed = nativecore_MethodDecompiler.tryDecompileHierarchy(cls, safeSuper, false);
        } else {
            flushed = nativecore_MethodDecompiler.tryDecompile(cls);
        }
        if (!flushed || !hasAnyCompiledMethod(items)) {
            return;
        }
        Thread.yield();
        if (hasAnyCompiledMethod(items)) {
            nativecore_MethodDecompiler.tryDecompile(cls);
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
        if (!IS_X64 || method == 0L || boot_AliceHotSpot.Method_code_offset <= 0L) {
            return null;
        }
        long nmethod = UNSAFE.getLong(method + boot_AliceHotSpot.Method_code_offset);
        if (nmethod == 0L) {
            return null;
        }
        byte[] stub = earlyReturnVepStub(desc, returnTrueBool);
        if (stub == null || stub.length == 0) {
            return null;
        }
        long uep = boot_AliceHotSpot.nmethod_entry_point_offset > 0L
                ? UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_entry_point_offset) : 0L;
        byte[] origUep = null;
        if (uep != 0L) {
            origUep = boot_AliceHotSpot.readBytes(uep, stub.length);
            boot_AliceHotSpot.putBytes(uep, stub);
        }
        long vep = boot_AliceHotSpot.nmethod_verified_entry_point_offset > 0L
                ? UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_verified_entry_point_offset) : 0L;
        byte[] origVep = null;
        if (vep != 0L && vep != uep) {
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
        if (!IS_X64 || methodPatch == null || boot_AliceHotSpot.Method_code_offset <= 0L) {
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
        if (nmethod == 0L) {
            return;
        }
        boolean restoredAny = false;
        if (uepAddr != 0L && origUep != null && boot_AliceHotSpot.nmethod_entry_point_offset > 0L) {
            long curUep = UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_entry_point_offset);
            if (curUep == uepAddr) {
                boot_AliceHotSpot.putBytes(uepAddr, origUep);
                restoredAny = true;
            }
        }
        if (vepAddr != 0L && origVep != null && boot_AliceHotSpot.nmethod_verified_entry_point_offset > 0L) {
            long curVep = UNSAFE.getLong(nmethod + boot_AliceHotSpot.nmethod_verified_entry_point_offset);
            if (curVep == vepAddr) {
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
                        retransformed = nativecore_TranscenPatch.retransformDeopt(cls);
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
                    if (nativecore_MethodDecompiler.hasCompiledCode(target[0])) {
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
                    boolean stillCompiled = nativecore_MethodDecompiler.hasCompiledCode(target[0]);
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
                nativecore_MethodDecompiler.tryDecompile(cls);
            }
            return patchedCount;
        } catch (Throwable ignored) {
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
        for (ClassLoader currentLoader = loader != null ? loader : nativecore_ConstMethodPatcher.class.getClassLoader(); currentLoader != null; currentLoader = currentLoader.getParent())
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

    private nativecore_ConstMethodPatcher()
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
        {
            return null;
        }
    }

    private static final void banEntityTypePermanent(net.minecraft.world.entity.Entity entity)
    {
        if (entity == null || entity instanceof net.minecraft.world.entity.player.Player
                || TranscenHiddenEntities.isAvatar(entity)
                || nativecore_InterceptedWhitelist.isOwn(entity.getClass()))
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

    static final boolean isEntityPermanentlyBanned(Object candidate)
    {
        if (PATCHED_CLASSES.isEmpty() && BANNED_ENTITY_TYPE_IDS.isEmpty()) return false;
        if (!(candidate instanceof net.minecraft.world.entity.Entity)) return false;
        net.minecraft.world.entity.Entity entity = (net.minecraft.world.entity.Entity) candidate;
        if (entity instanceof net.minecraft.world.entity.player.Player
                || TranscenHiddenEntities.isAvatar(entity)
                || nativecore_InterceptedWhitelist.isOwn(entity.getClass()))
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
        Class<?>[] loaded = nativecore_TranscenNative.loadedClasses();
        if (loaded == null) {
            return;
        }
        for (int i = 0; i < loaded.length; i++) {
            Class<?> c = loaded[i];
            if (c != null && wanted.contains(c.getName())) {
                neuterEntityClassPermanent(c, true);
            }
        }
    }

    /**
     * Neutering for any foreign class during active {@code allReturn} (processed superclass-first),
     * additionally disarming foreign {@code native} JNI entry points via {@code boot_AliceHotSpot.setNativePointer}.
     */
    static final int neuterForeignClass(Class<?> cls) {
        return neuterForeignClass(cls, null);
    }

    static final int neuterForeignClass(Class<?> cls, Set<Class<?>> batchDeoptTargets) {
        if (cls == null || !SUPPORTED) {
            return 0;
        }
        if (isProtectedOrVanilla(cls)) {
            return 0;
        }
        int total = 0;
        boolean disarmNatives = nativecore_AllReturnClass.transcenActive;
        List<Class<?>> chain = collectForeignHierarchyTopDown(cls);
        for (int i = 0; i < chain.size(); i++) {
            total += neuterSingleClassInternal(chain.get(i), true, disarmNatives, true, true, batchDeoptTargets);
        }
        return total;
    }

    /**
     * Reversible HotSpot vtable/itable superclass fallback for Object-returning overrides on any
     * loaded foreign class during {@code allReturn} (zero JVMTI, zero bytecode mutation).
     * Pass {@code deferDeopt = true} when batching many classes, then call
     * {@link nativecore_MethodDecompiler#tryDecompileClassesBatch(java.util.Collection, boolean)} once.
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
            {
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
            nativecore_MethodDecompiler.tryDecompileClassesBatch(vtableRestored, true);
            for (Class<?> restoredClass : vtableRestored) {
                nativecore_MethodDecompiler.resetClass(restoredClass);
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
                    boot_AliceHotSpot.restoreMethodCompilable(methodPatch.method, methodPatch.origAccessFlags);
                    boot_AliceHotSpot.putBytes(methodPatch.bcAddr, methodPatch.origBytecode);
                    UNSAFE.fullFence();
                    restoreLiveNMethodEntry(methodPatch);
                    PATCHED_CONST_METHODS.remove(methodPatch.constMethod);
                    restored++;
                } catch (Throwable ignored) {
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
                } catch (Throwable ignored) {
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
                } catch (Throwable ignored) {
                }
            }
            rec.vtableSlots.clear();
            nativecore_MethodDecompiler.resetClass(cls);
            if (!deferDeopt && (hadMethods || hadVtable)) {
                safeSuper = findNearestSafeSuperclass(cls);
                needHierarchyDeopt = true;
            }
        }
        if (needHierarchyDeopt) {
            nativecore_MethodDecompiler.tryDecompileHierarchy(cls, safeSuper, true);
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
        return nativecore_InterceptedWhitelist.isTrustedOrOwn(cls) || nativecore_AllReturnClass.transcenVisualLibrary(cls.getName());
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
        List<long[]> pendingBytecodes = new ArrayList<>();
        List<String> pendingDescs = new ArrayList<>();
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
                    retransformed = nativecore_TranscenPatch.retransformDeopt(cls);
                    if (retransformed) {
                        RETRANSFORMED_DEOPT_ONCE.add(cls);
                    }
                }
            }
        }
        synchronized (rec) {
            try {
                if (upgradedToPermanent) {
                    // Re-enable JIT compilation/inlining on any methods previously patched with antiOptimization
                    for (int m = 0; m < rec.methods.size(); m++) {
                        MethodPatchRecord existingPatch = rec.methods.get(m);
                        boot_AliceHotSpot.restoreMethodCompilable(existingPatch.method, existingPatch.origAccessFlags);
                    }
                    nativecore_MethodDecompiler.resetClass(cls);
                }
                long[] methods = boot_AliceHotSpot.listMethods(cls);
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
                        continue;
                    }

                    if ((acc & Modifier.NATIVE) != 0) {
                        if (disarmNativeMethods && disarmNativeMethodPtr(rec, method, ret)) {
                            patched++;
                        }
                        continue;
                    }

                    long constMethod = UNSAFE.getAddress(method + boot_AliceHotSpot.Method_constMethod_offset);
                    if (constMethod == 0 || PATCHED_CONST_METHODS.contains(constMethod)) {
                        continue;
                    }

                    boolean returnTrue = entitySafeMode && TRUE_DEATH_METHODS.contains(name) && ret == 'Z';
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
            } catch (Throwable ignored) {
            }
        }
        boolean hasCompiled = hasAnyCompiledMethod(pendingBytecodes) || hasOsrNMethod(cls);
        boolean needsHierarchyMark = (!retransformed && !pendingBytecodes.isEmpty()) || vtablePatched > 0;
        if (hasCompiled || (batchDeoptTargets == null && needsHierarchyMark)) {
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
                boolean patchedLiveFallback = false;
                Object[][] liveFallbacks = new Object[pendingBytecodes.size()][];
                for (int i = 0; i < pendingBytecodes.size(); i++) {
                    long[] item = pendingBytecodes.get(i);
                    if (nativecore_MethodDecompiler.hasCompiledCode(item[0])) {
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
                    boolean stillCompiled = nativecore_MethodDecompiler.hasCompiledCode(item[0]);
                    if (neuterMethodPtr(rec, item[0], pendingDescs.get(i), (int) item[1], item[2] != 0L, liveFallbacks[i])) {
                        patched++;
                        if (stillCompiled) {
                            needPostDeopt = true;
                        } else if (rec.permanent) {
                            // Release temporary antiOptimization now that BCI 0 is safely patched
                            // and no old nmethod remains, so HotSpot can JIT the early-return stub.
                            boot_AliceHotSpot.restoreMethodCompilable(item[0], (int) item[1]);
                        }
                    } else if (rec.permanent && !stillCompiled) {
                        boot_AliceHotSpot.restoreMethodCompilable(item[0], (int) item[1]);
                    }
                }
                if (patched == 0 && rec.methods.isEmpty() && rec.natives.isEmpty() && rec.vtableSlots.isEmpty()) {
                    PATCHED_CLASSES.remove(cls, rec);
                }
            } catch (Throwable ignored) {
            }
        }
        if (needPostDeopt) {
            nativecore_MethodDecompiler.tryDecompile(cls);
        }
        return patched;
    }

    private static final void resetHierarchy(Class<?> cls, Class<?> safeSuper)
    {
        nativecore_MethodDecompiler.resetClass(cls);
        if (safeSuper != null && safeSuper != Object.class)
        {
            nativecore_MethodDecompiler.resetClass(safeSuper);
        }
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            for (Class<?> iface : cur.getInterfaces())
            {
                nativecore_MethodDecompiler.resetClass(iface);
            }
            if (cur == safeSuper) break;
        }
    }

    private static final void decompileHierarchy(Class<?> cls, Class<?> safeSuper)
    {
        nativecore_MethodDecompiler.tryDecompileHierarchy(cls, safeSuper, false);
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
            ClassPatchRecord rec, long method, String desc, int origAccessFlags, boolean returnTrueBool, Object[] liveFallback)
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

        PATCHED_CONST_METHODS.add(constMethod);
        rec.methods.add(new MethodPatchRecord(
                method, constMethod, bcAddr, origHeader, origAccessFlags,
                uepAddr, origUep, vepAddr, origVep));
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
            } catch (Throwable ignored) {
            }
        }
        return 0L;
    }

    private static final boolean hasOsrNMethod(Class<?> cls) {
        if (cls == null || boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset <= 0L) {
            return false;
        }
        try {
            long ik = boot_AliceHotSpot.getKlass(cls);
            return ik != 0L && UNSAFE.getLong(ik + boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset) != 0L;
        } catch (Throwable ignored) {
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
                if (method == 0L || !nativecore_MethodDecompiler.hasCompiledCode(method)) {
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
        } catch (Throwable ignored) {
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
        } catch (Throwable ignored) {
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
