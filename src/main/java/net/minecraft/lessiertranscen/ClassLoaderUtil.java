package net.minecraft.lessiertranscen;

import jdk.internal.loader.BuiltinClassLoader;
import jdk.internal.loader.ClassLoaders;
import jdk.internal.loader.URLClassPath;

import java.lang.invoke.VarHandle;
import java.net.URLClassLoader;
import java.util.Map;

public final class ClassLoaderUtil {
    public static final Object ucp;
    private static final VarHandle URLClassLoader_ucp_handle;
    private static final VarHandle BuiltinClassLoader_ucp_handle;
    public static final VarHandle moduleToReader_handle;
    public static final ClassLoader BOOT_LOADER;

    static {
        try {
            BuiltinClassLoader_ucp_handle = ReflectionUtil.findVarHandle(BuiltinClassLoader.class, "ucp", URLClassPath.class);
            URLClassLoader_ucp_handle = ReflectionUtil.findVarHandle(URLClassLoader.class, "ucp", URLClassPath.class);
            moduleToReader_handle = ReflectionUtil.findVarHandle(BuiltinClassLoader.class, "moduleToReader", Map.class);
            BOOT_LOADER = (ClassLoader) ReflectionUtil.findStaticVarHandle(
                    ClassLoaders.class, "BOOT_LOADER", Class.forName("jdk.internal.loader.ClassLoaders$BootClassLoader")).get();
            ucp = getUCP(ClassLoader.getSystemClassLoader());
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(e);
        }
    }

    private ClassLoaderUtil() {
    }

    static final Object getUCP(ClassLoader loader) {
        if (loader instanceof BuiltinClassLoader) {
            return BuiltinClassLoader_ucp_handle.get((BuiltinClassLoader) loader);
        } else if (loader instanceof URLClassLoader) {
            return URLClassLoader_ucp_handle.get((URLClassLoader) loader);
        } else {
            throw new IllegalStateException("Unknown ClassLoader: " + loader);
        }
    }
}
