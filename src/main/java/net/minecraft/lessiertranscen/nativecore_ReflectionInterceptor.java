package net.minecraft.lessiertranscen;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import jdk.internal.misc.Unsafe;

import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code @PolymorphicSignature} {@link MethodHandle} and recursive reflection interceptor inspired by
 * mcst12345's AliceAPI {@code nativecore_ReflectionInterceptor}.
 *
 * <p>Uses {@code invokedynamic} bootstrap + {@code Lookup.revealDirect} (zero per-callsite class generation,
 * zero reflection overhead) to close the {@code MethodHandle.invoke}/{@code invokeExact}/{@code invokeWithArguments}
 * bypass gap while preserving AliceAPI's {@code checkMethodHandle} and recursive {@code invoke} unwrap semantics.</p>
 */
public final class nativecore_ReflectionInterceptor
{
    private static final MethodHandles.Lookup LOOKUP = boot_AliceHotSpot.TRUSTED_LOOKUP;
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final Object[] EMPTY_ARGS = new Object[0];
    private static final MethodHandle DISPATCH_MH;
    private static final MethodHandle VARHANDLE_DISPATCH_MH;
    private static final Class<?> NATIVE_METHOD_ACCESSOR_CLASS;
    private static final long NATIVE_ACCESSOR_METHOD_OFFSET;
    private static final ClassValue<long[]> MH_REF_OFFSETS = new ClassValue<>()
    {
        @Override
        protected final long[] computeValue(Class<?> cls)
        {
            List<Long> offsets = new ArrayList<>(6);
            for (Class<?> current = cls; current != null && current != Object.class; current = current.getSuperclass())
            {
                for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(current))
                {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    String fieldName = field.getName();
                    if (fieldName.equals("type") || fieldName.equals("form") || fieldName.equals("asTypeCache")) continue;
                    try
                    {
                        offsets.add(UNSAFE.objectFieldOffset(field));
                    } catch (Throwable ignored)
                    {}
                }
            }
            long[] arr = new long[offsets.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = offsets.get(i);
            return arr;
        }
    };

