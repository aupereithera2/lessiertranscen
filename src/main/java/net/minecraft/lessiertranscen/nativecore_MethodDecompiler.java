package net.minecraft.lessiertranscen;

import sun.misc.Unsafe;

import java.lang.invoke.CallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MutableCallSite;
import java.lang.reflect.Field;
import java.util.Collection;

/**
 * Direct port of mcst12345's AliceAPI {@code alice.injector.nativecore_MethodDecompiler} for JDK 17 HotSpot,
 * preserving exact AliceAPI method names ({@link #getCompLevel}, {@link #mark4deoptimization},
 * {@link #lockNMethod}, {@link #unlockNMethod}, {@link #tryDecompile}).
 */
public final class nativecore_MethodDecompiler
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.unsafe();

    private static volatile long _marked_for_deoptimization_offset = boot_AliceHotSpot.CompiledMethod_mark_for_deopt_offset;
    private static volatile boolean markOffsetProbed;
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
            MethodHandles.Lookup lk = boot_AliceHotSpot.trustedLookup();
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
        {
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
                    siteCtx = UNSAFE.getObject(DEOPT_SITE, UNSAFE.objectFieldOffset(f));
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
        DEOPT_SITE_CONTEXT = siteCtx;
        long trigMethod = 0L;
        try {
            for (long m : boot_AliceHotSpot.listMethods(nativecore_MethodDecompiler.class)) {
                if (m != 0L && "deoptTriggerCall".equals(boot_AliceHotSpot.getMethodName(m))) {
                    trigMethod = m;
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
        DEOPT_TRIGGER_METHOD = trigMethod;
    }

    private static final long ensureMarkedForDeoptOffset() {
        long off = _marked_for_deoptimization_offset;
        if (off > 0L || markOffsetProbed) return off;
        synchronized (PROBE_DEOPT_SITE) {
            off = _marked_for_deoptimization_offset;
            if (off > 0L || markOffsetProbed) return off;
            off = probeMarkForDeoptOffset();
            _marked_for_deoptimization_offset = off;
            markOffsetProbed = true;
            return off;
        }
    }

    private static final int probeDeoptCall() {
        try {
            return (int) PROBE_DEOPT_INVOKER.invokeExact();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static final long probeMarkForDeoptOffset() {
        long methodOff = boot_AliceHotSpot.CompiledMethod_method_offset;
        if (methodOff < 8L || boot_AliceHotSpot.Method_code_offset <= 0L || _comp_level_offset <= 0L) return -1L;
        try {
            long probePtr = 0L;
            for (long m : boot_AliceHotSpot.listMethods(nativecore_MethodDecompiler.class)) {
                if (m != 0L && "probeDeoptCall".equals(boot_AliceHotSpot.getMethodName(m))) {
                    probePtr = m;
                    break;
                }
            }
            if (probePtr == 0L) return -1L;
            int sink = 0;
            long nm = 0L;
            for (int r = 0; r < 40; r++) {
                for (int i = 0; i < 4000; i++) {
                    sink += probeDeoptCall();
                }
                nm = UNSAFE.getLong(probePtr + boot_AliceHotSpot.Method_code_offset);
                if (nm != 0L && UNSAFE.getInt(nm + _comp_level_offset) == 4) break;
                Thread.yield();
            }
            if (sink == Integer.MIN_VALUE || nm == 0L || UNSAFE.getInt(nm + _comp_level_offset) != 4) return -1L;
            long scanStart = methodOff - 16L;
            if (scanStart < 64L) scanStart = 64L;
            int span = (int) (methodOff - scanStart);
            byte[] before = new byte[span];
            for (int i = 0; i < span; i++) {
                before[i] = UNSAFE.getByte(nm + scanStart + i);
            }
            PROBE_DEOPT_SITE.setTarget(MethodHandles.constant(int.class, 2));
            for (int i = 0; i < span; i++) {
                byte after = UNSAFE.getByte(nm + scanStart + i);
                if (before[i] == 0 && (after == 1 || after == 2)) {
                    return scanStart + i;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1L;
    }

    private static final int deoptTriggerCall() {
        try {
            return (int) DEOPT_INVOKER.invokeExact();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private nativecore_MethodDecompiler()
    {}

    private static final int probeInvoke(MutableCallSite cs)
    {
        try
        {
            return (int) cs.dynamicInvoker().invokeExact();
        } catch (Throwable ignored)
        {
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
                    ctx = UNSAFE.getObject(mcs, UNSAFE.objectFieldOffset(f));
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
        {
        }
        return 16L;
    }

    private static final int getCompLevel(long nmethod)
    {
        return (nmethod != 0L && _comp_level_offset > 0L) ? UNSAFE.getInt(nmethod + _comp_level_offset) : 0;
    }

    private static final void mark4deoptimization(long nmethod) {
        long markOff = ensureMarkedForDeoptOffset();
        if (nmethod != 0L && markOff > 0L) {
            UNSAFE.putByte(nmethod + markOff, (byte) 1);
        }
    }

    private static final void lockNMethod(long nmethod)
    {
        if (nmethod == 0L || _lock_count_offset <= 0L) return;
        long targetAddress = nmethod + _lock_count_offset;
        int lock = UNSAFE.getInt(targetAddress);
        UNSAFE.loadFence();
        UNSAFE.storeFence();
        UNSAFE.putInt(targetAddress, lock + 1);
        UNSAFE.fullFence();
    }

    private static final void unlockNMethod(long nmethod)
    {
        if (nmethod == 0L || _lock_count_offset <= 0L) return;
        long targetAddress = nmethod + _lock_count_offset;
        int lock = UNSAFE.getInt(targetAddress);
        UNSAFE.loadFence();
        if (lock <= 0) return;
        UNSAFE.storeFence();
        UNSAFE.putInt(targetAddress, lock - 1);
        UNSAFE.fullFence();
    }

    private static final boolean isDeoptTriggerCompiled() {
        if (DEOPT_TRIGGER_METHOD == 0L || boot_AliceHotSpot.Method_code_offset <= 0L || _comp_level_offset <= 0L) return false;
        long nm = UNSAFE.getLong(DEOPT_TRIGGER_METHOD + boot_AliceHotSpot.Method_code_offset);
        return nm != 0L && UNSAFE.getInt(nm + _comp_level_offset) == 4;
    }

    private static final void prepareDeoptTrigger() {
        if (setCallSiteTargetNormal == null || ensureMarkedForDeoptOffset() <= 0L) return;
        synchronized (DEOPT_SITE) {
            try {
                if (!isDeoptTriggerCompiled()) {
                    if (DEOPT_TRIGGER_METHOD != 0L && boot_AliceHotSpot.Method_method_data_offset > 0L
                            && (deoptSequence & 7) == 0) {
                        UNSAFE.putLong(DEOPT_TRIGGER_METHOD + boot_AliceHotSpot.Method_method_data_offset, 0L);
                    }
                    int sink = 0;
                    for (int round = 0; round < 50; round++) {
                        for (int i = 0; i < 4000; i++) {
                            sink += deoptTriggerCall();
                        }
                        if (isDeoptTriggerCompiled()) {
                            break;
                        }
                        Thread.yield();
                    }
                    if (sink == Integer.MIN_VALUE) {
                        deoptSequence++;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static final void flushDeoptSafepoint() {
        if (setCallSiteTargetNormal == null || ensureMarkedForDeoptOffset() <= 0L) return;
        synchronized (DEOPT_SITE) {
            try {
                if (!isDeoptTriggerCompiled()) {
                    prepareDeoptTrigger();
                }
                int next = ++deoptSequence;
                setCallSiteTargetNormal.invoke(DEOPT_SITE, MethodHandles.constant(int.class, next));
            } catch (Throwable ignored) {
            }
        }
    }

    private static final boolean markMethodAndKlassOnly(long method, long holderKlass) {
        boolean marked = false;
        if (method != 0L && boot_AliceHotSpot.Method_code_offset > 0L) {
            long nmethod = UNSAFE.getLong(method + boot_AliceHotSpot.Method_code_offset);
            if (nmethod != 0L) {
                lockNMethod(nmethod);
                mark4deoptimization(nmethod);
                unlockNMethod(nmethod);
                marked = true;
            }
        }
        if (holderKlass != 0L && CallSiteContextAvailable) {
            long dep = UNSAFE.getAndSetLong(null, holderKlass + _dependencies_offset, 0L);
            if (dep != 0L) {
                marked = true;
                try {
                    Object contextObject = UNSAFE.allocateInstance(CallSiteContext);
                    UNSAFE.putLong(contextObject, CallSiteContext_vmdependencies_offset, dep);
                    clearCallSiteContext.invoke(contextObject);
                } catch (Throwable ignored) {
                }
            }
        }
        return marked;
    }

    private static final void tryDecompile(long method, long holderKlass) {
        prepareDeoptTrigger();
        if (markMethodAndKlassOnly(method, holderKlass)) {
            flushDeoptSafepoint();
        }
    }

    private static final boolean markClassOnly(Class<?> targetClass) {
        if (targetClass == null) return false;
        long ik = boot_AliceHotSpot.getKlass(targetClass);
        if (ik == 0L) return false;
        boolean marked = false;
        long firstMethod = 0L;
        for (long m : boot_AliceHotSpot.listMethods(targetClass)) {
            if (m == 0L) continue;
            if (firstMethod == 0L) firstMethod = m;
            if (boot_AliceHotSpot.Method_code_offset > 0L) {
                long nm = UNSAFE.getLong(m + boot_AliceHotSpot.Method_code_offset);
                if (nm != 0L) {
                    lockNMethod(nm);
                    mark4deoptimization(nm);
                    unlockNMethod(nm);
                    marked = true;
                }
            }
        }
        marked |= markMethodAndKlassOnly(firstMethod, ik);
        return marked;
    }

    static final boolean tryDecompile(Class<?> targetClass) {
        prepareDeoptTrigger();
        if (!markClassOnly(targetClass)) return false;
        flushDeoptSafepoint();
        return true;
    }

    static final boolean tryDecompileHierarchy(Class<?> cls, Class<?> safeSuper, boolean force) {
        if (cls == null) return false;
        prepareDeoptTrigger();
        boolean any = false;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            any |= markClassOnly(cur);
            if (cur == safeSuper) break;
        }
        if (any) {
            flushDeoptSafepoint();
        }
        return any;
    }

    static final boolean tryDecompileClassesBatch(Collection<Class<?>> classes, boolean force) {
        if (classes == null || classes.isEmpty()) return false;
        prepareDeoptTrigger();
        boolean any = false;
        for (Class<?> cls : classes) {
            if (cls != null) {
                any |= markClassOnly(cls);
            }
        }
        if (any) {
            flushDeoptSafepoint();
        }
        return any;
    }

    static final void resetClass(Class<?> targetClass)
    {
    }
}
