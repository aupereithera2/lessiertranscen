package net.minecraftforge.lessiertranscen;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pure-JDK bootstrap key, lookup, and sealed-resource helper with zero Forge SPI
 * or Minecraft imports so it works identically in both SERVICE and GAME layers.
 */
final class boot_VaultKey
{
    static final String BINDER_PROP = "lt.nb.0";
    static final String GATE_INSTALLED_PROP = "lt.jg.0";
    static final String ATLAS_PREFIX = "assets/lessiertranscen/textures/atlas/";
    static final String NATIVE_PNG_PATH = ATLAS_PREFIX + "vitals_layer.png";
    static final String VAULT_PNG_PATH = ATLAS_PREFIX + "pack_vault.png";

    private static final byte[] PNG_IEND_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x50, 0x4E
    };
    private static final byte[] LOCK_SALT =
            "LT-SELF-LOCK-V1-PNG-AES256-GCM!!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final byte[] INNER_VAULT_SALT =
            "LT-RES-VAULT-INNER-L1-AES256GCM!".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private static volatile java.lang.invoke.MethodHandles.Lookup CACHED_TRUSTED_LOOKUP;
    private static volatile Object CACHED_INTERNAL_UNSAFE;
    private static volatile byte[] SUPER_LOCK_KEY;
    private static volatile boolean IWP_ACTIVE;

    private final long lockSlot = 0x1122334455667788L;
    private final int lockCount = 0x55AA33CC;

    private boot_VaultKey()
    {}

    static final void markIwpActive()
    {
        IWP_ACTIVE = true;
    }

    static final boolean isIwpActive()
    {
        return IWP_ACTIVE;
    }

    static final java.lang.invoke.MethodHandles.Lookup bootstrapTrustedLookup()
    {
        java.lang.invoke.MethodHandles.Lookup lk = CACHED_TRUSTED_LOOKUP;
        if (lk != null) return lk;
        try
        {
            java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup> ctor =
                    java.lang.invoke.MethodHandles.Lookup.class.getDeclaredConstructor(
                            Class.class, Class.class, int.class);
            @SuppressWarnings("unchecked")
            java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup> serCtor =
                    (java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup>)
                            sun.reflect.ReflectionFactory.getReflectionFactory()
                                    .newConstructorForSerialization(
                                            java.lang.invoke.MethodHandles.Lookup.class, ctor);
            Object got = serCtor.newInstance(Object.class, null, Integer.valueOf(-1));
            if (got instanceof java.lang.invoke.MethodHandles.Lookup)
            {
                lk = (java.lang.invoke.MethodHandles.Lookup) got;
                CACHED_TRUSTED_LOOKUP = lk;
                try
                {
                    Module javaBase = Object.class.getModule();
                    java.lang.invoke.MethodHandle implAll = lk.findVirtual(
                            Module.class, "implAddExports",
                            java.lang.invoke.MethodType.methodType(void.class, String.class));
                    java.lang.invoke.MethodHandle implUnnamed = lk.findVirtual(
                            Module.class, "implAddExportsToAllUnnamed",
                            java.lang.invoke.MethodType.methodType(void.class, String.class));
                    implAll.invokeExact(javaBase, "jdk.internal.misc");
                    implUnnamed.invokeExact(javaBase, "jdk.internal.misc");
                } catch (Throwable ignored)
                {
                    net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_VaultKey.java:export", ignored);
                }
                return lk;
            }
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_VaultKey.java:lookup", ignored);
        }
        return java.lang.invoke.MethodHandles.lookup();
    }

    static final Object bootstrapInternalUnsafe()
    {
        Object iu = CACHED_INTERNAL_UNSAFE;
        if (iu != null) return iu;
        try
        {
            java.lang.invoke.MethodHandles.Lookup lk = bootstrapTrustedLookup();
            Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
            iu = lk.findStatic(iuCls, "getUnsafe",
                    java.lang.invoke.MethodType.methodType(iuCls)).invoke();
            if (iu != null)
            {
                CACHED_INTERNAL_UNSAFE = iu;
                return iu;
            }
        } catch (Throwable failure)
        {
            throw new IllegalStateException(failure);
        }
        throw new IllegalStateException("iu0");
    }

    private static final void putBeInt(MessageDigest md, int value)
    {
        byte[] tmp = new byte[4];
        tmp[0] = (byte) ((value >>> 24) & 0xFF);
        tmp[1] = (byte) ((value >>> 16) & 0xFF);
        tmp[2] = (byte) ((value >>> 8) & 0xFF);
        tmp[3] = (byte) (value & 0xFF);
        md.update(tmp);
    }

    private static final void putBeLong(MessageDigest md, long value)
    {
        byte[] tmp = new byte[8];
        tmp[0] = (byte) ((value >>> 56) & 0xFFL);
        tmp[1] = (byte) ((value >>> 48) & 0xFFL);
        tmp[2] = (byte) ((value >>> 40) & 0xFFL);
        tmp[3] = (byte) ((value >>> 32) & 0xFFL);
        tmp[4] = (byte) ((value >>> 24) & 0xFFL);
        tmp[5] = (byte) ((value >>> 16) & 0xFFL);
        tmp[6] = (byte) ((value >>> 8) & 0xFFL);
        tmp[7] = (byte) (value & 0xFFL);
        md.update(tmp);
    }

    static final byte[] deriveSelfLockKey() throws Throwable
    {
        java.lang.invoke.MethodHandles.Lookup lk = bootstrapTrustedLookup();
        Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
        Object iu = lk.findStatic(iuCls, "getUnsafe",
                java.lang.invoke.MethodType.methodType(iuCls)).invoke();

        java.lang.invoke.MethodHandle hAddrSize = lk.findVirtual(iuCls, "addressSize",
                java.lang.invoke.MethodType.methodType(int.class));
        java.lang.invoke.MethodHandle hArrayBase = lk.findVirtual(iuCls, "arrayBaseOffset",
                java.lang.invoke.MethodType.methodType(int.class, Class.class));
        java.lang.invoke.MethodHandle hArrayScale = lk.findVirtual(iuCls, "arrayIndexScale",
                java.lang.invoke.MethodType.methodType(int.class, Class.class));
        java.lang.invoke.MethodHandle hAllocMem = lk.findVirtual(iuCls, "allocateMemory",
                java.lang.invoke.MethodType.methodType(long.class, long.class));
        java.lang.invoke.MethodHandle hFreeMem = lk.findVirtual(iuCls, "freeMemory",
                java.lang.invoke.MethodType.methodType(void.class, long.class));
        java.lang.invoke.MethodHandle hCopyMem = lk.findVirtual(iuCls, "copyMemory",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hPutLong = lk.findVirtual(iuCls, "putLong",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hGetLong = lk.findVirtual(iuCls, "getLong",
                java.lang.invoke.MethodType.methodType(long.class, Object.class, long.class));
        java.lang.invoke.MethodHandle hAllocInst = lk.findVirtual(iuCls, "allocateInstance",
                java.lang.invoke.MethodType.methodType(Object.class, Class.class));
        java.lang.invoke.MethodHandle hFieldOff = lk.findVirtual(iuCls, "objectFieldOffset",
                java.lang.invoke.MethodType.methodType(long.class, Class.class, String.class));
        java.lang.invoke.MethodHandle hCasLong = lk.findVirtual(iuCls, "compareAndSetLong",
                java.lang.invoke.MethodType.methodType(boolean.class, Object.class, long.class, long.class, long.class));
        java.lang.invoke.MethodHandle hGetLongVol = lk.findVirtual(iuCls, "getLongVolatile",
                java.lang.invoke.MethodType.methodType(long.class, Object.class, long.class));
        java.lang.invoke.MethodHandle hPutInt = lk.findVirtual(iuCls, "putInt",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, int.class));
        java.lang.invoke.MethodHandle hGetAddInt = lk.findVirtual(iuCls, "getAndAddInt",
                java.lang.invoke.MethodType.methodType(int.class, Object.class, long.class, int.class));
        java.lang.invoke.MethodHandle hGetIntVol = lk.findVirtual(iuCls, "getIntVolatile",
                java.lang.invoke.MethodType.methodType(int.class, Object.class, long.class));

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(iu.getClass().getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        md.update(String.valueOf(iu.getClass().getClassLoader()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        putBeInt(md, ((Integer) hAddrSize.invoke(iu)).intValue());
        putBeInt(md, ((Integer) hArrayScale.invoke(iu, byte[].class)).intValue());
        putBeInt(md, ((Integer) hArrayScale.invoke(iu, int[].class)).intValue());
        putBeInt(md, ((Integer) hArrayScale.invoke(iu, long[].class)).intValue());

        long mem = ((Long) hAllocMem.invoke(iu, 64L)).longValue();
        try
        {
            hPutLong.invoke(iu, null, mem, 0x51A7C3E9B24D80F1L);
            hPutLong.invoke(iu, null, mem + 8L, 0x9E3779B97F4A7C15L);
            hPutLong.invoke(iu, null, mem + 16L, 0xC6A4A7935BD1E995L);
            hPutLong.invoke(iu, null, mem + 24L, 0xBF58476D1CE4E5B9L);

            byte[] buf = new byte[64];
            long baseByte = ((Integer) hArrayBase.invoke(iu, byte[].class)).intValue();
            hCopyMem.invoke(iu, null, mem, buf, baseByte + 16L, 32L);
            for (int i = 0; i < 4; i++)
            {
                long v = ((Long) hGetLong.invoke(iu, buf, baseByte + 16L + (i * 8L))).longValue();
                long mixed = Long.rotateLeft(v ^ (0x94D049BB133111EBL * (i + 1L)), 13 + i * 7)
                        + 0x2545F4914F6CDD1DL;
                hPutLong.invoke(iu, buf, baseByte + (i * 8L), mixed);
            }
            hCopyMem.invoke(iu, buf, baseByte, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++)
            {
                long outVal = ((Long) hGetLong.invoke(iu, null, mem + 32L + (i * 8L))).longValue();
                putBeLong(md, outVal);
            }
        } finally
        {
            hFreeMem.invoke(iu, mem);
        }

        Object cell = hAllocInst.invoke(iu, boot_VaultKey.class);
        long slotOff = ((Long) hFieldOff.invoke(iu, boot_VaultKey.class, "lockSlot")).longValue();
        long cntOff = ((Long) hFieldOff.invoke(iu, boot_VaultKey.class, "lockCount")).longValue();
        long initSlot = ((Long) hGetLongVol.invoke(iu, cell, slotOff)).longValue();
        hPutLong.invoke(iu, cell, slotOff, 0x243F6A8885A308D3L);
        hCasLong.invoke(iu, cell, slotOff, 0x243F6A8885A308D3L, 0xA4093822299F31D0L);
        long vSlot = ((Long) hGetLongVol.invoke(iu, cell, slotOff)).longValue();
        hPutInt.invoke(iu, cell, cntOff, 0x13198A2E);
        int prevCnt = ((Integer) hGetAddInt.invoke(iu, cell, cntOff, 0x03707344)).intValue();
        int curCnt = ((Integer) hGetIntVol.invoke(iu, cell, cntOff)).intValue();
        putBeLong(md, initSlot);
        putBeLong(md, vSlot);
        putBeInt(md, prevCnt);
        putBeInt(md, curCnt);

        md.update(LOCK_SALT);
        return md.digest();
    }

    static final byte[] deriveInnerVaultKey() throws Throwable
    {
        java.lang.invoke.MethodHandles.Lookup lk = bootstrapTrustedLookup();
        Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
        Object iu = lk.findStatic(iuCls, "getUnsafe",
                java.lang.invoke.MethodType.methodType(iuCls)).invoke();

        java.lang.invoke.MethodHandle hAddrSize = lk.findVirtual(iuCls, "addressSize",
                java.lang.invoke.MethodType.methodType(int.class));
        java.lang.invoke.MethodHandle hArrayBase = lk.findVirtual(iuCls, "arrayBaseOffset",
                java.lang.invoke.MethodType.methodType(int.class, Class.class));
        java.lang.invoke.MethodHandle hAllocMem = lk.findVirtual(iuCls, "allocateMemory",
                java.lang.invoke.MethodType.methodType(long.class, long.class));
        java.lang.invoke.MethodHandle hFreeMem = lk.findVirtual(iuCls, "freeMemory",
                java.lang.invoke.MethodType.methodType(void.class, long.class));
        java.lang.invoke.MethodHandle hCopyMem = lk.findVirtual(iuCls, "copyMemory",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hPutLong = lk.findVirtual(iuCls, "putLong",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hGetLong = lk.findVirtual(iuCls, "getLong",
                java.lang.invoke.MethodType.methodType(long.class, Object.class, long.class));

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(iu.getClass().getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        putBeInt(md, ((Integer) hAddrSize.invoke(iu)).intValue());

        long mem = ((Long) hAllocMem.invoke(iu, 64L)).longValue();
        try
        {
            hPutLong.invoke(iu, null, mem, 0xD1B54A32D192ED03L);
            hPutLong.invoke(iu, null, mem + 8L, 0x6A09E667F3BCC908L);
            hPutLong.invoke(iu, null, mem + 16L, 0xBB67AE8584CAA73BL);
            hPutLong.invoke(iu, null, mem + 24L, 0x3C6EF372FE94F82BL);

            byte[] buf = new byte[64];
            long baseByte = ((Integer) hArrayBase.invoke(iu, byte[].class)).intValue();
            hCopyMem.invoke(iu, null, mem, buf, baseByte, 32L);
            for (int i = 0; i < 4; i++)
            {
                long v = ((Long) hGetLong.invoke(iu, buf, baseByte + (i * 8L))).longValue();
                long mixed = Long.rotateRight(v + (0xA0761D6478BD642FL * (i + 3L)), 9 + i * 11)
                        ^ 0xE7037ED1A0B428DBL;
                hPutLong.invoke(iu, buf, baseByte + 32L + (i * 8L), mixed);
            }
            hCopyMem.invoke(iu, buf, baseByte + 32L, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++)
            {
                long outVal = ((Long) hGetLong.invoke(iu, null, mem + 32L + (i * 8L))).longValue();
                putBeLong(md, outVal);
            }
        } finally
        {
            hFreeMem.invoke(iu, mem);
        }

        md.update(INNER_VAULT_SALT);
        return md.digest();
    }

    static final void installSuperKey(byte[] key)
    {
        if (key != null && key.length == 32)
        {
            SUPER_LOCK_KEY = Arrays.copyOf(key, 32);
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

    static final byte[] unsealDoubleLayerBytes(byte[] blob, String aadLabel) throws Throwable
    {
        if (blob == null || blob.length <= 28)
        {
            throw new IllegalStateException("v0");
        }
        byte[] outerKey = currentSuperKeyCopy();
        byte[] layer1;
        try
        {
            byte[] nonce2 = Arrays.copyOfRange(blob, 0, 12);
            Cipher c2 = Cipher.getInstance("AES/GCM/NoPadding");
            c2.init(Cipher.DECRYPT_MODE, new SecretKeySpec(outerKey, "AES"), new GCMParameterSpec(128, nonce2));
            c2.updateAAD(("L2:" + aadLabel).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            layer1 = c2.doFinal(blob, 12, blob.length - 12);
        } finally
        {
            Arrays.fill(outerKey, (byte) 0);
        }
        if (layer1.length <= 28)
        {
            throw new IllegalStateException("v1");
        }
        byte[] innerKey = deriveInnerVaultKey();
        try
        {
            byte[] nonce1 = Arrays.copyOfRange(layer1, 0, 12);
            Cipher c1 = Cipher.getInstance("AES/GCM/NoPadding");
            c1.init(Cipher.DECRYPT_MODE, new SecretKeySpec(innerKey, "AES"), new GCMParameterSpec(128, nonce1));
            c1.updateAAD(("L1:" + aadLabel).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return c1.doFinal(layer1, 12, layer1.length - 12);
        } finally
        {
            Arrays.fill(innerKey, (byte) 0);
            Arrays.fill(layer1, (byte) 0);
        }
    }

    private static final byte[] unsealPngWithKey(byte[] pngBytes, String aadLabel, byte[] key) throws Throwable
    {
        int markerPos = -1;
        int limit = pngBytes.length - PNG_IEND_TAIL.length - 16;
        for (int i = 8; i <= limit; i++)
        {
            boolean match = true;
            for (int j = 0; j < PNG_IEND_TAIL.length; j++)
            {
                if (pngBytes[i + j] != PNG_IEND_TAIL[j])
                {
                    match = false;
                    break;
                }
            }
            if (match)
            {
                markerPos = i + PNG_IEND_TAIL.length;
                break;
            }
        }
        if (markerPos < 0 || markerPos + 16 > pngBytes.length)
        {
            throw new IllegalStateException("p3");
        }
        byte[] nonce = Arrays.copyOfRange(pngBytes, markerPos, markerPos + 12);
        int ctLen = ((pngBytes[markerPos + 12] & 0xFF) << 24)
                | ((pngBytes[markerPos + 13] & 0xFF) << 16)
                | ((pngBytes[markerPos + 14] & 0xFF) << 8)
                | (pngBytes[markerPos + 15] & 0xFF);
        int ctOff = markerPos + 16;
        if (ctLen <= 16 || ctOff + ctLen > pngBytes.length)
        {
            throw new IllegalStateException("p4");
        }
        try
        {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            if (aadLabel != null)
            {
                cipher.updateAAD(aadLabel.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return cipher.doFinal(pngBytes, ctOff, ctLen);
        } finally
        {
            Arrays.fill(key, (byte) 0);
        }
    }

    static final byte[] unsealPngPayload(byte[] pngBytes, String aadLabel) throws Throwable
    {
        return unsealPngWithKey(pngBytes, aadLabel, deriveSelfLockKey());
    }

    static final byte[] unsealSuperPngPayload(byte[] pngBytes, String aadLabel) throws Throwable
    {
        return unsealPngWithKey(pngBytes, aadLabel, currentSuperKeyCopy());
    }

    private static final Path resolveOwnJarPath(Class<?> anchor)
    {
        try
        {
            Class<?> target = anchor != null ? anchor : boot_VaultKey.class;
            CodeSource codeSource = target.getProtectionDomain().getCodeSource();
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
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_VaultKey.java:jar", ignored);
        }
        return null;
    }

    static final byte[] readOwnResource(Class<?> anchor, String relPath) throws Exception
    {
        Class<?> target = anchor != null ? anchor : boot_VaultKey.class;
        String clean = relPath.startsWith("/") ? relPath.substring(1) : relPath;
        try (InputStream in = target.getResourceAsStream("/" + clean))
        {
            if (in != null) return in.readAllBytes();
        }
        ClassLoader classLoader = target.getClassLoader();
        if (classLoader != null)
        {
            try (InputStream in = classLoader.getResourceAsStream(clean))
            {
                if (in != null) return in.readAllBytes();
            }
        }
        Path jar = resolveOwnJarPath(target);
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
}
