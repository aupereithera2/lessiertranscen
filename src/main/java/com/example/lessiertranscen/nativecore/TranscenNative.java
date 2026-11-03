package com.example.lessiertranscen.nativecore;
import java.nio.file.*;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import net.minecraftforge.fml.loading.FMLPaths;
/** JNI entry points; authoritative health and authenticated ciphertext live in native memory. */
public final class TranscenNative {
    static {
        try{
            if(!System.getProperty("os.name","").startsWith("Windows")||!System.getProperty("os.arch","").contains("64"))throw new IllegalStateException("Native health requires Windows x64");
            byte[] sealed;try(var in=TranscenNative.class.getResourceAsStream("/META-INF/native/transcen-vitals.bin")){if(in==null)throw new IllegalStateException("Native health payload missing");sealed=in.readAllBytes();}
            byte[] key=java.util.HexFormat.of().parseHex("5ff8506827e654f5ce715e2b2e316b336843ad14f4c2a8582f375750ff4a4aa7");
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,java.util.Arrays.copyOf(sealed,12)));
            byte[] input=new byte[sealed.length-12];System.arraycopy(sealed,28,input,0,sealed.length-28);System.arraycopy(sealed,12,input,sealed.length-28,16);
            byte[] dll=cipher.doFinal(input);var hash=java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dll));
            var base=FMLPaths.CONFIGDIR.get().resolve("lessiertranscen");Files.createDirectories(base.resolve("native"));
            var file=base.resolve("native").resolve("transcen-"+hash+".dll");if(!Files.exists(file))Files.write(file,dll);
            else if(!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)),MessageDigest.getInstance("SHA-256").digest(dll)))throw new SecurityException("Native payload digest mismatch");
            byte[] runtime;try(var in=TranscenNative.class.getResourceAsStream("/META-INF/native/transcen-runtime.bin")){runtime=in.readAllBytes();}
            var decoder=Cipher.getInstance("AES/GCM/NoPadding");decoder.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,java.util.Arrays.copyOf(runtime,12)));
            byte[] rt=new byte[runtime.length-12];System.arraycopy(runtime,28,rt,0,runtime.length-28);System.arraycopy(runtime,12,rt,runtime.length-28,16);
            var runtimeFile=base.resolve("native/libwinpthread-1.dll");byte[] decoded=decoder.doFinal(rt);if(!Files.exists(runtimeFile))Files.write(runtimeFile,decoded);
            else if(!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(runtimeFile)),MessageDigest.getInstance("SHA-256").digest(decoded)))throw new SecurityException("Native runtime digest mismatch");
            System.load(runtimeFile.toAbsolutePath().toString());java.util.Arrays.fill(decoded,(byte)0);
            java.util.Arrays.fill(dll,(byte)0);java.util.Arrays.fill(key,(byte)0);System.load(file.toAbsolutePath().toString());boot(base.resolve("health-key.bin").toAbsolutePath().toString());
        }catch(Exception failure){throw new ExceptionInInitializerError(failure);}
    }
    private TranscenNative(){}
    private static native void boot(String keyFile);
    public static native void create(Object entity,boolean client);
    public static native void activate(Object entity);
    public static native int read(Object entity);
    public static native boolean consume(Object entity,float afterArmor);
    public static native void mirror(Object entity,int value);
    public static native byte[] save(Object entity,long most,long least);
    public static native boolean restore(Object entity,byte[] snapshot,long most,long least);
    public static native boolean install(Class<?> weaver);
    public static native boolean redefine(Class<?> type,byte[] bytes);
    public static native boolean retransform(Class<?> type);
    public static native boolean retransformBatch(Class<?>[] types);
    public static native String retransformFailure();
    public static native Class<?>[] loadedClasses();
}
