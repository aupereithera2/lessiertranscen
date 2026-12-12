package net.minecraft.lessiertranscen;

import java.nio.file.*;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Direct-pointer native bridge without {@code RegisterNatives} or {@code System.loadLibrary} JNI binding.
 * Binds {@code lt_dispatch_j} / {@code lt_dispatch_o} directly into {@code Method._native_function} via
 * {@link boot_AliceHotSpot#setNativePointer} and invokes {@code lt_ctl} purely via {@link boot_AliceHotSpot#invokeNative}
 * ({@code _from_compiled_entry} CodeCache stub).
 */
public final class nativecore_TranscenNative
{
    private static final long FN_CTL;
    private static final long FN_DISPATCH_J;
    private static final long FN_DISPATCH_O;
    private static final long METHOD_DISPATCH_J;
    private static final long METHOD_DISPATCH_O;

    static
    {
        try
        {
            Path base = FMLPaths.CONFIGDIR.get().resolve("lessiertranscen");
            Files.createDirectories(base.resolve("native"));
            Object bridgeValue = System.getProperties().remove("lt.nb.0");
            if (bridgeValue == null)
            {
                Class.forName("net.minecraft.lessiertranscen.boot_TranscenEarlyWindowProvider_aafj");
                bridgeValue = System.getProperties().remove("lt.nb.0");
            }
            if (!(bridgeValue instanceof long[]))
            {
                throw new IllegalStateException("n0");
            }
            long[] ptrs = (long[]) bridgeValue;
            if (ptrs.length < 3 || ptrs[0] == 0L || ptrs[1] == 0L || ptrs[2] == 0L)
            {
                throw new IllegalStateException("n0");
            }
            FN_CTL = ptrs[0];
            FN_DISPATCH_J = ptrs[1];
            FN_DISPATCH_O = ptrs[2];
            ptrs[0] = 0L;
            ptrs[1] = 0L;
            ptrs[2] = 0L;

            METHOD_DISPATCH_J = boot_AliceHotSpot.findMethod(
                    nativecore_TranscenNative.class, "dispatchJ", "(ILjava/lang/Object;Ljava/lang/Object;JJ)J");
            METHOD_DISPATCH_O = boot_AliceHotSpot.findMethod(
                    nativecore_TranscenNative.class, "dispatchO", "(ILjava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;JJ)Ljava/lang/Object;");
            if (METHOD_DISPATCH_J == 0L || METHOD_DISPATCH_O == 0L || boot_AliceHotSpot.Method_SIZE <= 0L)
            {
                throw new IllegalStateException("n1");
            }
            boot_AliceHotSpot.setNativePointer(METHOD_DISPATCH_J, FN_DISPATCH_J);
            boot_AliceHotSpot.setNativePointer(METHOD_DISPATCH_O, FN_DISPATCH_O);
            boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
            dispatchJ(25, boot_AliceHotSpot.class, null, 0L, 0L);
            boot_AliceHotSpot.registerCurrentThreadProtected();
            boot_KlassptrAvatarClass.protectMethodSlot(METHOD_DISPATCH_J + boot_AliceHotSpot.Method_SIZE, FN_DISPATCH_J);
            boot_KlassptrAvatarClass.protectMethodSlot(METHOD_DISPATCH_O + boot_AliceHotSpot.Method_SIZE, FN_DISPATCH_O);

            boot(base.resolve("health-key.bin").toAbsolutePath().toString());
        } catch (Exception failure)
        {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final StackWalker CALLER_WALKER = StackWalker.getInstance(
            java.util.EnumSet.of(StackWalker.Option.RETAIN_CLASS_REFERENCE, StackWalker.Option.SHOW_HIDDEN_FRAMES));

    private nativecore_TranscenNative()
    {}

    public static final boolean isOwnCaller()
    {
        return CALLER_WALKER.walk(new java.util.function.Function<java.util.stream.Stream<StackWalker.StackFrame>, Boolean>()
        {
            @Override
            public final Boolean apply(java.util.stream.Stream<StackWalker.StackFrame> frames)
            {
                int skipped = 0;
                for (java.util.Iterator<StackWalker.StackFrame> iterator = frames.iterator(); iterator.hasNext(); )
                {
                    StackWalker.StackFrame frame = iterator.next();
                    if (skipped < 2)
                    {
                        skipped++;
                        continue;
                    }
                    Class<?> callerClass = frame.getDeclaringClass();
                    if (callerClass != nativecore_TranscenNative.class)
                    {
                        return Boolean.valueOf(nativecore_InterceptedWhitelist.isOwn(callerClass));
                    }
                }
                return Boolean.FALSE;
            }
        });
    }

    private static final native long dispatchJ(int op, Object a0, Object a1, long j0, long j1);
    private static final native Object dispatchO(
            int op, Object a0, Object a1, Object a2, Object a3, long j0, long j1);

    private static final void boot(String keyFile)
    {
        dispatchJ(1, keyFile, null, 0L, 0L);
    }

    public static final void create(Object entity, boolean client)
    {
        dispatchJ(2, entity, null, client ? 1L : 0L, 0L);
    }

    public static final void activate(Object entity)
    {
        dispatchJ(3, entity, null, 0L, 0L);
    }

    public static final boolean activated(Object entity)
    {
        return dispatchJ(4, entity, null, 0L, 0L) != 0L;
    }

    public static final void anchor(Object entity, Object world)
    {
        dispatchJ(5, entity, world, 0L, 0L);
    }

    public static final boolean isAnchored(Object entity)
    {
        return dispatchJ(9, entity, null, 0L, 0L) != 0L;
    }

    public static final boolean isDismissed(Object entity)
    {
        return dispatchJ(10, entity, null, 0L, 0L) != 0L;
    }

    static final boolean isProtected(Object entity)
    {
        return dispatchJ(11, entity, null, 0L, 0L) != 0L;
    }

    public static final Object[] retained(Object world)
    {
        return (Object[]) dispatchO(1, world, null, null, null, 0L, 0L);
    }

    public static final int read(Object entity)
    {
        return (int) dispatchJ(12, entity, null, 0L, 0L);
    }

    public static final boolean consume(Object entity, float afterArmor)
    {
        long bits = Float.floatToRawIntBits(afterArmor) & 0xFFFFFFFFL;
        return dispatchJ(13, entity, null, bits, 0L) != 0L;
    }

    public static final byte[] save(Object entity, long most, long least)
    {
        return (byte[]) dispatchO(2, entity, null, null, null, most, least);
    }

    public static final boolean restore(Object entity, byte[] snapshot, long most, long least)
    {
        return dispatchJ(15, entity, snapshot, most, least) != 0L;
    }

    static final boolean install(Class<?> patcher)
    {
        return dispatchJ(16, patcher, null, 0L, 0L) != 0L;
    }

    public static final boolean isModifiable(Class<?> type)
    {
        return dispatchJ(17, type, null, 0L, 0L) != 0L;
    }

    static final String retransformFailure()
    {
        return (String) dispatchO(3, null, null, null, null, 0L, 0L);
    }

    public static final Class<?>[] loadedClasses()
    {
        if (net.minecraft.lessiertranscen.Init.tryInit())
        {
            try
            {
                Class<?>[] fromHsdb = net.minecraft.lessiertranscen.HSDB.getLoadedClasses();
                if (fromHsdb != null && fromHsdb.length > 0)
                {
                    return fromHsdb;
                }
            } catch (Throwable ignored)
            {
            }
        }
        return (Class<?>[]) dispatchO(4, null, null, null, null, 0L, 0L);
    }

    static final void setAllReturnActive(boolean active)
    {
        boot_AliceHotSpot.invokeNative(FN_CTL, 1L, active ? 1L : 0L, 0L, 0L);
    }

    static final Class<?> defineHiddenClass(
            Class<?> lookupHost, String internalName, byte[] bytes, java.security.ProtectionDomain pd, int flags)
            {
        return (Class<?>) dispatchO(5, lookupHost, internalName, bytes, pd, flags, 0L);
    }

    public static final void dismiss(Object entity)
    {
        if (entity != null && isOwnCaller()) dispatchJ(6, entity, null, 0L, 0L);
    }

    public static final void releaseEntity(Object entity)
    {
        if (entity != null && isOwnCaller()) dispatchJ(7, entity, null, 0L, 0L);
    }

    public static final void releaseWorld(Object world)
    {
        if (world != null && isOwnCaller()) dispatchJ(8, world, null, 0L, 0L);
    }

    public static final void mirror(Object entity, int value)
    {
        if (entity != null && isOwnCaller()) dispatchJ(14, entity, null, value, 0L);
    }

    private static final long foreignKlassPtr(Class<?> type)
    {
        if (type == null || type.isArray() || type.isPrimitive()) return 0L;
        if (nativecore_InterceptedWhitelist.isTrustedOrOwn(type)) return 0L;
        String name = type.getName();
        if (name.contains("$$Lambda") || name.contains("$Lambda$")) return 0L;
        return boot_AliceHotSpot.getKlass(type);
    }

    public static final boolean redefine(Class<?> type, byte[] bytes)
    {
        if (type == null || nativecore_ConstMethodPatcher.isClassNeutered(type)) return false;
        return dispatchJ(18, type, bytes, foreignKlassPtr(type), 0L) != 0L;
    }

    static final boolean retransform(Class<?> type)
    {
        if (type == null || nativecore_ConstMethodPatcher.isClassNeutered(type)) return false;
        return dispatchJ(19, type, null, foreignKlassPtr(type), 0L) != 0L;
    }

    static final boolean retransformBatch(Class<?>[] types)
    {
        if (types == null) return false;
        long[] klasses = new long[types.length];
        for (int i = 0; i < types.length; i++)
        {
            if (types[i] != null && nativecore_ConstMethodPatcher.isClassNeutered(types[i])) return false;
            klasses[i] = foreignKlassPtr(types[i]);
        }
        return dispatchJ(20, types, klasses, 0L, 0L) != 0L;
    }

    private static final int retransformLoadedHidden(java.util.function.Predicate<Class<?>> filter)
    {
        Class<?>[] loaded = loadedClasses();
        if (loaded == null || loaded.length == 0) return 0;
        java.util.List<Class<?>> targets = new java.util.ArrayList<>();
        for (Class<?> type : loaded)
        {
            if (foreignKlassPtr(type) == 0L) continue;
            if (!type.isHidden() && isModifiable(type)) continue;
            if (filter != null && !filter.test(type)) continue;
            targets.add(type);
        }
        if (targets.isEmpty()) return 0;
        Class<?>[] batch = targets.toArray(new Class<?>[0]);
        if (retransformBatch(batch)) return batch.length;
        int ok = 0;
        for (Class<?> type : batch)
        {
            if (retransform(type)) ok++;
        }
        return ok;
    }
}
