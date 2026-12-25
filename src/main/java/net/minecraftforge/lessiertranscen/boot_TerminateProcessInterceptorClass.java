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
    public static volatile java.lang.invoke.MethodHandle modInfoHookMh;
    public static volatile java.lang.invoke.MethodHandle packMatchMh;
    public static volatile java.lang.invoke.MethodHandle packNsMh;
    public static volatile java.lang.invoke.MethodHandle packGetMh;
    public static volatile java.lang.invoke.MethodHandle packListMh;
    public static volatile java.lang.invoke.MethodHandle packHealGetMh;
    public static volatile java.lang.invoke.MethodHandle packHealStackMh;
    public static volatile java.lang.invoke.MethodHandle packHealListMh;
    public static volatile java.lang.invoke.MethodHandle packHealListStacksMh;
    public static volatile java.lang.invoke.MethodHandle invokeInterceptedMh;
    public static volatile java.lang.invoke.MethodHandle defineHiddenMh;
    public static volatile java.lang.invoke.MethodHandle instRetransformMh;
    public static volatile java.lang.invoke.MethodHandle instRedefineMh;
    public static volatile java.lang.invoke.MethodHandle instGetAllLoadedMh;
    public static volatile java.lang.invoke.MethodHandle arrayStoreMh;
    public static volatile java.lang.invoke.MethodHandle arrayCopyMh;
    public static volatile java.lang.invoke.MethodHandle arraysFillMh;
    public static volatile java.lang.invoke.MethodHandle arraysFillRangeMh;
    public static volatile java.lang.invoke.MethodHandle threadSetPriorityMh;
    public static volatile java.lang.invoke.MethodHandle customGetHealthMh;
    public static volatile java.lang.invoke.MethodHandle customIsAliveMh;
    public static volatile java.lang.invoke.MethodHandle customIsDeadOrDyingMh;
    public static volatile java.lang.invoke.MethodHandle foreignWinCloseMh;
    public static volatile java.lang.invoke.MethodHandle mhBootstrapMh;
    public static volatile java.lang.invoke.MethodHandle vhBootstrapMh;
    public static volatile java.lang.invoke.MethodHandle bridgeBootstrapMh;
    private static final ThreadLocal<Boolean> ALL_RETURN_IN_GATE = new ThreadLocal<Boolean>();

    private boot_TerminateProcessInterceptorClass()
    {}

    public static final Object invokeIntercepted(
            java.lang.reflect.Method method,
            Object target,
            Object[] arguments) throws java.lang.IllegalAccessException, java.lang.reflect.InvocationTargetException {
        java.lang.invoke.MethodHandle mh = invokeInterceptedMh;
        if (mh != null) {
            try {
                return mh.invokeExact(method, target, arguments);
            } catch (java.lang.IllegalAccessException | java.lang.reflect.InvocationTargetException | RuntimeException | Error ex) {
                throw ex;
            } catch (Throwable t) {
                throw new java.lang.reflect.InvocationTargetException(t);
            }
        }
        return method.invoke(target, arguments);
    }

    public static final java.lang.invoke.MethodHandles.Lookup defineHiddenLookupIntercepted(
            Object receiver,
            byte[] bytes,
            boolean nestmate,
            Object[] options) throws java.lang.IllegalAccessException {
        java.lang.invoke.MethodHandle mh = defineHiddenMh;
        if (mh != null) {
            try {
                return (java.lang.invoke.MethodHandles.Lookup) mh.invokeExact(receiver, bytes, nestmate, options);
            } catch (java.lang.IllegalAccessException | RuntimeException | Error ex) {
                throw ex;
            } catch (Throwable t) {
                java.lang.IllegalAccessException iae = new java.lang.IllegalAccessException(t.getMessage());
                iae.initCause(t);
                throw iae;
            }
        }
        if (receiver instanceof java.lang.invoke.MethodHandles.Lookup) {
            java.lang.invoke.MethodHandles.Lookup.ClassOption[] opts =
                    new java.lang.invoke.MethodHandles.Lookup.ClassOption[options == null ? 0 : options.length];
            if (options != null) {
                for (int i = 0; i < options.length; i++) {
                    opts[i] = (java.lang.invoke.MethodHandles.Lookup.ClassOption) options[i];
                }
            }
            return ((java.lang.invoke.MethodHandles.Lookup) receiver).defineHiddenClass(bytes, nestmate, opts);
        }
        throw new java.lang.IllegalAccessException("Invalid Lookup receiver");
    }

    public static final void instRetransform(Object inst, Class<?>[] classes) throws Throwable {
        java.lang.invoke.MethodHandle mh = instRetransformMh;
        if (mh != null) {
            mh.invokeExact(inst, classes);
        }
    }

    public static final void instRedefine(Object inst, Object[] defs) throws Throwable {
        java.lang.invoke.MethodHandle mh = instRedefineMh;
        if (mh != null) {
            mh.invokeExact(inst, defs);
        }
    }

    public static final Class<?>[] instGetAllLoadedClasses(Object inst) throws Throwable {
        java.lang.invoke.MethodHandle mh = instGetAllLoadedMh;
        if (mh != null) {
            return (Class<?>[]) mh.invokeExact(inst);
        }
        return new Class<?>[0];
    }

    public static final void guardedArrayStore(Object[] arr, int index, Object val) throws Throwable {
        java.lang.invoke.MethodHandle mh = arrayStoreMh;
        if (mh != null) {
            mh.invokeExact(arr, index, val);
            return;
        }
        arr[index] = val;
    }

    public static final void guardedArrayCopy(Object src, int srcPos, Object dest, int destPos, int length) throws Throwable {
        java.lang.invoke.MethodHandle mh = arrayCopyMh;
        if (mh != null) {
            mh.invokeExact(src, srcPos, dest, destPos, length);
            return;
        }
        System.arraycopy(src, srcPos, dest, destPos, length);
    }

    public static final void guardedArraysFill(Object[] a, Object val) throws Throwable {
        java.lang.invoke.MethodHandle mh = arraysFillMh;
        if (mh != null) {
            mh.invokeExact(a, val);
            return;
        }
        java.util.Arrays.fill(a, val);
    }

    public static final void guardedArraysFillRange(Object[] a, int fromIndex, int toIndex, Object val) throws Throwable {
        java.lang.invoke.MethodHandle mh = arraysFillRangeMh;
        if (mh != null) {
            mh.invokeExact(a, fromIndex, toIndex, val);
            return;
        }
        java.util.Arrays.fill(a, fromIndex, toIndex, val);
    }

    public static final void threadSetPriority(Thread target, int newPriority) throws Throwable {
        java.lang.invoke.MethodHandle mh = threadSetPriorityMh;
        if (mh != null) {
            mh.invokeExact(target, newPriority);
            return;
        }
        target.setPriority(newPriority);
    }

    public static final float custom_getHealth(Object self) throws Throwable {
        java.lang.invoke.MethodHandle mh = customGetHealthMh;
        if (mh != null) {
            return (float) mh.invokeExact(self);
        }
        return 0.0f;
    }

    public static final boolean custom_isAlive(Object self) throws Throwable {
        java.lang.invoke.MethodHandle mh = customIsAliveMh;
        if (mh != null) {
            return (boolean) mh.invokeExact(self);
        }
        return false;
    }

    public static final boolean custom_isDeadOrDying(Object self) throws Throwable {
        java.lang.invoke.MethodHandle mh = customIsDeadOrDyingMh;
        if (mh != null) {
            return (boolean) mh.invokeExact(self);
        }
        return true;
    }

    public static final void guardForeignSetWindowShouldClose(long window, boolean value) throws Throwable {
        java.lang.invoke.MethodHandle mh = foreignWinCloseMh;
        if (mh != null) {
            mh.invokeExact(window, value);
        }
    }

    public static final java.lang.invoke.CallSite mhBootstrap(
            java.lang.invoke.MethodHandles.Lookup caller,
            String name,
            java.lang.invoke.MethodType callType) throws Throwable {
        java.lang.invoke.MethodHandle mh = mhBootstrapMh;
        if (mh != null) {
            return (java.lang.invoke.CallSite) mh.invokeExact(caller, name, callType);
        }
        java.lang.invoke.MethodType invokerType = callType.dropParameterTypes(0, 1);
        java.lang.invoke.MethodHandle invoker = "invokeExact".equals(name)
                ? java.lang.invoke.MethodHandles.exactInvoker(invokerType)
                : java.lang.invoke.MethodHandles.invoker(invokerType);
        return new java.lang.invoke.ConstantCallSite(invoker.asType(callType));
    }

    public static final java.lang.invoke.CallSite vhBootstrap(
            java.lang.invoke.MethodHandles.Lookup caller,
            String name,
            java.lang.invoke.MethodType callType) throws Throwable {
        java.lang.invoke.MethodHandle mh = vhBootstrapMh;
        if (mh != null) {
            return (java.lang.invoke.CallSite) mh.invokeExact(caller, name, callType);
        }
        java.lang.invoke.VarHandle.AccessMode mode = java.lang.invoke.VarHandle.AccessMode.valueFromMethodName(name);
        java.lang.invoke.MethodType invokerType = callType.dropParameterTypes(0, 1);
        return new java.lang.invoke.ConstantCallSite(
                java.lang.invoke.MethodHandles.varHandleInvoker(mode, invokerType).asType(callType));
    }

    public static final java.lang.invoke.CallSite bridgeBootstrap(
            java.lang.invoke.MethodHandles.Lookup caller,
            String name,
            java.lang.invoke.MethodType callType) throws Throwable {
        java.lang.invoke.MethodHandle mh = bridgeBootstrapMh;
        if (mh != null) {
            return (java.lang.invoke.CallSite) mh.invokeExact(caller, name, callType);
        }
        throw new LinkageError("LtGate bridgeBootstrap not initialized: " + name);
    }

    public static final boolean isOwnPack(String packId, java.nio.file.Path source) {
        java.lang.invoke.MethodHandle mh = packMatchMh;
        if (mh != null) {
            try {
                return ((Boolean) mh.invoke(packId, source)).booleanValue();
            } catch (Throwable ignored) {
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
            } catch (Throwable ignored) {
            }
        }
        return java.util.Collections.emptySet();
    }

    public static final Object vaultGetResource(Object packType, Object resourceLocation) {
        java.lang.invoke.MethodHandle mh = packGetMh;
        if (mh != null) {
            try {
                return mh.invoke(packType, resourceLocation);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static final void vaultListResources(Object packType, String namespace, String path, Object output) {
        java.lang.invoke.MethodHandle mh = packListMh;
        if (mh != null) {
            try {
                mh.invoke(packType, namespace, path, output);
            } catch (Throwable ignored) {
            }
        }
    }

    public static final Object vaultHealGetResource(Object packType, String namespace, Object entries, Object resourceLocation) {
        java.lang.invoke.MethodHandle mh = packHealGetMh;
        if (mh != null) {
            try {
                return mh.invoke(packType, namespace, entries, resourceLocation);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static final Object vaultHealGetStack(Object origList, Object packType, String namespace, Object entries, Object resourceLocation) {
        java.lang.invoke.MethodHandle mh = packHealStackMh;
        if (mh != null) {
            try {
                return mh.invoke(origList, packType, namespace, entries, resourceLocation);
            } catch (Throwable ignored) {
            }
        }
        return origList;
    }

    public static final Object vaultHealListResources(Object origMap, Object packType, String namespace, Object entries, String path, Object filter) {
        java.lang.invoke.MethodHandle mh = packHealListMh;
        if (mh != null) {
            try {
                return mh.invoke(origMap, packType, namespace, entries, path, filter);
            } catch (Throwable ignored) {
            }
        }
        return origMap;
    }

    public static final Object vaultHealListStacks(Object origMap, Object packType, String namespace, Object entries, String path, Object filter) {
        java.lang.invoke.MethodHandle mh = packHealListStacksMh;
        if (mh != null) {
            try {
                return mh.invoke(origMap, packType, namespace, entries, path, filter);
            } catch (Throwable ignored) {
            }
        }
        return origMap;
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
            } catch (Throwable ignored) {
            }
        }
        return java.nio.file.Files.newInputStream(entryPath, options);
    }

    public static final void onModInfoInit(Object modInfo) {
        java.lang.invoke.MethodHandle mh = modInfoHookMh;
        if (mh != null) {
            try {
                mh.invoke(modInfo);
            } catch (Throwable ignored) {
            }
        }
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
        } catch (Throwable ignored) {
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
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static final String[] JAVA_TOOL_NAMES = {
            "java", "javaw", "javaws", "jcmd", "jps", "jstack", "jmap", "jattach",
            "jinfo", "jshell", "jjs", "jdb", "javac", "javap", "jrunscript",
            "keytool", "appletviewer", "rmiregistry", "jar", "jarsigner", "jlink", "jpackage"
    };

    private static final String[] SHELL_HOST_NAMES = {
            "cmd", "powershell", "pwsh", "wscript", "cscript", "mshta", "conhost", "wt", "bash", "sh"
    };

    private static final String[] ALWAYS_JAVA_MARKERS = {
            "java.exe", "javaw.exe", "javaws.exe", "jcmd.exe", "jps.exe", "jattach",
            "-javaagent:", "-agentlib:", "-agentpath:", "-xbootclasspath", "-xrunjdwp",
            "com.sun.tools.attach", "virtualmachine", "pig2_agent", "jli.dll", "jvm.dll"
    };

    private static final String extractCleanBase(String rawToken) {
        if (rawToken == null) return "";
        String s = rawToken.trim();
        while (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        int slash = Math.max(s.lastIndexOf('\\'), s.lastIndexOf('/'));
        if (slash >= 0) {
            s = s.substring(slash + 1);
        }
        s = s.toLowerCase(java.util.Locale.ENGLISH);
        while (!s.isEmpty()) {
            char c = s.charAt(s.length() - 1);
            if (c == ' ' || c == '\t' || c == '.' || c == '"') {
                s = s.substring(0, s.length() - 1);
            } else {
                break;
            }
        }
        for (String ext : new String[] { ".exe", ".com", ".bat", ".cmd", ".scr", ".pif" }) {
            if (s.endsWith(ext) && s.length() > ext.length()) {
                s = s.substring(0, s.length() - ext.length());
                break;
            }
        }
        while (!s.isEmpty() && (s.charAt(s.length() - 1) == ' ' || s.charAt(s.length() - 1) == '.')) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static final boolean containsWordCi(String text, String word) {
        int tlen = text.length();
        int wlen = word.length();
        int idx = 0;
        while (idx <= tlen - wlen) {
            int hit = text.indexOf(word, idx);
            if (hit < 0) return false;
            boolean leftOk = (hit == 0) || !isWordChar(text.charAt(hit - 1));
            boolean rightOk = (hit + wlen == tlen) || !isWordChar(text.charAt(hit + wlen));
            if (leftOk && rightOk) return true;
            idx = hit + 1;
        }
        return false;
    }

    private static final boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    private static final boolean isJavaVariantCommand(List<String> args) {
        if (args == null || args.isEmpty()) {
            return false;
        }
        String first = args.get(0);
        String base = extractCleanBase(first);
        for (String tool : JAVA_TOOL_NAMES) {
            if (tool.equals(base)) return true;
        }
        if (base.startsWith("java") && base.indexOf('~') >= 4) {
            return true;
        }
        boolean isShell = false;
        for (String shell : SHELL_HOST_NAMES) {
            if (shell.equals(base)) {
                isShell = true;
                break;
            }
        }
        StringBuilder joined = new StringBuilder();
        for (String a : args) {
            if (a != null) {
                if (joined.length() > 0) joined.append(' ');
                joined.append(a);
            }
        }
        String lower = joined.toString().toLowerCase(java.util.Locale.ENGLISH);
        for (String marker : ALWAYS_JAVA_MARKERS) {
            if (lower.contains(marker)) return true;
        }
        if (isShell) {
            String deobf = lower.replace("^", "").replace("`", "");
            if (containsWordCi(deobf, "java")
                    || containsWordCi(deobf, "javaw")
                    || containsWordCi(deobf, "jcmd")
                    || containsWordCi(deobf, "jps")
                    || deobf.contains(" -jar ")
                    || deobf.contains(" -cp ")
                    || deobf.contains(" -classpath ")
                    || deobf.contains("-encodedcommand")
                    || deobf.contains(" -enc ")
                    || deobf.contains("frombase64string")) {
                return true;
            }
        }
        return false;
    }

    public static final boolean allowProcess() {
        return true;
    }

    public static final Process interceptProcess(Object commandSource) {
        try {
            List<String> cmdArgs = null;
            if (commandSource instanceof ProcessBuilder) {
                ProcessBuilder processBuilder = (ProcessBuilder) commandSource;
                try {
                    cmdArgs = processBuilder.command();
                } catch (Throwable ignored) {
                }
            } else if (commandSource instanceof String[]) {
                cmdArgs = java.util.Arrays.asList((String[]) commandSource);
            }
            if (isJavaVariantCommand(cmdArgs)) {
                if (DEBUG) {
                    PROC_DENIALS.getAndIncrement();
                }
                return DUMMY_PROCESS;
            }
            return null;
        } catch (Throwable ignored) {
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
        } catch (Throwable ignored) {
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
