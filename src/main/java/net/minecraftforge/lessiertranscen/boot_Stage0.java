package net.minecraftforge.lessiertranscen;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pure-Java Stage-0 armored loader for {@code boot_DirectMemory} and all its inner classes.
 *
 * <p>Uses strictly standard JDK APIs (zero {@code Unsafe}, zero {@code VarHandle}, zero JNI,
 * zero reflection hacks, zero Forge/MC imports). Derives a tree of ephemeral keys, dynamic
 * bijective S-box, 64 nonlinear ARX/Feistel subkeys, and per-layer random chain tokens across
 * 5 heterogeneous cipher layers ({@code AES-256-GCM -> AES-256-CBC/HMAC-SHA512 -> AES-256-GCM
 * -> 20-round ARX stream + dynamic permutation -> 16-round CBC Feistel + S-box}), anchored to
 * the exact raw bytes of {@code boot_Stage0.class} and runtime invariants.
 */
final class boot_Stage0
{
    private static final String ANCHOR_ENTRY_A = "net/minecraftforge/lessiertranscen/boot_ModEntry.class";
    private static final String ANCHOR_ENTRY_B = "net/minecraftforge/lessiertranscen/boot_TranscenEarlyWindowProvider_aafj.class";
    static final String CONTAINER_PNG_PATH = "assets/srparasites/textures/gui/srp_banner.png";
    private static final byte[] PNG_MAGIC = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
    private static final byte[] IEND_LTPK_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x50, 0x4B
    };
    private static final byte[] ARMOR_TAG = { 0x4C, 0x54, 0x44, 0x4D }; // "LTDM"
    private static final int PBKDF2_ITERS = 10000;
    private static final int PERM_BLOCK = 256;

    private static volatile boolean UNLOCKED;
    private static volatile byte[] CACHED_CONTAINER_PNG;

    private boot_Stage0()
    {}

    static final void ensureDirectMemoryUnlocked(Class<?> resourceAnchor)
    {
        if (UNLOCKED)
        {
            return;
        }
        synchronized (boot_Stage0.class)
        {
            if (UNLOCKED)
            {
                return;
            }
            unlockInternal(resourceAnchor != null ? resourceAnchor : boot_Stage0.class);
            UNLOCKED = true;
        }
    }

    private static final void unlockInternal(Class<?> anchor)
    {
        byte[] manifest = null;
        try
        {
            manifest = decryptManifest(anchor);
            defineAllClassesFromManifest(manifest);
        } catch (RuntimeException re)
        {
            throw re;
        } catch (Throwable t)
        {
            throw new IllegalStateException("s0:f", t);
        } finally
        {
            wipe(manifest);
        }
    }

    static final byte[] readContainerSection(Class<?> anchor, int sectionIndex) throws Exception
    {
        byte[] raw = CACHED_CONTAINER_PNG;
        if (raw == null)
        {
            raw = readEntry(anchor != null ? anchor : boot_Stage0.class, CONTAINER_PNG_PATH);
            if (raw != null && raw.length >= 64)
            {
                CACHED_CONTAINER_PNG = raw;
            }
        }
        if (raw == null || raw.length < 64)
        {
            throw new IllegalStateException("c0");
        }
        for (int i = 0; i < PNG_MAGIC.length; i++)
        {
            if (raw[i] != PNG_MAGIC[i])
            {
                throw new IllegalStateException("c1");
            }
        }
        int tailPos = indexOfTag(raw, PNG_MAGIC.length, IEND_LTPK_TAIL);
        if (tailPos < 8)
        {
            throw new IllegalStateException("c2");
        }
        int ltpkPos = tailPos + 12;
        if (ltpkPos + 8 > raw.length)
        {
            throw new IllegalStateException("c3");
        }
        int count = readBeInt(raw, ltpkPos + 4);
        if (sectionIndex < 0 || sectionIndex >= count || count > 32)
        {
            throw new IllegalStateException("c4");
        }
        int dirEntry = ltpkPos + 8 + sectionIndex * 8;
        if (dirEntry + 8 > raw.length)
        {
            throw new IllegalStateException("c5");
        }
        int relOff = readBeInt(raw, dirEntry);
        int len = readBeInt(raw, dirEntry + 4);
        int absOff = ltpkPos + relOff;
        if (relOff < 8 + count * 8 || len <= 0 || absOff < 0 || absOff + len > raw.length)
        {
            throw new IllegalStateException("c6");
        }
        return Arrays.copyOfRange(raw, absOff, absOff + len);
    }

    static final void defineClassesFromMap(java.util.Map<String, byte[]> classMap)
    {
        if (classMap == null || classMap.isEmpty())
        {
            return;
        }
        java.util.ArrayList<String> names = new java.util.ArrayList<>(classMap.size());
        java.util.ArrayList<byte[]> blobs = new java.util.ArrayList<>(classMap.size());
        try
        {
            for (java.util.Map.Entry<String, byte[]> entry : classMap.entrySet())
            {
                if (entry.getKey() != null && entry.getValue() != null && entry.getValue().length >= 16)
                {
                    names.add(entry.getKey());
                    blobs.add(Arrays.copyOf(entry.getValue(), entry.getValue().length));
                }
            }
            int count = names.size();
            if (count == 0)
            {
                return;
            }
            MethodHandles.Lookup lk = MethodHandles.lookup();
            java.util.HashMap<String, Integer> nameToIdx = new java.util.HashMap<>(count * 2);
            for (int i = 0; i < count; i++) nameToIdx.put(names.get(i), Integer.valueOf(i));
            int[] order = new int[count];
            int[] orderLen = { 0 };
            boolean[] visiting = new boolean[count];
            boolean[] visited = new boolean[count];
            for (int pass = 0; pass < 2; pass++)
            {
                for (int i = 0; i < count; i++)
                {
                    boolean isInner = names.get(i).indexOf('$') >= 0;
                    if ((pass == 0) == isInner)
                    {
                        topoVisit(i, blobs, nameToIdx, visiting, visited, order, orderLen);
                    }
                }
            }
            for (int k = 0; k < orderLen[0]; k++)
            {
                int idx = order[k];
                try
                {
                    lk.defineClass(blobs.get(idx));
                } catch (LinkageError alreadyDefined)
                {
                }
                wipe(blobs.get(idx));
            }
        } catch (Throwable t)
        {
            throw new IllegalStateException("s0:def", t);
        } finally
        {
            for (byte[] b : blobs) wipe(b);
        }
    }

    static final void defineDirectMemoryFromMap(java.util.Map<String, byte[]> classMap)
    {
        if (UNLOCKED || classMap == null || classMap.isEmpty())
        {
            return;
        }
        synchronized (boot_Stage0.class)
        {
            if (UNLOCKED)
            {
                return;
            }
            defineClassesFromMap(classMap);
            UNLOCKED = true;
        }
    }

    static final java.util.Map<String, byte[]> extractCleanDirectMemoryClasses(Class<?> resourceAnchor)
    {
        byte[] manifest = null;
        try
        {
            manifest = decryptManifest(resourceAnchor != null ? resourceAnchor : boot_Stage0.class);
            return parseCleanClassesFromManifest(manifest);
        } catch (Throwable ignored)
        {
            return null;
        } finally
        {
            wipe(manifest);
        }
    }

    static final byte[] readCleanDirectMemoryClassBytes(Class<?> resourceAnchor, String internalName)
    {
        if (internalName == null || internalName.isEmpty())
        {
            return null;
        }
        String norm = internalName.endsWith(".class")
                ? internalName.substring(0, internalName.length() - 6)
                : internalName;
        while (norm.startsWith("/"))
        {
            norm = norm.substring(1);
        }
        java.util.Map<String, byte[]> map = extractCleanDirectMemoryClasses(resourceAnchor);
        if (map == null || map.isEmpty())
        {
            return null;
        }
        byte[] found = null;
        for (java.util.Map.Entry<String, byte[]> entry : map.entrySet())
        {
            if (norm.equals(entry.getKey()))
            {
                found = entry.getValue();
            } else
            {
                wipe(entry.getValue());
            }
        }
        return found;
    }

    private static final java.util.Map<String, byte[]> parseCleanClassesFromManifest(byte[] manifest) throws Exception
    {
        if (manifest == null || manifest.length < 68) throw new IllegalStateException("s0:m0");
        MessageDigest sha512 = MessageDigest.getInstance("SHA-512");
        sha512.update(manifest, 64, manifest.length - 64);
        byte[] actual = sha512.digest();
        if (!MessageDigest.isEqual(actual, Arrays.copyOfRange(manifest, 0, 64)))
        {
            throw new IllegalStateException("s0:m1");
        }
        int pos = 64;
        int count = readBeInt(manifest, pos); pos += 4;
        if (count < 1 || count > 128) throw new IllegalStateException("s0:m2");
        java.util.LinkedHashMap<String, byte[]> out = new java.util.LinkedHashMap<>(count * 2);
        try
        {
            for (int i = 0; i < count; i++)
            {
                int nameLen = readBeInt(manifest, pos); pos += 4;
                if (nameLen <= 0 || nameLen > 512 || pos + nameLen + 8 > manifest.length)
                {
                    throw new IllegalStateException("s0:m3");
                }
                String name = new String(manifest, pos, nameLen, StandardCharsets.UTF_8);
                pos += nameLen;
                int expectedCrc = readBeInt(manifest, pos); pos += 4;
                int clsLen = readBeInt(manifest, pos); pos += 4;
                if (clsLen < 16 || pos + clsLen > manifest.length)
                {
                    throw new IllegalStateException("s0:m4");
                }
                byte[] clsBytes = Arrays.copyOfRange(manifest, pos, pos + clsLen);
                pos += clsLen;
                CRC32 crc = new CRC32();
                crc.update(clsBytes);
                if ((int) crc.getValue() != expectedCrc)
                {
                    wipe(clsBytes);
                    throw new IllegalStateException("s0:m5:" + name);
                }
                out.put(name, clsBytes);
            }
            return out;
        } catch (Throwable failure)
        {
            for (byte[] b : out.values()) wipe(b);
            throw failure;
        }
    }

    private static final byte[] decryptManifest(Class<?> anchor) throws Exception
    {
        byte[] selfBytes = null;
        byte[] container = null;
        byte[] master = null;
        byte[][] roundKeys = null;
        byte[] ct5 = null;
        byte[] l5Plain = null;
        byte[] ch4 = null;
        byte[] ct4 = null;
        byte[] l4Plain = null;
        byte[] ch3 = null;
        byte[] ct3 = null;
        byte[] l3Plain = null;
        byte[] ch2 = null;
        byte[] ct2 = null;
        byte[] l2Plain = null;
        byte[] ch1 = null;
        byte[] ct1 = null;
        byte[] gz = null;
        try
        {
            byte[] aBytes = readEntry(anchor, ANCHOR_ENTRY_A);
            byte[] bBytes = readEntry(anchor, ANCHOR_ENTRY_B);
            if (aBytes == null || aBytes.length < 64 || bBytes == null || bBytes.length < 64)
            {
                wipe(aBytes);
                wipe(bBytes);
                throw new IllegalStateException("s0:a");
            }
            selfBytes = concat(aBytes, bBytes);
            wipe(aBytes);
            wipe(bBytes);
            container = readContainerSection(anchor, 0);
            if (container == null || container.length < 60)
            {
                throw new IllegalStateException("s0:b");
            }
            for (int i = 0; i < ARMOR_TAG.length; i++)
            {
                if (container[i] != ARMOR_TAG[i])
                {
                    throw new IllegalStateException("s0:c");
                }
            }
            int p = ARMOR_TAG.length;
            byte[] salt = Arrays.copyOfRange(container, p, p + 32); p += 32;
            byte[] headerTag = Arrays.copyOfRange(container, p, p + 16); p += 16;
            int ct5Len = readBeInt(container, p); p += 4;
            if (ct5Len <= 44 || p + ct5Len != container.length)
            {
                throw new IllegalStateException("s0:d");
            }
            ct5 = Arrays.copyOfRange(container, p, p + ct5Len);

            // Stage K1 + K2: Dynamic algebraic seeds -> PBKDF2-HMAC-SHA512 -> binary HMAC tree (16 round keys)
            master = deriveMasterSeed(selfBytes, salt, headerTag);
            roundKeys = expandRoundKeyTree(master, salt, headerTag);
            wipe(master); master = null;

            // Layer 5: AES-256-GCM (reveals random chain token ch4 || ct4)
            byte[] k5 = deriveLayerKey(roundKeys[13], roundKeys[14], roundKeys[15], salt, headerTag, "L5");
            try
            {
                l5Plain = aesGcmDecrypt(ct5, k5, buildAad("S0-L5-ARMOR:", headerTag));
            } finally { wipe(k5); }
            if (l5Plain.length < 36) throw new IllegalStateException("s0:5");
            ch4 = Arrays.copyOfRange(l5Plain, 0, 32);
            ct4 = Arrays.copyOfRange(l5Plain, 32, l5Plain.length);
            wipe(l5Plain); l5Plain = null;

            // Layer 4: Encrypt-then-MAC AES-256-CBC + HMAC-SHA512 keyed by ch4 (reveals ch3 || ct3)
            byte[] k4Pair = deriveLayerKey64(roundKeys[10], roundKeys[11], roundKeys[12], ch4, headerTag, "L4");
            try
            {
                l4Plain = aesCbcHmacDecrypt(ct4, k4Pair, headerTag);
            } finally { wipe(k4Pair); }
            if (l4Plain.length < 36) throw new IllegalStateException("s0:4");
            ch3 = Arrays.copyOfRange(l4Plain, 0, 32);
            ct3 = Arrays.copyOfRange(l4Plain, 32, l4Plain.length);
            wipe(l4Plain); l4Plain = null;

            // Layer 3: AES-256-GCM keyed by ch3 (reveals ch2 || ct2)
            byte[] k3 = deriveLayerKey(roundKeys[8], roundKeys[9], roundKeys[15], ch3, headerTag, "L3");
            try
            {
                l3Plain = aesGcmDecrypt(ct3, k3, buildAad("S0-L3-AES:", headerTag));
            } finally { wipe(k3); }
            if (l3Plain.length < 36) throw new IllegalStateException("s0:3");
            ch2 = Arrays.copyOfRange(l3Plain, 0, 32);
            ct2 = Arrays.copyOfRange(l3Plain, 32, l3Plain.length);
            wipe(l3Plain); l3Plain = null;

            // Layer 2: Inverse dynamic block permutation + 20-round ChaCha-like ARX stream keyed by ch2
            byte[] k2 = deriveLayerKey4(roundKeys[4], roundKeys[5], roundKeys[6], roundKeys[7], ch2, "L2");
            try
            {
                l2Plain = layer2Decrypt(ct2, k2);
            } finally { wipe(k2); }
            if (l2Plain.length < 36) throw new IllegalStateException("s0:2");
            ch1 = Arrays.copyOfRange(l2Plain, 0, 32);
            ct1 = Arrays.copyOfRange(l2Plain, 32, l2Plain.length);
            wipe(l2Plain); l2Plain = null;

            // Layer 1: 16-round dynamic CBC Feistel + dynamic bijective S-box keyed by ch1
            byte[] k1 = deriveLayerKey4(roundKeys[0], roundKeys[1], roundKeys[2], roundKeys[3], ch1, "L1");
            try
            {
                gz = layer1Decrypt(ct1, k1);
            } finally { wipe(k1); }

            // Inflate full SHA-512 manifest
            return gunzip(gz);
        } finally
        {
            wipe(selfBytes);
            wipe(container);
            wipe(master);
            if (roundKeys != null) { for (byte[] rk : roundKeys) wipe(rk); }
            wipe(ct5); wipe(l5Plain); wipe(ch4);
            wipe(ct4); wipe(l4Plain); wipe(ch3);
            wipe(ct3); wipe(l3Plain); wipe(ch2);
            wipe(ct2); wipe(l2Plain); wipe(ch1);
            wipe(ct1); wipe(gz);
        }
    }

    private static final void defineAllClassesFromManifest(byte[] manifest) throws Exception
    {
        if (manifest.length < 68) throw new IllegalStateException("s0:m0");
        MessageDigest sha512 = MessageDigest.getInstance("SHA-512");
        sha512.update(manifest, 64, manifest.length - 64);
        byte[] actual = sha512.digest();
        if (!MessageDigest.isEqual(actual, Arrays.copyOfRange(manifest, 0, 64)))
        {
            throw new IllegalStateException("s0:m1");
        }
        int pos = 64;
        int count = readBeInt(manifest, pos); pos += 4;
        if (count < 1 || count > 128) throw new IllegalStateException("s0:m2");

        MethodHandles.Lookup lk = MethodHandles.lookup();
        java.util.ArrayList<String> names = new java.util.ArrayList<>(count);
        java.util.ArrayList<byte[]> blobs = new java.util.ArrayList<>(count);
        try
        {
            for (int i = 0; i < count; i++)
            {
                int nameLen = readBeInt(manifest, pos); pos += 4;
                if (nameLen <= 0 || nameLen > 512 || pos + nameLen + 8 > manifest.length)
                {
                    throw new IllegalStateException("s0:m3");
                }
                String name = new String(manifest, pos, nameLen, StandardCharsets.UTF_8);
                pos += nameLen;
                int expectedCrc = readBeInt(manifest, pos); pos += 4;
                int clsLen = readBeInt(manifest, pos); pos += 4;
                if (clsLen < 16 || pos + clsLen > manifest.length)
                {
                    throw new IllegalStateException("s0:m4");
                }
                byte[] clsBytes = Arrays.copyOfRange(manifest, pos, pos + clsLen);
                pos += clsLen;
                CRC32 crc = new CRC32();
                crc.update(clsBytes);
                if ((int) crc.getValue() != expectedCrc)
                {
                    wipe(clsBytes);
                    throw new IllegalStateException("s0:m5:" + name);
                }
                names.add(name);
                blobs.add(clsBytes);
            }

            // Topologically order by classfile (super_class, interfaces) and define inner ($) classes before outer class
            // so every MethodHandles.Lookup.defineClass call succeeds on the first try with zero LinkageError.
            boolean[] defined = new boolean[count];
            java.util.HashMap<String, Integer> nameToIdx = new java.util.HashMap<>(count * 2);
            for (int i = 0; i < count; i++) nameToIdx.put(names.get(i), Integer.valueOf(i));
            int[] order = new int[count];
            int[] orderLen = { 0 };
            boolean[] visiting = new boolean[count];
            boolean[] visited = new boolean[count];
            // Inner classes first, outer classes last
            for (int pass = 0; pass < 2; pass++)
            {
                for (int i = 0; i < count; i++)
                {
                    boolean isInner = names.get(i).indexOf('$') >= 0;
                    if ((pass == 0) == isInner)
                    {
                        topoVisit(i, blobs, nameToIdx, visiting, visited, order, orderLen);
                    }
                }
            }
            for (int k = 0; k < orderLen[0]; k++)
            {
                int idx = order[k];
                lk.defineClass(blobs.get(idx));
                wipe(blobs.get(idx));
                defined[idx] = true;
            }
        } finally
        {
            for (byte[] b : blobs) wipe(b);
        }
    }

    private static final void topoVisit(
            int idx,
            java.util.ArrayList<byte[]> blobs,
            java.util.HashMap<String, Integer> nameToIdx,
            boolean[] visiting,
            boolean[] visited,
            int[] order,
            int[] orderLen)
    {
        if (visited[idx] || visiting[idx]) return;
        visiting[idx] = true;
        for (String dep : readClassDeps(blobs.get(idx)))
        {
            Integer di = nameToIdx.get(dep);
            if (di != null)
            {
                topoVisit(di.intValue(), blobs, nameToIdx, visiting, visited, order, orderLen);
            }
        }
        visiting[idx] = false;
        visited[idx] = true;
        order[orderLen[0]++] = idx;
    }

    private static final java.util.ArrayList<String> readClassDeps(byte[] cf)
    {
        java.util.ArrayList<String> deps = new java.util.ArrayList<>(4);
        if (cf == null || cf.length < 16 || readBeInt(cf, 0) != 0xCAFEBABE) return deps;
        int cpCount = readBeU16(cf, 8);
        String[] utf8 = new String[cpCount];
        int[] clsNameIdx = new int[cpCount];
        int p = 10;
        for (int i = 1; i < cpCount && p < cf.length; i++)
        {
            int tag = cf[p++] & 0xFF;
            switch (tag)
            {
                case 1:
                {
                    int len = readBeU16(cf, p); p += 2;
                    utf8[i] = new String(cf, p, len, StandardCharsets.UTF_8);
                    p += len;
                    break;
                }
                case 7:
                    clsNameIdx[i] = readBeU16(cf, p); p += 2;
                    break;
                case 8: case 16: case 19: case 20:
                    p += 2; break;
                case 15:
                    p += 3; break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18:
                    p += 4; break;
                case 5: case 6:
                    p += 8; i++; break;
                default:
                    return deps;
            }
        }
        if (p + 8 > cf.length) return deps;
        p += 2; // access_flags
        p += 2; // this_class
        int superIdx = readBeU16(cf, p); p += 2;
        if (superIdx > 0 && superIdx < cpCount && clsNameIdx[superIdx] > 0 && utf8[clsNameIdx[superIdx]] != null)
        {
            deps.add(utf8[clsNameIdx[superIdx]]);
        }
        int ifaceCount = readBeU16(cf, p); p += 2;
        for (int i = 0; i < ifaceCount && p + 2 <= cf.length; i++)
        {
            int ii = readBeU16(cf, p); p += 2;
            if (ii > 0 && ii < cpCount && clsNameIdx[ii] > 0 && utf8[clsNameIdx[ii]] != null)
            {
                deps.add(utf8[clsNameIdx[ii]]);
            }
        }
        return deps;
    }

    private static final int readBeU16(byte[] b, int off)
    {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    // -------------------------------------------------------------------------
    // Dynamic algebraic seed synthesis & hierarchical HMAC key-explosion tree
    // -------------------------------------------------------------------------

    private static final byte[] synthesizeAlgebraicSeed()
    {
        byte[] out = new byte[96];
        // Generator 1: quadratic residue orbit mod 257 (24B)
        int q = 13;
        for (int i = 0; i < 24; i++)
        {
            q = (q * q + 17 * (i + 3)) % 257;
            out[i] = (byte) ((q ^ (i * 0x5D)) & 0xFF);
        }
        // Generator 2: bounded Collatz-like state machine (24B)
        long c = 0x5A17E3B9L;
        for (int i = 0; i < 24; i++)
        {
            c = ((c & 1L) == 0L) ? (c >>> 1) ^ 0xA3C59L : (c * 3L + 1L) ^ 0x9E3779B9L;
            out[24 + i] = (byte) ((c >>> ((i & 3) * 8)) ^ (c >>> 21));
        }
        // Generator 3: 32-bit Galois LFSR (24B)
        int lfsr = 0xACE1BEEF;
        for (int i = 0; i < 24; i++)
        {
            int lsb = lfsr & 1;
            lfsr >>>= 1;
            if (lsb != 0) lfsr ^= 0xD0000001;
            out[48 + i] = (byte) ((lfsr ^ (lfsr >>> 13) ^ (i * 31)) & 0xFF);
        }
        // Generator 4: SplitMix64 avalanche (24B)
        long sm = 0x6A09E667F3BCC908L;
        for (int i = 0; i < 24; i += 8)
        {
            sm += 0x9E3779B97F4A7C15L;
            long z = sm;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            z = z ^ (z >>> 31);
            for (int b = 0; b < 8; b++)
            {
                out[72 + i + b] = (byte) ((z >>> (56 - b * 8)) & 0xFFL);
            }
        }
        return out;
    }

    private static final char[] buildPassphraseChars(byte[] selfHash, byte[] algSeed) throws Exception
    {
        MessageDigest md = MessageDigest.getInstance("SHA-512");
        md.update(algSeed);
        md.update(selfHash);
        String arch = normalizeArch(System.getProperty("os.arch", ""));
        String spec = System.getProperty("java.vm.specification.version", "");
        String sep = System.getProperty("file.separator", "");
        md.update(arch.getBytes(StandardCharsets.UTF_8));
        md.update((byte) 0x7C);
        md.update(spec.getBytes(StandardCharsets.UTF_8));
        md.update((byte) 0x7C);
        md.update(sep.getBytes(StandardCharsets.UTF_8));
        md.update((byte) 0x7C);
        md.update(boot_Stage0.class.getName().getBytes(StandardCharsets.UTF_8));
        byte[] digest = md.digest();
        char[] chars = new char[digest.length * 2];
        final char[] hex = "0123456789abcdef".toCharArray();
        for (int i = 0; i < digest.length; i++)
        {
            int v = digest[i] & 0xFF;
            chars[i * 2] = hex[v >>> 4];
            chars[i * 2 + 1] = hex[v & 0x0F];
        }
        wipe(digest);
        return chars;
    }

    private static final String normalizeArch(String raw)
    {
        String s = raw.toLowerCase();
        if (s.equals("amd64") || s.equals("x86_64")) return "x64";
        return s;
    }

    private static final byte[] deriveMasterSeed(byte[] selfBytes, byte[] salt, byte[] headerTag) throws Exception
    {
        MessageDigest md = MessageDigest.getInstance("SHA-512");
        byte[] selfHash = md.digest(selfBytes);
        byte[] algSeed = synthesizeAlgebraicSeed();
        char[] pass = null;
        byte[] pbkdfSalt = null;
        try
        {
            pass = buildPassphraseChars(selfHash, algSeed);
            pbkdfSalt = new byte[salt.length + headerTag.length];
            System.arraycopy(salt, 0, pbkdfSalt, 0, salt.length);
            System.arraycopy(headerTag, 0, pbkdfSalt, salt.length, headerTag.length);
            PBEKeySpec spec = new PBEKeySpec(pass, pbkdfSalt, PBKDF2_ITERS, 512);
            try
            {
                return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(spec).getEncoded();
            } finally
            {
                spec.clearPassword();
            }
        } finally
        {
            wipe(selfHash);
            wipe(algSeed);
            wipe(pbkdfSalt);
            if (pass != null) Arrays.fill(pass, '\0');
        }
    }

    private static final byte[][] expandRoundKeyTree(byte[] master, byte[] salt, byte[] headerTag) throws Exception
    {
        byte[][] out = new byte[16][];
        byte[] rootL = hmac("HmacSHA512", master, concat(salt, "TREE-L".getBytes(StandardCharsets.UTF_8)));
        byte[] rootR = hmac("HmacSHA512", master, concat(headerTag, "TREE-R".getBytes(StandardCharsets.UTF_8)));
        try
        {
            for (int i = 0; i < 4; i++)
            {
                byte[] bL = hmac("HmacSHA512", rootL, new byte[]{ (byte) (0xA0 + i), (byte) (i * 19 + 7) });
                byte[] bR = hmac("HmacSHA512", rootR, new byte[]{ (byte) (0xC0 + i), (byte) (i * 23 + 11) });
                try
                {
                    out[i * 2] = hmac("HmacSHA256", bL, new byte[]{ (byte) i, 0x11, 0x22 });
                    out[i * 2 + 1] = hmac("HmacSHA256", bL, new byte[]{ (byte) i, 0x33, 0x44 });
                    out[8 + i * 2] = hmac("HmacSHA256", bR, new byte[]{ (byte) i, 0x55, 0x66 });
                    out[8 + i * 2 + 1] = hmac("HmacSHA256", bR, new byte[]{ (byte) i, 0x77, (byte) 0x88 });
                } finally
                {
                    wipe(bL);
                    wipe(bR);
                }
            }
        } finally
        {
            wipe(rootL);
            wipe(rootR);
        }
        return out;
    }

    private static final byte[] deriveLayerKey(byte[] kA, byte[] kB, byte[] kC, byte[] m1, byte[] m2, String label) throws Exception
    {
        byte[] acc = hmac("HmacSHA256", kA, label.getBytes(StandardCharsets.UTF_8));
        byte[] s1 = hmac("HmacSHA256", kB, concat(acc, m1));
        byte[] s2 = hmac("HmacSHA256", kC, concat(s1, m2));
        wipe(acc); wipe(s1);
        return s2;
    }

    private static final byte[] deriveLayerKey4(byte[] kA, byte[] kB, byte[] kC, byte[] kD, byte[] chain, String label) throws Exception
    {
        byte[] acc = hmac("HmacSHA256", kA, concat(chain, label.getBytes(StandardCharsets.UTF_8)));
        byte[] s1 = hmac("HmacSHA256", kB, acc);
        byte[] s2 = hmac("HmacSHA256", kC, s1);
        byte[] s3 = hmac("HmacSHA256", kD, s2);
        wipe(acc); wipe(s1); wipe(s2);
        return s3;
    }

    private static final byte[] deriveLayerKey64(byte[] kA, byte[] kB, byte[] kC, byte[] chain, byte[] headerTag, String label) throws Exception
    {
        byte[] t = hmac("HmacSHA512", kA, concat(chain, label.getBytes(StandardCharsets.UTF_8)));
        byte[] t2 = hmac("HmacSHA512", kB, concat(t, headerTag));
        byte[] out = hmac("HmacSHA512", kC, t2);
        wipe(t); wipe(t2);
        return out;
    }

    // -------------------------------------------------------------------------
    // Layer 5 & 3: AES-256-GCM
    // -------------------------------------------------------------------------

    private static final byte[] aesGcmDecrypt(byte[] blob, byte[] key, byte[] aad) throws Exception
    {
        byte[] nonce = Arrays.copyOfRange(blob, 0, 12);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(aad);
        return c.doFinal(blob, 12, blob.length - 12);
    }

    // -------------------------------------------------------------------------
    // Layer 4: Encrypt-then-MAC AES-256-CBC + HMAC-SHA512
    // -------------------------------------------------------------------------

    private static final byte[] aesCbcHmacDecrypt(byte[] blob, byte[] key64, byte[] headerTag) throws Exception
    {
        if (blob.length < 16 + 16 + 64) throw new IllegalStateException("s0:4l");
        byte[] encKey = Arrays.copyOfRange(key64, 0, 32);
        byte[] macKey = Arrays.copyOfRange(key64, 32, 64);
        byte[] iv = Arrays.copyOfRange(blob, 0, 16);
        int ctLen = blob.length - 16 - 64;
        byte[] ct = Arrays.copyOfRange(blob, 16, 16 + ctLen);
        byte[] mac = Arrays.copyOfRange(blob, 16 + ctLen, blob.length);
        try
        {
            Mac h = Mac.getInstance("HmacSHA512");
            h.init(new SecretKeySpec(macKey, "HmacSHA512"));
            h.update(headerTag);
            h.update(iv);
            h.update(ct);
            if (!MessageDigest.isEqual(h.doFinal(), mac))
            {
                throw new IllegalStateException("s0:4m");
            }
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encKey, "AES"), new IvParameterSpec(iv));
            return c.doFinal(ct);
        } finally
        {
            wipe(encKey); wipe(macKey); wipe(iv); wipe(ct); wipe(mac);
        }
    }

    // -------------------------------------------------------------------------
    // Layer 2: Inverse dynamic block permutation + 20-round ChaCha-like ARX stream
    // -------------------------------------------------------------------------

    private static final byte[] layer2Decrypt(byte[] input, byte[] key) throws Exception
    {
        byte[] out = Arrays.copyOf(input, input.length);
        byte[] sbox = buildDynamicSbox(key, "L2-PERM");
        int[] perm = new int[PERM_BLOCK];
        byte[] tmp = new byte[PERM_BLOCK];
        try
        {
            for (int off = 0; off < out.length; off += PERM_BLOCK)
            {
                int len = Math.min(PERM_BLOCK, out.length - off);
                if (len < 2) break;
                buildBlockPerm(perm, len, sbox, key, off / PERM_BLOCK);
                for (int i = 0; i < len; i++) tmp[perm[i]] = out[off + i];
                System.arraycopy(tmp, 0, out, off, len);
            }
            arxStreamXor(out, key);
            return out;
        } finally
        {
            wipe(sbox);
            Arrays.fill(perm, 0);
            wipe(tmp);
        }
    }

    private static final void buildBlockPerm(int[] perm, int len, byte[] sbox, byte[] key, int blockIdx)
    {
        for (int i = 0; i < len; i++) perm[i] = i;
        long st = ((long) blockIdx * 0x9E3779B97F4A7C15L) ^ readBeLong(key, 0) ^ readBeLong(key, 16);
        for (int i = len - 1; i > 0; i--)
        {
            st = splitMix64Next(st ^ (sbox[i & 0xFF] & 0xFFL));
            int j = (int) (Long.remainderUnsigned(st, i + 1L));
            int t = perm[i]; perm[i] = perm[j]; perm[j] = t;
        }
    }

    private static final void arxStreamXor(byte[] data, byte[] key)
    {
        int[] state = new int[16];
        int[] work = new int[16];
        byte[] block = new byte[64];
        try
        {
            int pos = 0;
            int ctr = 0;
            while (pos < data.length)
            {
                state[0] = 0x61707865; state[1] = 0x3320646E; state[2] = 0x79622D32; state[3] = 0x6B206574;
                for (int i = 0; i < 8; i++) state[4 + i] = readBeInt(key, i * 4);
                state[12] = ctr++;
                state[13] = 0x5A3C96E1 ^ state[4];
                state[14] = 0x1F83D9AB ^ state[7];
                state[15] = 0x5BE0CD19 ^ state[11];
                System.arraycopy(state, 0, work, 0, 16);
                for (int r = 0; r < 10; r++)
                {
                    qr(work, 0, 4, 8, 12); qr(work, 1, 5, 9, 13); qr(work, 2, 6, 10, 14); qr(work, 3, 7, 11, 15);
                    qr(work, 0, 5, 10, 15); qr(work, 1, 6, 11, 12); qr(work, 2, 7, 8, 13); qr(work, 3, 4, 9, 14);
                }
                for (int i = 0; i < 16; i++)
                {
                    int v = work[i] + state[i];
                    block[i * 4] = (byte) v;
                    block[i * 4 + 1] = (byte) (v >>> 8);
                    block[i * 4 + 2] = (byte) (v >>> 16);
                    block[i * 4 + 3] = (byte) (v >>> 24);
                }
                int take = Math.min(64, data.length - pos);
                for (int i = 0; i < take; i++) data[pos + i] ^= block[i];
                pos += take;
            }
        } finally
        {
            Arrays.fill(state, 0);
            Arrays.fill(work, 0);
            wipe(block);
        }
    }

    private static final void qr(int[] x, int a, int b, int c, int d)
    {
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] ^ x[a], 16);
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] ^ x[c], 12);
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] ^ x[a], 8);
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] ^ x[c], 7);
    }

    // -------------------------------------------------------------------------
    // Layer 1: 16-round dynamic CBC Feistel + dynamic bijective S-box
    // -------------------------------------------------------------------------

    private static final byte[] layer1Decrypt(byte[] ct, byte[] key) throws Exception
    {
        if (ct.length < 16 || (ct.length & 7) != 0) throw new IllegalStateException("s0:1l");
        byte[] sbox = buildDynamicSbox(key, "L1-SBOX");
        int[] subkeys = buildFeistelSubkeys(key, sbox);
        byte[] plain = new byte[ct.length];
        try
        {
            long prevBlock = readBeLong(key, 8) ^ readBeLong(key, 24);
            for (int off = 0; off < ct.length; off += 8)
            {
                long curBlock = readBeLong(ct, off);
                long dec = feistelDecryptBlock(curBlock, subkeys, sbox) ^ prevBlock;
                writeBeLong(plain, off, dec);
                prevBlock = curBlock;
            }
            int realLen = readBeInt(plain, 0);
            if (realLen <= 0 || realLen > plain.length - 4) throw new IllegalStateException("s0:1p");
            return Arrays.copyOfRange(plain, 4, 4 + realLen);
        } finally
        {
            wipe(sbox);
            Arrays.fill(subkeys, 0);
            wipe(plain);
        }
    }

    private static final int[] buildFeistelSubkeys(byte[] key, byte[] sbox)
    {
        int[] sk = new int[64];
        long st = readBeLong(key, 0) ^ Long.rotateLeft(readBeLong(key, 16), 17);
        for (int i = 0; i < 64; i++)
        {
            st = splitMix64Next(st + (i * 0x9E3779B97F4A7C15L));
            int raw = (int) (st ^ (st >>> 32));
            int s = ((sbox[raw & 0xFF] & 0xFF)
                    | ((sbox[(raw >>> 8) & 0xFF] & 0xFF) << 8)
                    | ((sbox[(raw >>> 16) & 0xFF] & 0xFF) << 16)
                    | ((sbox[(raw >>> 24) & 0xFF] & 0xFF) << 24));
            sk[i] = Integer.rotateLeft(s ^ raw, (i & 15) + 1);
        }
        return sk;
    }

    private static final long feistelDecryptBlock(long block, int[] sk, byte[] sbox)
    {
        int L = (int) (block >>> 32);
        int R = (int) block;
        for (int r = 15; r >= 0; r--)
        {
            int newR = L;
            int f = feistelF(L, sk[r * 2], sk[r * 2 + 1], sbox);
            L = R ^ f;
            R = newR;
        }
        return (((long) L) << 32) | (R & 0xFFFFFFFFL);
    }

    private static final int feistelF(int x, int k1, int k2, byte[] sbox)
    {
        int v = x ^ k1;
        int b0 = sbox[v & 0xFF] & 0xFF;
        int b1 = sbox[(v >>> 8) & 0xFF] & 0xFF;
        int b2 = sbox[(v >>> 16) & 0xFF] & 0xFF;
        int b3 = sbox[(v >>> 24) & 0xFF] & 0xFF;
        int s = b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
        return Integer.rotateLeft(s + k2, 11) ^ Integer.rotateRight(s ^ k1, 7);
    }

    private static final byte[] buildDynamicSbox(byte[] key, String label) throws Exception
    {
        byte[] sbox = new byte[256];
        for (int i = 0; i < 256; i++) sbox[i] = (byte) i;
        byte[] seed = hmac("HmacSHA256", key, label.getBytes(StandardCharsets.UTF_8));
        long st = readBeLong(seed, 0) ^ readBeLong(seed, 16);
        try
        {
            for (int i = 255; i > 0; i--)
            {
                st = splitMix64Next(st ^ seed[i & 31]);
                int j = (int) Long.remainderUnsigned(st, i + 1L);
                byte t = sbox[i]; sbox[i] = sbox[j]; sbox[j] = t;
            }
            return sbox;
        } finally
        {
            wipe(seed);
        }
    }

    // -------------------------------------------------------------------------
    // Helpers (pure JDK)
    // -------------------------------------------------------------------------

    private static final byte[] readEntry(Class<?> anchor, String entry)
    {
        String clean = entry.startsWith("/") ? entry.substring(1) : entry;
        ClassLoader[] cls = {
            boot_Stage0.class.getClassLoader(),
            anchor != null ? anchor.getClassLoader() : null
        };
        for (ClassLoader cl : cls)
        {
            if (cl == null) continue;
            try (InputStream in = cl.getResourceAsStream(clean))
            {
                if (in != null) return in.readAllBytes();
            } catch (Throwable ignored) {}
        }
        try
        {
            Path jar = resolveJar(anchor != null ? anchor : boot_Stage0.class);
            if (jar != null && Files.isRegularFile(jar))
            {
                try (ZipFile zf = new ZipFile(jar.toFile()))
                {
                    ZipEntry ze = zf.getEntry(clean);
                    if (ze != null)
                    {
                        try (InputStream in = zf.getInputStream(ze))
                        {
                            return in.readAllBytes();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static final Path resolveJar(Class<?> anchor)
    {
        try
        {
            CodeSource cs = anchor.getProtectionDomain().getCodeSource();
            if (cs == null || cs.getLocation() == null) return null;
            String raw = cs.getLocation().toString();
            if (raw.startsWith("union:")) raw = raw.substring(6);
            int bang = raw.indexOf('!');
            if (bang > 0) raw = raw.substring(0, bang);
            int pct = raw.indexOf('%');
            if (pct > 0 && raw.indexOf('/', pct) < 0)
            {
                int cut = raw.lastIndexOf(".jar");
                if (cut > 0) raw = raw.substring(0, cut + 4);
            }
            if (raw.startsWith("file:"))
            {
                return Path.of(new URI(raw)).toAbsolutePath().normalize();
            }
            if (raw.startsWith("/") && raw.length() > 2 && raw.charAt(2) == ':')
            {
                raw = raw.substring(1);
            }
            raw = java.net.URLDecoder.decode(raw, StandardCharsets.UTF_8);
            return Path.of(raw).toAbsolutePath().normalize();
        } catch (Throwable ignored)
        {
            return null;
        }
    }

    private static final byte[] gunzip(byte[] gz) throws Exception
    {
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(gz));
             ByteArrayOutputStream bos = new ByteArrayOutputStream(gz.length * 2))
        {
            byte[] buf = new byte[4096];
            int r;
            while ((r = gis.read(buf)) >= 0) bos.write(buf, 0, r);
            return bos.toByteArray();
        }
    }

    private static final byte[] hmac(String alg, byte[] key, byte[] msg) throws Exception
    {
        Mac mac = Mac.getInstance(alg);
        mac.init(new SecretKeySpec(key, alg));
        return mac.doFinal(msg);
    }

    private static final byte[] buildAad(String prefix, byte[] tag)
    {
        byte[] p = prefix.getBytes(StandardCharsets.UTF_8);
        return concat(p, tag);
    }

    private static final byte[] concat(byte[] a, byte[] b)
    {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static final int indexOfTag(byte[] buf, int from, byte[] tag)
    {
        outer:
        for (int i = from; i <= buf.length - tag.length; i++)
        {
            for (int j = 0; j < tag.length; j++)
            {
                if (buf[i + j] != tag[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static final long splitMix64Next(long x)
    {
        long z = x + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static final int readBeInt(byte[] b, int off)
    {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    private static final long readBeLong(byte[] b, int off)
    {
        return (((long) readBeInt(b, off)) << 32) | (readBeInt(b, off + 4) & 0xFFFFFFFFL);
    }

    private static final void writeBeLong(byte[] b, int off, long v)
    {
        for (int i = 0; i < 8; i++) b[off + i] = (byte) ((v >>> (56 - i * 8)) & 0xFFL);
    }

    private static final void wipe(byte[] b)
    {
        if (b != null) Arrays.fill(b, (byte) 0);
    }
}
