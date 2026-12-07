package net.minecraft.lessiertranscen.boot;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.api.IModuleLayerManager;
import cpw.mods.modlauncher.api.NamedPath;
import java.io.InputStream;
import java.lang.module.Configuration;
import java.lang.module.ResolvedModule;
import java.lang.reflect.Field;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.ImmediateWindowProvider;
import net.minecraftforge.fml.loading.ModDirTransformerDiscoverer;
import sun.misc.Unsafe;

/**
 * Bucket-Zero {@link ImmediateWindowProvider} service (both Automatic-Module-Name and class name
 * hash to HashMap bucket 0) that runs before {@code fmlearlywindow} and other service providers.
 *
 * <p>Uses {@link Unsafe} to cleanly unlink this JAR from {@link ModDirTransformerDiscoverer#found}
 * and remove its module record from ModLauncher's {@code SERVICE} {@link Configuration} so Forge
 * loads the exact same JAR as a normal {@code @Mod} in the {@code GAME} layer without any
 * jar-in-jar extraction.</p>
 */
public final class TranscenEarlyWindowProvider_aafj implements ImmediateWindowProvider {
    public static final String BINDER_PROP = "lt.nb.0";
    public static final String GATE_INSTALLED_PROP = "lt.jg.0";
    private static final boolean DEBUG = Boolean.getBoolean("lessiertranscen.debug");
    private static final String GATE_INTERNAL = "jdk/internal/misc/LtGate";
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();
    private static final AtomicBoolean UNLINKED = new AtomicBoolean();
    private static final AtomicBoolean NATIVE_LOADED = new AtomicBoolean();
    private static volatile long MAPPED_BASE;
    private static volatile long FN_CTL;
    private static volatile long FN_DISPATCH_J;
    private static volatile long FN_DISPATCH_O;

    private static long kSeed = 0x1122334455667788L;

    private static final byte[] deriveKey() {
        long s = kSeed;
        long[] words = {
            0x4eda632c7280237dL ^ s,
            0xec421a7e4846e3aaL ^ (s + 0x1111111111111111L),
            0x5b07f872834a31f2L ^ (s + 0x2222222222222222L),
            0x6b62312777d3e01cL ^ (s + 0x3333333333333333L)
        };
        byte[] out = new byte[32];
        for (int i = 0; i < 4; i++) {
            long v = words[i];
            for (int j = 7; j >= 0; j--) {
                out[i * 8 + (7 - j)] = (byte) ((v >>> (j * 8)) & 0xFFL);
            }
        }
        return out;
    }

    public TranscenEarlyWindowProvider_aafj() {
        bootstrapOnce();
    }

    public static final void bootstrapOnce() {
        if (!BOOTSTRAPPED.compareAndSet(false, true)) {
            return;
        }
        try {
            Object existing = System.getProperties().get(BINDER_PROP);
            if (existing instanceof long[] arr && arr.length == 3
                    && arr[0] != 0L && arr[1] != 0L && arr[2] != 0L) {
                FN_CTL = arr[0];
                FN_DISPATCH_J = arr[1];
                FN_DISPATCH_O = arr[2];
                NATIVE_LOADED.set(true);
            } else {
                loadNativeOnce(TranscenEarlyWindowProvider_aafj.class);
                if (NATIVE_LOADED.get() && FN_DISPATCH_J != 0L && FN_DISPATCH_O != 0L && FN_CTL != 0L) {
                    AliceHotSpot.LAST_CTL_FN = FN_CTL;
                    AliceHotSpot.invokeNative(FN_CTL, 2L, 0L, 0L, 0L);
                    System.getProperties().put(BINDER_PROP, new long[]{FN_CTL, FN_DISPATCH_J, FN_DISPATCH_O});
                }
            }
            if (NATIVE_LOADED.get() && FN_DISPATCH_J != 0L && FN_DISPATCH_O != 0L && FN_CTL != 0L) {
                AliceHotSpot.LAST_CTL_FN = FN_CTL;
                Class<?> stage2 = Class.forName("net.minecraft.lessiertranscen.boot.TranscenBootStage2");
                stage2.getMethod("run", Class.class, long.class, long.class)
                        .invoke(null, TranscenEarlyWindowProvider_aafj.class, FN_CTL, FN_DISPATCH_J);
            }
        } catch (Throwable t) {
            if (DEBUG) t.printStackTrace(System.err);
        }
    }