    static
    {
        try
        {
            DISPATCH_MH = LOOKUP.findStatic(
                    nativecore_ReflectionInterceptor.class,
                    "dispatch",
                    MethodType.methodType(
                            Object.class,
                            Class.class,
                            MethodType.class,
                            boolean.class,
                            MethodHandle.class,
                            Object[].class));
            VARHANDLE_DISPATCH_MH = LOOKUP.findStatic(
                    nativecore_ReflectionInterceptor.class,
                    "dispatchVarHandle",
                    MethodType.methodType(
                            Object.class,
                            Class.class,
                            String.class,
                            VarHandle.class,
                            Object[].class));
        } catch (ReflectiveOperationException e)
        {
            throw new IllegalStateException("Cannot bind nativecore_ReflectionInterceptor.dispatch", e);
        }

        Class<?> accessorCls = null;
        long methodOff = -1L;
        try
        {
            accessorCls = Class.forName("jdk.internal.reflect.NativeMethodAccessorImpl");
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(accessorCls))
            {
                if ("method".equals(field.getName()))
                {
                    methodOff = UNSAFE.objectFieldOffset(field);
                    break;
                }
            }
        } catch (Throwable ignored)
        {
            accessorCls = null;
            methodOff = -1L;
        }
        NATIVE_METHOD_ACCESSOR_CLASS = accessorCls;
        NATIVE_ACCESSOR_METHOD_OFFSET = methodOff;
    }

    private nativecore_ReflectionInterceptor()
    {}

    /**
     * {@code invokedynamic} bootstrap target for rewritten {@code MethodHandle.invoke} and
     * {@code MethodHandle.invokeExact} call sites on foreign mod classes.
     */
    public static final CallSite bootstrap(MethodHandles.Lookup caller, String name, MethodType callType)
    {
        int argCount = callType.parameterCount() - 1;
        Class<?> retType = callType.returnType();
        MethodType expectedTargetType = callType.dropParameterTypes(0, 1);
        boolean exact = "invokeExact".equals(name);
        MethodHandle bound = MethodHandles.insertArguments(DISPATCH_MH, 0, retType, expectedTargetType, exact);
        MethodHandle adapted = bound.asCollector(1, Object[].class, argCount).asType(callType);
        return new ConstantCallSite(adapted);
    }

    /** Direct hook for {@code MethodHandle.invokeWithArguments(Object...)}. */
    public static final Object invokeWithArguments(MethodHandle target, Object[] args) throws Throwable
    {
        if (target == null)
        {
            throw new NullPointerException("MethodHandle target is null");
        }
        Object[] effective = args == null ? EMPTY_ARGS : args;
        return dispatch(Object.class, target.type(), false, target, effective);
    }

    /** Direct hook for {@code MethodHandle.invokeWithArguments(List<?>)}. */
    public static final Object invokeWithArgumentsList(MethodHandle target, List<?> args) throws Throwable
    {
        if (target == null)
        {
            throw new NullPointerException("MethodHandle target is null");
        }
        Object[] effective = args == null ? EMPTY_ARGS : args.toArray();
        return dispatch(Object.class, target.type(), false, target, effective);
    }

    /**
     * {@code invokedynamic} bootstrap target for rewritten {@code VarHandle.set*} / {@code compareAndSet} /
     * {@code getAndSet} call sites on foreign mod classes.
     */
    public static final CallSite varHandleBootstrap(MethodHandles.Lookup caller, String name, MethodType callType)
    {
        int argCount = callType.parameterCount() - 1;
        Class<?> retType = callType.returnType();
        MethodHandle bound = MethodHandles.insertArguments(VARHANDLE_DISPATCH_MH, 0, retType, name);
        MethodHandle adapted = bound.asCollector(1, Object[].class, argCount).asType(callType);
        return new ConstantCallSite(adapted);
    }

    private static final Object dispatchVarHandle(
            Class<?> retType,
            String opName,
            VarHandle vh,
            Object[] args) throws Throwable
            {
        if (vh == null) throw new NullPointerException("VarHandle target is null");
        if (args.length >= 1 && args[0] != null && boot_KlassptrAvatarClass.isOwnOrAvatarTarget(args[0]))
        {
            return defaultReturnValue(retType);
        }
        VarHandle.AccessMode mode = VarHandle.AccessMode.valueFromMethodName(opName);
        MethodHandle invoker = MethodHandles.varHandleExactInvoker(mode, vh.accessModeType(mode));
        Object[] full = new Object[args.length + 1];
        full[0] = vh;
        System.arraycopy(args, 0, full, 1, args.length);
        return invoker.asFixedArity().invokeWithArguments(full);
    }

    private static final boolean isProtectedFieldTarget(Field field, Object obj) {
        if (obj != null) {
            if (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(obj)
                    || nativecore_TranscenHolderProtect.transcenProtected(obj)
                    || nativecore_TranscenHolderProtect.isProtectedStoreField(obj, field)) {
                return true;
            }
        } else if (field != null && nativecore_InterceptedWhitelist.isOwn(field.getDeclaringClass())) {
            return true;
        }
        return false;
    }

    public static final void fieldSet(Field field, Object obj, Object val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.set(obj, val);
    }

    public static final void fieldSetBoolean(Field field, Object obj, boolean val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setBoolean(obj, val);
    }

    public static final void fieldSetByte(Field field, Object obj, byte val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setByte(obj, val);
    }

    public static final void fieldSetShort(Field field, Object obj, short val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setShort(obj, val);
    }

    public static final void fieldSetChar(Field field, Object obj, char val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setChar(obj, val);
    }

    public static final void fieldSetInt(Field field, Object obj, int val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setInt(obj, val);
    }

    public static final void fieldSetLong(Field field, Object obj, long val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setLong(obj, val);
    }

    public static final void fieldSetFloat(Field field, Object obj, float val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setFloat(obj, val);
    }

    public static final void fieldSetDouble(Field field, Object obj, double val) throws IllegalAccessException
    {
        if (isProtectedFieldTarget(field, obj)) return;
        field.setDouble(obj, val);
    }

    /**
     * Inspects a direct or bound/delegating {@link MethodHandle} via trusted {@code revealDirect}
     * plus recursive internal field unwrap so {@code bindTo}/{@code asType} cannot bypass interception.
     */
    private static final MethodHandleInfo revealSafe(MethodHandle handle)
    {
        return revealDeep(handle, 0, null);
    }

    private static final MethodHandleInfo revealDeep(MethodHandle handle, int depth, List<Object> boundOut)
    {
        if (handle == null || depth > 5) return null;
        try
        {
            return LOOKUP.revealDirect(handle);
        } catch (IllegalArgumentException ignored)
        {
        }
        long[] offs = MH_REF_OFFSETS.get(handle.getClass());
        MethodHandleInfo found = null;
        for (long off : offs)
        {
            Object val = UNSAFE.getReference(handle, off);
            if (val == null || val == handle) continue;
            if (val instanceof MethodHandle)
            {
                MethodHandle nested = (MethodHandle) val;
                MethodHandleInfo nestedInfo = revealDeep(nested, depth + 1, boundOut);
                if (nestedInfo != null && found == null)
                {
                    found = nestedInfo;
                }
            } else if (boundOut != null)
            {
                boundOut.add(val);
            }
        }
        return found;
    }

    private static final boolean checkMethodHandle(MethodHandle handle)
    {
        if (handle == null) return false;
        MethodHandleInfo info = revealSafe(handle);
        if (info == null) return false;
        Class<?> declaring = info.getDeclaringClass();
        if (declaring == Unsafe.class || "jdk.internal.misc.Unsafe".equals(declaring.getName()))
        {
            String name = info.getName();
            return name.startsWith("put") || name.startsWith("compareAnd") || name.startsWith("getAndSet");
        }
        return declaring == MethodHandle.class || declaring == Method.class || declaring == Field.class;
    }

    private static final Object dispatch(
            Class<?> retType,
            MethodType expectedType,
            boolean exact,
            MethodHandle target,
            Object[] args) throws Throwable
            {
        if (target == null)
        {
            throw new NullPointerException("MethodHandle target is null");
        }
        List<Object> boundArgs = new ArrayList<>(4);
        MethodHandleInfo info = revealDeep(target, 0, boundArgs);
        if (info != null)
        {
            Class<?> owner = info.getDeclaringClass();
            String name = info.getName();
            MethodType targetType = info.getMethodType();
            Object[] combined = boundArgs.isEmpty() ? args : combineArgs(boundArgs, args);

            // 1. LivingEntity / Entity health, death, removal & lifecycle hooks
            if (combined.length >= 1 && combined[0] instanceof Entity)
            {
                if (combined[0] instanceof LivingEntity && LivingEntity.class.isAssignableFrom(owner) && targetType.parameterCount() == 0)
                {
                    if (targetType.returnType() == float.class && ("getHealth".equals(name) || "m_21223_".equals(name)))
                    {
                        return nativecore_EngenderHooks.custom_getHealth(combined[0]);
                    }
                    if (targetType.returnType() == boolean.class && ("isDeadOrDying".equals(name) || "m_21224_".equals(name)))
                    {
                        return nativecore_EngenderHooks.custom_isDeadOrDying(combined[0]);
                    }
                    if (targetType.returnType() == boolean.class && ("isAlive".equals(name) || "m_6084_".equals(name)))
                    {
                        return nativecore_EngenderHooks.custom_isAlive(combined[0]);
                    }
                }
                if (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(combined[0]) || nativecore_TranscenHolderProtect.transcenProtected(combined[0]))
                {
                    if ("remove".equals(name) || "m_142687_".equals(name)
                            || "setRemoved".equals(name) || "m_142467_".equals(name)
                            || "discard".equals(name) || "m_146870_".equals(name)
                            || "kill".equals(name) || "m_6074_".equals(name)
                            || "die".equals(name) || "m_6667_".equals(name)
                            || "setHealth".equals(name) || "m_21153_".equals(name))
                            {
                        return defaultReturnValue(retType);
                    }
                    if ("isRemoved".equals(name) || "m_213877_".equals(name)) return Boolean.FALSE;
                    if ("getRemovalReason".equals(name) || "m_146911_".equals(name)) return null;
                }
            }

            // 2. Unsafe write protection against protected avatars, own classes, klass header, and native metadata
            if (owner == Unsafe.class || "jdk.internal.misc.Unsafe".equals(owner.getName()))
            {
                if (isBlockedUnsafeCall(name, combined, 1) || isBlockedUnsafeCall(name, args, 0))
                {
                    return defaultReturnValue(retType);
                }
            }

            // 3. MethodHandles.Lookup.defineHiddenClass interception
            if (owner == MethodHandles.Lookup.class
                    && "defineHiddenClass".equals(name)
                    && combined.length >= 4
                    && combined[1] instanceof byte[]
                    && combined[2] instanceof Boolean
                    && combined[3] instanceof Object[])
                    {
                byte[] bytes = (byte[]) combined[1];
                Boolean nestmate = (Boolean) combined[2];
                Object[] options = (Object[]) combined[3];
                return nativecore_EngenderHooks.defineHiddenLookupIntercepted(combined[0], bytes, nestmate, options);
            }

            // 4. Recursive Method.invoke unwrap
            if (owner == Method.class
                    && "invoke".equals(name)
                    && combined.length >= 3
                    && combined[0] instanceof Method)
                    {
                Method reflected = (Method) combined[0];
                Object[] innerArgs = combined[2] instanceof Object[] ? (Object[]) combined[2] : EMPTY_ARGS;
                return invoke(reflected, combined[1], innerArgs);
            }

            // 5. Reflective Field.set* protection for protected avatars and own classes
            if (owner == Field.class && name.startsWith("set"))
            {
                Field field = combined.length >= 1 && combined[0] instanceof Field ? (Field) combined[0] : null;
                Object targetObj = combined.length >= 2 ? combined[1] : (args.length >= 1 ? args[0] : null);
                if (isProtectedFieldTarget(field, targetObj))
                {
                    return defaultReturnValue(retType);
                }
            }

            // 6. Block unauthorized JVM termination via MethodHandle
            if ((owner == Runtime.class || owner == System.class || "java.lang.Shutdown".equals(owner.getName()))
                    && ("exit".equals(name) || "halt".equals(name)))
                    {
                return defaultReturnValue(retType);
            }

            // 7. Active allReturn blocking for foreign mod methods (void/primitive only)
            if (nativecore_AllReturnClass.transcenActive
                    && isPrimitiveOrVoid(retType)
                    && nativecore_InterceptedWhitelist.isForeign(owner)
                    && nativecore_AllReturnClass.transcenBlocked())
                    {
                return defaultReturnValue(retType);
            }
        }

        if (args.length == target.type().parameterCount())
        {
            return target.asFixedArity().invokeWithArguments(args);
        }
        return target.invokeWithArguments(args);
    }

    /**
     * Recursive reflection interceptor backing {@code nativecore_EngenderHooks.invokeIntercepted}.
     * Unwraps nested {@code Method.invoke}, {@code NativeMethodAccessorImpl.invoke/invoke0},
     * and reflective {@code MethodHandle.invoke*}, while blocking protected-avatar tampering.
     */
    static final Object invoke(Method method, Object target, Object[] arguments)
            throws IllegalAccessException, InvocationTargetException
            {
        return invokeInternal(method, target, arguments, 0);
    }

    private static final Object invokeInternal(Method method, Object target, Object[] arguments, int depth)
            throws IllegalAccessException, InvocationTargetException
            {
        if (method == null || depth > 8)
        {
            return method == null ? null : method.invoke(target, arguments);
        }
        Class<?> owner = method.getDeclaringClass();
        String name = method.getName();
        Object[] args = arguments == null ? EMPTY_ARGS : arguments;

        // Unwrap Method.invoke(Method, Object, Object...)
        if (owner == Method.class && "invoke".equals(name) && target instanceof Method && args.length >= 1)
        {
            Method inner = (Method) target;
            Object innerTarget = args[0];
            Object[] innerArgs;
            if (args.length == 2 && args[1] instanceof Object[])
            {
                innerArgs = (Object[]) args[1];
            } else if (args.length > 1)
            {
                innerArgs = new Object[args.length - 1];
                System.arraycopy(args, 1, innerArgs, 0, innerArgs.length);
            } else
            {
                innerArgs = EMPTY_ARGS;
            }
            return invokeInternal(inner, innerTarget, innerArgs, depth + 1);
        }

        // Unwrap jdk.internal.reflect.NativeMethodAccessorImpl.invoke / invoke0
        if (NATIVE_METHOD_ACCESSOR_CLASS != null && owner == NATIVE_METHOD_ACCESSOR_CLASS)
        {
            if ("invoke".equals(name) && target != null && NATIVE_ACCESSOR_METHOD_OFFSET > 0 && args.length >= 2)
            {
                Object innerObj = UNSAFE.getReference(target, NATIVE_ACCESSOR_METHOD_OFFSET);
                if (innerObj instanceof Method)
                {
                    Method inner = (Method) innerObj;
                    Object[] innerArgs = args[1] instanceof Object[] ? (Object[]) args[1] : EMPTY_ARGS;
                    return invokeInternal(inner, args[0], innerArgs, depth + 1);
                }
            } else if ("invoke0".equals(name) && args.length >= 3 && args[0] instanceof Method)
            {
                Method inner = (Method) args[0];
                Object[] innerArgs = args[2] instanceof Object[] ? (Object[]) args[2] : EMPTY_ARGS;
                return invokeInternal(inner, args[1], innerArgs, depth + 1);
            }
        }

        // Unwrap reflective MethodHandle.invoke / invokeExact / invokeWithArguments
        if (owner == MethodHandle.class && target instanceof MethodHandle && name.startsWith("invoke"))
        {
            MethodHandle handle = (MethodHandle) target;
            try
            {
                if ("invokeWithArguments".equals(name))
                {
                    if (args.length == 1 && args[0] instanceof List<?>)
                    {
                        return invokeWithArgumentsList(handle, (List<?>) args[0]);
                    }
                    Object[] innerArgs = (args.length == 1 && args[0] instanceof Object[]) ? (Object[]) args[0] : args;
                    return invokeWithArguments(handle, innerArgs);
                }
                return dispatch(Object.class, handle.type(), "invokeExact".equals(name), handle, args);
            } catch (Throwable failure)
            {
                throw new InvocationTargetException(failure);
            }
        }

        // Block reflective Field.set* on protected avatars and own classes
        if (owner == Field.class && name.startsWith("set") && args.length >= 1)
        {
            Field field = target instanceof Field ? (Field) target : null;
            if (isProtectedFieldTarget(field, args[0]))
            {
                return null;
            }
        }

        // Block reflective Unsafe.put* targeting protected avatars, own classes, klass header, or native metadata
        if (owner == Unsafe.class || "jdk.internal.misc.Unsafe".equals(owner.getName()))
        {
            if (isBlockedUnsafeCall(name, args, 0))
            {
                return defaultReturnValue(method.getReturnType());
            }
        }

        // Block reflective Runtime/System exit/halt
        if ((owner == Runtime.class || owner == System.class || "java.lang.Shutdown".equals(owner.getName()))
                && ("exit".equals(name) || "halt".equals(name)))
                {
            return null;
        }

        // Reflective Level entity-query protection
        if (target != null && method.getParameterCount() == 0)
        {
            if ("getAllEntities".equals(name) || "m_8583_".equals(name))
            {
                return AvatarLevelDefenseClass.getAllEntities(target);
            }
            if ("entitiesForRendering".equals(name) || "m_104735_".equals(name))
            {
                return AvatarLevelDefenseClass.entitiesForRendering(target);
            }
        }

        // Block reflective mutations on internal identity and store-offset maps
        if (target != null && nativecore_TranscenHolderProtect.isProtectedInternalMap(target)) {
            if ("clear".equals(name) || "remove".equals(name) || "replace".equals(name)
                    || "replaceAll".equals(name) || "put".equals(name) || "putAll".equals(name)
                    || "putIfAbsent".equals(name) || "compute".equals(name)
                    || "computeIfPresent".equals(name) || "merge".equals(name)) {
                return defaultReturnValue(method.getReturnType());
            }
        }

        // Reflective Entity lifecycle / removal / health protection
        if (target != null)
        {
            boot_KlassptrAvatarClass.ensureAvatarKlass(target);
            if (target instanceof Entity && (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(target) || nativecore_TranscenHolderProtect.transcenProtected(target)))
            {
                if ("remove".equals(name) || "m_142687_".equals(name))
                {
                    AvatarEntityDefenseClass.remove(target, args.length >= 1 && args[0] instanceof Entity.RemovalReason ? (Entity.RemovalReason) args[0] : null);
                    return null;
                }
                if ("setRemoved".equals(name) || "m_142467_".equals(name))
                {
                    AvatarEntityDefenseClass.setRemoved(target, args.length >= 1 && args[0] instanceof Entity.RemovalReason ? (Entity.RemovalReason) args[0] : null);
                    return null;
                }
                if ("discard".equals(name) || "m_146870_".equals(name))
                { AvatarEntityDefenseClass.discard(target); return null; }
                if ("kill".equals(name) || "m_6074_".equals(name))
                { AvatarEntityDefenseClass.kill(target); return null; }
                if ("die".equals(name) || "m_6667_".equals(name))
                {
                    AvatarEntityDefenseClass.die(target, args.length >= 1 && args[0] instanceof DamageSource ? (DamageSource) args[0] : null);
                    return null;
                }
                if ("setHealth".equals(name) || "m_21153_".equals(name))
                {
                    AvatarEntityDefenseClass.setHealth(target, args.length >= 1 && args[0] instanceof Number ? ((Number) args[0]).floatValue() : 0.0F);
                    return null;
                }
                if ("isRemoved".equals(name) || "m_213877_".equals(name)) return AvatarEntityDefenseClass.isRemoved(target);
                if ("getRemovalReason".equals(name) || "m_146911_".equals(name)) return AvatarEntityDefenseClass.getRemovalReason(target);
                if ("canUpdate".equals(name))
                {
                    if (args.length == 0) return AvatarEntityDefenseClass.canUpdate(target);
                    if (args.length == 1 && args[0] instanceof Boolean)
                    { AvatarEntityDefenseClass.setCanUpdate(target, (Boolean) args[0]); return null; }
                }
            }
        }

        // LivingEntity health / death / alive interception
        if (target instanceof LivingEntity && LivingEntity.class.isAssignableFrom(owner) && method.getParameterCount() == 0)
        {
            if (method.getReturnType() == float.class && ("getHealth".equals(name) || "m_21223_".equals(name)))
            {
                return nativecore_EngenderHooks.custom_getHealth(target);
            }
            if (method.getReturnType() == boolean.class && ("isDeadOrDying".equals(name) || "m_21224_".equals(name)))
            {
                return nativecore_EngenderHooks.custom_isDeadOrDying(target);
            }
            if (method.getReturnType() == boolean.class && ("isAlive".equals(name) || "m_6084_".equals(name)))
            {
                return nativecore_EngenderHooks.custom_isAlive(target);
            }
        }

        return method.invoke(target, arguments);
    }

    private static final Object[] combineArgs(List<Object> bound, Object[] callArgs)
    {
        Object[] out = new Object[bound.size() + callArgs.length];
        for (int i = 0; i < bound.size(); i++) out[i] = bound.get(i);
        System.arraycopy(callArgs, 0, out, bound.size(), callArgs.length);
        return out;
    }

    private static final boolean isBlockedUnsafeCall(String name, Object[] args, int firstParamIndex)
    {
        if (!name.startsWith("put") && !name.startsWith("compareAnd") && !name.startsWith("getAndSet")
                && !"setMemory".equals(name) && !"copyMemory".equals(name))
                {
            return false;
        }
        if (args.length <= firstParamIndex)
        {
            return false;
        }
        // Native-address 2/3-arg calls: put*(long addr, val), setMemory(long addr, long len, byte), copyMemory(long src, long dest, long len)
        if (args[firstParamIndex] instanceof Number)
        {
            Number addrNum = (Number) args[firstParamIndex];
            if ("copyMemory".equals(name) && args.length >= firstParamIndex + 3
                    && args[firstParamIndex + 1] instanceof Number
                    && args[firstParamIndex + 2] instanceof Number)
                    {
                Number destNum = (Number) args[firstParamIndex + 1];
                Number lenNum = (Number) args[firstParamIndex + 2];
                return !boot_UnsafeInterceptor.checkNativeWrite(destNum.longValue(), lenNum.longValue());
            }
            long len = ("setMemory".equals(name) && args.length >= firstParamIndex + 2 && args[firstParamIndex + 1] instanceof Number)
                    ? ((Number) args[firstParamIndex + 1]).longValue() : 8L;
            return !boot_UnsafeInterceptor.checkNativeWrite(addrNum.longValue(), len);
        }
        // copyMemory(Object srcBase, long srcOff, Object destBase, long destOff, long bytes)
        if ("copyMemory".equals(name) && args.length >= firstParamIndex + 5 && args[firstParamIndex + 3] instanceof Number)
        {
            Number destOff = (Number) args[firstParamIndex + 3];
            Object destObj = args[firstParamIndex + 2];
            long len = args[firstParamIndex + 4] instanceof Number ? ((Number) args[firstParamIndex + 4]).longValue() : 8L;
            if (destObj == null) return !boot_UnsafeInterceptor.checkNativeWrite(destOff.longValue(), len);
            return !boot_UnsafeInterceptor.checkWriteTarget(destObj, destOff.longValue());
        }
        if (args.length < firstParamIndex + 3)
        {
            return false;
        }
        Object targetObj = args[firstParamIndex];
        Object offsetObj = args[firstParamIndex + 1];
        if (!(offsetObj instanceof Number))
        {
            return false;
        }
        long offset = ((Number) offsetObj).longValue();
        if (targetObj == null)
        {
            long len = ("setMemory".equals(name) && args[firstParamIndex + 2] instanceof Number) ? ((Number) args[firstParamIndex + 2]).longValue() : 8L;
            return !boot_UnsafeInterceptor.checkNativeWrite(offset, len);
        }
        if (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(targetObj) || nativecore_TranscenHolderProtect.transcenProtected(targetObj))
        {
            return true;
        }
        if (("putInt".equals(name) || "putIntVolatile".equals(name) || "putOrderedInt".equals(name))
                && args[firstParamIndex + 2] instanceof Number)
                {
            return !boot_UnsafeInterceptor.checkPutIntTarget(targetObj, offset, ((Number) args[firstParamIndex + 2]).intValue());
        }
        return !boot_UnsafeInterceptor.checkWriteTarget(targetObj, offset);
    }

    private static final boolean isPrimitiveOrVoid(Class<?> type)
    {
        return type == void.class || type.isPrimitive();
    }

    private static final Object defaultReturnValue(Class<?> type)
    {
        if (type == null || type == void.class || !type.isPrimitive()) return null;
        if (type == boolean.class) return Boolean.FALSE;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0.0F;
        if (type == double.class) return 0.0D;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == char.class) return '\0';
        return null;
    }
}
