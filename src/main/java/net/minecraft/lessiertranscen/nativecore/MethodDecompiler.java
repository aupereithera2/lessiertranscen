package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import sun.misc.Unsafe;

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
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();

    private static final long _marked_for_deoptimization_offset = AliceHotSpot.CompiledMethod_mark_for_deopt_offset;
    private static final long _state_offset = AliceHotSpot.nmethod_state_offset;
    private static final long _lock_count_offset = AliceHotSpot.nmethod_lock_count_offset;
    private static final long _comp_level_offset = AliceHotSpot.nmethod_comp_level_offset;
    private static final long _dependencies_offset = AliceHotSpot.InstanceKlass_dep_context_offset;

    private static final Class<?> MHN;
    private static final boolean CallSiteContextAvailable;
    private static final Class<?> CallSiteContext;
    private static final MethodHandle setCallSiteTargetNormal;
    private static final MethodHandle clearCallSiteContext;
    private static final long CallSiteContext_vmdependencies_offset;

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
            MethodHandles.Lookup lk = AliceHotSpot.trustedLookup();
            mhn = Class.forName("java.lang.invoke.MethodHandleNatives");
            setTarget = lk.findStatic(mhn, "setCallSiteTargetNormal",
                    MethodType.methodType(void.class, CallSite.class, MethodHandle.class));
            int ver = Runtime.version().feature();
            if (ver > 8 && ver < 21)
            {
                csc = Class.forName("java.lang.invoke.MethodHandleNatives$CallSiteContext");
                clearCtx = lk.findStatic(mhn, "clearCallSiteContext",
                        MethodType.methodType(void.class, csc));
                for (Field f : AliceHotSpot.getDeclaredFieldsBypass(csc))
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
    }

    private MethodDecompiler()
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
            for (Field f : AliceHotSpot.getDeclaredFieldsBypass(CallSite.class))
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

    public static final int getCompLevel(long nmethod)
    {
        return (nmethod != 0L && _comp_level_offset > 0L) ? UNSAFE.getInt(nmethod + _comp_level_offset) : 0;
    }

    public static final void mark4deoptimization(long nmethod)
    {
        if (nmethod != 0L && _marked_for_deoptimization_offset > 0L)
        {
            UNSAFE.putByte(nmethod + _marked_for_deoptimization_offset, (byte) 1);
        }
    }

    public static final void lockNMethod(long nmethod)
    {
        if (nmethod == 0L || _lock_count_offset <= 0L) return;
        long targetAddress = nmethod + _lock_count_offset;
        int lock = UNSAFE.getInt(targetAddress);
        UNSAFE.loadFence();
        UNSAFE.storeFence();
        UNSAFE.putInt(targetAddress, lock + 1);
        UNSAFE.fullFence();
    }

    public static final void unlockNMethod(long nmethod)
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

    private static final void flushDeoptSafepoint()
    {
        if (setCallSiteTargetNormal != null && _marked_for_deoptimization_offset > 0L)
        {
            try
            {
                MutableCallSite mcs = new MutableCallSite(MethodHandles.constant(long.class, 0L));
                setCallSiteTargetNormal.invoke(mcs, MethodHandles.constant(long.class, 114514191980L));
            } catch (Throwable ignored)
            {
            }
        }
    }

    private static final void markMethodAndKlassOnly(long method, long holderKlass)
    {
        if (method != 0L && AliceHotSpot.Method_code_offset > 0L)
        {
            long nmethod = UNSAFE.getLong(method + AliceHotSpot.Method_code_offset);
            if (nmethod != 0L)
            {
                lockNMethod(nmethod);
                mark4deoptimization(nmethod);
                unlockNMethod(nmethod);
            }
        }
        if (holderKlass != 0L && CallSiteContextAvailable)
        {
            long dep = UNSAFE.getAndSetLong(null, holderKlass + _dependencies_offset, 0L);
            if (dep != 0L)
            {
                try
                {
                    Object contextObject = UNSAFE.allocateInstance(CallSiteContext);
                    UNSAFE.putLong(contextObject, CallSiteContext_vmdependencies_offset, dep);
                    clearCallSiteContext.invoke(contextObject);
                } catch (Throwable ignored)
                {
                }
            }
        }
    }

    public static final void tryDecompile(long method, long holderKlass)
    {
        markMethodAndKlassOnly(method, holderKlass);
        flushDeoptSafepoint();
    }

    private static final boolean markClassOnly(Class<?> targetClass)
    {
        if (targetClass == null) return false;
        long ik = AliceHotSpot.getKlass(targetClass);
        if (ik == 0L) return false;
        long firstMethod = 0L;
        for (long m : AliceHotSpot.listMethods(targetClass))
        {
            if (m == 0L) continue;
            if (firstMethod == 0L) firstMethod = m;
            if (AliceHotSpot.Method_code_offset > 0L)
            {
                long nm = UNSAFE.getLong(m + AliceHotSpot.Method_code_offset);
                if (nm != 0L)
                {
                    lockNMethod(nm);
                    mark4deoptimization(nm);
                    unlockNMethod(nm);
                }
            }
        }
        markMethodAndKlassOnly(firstMethod, ik);
        return true;
    }

    public static final boolean tryDecompile(Class<?> targetClass)
    {
        if (!markClassOnly(targetClass)) return false;
        flushDeoptSafepoint();
        return true;
    }

    static final boolean tryDecompileHierarchy(Class<?> cls, Class<?> safeSuper, boolean force)
    {
        if (cls == null) return false;
        boolean any = false;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            any |= markClassOnly(cur);
            if (cur == safeSuper) break;
        }
        if (any)
        {
            flushDeoptSafepoint();
        }
        return any;
    }

    static final boolean tryDecompileClassesBatch(Collection<Class<?>> classes, boolean force)
    {
        if (classes == null || classes.isEmpty()) return false;
        boolean any = false;
        for (Class<?> cls : classes)
        {
            if (cls != null)
            {
                any |= markClassOnly(cls);
            }
        }
        if (any)
        {
            flushDeoptSafepoint();
        }
        return any;
    }

    static final void resetClass(Class<?> targetClass)
    {
    }
}
