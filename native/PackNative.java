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
    private static final byte[] SUFFIX_TAG = { 0x4C, 0x54, 0x4B, 0x53 };
    private static final byte[] CONTAINER_TAG = { 0x4C, 0x54, 0x50, 0x4B }; // "LTPK"
    private static final byte[] LOCK_SALT = "LT-SELF-LOCK-V2-DM-AES256-GCM!!!".getBytes(StandardCharsets.UTF_8);
    private static final byte[] INNER_VAULT_SALT = "LT-RES-VAULT-INNER-L2-AES256GCM!".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SUPER_LOCK_SALT = "LT-SUPER-LOCK-V4-FORGE-AES256GCM".getBytes(StandardCharsets.UTF_8);
    private static final String KEY_SUFFIX_PLAIN = "36248284296";
    private static final String KEY_SUFFIX_PASS = "想代注册?闪电旋风劈!";
    private static final String KEY_SUFFIX_AAD = "LT-KEY-SUFFIX-V1";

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
        md.update("net.minecraftforge.lessiertranscen.boot_DirectMemory".getBytes(StandardCharsets.UTF_8));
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
        md.update("net.minecraftforge.lessiertranscen.boot_DirectMemory".getBytes(StandardCharsets.UTF_8));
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
        return computeDllTextSha256(Files.readAllBytes(dllPath));
    }

    public static byte[] computeDllTextSha256(byte[] pe) throws Exception {
        if (pe == null || pe.length < 0x200 || u16le(pe, 0) != 0x5A4D) {
            throw new IllegalStateException("Invalid PE header");
        }
        int lfanew = u32le(pe, 0x3C);
        if (u32le(pe, lfanew) != 0x00004550) {
            throw new IllegalStateException("Invalid NT signature");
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
                    throw new IllegalStateException("Invalid .text bounds");
                }
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update(pe, rawPtr, hashLen);
                return md.digest();
            }
        }
        throw new IllegalStateException("Missing .text section");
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
        putBeInt(md, 0x0000007F);
        md.update(SUPER_LOCK_SALT);
        md.update(KEY_SUFFIX_PLAIN.getBytes(StandardCharsets.UTF_8));
        return md.digest();
    }

    public static byte[] sealOuterStage0Section(byte[] stage0Bytes, byte[] modEntryBytes, byte[] iwpBytes) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(modEntryBytes);
        md.update(iwpBytes);
        md.update("LT-S0-OUTER-V1".getBytes(StandardCharsets.UTF_8));
        byte[] key = md.digest();
        byte[] nonce = new byte[12];
        RNG.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD("LT-S0-CLS".getBytes(StandardCharsets.UTF_8));
        byte[] ct = cipher.doFinal(stage0Bytes);
        byte[] out = new byte[12 + ct.length];
        System.arraycopy(nonce, 0, out, 0, 12);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    public static byte[] sealKeySuffixBlob() throws Exception {
        byte[] passKey = MessageDigest.getInstance("SHA-256").digest(KEY_SUFFIX_PASS.getBytes(StandardCharsets.UTF_8));
        byte[] nonce = new byte[12];
        RNG.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(passKey, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(KEY_SUFFIX_AAD.getBytes(StandardCharsets.UTF_8));
        byte[] ct = cipher.doFinal(KEY_SUFFIX_PLAIN.getBytes(StandardCharsets.UTF_8));
        byte[] blob = new byte[12 + ct.length];
        System.arraycopy(nonce, 0, blob, 0, 12);
        System.arraycopy(ct, 0, blob, 12, ct.length);
        return blob;
    }

    public static byte[] sealKeySuffixPng() throws Exception {
        byte[] blob = sealKeySuffixBlob();
        byte[] out = new byte[VALID_1X1_PNG.length + SUFFIX_TAG.length + 4 + blob.length];
        int p = 0;
        System.arraycopy(VALID_1X1_PNG, 0, out, p, VALID_1X1_PNG.length);
        p += VALID_1X1_PNG.length;
        System.arraycopy(SUFFIX_TAG, 0, out, p, SUFFIX_TAG.length);
        p += SUFFIX_TAG.length;
        out[p++] = (byte) ((blob.length >>> 24) & 0xFF);
        out[p++] = (byte) ((blob.length >>> 16) & 0xFF);
        out[p++] = (byte) ((blob.length >>> 8) & 0xFF);
        out[p++] = (byte) (blob.length & 0xFF);
        System.arraycopy(blob, 0, out, p, blob.length);
        return out;
    }

    private static void writeBeU16(java.io.ByteArrayOutputStream out, int v) {
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeBeU32(java.io.ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static byte[] gzipBytes(byte[] raw) throws Exception {
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream(raw.length / 2 + 64);
        try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(baos)) {
            gz.write(raw);
        }
        return baos.toByteArray();
    }

    /** Stage 1 (locked by kBoot / boot_DirectMemory): masked native DLL + Stage-1 bootstrap classes. */
    public static byte[] sealStage1Bundle(Path dllPath, java.util.Map<String, byte[]> stage1Classes) throws Exception {
        return sealStage1BundleBytes(Files.readAllBytes(dllPath), stage1Classes);
    }

    public static byte[] sealStage1BundleBytes(byte[] plainDll, java.util.Map<String, byte[]> stage1Classes) throws Exception {
        byte[] maskedDll = new byte[plainDll.length];
        for (int i = 0; i < plainDll.length; i++) {
            maskedDll[i] = (byte) (plainDll[i] ^ peMaskByte(i));
        }
        java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream(maskedDll.length + 256 * 1024);
        writeBeU32(body, maskedDll.length);
        body.write(maskedDll);
        writeBeU32(body, stage1Classes.size());
        for (java.util.Map.Entry<String, byte[]> e : stage1Classes.entrySet()) {
            byte[] nb = e.getKey().getBytes(StandardCharsets.UTF_8);
            byte[] cb = e.getValue();
            writeBeU16(body, nb.length);
            body.write(nb);
            writeBeU32(body, cb.length);
            body.write(cb);
        }
        byte[] gz = gzipBytes(body.toByteArray());
        byte[] key = deriveExpectedSelfLockKey();
        byte[] nonce = new byte[12];
        RNG.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD("LT-STAGE1-V1".getBytes(StandardCharsets.UTF_8));
        byte[] ct = cipher.doFinal(gz);
        byte[] out = new byte[12 + ct.length];
        System.arraycopy(nonce, 0, out, 0, 12);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    /** Stage 2 (locked by SuperLockKey + InnerVaultKey): all mod classes, hidden entities, resources, unlinkSpec, metaSpec. */
    public static byte[] sealStage2Archive(
            java.util.Map<String, byte[]> modClasses,
            java.util.Map<String, byte[]> hiddenClasses,
            java.util.Map<String, byte[]> vaultResources,
            String unlinkSpec,
            String metaSpec,
            byte[] superKey) throws Exception {
        java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream(2 * 1024 * 1024);
        writeBeU32(body, modClasses.size());
        for (java.util.Map.Entry<String, byte[]> e : modClasses.entrySet()) {
            byte[] nb = e.getKey().getBytes(StandardCharsets.UTF_8);
            byte[] cb = e.getValue();
            writeBeU16(body, nb.length);
            body.write(nb);
            writeBeU32(body, cb.length);
            body.write(cb);
        }
        writeBeU32(body, hiddenClasses.size());
        for (java.util.Map.Entry<String, byte[]> e : hiddenClasses.entrySet()) {
            byte[] nb = e.getKey().getBytes(StandardCharsets.UTF_8);
            byte[] cb = e.getValue();
            writeBeU16(body, nb.length);
            body.write(nb);
            writeBeU32(body, cb.length);
            body.write(cb);
        }
        writeBeU32(body, vaultResources.size());
        for (java.util.Map.Entry<String, byte[]> e : vaultResources.entrySet()) {
            byte[] pb = e.getKey().getBytes(StandardCharsets.UTF_8);
            byte[] db = e.getValue();
            writeBeU16(body, pb.length);
            body.write(pb);
            writeBeU32(body, db.length);
            body.write(db);
        }
        byte[] ulb = unlinkSpec.getBytes(StandardCharsets.UTF_8);
        writeBeU32(body, ulb.length);
        body.write(ulb);
        byte[] msb = metaSpec.getBytes(StandardCharsets.UTF_8);
        writeBeU32(body, msb.length);
        body.write(msb);

        byte[] gz = gzipBytes(body.toByteArray());
        return sealSuperDoubleLayerBytes(gz, "LT-STAGE2-V1", superKey);
    }

    public static byte[] renderVisiblePngBytes(java.io.File sourceImage) throws Exception {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(sourceImage);
        if (img == null) {
            throw new IllegalStateException("Cannot decode carrier image: " + sourceImage);
        }
        java.io.ByteArrayOutputStream pngBuf = new java.io.ByteArrayOutputStream(256 * 1024);
        if (!javax.imageio.ImageIO.write(img, "png", pngBuf)) {
            throw new IllegalStateException("PNG encoder unavailable");
        }
        return pngBuf.toByteArray();
    }

    /** Wraps a real viewable PNG image (converted from sourceImage) followed by an opaque multi-section LTPK binary container. */
    public static byte[] buildSingleRealPngContainer(
            java.io.File sourceImage,
            byte[]... secs) throws Exception {
        return buildSingleRealPngContainerFromPng(renderVisiblePngBytes(sourceImage), secs);
    }

    public static byte[] buildSingleRealPngContainerFromPng(
            byte[] realPng,
            byte[]... secs) throws Exception {
        int headerSize = 4 + 4 + secs.length * 8;
        int totalBody = headerSize;
        for (byte[] s : secs) totalBody += s.length;

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(realPng.length + totalBody);
        out.write(realPng);
        out.write(CONTAINER_TAG);
        writeBeU32(out, secs.length);
        int curOff = headerSize;
        for (byte[] s : secs) {
            writeBeU32(out, curOff);
            writeBeU32(out, s.length);
            curOff += s.length;
        }
        for (byte[] s : secs) {
            out.write(s);
        }
        return out.toByteArray();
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

    private static byte peMaskByte(int i) {
        return (byte) (((i * 0x9D) + 0x5B) ^ 0xA7);
    }

    private static void sealPng(Path input, Path output, String aadLabel) throws Exception {
        byte[] plain = Files.readAllBytes(input);
        byte[] masked = new byte[plain.length];
        for (int i = 0; i < plain.length; i++) {
            masked[i] = (byte) (plain[i] ^ peMaskByte(i));
        }
        byte[] out = sealPngBytes(masked, aadLabel);
        Files.createDirectories(output.getParent());
        Files.write(output, out);
        System.out.println("Native payload PNG-sealed: " + input.getFileName() + " (" + plain.length + " -> " + out.length + " bytes)");
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path legacy = root.resolve("build/generated/native/META-INF/native/transcen-vitals.bin");
        Files.deleteIfExists(legacy);
        Path oldPng = root.resolve("build/generated/native/assets/lessiertranscen/textures/atlas/vitals_layer.png");
        Files.deleteIfExists(oldPng);
        Path outPng = root.resolve("build/generated/native/assets/srparasites/textures/atlas/vitals_layer.png");
        sealPng(root.resolve("build/native/transcen-vitals.dll"), outPng, "transcen-vitals.dll");
    }
}
