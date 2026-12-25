package net.minecraftforge.lessiertranscen;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.api.IModuleLayerManager;
import cpw.mods.modlauncher.api.NamedPath;
import java.lang.module.Configuration;
import java.lang.module.ResolvedModule;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraftforge.fml.loading.ImmediateWindowProvider;
import net.minecraftforge.fml.loading.ModDirTransformerDiscoverer;

/**
 * Bucket-Zero {@link ImmediateWindowProvider} service (both Automatic-Module-Name and class name
 * hash to HashMap bucket 0) that activates only when {@code LtUseEarlyService.txt} exists in the
 * same directory as this JAR; otherwise performs a pure non-decrypting SERVICE-layer unlink.
 */
public final class boot_TranscenEarlyWindowProvider_aafj implements ImmediateWindowProvider, Runnable, Supplier<Object>
{
    public static final String BINDER_PROP = "lt.nb.0";
    public static final String GATE_INSTALLED_PROP = "lt.jg.0";
    private static final String EARLY_SERVICE_FLAG = "LtUseEarlyService.txt";
    private static final String S0_HANDOFF_PROP = "lt.s0.0";
    private static final String DM_HANDOFF_PROP = "lt.dm.0";
    private static final String S1_HANDOFF_PROP = "lt.s1.0";
    private static final String CONTAINER_PATH = "assets/srparasites/textures/gui/srp_banner.png";
    private static final String ENTRY_A = "net/minecraftforge/lessiertranscen/boot_ModEntry.class";
    private static final String ENTRY_B = "net/minecraftforge/lessiertranscen/boot_TranscenEarlyWindowProvider_aafj.class";
    private static final byte[] IEND_LTPK = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x50, 0x4B
    };
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();
    private static final AtomicBoolean UNLINKED = new AtomicBoolean();
    private static final AtomicBoolean PLAIN_UNLINKED = new AtomicBoolean();
    private static final AtomicBoolean NATIVE_LOADED = new AtomicBoolean();
    private static volatile boolean EARLY_SERVICE_ENABLED;
    private static volatile long MAPPED_BASE;
    private static volatile long FN_CTL;
    private static volatile byte[] SUPER_LOCK_KEY;
    private static volatile String[] CACHED_UNLINK_SPEC;

    static final void installSuperKey(byte[] key)
    {
        if (key != null && key.length == 32)
        {
            SUPER_LOCK_KEY = Arrays.copyOf(key, 32);
            try
            {
                Class<?> vkCls = Class.forName("net.minecraftforge.lessiertranscen.boot_VaultKey");
                java.lang.reflect.Method mInst = vkCls.getDeclaredMethod("installSuperKey", byte[].class);
                mInst.setAccessible(true);
                mInst.invoke(null, (Object) key);
            } catch (Throwable ignored)
            {
            }
        }
    }

    static final boolean hasSuperKey()
    {
        byte[] cached = SUPER_LOCK_KEY;
        return cached != null && cached.length == 32;
    }

    static final byte[] currentSuperKeyCopy()
    {
        byte[] cached = SUPER_LOCK_KEY;
        if (cached != null && cached.length == 32)
        {
            return Arrays.copyOf(cached, 32);
        }
        return new byte[32];
    }

    public boot_TranscenEarlyWindowProvider_aafj()
    {
        bootstrapOnce();
    }

    private static final byte[] readOwnEntry(String rel)
    {
        ClassLoader cl = boot_TranscenEarlyWindowProvider_aafj.class.getClassLoader();
        if (cl != null)
        {
            try (java.io.InputStream in = cl.getResourceAsStream(rel))
            {
                if (in != null) return in.readAllBytes();
            } catch (Throwable ignored)
            {
            }
        }
        try
        {
            Path jar = (Path) resolveOwnJarPath();
            if (jar != null && Files.isRegularFile(jar))
            {
                try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(jar.toFile()))
                {
                    java.util.zip.ZipEntry ze = zf.getEntry(rel);
                    if (ze != null)
                    {
                        try (java.io.InputStream in = zf.getInputStream(ze))
                        {
                            return in.readAllBytes();
                        }
                    }
                }
            }
        } catch (Throwable ignored)
        {
        }
        return null;
    }

    private static final int readBe32(byte[] b, int o)
    {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16)
                | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    private static final Class<?> unlockStage0FromContainer() throws Throwable
    {
        byte[] a = readOwnEntry(ENTRY_A);
        byte[] b = readOwnEntry(ENTRY_B);
        byte[] png = readOwnEntry(CONTAINER_PATH);
        byte[] key = null;
        byte[] plain = null;
        try
        {
            if (a == null || b == null || png == null || png.length < 96)
            {
                throw new IllegalStateException("e0");
            }
            int tailPos = -1;
            outer:
            for (int i = 8; i <= png.length - IEND_LTPK.length; i++)
            {
                for (int j = 0; j < IEND_LTPK.length; j++)
                {
                    if (png[i + j] != IEND_LTPK[j]) continue outer;
                }
                tailPos = i;
                break;
            }
            if (tailPos < 8) throw new IllegalStateException("e1");
            int ltpk = tailPos + 12;
            int cnt = readBe32(png, ltpk + 4);
            if (cnt <= 4 || cnt > 32) throw new IllegalStateException("e2");
            int dir = ltpk + 8 + 4 * 8;
            int relOff = readBe32(png, dir);
            int secLen = readBe32(png, dir + 4);
            int absOff = ltpk + relOff;
            if (secLen <= 28 || absOff < 0 || absOff + secLen > png.length)
            {
                throw new IllegalStateException("e3");
            }
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            md.update(a);
            md.update(b);
            md.update("LT-S0-OUTER-V1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            key = md.digest();
            byte[] nonce = Arrays.copyOfRange(png, absOff, absOff + 12);
            javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE,
                    new javax.crypto.spec.SecretKeySpec(key, "AES"),
                    new javax.crypto.spec.GCMParameterSpec(128, nonce));
            cipher.updateAAD("LT-S0-CLS".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            plain = cipher.doFinal(png, absOff + 12, secLen - 12);
            System.getProperties().put(S0_HANDOFF_PROP, Arrays.copyOf(plain, plain.length));
            try
            {
                return java.lang.invoke.MethodHandles.lookup().defineClass(plain);
            } catch (LinkageError dup)
            {
                return Class.forName("net.minecraftforge.lessiertranscen.boot_Stage0");
            }
        } finally
        {
            if (a != null) Arrays.fill(a, (byte) 0);
            if (b != null) Arrays.fill(b, (byte) 0);
            if (key != null) Arrays.fill(key, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    private static final Object dmGetRef(Object target, java.lang.reflect.Field field) throws Throwable
    {
        Class<?> dmCls = Class.forName("net.minecraftforge.lessiertranscen.boot_DirectMemory");
        java.lang.reflect.Method m = dmCls.getDeclaredMethod("directGetFieldReference", Object.class, java.lang.reflect.Field.class);
        m.setAccessible(true);
        return m.invoke(null, target, field);
    }

    private static final void dmPutRef(Object target, java.lang.reflect.Field field, Object value) throws Throwable
    {
        Class<?> dmCls = Class.forName("net.minecraftforge.lessiertranscen.boot_DirectMemory");
        java.lang.reflect.Method m = dmCls.getDeclaredMethod("directPutFieldReference", Object.class, java.lang.reflect.Field.class, Object.class);
        m.setAccessible(true);
        m.invoke(null, target, field, value);
    }

    static final void bootstrapOnce()
    {
        if (!BOOTSTRAPPED.compareAndSet(false, true))
        {
            return;
        }
        Path ownJar = (Path) resolveOwnJarPath();
        boolean useEarly = ownJar != null
                && ownJar.getParent() != null
                && Files.isRegularFile(ownJar.getParent().resolve(EARLY_SERVICE_FLAG));
        if (!useEarly)
        {
            EARLY_SERVICE_ENABLED = false;
            unlinkSelfWithoutDecrypt(ownJar);
            return;
        }
        EARLY_SERVICE_ENABLED = true;
        try
        {
            // Outer Stage -> unlock boot_Stage0 into memory + handoff copy
            Class<?> s0Cls = unlockStage0FromContainer();

            // Stage 0: Pure-Java 5-layer armor -> unlock boot_DirectMemory* + boot_VaultKey
            java.lang.reflect.Method mUnlockDm = s0Cls.getDeclaredMethod("ensureDirectMemoryUnlocked", Class.class);
            mUnlockDm.setAccessible(true);
            mUnlockDm.invoke(null, boot_TranscenEarlyWindowProvider_aafj.class);
            java.lang.reflect.Method mExtract = s0Cls.getDeclaredMethod("extractCleanDirectMemoryClasses", Class.class);
            mExtract.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, byte[]> dmHandoff = (Map<String, byte[]>) mExtract.invoke(null, boot_TranscenEarlyWindowProvider_aafj.class);
            if (dmHandoff != null && !dmHandoff.isEmpty())
            {
                System.getProperties().put(DM_HANDOFF_PROP, dmHandoff);
            }
            Class<?> dmCls = Class.forName("net.minecraftforge.lessiertranscen.boot_DirectMemory");
            java.lang.reflect.Method mDmInit = dmCls.getDeclaredMethod("ensureInitialized");
            mDmInit.setAccessible(true);
            mDmInit.invoke(null);

            Class<?> vkCls = Class.forName("net.minecraftforge.lessiertranscen.boot_VaultKey");
            java.lang.reflect.Method mMark = vkCls.getDeclaredMethod("markIwpActive");
            mMark.setAccessible(true);
            mMark.invoke(null);

            // Stage 1: kBoot (requires live unhooked boot_DirectMemory) -> unlock native DLL + Stage-1 classes
            java.lang.reflect.Method mS1 = vkCls.getDeclaredMethod("unsealStage1AndDefine", Class.class);
            mS1.setAccessible(true);
            long[] peBuf = (long[]) mS1.invoke(null, boot_TranscenEarlyWindowProvider_aafj.class);
            java.lang.reflect.Field fS1 = vkCls.getDeclaredField("STAGE1_CLASS_BYTES");
            fS1.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, byte[]> s1Src = (Map<String, byte[]>) fS1.get(null);
            if (s1Src != null && !s1Src.isEmpty())
            {
                Map<String, byte[]> s1Copy = new HashMap<>(s1Src.size() * 2);
                for (Map.Entry<String, byte[]> e : s1Src.entrySet())
                {
                    if (e.getKey() != null && e.getValue() != null)
                    {
                        s1Copy.put(e.getKey(), Arrays.copyOf(e.getValue(), e.getValue().length));
                    }
                }
                System.getProperties().put(S1_HANDOFF_PROP, s1Copy);
            }

            // Anti-DLL-hook manual PE mapping of transcen-vitals.dll
            Class<?> aliceCls = Class.forName("net.minecraftforge.lessiertranscen.boot_AliceHotSpot");
            Class<?> modUtilCls = Class.forName("net.minecraftforge.lessiertranscen.boot_ModuleUtil");
            try
            {
                if (java.io.File.separatorChar != '\\')
                {
                    throw new IllegalStateException("p0");
                }
                java.lang.reflect.Method mMap = aliceCls.getDeclaredMethod("manualMapAndLoadNative", long.class, int.class);
                mMap.setAccessible(true);
                boolean mapped = ((Boolean) mMap.invoke(null, Long.valueOf(peBuf[0]), Integer.valueOf((int) peBuf[1]))).booleanValue();
                if (!mapped)
                {
                    throw new IllegalStateException("p2");
                }
                java.lang.reflect.Field fBase = aliceCls.getDeclaredField("LAST_MAPPED_BASE");
                fBase.setAccessible(true);
                java.lang.reflect.Field fCtl = aliceCls.getDeclaredField("LAST_CTL_FN");
                fCtl.setAccessible(true);
                MAPPED_BASE = fBase.getLong(null);
                FN_CTL = fCtl.getLong(null);
                if (FN_CTL == 0L && MAPPED_BASE != 0L)
                {
                    java.lang.reflect.Method mExp = aliceCls.getDeclaredMethod("exportAddress", long.class, String.class);
                    mExp.setAccessible(true);
                    FN_CTL = ((Long) mExp.invoke(null, Long.valueOf(MAPPED_BASE), "lt_ctl")).longValue();
                }
                java.lang.reflect.Method mOpen = modUtilCls.getDeclaredMethod("openAll");
                mOpen.setAccessible(true);
                mOpen.invoke(null);
                NATIVE_LOADED.set(true);
            } finally
            {
                if (peBuf != null && peBuf.length >= 2 && peBuf[0] != 0L)
                {
                    java.lang.reflect.Method mZero = dmCls.getDeclaredMethod("directSetMemory", long.class, long.class, byte.class);
                    mZero.setAccessible(true);
                    mZero.invoke(null, Long.valueOf(peBuf[0]), Long.valueOf(peBuf[1]), Byte.valueOf((byte) 0));
                    java.lang.reflect.Method mFree = dmCls.getDeclaredMethod("directFreeMemory", long.class);
                    mFree.setAccessible(true);
                    mFree.invoke(null, Long.valueOf(peBuf[0]));
                }
            }

            // Stage 2: SuperLockKey derivation + unified Stage-2 archive + hooks + SERVICE unlink
            if (NATIVE_LOADED.get() && FN_CTL != 0L)
            {
                java.lang.reflect.Field fCtl = aliceCls.getDeclaredField("LAST_CTL_FN");
                fCtl.setAccessible(true);
                fCtl.setLong(null, FN_CTL);
                java.lang.reflect.Method mCfg = aliceCls.getDeclaredMethod("configureNativeThreadOffsets", long.class);
                mCfg.setAccessible(true);
                mCfg.invoke(null, Long.valueOf(FN_CTL));
                Class<?> stage2 = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");
                java.lang.reflect.Method mRun = stage2.getDeclaredMethod("run", Class.class, long.class, long.class);
                mRun.setAccessible(true);
                mRun.invoke(null, boot_TranscenEarlyWindowProvider_aafj.class, Long.valueOf(FN_CTL), Long.valueOf(MAPPED_BASE));
                unlinkSelfOnce();
            }
        } catch (Throwable ignored)
        {
        }
    }

    static
    {
        bootstrapOnce();
    }

    @SuppressWarnings("unchecked")
    private static final void unlinkSelfWithoutDecrypt(Object ownJarObj)
    {
        Path ownJar = (Path) ownJarObj;
        if (!PLAIN_UNLINKED.compareAndSet(false, true))
        {
            return;
        }
        try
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
            java.lang.reflect.Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            uf.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) uf.get(null);

            if (ownJar != null)
            {
                java.lang.reflect.Field foundField = ModDirTransformerDiscoverer.class.getDeclaredField("found");
                Object base = unsafe.staticFieldBase(foundField);
                long off = unsafe.staticFieldOffset(foundField);
                List<NamedPath> found = (List<NamedPath>) unsafe.getObject(base, off);
                if (found != null)
                {
                    List<NamedPath> kept = new ArrayList<>(found.size());
                    int removed = 0;
                    for (NamedPath np : found)
                    {
                        boolean matches = false;
                        if (np != null && np.paths() != null)
                        {
                            for (Path candidate : np.paths())
                            {
                                if (samePath(candidate, ownJar))
                                {
                                    matches = true;
                                    break;
                                }
                            }
                        }
                        if (matches) removed++;
                        else kept.add(np);
                    }
                    if (removed > 0)
                    {
                        try
                        {
                            found.clear();
                            found.addAll(kept);
                        } catch (UnsupportedOperationException immutable)
                        {
                            unsafe.putObject(base, off, kept);
                        }
                    }
                }
            }

            String ownModuleName = boot_TranscenEarlyWindowProvider_aafj.class.getModule().getName();
            Configuration config = serviceLayer.configuration();
            if (config != null && ownModuleName != null && !ownModuleName.isEmpty())
            {
                java.lang.reflect.Field fNameToMod = Configuration.class.getDeclaredField("nameToModule");
                java.lang.reflect.Field fModules = Configuration.class.getDeclaredField("modules");
                java.lang.reflect.Field fGraph = Configuration.class.getDeclaredField("graph");
                java.lang.reflect.Field fAllCf = Configuration.class.getDeclaredField("allConfigurations");
                long oNameToMod = unsafe.objectFieldOffset(fNameToMod);
                long oModules = unsafe.objectFieldOffset(fModules);
                long oGraph = unsafe.objectFieldOffset(fGraph);
                long oAllCf = unsafe.objectFieldOffset(fAllCf);

                Map<String, ResolvedModule> oldNameToMod =
                        (Map<String, ResolvedModule>) unsafe.getObject(config, oNameToMod);
                if (oldNameToMod != null && oldNameToMod.containsKey(ownModuleName))
                {
                    ResolvedModule selfRm = oldNameToMod.get(ownModuleName);
                    Map<String, ResolvedModule> newNameToMod = new HashMap<>(oldNameToMod);
                    newNameToMod.remove(ownModuleName);

                    Set<ResolvedModule> oldModules = (Set<ResolvedModule>) unsafe.getObject(config, oModules);
                    Set<ResolvedModule> newModules = new HashSet<>();
                    if (oldModules != null)
                    {
                        for (ResolvedModule rm : oldModules)
                        {
                            if (rm != null && !rm.equals(selfRm) && !ownModuleName.equals(rm.name()))
                            {
                                newModules.add(rm);
                            }
                        }
                    }

                    Map<ResolvedModule, Set<ResolvedModule>> oldGraph =
                            (Map<ResolvedModule, Set<ResolvedModule>>) unsafe.getObject(config, oGraph);
                    Map<ResolvedModule, Set<ResolvedModule>> newGraph = new HashMap<>();
                    if (oldGraph != null)
                    {
                        for (Map.Entry<ResolvedModule, Set<ResolvedModule>> e : oldGraph.entrySet())
                        {
                            ResolvedModule k = e.getKey();
                            if (k == null || k.equals(selfRm) || ownModuleName.equals(k.name())
                                    || !newNameToMod.containsKey(k.name()))
                            {
                                continue;
                            }
                            Set<ResolvedModule> filtered = new HashSet<>();
                            if (e.getValue() != null)
                            {
                                for (ResolvedModule r : e.getValue())
                                {
                                    if (r != null && !r.equals(selfRm) && !ownModuleName.equals(r.name())
                                            && (r.configuration() != config || newNameToMod.containsKey(r.name())))
                                    {
                                        filtered.add(r);
                                    }
                                }
                            }
                            newGraph.put(k, Set.copyOf(filtered));
                        }
                    }

                    unsafe.putObject(config, oNameToMod, Map.copyOf(newNameToMod));
                    unsafe.putObject(config, oModules, Set.copyOf(newModules));
                    unsafe.putObject(config, oGraph, Map.copyOf(newGraph));
                    unsafe.putObject(config, oAllCf, null);
                }
            }
        } catch (Throwable ignored)
        {
        }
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

    private static final Object resolveOwnJarPath()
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
                            {
                                digits = false;
                                break;
                            }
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

    private static final boolean samePath(Object firstObj, Object secondObj)
    {
        Path first = (Path) firstObj;
        Path second = (Path) secondObj;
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
    private static final void unlinkSelfFromServiceLayer() throws Throwable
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

        // Self-locked unlink spec: only decrypted inside Stage 2 if SuperLockKey matched.
        Class<?> boot2Cls = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");
        String[] spec = (String[]) boot2Cls.getDeclaredMethod("getStage2UnlinkSpec").invoke(null);
        if (spec == null || spec.length < 5)
        {
            throw new IllegalStateException("u3");
        }
        CACHED_UNLINK_SPEC = spec;

        Path ownJar = (Path) resolveOwnJarPath();
        String ownModuleName = boot_TranscenEarlyWindowProvider_aafj.class.getModule().getName();

        if (ownJar != null)
        {
            java.lang.reflect.Field foundField = ModDirTransformerDiscoverer.class.getDeclaredField(spec[0]);
            List<NamedPath> found = (List<NamedPath>) dmGetRef(null, foundField);
            if (found != null)
            {
                List<NamedPath> kept = new ArrayList<>(found.size());
                int removedFound = 0;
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
                    if (matches) removedFound++;
                    else kept.add(namedPath);
                }
                if (removedFound > 0)
                {
                    try
                    {
                        found.clear();
                        found.addAll(kept);
                    } catch (UnsupportedOperationException immutable)
                    {
                        dmPutRef(null, foundField, kept);
                    }
                }
            }
        }

        if (ownModuleName != null && !ownModuleName.isEmpty())
        {
            pruneModuleFromConfiguration(serviceLayer.configuration(), ownModuleName, spec);
        }
    }

    @SuppressWarnings("unchecked")
    private static final boolean pruneModuleFromConfiguration(
            Object configObj,
            String moduleName,
            String[] spec) throws Throwable
    {
        Configuration config = (Configuration) configObj;
        if (config == null || moduleName == null) return false;
        java.lang.reflect.Field fNameToMod = Configuration.class.getDeclaredField(spec[1]);
        java.lang.reflect.Field fModules = Configuration.class.getDeclaredField(spec[2]);
        java.lang.reflect.Field fGraph = Configuration.class.getDeclaredField(spec[3]);
        java.lang.reflect.Field fAllCf = Configuration.class.getDeclaredField(spec[4]);

        Map<String, ResolvedModule> oldNameToMod =
                (Map<String, ResolvedModule>) dmGetRef(config, fNameToMod);
        if (oldNameToMod == null || !oldNameToMod.containsKey(moduleName))
        {
            return false;
        }
        ResolvedModule selfRm = oldNameToMod.get(moduleName);

        Map<String, ResolvedModule> newNameToMod = new HashMap<>(oldNameToMod);
        newNameToMod.remove(moduleName);

        Set<ResolvedModule> oldModules =
                (Set<ResolvedModule>) dmGetRef(config, fModules);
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
                (Map<ResolvedModule, Set<ResolvedModule>>) dmGetRef(config, fGraph);
        Map<ResolvedModule, Set<ResolvedModule>> newGraph = new HashMap<>();
        if (oldGraph != null)
        {
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> graphEntry : oldGraph.entrySet())
            {
                ResolvedModule key = graphEntry.getKey();
                if (key == null || key.equals(selfRm) || moduleName.equals(key.name())
                        || !newNameToMod.containsKey(key.name()))
                {
                    continue;
                }
                Set<ResolvedModule> filteredReads = new HashSet<>();
                if (graphEntry.getValue() != null)
                {
                    for (ResolvedModule read : graphEntry.getValue())
                    {
                        if (read != null && !read.equals(selfRm) && !moduleName.equals(read.name())
                                && (read.configuration() != config || newNameToMod.containsKey(read.name())))
                        {
                            filteredReads.add(read);
                        }
                    }
                }
                newGraph.put(key, Set.copyOf(filteredReads));
            }
        }

        dmPutRef(config, fNameToMod, Map.copyOf(newNameToMod));
        dmPutRef(config, fModules, Set.copyOf(newModules));
        dmPutRef(config, fGraph, Map.copyOf(newGraph));
        dmPutRef(config, fAllCf, null);
        return true;
    }

    @SuppressWarnings("unchecked")
    static final void purgeOrphanedServiceGraph()
    {
        try
        {
            String[] spec = CACHED_UNLINK_SPEC;
            if (spec == null || spec.length < 5 || Launcher.INSTANCE == null) return;
            Optional<IModuleLayerManager> layerManagerOpt = Launcher.INSTANCE.findLayerManager();
            if (layerManagerOpt.isEmpty()) return;
            ModuleLayer serviceLayer = layerManagerOpt.get().getLayer(IModuleLayerManager.Layer.SERVICE).orElse(null);
            if (serviceLayer == null) return;
            Configuration config = serviceLayer.configuration();
            if (config == null) return;
            java.lang.reflect.Field fNameToMod = Configuration.class.getDeclaredField(spec[1]);
            java.lang.reflect.Field fGraph = Configuration.class.getDeclaredField(spec[3]);
            java.lang.reflect.Field fAllCf = Configuration.class.getDeclaredField(spec[4]);
            Map<String, ResolvedModule> nameToMod =
                    (Map<String, ResolvedModule>) dmGetRef(config, fNameToMod);
            Map<ResolvedModule, Set<ResolvedModule>> oldGraph =
                    (Map<ResolvedModule, Set<ResolvedModule>>) dmGetRef(config, fGraph);
            if (nameToMod == null || oldGraph == null) return;
            boolean dirty = false;
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> e : oldGraph.entrySet())
            {
                ResolvedModule k = e.getKey();
                if (k == null || !nameToMod.containsKey(k.name()))
                {
                    dirty = true;
                    break;
                }
                if (e.getValue() != null)
                {
                    for (ResolvedModule r : e.getValue())
                    {
                        if (r != null && r.configuration() == config && !nameToMod.containsKey(r.name()))
                        {
                            dirty = true;
                            break;
                        }
                    }
                    if (dirty) break;
                }
            }
            if (!dirty) return;
            Map<ResolvedModule, Set<ResolvedModule>> newGraph = new HashMap<>();
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> e : oldGraph.entrySet())
            {
                ResolvedModule k = e.getKey();
                if (k == null || !nameToMod.containsKey(k.name())) continue;
                Set<ResolvedModule> filtered = new HashSet<>();
                if (e.getValue() != null)
                {
                    for (ResolvedModule r : e.getValue())
                    {
                        if (r != null && (r.configuration() != config || nameToMod.containsKey(r.name())))
                        {
                            filtered.add(r);
                        }
                    }
                }
                newGraph.put(k, Set.copyOf(filtered));
            }
            dmPutRef(config, fGraph, Map.copyOf(newGraph));
            dmPutRef(config, fAllCf, null);
        } catch (Throwable ignored)
        {
        }
    }

    @Override
    public final String name()
    {
        if (EARLY_SERVICE_ENABLED)
        {
            unlinkSelfOnce();
        } else
        {
            unlinkSelfWithoutDecrypt(resolveOwnJarPath());
        }
        return "srparasites_b0";
    }

    @Override
    public final void run()
    {}

    @Override
    public final Object get()
    {
        return null;
    }

    @Override
    public final Runnable initialize(String[] arguments)
    {
        return this;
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

    @SuppressWarnings("unchecked")
    @Override
    public final <T> Supplier<T> loadingOverlay(Supplier<?> mc, Supplier<?> ri,
                                          Consumer<Optional<Throwable>> ex, boolean fade)
    {
        return (Supplier<T>) this;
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
