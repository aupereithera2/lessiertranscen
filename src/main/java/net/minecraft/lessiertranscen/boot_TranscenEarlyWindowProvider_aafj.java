package net.minecraft.lessiertranscen;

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
public final class boot_TranscenEarlyWindowProvider_aafj implements ImmediateWindowProvider
{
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

    private static final long kSeed;
    static { kSeed = 0x1122334455667788L; }

    private static final byte[] deriveKey()
    {
        long seed = kSeed;
        long[] words = {
            0x4eda632c7280237dL ^ seed,
            0xec421a7e4846e3aaL ^ (seed + 0x1111111111111111L),
            0x5b07f872834a31f2L ^ (seed + 0x2222222222222222L),
            0x6b62312777d3e01cL ^ (seed + 0x3333333333333333L)
        };
        byte[] out = new byte[32];
        for (int i = 0; i < 4; i++)
        {
            long word = words[i];
            for (int j = 7; j >= 0; j--)
            {
                out[i * 8 + (7 - j)] = (byte) ((word >>> (j * 8)) & 0xFFL);
            }
        }
        return out;
    }

    public boot_TranscenEarlyWindowProvider_aafj()
    {
        bootstrapOnce();
    }

    public static final void bootstrapOnce()
    {
        if (!BOOTSTRAPPED.compareAndSet(false, true))
        {
            return;
        }
        try
        {
            Object existing = System.getProperties().get(BINDER_PROP);
            long[] binderAddrs = existing instanceof long[] ? (long[]) existing : null;
            if (binderAddrs != null && binderAddrs.length == 3
                    && binderAddrs[0] != 0L && binderAddrs[1] != 0L && binderAddrs[2] != 0L)
                    {
                FN_CTL = binderAddrs[0];
                FN_DISPATCH_J = binderAddrs[1];
                FN_DISPATCH_O = binderAddrs[2];
                NATIVE_LOADED.set(true);
            } else
            {
                loadNativeOnce(boot_TranscenEarlyWindowProvider_aafj.class);
                if (NATIVE_LOADED.get() && FN_DISPATCH_J != 0L && FN_DISPATCH_O != 0L && FN_CTL != 0L)
                {
                    boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
                    boot_AliceHotSpot.invokeNative(FN_CTL, 2L, 0L, 0L, 0L);
                    System.getProperties().put(BINDER_PROP, new long[]{FN_CTL, FN_DISPATCH_J, FN_DISPATCH_O});
                }
            }
            if (NATIVE_LOADED.get() && FN_DISPATCH_J != 0L && FN_DISPATCH_O != 0L && FN_CTL != 0L)
            {
                boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
                Class<?> stage2 = Class.forName("net.minecraft.lessiertranscen.boot_Boot2");
                stage2.getMethod("run", Class.class, long.class, long.class)
                        .invoke(null, boot_TranscenEarlyWindowProvider_aafj.class, FN_CTL, FN_DISPATCH_J);
            }
        } catch (Throwable ignored)
        {
        }
    }

