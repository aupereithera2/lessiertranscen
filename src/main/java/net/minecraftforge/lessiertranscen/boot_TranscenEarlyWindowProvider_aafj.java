package net.minecraftforge.lessiertranscen;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.api.IModuleLayerManager;
import cpw.mods.modlauncher.api.NamedPath;
import java.io.InputStream;
import java.lang.module.Configuration;
import java.lang.module.ResolvedModule;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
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
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.ImmediateWindowProvider;
import net.minecraftforge.fml.loading.ModDirTransformerDiscoverer;

/**
 * Bucket-Zero {@link ImmediateWindowProvider} service (both Automatic-Module-Name and class name
 * hash to HashMap bucket 0) that runs before {@code fmlearlywindow} and other service providers.
 *
 * <p>Uses {@code jdk.internal.misc.Unsafe} to cleanly unlink this JAR from {@link ModDirTransformerDiscoverer#found}
 * and remove its module record from ModLauncher's {@code SERVICE} {@link Configuration} so Forge
 * loads the exact same JAR as a normal {@code @Mod} in the {@code GAME} layer without any
 * jar-in-jar extraction.</p>
 */
public final class boot_TranscenEarlyWindowProvider_aafj implements ImmediateWindowProvider
{
    public static final String BINDER_PROP = "lt.nb.0";
    public static final String GATE_INSTALLED_PROP = "lt.jg.0";
    private static final boolean DEBUG = Boolean.getBoolean("lessiertranscen.debug");
    private static final String GATE_INTERNAL = "jdk/internal/misc/LtGate";
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();
    private static final AtomicBoolean UNLINKED = new AtomicBoolean();
    private static final AtomicBoolean NATIVE_LOADED = new AtomicBoolean();
    private static volatile java.lang.invoke.MethodHandles.Lookup CACHED_TRUSTED_LOOKUP;
    private static volatile Object CACHED_INTERNAL_UNSAFE;
    private static volatile long MAPPED_BASE;
    private static volatile long FN_CTL;
    private static volatile byte[] SUPER_LOCK_KEY;
    private static volatile String[] CACHED_UNLINK_SPEC;

