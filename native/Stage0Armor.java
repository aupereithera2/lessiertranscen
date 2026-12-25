import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.GZIPOutputStream;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Build-time mirror of {@code boot_Stage0} (5-layer heterogeneous armored encryptor for
 * {@code boot_DirectMemory*.class}, zero {@code Unsafe}, zero {@code VarHandle}, zero JNI).
 */
public final class Stage0Armor {
    private static final byte[] ARMOR_TAG = { 0x4C, 0x54, 0x44, 0x4D }; // "LTDM"
    private static final int PBKDF2_ITERS = 10000;
    private static final int PERM_BLOCK = 256;
    private static final SecureRandom RNG = new SecureRandom();

    private Stage0Armor() {}

    public static byte[] sealDirectMemoryRaw(Map<String, byte[]> classMap, byte[] stage0ClassBytes) throws Exception {
        byte[] manifest = buildManifest(classMap);
        byte[] gz = gzip(manifest);
        byte[] salt = new byte[32];
        byte[] headerTag = new byte[16];
        RNG.nextBytes(salt);
        RNG.nextBytes(headerTag);

        byte[] master = deriveMasterSeed(stage0ClassBytes, salt, headerTag);
        byte[][] roundKeys = expandRoundKeyTree(master, salt, headerTag);
        Arrays.fill(master, (byte) 0);

        byte[] ch1 = rand32();
        byte[] ch2 = rand32();
        byte[] ch3 = rand32();
        byte[] ch4 = rand32();

        // Layer 1: 16-round dynamic CBC Feistel + dynamic S-box
        byte[] k1 = deriveLayerKey4(roundKeys[0], roundKeys[1], roundKeys[2], roundKeys[3], ch1, "L1");
        byte[] ct1 = layer1Encrypt(gz, k1);
        Arrays.fill(k1, (byte) 0);

        // Layer 2: 20-round ChaCha-like ARX stream + dynamic block permutation
        byte[] l2Plain = concat(ch1, ct1);
        byte[] k2 = deriveLayerKey4(roundKeys[4], roundKeys[5], roundKeys[6], roundKeys[7], ch2, "L2");
        byte[] ct2 = layer2Encrypt(l2Plain, k2);
        Arrays.fill(k2, (byte) 0);

        // Layer 3: AES-256-GCM #1
        byte[] l3Plain = concat(ch2, ct2);
        byte[] k3 = deriveLayerKey(roundKeys[8], roundKeys[9], roundKeys[15], ch3, headerTag, "L3");
        byte[] ct3 = aesGcmEncrypt(l3Plain, k3, concat("S0-L3-AES:".getBytes(StandardCharsets.UTF_8), headerTag));
        Arrays.fill(k3, (byte) 0);

        // Layer 4: Encrypt-then-MAC AES-256-CBC + HMAC-SHA512
        byte[] l4Plain = concat(ch3, ct3);
        byte[] k4Pair = deriveLayerKey64(roundKeys[10], roundKeys[11], roundKeys[12], ch4, headerTag, "L4");
        byte[] ct4 = aesCbcHmacEncrypt(l4Plain, k4Pair, headerTag);
        Arrays.fill(k4Pair, (byte) 0);

        // Layer 5: AES-256-GCM #2
        byte[] l5Plain = concat(ch4, ct4);
        byte[] k5 = deriveLayerKey(roundKeys[13], roundKeys[14], roundKeys[15], salt, headerTag, "L5");
        byte[] ct5 = aesGcmEncrypt(l5Plain, k5, concat("S0-L5-ARMOR:".getBytes(StandardCharsets.UTF_8), headerTag));
        Arrays.fill(k5, (byte) 0);

        ByteArrayOutputStream out = new ByteArrayOutputStream(64 + ct5.length);
        out.write(ARMOR_TAG);
        out.write(salt);
        out.write(headerTag);
        writeBeInt(out, ct5.length);
        out.write(ct5);
        return out.toByteArray();
    }

