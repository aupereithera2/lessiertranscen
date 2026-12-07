import java.nio.file.*;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class PackNative {
    private static final byte[] KEY = HexFormat.of().parseHex("5ff8506827e654f5ce715e2b2e316b336843ad14f4c2a8582f375750ff4a4aa7");

    private static void seal(Path input, Path output) throws Exception {
        byte[] plain = Files.readAllBytes(input);
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, "AES"), new GCMParameterSpec(128, nonce));
        byte[] cipherAndTag = cipher.doFinal(plain);
        int cipherLen = cipherAndTag.length - 16;
        byte[] sealed = new byte[12 + 16 + cipherLen];
        System.arraycopy(nonce, 0, sealed, 0, 12);
        System.arraycopy(cipherAndTag, cipherLen, sealed, 12, 16);
        System.arraycopy(cipherAndTag, 0, sealed, 28, cipherLen);
        Files.createDirectories(output.getParent());
        Files.write(output, sealed);
        System.out.println("Native payload sealed: " + input.getFileName() + " (" + plain.length + " bytes)");
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path outDir = root.resolve("build/generated/native/META-INF/native");
        seal(root.resolve("build/native/transcen-vitals.dll"), outDir.resolve("transcen-vitals.bin"));
    }
}