    static final boolean healInvokeSubsystemIfDamaged()
    {
        if (!NATIVE_LOADED.get() || FN_DISPATCH_J == 0L) return false;
        try
        {
            Class<?> stage2 = Class.forName("net.minecraft.lessiertranscen.boot_Boot2");
            return Boolean.TRUE.equals(stage2.getMethod("heal").invoke(null));
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    static
    {
        bootstrapOnce();
    }

    static final void unlinkSelfOnce()
    {
        if (!UNLINKED.compareAndSet(false, true))
        {
            return;
        }
        try
        {
            unlinkSelfFromServiceLayer();
        } catch (Throwable ignored)
        {
        }
    }

    private static final Unsafe acquireUnsafe() throws Exception
    {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        return (Unsafe) unsafeField.get(null);
    }

    private static final Path resolveOwnJarPath()
    {
        try
        {
            CodeSource codeSource = boot_TranscenEarlyWindowProvider_aafj.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null)
            {
                URI uri = codeSource.getLocation().toURI();
                String uriText = uri.toString();
                if (uriText.startsWith("union:"))
                {
                    String inner = uriText.substring("union:".length());
                    int bang = inner.indexOf('!');
                    if (bang >= 0) inner = inner.substring(0, bang);
                    int pct = inner.lastIndexOf('%');
                    if (pct > 0 && inner.length() - pct <= 6)
                    {
                        boolean digits = true;
                        for (int i = pct + 1; i < inner.length(); i++)
                        {
                            char ch = inner.charAt(i);
                            if (ch != '#' && (ch < '0' || ch > '9'))
                            { digits = false; break; }
                        }
                        if (digits) inner = inner.substring(0, pct);
                    }
                    if (inner.startsWith("/") && inner.length() > 2 && inner.charAt(2) == ':')
                    {
                        inner = inner.substring(1);
                    }
                    inner = java.net.URLDecoder.decode(inner, java.nio.charset.StandardCharsets.UTF_8);
                    return Path.of(inner).toAbsolutePath().normalize();
                }
                return Path.of(uri).toAbsolutePath().normalize();
            }
        } catch (Throwable ignored)
        {
        }
        return null;
    }

    private static final boolean samePath(Path first, Path second)
    {
        if (first == null || second == null) return false;
        try
        {
            Path normalizedFirst = first.toAbsolutePath().normalize();
            Path normalizedSecond = second.toAbsolutePath().normalize();
            if (normalizedFirst.equals(normalizedSecond)) return true;
            if (Files.exists(normalizedFirst) && Files.exists(normalizedSecond) && Files.isSameFile(normalizedFirst, normalizedSecond)) return true;
        } catch (Throwable ignored)
        {
        }
        return first.getFileName() != null && second.getFileName() != null
                && first.getFileName().toString().equalsIgnoreCase(second.getFileName().toString());
    }

    @SuppressWarnings("unchecked")
    private static final void unlinkSelfFromServiceLayer() throws Exception
    {
        ModuleLayer ownLayer = boot_TranscenEarlyWindowProvider_aafj.class.getModule().getLayer();
        ModuleLayer serviceLayer = null;
        if (Launcher.INSTANCE != null)
        {
            Optional<IModuleLayerManager> layerManagerOpt = Launcher.INSTANCE.findLayerManager();
            if (layerManagerOpt.isPresent())
            {
                serviceLayer = layerManagerOpt.get().getLayer(IModuleLayerManager.Layer.SERVICE).orElse(null);
            }
        }
        if (serviceLayer == null || ownLayer != serviceLayer)
        {
            return;
        }

        Unsafe unsafe = acquireUnsafe();
        Path ownJar = resolveOwnJarPath();
        String ownModuleName = boot_TranscenEarlyWindowProvider_aafj.class.getModule().getName();

        // 1. Remove our JAR from ModDirTransformerDiscoverer.found using Unsafe
        int removedFound = 0;
        if (ownJar != null)
        {
            Field foundField = ModDirTransformerDiscoverer.class.getDeclaredField("found");
            Object base = unsafe.staticFieldBase(foundField);
            long offset = unsafe.staticFieldOffset(foundField);
            List<NamedPath> found = (List<NamedPath>) unsafe.getObject(base, offset);
            if (found != null)
            {
                List<NamedPath> kept = new ArrayList<>(found.size());
                for (NamedPath namedPath : found)
                {
                    boolean matches = false;
                    if (namedPath != null && namedPath.paths() != null)
                    {
                        for (Path candidatePath : namedPath.paths())
                        {
                            if (samePath(candidatePath, ownJar))
                            {
                                matches = true;
                                break;
                            }
                        }
                    }
                    if (matches)
                    {
                        removedFound++;
                    } else
                    {
                        kept.add(namedPath);
                    }
                }
                if (removedFound > 0)
                {
                    try
                    {
                        found.clear();
                        found.addAll(kept);
                    } catch (UnsupportedOperationException immutable)
                    {
                        unsafe.putObject(base, offset, kept);
                    }
                }
            }
        }

        // 2. Remove our module record ONLY from ModLauncher's already-constructed SERVICE Configuration using Unsafe
        int removedConfigs = 0;
        if (ownModuleName != null && !ownModuleName.isEmpty())
        {
            if (pruneModuleFromConfiguration(unsafe, serviceLayer.configuration(), ownModuleName))
            {
                removedConfigs++;
            }
        }

        if (DEBUG)
        {
        }
    }

    @SuppressWarnings("unchecked")
    private static final boolean pruneModuleFromConfiguration(Unsafe unsafe, Configuration config, String moduleName) throws Exception
    {
        if (config == null || moduleName == null) return false;
        Field nameToModuleField = Configuration.class.getDeclaredField("nameToModule");
        Field modulesField = Configuration.class.getDeclaredField("modules");
        Field graphField = Configuration.class.getDeclaredField("graph");
        Field allCfField = Configuration.class.getDeclaredField("allConfigurations");

        long offNameToMod = unsafe.objectFieldOffset(nameToModuleField);
        long offModules = unsafe.objectFieldOffset(modulesField);
        long offGraph = unsafe.objectFieldOffset(graphField);
        long offAllCf = unsafe.objectFieldOffset(allCfField);

        Map<String, ResolvedModule> oldNameToMod = (Map<String, ResolvedModule>) unsafe.getObject(config, offNameToMod);
        if (oldNameToMod == null || !oldNameToMod.containsKey(moduleName))
        {
            return false;
        }
        ResolvedModule selfRm = oldNameToMod.get(moduleName);

        Map<String, ResolvedModule> newNameToMod = new HashMap<>(oldNameToMod);
        newNameToMod.remove(moduleName);

        Set<ResolvedModule> oldModules = (Set<ResolvedModule>) unsafe.getObject(config, offModules);
        Set<ResolvedModule> newModules = new HashSet<>();
        if (oldModules != null)
        {
            for (ResolvedModule resolvedModule : oldModules)
            {
                if (resolvedModule != null && !resolvedModule.equals(selfRm) && !moduleName.equals(resolvedModule.name()))
                {
                    newModules.add(resolvedModule);
                }
            }
        }

        Map<ResolvedModule, Set<ResolvedModule>> oldGraph =
                (Map<ResolvedModule, Set<ResolvedModule>>) unsafe.getObject(config, offGraph);
        Map<ResolvedModule, Set<ResolvedModule>> newGraph = new HashMap<>();
        if (oldGraph != null)
        {
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> graphEntry : oldGraph.entrySet())
            {
                ResolvedModule key = graphEntry.getKey();
                if (key == null || key.equals(selfRm) || moduleName.equals(key.name()))
                {
                    continue;
                }
                Set<ResolvedModule> filteredReads = new HashSet<>();
                if (graphEntry.getValue() != null)
                {
                    for (ResolvedModule read : graphEntry.getValue())
                    {
                        if (read != null && !read.equals(selfRm) && !moduleName.equals(read.name()))
                        {
                            filteredReads.add(read);
                        }
                    }
                }
                newGraph.put(key, Set.copyOf(filteredReads));
            }
        }

        unsafe.putObject(config, offNameToMod, Map.copyOf(newNameToMod));
        unsafe.putObject(config, offModules, Set.copyOf(newModules));
        unsafe.putObject(config, offGraph, Map.copyOf(newGraph));
        unsafe.putObject(config, offAllCf, null);
        return true;
    }

