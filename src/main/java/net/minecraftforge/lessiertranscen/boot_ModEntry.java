package net.minecraftforge.lessiertranscen;

import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import net.minecraftforge.fml.common.Mod;

@Mod("srparasites")
public final class boot_ModEntry
{
    static final String EARLY_SERVICE_FLAG = "LtUseEarlyService.txt";
    private static final String BINDER_PROP = "lt.nb.0";
    private static final String S0_HANDOFF_PROP = "lt.s0.0";
    private static final String DM_HANDOFF_PROP = "lt.dm.0";
    private static final String S1_HANDOFF_PROP = "lt.s1.0";
    private static final String S2_HANDOFF_PROP = "lt.s2.0";
    private static final String CONTAINER_PATH = "assets/srparasites/textures/gui/srp_banner.png";
    private static final String ENTRY_A = "net/minecraftforge/lessiertranscen/boot_ModEntry.class";
    private static final String ENTRY_B = "net/minecraftforge/lessiertranscen/boot_TranscenEarlyWindowProvider_aafj.class";
    private static final byte[] IEND_LTPK = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x50, 0x4B
    };
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();
    private static volatile boolean EARLY_SERVICE_MODE;
    private static volatile boolean IWP_HANDOFF_OK;
    private static volatile boolean UNLOCKED_READY;
    private static volatile long FN_CTL;
    private static volatile long MAPPED_BASE;
    private static volatile byte[] PENDING_SUPER_KEY;

    static
    {
        bootstrapOnce();
    }

    private static final Object resolveOwnJarPath()
    {
        try
        {
            CodeSource cs = boot_ModEntry.class.getProtectionDomain().getCodeSource();
            if (cs != null && cs.getLocation() != null)
            {
                URI uri = cs.getLocation().toURI();
                String text = uri.toString();
                if (text.startsWith("union:"))
                {
                    String inner = text.substring("union:".length());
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
                    inner = URLDecoder.decode(inner, StandardCharsets.UTF_8);
                    return Path.of(inner).toAbsolutePath().normalize();
                }
                return Path.of(uri).toAbsolutePath().normalize();
            }
        } catch (Throwable ignored)
        {
        }
        return null;
    }

    static final boolean hasEarlyServiceFlag()
    {
        Path jar = (Path) resolveOwnJarPath();
        if (jar == null)
        {
            return false;
        }
        Path parent = jar.getParent();
        return parent != null && Files.isRegularFile(parent.resolve(EARLY_SERVICE_FLAG));
    }

    static final boolean isEarlyServiceMode()
    {
        return EARLY_SERVICE_MODE;
    }

    private static final byte[] readOwnEntry(String rel)
    {
        ClassLoader cl = boot_ModEntry.class.getClassLoader();
        if (cl != null)
        {
            try (InputStream in = cl.getResourceAsStream(rel))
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
                try (ZipFile zf = new ZipFile(jar.toFile()))
                {
                    ZipEntry ze = zf.getEntry(rel);
                    if (ze != null)
                    {
                        try (InputStream in = zf.getInputStream(ze))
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

    private static final Class<?> defineStage0FromBytes(byte[] s0Bytes) throws Throwable
    {
        try
        {
            return MethodHandles.lookup().defineClass(s0Bytes);
        } catch (LinkageError dup)
        {
            return Class.forName("net.minecraftforge.lessiertranscen.boot_Stage0");
        }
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
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(a);
            md.update(b);
            md.update("LT-S0-OUTER-V1".getBytes(StandardCharsets.UTF_8));
            key = md.digest();
            byte[] nonce = Arrays.copyOfRange(png, absOff, absOff + 12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD("LT-S0-CLS".getBytes(StandardCharsets.UTF_8));
            plain = cipher.doFinal(png, absOff + 12, secLen - 12);
            return defineStage0FromBytes(plain);
        } finally
        {
            if (a != null) Arrays.fill(a, (byte) 0);
            if (b != null) Arrays.fill(b, (byte) 0);
            if (key != null) Arrays.fill(key, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    private static final void readBinderState()
    {
        Object existing = System.getProperties().get(BINDER_PROP);
        long[] addrs = null;
        if (existing instanceof Object[])
        {
            Object[] arr = (Object[]) existing;
            if (arr.length >= 1 && arr[0] instanceof long[])
            {
                addrs = (long[]) arr[0];
            }
            if (arr.length >= 4 && arr[3] instanceof byte[])
            {
                PENDING_SUPER_KEY = Arrays.copyOf((byte[]) arr[3], ((byte[]) arr[3]).length);
            } else if (arr.length >= 3 && arr[2] instanceof byte[])
            {
                PENDING_SUPER_KEY = Arrays.copyOf((byte[]) arr[2], ((byte[]) arr[2]).length);
            }
        } else if (existing instanceof long[])
        {
            addrs = (long[]) existing;
        }
        if (addrs != null && addrs.length >= 1 && addrs[0] != 0L)
        {
            FN_CTL = addrs[0];
            if (addrs.length >= 2)
            {
                MAPPED_BASE = addrs[1];
            }
            IWP_HANDOFF_OK = true;
        }
    }

    @SuppressWarnings("unchecked")
    private static final void defineAndWipePropMap(Class<?> s0Cls, String propKey, boolean isDirectMemory, boolean storeAsStage1) throws Throwable
    {
        Object obj = System.getProperties().remove(propKey);
        if (!(obj instanceof Map))
        {
            return;
        }
        Map<String, byte[]> map = (Map<String, byte[]>) obj;
        try
        {
            if (storeAsStage1)
            {
                Map<String, byte[]> copy = new HashMap<>(map.size() * 2);
                for (Map.Entry<String, byte[]> e : map.entrySet())
                {
                    if (e.getKey() != null && e.getValue() != null)
                    {
                        copy.put(e.getKey(), Arrays.copyOf(e.getValue(), e.getValue().length));
                    }
                }
                Class<?> vkCls = Class.forName("net.minecraftforge.lessiertranscen.boot_VaultKey");
                Field fS1 = vkCls.getDeclaredField("STAGE1_CLASS_BYTES");
                fS1.setAccessible(true);
                fS1.set(null, copy);
            }
            Method mDef = s0Cls.getDeclaredMethod(
                    isDirectMemory ? "defineDirectMemoryFromMap" : "defineClassesFromMap",
                    Map.class);
            mDef.setAccessible(true);
            mDef.invoke(null, map);
        } finally
        {
            for (byte[] b : map.values())
            {
                if (b != null) Arrays.fill(b, (byte) 0);
            }
            map.clear();
        }
    }

    static final void bootstrapOnce()
    {
        if (!BOOTSTRAPPED.compareAndSet(false, true))
        {
            return;
        }
        EARLY_SERVICE_MODE = hasEarlyServiceFlag();
        if (EARLY_SERVICE_MODE)
        {
            // When LtUseEarlyService.txt exists, ModMain NEVER decrypts; it only consumes IWP handoff.
            readBinderState();
            if (IWP_HANDOFF_OK)
            {
                try
                {
                    Class<?> s0Cls = null;
                    Object s0Obj = System.getProperties().remove(S0_HANDOFF_PROP);
                    if (s0Obj instanceof byte[])
                    {
                        byte[] s0Raw = (byte[]) s0Obj;
                        try
                        {
                            s0Cls = defineStage0FromBytes(s0Raw);
                        } finally
                        {
                            Arrays.fill(s0Raw, (byte) 0);
                        }
                    } else
                    {
                        s0Cls = Class.forName("net.minecraftforge.lessiertranscen.boot_Stage0");
                    }
                    defineAndWipePropMap(s0Cls, DM_HANDOFF_PROP, true, false);
                    Class<?> dmCls = Class.forName("net.minecraftforge.lessiertranscen.boot_DirectMemory");
                    Method mDmInit = dmCls.getDeclaredMethod("ensureInitialized");
                    mDmInit.setAccessible(true);
                    mDmInit.invoke(null);

                    Class<?> vkCls = Class.forName("net.minecraftforge.lessiertranscen.boot_VaultKey");
                    byte[] pendingKey = PENDING_SUPER_KEY;
                    if (pendingKey != null)
                    {
                        PENDING_SUPER_KEY = null;
                        try
                        {
                            Method mInst = vkCls.getDeclaredMethod("installSuperKey", byte[].class);
                            mInst.setAccessible(true);
                            mInst.invoke(null, (Object) pendingKey);
                        } finally
                        {
                            Arrays.fill(pendingKey, (byte) 0);
                        }
                    }
                    defineAndWipePropMap(s0Cls, S1_HANDOFF_PROP, false, true);
                    Method mMark = vkCls.getDeclaredMethod("markIwpActive");
                    mMark.setAccessible(true);
                    mMark.invoke(null);

                    Class<?> aliceCls = Class.forName("net.minecraftforge.lessiertranscen.boot_AliceHotSpot");
                    if (FN_CTL != 0L)
                    {
                        Field fCtl = aliceCls.getDeclaredField("LAST_CTL_FN");
                        fCtl.setAccessible(true);
                        fCtl.setLong(null, FN_CTL);
                        Method mCfg = aliceCls.getDeclaredMethod("configureNativeThreadOffsets", long.class);
                        mCfg.setAccessible(true);
                        mCfg.invoke(null, Long.valueOf(FN_CTL));
                    }
                    Class<?> boot2Cls = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");
                    Object s2Obj = System.getProperties().remove(S2_HANDOFF_PROP);
                    if (s2Obj instanceof byte[])
                    {
                        byte[] s2Raw = (byte[]) s2Obj;
                        try
                        {
                            Method mLoad = boot2Cls.getDeclaredMethod("loadStage2FromHandoff", byte[].class);
                            mLoad.setAccessible(true);
                            mLoad.invoke(null, (Object) s2Raw);
                        } finally
                        {
                            Arrays.fill(s2Raw, (byte) 0);
                        }
                    }
                    Method mAttach = boot2Cls.getDeclaredMethod("attachFromIwp", Class.class, long.class, long.class);
                    mAttach.setAccessible(true);
                    mAttach.invoke(null, boot_ModEntry.class, Long.valueOf(FN_CTL), Long.valueOf(MAPPED_BASE));
                    Method mRebrand = boot2Cls.getDeclaredMethod("rebrandRuntimeModMetadata");
                    mRebrand.setAccessible(true);
                    mRebrand.invoke(null);
                    UNLOCKED_READY = true;
                } catch (Throwable ignored)
                {
                }
            }
            return;
        }
        try
        {
            // Outer Stage -> unlock boot_Stage0 into memory
            Class<?> s0Cls = unlockStage0FromContainer();

            // Stage 0 -> Pure-Java 5-layer armor unlocks boot_DirectMemory* + boot_VaultKey
            Method mUnlockDm = s0Cls.getDeclaredMethod("ensureDirectMemoryUnlocked", Class.class);
            mUnlockDm.setAccessible(true);
            mUnlockDm.invoke(null, boot_ModEntry.class);

            Class<?> dmCls = Class.forName("net.minecraftforge.lessiertranscen.boot_DirectMemory");
            Method mDmInit = dmCls.getDeclaredMethod("ensureInitialized");
            mDmInit.setAccessible(true);
            mDmInit.invoke(null);

            // Stage 1 -> kBoot unlocks native DLL + Stage-1 classes
            Class<?> vkCls = Class.forName("net.minecraftforge.lessiertranscen.boot_VaultKey");
            Method mS1 = vkCls.getDeclaredMethod("unsealStage1AndDefine", Class.class);
            mS1.setAccessible(true);
            long[] peBuf = (long[]) mS1.invoke(null, boot_ModEntry.class);

            Class<?> logCls = Class.forName("net.minecraftforge.lessiertranscen.boot_TranscenLog");
            Class<?> aliceCls = Class.forName("net.minecraftforge.lessiertranscen.boot_AliceHotSpot");
            Class<?> modUtilCls = Class.forName("net.minecraftforge.lessiertranscen.boot_ModuleUtil");
            Class<?> boot2Cls = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");

            Field fBootThread = logCls.getDeclaredField("modmainBootstrapThread");
            fBootThread.setAccessible(true);
            fBootThread.set(null, Thread.currentThread());
            try
            {
                if (java.io.File.separatorChar != '\\')
                {
                    throw new IllegalStateException("p0");
                }
                try
                {
                    Method mMap = aliceCls.getDeclaredMethod("manualMapAndLoadNative", long.class, int.class);
                    mMap.setAccessible(true);
                    boolean mapped = ((Boolean) mMap.invoke(null, Long.valueOf(peBuf[0]), Integer.valueOf((int) peBuf[1]))).booleanValue();
                    if (!mapped)
                    {
                        throw new IllegalStateException("p2");
                    }
                    Field fBase = aliceCls.getDeclaredField("LAST_MAPPED_BASE");
                    fBase.setAccessible(true);
                    Field fCtl = aliceCls.getDeclaredField("LAST_CTL_FN");
                    fCtl.setAccessible(true);
                    MAPPED_BASE = fBase.getLong(null);
                    FN_CTL = fCtl.getLong(null);
                    if (FN_CTL == 0L && MAPPED_BASE != 0L)
                    {
                        Method mExp = aliceCls.getDeclaredMethod("exportAddress", long.class, String.class);
                        mExp.setAccessible(true);
                        FN_CTL = ((Long) mExp.invoke(null, Long.valueOf(MAPPED_BASE), "lt_ctl")).longValue();
                    }
                    Method mOpen = modUtilCls.getDeclaredMethod("openAll");
                    mOpen.setAccessible(true);
                    mOpen.invoke(null);
                } finally
                {
                    if (peBuf != null && peBuf.length >= 2 && peBuf[0] != 0L)
                    {
                        Method mZero = dmCls.getDeclaredMethod("directSetMemory", long.class, long.class, byte.class);
                        mZero.setAccessible(true);
                        mZero.invoke(null, Long.valueOf(peBuf[0]), Long.valueOf(peBuf[1]), Byte.valueOf((byte) 0));
                        Method mFree = dmCls.getDeclaredMethod("directFreeMemory", long.class);
                        mFree.setAccessible(true);
                        mFree.invoke(null, Long.valueOf(peBuf[0]));
                    }
                }
                if (FN_CTL != 0L)
                {
                    Field fCtl = aliceCls.getDeclaredField("LAST_CTL_FN");
                    fCtl.setAccessible(true);
                    fCtl.setLong(null, FN_CTL);
                    Method mCfg = aliceCls.getDeclaredMethod("configureNativeThreadOffsets", long.class);
                    mCfg.setAccessible(true);
                    mCfg.invoke(null, Long.valueOf(FN_CTL));
                    // Stage 2: SuperLockKey + unified archive + JVMTI CFLH + metadata restore
                    Method mRun = boot2Cls.getDeclaredMethod("run", Class.class, long.class, long.class);
                    mRun.setAccessible(true);
                    mRun.invoke(null, boot_ModEntry.class, Long.valueOf(FN_CTL), Long.valueOf(MAPPED_BASE));
                    Method mRebrand = boot2Cls.getDeclaredMethod("rebrandRuntimeModMetadata");
                    mRebrand.setAccessible(true);
                    mRebrand.invoke(null);
                    UNLOCKED_READY = true;
                }
            } finally
            {
                fBootThread.set(null, null);
            }
        } catch (Throwable ignored)
        {
        }
    }

    public boot_ModEntry()
    {
        if (!UNLOCKED_READY)
        {
            return;
        }
        try
        {
            Class<?> boot2Cls = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");
            Method mRebrand = boot2Cls.getDeclaredMethod("rebrandRuntimeModMetadata");
            mRebrand.setAccessible(true);
            mRebrand.invoke(null);
        } catch (Throwable ignored)
        {
        }
        try
        {
            Class<?> modCls = Class.forName("net.minecraftforge.lessiertranscen.TranscenMod");
            modCls.getDeclaredConstructor().newInstance();
        } catch (Throwable t)
        {
            throw new RuntimeException(t);
        }
    }
}
