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
    private static final MutableCallSite DEOPT_SITE = new MutableCallSite(MethodHandles.constant(int.class, 1));
    private static final MethodHandle DEOPT_INVOKER = DEOPT_SITE.dynamicInvoker();
    private static final Object DEOPT_SITE_CONTEXT;
    private static final long DEOPT_TRIGGER_METHOD;
    private static volatile int deoptSequence = 2;
    private static volatile boolean triggerDeoptExhausted;
    private static int triggerDeoptFailures;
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
                        vmdepOff = UNSAFE.objectFieldOffset(f);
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
        Object siteCtx = null;
        try {
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(CallSite.class)) {
                if ("context".equals(f.getName())) {
                    siteCtx = UNSAFE.getReference(DEOPT_SITE, UNSAFE.objectFieldOffset(f));
                    break;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:97", ignored); 
        }
        DEOPT_SITE_CONTEXT = siteCtx;
        long trigMethod = 0L;
        try {
            for (long m : boot_AliceHotSpot.listMethods(MethodDecompiler.class)) {
                if (m != 0L && "deoptTriggerCall".equals(boot_AliceHotSpot.getMethodName(m))) {
                    trigMethod = m;
                    break;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:108", ignored); 
        }
        DEOPT_TRIGGER_METHOD = trigMethod;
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
                nm = UNSAFE.getLong(probePtr + boot_AliceHotSpot.Method_code_offset);
                if (boot_AliceHotSpot.isValidLiveNMethod(nm, probePtr) && UNSAFE.getInt(nm + _comp_level_offset) == 4) {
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
                    || UNSAFE.getInt(nm + _comp_level_offset) != 4) {
                return -1L;
            }
            long scanStart = methodOff - 16L;
            if (scanStart < 64L) {
                scanStart = 64L;
            }
            int span = (int) (methodOff - scanStart);
            byte[] before = new byte[span];
            for (int i = 0; i < span; i++) {
                before[i] = UNSAFE.getByte(nm + scanStart + i);
            }
            PROBE_DEOPT_SITE.setTarget(MethodHandles.constant(int.class, 2 + markOffsetProbeAttempts));
            for (int i = 0; i < span; i++) {
                byte after = UNSAFE.getByte(nm + scanStart + i);
                if (before[i] == 0 && (after == 1 || after == 2)) {
                    _marked_for_deoptimization_value = after;
                    return scanStart + i;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:178", ignored); 
        }
        return -1L;
    }

    private static final int deoptTriggerCall() {
        try {
            return (int) DEOPT_INVOKER.invokeExact();
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:186", ignored); 
            return 0;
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
                    ctx = UNSAFE.getReference(mcs, UNSAFE.objectFieldOffset(f));
                    break;
                }
            }
            if (ctx != null)
            {
                long before16 = UNSAFE.getLong(ctx, 16L);
                long before12 = UNSAFE.getLong(ctx, 12L);
                int sink = 0;
                for (int i = 0; i < 20000; i++)
                {
                    sink += probeInvoke(mcs);
                }
                if (sink != Integer.MIN_VALUE)
                {
                    long after16 = UNSAFE.getLong(ctx, 16L);
                    long after12 = UNSAFE.getLong(ctx, 12L);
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
                ? UNSAFE.getInt(nmethod + _comp_level_offset) : 0;
    }

    private static final void mark4deoptimization(long nmethod) {
        long markOff = ensureMarkedForDeoptOffset();
        if (nmethod != 0L && markOff > 0L) {
            UNSAFE.putByte(nmethod + markOff, _marked_for_deoptimization_value);
        }
    }

    private static final void lockNMethod(long nmethod)
    {
        if (nmethod == 0L || _lock_count_offset <= 0L) return;
        UNSAFE.getAndAddInt(null, nmethod + _lock_count_offset, 1);
    }

    private static final void unlockNMethod(long nmethod)
    {
        if (nmethod == 0L || _lock_count_offset <= 0L) return;
        long targetAddress = nmethod + _lock_count_offset;
        int prev;
        do {
            prev = UNSAFE.getIntVolatile(null, targetAddress);
            if (prev <= 0) return;
        } while (!UNSAFE.compareAndSetInt(null, targetAddress, prev, prev - 1));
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
            UNSAFE.putByte(nmethod + markOff, _marked_for_deoptimization_value);
            return true;
        } finally {
            unlockNMethod(nmethod);
        }
    }

    static final boolean hasCompiledCode(long method) {
        if (!boot_AliceHotSpot.isValidMethodPtr(method) || boot_AliceHotSpot.Method_code_offset <= 0L) {
            return false;
        }
        long nm = UNSAFE.getLong(method + boot_AliceHotSpot.Method_code_offset);
        return boot_AliceHotSpot.isValidLiveNMethod(nm, method);
    }

    private static final boolean isDeoptTriggerCompiled() {
        if (DEOPT_TRIGGER_METHOD == 0L || boot_AliceHotSpot.Method_code_offset <= 0L || _comp_level_offset <= 0L) {
            return false;
        }
        long nm = UNSAFE.getLong(DEOPT_TRIGGER_METHOD + boot_AliceHotSpot.Method_code_offset);
        return boot_AliceHotSpot.isValidLiveNMethod(nm, DEOPT_TRIGGER_METHOD)
                && UNSAFE.getInt(nm + _comp_level_offset) == 4;
    }

    private static final boolean prepareDeoptTrigger() {
        if (triggerDeoptExhausted || setCallSiteTargetNormal == null || ensureMarkedForDeoptOffset() <= 0L) {
            return false;
        }
        synchronized (DEOPT_SITE) {
            try {
                if (isDeoptTriggerCompiled()) {
                    return true;
                }
                if (DEOPT_TRIGGER_METHOD != 0L) {
                    int curAcc = boot_AliceHotSpot.getMethodAccessFlags(DEOPT_TRIGGER_METHOD);
                    boot_AliceHotSpot.restoreMethodCompilable(DEOPT_TRIGGER_METHOD, curAcc);
                }
                int sink = 0;
                long budgetNs = deoptSuccessCount == 0 ? 25_000_000L : 8_000_000L;
                int maxRounds = deoptSuccessCount == 0 ? 64 : 16;
                long deadline = System.nanoTime() + budgetNs;
                for (int round = 0; round < maxRounds && System.nanoTime() < deadline; round++) {
                    for (int i = 0; i < 2000; i++) {
                        sink += deoptTriggerCall();
                    }
                    if (isDeoptTriggerCompiled()) {
                        triggerDeoptFailures = 0;
                        return true;
                    }
                    Thread.yield();
                }
                if (sink == Integer.MIN_VALUE) {
                    deoptSequence++;
                }
                boolean compiled = isDeoptTriggerCompiled();
                if (compiled) {
                    triggerDeoptFailures = 0;
                } else {
                    triggerDeoptFailures++;
                    if (deoptSuccessCount > 0 || triggerDeoptFailures >= 3) {
                        triggerDeoptExhausted = true;
                    }
                }
                return compiled;
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:331", ignored); 
                return false;
            }
        }
    }

    private static final boolean flushDeoptSafepoint() {
        if (setCallSiteTargetNormal == null || ensureMarkedForDeoptOffset() <= 0L) {
            return false;
        }
        synchronized (DEOPT_SITE) {
            try {
                if (!isDeoptTriggerCompiled() && !prepareDeoptTrigger()) {
                    return false;
                }
                int next = ++deoptSequence;
                setCallSiteTargetNormal.invoke(DEOPT_SITE, MethodHandles.constant(int.class, next));
                boolean ok = DEOPT_TRIGGER_METHOD == 0L || !hasCompiledCode(DEOPT_TRIGGER_METHOD);
                if (ok) {
                    deoptSuccessCount++;
                }
                return ok;
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:353", ignored); 
                return false;
            }
        }
    }

    private static final boolean clearKlassDependenciesOnly(long holderKlass) {
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(holderKlass) || !CallSiteContextAvailable) {
            return false;
        }
        long dep = UNSAFE.getAndSetLong(null, holderKlass + _dependencies_offset, 0L);
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(dep)) {
            return false;
        }
        try {
            Object contextObject = UNSAFE.allocateInstance(CallSiteContext);
            UNSAFE.putLong(contextObject, CallSiteContext_vmdependencies_offset, dep);
            clearCallSiteContext.invoke(contextObject);
            return true;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("MethodDecompiler.java:378", ignored);
            return false;
        }
    }

    private static final boolean markMethodAndKlassOnly(long method, long holderKlass) {
        boolean marked = false;
        if (boot_AliceHotSpot.isValidMethodPtr(method) && boot_AliceHotSpot.Method_code_offset > 0L) {
            long nmethod = UNSAFE.getLong(method + boot_AliceHotSpot.Method_code_offset);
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
                    long nm = UNSAFE.getLong(m + boot_AliceHotSpot.Method_code_offset);
                    if (safeMarkNMethodForDeopt(nm, m)) {
                        marked = true;
                    }
                }
            }
            if (boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset > 0L) {
                long osrNm = UNSAFE.getLong(ik + boot_AliceHotSpot.InstanceKlass_osr_nmethods_head_offset);
                int guard = 0;
                while (boot_AliceHotSpot.isValidLiveNMethod(osrNm, 0L) && guard++ < 64) {
                    long nextOsr = 0L;
                    lockNMethod(osrNm);
                    try {
                        if (boot_AliceHotSpot.isValidLiveNMethod(osrNm, 0L)) {
                            UNSAFE.putByte(osrNm + markOff, _marked_for_deoptimization_value);
                            marked = true;
                            if (boot_AliceHotSpot.nmethod_osr_link_offset > 0L) {
                                nextOsr = UNSAFE.getLong(osrNm + boot_AliceHotSpot.nmethod_osr_link_offset);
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
        boolean any = false;
        if (modifiedClasses != null && !modifiedClasses.isEmpty()) {
            for (Class<?> cls : modifiedClasses) {
                if (cls != null) {
                    any |= markClassOnly(cls, true);
                }
            }
        }
        if (callerClasses != null && !callerClasses.isEmpty() && ensureMarkedForDeoptOffset() > 0L) {
            for (Class<?> cls : callerClasses) {
                if (cls != null && (modifiedClasses == null || !modifiedClasses.contains(cls))) {
                    any |= markClassOnly(cls, false);
                }
            }
        }
        if (any) {
            return flushDeoptSafepoint();
        }
        return false;
    }

    static final void resetClass(Class<?> targetClass)
    {
    }
}
