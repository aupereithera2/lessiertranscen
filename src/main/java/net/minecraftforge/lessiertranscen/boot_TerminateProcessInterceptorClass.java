package net.minecraftforge.lessiertranscen;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class boot_TerminateProcessInterceptorClass
{
    private static final boolean DEBUG = Boolean.getBoolean("lessiertranscen.debug");
    private static final StackWalker WALKER = StackWalker.getInstance(
            java.util.EnumSet.of(StackWalker.Option.RETAIN_CLASS_REFERENCE, StackWalker.Option.SHOW_HIDDEN_FRAMES));
    private static final Process DUMMY_PROCESS = new boot_NoCreateProcess();
    private static final AtomicInteger EXIT_DENIALS = new AtomicInteger();
    private static final AtomicInteger PROC_DENIALS = new AtomicInteger();
    public static volatile boolean allReturnActive;
    public static volatile java.util.function.BooleanSupplier allReturnGate;
    public static volatile java.lang.invoke.MethodHandle scanStreamMh;
    public static volatile java.lang.invoke.MethodHandle packMatchMh;
    public static volatile java.lang.invoke.MethodHandle packNsMh;
    public static volatile java.lang.invoke.MethodHandle packGetMh;
    public static volatile java.lang.invoke.MethodHandle packListMh;
    private static final ThreadLocal<Boolean> ALL_RETURN_IN_GATE = new ThreadLocal<Boolean>();

    private boot_TerminateProcessInterceptorClass()
    {}

    public static final boolean isOwnPack(String packId, java.nio.file.Path source) {
        java.lang.invoke.MethodHandle mh = packMatchMh;
        if (mh != null) {
            try {
                return ((Boolean) mh.invoke(packId, source)).booleanValue();
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:31", ignored); 
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public static final java.util.Set<String> vaultNamespaces(Object packType) {
        java.lang.invoke.MethodHandle mh = packNsMh;
        if (mh != null) {
            try {
                Object res = mh.invoke(packType);
                if (res instanceof java.util.Set) {
                    return (java.util.Set<String>) res;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:46", ignored); 
            }
        }
        return java.util.Collections.emptySet();
    }

    public static final Object vaultGetResource(Object packType, Object resourceLocation) {
        java.lang.invoke.MethodHandle mh = packGetMh;
        if (mh != null) {
            try {
                return mh.invoke(packType, resourceLocation);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:57", ignored); 
            }
        }
        return null;
    }

    public static final void vaultListResources(Object packType, String namespace, String path, Object output) {
        java.lang.invoke.MethodHandle mh = packListMh;
        if (mh != null) {
            try {
                mh.invoke(packType, namespace, path, output);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:68", ignored); 
            }
        }
    }

    public static final java.io.InputStream openScanStream(
            java.nio.file.Path entryPath,
            java.nio.file.OpenOption[] options,
            java.nio.file.Path modFilePath) throws java.io.IOException {
        java.lang.invoke.MethodHandle mh = scanStreamMh;
        if (mh != null) {
            try {
                java.io.InputStream custom = (java.io.InputStream) mh.invoke(modFilePath, entryPath);
                if (custom != null) {
                    return custom;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:84", ignored); 
            }
        }
        return java.nio.file.Files.newInputStream(entryPath, options);
    }

    public static final boolean allReturnBlocked()
    {
        if (!allReturnActive)
        {
            return false;
        }
        if (Boolean.TRUE.equals(ALL_RETURN_IN_GATE.get()))
        {
            return false;
        }
        ALL_RETURN_IN_GATE.set(Boolean.TRUE);
        try
        {
            java.util.function.BooleanSupplier gate = allReturnGate;
            return gate == null || gate.getAsBoolean();
        } finally
        {
            ALL_RETURN_IN_GATE.set(Boolean.FALSE);
        }
    }

    public static final void warm()
    {
        findInitiator();
        DUMMY_PROCESS.isAlive();
    }

    public static final boolean allowExit(int status) {
        try {
            Class<?> initiator = findInitiator();
            if (initiator == null) {
                return status == 0;
            }
            if (isTrustedCallerClass(initiator, false)) {
                return true;
            }
            if (DEBUG) {
                EXIT_DENIALS.getAndIncrement();
            }
            return false;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:130", ignored); 
            return status == 0;
        }
    }

    public static final boolean allowThreadControl() {
        try {
            Class<?> initiator = findInitiator();
            if (initiator == null || isTrustedCallerClass(initiator, false)) {
                return true;
            }
            if (DEBUG) {
                EXIT_DENIALS.getAndIncrement();
            }
            return false;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:145", ignored); 
            return true;
        }
    }

    public static final boolean allowProcess() {
        try {
            Class<?> initiator = findInitiator();
            if (initiator != null && isTrustedCallerClass(initiator, true)) {
                return true;
            }
            if (DEBUG) {
                PROC_DENIALS.getAndIncrement();
            }
            return false;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:160", ignored); 
            return false;
        }
    }

    public static final Process interceptProcess(Object commandSource) {
        try {
            Class<?> initiator = findInitiator();
            if (initiator != null && isTrustedCallerClass(initiator, true)) {
                return null;
            }
            if (DEBUG && PROC_DENIALS.getAndIncrement() < 32) {
                Object cmd = commandSource;
                if (commandSource instanceof ProcessBuilder) {
                    ProcessBuilder processBuilder = (ProcessBuilder) commandSource;
                    try {
                        cmd = processBuilder.command();
                    } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:177", ignored); 
                    }
                } else if (commandSource instanceof String[]) {
                    String[] commandArgs = (String[]) commandSource;
                    cmd = List.of(commandArgs);
                }
            }
            return DUMMY_PROCESS;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:185", ignored); 
            return null;
        }
    }

    private static final Class<?> findInitiator()
    {
        final Class<?>[] found = new Class<?>[2];
        WALKER.forEach(new boot_CallStackResearcherClass(found));
        // If ANY foreign mod class is anywhere on the call stack, return it to veto trampolines!
        return found[1] != null ? found[1] : found[0];
    }

    static final boolean isJdkFrame(Class<?> cls)
    {
        if (cls == null)
        {
            return true;
        }
        String name = cls.getName();
        if (name.startsWith("net.minecraftforge.lessiertranscen.boot_")
                && cls.getClassLoader() == boot_TerminateProcessInterceptorClass.class.getClassLoader())
        {
            return true;
        }
        if (cls.getClassLoader() != null || isForeignModOrigin(cls))
        {
            return false;
        }
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("sun.")
                || name.startsWith("com.sun.");
    }

    static final boolean isForeignFrame(Class<?> cls)
    {
        return cls != null && isForeignModOrigin(cls);
    }

    private static final String normalizeCodeLocation(Class<?> cls) {
        if (cls == null) {
            return null;
        }
        try {
            java.security.ProtectionDomain pd = cls.getProtectionDomain();
            java.security.CodeSource cs = pd != null ? pd.getCodeSource() : null;
            java.net.URL url = cs != null ? cs.getLocation() : null;
            if (url == null) {
                Class<?> host = cls.getNestHost();
                if (host != null && host != cls) {
                    return normalizeCodeLocation(host);
                }
                return null;
            }
            String s = java.net.URLDecoder.decode(url.toString(), java.nio.charset.StandardCharsets.UTF_8.name());
            return s.replace('\\', '/').toLowerCase(java.util.Locale.ENGLISH);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TerminateProcessInterceptorClass.java:224", ignored); 
            return null;
        }
    }

    private static final boolean isForeignModOrigin(Class<?> cls) {
        String loc = normalizeCodeLocation(cls);
        if (loc == null) {
            return cls != null && cls.isHidden();
        }
        if (loc.contains("/libraries/") || loc.contains("/.gradle/caches/")) {
            return false;
        }
        if (!loc.contains("/mods/") && !loc.contains("/coremods/")) {
            return false;
        }
        String ownJar = System.getProperty("lt.jar.0", "");
        if (!ownJar.isEmpty()) {
            String normOwn = ownJar.replace('\\', '/').toLowerCase(java.util.Locale.ENGLISH);
            if (loc.contains(normOwn)) {
                return false;
            }
        }
        return true;
    }

    private static final boolean isTrustedCallerClass(Class<?> cls, boolean allowOshi) {
        if (cls == null || isForeignModOrigin(cls)) {
            return false;
        }
        String name = cls.getName();
        return allowOshi ? isTrustedProcessOrigin(name) : isTrustedExitOrigin(name);
    }

    private static final boolean isTrustedExitOrigin(String name)
    {
        return name.startsWith("net.minecraft.")
                || name.startsWith("com.mojang.")
                || name.startsWith("net.minecraftforge.")
                || name.startsWith("cpw.mods.")
                || name.startsWith("org.lwjgl.")
                || name.startsWith("org.gradle.")
                || name.startsWith("worker.org.gradle.")
                || name.startsWith("net.minecraftforge.lessiertranscen.");
    }

    private static final boolean isTrustedProcessOrigin(String name)
    {
        return isTrustedExitOrigin(name) || name.startsWith("oshi.");
    }
}
