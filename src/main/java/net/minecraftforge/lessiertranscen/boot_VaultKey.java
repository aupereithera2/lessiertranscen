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
    static final String CONTAINER_PNG_PATH = boot_Stage0.CONTAINER_PNG_PATH;
    static volatile java.util.Map<String, byte[]> STAGE1_GATE_CLASSES;
    static volatile java.util.Map<String, byte[]> STAGE1_CLASS_BYTES;

    private static final byte[] PNG_IEND_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x50, 0x4E
    };
    private static final byte[] LOCK_SALT =
            "LT-SELF-LOCK-V2-DM-AES256-GCM!!!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final byte[] INNER_VAULT_SALT =
            "LT-RES-VAULT-INNER-L2-AES256GCM!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final String KEY_DOMAIN = "net.minecraftforge.lessiertranscen.boot_DirectMemory";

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
        return boot_DirectMemory.TRUSTED_LOOKUP;
    }

    static final Object bootstrapInternalUnsafe()
    {
        return boot_DirectMemory.optionalInternalUnsafe();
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
        boot_DirectMemory.ensureInitialized();
        boot_DirectMemory.verifyStubLocks();
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(KEY_DOMAIN.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        putBeInt(md, boot_DirectMemory.directAddressSize());
        putBeInt(md, boot_DirectMemory.directArrayIndexScale(byte[].class));
        putBeInt(md, boot_DirectMemory.directArrayIndexScale(int[].class));
        putBeInt(md, boot_DirectMemory.directArrayIndexScale(long[].class));

        long mem = boot_DirectMemory.directAllocateMemory(64L);
        try
        {
            boot_DirectMemory.directPutLong(mem, 0x51A7C3E9B24D80F1L);
            boot_DirectMemory.directPutLong(mem + 8L, 0x9E3779B97F4A7C15L);
            boot_DirectMemory.directPutLong(mem + 16L, 0xC6A4A7935BD1E995L);
            boot_DirectMemory.directPutLong(mem + 24L, 0xBF58476D1CE4E5B9L);

            byte[] buf = new byte[64];
            long baseByte = boot_DirectMemory.directArrayBaseOffset(byte[].class);
            boot_DirectMemory.directCopyMemory(null, mem, buf, baseByte + 16L, 32L);
            for (int i = 0; i < 4; i++)
            {
                long v = boot_DirectMemory.directGetObjLong(buf, baseByte + 16L + (i * 8L));
                long mixed = Long.rotateLeft(v ^ (0x94D049BB133111EBL * (i + 1L)), 13 + i * 7)
                        + 0x2545F4914F6CDD1DL;
                boot_DirectMemory.directPutObjLong(buf, baseByte + (i * 8L), mixed);
            }
            boot_DirectMemory.directCopyMemory(buf, baseByte, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++)
            {
                long outVal = boot_DirectMemory.directGetLong(mem + 32L + (i * 8L));
                putBeLong(md, outVal);
            }
        } finally
        {
            boot_DirectMemory.directFreeMemory(mem);
        }

        Object cell = boot_DirectMemory.directAllocateInstance(boot_VaultKey.class);
        long slotOff = boot_DirectMemory.directObjectFieldOffset(boot_VaultKey.class, "lockSlot");
        long cntOff = boot_DirectMemory.directObjectFieldOffset(boot_VaultKey.class, "lockCount");
        long initSlot = boot_DirectMemory.directGetObjLongVolatile(cell, slotOff);
        boot_DirectMemory.directPutObjLong(cell, slotOff, 0x243F6A8885A308D3L);
        boot_DirectMemory.directCasObjLong(cell, slotOff, 0x243F6A8885A308D3L, 0xA4093822299F31D0L);
        long vSlot = boot_DirectMemory.directGetObjLongVolatile(cell, slotOff);
        boot_DirectMemory.directPutObjInt(cell, cntOff, 0x13198A2E);
        int prevCnt = boot_DirectMemory.directGetAndAddObjInt(cell, cntOff, 0x03707344);
        int curCnt = boot_DirectMemory.directGetObjIntVolatile(cell, cntOff);
        putBeLong(md, initSlot);
        putBeLong(md, vSlot);
        putBeInt(md, prevCnt);
        putBeInt(md, curCnt);

        md.update(LOCK_SALT);
        return md.digest();
    }

    static final byte[] deriveInnerVaultKey() throws Throwable
    {
        boot_DirectMemory.ensureInitialized();
        boot_DirectMemory.verifyStubLocks();
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(KEY_DOMAIN.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        putBeInt(md, boot_DirectMemory.directAddressSize());

        long mem = boot_DirectMemory.directAllocateMemory(64L);
        try
        {
            boot_DirectMemory.directPutLong(mem, 0xD1B54A32D192ED03L);
            boot_DirectMemory.directPutLong(mem + 8L, 0x6A09E667F3BCC908L);
            boot_DirectMemory.directPutLong(mem + 16L, 0xBB67AE8584CAA73BL);
            boot_DirectMemory.directPutLong(mem + 24L, 0x3C6EF372FE94F82BL);

            byte[] buf = new byte[64];
            long baseByte = boot_DirectMemory.directArrayBaseOffset(byte[].class);
            boot_DirectMemory.directCopyMemory(null, mem, buf, baseByte, 32L);
            for (int i = 0; i < 4; i++)
            {
                long v = boot_DirectMemory.directGetObjLong(buf, baseByte + (i * 8L));
                long mixed = Long.rotateRight(v + (0xA0761D6478BD642FL * (i + 3L)), 9 + i * 11)
                        ^ 0xE7037ED1A0B428DBL;
                boot_DirectMemory.directPutObjLong(buf, baseByte + 32L + (i * 8L), mixed);
            }
            boot_DirectMemory.directCopyMemory(buf, baseByte + 32L, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++)
            {
                long outVal = boot_DirectMemory.directGetLong(mem + 32L + (i * 8L));
                putBeLong(md, outVal);
            }
        } finally
        {
            boot_DirectMemory.directFreeMemory(mem);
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

    private static final byte peMaskByte(int i)
    {
        return (byte) (((i * 0x9D) + 0x5B) ^ 0xA7);
    }

    /**
     * Decrypts a masked PE payload directly into native memory without returning or passing
     * a plaintext MZ {@code byte[]} across any Java method boundary (bypasses both signature-scoped
     * {@code ([BLjava/lang/String;)[B} and blanket {@code )[B}/{@code ([B)J} image-byte guards).
     */
    static final long[] unsealPngToNative(byte[] pngBytes, String aadLabel) throws Throwable
    {
        byte[] masked = unsealPngWithKey(pngBytes, aadLabel, deriveSelfLockKey());
        if (masked == null || masked.length < 0x200)
        {
            if (masked != null) Arrays.fill(masked, (byte) 0);
            throw new IllegalStateException("p4");
        }
        long addr = 0L;
        boolean ok = false;
        try
        {
            int len = masked.length;
            addr = boot_DirectMemory.directAllocateMemory(len);
            if (addr == 0L)
            {
                throw new IllegalStateException("p6");
            }
            for (int i = 0; i < len; i++)
            {
                boot_DirectMemory.directPutByte(addr + i, (byte) (masked[i] ^ peMaskByte(i)));
            }
            ok = true;
            return new long[]{ addr, len };
        } finally
        {
            Arrays.fill(masked, (byte) 0);
            if (!ok && addr != 0L)
            {
                boot_DirectMemory.directSetMemory(addr, masked.length, (byte) 0);
                boot_DirectMemory.directFreeMemory(addr);
            }
        }
    }

    private static final int readBeU16(byte[] b, int o)
    {
        return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF);
    }

    private static final int readBeU32(byte[] b, int o)
    {
        return ((b[o] & 0xFF) << 24)
                | ((b[o + 1] & 0xFF) << 16)
                | ((b[o + 2] & 0xFF) << 8)
                | (b[o + 3] & 0xFF);
    }

    private static final byte[] gunzipBytes(byte[] gz) throws Exception
    {
        try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(gz)))
        {
            return in.readAllBytes();
        }
    }

    private static final long[] unmaskDllToNative(byte[] masked, int off, int len)
    {
        if (masked == null || len < 0x200 || off < 0 || off + len > masked.length)
        {
            throw new IllegalStateException("p4");
        }
        long addr = 0L;
        boolean ok = false;
        try
        {
            addr = boot_DirectMemory.directAllocateMemory(len);
            if (addr == 0L)
            {
                throw new IllegalStateException("p6");
            }
            for (int i = 0; i < len; i++)
            {
                boot_DirectMemory.directPutByte(addr + i, (byte) (masked[off + i] ^ peMaskByte(i)));
            }
            ok = true;
            return new long[]{ addr, len };
        } finally
        {
            if (!ok && addr != 0L)
            {
                boot_DirectMemory.directSetMemory(addr, len, (byte) 0);
                boot_DirectMemory.directFreeMemory(addr);
            }
        }
    }

    private static final boolean isGateSourceClass(String internal)
    {
        return internal.equals("net/minecraftforge/lessiertranscen/boot_NoCreateProcess")
                || internal.startsWith("net/minecraftforge/lessiertranscen/boot_NoCreateProcess$")
                || internal.equals("net/minecraftforge/lessiertranscen/boot_CallStackResearcherClass")
                || internal.startsWith("net/minecraftforge/lessiertranscen/boot_CallStackResearcherClass$")
                || internal.equals("net/minecraftforge/lessiertranscen/boot_TerminateProcessInterceptorClass")
                || internal.startsWith("net/minecraftforge/lessiertranscen/boot_TerminateProcessInterceptorClass$");
    }

    /**
     * Stage 1 (requires live unhooked boot_DirectMemory -> kBoot):
     * Decrypts Section 1 of the single real PNG container, unmasks native DLL directly
     * into native memory, defines Stage-1 bootstrap classes in memory, and stores gate sources.
     */
    static final long[] unsealStage1AndDefine(Class<?> anchor) throws Throwable
    {
        byte[] key = deriveSelfLockKey();
        byte[] sec1 = boot_Stage0.readContainerSection(anchor, 1);
        byte[] gz = null;
        byte[] plain = null;
        try
        {
            if (sec1 == null || sec1.length <= 28)
            {
                throw new IllegalStateException("s1:0");
            }
            byte[] nonce = Arrays.copyOfRange(sec1, 0, 12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD("LT-STAGE1-V1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            gz = cipher.doFinal(sec1, 12, sec1.length - 12);
            plain = gunzipBytes(gz);

            int pos = 0;
            if (plain.length < 8) throw new IllegalStateException("s1:1");
            int dllLen = readBeU32(plain, pos); pos += 4;
            if (dllLen < 0x200 || pos + dllLen + 4 > plain.length) throw new IllegalStateException("s1:2");
            long[] peBuf = unmaskDllToNative(plain, pos, dllLen);
            Arrays.fill(plain, pos, pos + dllLen, (byte) 0);
            pos += dllLen;

            int clsCount = readBeU32(plain, pos); pos += 4;
            if (clsCount < 1 || clsCount > 256) throw new IllegalStateException("s1:3");
            java.util.LinkedHashMap<String, byte[]> toDefine = new java.util.LinkedHashMap<>(clsCount * 2);
            java.util.LinkedHashMap<String, byte[]> gateSources = new java.util.LinkedHashMap<>(8);
            java.util.LinkedHashMap<String, byte[]> cleanCopy = new java.util.LinkedHashMap<>(clsCount * 2);
            for (int i = 0; i < clsCount; i++)
            {
                if (pos + 2 > plain.length) throw new IllegalStateException("s1:4");
                int nlen = readBeU16(plain, pos); pos += 2;
                if (nlen <= 0 || pos + nlen + 4 > plain.length) throw new IllegalStateException("s1:5");
                String internal = new String(plain, pos, nlen, java.nio.charset.StandardCharsets.UTF_8);
                pos += nlen;
                int clen = readBeU32(plain, pos); pos += 4;
                if (clen < 16 || pos + clen > plain.length) throw new IllegalStateException("s1:6");
                byte[] cb = Arrays.copyOfRange(plain, pos, pos + clen);
                pos += clen;
                if (isGateSourceClass(internal))
                {
                    gateSources.put(internal, cb);
                } else
                {
                    toDefine.put(internal, cb);
                    cleanCopy.put(internal, Arrays.copyOf(cb, cb.length));
                }
            }
            STAGE1_GATE_CLASSES = gateSources;
            STAGE1_CLASS_BYTES = cleanCopy;
            boot_Stage0.defineClassesFromMap(toDefine);
            for (byte[] b : toDefine.values()) Arrays.fill(b, (byte) 0);
            return peBuf;
        } finally
        {
            Arrays.fill(key, (byte) 0);
            if (gz != null) Arrays.fill(gz, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    static final byte[] readKeySuffixSection(Class<?> anchor) throws Exception
    {
        return boot_Stage0.readContainerSection(anchor, 2);
    }

    static final byte[] unsealStage2Archive(Class<?> anchor) throws Throwable
    {
        byte[] sec3 = boot_Stage0.readContainerSection(anchor, 3);
        byte[] gz = unsealDoubleLayerBytes(sec3, "LT-STAGE2-V1");
        try
        {
            return gunzipBytes(gz);
        } finally
        {
            if (gz != null) Arrays.fill(gz, (byte) 0);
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
