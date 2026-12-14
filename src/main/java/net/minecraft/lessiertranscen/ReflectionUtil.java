package net.minecraft.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;

public final class ReflectionUtil {

    static final MethodHandles.Lookup IMPL_LOOKUP = boot_TranscenEarlyWindowProvider_aafj.bootstrapTrustedLookup();

    private ReflectionUtil() {
    }

    static final MethodHandle findVirtual(Class<?> owner, String name, MethodType methodType) {
        try {
            return IMPL_LOOKUP.findVirtual(owner, name, methodType);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError(name.concat(methodType.toString()));
        }
    }

    static final MethodHandle findStatic(Class<?> owner, String name, MethodType methodType) {
        try {
            return IMPL_LOOKUP.findStatic(owner, name, methodType);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError(name.concat(methodType.toString()));
        }
    }

    static final Field[] getFields(Class<?> clazz) {
        return boot_AliceHotSpot.getDeclaredFieldsBypass(clazz);
    }

    static final Field getField(Class<?> clazz, String name) {
        for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
            if (name.equals(f.getName())) {
                return f;
            }
        }
        throw new NoSuchFieldError(clazz.getName() + "." + name);
    }

    static final VarHandle findVarHandle(Class<?> recv, String name, Class<?> type) {
        try {
            return IMPL_LOOKUP.findVarHandle(recv, name, type);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    static final VarHandle findStaticVarHandle(Class<?> decl, String name, Class<?> type) {
        try {
            return IMPL_LOOKUP.findStaticVarHandle(decl, name, type);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    static final void load() {
    }
}