    public static byte[] sealDirectMemory(Map<String, byte[]> classMap, byte[] stage0ClassBytes) throws Exception {
        byte[] raw = sealDirectMemoryRaw(classMap, stage0ClassBytes);
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 + raw.length);
        out.write(PackNative.validPngHeader());
        out.write(raw);
        return out.toByteArray();
    }

    private static byte[] buildManifest(Map<String, byte[]> classMap) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeBeInt(body, classMap.size());
        for (Map.Entry<String, byte[]> e : classMap.entrySet()) {
            byte[] nb = e.getKey().getBytes(StandardCharsets.UTF_8);
            byte[] cb = e.getValue();
            CRC32 crc = new CRC32();
            crc.update(cb);
            writeBeInt(body, nb.length);
            body.write(nb);
            writeBeInt(body, (int) crc.getValue());
            writeBeInt(body, cb.length);
            body.write(cb);
        }
        byte[] bodyBytes = body.toByteArray();
        byte[] sha512 = MessageDigest.getInstance("SHA-512").digest(bodyBytes);
        return concat(sha512, bodyBytes);
    }

    private static byte[] synthesizeAlgebraicSeed() {
        byte[] out = new byte[96];
        int q = 13;
        for (int i = 0; i < 24; i++) {
            q = (q * q + 17 * (i + 3)) % 257;
            out[i] = (byte) ((q ^ (i * 0x5D)) & 0xFF);
        }
        long c = 0x5A17E3B9L;
        for (int i = 0; i < 24; i++) {
            c = ((c & 1L) == 0L) ? (c >>> 1) ^ 0xA3C59L : (c * 3L + 1L) ^ 0x9E3779B9L;
            out[24 + i] = (byte) ((c >>> ((i & 3) * 8)) ^ (c >>> 21));
        }
        int lfsr = 0xACE1BEEF;
        for (int i = 0; i < 24; i++) {
            int lsb = lfsr & 1;
            lfsr >>>= 1;
            if (lsb != 0) lfsr ^= 0xD0000001;
            out[48 + i] = (byte) ((lfsr ^ (lfsr >>> 13) ^ (i * 31)) & 0xFF);
        }
        long sm = 0x6A09E667F3BCC908L;
        for (int i = 0; i < 24; i += 8) {
            sm += 0x9E3779B97F4A7C15L;
            long z = sm;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            z = z ^ (z >>> 31);
            for (int b = 0; b < 8; b++) {
                out[72 + i + b] = (byte) ((z >>> (56 - b * 8)) & 0xFFL);
            }
        }
        return out;
    }

    private static byte[] deriveMasterSeed(byte[] selfBytes, byte[] salt, byte[] headerTag) throws Exception {
        byte[] selfHash = MessageDigest.getInstance("SHA-512").digest(selfBytes);
        byte[] algSeed = synthesizeAlgebraicSeed();
        MessageDigest md = MessageDigest.getInstance("SHA-512");
        md.update(algSeed);
        md.update(selfHash);
        md.update("x64|17|\\|net.minecraftforge.lessiertranscen.boot_Stage0".getBytes(StandardCharsets.UTF_8));
        byte[] digest = md.digest();
        char[] pass = new char[digest.length * 2];
        char[] hex = "0123456789abcdef".toCharArray();
        for (int i = 0; i < digest.length; i++) {
            int v = digest[i] & 0xFF;
            pass[i * 2] = hex[v >>> 4];
            pass[i * 2 + 1] = hex[v & 0x0F];
        }
        byte[] pbkdfSalt = concat(salt, headerTag);
        PBEKeySpec spec = new PBEKeySpec(pass, pbkdfSalt, PBKDF2_ITERS, 512);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static byte[][] expandRoundKeyTree(byte[] master, byte[] salt, byte[] headerTag) throws Exception {
        byte[][] out = new byte[16][];
        byte[] rootL = hmac("HmacSHA512", master, concat(salt, "TREE-L".getBytes(StandardCharsets.UTF_8)));
        byte[] rootR = hmac("HmacSHA512", master, concat(headerTag, "TREE-R".getBytes(StandardCharsets.UTF_8)));
        for (int i = 0; i < 4; i++) {
            byte[] bL = hmac("HmacSHA512", rootL, new byte[]{ (byte) (0xA0 + i), (byte) (i * 19 + 7) });
            byte[] bR = hmac("HmacSHA512", rootR, new byte[]{ (byte) (0xC0 + i), (byte) (i * 23 + 11) });
            out[i * 2] = hmac("HmacSHA256", bL, new byte[]{ (byte) i, 0x11, 0x22 });
            out[i * 2 + 1] = hmac("HmacSHA256", bL, new byte[]{ (byte) i, 0x33, 0x44 });
            out[8 + i * 2] = hmac("HmacSHA256", bR, new byte[]{ (byte) i, 0x55, 0x66 });
            out[8 + i * 2 + 1] = hmac("HmacSHA256", bR, new byte[]{ (byte) i, 0x77, (byte) 0x88 });
        }
        return out;
    }

    private static byte[] deriveLayerKey(byte[] kA, byte[] kB, byte[] kC, byte[] m1, byte[] m2, String label) throws Exception {
        byte[] acc = hmac("HmacSHA256", kA, label.getBytes(StandardCharsets.UTF_8));
        byte[] s1 = hmac("HmacSHA256", kB, concat(acc, m1));
        return hmac("HmacSHA256", kC, concat(s1, m2));
    }

    private static byte[] deriveLayerKey4(byte[] kA, byte[] kB, byte[] kC, byte[] kD, byte[] chain, String label) throws Exception {
        byte[] acc = hmac("HmacSHA256", kA, concat(chain, label.getBytes(StandardCharsets.UTF_8)));
        byte[] s1 = hmac("HmacSHA256", kB, acc);
        byte[] s2 = hmac("HmacSHA256", kC, s1);
        return hmac("HmacSHA256", kD, s2);
    }

    private static byte[] deriveLayerKey64(byte[] kA, byte[] kB, byte[] kC, byte[] chain, byte[] headerTag, String label) throws Exception {
        byte[] t = hmac("HmacSHA512", kA, concat(chain, label.getBytes(StandardCharsets.UTF_8)));
        byte[] t2 = hmac("HmacSHA512", kB, concat(t, headerTag));
        return hmac("HmacSHA512", kC, t2);
    }

    private static byte[] aesGcmEncrypt(byte[] plain, byte[] key, byte[] aad) throws Exception {
        byte[] nonce = new byte[12];
        RNG.nextBytes(nonce);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(aad);
        byte[] ct = c.doFinal(plain);
        return concat(nonce, ct);
    }

    private static byte[] aesCbcHmacEncrypt(byte[] plain, byte[] key64, byte[] headerTag) throws Exception {
        byte[] encKey = Arrays.copyOfRange(key64, 0, 32);
        byte[] macKey = Arrays.copyOfRange(key64, 32, 64);
        byte[] iv = new byte[16];
        RNG.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encKey, "AES"), new IvParameterSpec(iv));
        byte[] ct = c.doFinal(plain);
        Mac h = Mac.getInstance("HmacSHA512");
        h.init(new SecretKeySpec(macKey, "HmacSHA512"));
        h.update(headerTag);
        h.update(iv);
        h.update(ct);
        byte[] mac = h.doFinal();
        return concat(concat(iv, ct), mac);
    }

    private static byte[] layer2Encrypt(byte[] input, byte[] key) throws Exception {
        byte[] out = Arrays.copyOf(input, input.length);
        arxStreamXor(out, key);
        byte[] sbox = buildDynamicSbox(key, "L2-PERM");
        int[] perm = new int[PERM_BLOCK];
        byte[] tmp = new byte[PERM_BLOCK];
        for (int off = 0; off < out.length; off += PERM_BLOCK) {
            int len = Math.min(PERM_BLOCK, out.length - off);
            if (len < 2) break;
            buildBlockPerm(perm, len, sbox, key, off / PERM_BLOCK);
            for (int i = 0; i < len; i++) tmp[i] = out[off + perm[i]];
            System.arraycopy(tmp, 0, out, off, len);
        }
        return out;
    }

    private static void buildBlockPerm(int[] perm, int len, byte[] sbox, byte[] key, int blockIdx) {
        for (int i = 0; i < len; i++) perm[i] = i;
        long st = ((long) blockIdx * 0x9E3779B97F4A7C15L) ^ readBeLong(key, 0) ^ readBeLong(key, 16);
        for (int i = len - 1; i > 0; i--) {
            st = splitMix64Next(st ^ (sbox[i & 0xFF] & 0xFFL));
            int j = (int) Long.remainderUnsigned(st, i + 1L);
            int t = perm[i]; perm[i] = perm[j]; perm[j] = t;
        }
    }

    private static void arxStreamXor(byte[] data, byte[] key) {
        int[] state = new int[16];
        int[] work = new int[16];
        byte[] block = new byte[64];
        int pos = 0, ctr = 0;
        while (pos < data.length) {
            state[0] = 0x61707865; state[1] = 0x3320646E; state[2] = 0x79622D32; state[3] = 0x6B206574;
            for (int i = 0; i < 8; i++) state[4 + i] = readBeInt(key, i * 4);
            state[12] = ctr++;
            state[13] = 0x5A3C96E1 ^ state[4];
            state[14] = 0x1F83D9AB ^ state[7];
            state[15] = 0x5BE0CD19 ^ state[11];
            System.arraycopy(state, 0, work, 0, 16);
            for (int r = 0; r < 10; r++) {
                qr(work, 0, 4, 8, 12); qr(work, 1, 5, 9, 13); qr(work, 2, 6, 10, 14); qr(work, 3, 7, 11, 15);
                qr(work, 0, 5, 10, 15); qr(work, 1, 6, 11, 12); qr(work, 2, 7, 8, 13); qr(work, 3, 4, 9, 14);
            }
            for (int i = 0; i < 16; i++) {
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
    }

    private static void qr(int[] x, int a, int b, int c, int d) {
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] ^ x[a], 16);
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] ^ x[c], 12);
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] ^ x[a], 8);
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] ^ x[c], 7);
    }

    private static byte[] layer1Encrypt(byte[] plain, byte[] key) throws Exception {
        byte[] sbox = buildDynamicSbox(key, "L1-SBOX");
        int[] sk = buildFeistelSubkeys(key, sbox);
        int paddedLen = ((4 + plain.length) + 7) & ~7;
        byte[] padded = new byte[paddedLen];
        writeBeInt(padded, 0, plain.length);
        System.arraycopy(plain, 0, padded, 4, plain.length);
        byte[] ct = new byte[paddedLen];
        long prevBlock = readBeLong(key, 8) ^ readBeLong(key, 24);
        for (int off = 0; off < paddedLen; off += 8) {
            long p = readBeLong(padded, off) ^ prevBlock;
            long c = feistelEncryptBlock(p, sk, sbox);
            writeBeLong(ct, off, c);
            prevBlock = c;
        }
        return ct;
    }

    private static int[] buildFeistelSubkeys(byte[] key, byte[] sbox) {
        int[] sk = new int[64];
        long st = readBeLong(key, 0) ^ Long.rotateLeft(readBeLong(key, 16), 17);
        for (int i = 0; i < 64; i++) {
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

    private static long feistelEncryptBlock(long block, int[] sk, byte[] sbox) {
        int L = (int) (block >>> 32);
        int R = (int) block;
        for (int r = 0; r < 16; r++) {
            int newR = L ^ feistelF(R, sk[r * 2], sk[r * 2 + 1], sbox);
            L = R;
            R = newR;
        }
        return (((long) L) << 32) | (R & 0xFFFFFFFFL);
    }

    private static int feistelF(int x, int k1, int k2, byte[] sbox) {
        int v = x ^ k1;
        int b0 = sbox[v & 0xFF] & 0xFF;
        int b1 = sbox[(v >>> 8) & 0xFF] & 0xFF;
        int b2 = sbox[(v >>> 16) & 0xFF] & 0xFF;
        int b3 = sbox[(v >>> 24) & 0xFF] & 0xFF;
        int s = b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
        return Integer.rotateLeft(s + k2, 11) ^ Integer.rotateRight(s ^ k1, 7);
    }

    private static byte[] buildDynamicSbox(byte[] key, String label) throws Exception {
        byte[] sbox = new byte[256];
        for (int i = 0; i < 256; i++) sbox[i] = (byte) i;
        byte[] seed = hmac("HmacSHA256", key, label.getBytes(StandardCharsets.UTF_8));
        long st = readBeLong(seed, 0) ^ readBeLong(seed, 16);
        for (int i = 255; i > 0; i--) {
            st = splitMix64Next(st ^ seed[i & 31]);
            int j = (int) Long.remainderUnsigned(st, i + 1L);
            byte t = sbox[i]; sbox[i] = sbox[j]; sbox[j] = t;
        }
        return sbox;
    }

    private static byte[] gzip(byte[] plain) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(plain.length);
        try (GZIPOutputStream gos = new GZIPOutputStream(bos)) {
            gos.write(plain);
        }
        return bos.toByteArray();
    }

    private static byte[] hmac(String alg, byte[] key, byte[] msg) throws Exception {
        Mac mac = Mac.getInstance(alg);
        mac.init(new SecretKeySpec(key, alg));
        return mac.doFinal(msg);
    }

    private static byte[] rand32() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return b;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static long splitMix64Next(long x) {
        long z = x + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static int readBeInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    private static long readBeLong(byte[] b, int off) {
        return (((long) readBeInt(b, off)) << 32) | (readBeInt(b, off + 4) & 0xFFFFFFFFL);
    }

    private static void writeBeInt(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeBeInt(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24); b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8); b[off + 3] = (byte) v;
    }

    private static void writeBeLong(byte[] b, int off, long v) {
        for (int i = 0; i < 8; i++) b[off + i] = (byte) ((v >>> (56 - i * 8)) & 0xFFL);
    }
}
