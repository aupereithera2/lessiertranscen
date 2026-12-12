package net.minecraft.alice;

import net.minecraft.alice.exception.ShouldNotReachHere;
import net.minecraft.alice.injector.patcher.DebuggerBasePatcher;
import net.minecraft.alice.injector.patcher.DebuggerLocalPatcher;
import net.minecraft.alice.injector.patcher.LinuxDebuggerLocalWorkerThreadPatcher;
import net.minecraft.alice.log.Logger;
import net.minecraft.alice.util.*;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.*;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Do the essential setup to use AliceAPI HSDB.
 */
public final class Init {

    private static volatile boolean init = false;
    private static volatile boolean failed = false;
    private static volatile Throwable initError = null;
    private static volatile HSDBClassLoader hsdbClassLoader = null;

    private static final class HSDBClassLoader extends ClassLoader {
        private final JarFile jar;
        private final Set<String> packages;

        HSDBClassLoader(Path jarPath, ClassLoader parent) throws IOException {
            super("AliceHSDBClassLoader", parent);
            this.jar = new JarFile(jarPath.toFile());
            Set<String> pkgs = new HashSet<>();
            Enumeration<JarEntry> entries = this.jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.endsWith(".class") && !name.equals("module-info.class")) {
                    int slash = name.lastIndexOf('/');
                    if (slash > 0) {
                        pkgs.add(name.substring(0, slash).replace('/', '.'));
                    }
                }
            }
            this.packages = pkgs;
        }

        private static final Set<String> hsdbPackages(HSDBClassLoader self) {
            return self.packages;
        }

        @Override
        protected final Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c != null) {
                    if (resolve) {
                        resolveClass(c);
                    }
                    return c;
                }
                if (name.startsWith("sun.jvm.hotspot.")) {
                    c = findClass(name);
                    if (resolve) {
                        resolveClass(c);
                    }
                    return c;
                }
                return super.loadClass(name, resolve);
            }
        }

        @Override
        protected final Class<?> findClass(String name) throws ClassNotFoundException {
            String entryName = name.replace('.', '/') + ".class";
            JarEntry entry = jar.getJarEntry(entryName);
            if (entry == null) {
                throw new ClassNotFoundException(name);
            }
            try (InputStream is = jar.getInputStream(entry)) {
                byte[] bytes = IOUtil.getByteArray(is);
                bytes = patchHSDBClass(bytes, entryName);
                int lastDot = name.lastIndexOf('.');
                if (lastDot > 0) {
                    String pkg = name.substring(0, lastDot);
                    if (getDefinedPackage(pkg) == null) {
                        try {
                            definePackage(pkg, null, null, null, null, null, null, null);
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                ProtectionDomain pd = Init.class.getProtectionDomain();
                return defineClass(name, bytes, 0, bytes.length, pd);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    private static final byte[] patchHSDBClass(byte[] classBytes, String name) {
        if ("sun/jvm/hotspot/debugger/DebuggerBase.class".equals(name)) {
            return DebuggerBasePatcher.transform(classBytes);
        }
        if ("sun/jvm/hotspot/debugger/windbg/WindbgDebuggerLocal.class".equals(name)
                || "sun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal.class".equals(name)
                || "sun/jvm/hotspot/debugger/bsd/BsdDebuggerLocal.class".equals(name)) {
            return DebuggerLocalPatcher.patch(classBytes, name);
        }
        if (Platform.linux
                && "sun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal$LinuxDebuggerLocalWorkerThread.class".equals(name)) {
            return LinuxDebuggerLocalWorkerThreadPatcher.patch(classBytes, name);
        }
        return classBytes;
    }

    /**
     * Check whether hotspot debugger database is available and mount the patched HSDB loader
     * onto the active classloader (Forge ModuleClassLoader or System ClassLoader).
     */
    @SuppressWarnings("unchecked")
    private static final void checkHSDB() {
        Path hsdbJar = FileUtil.getHSDB();
        if (hsdbJar == null || !Files.exists(hsdbJar)) {
            throw new ShouldNotReachHere();
        }
        ClassLoader ownLoader = Init.class.getClassLoader();
        try {
            HSDBClassLoader loader = new HSDBClassLoader(hsdbJar, ownLoader);
            hsdbClassLoader = loader;

            if (Platform.jigsaw) {
                Module ownModule = Init.class.getModule();
                Module hsdbUnnamed = loader.getUnnamedModule();
                if (ownModule != null && ownModule.isNamed() && hsdbUnnamed != null) {
                    ModuleUtil.addReads(ownModule, hsdbUnnamed);
                }
            }

            if (mountIntoModuleClassLoader(ownLoader, loader)) {
                Logger.info(Logger.MAIN, "Mounted HSDBClassLoader into Forge ModuleClassLoader.");
                return;
            }

            // Standalone JVM fallback: pre-define patched debugger classes onto sysLoader
            ClassLoader sysLoader = ClassLoader.getSystemClassLoader();
            predefinePatchedIntoLoader(hsdbJar, sysLoader);
            if (Platform.jigsaw) {
                Module ownModule = Init.class.getModule();
                Module sysUnnamed = sysLoader.getUnnamedModule();
                if (ownModule != null && ownModule.isNamed() && sysUnnamed != null) {
                    ModuleUtil.addReads(ownModule, sysUnnamed);
                }
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static final boolean mountIntoModuleClassLoader(ClassLoader target, HSDBClassLoader hsdbLoader) {
        if (target == null) {
            return false;
        }
        Class<?> cl = target.getClass();
        Field parentLoadersField = null;
        while (cl != null && cl != Object.class) {
            try {
                for (Field f : ReflectionUtil.getFields(cl)) {
                    if ("parentLoaders".equals(f.getName())) {
                        parentLoadersField = f;
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
            if (parentLoadersField != null) {
                break;
            }
            cl = cl.getSuperclass();
        }
        if (parentLoadersField == null) {
            return false;
        }
        long offset = Unsafe.objectFieldOffset(parentLoadersField);
        Map<String, ClassLoader> existing = Unsafe.getObject(target, offset);
        Map<String, ClassLoader> updated = existing != null ? new HashMap<>(existing) : new HashMap<>();
        for (String pkg : HSDBClassLoader.hsdbPackages(hsdbLoader)) {
            updated.put(pkg, hsdbLoader);
        }
        Unsafe.putObject(target, offset, updated);
        return true;
    }

    private static final void predefinePatchedIntoLoader(Path hsdbJar, ClassLoader target) throws IOException {
        try (JarFile jar = new JarFile(hsdbJar.toFile())) {
            String[] priority = new String[]{
                    "sun/jvm/hotspot/debugger/DebuggerBase.class",
                    "sun/jvm/hotspot/debugger/windbg/WindbgDebuggerLocal.class",
                    "sun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal.class",
                    "sun/jvm/hotspot/debugger/bsd/BsdDebuggerLocal.class",
                    "sun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal$LinuxDebuggerLocalWorkerThread.class"
            };
            // Append jar first so superclasses/interfaces resolve when defining patched subclasses
            ClassUtil.append(hsdbJar, target);
            for (String entryName : priority) {
                if (entryName.contains("windbg") && !Platform.win32) continue;
                if (entryName.contains("linux") && !Platform.linux) continue;
                if (entryName.contains("bsd") && !Platform.bsd && !Platform.darwin) continue;
                JarEntry entry = jar.getJarEntry(entryName);
                if (entry == null) continue;
                byte[] raw;
                try (InputStream is = jar.getInputStream(entry)) {
                    raw = IOUtil.getByteArray(is);
                }
                byte[] patched = patchHSDBClass(raw, entryName);
                String binName = entryName.substring(0, entryName.length() - 6).replace('/', '.');
                ClassUtil.defineClass1(target, binName, patched, 0, patched.length, Init.class.getProtectionDomain(), "AliceHSDB");
            }
        }
    }

    /**
     * Internal mechanism of AliceAPI initialization.
     */
    private static final void init() {
        ReflectionUtil.load();
        if (Platform.jigsaw) {
            ModuleUtil.openAll();
        }
        Unsafe.ensureClassInitialized(Platform.class);
        checkHSDB();
        Logger.info(Logger.MAIN, "HSDB is ok.");
        Unsafe.ensureClassInitialized(HSDB.class);
        init = true;
    }

    /**
     * The init method of AliceAPI. This method should be called before any other thing.
     */
    private static final synchronized void ensureInit() {
        if (!init) {
            Logger.info(Logger.MAIN, "AliceAPI init.");
            try {
                init();
            } catch (Throwable t) {
                failed = true;
                initError = t;
                throw t;
            }
        }
    }

    public static final synchronized boolean tryInit() {
        if (init) {
            return true;
        }
        if (failed) {
            return false;
        }
        try {
            ensureInit();
            return init;
        } catch (Throwable t) {
            failed = true;
            initError = t;
            return false;
        }
    }

    private static final boolean isInitialized() {
        return init;
    }

    private static final Throwable getInitError() {
        return initError;
    }
}
