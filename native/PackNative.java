import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class PackNative {
    private static final byte[] VALID_1X1_PNG = {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89,
        0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
        0x78, (byte) 0x9C, 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
        0x0D, 0x0A, 0x2D, (byte) 0xB4,
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82
    };
    private static final byte[] ENVELOPE_TAG = { 0x4C, 0x54, 0x50, 0x4E };
    private static final byte[] LOCK_SALT = "LT-SELF-LOCK-V1-PNG-AES256-GCM!!".getBytes(StandardCharsets.UTF_8);
    private static final byte[] INNER_VAULT_SALT = "LT-RES-VAULT-INNER-L1-AES256GCM!".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SUPER_LOCK_SALT = "LT-SUPER-LOCK-V3-6DIM-AES256GCM!".getBytes(StandardCharsets.UTF_8);

    public static byte[] validPngHeader() {
        return VALID_1X1_PNG.clone();
    }

    private static void putBeInt(MessageDigest md, int v) {
        md.update(new byte[] {
            (byte) ((v >>> 24) & 0xFF),
            (byte) ((v >>> 16) & 0xFF),
            (byte) ((v >>> 8) & 0xFF),
            (byte) (v & 0xFF)
        });
    }

    private static void putBeLong(MessageDigest md, long v) {
        md.update(new byte[] {
            (byte) ((v >>> 56) & 0xFFL),
            (byte) ((v >>> 48) & 0xFFL),
            (byte) ((v >>> 40) & 0xFFL),
            (byte) ((v >>> 32) & 0xFFL),
            (byte) ((v >>> 24) & 0xFFL),
            (byte) ((v >>> 16) & 0xFFL),
            (byte) ((v >>> 8) & 0xFFL),
            (byte) (v & 0xFFL)
        });
    }

    private static byte[] deriveExpectedSelfLockKey() throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update("jdk.internal.misc.Unsafe".getBytes(StandardCharsets.UTF_8));
        md.update("null".getBytes(StandardCharsets.UTF_8));
        putBeInt(md, 8);
        putBeInt(md, 1);
        putBeInt(md, 4);
        putBeInt(md, 8);

        long[] cs = {
            0x51A7C3E9B24D80F1L,
            0x9E3779B97F4A7C15L,
            0xC6A4A7935BD1E995L,
            0xBF58476D1CE4E5B9L
        };
        for (int i = 0; i < 4; i++) {
            long mixed = Long.rotateLeft(cs[i] ^ (0x94D049BB133111EBL * (i + 1L)), 13 + i * 7)
                    + 0x2545F4914F6CDD1DL;
            putBeLong(md, mixed);
        }

        putBeLong(md, 0L);
        putBeLong(md, 0xA4093822299F31D0L);
        putBeInt(md, 0x13198A2E);
        putBeInt(md, 0x13198A2E + 0x03707344);

        md.update(LOCK_SALT);
        return md.digest();
    }

    private static byte[] deriveExpectedInnerVaultKey() throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update("jdk.internal.misc.Unsafe".getBytes(StandardCharsets.UTF_8));
        putBeInt(md, 8);
        long[] cs = {
            0xD1B54A32D192ED03L,
            0x6A09E667F3BCC908L,
            0xBB67AE8584CAA73BL,
            0x3C6EF372FE94F82BL
        };
        for (int i = 0; i < 4; i++) {
            long mixed = Long.rotateRight(cs[i] + (0xA0761D6478BD642FL * (i + 3L)), 9 + i * 11)
                    ^ 0xE7037ED1A0B428DBL;
            putBeLong(md, mixed);
        }
        md.update(INNER_VAULT_SALT);
        return md.digest();
    }

    private static int u16le(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }

    private static int u32le(byte[] b, int o) {
        return (b[o] & 0xFF)
                | ((b[o + 1] & 0xFF) << 8)
                | ((b[o + 2] & 0xFF) << 16)
                | ((b[o + 3] & 0xFF) << 24);
    }

    public static byte[] computeDllTextSha256(Path dllPath) throws Exception {
        byte[] pe = Files.readAllBytes(dllPath);
        if (pe.length < 0x200 || u16le(pe, 0) != 0x5A4D) {
            throw new IllegalStateException("Invalid PE header in " + dllPath);
        }
        int lfanew = u32le(pe, 0x3C);
        if (u32le(pe, lfanew) != 0x00004550) {
            throw new IllegalStateException("Invalid NT signature in " + dllPath);
        }
        int numSec = u16le(pe, lfanew + 6);
        int optSz = u16le(pe, lfanew + 20);
        int secOff = lfanew + 24 + optSz;
        for (int i = 0; i < numSec; i++, secOff += 40) {
            if (pe[secOff] == '.' && pe[secOff + 1] == 't' && pe[secOff + 2] == 'e'
                    && pe[secOff + 3] == 'x' && pe[secOff + 4] == 't' && pe[secOff + 5] == 0) {
                int virtSize = u32le(pe, secOff + 8);
                int rawSize = u32le(pe, secOff + 16);
                int rawPtr = u32le(pe, secOff + 20);
                int hashLen = Math.min(virtSize, rawSize);
                if (hashLen < 64 || rawPtr + hashLen > pe.length) {
                    throw new IllegalStateException("Invalid .text bounds in " + dllPath);
                }
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update(pe, rawPtr, hashLen);
                return md.digest();
            }
        }
        throw new IllegalStateException("Missing .text section in " + dllPath);
    }

    public static byte[] deriveExpectedSuperLockKey(byte[] dllTextSha256) throws Exception {
        if (dllTextSha256 == null || dllTextSha256.length != 32) {
            throw new IllegalArgumentException("Expected 32-byte .text SHA-256");
        }
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(deriveExpectedSelfLockKey());
        putBeInt(md, 0x00003FFF);
        putBeInt(md, 0x00005A3C);
        long nativePong = Long.rotateLeft(0x5A93E1C47B28D60FL * 0x9E3779B97F4A7C15L, 27) ^ 0xBF58476D1CE4E5B9L;
        putBeLong(md, nativePong);
        md.update(dllTextSha256);
        putBeInt(md, 0);
        putBeInt(md, 0);
        long javaPong = Long.rotateLeft(0x3C71A9E52D84F603L * 0x94D049BB133111EBL, 19) ^ 0xD1B54A32D192ED03L;
        putBeLong(md, javaPong);
        md.update(SUPER_LOCK_SALT);
        return md.digest();
    }

    public static byte[] sealSuperDoubleLayerBytes(byte[] plain, String aadLabel, byte[] superKey) throws Exception {
        byte[] innerKey = deriveExpectedInnerVaultKey();
        byte[] nonce1 = new byte[12];
        RNG.nextBytes(nonce1);
        Cipher c1 = Cipher.getInstance("AES/GCM/NoPadding");
        c1.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(innerKey, "AES"), new GCMParameterSpec(128, nonce1));
        c1.updateAAD(("L1:" + aadLabel).getBytes(StandardCharsets.UTF_8));
        byte[] ct1 = c1.doFinal(plain);
        byte[] layer1 = new byte[12 + ct1.length];
        System.arraycopy(nonce1, 0, layer1, 0, 12);
        System.arraycopy(ct1, 0, layer1, 12, ct1.length);

        byte[] nonce2 = new byte[12];
        RNG.nextBytes(nonce2);
        Cipher c2 = Cipher.getInstance("AES/GCM/NoPadding");
        c2.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(superKey, "AES"), new GCMParameterSpec(128, nonce2));
        c2.updateAAD(("L2:" + aadLabel).getBytes(StandardCharsets.UTF_8));
        byte[] ct2 = c2.doFinal(layer1);
        byte[] layer2 = new byte[12 + ct2.length];
        System.arraycopy(nonce2, 0, layer2, 0, 12);
        System.arraycopy(ct2, 0, layer2, 12, ct2.length);
        return layer2;
    }

    public static byte[] sealDoubleLayerBytes(byte[] plain, String aadLabel) throws Exception {
        return sealSuperDoubleLayerBytes(plain, aadLabel, deriveExpectedSelfLockKey());
    }

    private static final SecureRandom RNG = new SecureRandom();

    public static byte[] sealPngWithKey(byte[] plain, String aadLabel, byte[] key) throws Exception {
        byte[] nonce = new byte[12];
        RNG.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(aadLabel.getBytes(StandardCharsets.UTF_8));
        byte[] cipherAndTag = cipher.doFinal(plain);

        int len = cipherAndTag.length;
        byte[] out = new byte[VALID_1X1_PNG.length + ENVELOPE_TAG.length + 12 + 4 + len];
        int p = 0;
        System.arraycopy(VALID_1X1_PNG, 0, out, p, VALID_1X1_PNG.length);
        p += VALID_1X1_PNG.length;
        System.arraycopy(ENVELOPE_TAG, 0, out, p, ENVELOPE_TAG.length);
        p += ENVELOPE_TAG.length;
        System.arraycopy(nonce, 0, out, p, 12);
        p += 12;
        out[p++] = (byte) ((len >>> 24) & 0xFF);
        out[p++] = (byte) ((len >>> 16) & 0xFF);
        out[p++] = (byte) ((len >>> 8) & 0xFF);
        out[p++] = (byte) (len & 0xFF);
        System.arraycopy(cipherAndTag, 0, out, p, len);
        return out;
    }

    public static byte[] sealPngBytes(byte[] plain, String aadLabel) throws Exception {
        return sealPngWithKey(plain, aadLabel, deriveExpectedSelfLockKey());
    }

    private static void sealPng(Path input, Path output, String aadLabel) throws Exception {
        byte[] plain = Files.readAllBytes(input);
        byte[] out = sealPngBytes(plain, aadLabel);
        Files.createDirectories(output.getParent());
        Files.write(output, out);
        System.out.println("Native payload PNG-sealed: " + input.getFileName() + " (" + plain.length + " -> " + out.length + " bytes)");
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path legacy = root.resolve("build/generated/native/META-INF/native/transcen-vitals.bin");
        Files.deleteIfExists(legacy);
        Path outPng = root.resolve("build/generated/native/assets/lessiertranscen/textures/atlas/vitals_layer.png");
        sealPng(root.resolve("build/native/transcen-vitals.dll"), outPng, "transcen-vitals.dll");
    }
}
