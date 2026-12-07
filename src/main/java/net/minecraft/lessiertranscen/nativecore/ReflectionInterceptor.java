package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.boot.TranscenKlassGuard;
import net.minecraft.lessiertranscen.boot.UnsafeInterceptor;
import net.minecraft.lessiertranscen.entity.TranscenEntityCalls;
import net.minecraft.lessiertranscen.entity.TranscenSightCalls;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import sun.misc.Unsafe;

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
 * mcst12345's AliceAPI {@code ReflectionInterceptor}.
 *
 * <p>Uses {@code invokedynamic} bootstrap + {@code Lookup.revealDirect} (zero per-callsite class generation,
 * zero reflection overhead) to close the {@code MethodHandle.invoke}/{@code invokeExact}/{@code invokeWithArguments}
 * bypass gap while preserving AliceAPI's {@code checkMethodHandle} and recursive {@code invoke} unwrap semantics.</p>
 */
public final class ReflectionInterceptor {
    private static final MethodHandles.Lookup LOOKUP = AliceHotSpot.trustedLookup();
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();
    private static final Object[] EMPTY_ARGS = new Object[0];
    private static final MethodHandle DISPATCH_MH;
    private static final MethodHandle VARHANDLE_DISPATCH_MH;
    private static final Class<?> NATIVE_METHOD_ACCESSOR_CLASS;
    private static final long NATIVE_ACCESSOR_METHOD_OFFSET;
    private static final ClassValue<long[]> MH_REF_OFFSETS = new ClassValue<>() {
        @Override
        protected final long[] computeValue(Class<?> cls) {
            List<Long> offs = new ArrayList<>(6);
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    String fn = f.getName();
                    if (fn.equals("type") || fn.equals("form") || fn.equals("asTypeCache")) continue;
                    try {
                        offs.add(UNSAFE.objectFieldOffset(f));
                    } catch (Throwable ignored) {}
                }
            }
            long[] arr = new long[offs.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = offs.get(i);
            return arr;
        }
    };

    static {
        try {
            DISPATCH_MH = LOOKUP.findStatic(
                    ReflectionInterceptor.class,
                    "dispatch",
                    MethodType.methodType(
                            Object.class,
                            Class.class,
                            MethodType.class,
                            boolean.class,
                            MethodHandle.class,
                            Object[].class));
            VARHANDLE_DISPATCH_MH = LOOKUP.findStatic(
                    ReflectionInterceptor.class,
                    "dispatchVarHandle",
                    MethodType.methodType(
                            Object.class,
                            Class.class,
                            String.class,
                            VarHandle.class,
                            Object[].class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot bind ReflectionInterceptor.dispatch", e);
        }

        Class<?> accessorCls = null;
        long methodOff = -1L;
        try {
            accessorCls = Class.forName("jdk.internal.reflect.NativeMethodAccessorImpl");
            for (Field f : AliceHotSpot.getDeclaredFieldsBypass(accessorCls)) {
                if ("method".equals(f.getName())) {
                    methodOff = UNSAFE.objectFieldOffset(f);
                    break;
                }
            }
        } catch (Throwable ignored) {
            accessorCls = null;
            methodOff = -1L;
        }
        NATIVE_METHOD_ACCESSOR_CLASS = accessorCls;
        NATIVE_ACCESSOR_METHOD_OFFSET = methodOff;
    }

    private ReflectionInterceptor() {}

    /**
     * {@code invokedynamic} bootstrap target for rewritten {@code MethodHandle.invoke} and
     * {@code MethodHandle.invokeExact} call sites on foreign mod classes.
     */
    public static final CallSite bootstrap(MethodHandles.Lookup caller, String name, MethodType callType) {
        int argCount = callType.parameterCount() - 1;
        Class<?> retType = callType.returnType();
        MethodType expectedTargetType = callType.dropParameterTypes(0, 1);
        boolean exact = "invokeExact".equals(name);
        MethodHandle bound = MethodHandles.insertArguments(DISPATCH_MH, 0, retType, expectedTargetType, exact);
        MethodHandle adapted = bound.asCollector(1, Object[].class, argCount).asType(callType);
        return new ConstantCallSite(adapted);
    }

    /** Direct hook for {@code MethodHandle.invokeWithArguments(Object...)}. */
    public static final Object invokeWithArguments(MethodHandle target, Object[] args) throws Throwable {
        if (target == null) {
            throw new NullPointerException("MethodHandle target is null");
        }
        Object[] effective = args == null ? EMPTY_ARGS : args;
        return dispatch(Object.class, target.type(), false, target, effective);
    }

    /** Direct hook for {@code MethodHandle.invokeWithArguments(List<?>)}. */
    public static final Object invokeWithArgumentsList(MethodHandle target, List<?> args) throws Throwable {
        if (target == null) {
            throw new NullPointerException("MethodHandle target is null");
        }
        Object[] effective = args == null ? EMPTY_ARGS : args.toArray();
        return dispatch(Object.class, target.type(), false, target, effective);
    }

    /**
     * {@code invokedynamic} bootstrap target for rewritten {@code VarHandle.set*} / {@code compareAndSet} /
     * {@code getAndSet} call sites on foreign mod classes.
     */
    public static final CallSite varHandleBootstrap(MethodHandles.Lookup caller, String name, MethodType callType) {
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
            Object[] args) throws Throwable {
        if (vh == null) throw new NullPointerException("VarHandle target is null");
        if (args.length >= 1 && args[0] != null && TranscenKlassGuard.isOwnOrAvatarTarget(args[0])) {
            return defaultReturnValue(retType);
        }
        VarHandle.AccessMode mode = VarHandle.AccessMode.valueFromMethodName(opName);
        MethodHandle invoker = MethodHandles.varHandleExactInvoker(mode, vh.accessModeType(mode));
        Object[] full = new Object[args.length + 1];
        full[0] = vh;
        System.arraycopy(args, 0, full, 1, args.length);
        return invoker.asFixedArity().invokeWithArguments(full);
    }

    private static final boolean isProtectedFieldTarget(Field f, Object obj) {
        if (obj != null) {
            if (TranscenKlassGuard.isOwnOrAvatarTarget(obj) || TranscenTopology.transcenProtected(obj)) {
                return true;
            }
        } else if (f != null && f.getDeclaringClass().getName().startsWith("net.minecraft.lessiertranscen.")) {
            return true;
        }
        return false;
    }

    public static final void fieldSet(Field f, Object obj, Object val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.set(obj, val);
    }

    public static final void fieldSetBoolean(Field f, Object obj, boolean val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setBoolean(obj, val);
    }

    public static final void fieldSetByte(Field f, Object obj, byte val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setByte(obj, val);
    }

    public static final void fieldSetShort(Field f, Object obj, short val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setShort(obj, val);
    }

    public static final void fieldSetChar(Field f, Object obj, char val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setChar(obj, val);
    }

    public static final void fieldSetInt(Field f, Object obj, int val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setInt(obj, val);
    }

    public static final void fieldSetLong(Field f, Object obj, long val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setLong(obj, val);
    }

    public static final void fieldSetFloat(Field f, Object obj, float val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setFloat(obj, val);
    }

    public static final void fieldSetDouble(Field f, Object obj, double val) throws IllegalAccessException {
        if (isProtectedFieldTarget(f, obj)) return;
        f.setDouble(obj, val);
    }

    /**
     * Inspects a direct or bound/delegating {@link MethodHandle} via trusted {@code revealDirect}
     * plus recursive internal field unwrap so {@code bindTo}/{@code asType} cannot bypass interception.
     */
    private static final MethodHandleInfo revealSafe(MethodHandle mh) {
        return revealDeep(mh, 0, null);
    }

    private static final MethodHandleInfo revealDeep(MethodHandle mh, int depth, List<Object> boundOut) {
        if (mh == null || depth > 5) return null;
        try {
            return LOOKUP.revealDirect(mh);
        } catch (IllegalArgumentException ignored) {
        }
        long[] offs = MH_REF_OFFSETS.get(mh.getClass());
        MethodHandleInfo found = null;
        for (long off : offs) {
            Object val = UNSAFE.getObject(mh, off);
            if (val == null || val == mh) continue;
            if (val instanceof MethodHandle nested) {
                MethodHandleInfo nestedInfo = revealDeep(nested, depth + 1, boundOut);
                if (nestedInfo != null && found == null) {
                    found = nestedInfo;
                }
            } else if (boundOut != null) {
                boundOut.add(val);
            }
        }
        return found;
    }

    public static final boolean checkMethodHandle(MethodHandle mh) {
        if (mh == null) return false;
        MethodHandleInfo info = revealSafe(mh);
        if (info == null) return false;
        Class<?> declaring = info.getDeclaringClass();
        if (declaring == Unsafe.class || "jdk.internal.misc.Unsafe".equals(declaring.getName())) {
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
            Object[] args) throws Throwable {
        if (target == null) {
            throw new NullPointerException("MethodHandle target is null");
        }
        List<Object> boundArgs = new ArrayList<>(4);
        MethodHandleInfo info = revealDeep(target, 0, boundArgs);
        if (info != null) {
            Class<?> owner = info.getDeclaringClass();
            String name = info.getName();
            MethodType targetType = info.getMethodType();
            Object[] combined = boundArgs.isEmpty() ? args : combineArgs(boundArgs, args);

            // 1. LivingEntity / Entity health, death, removal & lifecycle hooks
            if (combined.length >= 1 && combined[0] instanceof Entity) {
                if (combined[0] instanceof LivingEntity && LivingEntity.class.isAssignableFrom(owner) && targetType.parameterCount() == 0) {
                    if (targetType.returnType() == float.class && ("getHealth".equals(name) || "m_21223_".equals(name))) {
                        return EngenderHooks.custom_getHealth(combined[0]);
                    }
                    if (targetType.returnType() == boolean.class && ("isDeadOrDying".equals(name) || "m_21224_".equals(name))) {
                        return EngenderHooks.custom_isDeadOrDying(combined[0]);
                    }
                    if (targetType.returnType() == boolean.class && ("isAlive".equals(name) || "m_6084_".equals(name))) {
                        return EngenderHooks.custom_isAlive(combined[0]);
                    }
                }
                if (TranscenKlassGuard.isOwnOrAvatarTarget(combined[0]) || TranscenTopology.transcenProtected(combined[0])) {
                    if ("remove".equals(name) || "m_142687_".equals(name)
                            || "setRemoved".equals(name) || "m_142467_".equals(name)
                            || "discard".equals(name) || "m_146870_".equals(name)
                            || "kill".equals(name) || "m_6074_".equals(name)
                            || "die".equals(name) || "m_6667_".equals(name)
                            || "setHealth".equals(name) || "m_21153_".equals(name)) {
                        return defaultReturnValue(retType);
                    }
                    if ("isRemoved".equals(name) || "m_213877_".equals(name)) return Boolean.FALSE;
                    if ("getRemovalReason".equals(name) || "m_146911_".equals(name)) return null;
                }
            }

            // 2. Unsafe write protection against protected avatars, own classes, klass header, and native metadata
            if (owner == Unsafe.class || "jdk.internal.misc.Unsafe".equals(owner.getName())) {
                if (isBlockedUnsafeCall(name, combined, 1) || isBlockedUnsafeCall(name, args, 0)) {
                    return defaultReturnValue(retType);
                }
            }

            // 3. MethodHandles.Lookup.defineHiddenClass interception
            if (owner == MethodHandles.Lookup.class
                    && "defineHiddenClass".equals(name)
                    && combined.length >= 4
                    && combined[1] instanceof byte[] bytes
                    && combined[2] instanceof Boolean nestmate
                    && combined[3] instanceof Object[] options) {
                return EngenderHooks.defineHiddenLookupIntercepted(combined[0], bytes, nestmate, options);
            }

            // 4. Recursive Method.invoke unwrap
            if (owner == Method.class
                    && "invoke".equals(name)
                    && combined.length >= 3
                    && combined[0] instanceof Method reflected) {
                Object[] innerArgs = combined[2] instanceof Object[] arr ? arr : EMPTY_ARGS;
                return invoke(reflected, combined[1], innerArgs);
            }

            // 5. Reflective Field.set* protection for protected avatars and own classes
            if (owner == Field.class && name.startsWith("set")) {
                Field f = combined.length >= 1 && combined[0] instanceof Field ff ? ff : null;
                Object targetObj = combined.length >= 2 ? combined[1] : (args.length >= 1 ? args[0] : null);
                if (isProtectedFieldTarget(f, targetObj)) {
                    return defaultReturnValue(retType);
                }
            }

            // 6. Block unauthorized JVM termination via MethodHandle
            if ((owner == Runtime.class || owner == System.class || "java.lang.Shutdown".equals(owner.getName()))
                    && ("exit".equals(name) || "halt".equals(name))) {
                return defaultReturnValue(retType);
            }

            // 7. Active allReturn blocking for foreign mod methods (void/primitive only)
            if (TranscenAllReturn.transcenActive
                    && isPrimitiveOrVoid(retType)
                    && TranscenAllReturn.transcenForeign(owner.getName().replace('.', '/'))
                    && TranscenAllReturn.transcenBlocked()) {
                return defaultReturnValue(retType);
            }
        }

        if (args.length == target.type().parameterCount()) {
            return target.asFixedArity().invokeWithArguments(args);
        }
        return target.invokeWithArguments(args);
    }

    /**
     * Recursive reflection interceptor backing {@code EngenderHooks.invokeIntercepted}.
     * Unwraps nested {@code Method.invoke}, {@code NativeMethodAccessorImpl.invoke/invoke0},
     * and reflective {@code MethodHandle.invoke*}, while blocking protected-avatar tampering.
     */
    static final Object invoke(Method method, Object target, Object[] arguments)
            throws IllegalAccessException, InvocationTargetException {
        return invokeInternal(method, target, arguments, 0);
    }

    private static final Object invokeInternal(Method method, Object target, Object[] arguments, int depth)
            throws IllegalAccessException, InvocationTargetException {
        if (method == null || depth > 8) {
            return method == null ? null : method.invoke(target, arguments);
        }
        Class<?> owner = method.getDeclaringClass();
        String name = method.getName();
        Object[] args = arguments == null ? EMPTY_ARGS : arguments;

        // Unwrap Method.invoke(Method, Object, Object...)
        if (owner == Method.class && "invoke".equals(name) && target instanceof Method inner && args.length >= 1) {
            Object innerTarget = args[0];
            Object[] innerArgs;
            if (args.length == 2 && args[1] instanceof Object[] arr) {
                innerArgs = arr;
            } else if (args.length > 1) {
                innerArgs = new Object[args.length - 1];
                System.arraycopy(args, 1, innerArgs, 0, innerArgs.length);
            } else {
                innerArgs = EMPTY_ARGS;
            }
            return invokeInternal(inner, innerTarget, innerArgs, depth + 1);
        }

        // Unwrap jdk.internal.reflect.NativeMethodAccessorImpl.invoke / invoke0
        if (NATIVE_METHOD_ACCESSOR_CLASS != null && owner == NATIVE_METHOD_ACCESSOR_CLASS) {
            if ("invoke".equals(name) && target != null && NATIVE_ACCESSOR_METHOD_OFFSET > 0 && args.length >= 2) {
                Object innerObj = UNSAFE.getObject(target, NATIVE_ACCESSOR_METHOD_OFFSET);
                if (innerObj instanceof Method inner) {
                    Object[] innerArgs = args[1] instanceof Object[] arr ? arr : EMPTY_ARGS;
                    return invokeInternal(inner, args[0], innerArgs, depth + 1);
                }
            } else if ("invoke0".equals(name) && args.length >= 3 && args[0] instanceof Method inner) {
                Object[] innerArgs = args[2] instanceof Object[] arr ? arr : EMPTY_ARGS;
                return invokeInternal(inner, args[1], innerArgs, depth + 1);
            }
        }

        // Unwrap reflective MethodHandle.invoke / invokeExact / invokeWithArguments
        if (owner == MethodHandle.class && target instanceof MethodHandle mh && name.startsWith("invoke")) {
            try {
                if ("invokeWithArguments".equals(name)) {
                    if (args.length == 1 && args[0] instanceof List<?> list) {
                        return invokeWithArgumentsList(mh, list);
                    }
                    Object[] innerArgs = (args.length == 1 && args[0] instanceof Object[] arr) ? arr : args;
                    return invokeWithArguments(mh, innerArgs);
                }
                return dispatch(Object.class, mh.type(), "invokeExact".equals(name), mh, args);
            } catch (Throwable failure) {
                throw new InvocationTargetException(failure);
            }
        }

        // Block reflective Field.set* on protected avatars and own classes
        if (owner == Field.class && name.startsWith("set") && args.length >= 1) {
            Field f = target instanceof Field ff ? ff : null;
            if (isProtectedFieldTarget(f, args[0])) {
                return null;
            }
        }

        // Block reflective Unsafe.put* targeting protected avatars, own classes, klass header, or native metadata
        if (owner == Unsafe.class || "jdk.internal.misc.Unsafe".equals(owner.getName())) {
            if (isBlockedUnsafeCall(name, args, 0)) {
                return defaultReturnValue(method.getReturnType());
            }
        }

        // Block reflective Runtime/System exit/halt
        if ((owner == Runtime.class || owner == System.class || "java.lang.Shutdown".equals(owner.getName()))
                && ("exit".equals(name) || "halt".equals(name))) {
            return null;
        }

        // Reflective Level entity-query protection
        if (target != null && method.getParameterCount() == 0) {
            if ("getAllEntities".equals(name) || "m_8583_".equals(name)) {
                return TranscenSightCalls.getAllEntities(target);
            }
            if ("entitiesForRendering".equals(name) || "m_104735_".equals(name)) {
                return TranscenSightCalls.entitiesForRendering(target);
            }
        }

        // Reflective Entity lifecycle / removal / health protection
        if (target != null) {
            TranscenKlassGuard.ensureAvatarKlass(target);
            if (target instanceof Entity && (TranscenKlassGuard.isOwnOrAvatarTarget(target) || TranscenTopology.transcenProtected(target))) {
                if ("remove".equals(name) || "m_142687_".equals(name)) {
                    TranscenEntityCalls.remove(target, args.length >= 1 && args[0] instanceof Entity.RemovalReason r ? r : null);
                    return null;
                }
                if ("setRemoved".equals(name) || "m_142467_".equals(name)) {
                    TranscenEntityCalls.setRemoved(target, args.length >= 1 && args[0] instanceof Entity.RemovalReason r ? r : null);
                    return null;
                }
                if ("discard".equals(name) || "m_146870_".equals(name)) { TranscenEntityCalls.discard(target); return null; }
                if ("kill".equals(name) || "m_6074_".equals(name)) { TranscenEntityCalls.kill(target); return null; }
                if ("die".equals(name) || "m_6667_".equals(name)) {
                    TranscenEntityCalls.die(target, args.length >= 1 && args[0] instanceof DamageSource ds ? ds : null);
                    return null;
                }
                if ("setHealth".equals(name) || "m_21153_".equals(name)) {
                    TranscenEntityCalls.setHealth(target, args.length >= 1 && args[0] instanceof Number n ? n.floatValue() : 0.0F);
                    return null;
                }
                if ("isRemoved".equals(name) || "m_213877_".equals(name)) return TranscenEntityCalls.isRemoved(target);
                if ("getRemovalReason".equals(name) || "m_146911_".equals(name)) return TranscenEntityCalls.getRemovalReason(target);
                if ("canUpdate".equals(name)) {
                    if (args.length == 0) return TranscenEntityCalls.canUpdate(target);
                    if (args.length == 1 && args[0] instanceof Boolean b) { TranscenEntityCalls.setCanUpdate(target, b); return null; }
                }
            }
        }

        // LivingEntity health / death / alive interception
        if (target instanceof LivingEntity && LivingEntity.class.isAssignableFrom(owner) && method.getParameterCount() == 0) {
            if (method.getReturnType() == float.class && ("getHealth".equals(name) || "m_21223_".equals(name))) {
                return EngenderHooks.custom_getHealth(target);
            }
            if (method.getReturnType() == boolean.class && ("isDeadOrDying".equals(name) || "m_21224_".equals(name))) {
                return EngenderHooks.custom_isDeadOrDying(target);
            }
            if (method.getReturnType() == boolean.class && ("isAlive".equals(name) || "m_6084_".equals(name))) {
                return EngenderHooks.custom_isAlive(target);
            }
        }

        return method.invoke(target, arguments);
    }

    private static final Object[] combineArgs(List<Object> bound, Object[] callArgs) {
        Object[] out = new Object[bound.size() + callArgs.length];
        for (int i = 0; i < bound.size(); i++) out[i] = bound.get(i);
        System.arraycopy(callArgs, 0, out, bound.size(), callArgs.length);
        return out;
    }

    private static final boolean isBlockedUnsafeCall(String name, Object[] args, int firstParamIndex) {
        if (!name.startsWith("put") && !name.startsWith("compareAnd") && !name.startsWith("getAndSet")
                && !"setMemory".equals(name) && !"copyMemory".equals(name)) {
            return false;
        }
        if (args.length <= firstParamIndex) {
            return false;
        }
        // Native-address 2/3-arg calls: put*(long addr, val), setMemory(long addr, long len, byte), copyMemory(long src, long dest, long len)
        if (args[firstParamIndex] instanceof Number addrNum) {
            if ("copyMemory".equals(name) && args.length >= firstParamIndex + 3
                    && args[firstParamIndex + 1] instanceof Number destNum
                    && args[firstParamIndex + 2] instanceof Number lenNum) {
                return !UnsafeInterceptor.checkNativeWrite(destNum.longValue(), lenNum.longValue());
            }
            long len = ("setMemory".equals(name) && args.length >= firstParamIndex + 2 && args[firstParamIndex + 1] instanceof Number lenNum)
                    ? lenNum.longValue() : 8L;
            return !UnsafeInterceptor.checkNativeWrite(addrNum.longValue(), len);
        }
        // copyMemory(Object srcBase, long srcOff, Object destBase, long destOff, long bytes)
        if ("copyMemory".equals(name) && args.length >= firstParamIndex + 5 && args[firstParamIndex + 3] instanceof Number destOff) {
            Object destObj = args[firstParamIndex + 2];
            long len = args[firstParamIndex + 4] instanceof Number n ? n.longValue() : 8L;
            if (destObj == null) return !UnsafeInterceptor.checkNativeWrite(destOff.longValue(), len);
            return !UnsafeInterceptor.checkWriteTarget(destObj, destOff.longValue());
        }
        if (args.length < firstParamIndex + 3) {
            return false;
        }
        Object targetObj = args[firstParamIndex];
        Object offsetObj = args[firstParamIndex + 1];
        if (!(offsetObj instanceof Number offsetNum)) {
            return false;
        }
        long offset = offsetNum.longValue();
        if (targetObj == null) {
            long len = ("setMemory".equals(name) && args[firstParamIndex + 2] instanceof Number n) ? n.longValue() : 8L;
            return !UnsafeInterceptor.checkNativeWrite(offset, len);
        }
        if (TranscenKlassGuard.isOwnOrAvatarTarget(targetObj) || TranscenTopology.transcenProtected(targetObj)) {
            return true;
        }
        if (("putInt".equals(name) || "putIntVolatile".equals(name) || "putOrderedInt".equals(name))
                && args[firstParamIndex + 2] instanceof Number intVal) {
            return !UnsafeInterceptor.checkPutIntTarget(targetObj, offset, intVal.intValue());
        }
        return !UnsafeInterceptor.checkWriteTarget(targetObj, offset);
    }

    private static final boolean isPrimitiveOrVoid(Class<?> type) {
        return type == void.class || type.isPrimitive();
    }

    private static final Object defaultReturnValue(Class<?> type) {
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
