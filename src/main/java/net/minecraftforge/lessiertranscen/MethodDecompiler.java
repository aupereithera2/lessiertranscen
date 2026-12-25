package net.minecraftforge.lessiertranscen;

import jdk.internal.misc.Unsafe;

import java.lang.invoke.CallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MutableCallSite;
import java.lang.reflect.Field;
import java.util.Collection;

/**
 * Direct port of mcst12345's AliceAPI {@code alice.injector.MethodDecompiler} for JDK 17 HotSpot,
 * preserving exact AliceAPI method names ({@link #getCompLevel}, {@link #mark4deoptimization},
 * {@link #lockNMethod}, {@link #unlockNMethod}, {@link #tryDecompile}).
 */
public final class MethodDecompiler
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;

    private static volatile long _marked_for_deoptimization_offset = boot_AliceHotSpot.CompiledMethod_mark_for_deopt_offset;
    private static volatile byte _marked_for_deoptimization_value = (byte) 2;
    private static volatile int markOffsetProbeAttempts;
    private static final long _state_offset = boot_AliceHotSpot.nmethod_state_offset;
    private static final long _lock_count_offset = boot_AliceHotSpot.nmethod_lock_count_offset;
    private static final long _comp_level_offset = boot_AliceHotSpot.nmethod_comp_level_offset;
    private static final long _dependencies_offset = boot_AliceHotSpot.InstanceKlass_dep_context_offset;

    private static final Class<?> MHN;
    private static final boolean CallSiteContextAvailable;
    private static final Class<?> CallSiteContext;
    private static final MethodHandle setCallSiteTargetNormal;
    private static final MethodHandle clearCallSiteContext;
    private static final long CallSiteContext_vmdependencies_offset;
    private static final MutableCallSite PROBE_DEOPT_SITE = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MethodHandle PROBE_DEOPT_INVOKER = PROBE_DEOPT_SITE.dynamicInvoker();
    private static final int DEOPT_SLOT_COUNT = 6;
    private static final MutableCallSite DEOPT_SITE_0 = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MutableCallSite DEOPT_SITE_1 = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MutableCallSite DEOPT_SITE_2 = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MutableCallSite DEOPT_SITE_3 = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MutableCallSite DEOPT_SITE_4 = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MutableCallSite DEOPT_SITE_5 = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MethodHandle DEOPT_INVOKER_0 = DEOPT_SITE_0.dynamicInvoker();
    private static final MethodHandle DEOPT_INVOKER_1 = DEOPT_SITE_1.dynamicInvoker();
    private static final MethodHandle DEOPT_INVOKER_2 = DEOPT_SITE_2.dynamicInvoker();
    private static final MethodHandle DEOPT_INVOKER_3 = DEOPT_SITE_3.dynamicInvoker();
    private static final MethodHandle DEOPT_INVOKER_4 = DEOPT_SITE_4.dynamicInvoker();
    private static final MethodHandle DEOPT_INVOKER_5 = DEOPT_SITE_5.dynamicInvoker();
    private static final MutableCallSite[] DEOPT_SITES = new MutableCallSite[]{
            DEOPT_SITE_0, DEOPT_SITE_1, DEOPT_SITE_2, DEOPT_SITE_3, DEOPT_SITE_4, DEOPT_SITE_5
    };
    private static final long[] DEOPT_TRIGGER_METHODS = new long[DEOPT_SLOT_COUNT];
    private static final Object DEOPT_LOCK = new Object();
    private static int deoptSlotCursor;
    private static volatile int deoptSequence = 2;
    private static int deoptSuccessCount;

    static
    {
        Class<?> mhn = null;
        boolean cscAvail = false;
        Class<?> csc = null;
        MethodHandle setTarget = null;
        MethodHandle clearCtx = null;
        long vmdepOff = -1L;
        try
        {
            MethodHandles.Lookup lk = boot_AliceHotSpot.TRUSTED_LOOKUP;
            mhn = Class.forName("java.lang.invoke.MethodHandleNatives");
            setTarget = lk.findStatic(mhn, "setCallSiteTargetNormal",
                    MethodType.methodType(void.class, CallSite.class, MethodHandle.class));
            int ver = Runtime.version().feature();
            if (ver > 8 && ver < 21)
            {
                csc = Class.forName("java.lang.invoke.MethodHandleNatives$CallSiteContext");
                clearCtx = lk.findStatic(mhn, "clearCallSiteContext",
                        MethodType.methodType(void.class, csc));
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(csc))
                {
                    if ("vmdependencies".equals(f.getName()))
                    {
                        vmdepOff = boot_DirectMemory.directObjectFieldOffset(f);
                        break;
                    }
                }
                if (vmdepOff < 0L)
                {
                    vmdepOff = resolveInjectedVmDependenciesOffset();
                }
                cscAvail = clearCtx != null && vmdepOff > 0L && _dependencies_offset > 0L;
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:80", ignored); 
        }
        MHN = mhn;
        CallSiteContextAvailable = cscAvail;
        CallSiteContext = csc;
        setCallSiteTargetNormal = setTarget;
        clearCallSiteContext = clearCtx;
        CallSiteContext_vmdependencies_offset = vmdepOff;
        try {
            for (long m : boot_AliceHotSpot.listMethods(MethodDecompiler.class)) {
                if (m == 0L) continue;
                String mName = boot_AliceHotSpot.getMethodName(m);
                if (mName != null && mName.startsWith("deoptTriggerCall") && mName.length() == "deoptTriggerCall0".length()) {
                    int idx = mName.charAt(mName.length() - 1) - '0';
                    if (idx >= 0 && idx < DEOPT_SLOT_COUNT) {
                        DEOPT_TRIGGER_METHODS[idx] = m;
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:108", ignored); 
        }
    }

    private static final long ensureMarkedForDeoptOffset() {
        long off = _marked_for_deoptimization_offset;
        if (off > 0L || markOffsetProbeAttempts >= 3) return off;
        synchronized (PROBE_DEOPT_SITE) {
            off = _marked_for_deoptimization_offset;
            if (off > 0L || markOffsetProbeAttempts >= 3) return off;
            markOffsetProbeAttempts++;
            off = probeMarkForDeoptOffset();
            if (off > 0L) {
                _marked_for_deoptimization_offset = off;
            }
            return off;
        }
    }

    private static final int probeDeoptCall() {
        try {
            return (int) PROBE_DEOPT_INVOKER.invokeExact();
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:129", ignored); 
            return 0;
        }
    }

    private static final long probeMarkForDeoptOffset() {
        long methodOff = boot_AliceHotSpot.CompiledMethod_method_offset;
        if (methodOff < 8L || boot_AliceHotSpot.Method_code_offset <= 0L || _comp_level_offset <= 0L) return -1L;
        try {
            long probePtr = 0L;
            for (long m : boot_AliceHotSpot.listMethods(MethodDecompiler.class)) {
                if (m != 0L && "probeDeoptCall".equals(boot_AliceHotSpot.getMethodName(m))) {
                    probePtr = m;
                    break;
                }
            }
            if (probePtr == 0L) return -1L;
            int sink = 0;
            long nm = 0L;
            long deadline = System.nanoTime() + 150_000_000L;
            for (int r = 0; r < 80 && System.nanoTime() < deadline; r++) {
                for (int i = 0; i < 4000; i++) {
                    sink += probeDeoptCall();
                }
                nm = boot_DirectMemory.directGetLong(probePtr + boot_AliceHotSpot.Method_code_offset);
                if (boot_AliceHotSpot.isValidLiveNMethod(nm, probePtr) && boot_DirectMemory.directGetInt(nm + _comp_level_offset) == 4) {
                    break;
                }
                try {
                    Thread.sleep(2L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (sink == Integer.MIN_VALUE || !boot_AliceHotSpot.isValidLiveNMethod(nm, probePtr)
                    || boot_DirectMemory.directGetInt(nm + _comp_level_offset) != 4) {
                return -1L;
            }
            long scanStart = methodOff - 16L;
            if (scanStart < 64L) {
                scanStart = 64L;
            }
            int span = (int) (methodOff - scanStart);
            byte[] before = new byte[span];
            for (int i = 0; i < span; i++) {
                before[i] = boot_DirectMemory.directGetByte(nm + scanStart + i);
            }
            PROBE_DEOPT_SITE.setTarget(MethodHandles.constant(int.class, 2 + markOffsetProbeAttempts));
            for (int i = 0; i < span; i++) {
                byte after = boot_DirectMemory.directGetByte(nm + scanStart + i);
                if (before[i] == 0 && (after == 1 || after == 2)) {
                    _marked_for_deoptimization_value = after;
                    return scanStart + i;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:178", ignored); 
        }
        return -1L;
    }

    private static final int deoptTriggerCall0() {
        try { return (int) DEOPT_INVOKER_0.invokeExact(); } catch (Throwable ignored) { return 0; }
    }

    private static final int deoptTriggerCall1() {
        try { return (int) DEOPT_INVOKER_1.invokeExact(); } catch (Throwable ignored) { return 0; }
    }

    private static final int deoptTriggerCall2() {
        try { return (int) DEOPT_INVOKER_2.invokeExact(); } catch (Throwable ignored) { return 0; }
    }

    private static final int deoptTriggerCall3() {
        try { return (int) DEOPT_INVOKER_3.invokeExact(); } catch (Throwable ignored) { return 0; }
    }

    private static final int deoptTriggerCall4() {
        try { return (int) DEOPT_INVOKER_4.invokeExact(); } catch (Throwable ignored) { return 0; }
    }

    private static final int deoptTriggerCall5() {
        try { return (int) DEOPT_INVOKER_5.invokeExact(); } catch (Throwable ignored) { return 0; }
    }

    private static final int invokeDeoptTriggerSlot(int slot) {
        switch (slot) {
            case 0: return deoptTriggerCall0();
            case 1: return deoptTriggerCall1();
            case 2: return deoptTriggerCall2();
            case 3: return deoptTriggerCall3();
            case 4: return deoptTriggerCall4();
            default: return deoptTriggerCall5();
        }
    }

    private MethodDecompiler()
    {}

    private static final int probeInvoke(MutableCallSite cs)
    {
        try
        {
            return (int) cs.dynamicInvoker().invokeExact();
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:199", ignored); 
            return 0;
        }
    }

    private static final long resolveInjectedVmDependenciesOffset()
    {
        try
        {
            MutableCallSite mcs = new MutableCallSite(MethodHandles.constant(int.class, 42));
            Object ctx = null;
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(CallSite.class))
            {
                if ("context".equals(f.getName()))
                {
                    ctx = boot_DirectMemory.directGetReference(mcs, boot_DirectMemory.directObjectFieldOffset(f));
                    break;
                }
            }
            if (ctx != null)
            {
                long before16 = boot_DirectMemory.directGetObjLong(ctx, 16L);
                long before12 = boot_DirectMemory.directGetObjLong(ctx, 12L);
                int sink = 0;
                for (int i = 0; i < 20000; i++)
                {
                    sink += probeInvoke(mcs);
                }
                if (sink != Integer.MIN_VALUE)
                {
                    long after16 = boot_DirectMemory.directGetObjLong(ctx, 16L);
                    long after12 = boot_DirectMemory.directGetObjLong(ctx, 12L);
                    if (before16 == 0L && after16 > 0x10000L && (after16 & 7L) == 0L) return 16L;
                    if (before12 == 0L && after12 > 0x10000L && (after12 & 7L) == 0L) return 12L;
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:236", ignored); 
        }
        return 16L;
    }

    private static final int getCompLevel(long nmethod)
    {
        return (boot_AliceHotSpot.isValidLiveNMethod(nmethod, 0L) && _comp_level_offset > 0L)
                ? boot_DirectMemory.directGetInt(nmethod + _comp_level_offset) : 0;
    }

    private static final void mark4deoptimization(long nmethod) {
        long markOff = ensureMarkedForDeoptOffset();
        if (nmethod != 0L && markOff > 0L) {
            boot_DirectMemory.directPutByte(nmethod + markOff, _marked_for_deoptimization_value);
        }
    }

    private static final void lockNMethod(long nmethod)
    {
        if (nmethod == 0L || _lock_count_offset <= 0L) return;
        boot_DirectMemory.directGetAndAddObjInt(null, nmethod + _lock_count_offset, 1);
    }

    private static final void unlockNMethod(long nmethod)
    {
        if (nmethod == 0L || _lock_count_offset <= 0L) return;
        long targetAddress = nmethod + _lock_count_offset;
        int prev;
        do {
            prev = boot_DirectMemory.directGetIntVolatile(targetAddress);
            if (prev <= 0) return;
        } while (!boot_DirectMemory.directCasObjInt(null, targetAddress, prev, prev - 1));
    }

    private static final boolean safeMarkNMethodForDeopt(long nmethod, long expectedMethod) {
        long markOff = ensureMarkedForDeoptOffset();
        if (markOff <= 0L || !boot_AliceHotSpot.isValidLiveNMethod(nmethod, expectedMethod)) {
            return false;
        }
        lockNMethod(nmethod);
        try {
            if (!boot_AliceHotSpot.isValidLiveNMethod(nmethod, expectedMethod)) {
                return false;
            }
            boot_DirectMemory.directPutByte(nmethod + markOff, _marked_for_deoptimization_value);
            return true;
        } finally {
            unlockNMethod(nmethod);
        }
    }

    static final boolean hasCompiledCode(long method) {
        if (!boot_AliceHotSpot.isValidMethodPtr(method) || boot_AliceHotSpot.Method_code_offset <= 0L) {
            return false;
        }
        long nm = boot_DirectMemory.directGetLong(method + boot_AliceHotSpot.Method_code_offset);
        return boot_AliceHotSpot.isValidLiveNMethod(nm, method);
    }

    private static final boolean isDeoptTriggerCompiled(int slot) {
        long trigMethod = DEOPT_TRIGGER_METHODS[slot];
        if (trigMethod == 0L || boot_AliceHotSpot.Method_code_offset <= 0L || _comp_level_offset <= 0L) {
            return false;
        }
        long nm = boot_DirectMemory.directGetLong(trigMethod + boot_AliceHotSpot.Method_code_offset);
        return boot_AliceHotSpot.isValidLiveNMethod(nm, trigMethod)
                && boot_DirectMemory.directGetInt(nm + _comp_level_offset) == 4;
    }

    private static final boolean prepareDeoptTrigger(int slot) {
        if (setCallSiteTargetNormal == null || ensureMarkedForDeoptOffset() <= 0L) {
            return false;
        }
        long trigMethod = DEOPT_TRIGGER_METHODS[slot];
        try {
            if (isDeoptTriggerCompiled(slot)) {
                return true;
            }
            if (trigMethod != 0L) {
                int curAcc = boot_AliceHotSpot.getMethodAccessFlags(trigMethod);
                boot_AliceHotSpot.restoreMethodCompilable(trigMethod, curAcc);
            }
            int sink = 0;
            long deadline = System.nanoTime() + 250_000_000L;
            for (int round = 0; round < 400 && System.nanoTime() < deadline; round++) {
                for (int i = 0; i < 2000; i++) {
                    sink += invokeDeoptTriggerSlot(slot);
                }
                if (isDeoptTriggerCompiled(slot)) {
                    return true;
                }
                Thread.yield();
            }
            if (sink == Integer.MIN_VALUE) {
                deoptSequence++;
            }
            return isDeoptTriggerCompiled(slot);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:331", ignored); 
            return false;
        }
    }

    static final void prewarmDeoptTriggers() {
        if (setCallSiteTargetNormal == null || ensureMarkedForDeoptOffset() <= 0L) {
            return;
        }
        synchronized (DEOPT_LOCK) {
            prepareDeoptTrigger(0);
            prepareDeoptTrigger(1);
            prepareDeoptTrigger(2);
            prepareDeoptTrigger(3);
        }
    }

    private static final boolean flushDeoptSafepoint() {
        if (setCallSiteTargetNormal == null || ensureMarkedForDeoptOffset() <= 0L) {
            return false;
        }
        synchronized (DEOPT_LOCK) {
            try {
                for (int attempt = 0; attempt < DEOPT_SLOT_COUNT; attempt++) {
                    int slot = deoptSlotCursor;
                    deoptSlotCursor = (slot + 1) % DEOPT_SLOT_COUNT;
                    if (!isDeoptTriggerCompiled(slot) && !prepareDeoptTrigger(slot)) {
                        continue;
                    }
                    int next = ++deoptSequence;
                    setCallSiteTargetNormal.invoke(DEOPT_SITES[slot], MethodHandles.constant(int.class, next));
                    long trigMethod = DEOPT_TRIGGER_METHODS[slot];
                    boolean ok = trigMethod == 0L || !hasCompiledCode(trigMethod);
                    if (ok) {
                        deoptSuccessCount++;
                        return true;
                    }
                }
                return false;
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:353", ignored); 
                return false;
            }
        }
    }

    private static final boolean clearKlassDependenciesOnly(long holderKlass) {
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(holderKlass) || !CallSiteContextAvailable) {
            return false;
        }
        long dep = boot_DirectMemory.directGetAndSetLong(holderKlass + _dependencies_offset, 0L);
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(dep)) {
            return false;
        }
        try {
            Object contextObject = boot_DirectMemory.directAllocateInstance(CallSiteContext);
            boot_DirectMemory.directPutObjLong(contextObject, CallSiteContext_vmdependencies_offset, dep);
            clearCallSiteContext.invoke(contextObject);
            return true;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:378", ignored);
            return false;
        }
    }

    private static final boolean markMethodAndKlassOnly(long method, long holderKlass) {
        boolean marked = false;
        if (boot_AliceHotSpot.isValidMethodPtr(method) && boot_AliceHotSpot.Method_code_offset > 0L) {
            long nmethod = boot_DirectMemory.directGetLong(method + boot_AliceHotSpot.Method_code_offset);
            if (safeMarkNMethodForDeopt(nmethod, method)) {
                marked = true;
            }
        }
        if (clearKlassDependenciesOnly(holderKlass)) {
            marked = true;
        }
        return marked;
    }

    private static final void tryDecompile(long method, long holderKlass) {
        if (markMethodAndKlassOnly(method, holderKlass)) {
            flushDeoptSafepoint();
        }
    }

    private static final boolean markClassOnly(Class<?> targetClass) {
        return markClassOnly(targetClass, true);
    }

    private static final boolean markClassOnly(Class<?> targetClass, boolean clearDependencies) {
        if (targetClass == null || targetClass.isPrimitive() || targetClass.isArray()) return false;
        long ik = boot_AliceHotSpot.getKlass(targetClass);
        if (!boot_AliceHotSpot.isInstanceKlassLinked(ik)) return false;
        boolean marked = false;
        long markOff = ensureMarkedForDeoptOffset();
        if (markOff > 0L) {
            if (boot_AliceHotSpot.Method_code_offset > 0L) {
                for (long m : boot_AliceHotSpot.listMethods(targetClass)) {
                    if (m == 0L) continue;
                    long nm = boot_DirectMemory.directGetLong(m + boot_AliceHotSpot.Method_code_offset);
                    if (safeMarkNMethodForDeopt(nm, m)) {
                        marked = true;
                    }
                }
            }
            if (boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset > 0L) {
                long osrNm = boot_DirectMemory.directGetLong(ik + boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset);
                int guard = 0;
                while (boot_AliceHotSpot.isValidLiveNMethod(osrNm, 0L) && guard++ < 64) {
                    long nextOsr = 0L;
                    lockNMethod(osrNm);
                    try {
                        if (boot_AliceHotSpot.isValidLiveNMethod(osrNm, 0L)) {
                            boot_DirectMemory.directPutByte(osrNm + markOff, _marked_for_deoptimization_value);
                            marked = true;
                            if (boot_AliceHotSpot.nmethod_osr_link_offset > 0L) {
                                nextOsr = boot_DirectMemory.directGetLong(osrNm + boot_AliceHotSpot.nmethod_osr_link_offset);
                            }
                        }
                    } finally {
                        unlockNMethod(osrNm);
                    }
                    osrNm = nextOsr;
                }
            }
        }
        if (clearDependencies && clearKlassDependenciesOnly(ik)) {
            marked = true;
        }
        return marked;
    }

    static final boolean tryDecompile(Class<?> targetClass) {
        if (!markClassOnly(targetClass, true)) {
            return false;
        }
        return flushDeoptSafepoint();
    }

    static final boolean tryDecompileHierarchy(Class<?> cls, Class<?> safeSuper, boolean force) {
        if (cls == null) {
            return false;
        }
        boolean any = false;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            any |= markClassOnly(cur, true);
            if (cur == safeSuper) {
                break;
            }
        }
        if (any) {
            return flushDeoptSafepoint();
        }
        return false;
    }

    static final boolean tryDecompileClassesBatch(Collection<Class<?>> classes, boolean force) {
        return tryDecompileClassesBatch(classes, null);
    }

    /**
     * Two-tier batch deoptimization: clears CHA {@code _dep_context} ONLY on {@code modifiedClasses},
     * while marking live compiled {@code nmethod}s of {@code callerClasses} for a single shared safepoint
     * without triggering hundreds of per-class {@code clearCallSiteContext} handshakes.
     */
    static final boolean tryDecompileClassesBatch(
            Collection<Class<?>> modifiedClasses, Collection<Class<?>> callerClasses) {
        if (ensureMarkedForDeoptOffset() <= 0L) {
            return false;
        }
        boolean any = false;
        if (modifiedClasses != null && !modifiedClasses.isEmpty()) {
            for (Class<?> cls : modifiedClasses) {
                if (cls != null) {
                    any |= markClassOnly(cls, true);
                }
            }
        }
        if (callerClasses != null && !callerClasses.isEmpty()) {
            for (Class<?> cls : callerClasses) {
                if (cls != null && (modifiedClasses == null || !modifiedClasses.contains(cls))) {
                    any |= markClassOnly(cls, false);
                }
            }
        }
        if (any) {
            return flushDeoptSafepoint();
        }
        return true;
    }

    static final void resetClass(Class<?> targetClass)
    {
    }
}