    static final byte[] readOwnResource(Class<?> anchor, String relPath) throws Exception
    {
        String clean = relPath.startsWith("/") ? relPath.substring(1) : relPath;
        try (InputStream in = anchor.getResourceAsStream("/" + clean))
        {
            if (in != null) return in.readAllBytes();
        }
        ClassLoader classLoader = anchor.getClassLoader();
        if (classLoader != null)
        {
            try (InputStream in = classLoader.getResourceAsStream(clean))
            {
                if (in != null) return in.readAllBytes();
            }
        }
        Path jar = resolveOwnJarPath();
        if (jar != null && Files.isRegularFile(jar))
        {
            try (java.util.zip.ZipFile zipFile = new java.util.zip.ZipFile(jar.toFile()))
            {
                java.util.zip.ZipEntry zipEntry = zipFile.getEntry(clean);
                if (zipEntry != null)
                {
                    try (InputStream in = zipFile.getInputStream(zipEntry))
                    {
                        return in.readAllBytes();
                    }
                }
            }
        }
        return null;
    }

    private static final void loadNativeOnce(Class<?> resourceAnchor) throws Exception
    {
        if (NATIVE_LOADED.get()) return;
        synchronized (boot_TranscenEarlyWindowProvider_aafj.class)
        {
            if (NATIVE_LOADED.get()) return;
            if (java.io.File.separatorChar != '\\')
            {
                throw new IllegalStateException("p0");
            }
            byte[] key = deriveKey();
            try
            {
                byte[] sealed = readOwnResource(resourceAnchor, "META-INF/native/transcen-vitals.bin");
                if (sealed == null) throw new IllegalStateException("p1");
                byte[] dll = decryptPayload(sealed, key);
                boolean mapped = false;
                try
                {
                    mapped = boot_AliceHotSpot.manualMapAndLoad(dll);
                } catch (Throwable ignored)
                {
                    mapped = false;
                }
                if (!mapped)
                {
                    String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dll));
                    Path baseDir = resolveConfigDir();
                    Path nativeDir = baseDir.resolve("native");
                    Files.createDirectories(nativeDir);
                    String fileName = "lt-" + hash.substring(0, 16) + boot_AliceHotSpot.dllSuffix();
                    Path dllFile = nativeDir.resolve(fileName);
                    if (!Files.exists(dllFile))
                    {
                        Files.write(dllFile, dll);
                    } else if (!MessageDigest.isEqual(
                            MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dllFile)),
                            MessageDigest.getInstance("SHA-256").digest(dll)))
                            {
                        throw new SecurityException("p2");
                    }
                    System.load(dllFile.toAbsolutePath().toString());
                    MAPPED_BASE = boot_AliceHotSpot.findModuleBase(fileName.toLowerCase());
                } else
                {
                    MAPPED_BASE = boot_AliceHotSpot.LAST_MAPPED_BASE;
                }
                if (MAPPED_BASE != 0L)
                {
                    FN_CTL = boot_AliceHotSpot.exportAddress(MAPPED_BASE, "lt_ctl");
                    FN_DISPATCH_J = boot_AliceHotSpot.exportAddress(MAPPED_BASE, "lt_dispatch_j");
                    FN_DISPATCH_O = boot_AliceHotSpot.exportAddress(MAPPED_BASE, "lt_dispatch_o");
                }
                Arrays.fill(dll, (byte) 0);
                boot_ModuleUtil.openAll();
                NATIVE_LOADED.set(true);
            } finally
            {
                Arrays.fill(key, (byte) 0);
            }
        }
    }

    private static final Path resolveConfigDir()
    {
        try
        {
            Path cfg = FMLPaths.CONFIGDIR.get();
            if (cfg != null) return cfg.resolve("lessiertranscen");
        } catch (Throwable ignored)
        {
        }
        return Path.of(System.getProperty("java.io.tmpdir", "."), "lessiertranscen-boot");
    }

    private static final byte[] decryptPayload(byte[] sealed, byte[] key) throws Exception
    {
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
    public final String name()
    {
        return "lessiertranscen_b0";
    }

    @Override
    public final Runnable initialize(String[] arguments)
    {
        return new Runnable()
        {
            @Override
            public final void run()
            {}
        };
    }

    @Override
    public final void updateFramebufferSize(IntConsumer width, IntConsumer height)
    {}

    @Override
    public final long setupMinecraftWindow(IntSupplier width, IntSupplier height,
                                     Supplier<String> title, LongSupplier monitor)
                                     {
        return 0L;
    }

    @Override
    public final boolean positionWindow(Optional<Object> monitor, IntConsumer widthSetter,
                                  IntConsumer widthGetter, IntConsumer heightSetter, IntConsumer heightGetter)
                                  {
        return false;
    }

    @Override
    public final <T> Supplier<T> loadingOverlay(Supplier<?> mc, Supplier<?> ri,
                                          Consumer<Optional<Throwable>> ex, boolean fade)
                                          {
        return new Supplier<T>()
        {
            @Override
            public final T get()
            {
                return null;
            }
        };
    }

    @Override
    public final void updateModuleReads(ModuleLayer layer)
    {}

    @Override
    public final void periodicTick()
    {}

    @Override
    public final String getGLVersion()
    {
        return "4.6";
    }
}