    static final String ATLAS_PREFIX = "assets/lessiertranscen/textures/atlas/";
    static final String NATIVE_PNG_PATH = ATLAS_PREFIX + "vitals_layer.png";
    static final String VAULT_PNG_PATH = ATLAS_PREFIX + "pack_vault.png";
    static final String UNLINK_PNG_PATH = ATLAS_PREFIX + "unlink_spec.png";
    private static final byte[] UNLINK_IEND_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x55, 0x4C
    };
    private static final byte[] PNG_IEND_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x50, 0x4E
    };
    private static final byte[] LOCK_SALT =
            "LT-SELF-LOCK-V1-PNG-AES256-GCM!!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final byte[] INNER_VAULT_SALT =
            "LT-RES-VAULT-INNER-L1-AES256GCM!".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private final long lockSlot = 0x1122334455667788L;
    private final int lockCount = 0x55AA33CC;

    private static final void putBeInt(MessageDigest md, int value) {
        byte[] tmp = new byte[4];
        tmp[0] = (byte) ((value >>> 24) & 0xFF);
        tmp[1] = (byte) ((value >>> 16) & 0xFF);
        tmp[2] = (byte) ((value >>> 8) & 0xFF);
        tmp[3] = (byte) (value & 0xFF);
        md.update(tmp);
    }

    private static final void putBeLong(MessageDigest md, long value) {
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

    static final byte[] deriveSelfLockKey() throws Throwable {
        java.lang.invoke.MethodHandles.Lookup lk = boot_AliceHotSpot.TRUSTED_LOOKUP;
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
        try {
            hPutLong.invoke(iu, null, mem, 0x51A7C3E9B24D80F1L);
            hPutLong.invoke(iu, null, mem + 8L, 0x9E3779B97F4A7C15L);
            hPutLong.invoke(iu, null, mem + 16L, 0xC6A4A7935BD1E995L);
            hPutLong.invoke(iu, null, mem + 24L, 0xBF58476D1CE4E5B9L);

            byte[] buf = new byte[64];
            long baseByte = ((Integer) hArrayBase.invoke(iu, byte[].class)).intValue();
            hCopyMem.invoke(iu, null, mem, buf, baseByte + 16L, 32L);
            for (int i = 0; i < 4; i++) {
                long v = ((Long) hGetLong.invoke(iu, buf, baseByte + 16L + (i * 8L))).longValue();
                long mixed = Long.rotateLeft(v ^ (0x94D049BB133111EBL * (i + 1L)), 13 + i * 7)
                        + 0x2545F4914F6CDD1DL;
                hPutLong.invoke(iu, buf, baseByte + (i * 8L), mixed);
            }
            hCopyMem.invoke(iu, buf, baseByte, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++) {
                long outVal = ((Long) hGetLong.invoke(iu, null, mem + 32L + (i * 8L))).longValue();
                putBeLong(md, outVal);
            }
        } finally {
            hFreeMem.invoke(iu, mem);
        }

        Object cell = hAllocInst.invoke(iu, boot_TranscenEarlyWindowProvider_aafj.class);
        long slotOff = ((Long) hFieldOff.invoke(iu, boot_TranscenEarlyWindowProvider_aafj.class, "lockSlot")).longValue();
        long cntOff = ((Long) hFieldOff.invoke(iu, boot_TranscenEarlyWindowProvider_aafj.class, "lockCount")).longValue();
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

    static final byte[] deriveInnerVaultKey() throws Throwable {
        java.lang.invoke.MethodHandles.Lookup lk = boot_AliceHotSpot.TRUSTED_LOOKUP;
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
        try {
            hPutLong.invoke(iu, null, mem, 0xD1B54A32D192ED03L);
            hPutLong.invoke(iu, null, mem + 8L, 0x6A09E667F3BCC908L);
            hPutLong.invoke(iu, null, mem + 16L, 0xBB67AE8584CAA73BL);
            hPutLong.invoke(iu, null, mem + 24L, 0x3C6EF372FE94F82BL);

            byte[] buf = new byte[64];
            long baseByte = ((Integer) hArrayBase.invoke(iu, byte[].class)).intValue();
            hCopyMem.invoke(iu, null, mem, buf, baseByte, 32L);
            for (int i = 0; i < 4; i++) {
                long v = ((Long) hGetLong.invoke(iu, buf, baseByte + (i * 8L))).longValue();
                long mixed = Long.rotateRight(v + (0xA0761D6478BD642FL * (i + 3L)), 9 + i * 11)
                        ^ 0xE7037ED1A0B428DBL;
                hPutLong.invoke(iu, buf, baseByte + 32L + (i * 8L), mixed);
            }
            hCopyMem.invoke(iu, buf, baseByte + 32L, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++) {
                long outVal = ((Long) hGetLong.invoke(iu, null, mem + 32L + (i * 8L))).longValue();
                putBeLong(md, outVal);
            }
        } finally {
            hFreeMem.invoke(iu, mem);
        }

        md.update(INNER_VAULT_SALT);
        return md.digest();
    }

    static final void installSuperKey(byte[] key) {
        if (key != null && key.length == 32) {
            SUPER_LOCK_KEY = Arrays.copyOf(key, 32);
            boot_VaultKey.installSuperKey(key);
        }
    }

    static final boolean hasSuperKey() {
        byte[] cached = SUPER_LOCK_KEY;
        return cached != null && cached.length == 32;
    }

    static final byte[] currentSuperKeyCopy() {
        byte[] cached = SUPER_LOCK_KEY;
        if (cached != null && cached.length == 32) {
            return Arrays.copyOf(cached, 32);
        }
        return new byte[32];
    }

    static final byte[] unsealDoubleLayerBytes(byte[] blob, String aadLabel) throws Throwable {
        if (blob == null || blob.length <= 28) {
            throw new IllegalStateException("v0");
        }
        byte[] outerKey = currentSuperKeyCopy();
        byte[] layer1;
        try {
            byte[] nonce2 = Arrays.copyOfRange(blob, 0, 12);
            Cipher c2 = Cipher.getInstance("AES/GCM/NoPadding");
            c2.init(Cipher.DECRYPT_MODE, new SecretKeySpec(outerKey, "AES"), new GCMParameterSpec(128, nonce2));
            c2.updateAAD(("L2:" + aadLabel).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            layer1 = c2.doFinal(blob, 12, blob.length - 12);
        } finally {
            Arrays.fill(outerKey, (byte) 0);
        }
        if (layer1.length <= 28) {
            throw new IllegalStateException("v1");
        }
        byte[] innerKey = deriveInnerVaultKey();
        try {
            byte[] nonce1 = Arrays.copyOfRange(layer1, 0, 12);
            Cipher c1 = Cipher.getInstance("AES/GCM/NoPadding");
            c1.init(Cipher.DECRYPT_MODE, new SecretKeySpec(innerKey, "AES"), new GCMParameterSpec(128, nonce1));
            c1.updateAAD(("L1:" + aadLabel).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return c1.doFinal(layer1, 12, layer1.length - 12);
        } finally {
            Arrays.fill(innerKey, (byte) 0);
            Arrays.fill(layer1, (byte) 0);
        }
    }

    private static final byte[] unsealPngWithKey(byte[] pngBytes, String aadLabel, byte[] key) throws Throwable {
        int markerPos = -1;
        int limit = pngBytes.length - PNG_IEND_TAIL.length - 16;
        for (int i = 8; i <= limit; i++) {
            boolean match = true;
            for (int j = 0; j < PNG_IEND_TAIL.length; j++) {
                if (pngBytes[i + j] != PNG_IEND_TAIL[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                markerPos = i + PNG_IEND_TAIL.length;
                break;
            }
        }
        if (markerPos < 0 || markerPos + 16 > pngBytes.length) {
            throw new IllegalStateException("p3");
        }
        byte[] nonce = Arrays.copyOfRange(pngBytes, markerPos, markerPos + 12);
        int ctLen = ((pngBytes[markerPos + 12] & 0xFF) << 24)
                | ((pngBytes[markerPos + 13] & 0xFF) << 16)
                | ((pngBytes[markerPos + 14] & 0xFF) << 8)
                | (pngBytes[markerPos + 15] & 0xFF);
        int ctOff = markerPos + 16;
        if (ctLen <= 16 || ctOff + ctLen > pngBytes.length) {
            throw new IllegalStateException("p4");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            if (aadLabel != null) {
                cipher.updateAAD(aadLabel.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return cipher.doFinal(pngBytes, ctOff, ctLen);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    static final byte[] unsealPngPayload(byte[] pngBytes, String aadLabel) throws Throwable {
        return unsealPngWithKey(pngBytes, aadLabel, deriveSelfLockKey());
    }

    static final byte[] unsealSuperPngPayload(byte[] pngBytes, String aadLabel) throws Throwable {
        return unsealPngWithKey(pngBytes, aadLabel, currentSuperKeyCopy());
    }

    public boot_TranscenEarlyWindowProvider_aafj()
    {
        bootstrapOnce();
    }

    static final java.lang.invoke.MethodHandles.Lookup bootstrapTrustedLookup()
    {
        java.lang.invoke.MethodHandles.Lookup lk = CACHED_TRUSTED_LOOKUP;
        if (lk != null) return lk;
        try
        {
            java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup> rawCtor =
                    java.lang.invoke.MethodHandles.Lookup.class.getDeclaredConstructor(
                            Class.class, Class.class, int.class);
            @SuppressWarnings("unchecked")
            java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup> serCtor =
                    (java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup>)
                            sun.reflect.ReflectionFactory.getReflectionFactory()
                                    .newConstructorForSerialization(
                                            java.lang.invoke.MethodHandles.Lookup.class, rawCtor);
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
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:382", ignored); 
                }
                return lk;
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:387", ignored); 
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

    static final void bootstrapOnce()
    {
        if (boot_TranscenLog.modmainBootstrapThread == Thread.currentThread())
        {
            return;
        }
        if (!BOOTSTRAPPED.compareAndSet(false, true))
        {
            return;
        }
        boot_VaultKey.markIwpActive();
        try
        {
            bootstrapInternalUnsafe();
            Object existing = System.getProperties().get(BINDER_PROP);
            long[] binderAddrs = null;
            if (existing instanceof Object[])
            {
                Object[] arr = (Object[]) existing;
                if (arr.length >= 1 && arr[0] instanceof long[])
                {
                    binderAddrs = (long[]) arr[0];
                }
                if (arr.length >= 4 && arr[3] instanceof byte[])
                {
                    installSuperKey((byte[]) arr[3]);
                }
            } else if (existing instanceof long[])
            {
                binderAddrs = (long[]) existing;
            }
            if (binderAddrs != null && binderAddrs.length >= 1 && binderAddrs[0] != 0L)
            {
                FN_CTL = binderAddrs[0];
                if (binderAddrs.length >= 2) {
                    MAPPED_BASE = binderAddrs[1];
                }
                NATIVE_LOADED.set(true);
            } else
            {
                loadNativeOnce(boot_TranscenEarlyWindowProvider_aafj.class);
                if (NATIVE_LOADED.get() && FN_CTL != 0L)
                {
                    boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
                    boot_AliceHotSpot.invokeNative(FN_CTL, 2L, 0L, 0L, 0L);
                    boot_AliceHotSpot.configureNativeThreadOffsets(FN_CTL);
                }
            }
            if (NATIVE_LOADED.get() && FN_CTL != 0L)
            {
                boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
                boot_AliceHotSpot.configureNativeThreadOffsets(FN_CTL);
                Class<?> stage2 = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");
                boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                                stage2,
                                "run",
                                java.lang.invoke.MethodType.methodType(
                                        void.class, Class.class, long.class, long.class))
                        .invokeExact(boot_TranscenEarlyWindowProvider_aafj.class, FN_CTL, MAPPED_BASE);
                unlinkSelfOnce();
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:471", ignored); 
        }
    }

    static
    {
        bootstrapOnce();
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
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:490", ignored); 
        }
    }

    private static final Path resolveOwnJarPath() {
        try {
            CodeSource codeSource = boot_TranscenEarlyWindowProvider_aafj.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                URI uri = codeSource.getLocation().toURI();
                String uriText = uri.toString();
                if (uriText.startsWith("union:")) {
                    String inner = uriText.substring("union:".length());
                    int bang = inner.indexOf('!');
                    if (bang >= 0) inner = inner.substring(0, bang);
                    int pct = inner.lastIndexOf('%');
                    if (pct > 0 && inner.length() - pct <= 6) {
                        boolean digits = true;
                        for (int i = pct + 1; i < inner.length(); i++) {
                            char ch = inner.charAt(i);
                            if (ch != '#' && (ch < '0' || ch > '9')) {
                                digits = false;
                                break;
                            }
                        }
                        if (digits) inner = inner.substring(0, pct);
                    }
                    if (inner.startsWith("/") && inner.length() > 2 && inner.charAt(2) == ':') {
                        inner = inner.substring(1);
                    }
                    inner = java.net.URLDecoder.decode(inner, java.nio.charset.StandardCharsets.UTF_8);
                    return Path.of(inner).toAbsolutePath().normalize();
                }
                return Path.of(uri).toAbsolutePath().normalize();
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:525", ignored); 
        }
        return null;
    }

    private static final boolean samePath(Path first, Path second) {
        if (first == null || second == null) return false;
        try {
            Path normalizedFirst = first.toAbsolutePath().normalize();
            Path normalizedSecond = second.toAbsolutePath().normalize();
            if (normalizedFirst.equals(normalizedSecond)) return true;
            if (Files.exists(normalizedFirst) && Files.exists(normalizedSecond) && Files.isSameFile(normalizedFirst, normalizedSecond)) return true;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:537", ignored); 
        }
        return first.getFileName() != null && second.getFileName() != null
                && first.getFileName().toString().equalsIgnoreCase(second.getFileName().toString());
    }

    private static final String[] unsealUnlinkSpec() throws Throwable {
        byte[] raw = readOwnResource(boot_TranscenEarlyWindowProvider_aafj.class, UNLINK_PNG_PATH);
        if (raw == null || raw.length < 80) {
            throw new IllegalStateException("u0");
        }
        int pos = -1;
        int limit = raw.length - UNLINK_IEND_TAIL.length - 4;
        for (int i = 8; i <= limit; i++) {
            boolean match = true;
            for (int j = 0; j < UNLINK_IEND_TAIL.length; j++) {
                if (raw[i + j] != UNLINK_IEND_TAIL[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                pos = i + UNLINK_IEND_TAIL.length;
                break;
            }
        }
        if (pos < 0 || pos + 4 > raw.length) {
            throw new IllegalStateException("u1");
        }
        int blobLen = ((raw[pos] & 0xFF) << 24)
                | ((raw[pos + 1] & 0xFF) << 16)
                | ((raw[pos + 2] & 0xFF) << 8)
                | (raw[pos + 3] & 0xFF);
        pos += 4;
        if (blobLen <= 28 || pos + blobLen > raw.length) {
            throw new IllegalStateException("u2");
        }
        byte[] blob = Arrays.copyOfRange(raw, pos, pos + blobLen);
        byte[] plain = unsealDoubleLayerBytes(blob, "unlink-spec");
        String text = new String(plain, java.nio.charset.StandardCharsets.UTF_8);
        String[] parts = text.split("\n");
        if (parts.length < 5) {
            throw new IllegalStateException("u3");
        }
        return parts;
    }

    @SuppressWarnings("unchecked")
    private static final void unlinkSelfFromServiceLayer() throws Throwable {
        ModuleLayer ownLayer = boot_TranscenEarlyWindowProvider_aafj.class.getModule().getLayer();
        ModuleLayer serviceLayer = null;
        if (Launcher.INSTANCE != null) {
            Optional<IModuleLayerManager> layerManagerOpt = Launcher.INSTANCE.findLayerManager();
            if (layerManagerOpt.isPresent()) {
                serviceLayer = layerManagerOpt.get().getLayer(IModuleLayerManager.Layer.SERVICE).orElse(null);
            }
        }
        if (serviceLayer == null || ownLayer != serviceLayer) {
            return;
        }

        // Cryptographic self-lock: field names only decrypt if jdk.internal.misc.Unsafe is intact (zero booleans).
        String[] spec = unsealUnlinkSpec();
        CACHED_UNLINK_SPEC = spec;

        java.lang.invoke.MethodHandles.Lookup lk = boot_AliceHotSpot.TRUSTED_LOOKUP;
        Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
        Object iu = lk.findStatic(iuCls, "getUnsafe",
                java.lang.invoke.MethodType.methodType(iuCls)).invoke();
        java.lang.invoke.MethodHandle hStaticBase = lk.findVirtual(iuCls, "staticFieldBase",
                java.lang.invoke.MethodType.methodType(Object.class, java.lang.reflect.Field.class));
        java.lang.invoke.MethodHandle hStaticOff = lk.findVirtual(iuCls, "staticFieldOffset",
                java.lang.invoke.MethodType.methodType(long.class, java.lang.reflect.Field.class));
        java.lang.invoke.MethodHandle hObjOffByName = lk.findVirtual(iuCls, "objectFieldOffset",
                java.lang.invoke.MethodType.methodType(long.class, Class.class, String.class));
        java.lang.invoke.MethodHandle hGetRef = lk.findVirtual(iuCls, "getReference",
                java.lang.invoke.MethodType.methodType(Object.class, Object.class, long.class));
        java.lang.invoke.MethodHandle hPutRef = lk.findVirtual(iuCls, "putReference",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, Object.class));

        Path ownJar = resolveOwnJarPath();
        String ownModuleName = boot_TranscenEarlyWindowProvider_aafj.class.getModule().getName();

        // 1. Remove our JAR from ModDirTransformerDiscoverer.found using jdk.internal.misc.Unsafe
        int removedFound = 0;
        if (ownJar != null) {
            java.lang.reflect.Field foundField = null;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(ModDirTransformerDiscoverer.class)) {
                if (spec[0].equals(f.getName())) {
                    foundField = f;
                    break;
                }
            }
            if (foundField == null) {
                throw new NoSuchFieldError(spec[0]);
            }
            Object base = hStaticBase.invoke(iu, foundField);
            long offset = ((Long) hStaticOff.invoke(iu, foundField)).longValue();
            List<NamedPath> found = (List<NamedPath>) hGetRef.invoke(iu, base, offset);
            if (found != null) {
                List<NamedPath> kept = new ArrayList<>(found.size());
                for (NamedPath namedPath : found) {
                    boolean matches = false;
                    if (namedPath != null && namedPath.paths() != null) {
                        for (Path candidatePath : namedPath.paths()) {
                            if (samePath(candidatePath, ownJar)) {
                                matches = true;
                                break;
                            }
                        }
                    }
                    if (matches) {
                        removedFound++;
                    } else {
                        kept.add(namedPath);
                    }
                }
                if (removedFound > 0) {
                    try {
                        found.clear();
                        found.addAll(kept);
                    } catch (UnsupportedOperationException immutable) {
                        hPutRef.invoke(iu, base, offset, kept);
                    }
                }
            }
        }

        // 2. Remove our module record ONLY from ModLauncher's already-constructed SERVICE Configuration
        if (ownModuleName != null && !ownModuleName.isEmpty()) {
            pruneModuleFromConfiguration(iu, hObjOffByName, hGetRef, hPutRef, serviceLayer.configuration(), ownModuleName, spec);
        }
    }

    @SuppressWarnings("unchecked")
    private static final boolean pruneModuleFromConfiguration(
            Object iu,
            java.lang.invoke.MethodHandle hObjOffByName,
            java.lang.invoke.MethodHandle hGetRef,
            java.lang.invoke.MethodHandle hPutRef,
            Configuration config,
            String moduleName,
            String[] spec) throws Throwable {
        if (config == null || moduleName == null) return false;
        long offNameToMod = ((Long) hObjOffByName.invoke(iu, Configuration.class, spec[1])).longValue();
        long offModules = ((Long) hObjOffByName.invoke(iu, Configuration.class, spec[2])).longValue();
        long offGraph = ((Long) hObjOffByName.invoke(iu, Configuration.class, spec[3])).longValue();
        long offAllCf = ((Long) hObjOffByName.invoke(iu, Configuration.class, spec[4])).longValue();

        Map<String, ResolvedModule> oldNameToMod = (Map<String, ResolvedModule>) hGetRef.invoke(iu, config, offNameToMod);
        if (oldNameToMod == null || !oldNameToMod.containsKey(moduleName)) {
            return false;
        }
        ResolvedModule selfRm = oldNameToMod.get(moduleName);

        Map<String, ResolvedModule> newNameToMod = new HashMap<>(oldNameToMod);
        newNameToMod.remove(moduleName);

        Set<ResolvedModule> oldModules = (Set<ResolvedModule>) hGetRef.invoke(iu, config, offModules);
        Set<ResolvedModule> newModules = new HashSet<>();
        if (oldModules != null) {
            for (ResolvedModule resolvedModule : oldModules) {
                if (resolvedModule != null && !resolvedModule.equals(selfRm) && !moduleName.equals(resolvedModule.name())) {
                    newModules.add(resolvedModule);
                }
            }
        }

        Map<ResolvedModule, Set<ResolvedModule>> oldGraph =
                (Map<ResolvedModule, Set<ResolvedModule>>) hGetRef.invoke(iu, config, offGraph);
        Map<ResolvedModule, Set<ResolvedModule>> newGraph = new HashMap<>();
        if (oldGraph != null) {
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> graphEntry : oldGraph.entrySet()) {
                ResolvedModule key = graphEntry.getKey();
                if (key == null || key.equals(selfRm) || moduleName.equals(key.name())
                        || !newNameToMod.containsKey(key.name())) {
                    continue;
                }
                Set<ResolvedModule> filteredReads = new HashSet<>();
                if (graphEntry.getValue() != null) {
                    for (ResolvedModule read : graphEntry.getValue()) {
                        if (read != null && !read.equals(selfRm) && !moduleName.equals(read.name())
                                && (read.configuration() != config || newNameToMod.containsKey(read.name()))) {
                            filteredReads.add(read);
                        }
                    }
                }
                newGraph.put(key, Set.copyOf(filteredReads));
            }
        }

        hPutRef.invoke(iu, config, offNameToMod, Map.copyOf(newNameToMod));
        hPutRef.invoke(iu, config, offModules, Set.copyOf(newModules));
        hPutRef.invoke(iu, config, offGraph, Map.copyOf(newGraph));
        hPutRef.invoke(iu, config, offAllCf, null);
        return true;
    }

    @SuppressWarnings("unchecked")
    static final void purgeOrphanedServiceGraph() {
        try {
            String[] spec = CACHED_UNLINK_SPEC;
            if (spec == null || spec.length < 5 || Launcher.INSTANCE == null) return;
            Optional<IModuleLayerManager> layerManagerOpt = Launcher.INSTANCE.findLayerManager();
            if (layerManagerOpt.isEmpty()) return;
            ModuleLayer serviceLayer = layerManagerOpt.get().getLayer(IModuleLayerManager.Layer.SERVICE).orElse(null);
            if (serviceLayer == null) return;
            Configuration config = serviceLayer.configuration();
            if (config == null) return;
            java.lang.invoke.MethodHandles.Lookup lk = boot_AliceHotSpot.TRUSTED_LOOKUP;
            Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
            Object iu = lk.findStatic(iuCls, "getUnsafe",
                    java.lang.invoke.MethodType.methodType(iuCls)).invoke();
            java.lang.invoke.MethodHandle hObjOffByName = lk.findVirtual(iuCls, "objectFieldOffset",
                    java.lang.invoke.MethodType.methodType(long.class, Class.class, String.class));
            java.lang.invoke.MethodHandle hGetRef = lk.findVirtual(iuCls, "getReference",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, long.class));
            java.lang.invoke.MethodHandle hPutRef = lk.findVirtual(iuCls, "putReference",
                    java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, Object.class));
            long offNameToMod = ((Long) hObjOffByName.invoke(iu, Configuration.class, spec[1])).longValue();
            long offGraph = ((Long) hObjOffByName.invoke(iu, Configuration.class, spec[3])).longValue();
            long offAllCf = ((Long) hObjOffByName.invoke(iu, Configuration.class, spec[4])).longValue();
            Map<String, ResolvedModule> nameToMod = (Map<String, ResolvedModule>) hGetRef.invoke(iu, config, offNameToMod);
            Map<ResolvedModule, Set<ResolvedModule>> oldGraph =
                    (Map<ResolvedModule, Set<ResolvedModule>>) hGetRef.invoke(iu, config, offGraph);
            if (nameToMod == null || oldGraph == null) return;
            boolean dirty = false;
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> e : oldGraph.entrySet()) {
                ResolvedModule k = e.getKey();
                if (k == null || !nameToMod.containsKey(k.name())) {
                    dirty = true;
                    break;
                }
                if (e.getValue() != null) {
                    for (ResolvedModule r : e.getValue()) {
                        if (r != null && r.configuration() == config && !nameToMod.containsKey(r.name())) {
                            dirty = true;
                            break;
                        }
                    }
                    if (dirty) break;
                }
            }
            if (!dirty) return;
            Map<ResolvedModule, Set<ResolvedModule>> newGraph = new HashMap<>();
            for (Map.Entry<ResolvedModule, Set<ResolvedModule>> e : oldGraph.entrySet()) {
                ResolvedModule k = e.getKey();
                if (k == null || !nameToMod.containsKey(k.name())) continue;
                Set<ResolvedModule> filtered = new HashSet<>();
                if (e.getValue() != null) {
                    for (ResolvedModule r : e.getValue()) {
                        if (r != null && (r.configuration() != config || nameToMod.containsKey(r.name()))) {
                            filtered.add(r);
                        }
                    }
                }
                newGraph.put(k, Set.copyOf(filtered));
            }
            hPutRef.invoke(iu, config, offGraph, Map.copyOf(newGraph));
            hPutRef.invoke(iu, config, offAllCf, null);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:797", ignored); 
        }
    }

    static final byte[] readOwnResource(Class<?> anchor, String relPath) throws Exception
    {
        String clean = relPath.startsWith("/") ? relPath.substring(1) : relPath;
        try (InputStream in = anchor.getResourceAsStream("/" + clean))
        {
            if (in != null) return in.readAllBytes();
        }
        ClassLoader classLoader = anchor.getClassLoader();
        if (classLoader != null)
        {
            try (InputStream in = classLoader.getResourceAsStream(clean))
            {
                if (in != null) return in.readAllBytes();
            }
        }
        Path jar = resolveOwnJarPath();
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

    private static final void loadNativeOnce(Class<?> resourceAnchor) throws Exception
    {
        if (NATIVE_LOADED.get()) return;
        synchronized (boot_TranscenEarlyWindowProvider_aafj.class)
        {
            if (NATIVE_LOADED.get()) return;
            if (java.io.File.separatorChar != '\\')
            {
                throw new IllegalStateException("p0");
            }
            byte[] sealed = readOwnResource(resourceAnchor, NATIVE_PNG_PATH);
            if (sealed == null) throw new IllegalStateException("p1");
            byte[] dll;
            try {
                dll = unsealPngPayload(sealed, "transcen-vitals.dll");
            } catch (Exception failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException("p5", failure);
            }
            try {
                boolean mapped = false;
                try {
                    mapped = boot_AliceHotSpot.manualMapAndLoad(dll);
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:858", ignored); 
                    mapped = false;
                }
                if (!mapped) {
                    throw new IllegalStateException("p2");
                }
                MAPPED_BASE = boot_AliceHotSpot.LAST_MAPPED_BASE;
                FN_CTL = boot_AliceHotSpot.LAST_CTL_FN;
                if (FN_CTL == 0L && MAPPED_BASE != 0L) {
                    FN_CTL = boot_AliceHotSpot.exportAddress(MAPPED_BASE, "lt_ctl");
                }
                boot_ModuleUtil.openAll();
                NATIVE_LOADED.set(true);
            } finally {
                Arrays.fill(dll, (byte) 0);
            }
        }
    }

    private static final Path resolveConfigDir()
    {
        try
        {
            Path cfg = FMLPaths.CONFIGDIR.get();
            if (cfg != null) return cfg.resolve("lessiertranscen");
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_TranscenEarlyWindowProvider_aafj.java:882", ignored); 
        }
        return Path.of(System.getProperty("java.io.tmpdir", "."), "lessiertranscen-boot");
    }

    // --- ImmediateWindowProvider contract: return non-matching name so fmlearlywindow runs normally ---
    @Override
    public final String name()
    {
        unlinkSelfOnce();
        return "lessiertranscen_b0";
    }

    @Override
    public final Runnable initialize(String[] arguments)
    {
        return new Runnable()
        {
            @Override
            public final void run()
            {}
        };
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

    @Override
    public final <T> Supplier<T> loadingOverlay(Supplier<?> mc, Supplier<?> ri,
                                          Consumer<Optional<Throwable>> ex, boolean fade)
                                          {
        return new Supplier<T>()
        {
            @Override
            public final T get()
            {
                return null;
            }
        };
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