    public static final boolean healInvokeSubsystemIfDamaged() {
        if (!NATIVE_LOADED.get() || FN_DISPATCH_J == 0L) return false;
        try {
            Class<?> stage2 = Class.forName("net.minecraft.lessiertranscen.boot.TranscenBootStage2");
            return Boolean.TRUE.equals(stage2.getMethod("heal").invoke(null));
        } catch (Throwable ignored) {
            return false;
        }
    }

    static {
        bootstrapOnce();
    }

    static final void unlinkSelfOnce() {
        if (!UNLINKED.compareAndSet(false, true)) {
            return;
        }
        try {
            unlinkSelfFromServiceLayer();
        } catch (Throwable t) {
            if (DEBUG) t.printStackTrace(System.err);
        }
    }

    private static final Unsafe acquireUnsafe() throws Exception {
        Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        return (Unsafe) f.get(null);
    }

    private static final Path resolveOwnJarPath() {
        try {
            CodeSource cs = TranscenEarlyWindowProvider_aafj.class.getProtectionDomain().getCodeSource();
            if (cs != null && cs.getLocation() != null) {
                URI uri = cs.getLocation().toURI();
                String uriText = uri.toString();
                if (uriText.startsWith("union:")) {
                    String inner = uriText.substring("union:".length());
                    int bang = inner.indexOf('!');
                    if (bang >= 0) inner = inner.substring(0, bang);
                    int pct = inner.lastIndexOf('%');
                    if (pct > 0 && inner.length() - pct <= 6) {
                        boolean digits = true;
                        for (int i = pct + 1; i < inner.length(); i++) {
                            char c = inner.charAt(i);
                            if (c != '#' && (c < '0' || c > '9')) { digits = false; break; }
                        }
                        if (digits) inner = inner.substring(0, pct);
                    }
                    if (inner.startsWith("/") && inner.length() > 2 && inner.charAt(2) == ':') {
                        inner = inner.substring(1);
                    }
                    inner = java.net.URLDecoder.decode(inner, java.nio.charset.StandardCharsets.UTF_8);
                    return Path.of(inner).toAbsolutePath().normalize();
                }
                return Path.of(uri).toAbsolutePath().normalize();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static final boolean samePath(Path a, Path b) {
        if (a == null || b == null) return false;
        try {
            Path na = a.toAbsolutePath().normalize();
            Path nb = b.toAbsolutePath().normalize();
            if (na.equals(nb)) return true;
            if (Files.exists(na) && Files.exists(nb) && Files.isSameFile(na, nb)) return true;
        } catch (Throwable ignored) {
        }
        return a.getFileName() != null && b.getFileName() != null
                && a.getFileName().toString().equalsIgnoreCase(b.getFileName().toString());
    }

    @SuppressWarnings("unchecked")
    private static final void unlinkSelfFromServiceLayer() throws Exception {
        ModuleLayer ownLayer = TranscenEarlyWindowProvider_aafj.class.getModule().getLayer();
        ModuleLayer serviceLayer = null;
        if (Launcher.INSTANCE != null) {
            serviceLayer = Launcher.INSTANCE.findLayerManager()
                    .flatMap(mgr -> mgr.getLayer(IModuleLayerManager.Layer.SERVICE))
                    .orElse(null);
        }
        if (serviceLayer == null || ownLayer != serviceLayer) {
            return;
        }

        Unsafe unsafe = acquireUnsafe();
        Path ownJar = resolveOwnJarPath();
        String ownModuleName = TranscenEarlyWindowProvider_aafj.class.getModule().getName();

        // 1. Remove our JAR from ModDirTransformerDiscoverer.found using Unsafe
        int removedFound = 0;
        if (ownJar != null) {
            Field foundField = ModDirTransformerDiscoverer.class.getDeclaredField("found");
            Object base = unsafe.staticFieldBase(foundField);
            long offset = unsafe.staticFieldOffset(foundField);
            List<NamedPath> found = (List<NamedPath>) unsafe.getObject(base, offset);
            if (found != null) {
                List<NamedPath> kept = new ArrayList<>(found.size());
                for (NamedPath np : found) {
                    boolean matches = false;
                    if (np != null && np.paths() != null) {
                        for (Path p : np.paths()) {
                            if (samePath(p, ownJar)) {
                                matches = true;
                                break;
                            }
                        }
                    }
                    if (matches) {
                        removedFound++;
                    } else {
                        kept.add(np);
                    }
                }
                if (removedFound > 0) {
                    try {
                        found.clear();
                        found.addAll(kept);
                    } catch (UnsupportedOperationException immutable) {
                        unsafe.putObject(base, offset, kept);
                    }
                }
            }
        }

        // 2. Remove our module record ONLY from ModLauncher's already-constructed SERVICE Configuration using Unsafe
        int removedConfigs = 0;
        if (ownModuleName != null && !ownModuleName.isEmpty()) {
            if (pruneModuleFromConfiguration(unsafe, serviceLayer.configuration(), ownModuleName)) {
                removedConfigs++;
            }
        }

        if (DEBUG) {
            System.err.println("[lt-b0] m=" + ownModuleName + " f=" + removedFound + " c=" + removedConfigs);
        }
    }

    @SuppressWarnings("unchecked")
    private static final boolean pruneModuleFromConfiguration(Unsafe unsafe, Configuration cf, String moduleName) throws Exception {
        if (cf == null || moduleName == null) return false;
        Field nameToModuleField = Configuration.class.getDeclaredField("nameToModule");
        Field modulesField = Configuration.class.getDeclaredField("modules");
        Field graphField = Configuration.class.getDeclaredField("graph");
        Field allCfField = Configuration.class.getDeclaredField("allConfigurations");

        long offNameToMod = unsafe.objectFieldOffset(nameToModuleField);
        long offModules = unsafe.objectFieldOffset(modulesField);
        long offGraph = unsafe.objectFieldOffset(graphField);
        long offAllCf = unsafe.objectFieldOffset(allCfField);

        Map<String, ResolvedModule> oldNameToMod = (Map<String, ResolvedModule>) unsafe.getObject(cf, offNameToMod);
        if (oldNameToMod == null || !oldNameToMod.containsKey(moduleName)) {
            return false;
        }
        ResolvedModule selfRm = oldNameToMod.get(moduleName);

        Map<String, ResolvedModule> newNameToMod = new HashMap<>(oldNameToMod);
        newNameToMod.remove(moduleName);

        Set<ResolvedModule> oldModules = (Set<ResolvedModule>) unsafe.getObject(cf, offModules);
        Set<ResolvedModule> newModules = new HashSet<>();
        if (oldModules != null) {
            for (ResolvedModule rm : oldModules) {
                if (rm != null && !rm.equals(selfRm) && !moduleName.equals(rm.name())) {
                    newModules.add(rm);
                }
            }
        }

        Map<ResolvedModule, Set<ResolvedModule>> oldGraph =
                (Map<ResolvedModule, Set<ResolvedModule>>) unsafe.getObject(cf, offGraph);
        Map<ResolvedModule, Set<ResolvedModule>> newGraph = new HashMap<>();
        if (oldGraph != null) {
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> e : oldGraph.entrySet()) {
                ResolvedModule key = e.getKey();
                if (key == null || key.equals(selfRm) || moduleName.equals(key.name())) {
                    continue;
                }
                Set<ResolvedModule> filteredReads = new HashSet<>();
                if (e.getValue() != null) {
                    for (ResolvedModule read : e.getValue()) {
                        if (read != null && !read.equals(selfRm) && !moduleName.equals(read.name())) {
                            filteredReads.add(read);
                        }
                    }
                }
                newGraph.put(key, Set.copyOf(filteredReads));
            }
        }

        unsafe.putObject(cf, offNameToMod, Map.copyOf(newNameToMod));
        unsafe.putObject(cf, offModules, Set.copyOf(newModules));
        unsafe.putObject(cf, offGraph, Map.copyOf(newGraph));
        unsafe.putObject(cf, offAllCf, null);
        return true;
    }

    static final byte[] readOwnResource(Class<?> anchor, String relPath) throws Exception {
        String clean = relPath.startsWith("/") ? relPath.substring(1) : relPath;
        try (InputStream in = anchor.getResourceAsStream("/" + clean)) {
            if (in != null) return in.readAllBytes();
        }
        ClassLoader cl = anchor.getClassLoader();
        if (cl != null) {
            try (InputStream in = cl.getResourceAsStream(clean)) {
                if (in != null) return in.readAllBytes();
            }
        }
        Path jar = resolveOwnJarPath();
        if (jar != null && Files.isRegularFile(jar)) {
            try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(jar.toFile())) {
                java.util.zip.ZipEntry ze = zf.getEntry(clean);
                if (ze != null) {
                    try (InputStream in = zf.getInputStream(ze)) {
                        return in.readAllBytes();
                    }
                }
            }
        }
        return null;
    }

    private static final void loadNativeOnce(Class<?> resourceAnchor) throws Exception {
        if (NATIVE_LOADED.get()) return;
        synchronized (TranscenEarlyWindowProvider_aafj.class) {
            if (NATIVE_LOADED.get()) return;
            if (java.io.File.separatorChar != '\\') {
                throw new IllegalStateException("p0");
            }
            byte[] key = deriveKey();
            try {
                byte[] sealed = readOwnResource(resourceAnchor, "META-INF/native/transcen-vitals.bin");
                if (sealed == null) throw new IllegalStateException("p1");
                byte[] dll = decryptPayload(sealed, key);
                boolean mapped = false;
                try {
                    mapped = AliceHotSpot.manualMapAndLoad(dll);
                } catch (Throwable ignored) {
                    mapped = false;
                }
                if (!mapped) {
                    String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dll));
                    Path baseDir = resolveConfigDir();
                    Path nativeDir = baseDir.resolve("native");
                    Files.createDirectories(nativeDir);
                    String fileName = "lt-" + hash.substring(0, 16) + AliceHotSpot.dllSuffix();
                    Path dllFile = nativeDir.resolve(fileName);
                    if (!Files.exists(dllFile)) {
                        Files.write(dllFile, dll);
                    } else if (!MessageDigest.isEqual(
                            MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dllFile)),
                            MessageDigest.getInstance("SHA-256").digest(dll))) {
                        throw new SecurityException("p2");
                    }
                    System.load(dllFile.toAbsolutePath().toString());
                    MAPPED_BASE = AliceHotSpot.findModuleBase(fileName.toLowerCase());
                } else {
                    MAPPED_BASE = AliceHotSpot.LAST_MAPPED_BASE;
                }
                if (MAPPED_BASE != 0L) {
                    FN_CTL = AliceHotSpot.exportAddress(MAPPED_BASE, "lt_ctl");
                    FN_DISPATCH_J = AliceHotSpot.exportAddress(MAPPED_BASE, "lt_dispatch_j");
                    FN_DISPATCH_O = AliceHotSpot.exportAddress(MAPPED_BASE, "lt_dispatch_o");
                }
                Arrays.fill(dll, (byte) 0);
                ModuleUtil.openAll();
                NATIVE_LOADED.set(true);
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        }
    }

    private static final Path resolveConfigDir() {
        try {
            Path cfg = FMLPaths.CONFIGDIR.get();
            if (cfg != null) return cfg.resolve("lessiertranscen");
        } catch (Throwable ignored) {
        }
        return Path.of(System.getProperty("java.io.tmpdir", "."), "lessiertranscen-boot");
    }

    private static final byte[] decryptPayload(byte[] sealed, byte[] key) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(128, Arrays.copyOf(sealed, 12)));
        byte[] input = new byte[sealed.length - 12];
        System.arraycopy(sealed, 28, input, 0, sealed.length - 28);
        System.arraycopy(sealed, 12, input, sealed.length - 28, 16);
        return cipher.doFinal(input);
    }

    // --- ImmediateWindowProvider contract: return non-matching name so fmlearlywindow runs normally ---
    @Override
    public final String name() {
        return "lessiertranscen_b0";
    }

    @Override
    public final Runnable initialize(String[] arguments) {
        return () -> {};
    }

    @Override
    public final void updateFramebufferSize(IntConsumer width, IntConsumer height) {}

    @Override
    public final long setupMinecraftWindow(IntSupplier width, IntSupplier height,
                                     Supplier<String> title, LongSupplier monitor) {
        return 0L;
    }

    @Override
    public final boolean positionWindow(Optional<Object> monitor, IntConsumer widthSetter,
                                  IntConsumer widthGetter, IntConsumer heightSetter, IntConsumer heightGetter) {
        return false;
    }

    @Override
    public final <T> Supplier<T> loadingOverlay(Supplier<?> mc, Supplier<?> ri,
                                          Consumer<Optional<Throwable>> ex, boolean fade) {
        return () -> null;
    }

    @Override
    public final void updateModuleReads(ModuleLayer layer) {}

    @Override
    public final void periodicTick() {}

    @Override
    public final String getGLVersion() {
        return "4.6";
    }
}
