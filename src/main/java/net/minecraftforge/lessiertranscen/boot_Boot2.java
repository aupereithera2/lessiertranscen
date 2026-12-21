package net.minecraftforge.lessiertranscen;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

public final class boot_Boot2 implements java.util.function.Consumer<Object[]>
{
    private static final boot_Boot2 BRIDGE_INSTANCE = new boot_Boot2();
    private static final long BYTE_ARRAY_BASE = boot_AliceHotSpot.UNSAFE.arrayBaseOffset(byte[].class);
    private static volatile long FN_CTL;
    private static volatile long MAPPED_BASE;
    private static volatile boolean JVMTI_READY;
    private static volatile java.lang.invoke.MethodHandle GAME_PATCH_MH;
    private static volatile java.lang.invoke.MethodHandle GAME_FAIL_MH;
    private static final ThreadLocal<Boolean> IN_PATCH = new ThreadLocal<Boolean>();
    private static final ThreadLocal<int[]> UNSEAL_DEPTH = new ThreadLocal<int[]>();
    private static final boolean DEBUG = Boolean.getBoolean("lessiertranscen.debug");
    private static final String GATE_INTERNAL = "jdk/internal/misc/LtGate";
    private static final String OWN_JAR_PROP = "lt.jar.0";
    private static final String OWN_PREFIX = "net/minecraftforge/lessiertranscen/";
    private static final String PATH_PACK_INTERNAL = "net/minecraftforge/resource/PathPackResources";
    private static final String SCANNER_INTERNAL = "net/minecraftforge/fml/loading/moddiscovery/Scanner";
    private static final byte[] VAULT_IEND_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x56, 0x32
    };
    private static volatile boolean BOUND;
    private static volatile Path OWN_JAR_PATH;
    private static volatile boolean VAULT_LOADED;
    private static volatile Map<String, byte[]> VAULT_CIPHER_INDEX = java.util.Collections.emptyMap();
    private static volatile java.util.Set<String> VAULT_NS_ASSETS = java.util.Collections.emptySet();
    private static volatile java.util.Set<String> VAULT_NS_DATA = java.util.Collections.emptySet();
    private static volatile Class<?> IO_SUPPLIER_IFACE;
    private static volatile java.lang.invoke.MethodHandle RES_LOC_MH;
    private static volatile java.lang.invoke.MethodHandle OPEN_VAULT_STREAM_MH;
    private static final byte[] SUPER_LOCK_SALT =
            "LT-SUPER-LOCK-V3-6DIM-AES256GCM!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static volatile int javaPpStep;
    private static volatile long javaPpMainTid;
    private static volatile long javaPpWorkerTid;
    private static volatile long javaPpIn;
    private static volatile long javaPpOut;

    private boot_Boot2()
    {}

    static final Object[] DIRECT_SLOTS = new Object[8];
    private static final Object CH0_LOCK = new Object();
    private static final Object CH1_LOCK = new Object();
    private static volatile long DIRECT_BRIDGE_BLK;

    static final boolean ensureDirectBridge(long fnCtl) {
        if (DIRECT_BRIDGE_BLK != 0L) {
            return true;
        }
        long ctl = fnCtl != 0L ? fnCtl : (FN_CTL != 0L ? FN_CTL : boot_AliceHotSpot.LAST_CTL_FN);
        if (ctl == 0L) {
            return false;
        }
        synchronized (boot_Boot2.class) {
            if (DIRECT_BRIDGE_BLK != 0L) {
                return true;
            }
            if (FN_CTL == 0L) {
                FN_CTL = ctl;
            }
            long boot2Klass = boot_AliceHotSpot.getKlass(boot_Boot2.class);
            long mirrorOff = boot_AliceHotSpot.Klass_java_mirror_offset;
            if (boot2Klass == 0L || mirrorOff <= 0L) {
                return false;
            }
            long blk = boot_AliceHotSpot.invokeNative(ctl, 41L, boot2Klass, mirrorOff, 0L);
            if (blk == 0L) {
                return false;
            }
            long deadline = System.nanoTime() + 5_000_000_000L;
            while ((boot_AliceHotSpot.UNSAFE.getIntVolatile(null, blk) & 3) != 3) {
                int err = boot_AliceHotSpot.UNSAFE.getIntVolatile(null, blk + 4L);
                if (err != 0 || System.nanoTime() >= deadline) {
                    return false;
                }
                java.util.concurrent.locks.LockSupport.parkNanos(200_000L);
            }
            DIRECT_BRIDGE_BLK = blk;
            return true;
        }
    }

    private static final long invokeDirectBridge(int kind, int op, Object a0, Object a1, Object a2, long j0, long j1, Object[] outHolder) {
        long ctl = FN_CTL != 0L ? FN_CTL : boot_AliceHotSpot.LAST_CTL_FN;
        long blk = DIRECT_BRIDGE_BLK;
        if (blk == 0L) {
            if (!ensureDirectBridge(ctl)) {
                return 0L;
            }
            blk = DIRECT_BRIDGE_BLK;
            ctl = FN_CTL != 0L ? FN_CTL : boot_AliceHotSpot.LAST_CTL_FN;
        }
        int curTid = (int) boot_AliceHotSpot.invokeNative(ctl, 43L, 0L, 0L, 0L);
        int ch0Tid = boot_AliceHotSpot.UNSAFE.getIntVolatile(null, blk + 64L + 12L);
        int chIdx = (curTid != 0 && curTid == ch0Tid) || Thread.holdsLock(CH0_LOCK) ? 1 : 0;
        Object lock = (chIdx == 0) ? CH0_LOCK : CH1_LOCK;
        long chAddr = blk + 64L + (chIdx * 64L);
        int base = chIdx * 4;
        synchronized (lock) {
            DIRECT_SLOTS[base + 0] = a0;
            DIRECT_SLOTS[base + 1] = a1;
            DIRECT_SLOTS[base + 2] = a2;
            DIRECT_SLOTS[base + 3] = null;
            boot_AliceHotSpot.UNSAFE.putInt(null, chAddr + 4L, kind);
            boot_AliceHotSpot.UNSAFE.putInt(null, chAddr + 8L, op);
            boot_AliceHotSpot.UNSAFE.putLong(null, chAddr + 16L, j0);
            boot_AliceHotSpot.UNSAFE.putLong(null, chAddr + 24L, j1);
            boot_AliceHotSpot.UNSAFE.putLong(null, chAddr + 32L, 0L);
            boot_AliceHotSpot.UNSAFE.putIntVolatile(null, chAddr + 0L, 1);
            boot_AliceHotSpot.invokeNative(ctl, 42L, chIdx, 0L, 0L);
            int spins = 0;
            long spinStartNs = 0L;
            while (boot_AliceHotSpot.UNSAFE.getIntVolatile(null, chAddr + 0L) != 2) {
                if (spins < 512) {
                    Thread.onSpinWait();
                    spins++;
                } else {
                    if (spinStartNs == 0L) {
                        spinStartNs = System.nanoTime();
                    }
                    long elapsed = System.nanoTime() - spinStartNs;
                    if (elapsed < 300_000L) {
                        for (int k = 0; k < 64; k++) {
                            Thread.onSpinWait();
                        }
                    } else if (elapsed < 2_000_000L) {
                        Thread.yield();
                    } else {
                        java.util.concurrent.locks.LockSupport.parkNanos(50_000L);
                    }
                }
            }
            long resJ = boot_AliceHotSpot.UNSAFE.getLong(null, chAddr + 32L);
            if (outHolder != null && kind == 2) {
                outHolder[0] = DIRECT_SLOTS[base + 3];
            }
            DIRECT_SLOTS[base + 0] = null;
            DIRECT_SLOTS[base + 1] = null;
            DIRECT_SLOTS[base + 2] = null;
            DIRECT_SLOTS[base + 3] = null;
            boot_AliceHotSpot.UNSAFE.putIntVolatile(null, chAddr + 0L, 0);
            return resJ;
        }
    }

    static final long directNativeJ(int op, Object a0, Object a1, long j0, long j1) {
        return invokeDirectBridge(1, op, a0, a1, null, j0, j1, null);
    }

    static final Object directNativeO(int op, Object a0, Object a1, Object a2, long j0, long j1) {
        Object[] out = new Object[1];
        invokeDirectBridge(2, op, a0, a1, a2, j0, j1, out);
        return out[0];
    }

    private static final long bootNativeJ(int op, Object a0, Object a1, long j0, long j1) {
        return directNativeJ(op, a0, a1, j0, j1);
    }

    private static final int enterUnsealScope() {
        int[] cell = UNSEAL_DEPTH.get();
        if (cell == null) {
            cell = new int[1];
            UNSEAL_DEPTH.set(cell);
        }
        int prev = cell[0]++;
        if (prev == 0 && FN_CTL != 0L) {
            boot_AliceHotSpot.invokeNative(FN_CTL, 34L, 2L, 1L, 0L);
        }
        return prev;
    }

    private static final void exitUnsealScope(int prev) {
        int[] cell = UNSEAL_DEPTH.get();
        if (cell != null) {
            cell[0] = prev;
        }
        if (prev == 0 && FN_CTL != 0L) {
            boot_AliceHotSpot.invokeNative(FN_CTL, 34L, 2L, 0L, 0L);
        }
    }

    @Override
    public final void accept(Object[] bridgeArgs) {
        if (bridgeArgs == null || bridgeArgs.length < 2) {
            return;
        }
        GAME_FAIL_MH = (java.lang.invoke.MethodHandle) bridgeArgs[1];
        GAME_PATCH_MH = (java.lang.invoke.MethodHandle) bridgeArgs[0];
        if (FN_CTL != 0L) {
            boot_AliceHotSpot.invokeNative(FN_CTL, 32L, 0L, 0L, 0L);
        }
    }

    private static final String readNativeUtf8(long ptr) {
        if (ptr == 0L) {
            return null;
        }
        int len = 0;
        while (len < 4096 && boot_AliceHotSpot.UNSAFE.getByte(null, ptr + len) != 0) {
            len++;
        }
        if (len == 0) {
            return "";
        }
        byte[] buf = new byte[len];
        boot_AliceHotSpot.UNSAFE.copyMemory(null, ptr, buf, BYTE_ARRAY_BASE, len);
        return new String(buf, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Direct bare-C JVMTI ClassFileLoadHook upcall (zero Instrumentation / zero instrument.dll). */
    public static final void onCflh(
            Object loaderObj,
            Class<?> classBeingRedefined,
            long namePtr,
            long dataPtr,
            int dataLen,
            long outBoxPtr) {
        if (dataPtr == 0L || dataLen < 16 || outBoxPtr == 0L) {
            return;
        }
        ClassLoader loader = loaderObj instanceof ClassLoader ? (ClassLoader) loaderObj : null;
        String className = readNativeUtf8(namePtr);
        byte[] classfileBuffer = new byte[dataLen];
        boot_AliceHotSpot.UNSAFE.copyMemory(null, dataPtr, classfileBuffer, BYTE_ARRAY_BASE, dataLen);
        byte[] out = runCflhTransform(loader, className, classBeingRedefined, classfileBuffer);
        if (out != null && out.length > 0 && FN_CTL != 0L) {
            long stageMem = boot_AliceHotSpot.invokeNative(FN_CTL, 45L, out.length, 0L, 0L);
            if (stageMem != 0L) {
                boot_AliceHotSpot.UNSAFE.copyMemory(out, BYTE_ARRAY_BASE, null, stageMem, out.length);
                boot_AliceHotSpot.UNSAFE.putLong(null, outBoxPtr, stageMem);
                boot_AliceHotSpot.UNSAFE.putLong(null, outBoxPtr + 8L, out.length);
            }
        }
    }

    private static final byte[] runCflhTransform(
            ClassLoader loader,
            String className,
            Class<?> classBeingRedefined,
            byte[] classfileBuffer) {
        if (classfileBuffer == null || classfileBuffer.length < 16) {
            return null;
        }
        if (classBeingRedefined == null && className != null && className.startsWith(OWN_PREFIX)
                && className.indexOf("$$Lambda") < 0 && className.indexOf("$Lambda$") < 0
                && className.indexOf("+0x") < 0 && className.indexOf("/0x") < 0) {
            byte[] clean = readCleanOwnClassBytes(className);
            if (clean != null && !java.util.Arrays.equals(classfileBuffer, clean)) {
                return clean;
            }
        }
        if (Boolean.TRUE.equals(IN_PATCH.get())) {
            String effName = (className != null && !className.isEmpty())
                    ? className
                    : new ClassReader(classfileBuffer).getClassName();
            if (PATH_PACK_INTERNAL.equals(effName)) {
                return instrumentPathPackResources(classfileBuffer);
            }
            if (SCANNER_INTERNAL.equals(effName)) {
                return instrumentModScanner(classfileBuffer);
            }
            if (effName != null && effName.startsWith(OWN_PREFIX)
                    && effName.indexOf("$$Lambda") < 0 && effName.indexOf("$Lambda$") < 0
                    && effName.indexOf("+0x") < 0 && effName.indexOf("/0x") < 0) {
                byte[] clean = readCleanOwnClassBytes(effName);
                if (clean != null && !java.util.Arrays.equals(classfileBuffer, clean)) {
                    return clean;
                }
            }
            return null;
        }
        long ctl = FN_CTL;
        IN_PATCH.set(Boolean.TRUE);
        if (ctl != 0L) {
            boot_AliceHotSpot.invokeNative(ctl, 34L, 1L, 1L, 0L);
        }
        java.lang.invoke.MethodHandle gamePatch = GAME_PATCH_MH;
        try {
            if (gamePatch != null) {
                byte[] out = (byte[]) gamePatch.invokeExact(loader, classBeingRedefined, classfileBuffer);
                if (out == null) {
                    return null;
                }
                return out == classfileBuffer ? (byte[]) out.clone() : out;
            }
            return transcenPatch(loader, classBeingRedefined, classfileBuffer);
        } catch (Throwable failure) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:191", failure); 
            if (gamePatch != null) {
                java.lang.invoke.MethodHandle failMh = GAME_FAIL_MH;
                if (failMh != null) {
                    try {
                        failMh.invokeExact(
                                className != null ? className : "<unknown>",
                                loader,
                                classBeingRedefined,
                                failure);
                    } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:201", ignored); 
                    }
                }
            }
            return null;
        } finally {
            if (ctl != 0L) {
                boot_AliceHotSpot.invokeNative(ctl, 34L, 1L, 0L, 0L);
            }
            IN_PATCH.remove();
        }
    }

    private static final boolean redefineBootClass(Class<?> target, byte[] bytes) {
        if (!JVMTI_READY || target == null || bytes == null || bytes.length < 16) {
            return false;
        }
        long dataBuf = 0L;
        long reqBuf = 0L;
        try {
            dataBuf = boot_AliceHotSpot.UNSAFE.allocateMemory(bytes.length);
            boot_AliceHotSpot.UNSAFE.copyMemory(bytes, BYTE_ARRAY_BASE, null, dataBuf, bytes.length);
            reqBuf = boot_AliceHotSpot.UNSAFE.allocateMemory(24L);
            boot_AliceHotSpot.UNSAFE.putLong(null, reqBuf + 0L, dataBuf);
            boot_AliceHotSpot.UNSAFE.putInt(null, reqBuf + 8L, bytes.length);
            boot_AliceHotSpot.UNSAFE.putInt(null, reqBuf + 12L, 2);
            boot_AliceHotSpot.UNSAFE.putLong(null, reqBuf + 16L, 0L);
            return bootNativeJ(31, target, null, reqBuf, 0L) != 0L;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:229", ignored); 
            return false;
        } finally {
            if (reqBuf != 0L) {
                boot_AliceHotSpot.UNSAFE.freeMemory(reqBuf);
            }
            if (dataBuf != 0L) {
                boot_AliceHotSpot.UNSAFE.freeMemory(dataBuf);
            }
        }
    }

    private static final boolean defineBootstrapClassNative(String internalName, byte[] bytes) {
        if (!JVMTI_READY || internalName == null || bytes == null || bytes.length < 16) {
            return false;
        }
        byte[] nameUtf8 = internalName.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        long nameBuf = 0L;
        long dataBuf = 0L;
        long defBuf = 0L;
        try {
            nameBuf = boot_AliceHotSpot.UNSAFE.allocateMemory(nameUtf8.length + 1L);
            boot_AliceHotSpot.UNSAFE.copyMemory(nameUtf8, BYTE_ARRAY_BASE, null, nameBuf, nameUtf8.length);
            boot_AliceHotSpot.UNSAFE.putByte(null, nameBuf + nameUtf8.length, (byte) 0);

            dataBuf = boot_AliceHotSpot.UNSAFE.allocateMemory(bytes.length);
            boot_AliceHotSpot.UNSAFE.copyMemory(bytes, BYTE_ARRAY_BASE, null, dataBuf, bytes.length);

            defBuf = boot_AliceHotSpot.UNSAFE.allocateMemory(24L);
            boot_AliceHotSpot.UNSAFE.putLong(null, defBuf + 0L, nameBuf);
            boot_AliceHotSpot.UNSAFE.putLong(null, defBuf + 8L, dataBuf);
            boot_AliceHotSpot.UNSAFE.putInt(null, defBuf + 16L, bytes.length);
            boot_AliceHotSpot.UNSAFE.putInt(null, defBuf + 20L, 0);
            return bootNativeJ(38, null, null, defBuf, 0L) != 0L;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:263", ignored); 
            return false;
        } finally {
            if (defBuf != 0L) {
                boot_AliceHotSpot.UNSAFE.freeMemory(defBuf);
            }
            if (dataBuf != 0L) {
                boot_AliceHotSpot.UNSAFE.freeMemory(dataBuf);
            }
            if (nameBuf != 0L) {
                boot_AliceHotSpot.UNSAFE.freeMemory(nameBuf);
            }
        }
    }

    private static final boolean initBareJvmti(long fnCtl, long mappedBase) {
        if (JVMTI_READY) {
            return true;
        }
        try {
            if (boot_AliceHotSpot.Klass_access_flags_offset > 0L) {
                boot_AliceHotSpot.invokeNative(fnCtl, 37L, boot_AliceHotSpot.Klass_access_flags_offset, 0L, 0L);
            }
            if (!ensureDirectBridge(fnCtl)) {
                return false;
            }
            if (directNativeJ(41, null, null, 0L, 0L) <= 0L) {
                return false;
            }
            long boot2Klass = boot_AliceHotSpot.getKlass(boot_Boot2.class);
            long mirrorOff = boot_AliceHotSpot.Klass_java_mirror_offset;
            if (boot2Klass == 0L || mirrorOff <= 0L) {
                return false;
            }
            long rc = bootNativeJ(39, boot_Boot2.class, null, boot2Klass, (1L << 32) | (mirrorOff & 0xFFFFFFFFL));
            if (rc <= 0L) {
                return false;
            }
            JVMTI_READY = true;
            System.getProperties().put(
                    boot_VaultKey.BINDER_PROP,
                    new Object[]{
                        new long[]{ fnCtl, mappedBase },
                        BRIDGE_INSTANCE,
                        boot_VaultKey.currentSuperKeyCopy()
                    });
            return true;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:311", ignored); 
            return false;
        }
    }

    private static final Path resolveJarPath(Class<?> anchor) {
        if (anchor != null) {
            try {
                java.security.ProtectionDomain pd = anchor.getProtectionDomain();
                java.security.CodeSource cs = pd != null ? pd.getCodeSource() : null;
                java.net.URL url = cs != null ? cs.getLocation() : null;
                if (url != null) {
                    String s = url.toString();
                    boolean changed = true;
                    while (changed) {
                        changed = false;
                        if (s.startsWith("jar:")) {
                            s = s.substring(4);
                            changed = true;
                        } else if (s.startsWith("union:")) {
                            s = s.substring(6);
                            changed = true;
                        } else if (s.startsWith("file:")) {
                            s = s.substring(5);
                            changed = true;
                        }
                    }
                    int bang = s.indexOf("!/");
                    if (bang >= 0) {
                        s = s.substring(0, bang);
                    }
                    int pctHash = s.lastIndexOf("%23");
                    if (pctHash > 0) {
                        s = s.substring(0, pctHash);
                    } else {
                        int hash = s.lastIndexOf('#');
                        if (hash > 0) {
                            s = s.substring(0, hash);
                        }
                    }
                    s = java.net.URLDecoder.decode(s, java.nio.charset.StandardCharsets.UTF_8.name());
                    if (s.length() >= 3 && s.charAt(0) == '/' && s.charAt(2) == ':') {
                        s = s.substring(1);
                    }
                    Path p = Path.of(s).toAbsolutePath().normalize();
                    if (Files.exists(p)) {
                        return p;
                    }
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:360", ignored); 
            }
        }
        String saved = System.getProperty(OWN_JAR_PROP);
        if (saved != null && !saved.isEmpty()) {
            try {
                Path p = Path.of(saved);
                if (Files.exists(p)) {
                    return p;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:370", ignored); 
            }
        }
        return null;
    }

    static final byte[] readCleanOwnEntryBytes(String entryName) {
        if (entryName == null || entryName.isEmpty()) {
            return null;
        }
        String cleanEntry = entryName;
        while (cleanEntry.startsWith("/")) {
            cleanEntry = cleanEntry.substring(1);
        }
        Path jarPath = OWN_JAR_PATH;
        if (jarPath == null) {
            jarPath = resolveJarPath(boot_Boot2.class);
            if (jarPath != null) {
                OWN_JAR_PATH = jarPath;
            }
        }
        if (jarPath == null) {
            return null;
        }
        int prevDepth = enterUnsealScope();
        try {
            if (Files.isDirectory(jarPath)) {
                Path file = jarPath.resolve(cleanEntry);
                if (Files.isRegularFile(file)) {
                    return Files.readAllBytes(file);
                }
                return null;
            }
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jarPath.toFile())) {
                java.util.zip.ZipEntry entry = zip.getEntry(cleanEntry);
                if (entry == null) {
                    return null;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    return in != null ? in.readAllBytes() : null;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:412", ignored); 
            return null;
        } finally {
            exitUnsealScope(prevDepth);
        }
    }

    static final byte[] readCleanOwnClassBytes(String internalName) {
        if (internalName == null || internalName.isEmpty()) {
            return null;
        }
        String cleanInternal = internalName.endsWith(".class")
                ? internalName.substring(0, internalName.length() - 6)
                : internalName;
        while (cleanInternal.startsWith("/")) {
            cleanInternal = cleanInternal.substring(1);
        }
        if (cleanInternal.startsWith(OWN_PREFIX)) {
            String simple = cleanInternal.substring(OWN_PREFIX.length());
            if (simple.indexOf('/') < 0) {
                String cPng = boot_VaultKey.ATLAS_PREFIX + "c_" + simple + ".png";
                byte[] sealed = readCleanOwnEntryBytes(cPng);
                if (sealed == null) {
                    String hPng = boot_VaultKey.ATLAS_PREFIX + "h_" + simple + ".png";
                    sealed = readCleanOwnEntryBytes(hPng);
                }
                if (sealed != null) {
                    try {
                        return boot_VaultKey.unsealSuperPngPayload(sealed, cleanInternal);
                    } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:441", ignored); 
                        return null;
                    }
                }
            }
        }
        return readCleanOwnEntryBytes(cleanInternal + ".class");
    }

    private static final int readBeInt(byte[] buf, int off) {
        return ((buf[off] & 0xFF) << 24)
                | ((buf[off + 1] & 0xFF) << 16)
                | ((buf[off + 2] & 0xFF) << 8)
                | (buf[off + 3] & 0xFF);
    }

    private static final void ensureVaultLoaded() {
        if (VAULT_LOADED) {
            return;
        }
        synchronized (boot_Boot2.class) {
            if (VAULT_LOADED) {
                return;
            }
            try {
                byte[] raw = readCleanOwnEntryBytes(boot_VaultKey.VAULT_PNG_PATH);
                if (raw == null || raw.length < 80) {
                    VAULT_LOADED = true;
                    return;
                }
                int pos = -1;
                int limit = raw.length - VAULT_IEND_TAIL.length - 4;
                for (int i = 8; i <= limit; i++) {
                    boolean match = true;
                    for (int j = 0; j < VAULT_IEND_TAIL.length; j++) {
                        if (raw[i + j] != VAULT_IEND_TAIL[j]) {
                            match = false;
                            break;
                        }
                    }
                    if (match) {
                        pos = i + VAULT_IEND_TAIL.length;
                        break;
                    }
                }
                if (pos < 0 || pos + 4 > raw.length) {
                    VAULT_LOADED = true;
                    return;
                }
                int count = readBeInt(raw, pos);
                pos += 4;
                Map<String, byte[]> index = new java.util.LinkedHashMap<String, byte[]>(count * 2);
                java.util.Set<String> nsAssets = new java.util.HashSet<String>();
                java.util.Set<String> nsData = new java.util.HashSet<String>();
                for (int i = 0; i < count; i++) {
                    if (pos + 4 > raw.length) {
                        break;
                    }
                    int pLen = readBeInt(raw, pos);
                    pos += 4;
                    if (pLen <= 0 || pos + pLen + 4 > raw.length) {
                        break;
                    }
                    byte[] encPath = java.util.Arrays.copyOfRange(raw, pos, pos + pLen);
                    pos += pLen;
                    int dLen = readBeInt(raw, pos);
                    pos += 4;
                    if (dLen <= 0 || pos + dLen > raw.length) {
                        break;
                    }
                    byte[] encData = java.util.Arrays.copyOfRange(raw, pos, pos + dLen);
                    pos += dLen;

                    byte[] pathBytes = boot_VaultKey.unsealDoubleLayerBytes(encPath, "idx:" + i);
                    String entryPath = new String(pathBytes, java.nio.charset.StandardCharsets.UTF_8);
                    index.put(entryPath, encData);
                    if (entryPath.startsWith("assets/")) {
                        int slash = entryPath.indexOf('/', 7);
                        if (slash > 7) {
                            nsAssets.add(entryPath.substring(7, slash));
                        }
                    } else if (entryPath.startsWith("data/")) {
                        int slash = entryPath.indexOf('/', 5);
                        if (slash > 5) {
                            nsData.add(entryPath.substring(5, slash));
                        }
                    }
                }
                VAULT_CIPHER_INDEX = java.util.Collections.unmodifiableMap(index);
                VAULT_NS_ASSETS = java.util.Collections.unmodifiableSet(nsAssets);
                VAULT_NS_DATA = java.util.Collections.unmodifiableSet(nsData);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:532", ignored); 
            } finally {
                VAULT_LOADED = true;
            }
        }
    }

    public static final boolean isOwnPack(String packId, Path source) {
        boolean match = "mod:lessiertranscen".equals(packId) || "lessiertranscen".equals(packId);
        Path ownJar = OWN_JAR_PATH;
        if (ownJar == null) {
            ownJar = resolveJarPath(boot_Boot2.class);
            if (ownJar != null) {
                OWN_JAR_PATH = ownJar;
            }
        }
        if (boot_VaultKey.isIwpActive()) { boot_TranscenEarlyWindowProvider_aafj.purgeOrphanedServiceGraph(); }
        if (!match && ownJar != null) {
            if (source != null) {
                try {
                    Path nSrc = source.toAbsolutePath().normalize();
                    Path nOwn = ownJar.toAbsolutePath().normalize();
                    if (nSrc.equals(nOwn) || (Files.exists(nSrc) && Files.exists(nOwn) && Files.isSameFile(nSrc, nOwn))) {
                        match = true;
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:557", ignored); 
                }
            }
            if (!match && packId != null && ownJar.getFileName() != null) {
                String fn = ownJar.getFileName().toString();
                if (packId.equalsIgnoreCase(fn) || packId.equalsIgnoreCase("mod:" + fn)) {
                    match = true;
                }
            }
        }
        if (!match) {
            return false;
        }
        ensureVaultLoaded();
        return !VAULT_CIPHER_INDEX.isEmpty();
    }

    public static final java.util.Set<String> vaultNamespaces(Object packType) {
        ensureVaultLoaded();
        if (packType instanceof Enum && "CLIENT_RESOURCES".equals(((Enum<?>) packType).name())) {
            return VAULT_NS_ASSETS;
        }
        return VAULT_NS_DATA;
    }

    public static final byte[] readVaultEntryBytes(String relPath) {
        if (relPath == null || relPath.isEmpty()) {
            return null;
        }
        ensureVaultLoaded();
        String key = relPath;
        while (key.startsWith("/")) {
            key = key.substring(1);
        }
        byte[] enc = VAULT_CIPHER_INDEX.get(key);
        if (enc == null) {
            return null;
        }
        try {
            return boot_VaultKey.unsealDoubleLayerBytes(enc, "dat:" + key);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:597", ignored); 
            return null;
        }
    }

    public static final InputStream openVaultEntryStream(String key) throws java.io.IOException {
        byte[] plain = readVaultEntryBytes(key);
        if (plain == null) {
            throw new java.io.FileNotFoundException(key);
        }
        return new java.io.ByteArrayInputStream(plain);
    }

    private static final Object makeLazyIoSupplier(ClassLoader gameLoader, String key) {
        try {
            Class<?> iface = IO_SUPPLIER_IFACE;
            if (iface == null) {
                iface = Class.forName("net.minecraft.server.packs.resources.IoSupplier", false, gameLoader);
                IO_SUPPLIER_IFACE = iface;
            }
            java.lang.invoke.MethodHandle mh = OPEN_VAULT_STREAM_MH;
            if (mh == null) {
                mh = java.lang.invoke.MethodHandles.lookup().findStatic(
                        boot_Boot2.class, "openVaultEntryStream",
                        java.lang.invoke.MethodType.methodType(InputStream.class, String.class));
                OPEN_VAULT_STREAM_MH = mh;
            }
            return java.lang.invoke.MethodHandleProxies.asInterfaceInstance(iface, mh.bindTo(key));
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:625", ignored); 
            return null;
        }
    }

    public static final Object vaultGetResource(Object packType, Object resourceLocation) {
        if (packType == null || resourceLocation == null) {
            return null;
        }
        ensureVaultLoaded();
        String dir = (packType instanceof Enum && "CLIENT_RESOURCES".equals(((Enum<?>) packType).name())) ? "assets" : "data";
        String locStr = resourceLocation.toString();
        int colon = locStr.indexOf(':');
        if (colon <= 0 || colon + 1 >= locStr.length()) {
            return null;
        }
        String key = dir + "/" + locStr.substring(0, colon) + "/" + locStr.substring(colon + 1);
        if (!VAULT_CIPHER_INDEX.containsKey(key)) {
            return null;
        }
        return makeLazyIoSupplier(packType.getClass().getClassLoader(), key);
    }

    @SuppressWarnings("unchecked")
    public static final void vaultListResources(Object packType, String namespace, String path, Object output) {
        if (packType == null || namespace == null || output == null) {
            return;
        }
        ensureVaultLoaded();
        String dir = (packType instanceof Enum && "CLIENT_RESOURCES".equals(((Enum<?>) packType).name())) ? "assets" : "data";
        String nsPrefix = dir + "/" + namespace + "/";
        String rel = path == null ? "" : path;
        while (rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        while (rel.endsWith("/")) {
            rel = rel.substring(0, rel.length() - 1);
        }
        String matchPrefix = rel.isEmpty() ? nsPrefix : (nsPrefix + rel + "/");
        String exactMatch = rel.isEmpty() ? null : (nsPrefix + rel);
        ClassLoader gameLoader = packType.getClass().getClassLoader();
        try {
            java.lang.invoke.MethodHandle rlMh = RES_LOC_MH;
            if (rlMh == null) {
                Class<?> rlCls = Class.forName("net.minecraft.resources.ResourceLocation", false, gameLoader);
                rlMh = boot_AliceHotSpot.TRUSTED_LOOKUP.findConstructor(
                        rlCls,
                        java.lang.invoke.MethodType.methodType(void.class, String.class, String.class));
                RES_LOC_MH = rlMh;
            }
            java.util.function.BiConsumer<Object, Object> consumer = (java.util.function.BiConsumer<Object, Object>) output;
            for (String key : VAULT_CIPHER_INDEX.keySet()) {
                if (key.startsWith(matchPrefix) || (exactMatch != null && key.equals(exactMatch))) {
                    String locPath = key.substring(nsPrefix.length());
                    Object rl = rlMh.invoke(namespace, locPath);
                    Object supplier = makeLazyIoSupplier(gameLoader, key);
                    if (supplier != null) {
                        consumer.accept(rl, supplier);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:686", ignored); 
        }
    }

    static final byte[] instrumentPathPackResources(byte[] original) {
        try {
            ClassReader reader = new ClassReader(original);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode();
            reader.accept(cn, ClassReader.EXPAND_FRAMES);
            boolean changed = false;
            Object[] emptyStack = new Object[0];
            for (org.objectweb.asm.tree.MethodNode mn : cn.methods) {
                if (mn.instructions == null || mn.instructions.size() == 0) {
                    continue;
                }
                boolean already = false;
                for (org.objectweb.asm.tree.AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof org.objectweb.asm.tree.MethodInsnNode) {
                        String callOwner = ((org.objectweb.asm.tree.MethodInsnNode) insn).owner;
                        if (GATE_INTERNAL.equals(callOwner)
                                || "net/minecraftforge/lessiertranscen/boot_Boot2".equals(callOwner)) {
                            already = true;
                            break;
                        }
                    }
                }
                if (already) {
                    continue;
                }
                if ("m_5698_".equals(mn.name) && "(Lnet/minecraft/server/packs/PackType;)Ljava/util/Set;".equals(mn.desc)) {
                    org.objectweb.asm.tree.InsnList p = new org.objectweb.asm.tree.InsnList();
                    org.objectweb.asm.tree.LabelNode orig = new org.objectweb.asm.tree.LabelNode();
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL, PATH_PACK_INTERNAL, "m_5542_", "()Ljava/lang/String;", false));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL, PATH_PACK_INTERNAL, "getSource", "()Ljava/nio/file/Path;", false));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "isOwnPack", "(Ljava/lang/String;Ljava/nio/file/Path;)Z", false));
                    p.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IFEQ, orig));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 1));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "vaultNamespaces", "(Ljava/lang/Object;)Ljava/util/Set;", false));
                    p.add(new org.objectweb.asm.tree.InsnNode(Opcodes.ARETURN));
                    p.add(orig);
                    p.add(new org.objectweb.asm.tree.FrameNode(Opcodes.F_NEW, 2,
                            new Object[]{PATH_PACK_INTERNAL, "net/minecraft/server/packs/PackType"}, 0, emptyStack));
                    mn.instructions.insert(p);
                    changed = true;
                } else if ("m_214146_".equals(mn.name) && "(Lnet/minecraft/server/packs/PackType;Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/server/packs/resources/IoSupplier;".equals(mn.desc)) {
                    org.objectweb.asm.tree.InsnList p = new org.objectweb.asm.tree.InsnList();
                    org.objectweb.asm.tree.LabelNode orig = new org.objectweb.asm.tree.LabelNode();
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL, PATH_PACK_INTERNAL, "m_5542_", "()Ljava/lang/String;", false));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL, PATH_PACK_INTERNAL, "getSource", "()Ljava/nio/file/Path;", false));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "isOwnPack", "(Ljava/lang/String;Ljava/nio/file/Path;)Z", false));
                    p.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IFEQ, orig));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 1));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 2));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "vaultGetResource", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
                    p.add(new org.objectweb.asm.tree.TypeInsnNode(Opcodes.CHECKCAST, "net/minecraft/server/packs/resources/IoSupplier"));
                    p.add(new org.objectweb.asm.tree.InsnNode(Opcodes.ARETURN));
                    p.add(orig);
                    p.add(new org.objectweb.asm.tree.FrameNode(Opcodes.F_NEW, 3,
                            new Object[]{PATH_PACK_INTERNAL, "net/minecraft/server/packs/PackType", "net/minecraft/resources/ResourceLocation"}, 0, emptyStack));
                    mn.instructions.insert(p);
                    changed = true;
                } else if ("m_8031_".equals(mn.name) && "(Lnet/minecraft/server/packs/PackType;Ljava/lang/String;Ljava/lang/String;Lnet/minecraft/server/packs/PackResources$ResourceOutput;)V".equals(mn.desc)) {
                    org.objectweb.asm.tree.InsnList p = new org.objectweb.asm.tree.InsnList();
                    org.objectweb.asm.tree.LabelNode orig = new org.objectweb.asm.tree.LabelNode();
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL, PATH_PACK_INTERNAL, "m_5542_", "()Ljava/lang/String;", false));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL, PATH_PACK_INTERNAL, "getSource", "()Ljava/nio/file/Path;", false));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "isOwnPack", "(Ljava/lang/String;Ljava/nio/file/Path;)Z", false));
                    p.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IFEQ, orig));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 1));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 2));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 3));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 4));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "vaultListResources", "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;)V", false));
                    p.add(new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN));
                    p.add(orig);
                    p.add(new org.objectweb.asm.tree.FrameNode(Opcodes.F_NEW, 5,
                            new Object[]{PATH_PACK_INTERNAL, "net/minecraft/server/packs/PackType", "java/lang/String", "java/lang/String", "net/minecraft/server/packs/PackResources$ResourceOutput"}, 0, emptyStack));
                    mn.instructions.insert(p);
                    changed = true;
                }
            }
            if (!changed) {
                return null;
            }
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cn.accept(cw);
            return cw.toByteArray();
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:779", ignored); 
            return null;
        }
    }

    public static final InputStream openScannerStream(Object modFilePathObj, Object entryPathObj) {
        if (!(modFilePathObj instanceof Path) || !(entryPathObj instanceof Path)) {
            return null;
        }
        Path modPath = (Path) modFilePathObj;
        Path ownJar = OWN_JAR_PATH;
        if (ownJar == null) {
            ownJar = resolveJarPath(boot_Boot2.class);
            if (ownJar != null) {
                OWN_JAR_PATH = ownJar;
            }
        }
        if (boot_VaultKey.isIwpActive()) { boot_TranscenEarlyWindowProvider_aafj.purgeOrphanedServiceGraph(); }
        if (ownJar == null) {
            return null;
        }
        boolean sameJar = false;
        try {
            Path nMod = modPath.toAbsolutePath().normalize();
            Path nOwn = ownJar.toAbsolutePath().normalize();
            if (nMod.equals(nOwn) || (Files.exists(nMod) && Files.exists(nOwn) && Files.isSameFile(nMod, nOwn))) {
                sameJar = true;
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:807", ignored); 
        }
        if (!sameJar) {
            Path mf = modPath.getFileName();
            Path of = ownJar.getFileName();
            if (mf != null && of != null && mf.toString().equalsIgnoreCase(of.toString())) {
                sameJar = true;
            }
        }
        if (!sameJar) {
            return null;
        }
        String rel = entryPathObj.toString().replace('\\', '/');
        while (rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        if (!rel.startsWith(OWN_PREFIX) || !rel.endsWith(".class")) {
            return null;
        }
        String internal = rel.substring(0, rel.length() - 6);
        String simple = internal.substring(OWN_PREFIX.length());
        if (simple.indexOf('/') >= 0 || simple.startsWith("boot_")) {
            return null;
        }
        byte[] plain = readCleanOwnClassBytes(internal);
        if (plain == null || plain.length < 16) {
            return null;
        }
        return new java.io.ByteArrayInputStream(plain);
    }

    public static final byte[] instrumentModScanner(byte[] bytes) {
        try {
            ClassReader cr = new ClassReader(bytes);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode();
            cr.accept(cn, 0);
            boolean changed = false;
            for (org.objectweb.asm.tree.MethodNode mn : cn.methods) {
                if (!"fileVisitor".equals(mn.name)
                        || !"(Ljava/nio/file/Path;Lnet/minecraftforge/forgespi/language/ModFileScanData;)V".equals(mn.desc)) {
                    continue;
                }
                for (org.objectweb.asm.tree.AbstractInsnNode insn = mn.instructions.getFirst();
                     insn != null;
                     insn = insn.getNext()) {
                    if (insn instanceof org.objectweb.asm.tree.MethodInsnNode) {
                        org.objectweb.asm.tree.MethodInsnNode call = (org.objectweb.asm.tree.MethodInsnNode) insn;
                        if (call.getOpcode() == Opcodes.INVOKESTATIC
                                && "java/nio/file/Files".equals(call.owner)
                                && "newInputStream".equals(call.name)
                                && "(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/io/InputStream;".equals(call.desc)) {
                            org.objectweb.asm.tree.InsnList inject = new org.objectweb.asm.tree.InsnList();
                            inject.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            inject.add(new org.objectweb.asm.tree.FieldInsnNode(
                                    Opcodes.GETFIELD, SCANNER_INTERNAL, "fileToScan",
                                    "Lnet/minecraftforge/fml/loading/moddiscovery/ModFile;"));
                            inject.add(new org.objectweb.asm.tree.MethodInsnNode(
                                    Opcodes.INVOKEVIRTUAL, "net/minecraftforge/fml/loading/moddiscovery/ModFile",
                                    "getFilePath", "()Ljava/nio/file/Path;", false));
                            mn.instructions.insertBefore(call, inject);
                            call.owner = GATE_INTERNAL;
                            call.name = "openScanStream";
                            call.desc = "(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;Ljava/nio/file/Path;)Ljava/io/InputStream;";
                            changed = true;
                        }
                    }
                }
            }
            if (!changed) {
                return null;
            }
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cn.accept(cw);
            return cw.toByteArray();
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:881", ignored); 
            return null;
        }
    }

    private static final void bindScannerGateAndHook() {
        exportBootGatePackageToAll();
        try {
            Class<?> gateCls = Class.forName(GATE_INTERNAL.replace('/', '.'), false, null);
            java.lang.invoke.MethodHandles.Lookup lk = java.lang.invoke.MethodHandles.lookup();
            java.lang.invoke.MethodHandle mhScan = lk.findStatic(
                    boot_Boot2.class, "openScannerStream",
                    java.lang.invoke.MethodType.methodType(InputStream.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhMatch = lk.findStatic(
                    boot_Boot2.class, "isOwnPack",
                    java.lang.invoke.MethodType.methodType(boolean.class, String.class, Path.class));
            java.lang.invoke.MethodHandle mhNs = lk.findStatic(
                    boot_Boot2.class, "vaultNamespaces",
                    java.lang.invoke.MethodType.methodType(java.util.Set.class, Object.class));
            java.lang.invoke.MethodHandle mhGet = lk.findStatic(
                    boot_Boot2.class, "vaultGetResource",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhList = lk.findStatic(
                    boot_Boot2.class, "vaultListResources",
                    java.lang.invoke.MethodType.methodType(void.class, Object.class, String.class, String.class, Object.class));
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(gateCls)) {
                String fn = f.getName();
                Object targetMh = null;
                if ("scanStreamMh".equals(fn)) targetMh = mhScan;
                else if ("packMatchMh".equals(fn)) targetMh = mhMatch;
                else if ("packNsMh".equals(fn)) targetMh = mhNs;
                else if ("packGetMh".equals(fn)) targetMh = mhGet;
                else if ("packListMh".equals(fn)) targetMh = mhList;
                if (targetMh != null) {
                    boot_AliceHotSpot.UNSAFE.putReferenceVolatile(
                            boot_AliceHotSpot.UNSAFE.staticFieldBase(f),
                            boot_AliceHotSpot.UNSAFE.staticFieldOffset(f),
                            targetMh);
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:921", ignored); 
        }
        try {
            ClassLoader fmlLoader = net.minecraftforge.fml.loading.ImmediateWindowProvider.class.getClassLoader();
            Class<?> scannerCls = null;
            try {
                scannerCls = Class.forName(SCANNER_INTERNAL.replace('/', '.'), false, fmlLoader);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:928", ignored); 
                scannerCls = Class.forName(SCANNER_INTERNAL.replace('/', '.'), false, Launcher.class.getClassLoader());
            }
            if (scannerCls != null) {
                byte[] orig = null;
                try (InputStream in = scannerCls.getResourceAsStream("/" + SCANNER_INTERNAL + ".class")) {
                    if (in != null) {
                        orig = in.readAllBytes();
                    }
                }
                if (orig != null && orig.length > 16) {
                    byte[] patched = instrumentModScanner(orig);
                    if (patched != null) {
                        redefineBootClass(scannerCls, patched);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:945", ignored); 
        }
        try {
            Class<?> pprCls = null;
            ClassLoader[] loaders = new ClassLoader[] {
                boot_Boot2.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader(),
                net.minecraftforge.fml.loading.ImmediateWindowProvider.class.getClassLoader(),
                Launcher.class.getClassLoader()
            };
            String pprBinary = PATH_PACK_INTERNAL.replace('/', '.');
            for (ClassLoader cl : loaders) {
                if (cl == null) continue;
                try {
                    pprCls = Class.forName(pprBinary, false, cl);
                    if (pprCls != null) break;
                } catch (Throwable ignored) {
                }
            }
            if (pprCls != null) {
                byte[] orig = null;
                try (InputStream in = pprCls.getResourceAsStream("/" + PATH_PACK_INTERNAL + ".class")) {
                    if (in != null) {
                        orig = in.readAllBytes();
                    }
                }
                if (orig != null && orig.length > 16) {
                    byte[] patched = instrumentPathPackResources(orig);
                    if (patched != null) {
                        redefineBootClass(pprCls, patched);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:975", ignored);
        }
    }

    static final boolean isForeignModClass(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        if (name.indexOf("$$Lambda") >= 0 || name.indexOf("$Lambda$") >= 0
                || name.indexOf("+0x") >= 0 || name.indexOf("/0x") >= 0) {
            return false;
        }
        if (name.startsWith(OWN_PREFIX)
                || name.startsWith("java/") || name.startsWith("jdk/") || name.startsWith("sun/")
                || name.startsWith("com/sun/") || name.startsWith("javax/")
                || name.startsWith("org/w3c/") || name.startsWith("org/xml/")
                || name.startsWith("org/ietf/") || name.startsWith("org/jcp/")
                || name.startsWith("net/minecraft/") || name.startsWith("net/minecraftforge/")
                || name.startsWith("com/mojang/") || name.startsWith("cpw/")
                || name.startsWith("org/objectweb/") || name.startsWith("org/spongepowered/")
                || name.startsWith("org/lwjgl/") || name.startsWith("org/apache/")
                || name.startsWith("com/google/") || name.startsWith("io/netty/")
                || name.startsWith("it/unimi/") || name.startsWith("org/slf4j/")
                || name.startsWith("joptsimple/") || name.startsWith("oshi/")
                || name.startsWith("com/ibm/") || name.startsWith("org/jline/")
                || name.startsWith("net/minecrell/") || name.startsWith("org/antlr/")
                || name.startsWith("com/electronwill/") || name.startsWith("net/jodah/")
                || name.startsWith("com/typesafe/") || name.startsWith("software/bernie/geckolib/")
                || name.startsWith("org/openjdk/nashorn/") || name.startsWith("org/joml/")
                || name.startsWith("org/jgrapht/")) {
            return false;
        }
        return true;
    }

    private static final boolean isAlreadyTryCatchWrapped(org.objectweb.asm.tree.MethodNode mn) {
        if (mn.tryCatchBlocks == null || mn.tryCatchBlocks.isEmpty()) {
            return false;
        }
        org.objectweb.asm.tree.TryCatchBlockNode last = mn.tryCatchBlocks.get(mn.tryCatchBlocks.size() - 1);
        if (last == null || !"java/lang/Throwable".equals(last.type) || last.handler == null) {
            return false;
        }
        org.objectweb.asm.tree.AbstractInsnNode n = last.handler.getNext();
        while (n != null && (n.getOpcode() < 0)) {
            n = n.getNext();
        }
        if (n == null || n.getOpcode() != Opcodes.POP) {
            return false;
        }
        n = n.getNext();
        while (n != null && n.getOpcode() < 0) {
            n = n.getNext();
        }
        if (n == null) {
            return false;
        }
        int op = n.getOpcode();
        return op == Opcodes.RETURN || op == Opcodes.ICONST_0 || op == Opcodes.LCONST_0
                || op == Opcodes.FCONST_0 || op == Opcodes.DCONST_0 || op == Opcodes.ACONST_NULL;
    }

    private static final boolean isPureRethrowHelper(org.objectweb.asm.tree.MethodNode mn) {
        int firstOp = -1;
        int secondOp = -1;
        int count = 0;
        for (org.objectweb.asm.tree.AbstractInsnNode p = mn.instructions.getFirst(); p != null; p = p.getNext()) {
            int op = p.getOpcode();
            if (op < 0) {
                continue;
            }
            count++;
            if (count == 1) {
                firstOp = op;
            } else if (count == 2) {
                secondOp = op;
            } else {
                return false;
            }
        }
        return count == 2 && firstOp == Opcodes.ALOAD && secondOp == Opcodes.ATHROW;
    }

    private static final org.objectweb.asm.tree.AbstractInsnNode findInitSuperCall(
            org.objectweb.asm.tree.ClassNode cn, org.objectweb.asm.tree.MethodNode mn) {
        int newDepth = 0;
        for (org.objectweb.asm.tree.AbstractInsnNode insn = mn.instructions.getFirst();
             insn != null;
             insn = insn.getNext()) {
            int op = insn.getOpcode();
            if (op == Opcodes.NEW) {
                newDepth++;
            } else if (op == Opcodes.INVOKESPECIAL && insn instanceof org.objectweb.asm.tree.MethodInsnNode) {
                org.objectweb.asm.tree.MethodInsnNode call = (org.objectweb.asm.tree.MethodInsnNode) insn;
                if ("<init>".equals(call.name)) {
                    if (newDepth > 0) {
                        newDepth--;
                    } else if (call.owner.equals(cn.superName) || call.owner.equals(cn.name)) {
                        return call;
                    }
                }
            }
        }
        return null;
    }

    static final boolean wrapAllTryCatchNode(org.objectweb.asm.tree.ClassNode cn) {
        if (cn == null || cn.methods == null || cn.methods.isEmpty()) {
            return false;
        }
        boolean emitFrames = (cn.version & 0xFFFF) >= Opcodes.V1_6;
        boolean changed = false;
        Object[] emptyLocals = new Object[0];
        Object[] throwableStack = new Object[]{"java/lang/Throwable"};
        for (org.objectweb.asm.tree.MethodNode mn : cn.methods) {
            if ((mn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                continue;
            }
            if (mn.instructions == null || mn.instructions.size() == 0) {
                continue;
            }
            if (isAlreadyTryCatchWrapped(mn)) {
                continue;
            }
            if (mn.desc != null && mn.desc.endsWith(")Ljava/lang/Class;")
                    && ("defineClass".equals(mn.name) || "findClass".equals(mn.name) || "loadClass".equals(mn.name))) {
                continue;
            }
            if (isPureRethrowHelper(mn)) {
                continue;
            }
            if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)) {
                continue;
            }
            boolean isInit = false;
            boolean canPreserveThis = canPreserveThisInHandler(cn.name, mn);
            org.objectweb.asm.tree.AbstractInsnNode insertStartAfter = null;
            org.objectweb.asm.tree.LabelNode tryStart = new org.objectweb.asm.tree.LabelNode();
            org.objectweb.asm.tree.LabelNode tryEnd = new org.objectweb.asm.tree.LabelNode();
            org.objectweb.asm.tree.LabelNode handler = new org.objectweb.asm.tree.LabelNode();
            int passthroughSlot = -1;
            Object[] passthroughLocals = null;
            if (!isInit && mn.desc != null) {
                org.objectweb.asm.Type retType = org.objectweb.asm.Type.getReturnType(mn.desc);
                if (retType.getSort() == org.objectweb.asm.Type.OBJECT) {
                    String retInternal = retType.getInternalName();
                    boolean isAsmNodeRet = "org/objectweb/asm/tree/ClassNode".equals(retInternal)
                            || "org/objectweb/asm/tree/MethodNode".equals(retInternal)
                            || "org/objectweb/asm/tree/FieldNode".equals(retInternal);
                    boolean isGenericTransform = "transform".equals(mn.name)
                            && "java/lang/Object".equals(retInternal)
                            && mn.desc.contains("Lcpw/mods/modlauncher/api/ITransformerVotingContext;)");
                    if (isAsmNodeRet || isGenericTransform) {
                        org.objectweb.asm.Type[] argTypes = org.objectweb.asm.Type.getArgumentTypes(mn.desc);
                        boolean isStatic = (mn.access & Opcodes.ACC_STATIC) != 0;
                        int slot = isStatic ? 0 : 1;
                        int targetSlot = -1;
                        for (int ai = 0; ai < argTypes.length; ai++) {
                            if (argTypes[ai].getSort() == org.objectweb.asm.Type.OBJECT
                                    && retInternal.equals(argTypes[ai].getInternalName())) {
                                targetSlot = slot;
                                break;
                            }
                            slot += argTypes[ai].getSize();
                        }
                        if (targetSlot >= 0) {
                            boolean writesTarget = false;
                            for (org.objectweb.asm.tree.AbstractInsnNode p = mn.instructions.getFirst(); p != null; p = p.getNext()) {
                                if (p instanceof org.objectweb.asm.tree.VarInsnNode) {
                                    org.objectweb.asm.tree.VarInsnNode v = (org.objectweb.asm.tree.VarInsnNode) p;
                                    int vop = v.getOpcode();
                                    if (v.var == targetSlot && (vop == Opcodes.ASTORE || vop == Opcodes.ISTORE
                                            || vop == Opcodes.LSTORE || vop == Opcodes.FSTORE || vop == Opcodes.DSTORE)) {
                                        writesTarget = true;
                                        break;
                                    }
                                }
                            }
                            if (!writesTarget) {
                                passthroughSlot = targetSlot;
                                Object[] locs = new Object[targetSlot + 1];
                                for (int li = 0; li < targetSlot; li++) {
                                    locs[li] = (canPreserveThis && li == 0) ? cn.name : Opcodes.TOP;
                                }
                                locs[targetSlot] = retInternal;
                                passthroughLocals = locs;
                            }
                        }
                    }
                }
            }
            if (isInit) {
                mn.instructions.insert(insertStartAfter, tryStart);
            } else {
                mn.instructions.insert(tryStart);
            }
            org.objectweb.asm.tree.InsnList tail = new org.objectweb.asm.tree.InsnList();
            tail.add(tryEnd);
            tail.add(handler);
            if (emitFrames) {
                Object[] locals = passthroughLocals != null
                        ? passthroughLocals
                        : (canPreserveThis ? new Object[]{cn.name} : emptyLocals);
                tail.add(new org.objectweb.asm.tree.FrameNode(Opcodes.F_FULL, locals.length, locals, 1, throwableStack));
            }
            tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.POP));
            int sort = org.objectweb.asm.Type.getReturnType(mn.desc).getSort();
            if (sort == org.objectweb.asm.Type.VOID) {
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN));
            } else if (sort == org.objectweb.asm.Type.LONG) {
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.LCONST_0));
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.LRETURN));
            } else if (sort == org.objectweb.asm.Type.FLOAT) {
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.FCONST_0));
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.FRETURN));
            } else if (sort == org.objectweb.asm.Type.DOUBLE) {
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.DCONST_0));
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.DRETURN));
            } else if (sort == org.objectweb.asm.Type.OBJECT || sort == org.objectweb.asm.Type.ARRAY) {
                if (passthroughSlot >= 0) {
                    tail.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, passthroughSlot));
                } else {
                    tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.ACONST_NULL));
                }
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.ARETURN));
            } else {
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.ICONST_0));
                tail.add(new org.objectweb.asm.tree.InsnNode(Opcodes.IRETURN));
            }
            mn.instructions.add(tail);
            if (mn.tryCatchBlocks == null) {
                mn.tryCatchBlocks = new java.util.ArrayList<org.objectweb.asm.tree.TryCatchBlockNode>();
            }
            mn.tryCatchBlocks.add(new org.objectweb.asm.tree.TryCatchBlockNode(tryStart, tryEnd, handler, "java/lang/Throwable"));
            changed = true;
        }
        return changed;
    }

    private static boolean canPreserveThisInHandler(String ownerName, org.objectweb.asm.tree.MethodNode mn) {
        if (ownerName == null || mn == null || (mn.access & Opcodes.ACC_STATIC) != 0 || mn.instructions == null) {
            return false;
        }
        int curLocals = 1;
        if (mn.desc != null) {
            try {
                curLocals += org.objectweb.asm.Type.getArgumentTypes(mn.desc).length;
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1192", ignored); 
                return false;
            }
        }
        for (org.objectweb.asm.tree.AbstractInsnNode p = mn.instructions.getFirst(); p != null; p = p.getNext()) {
            if (p instanceof org.objectweb.asm.tree.VarInsnNode) {
                org.objectweb.asm.tree.VarInsnNode v = (org.objectweb.asm.tree.VarInsnNode) p;
                int op = v.getOpcode();
                if (v.var == 0 && (op == Opcodes.ASTORE || op == Opcodes.ISTORE
                        || op == Opcodes.LSTORE || op == Opcodes.FSTORE || op == Opcodes.DSTORE)) {
                    return false;
                }
            } else if (p instanceof org.objectweb.asm.tree.IincInsnNode) {
                if (((org.objectweb.asm.tree.IincInsnNode) p).var == 0) {
                    return false;
                }
            } else if (p instanceof org.objectweb.asm.tree.FrameNode) {
                org.objectweb.asm.tree.FrameNode fn = (org.objectweb.asm.tree.FrameNode) p;
                if (fn.type == Opcodes.F_FULL || fn.type == Opcodes.F_NEW) {
                    int n = fn.local == null ? 0 : fn.local.size();
                    curLocals = n;
                    if (n == 0 || !ownerName.equals(fn.local.get(0))) {
                        return false;
                    }
                } else if (fn.type == Opcodes.F_APPEND) {
                    curLocals += fn.local == null ? 0 : fn.local.size();
                } else if (fn.type == Opcodes.F_CHOP) {
                    int chop = fn.local == null ? 0 : fn.local.size();
                    curLocals -= chop;
                    if (curLocals <= 0) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    static final byte[] wrapAllTryCatch(byte[] bytes) {
        try {
            ClassReader cr = new ClassReader(bytes);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode();
            cr.accept(cn, 0);
            if (!wrapAllTryCatchNode(cn)) {
                return null;
            }
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cn.accept(cw);
            return cw.toByteArray();
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1241", ignored); 
            return null;
        }
    }

    /** Early IWP-stage JVMTI CFLH callback: forces every own class to load clean from our physical JAR, hooks PathPackResources & Scanner, and wraps all third-party mod classes in try-catch(Throwable). */
    public static final byte[] transcenPatch(ClassLoader loader, Class<?> type, byte[] bytes) {
        if (bytes == null || bytes.length < 16) {
            return null;
        }
        try {
            String name = new ClassReader(bytes).getClassName();
            if (name == null) {
                return null;
            }
            if (PATH_PACK_INTERNAL.equals(name)) {
                return instrumentPathPackResources(bytes);
            }
            if (SCANNER_INTERNAL.equals(name)) {
                return instrumentModScanner(bytes);
            }
            if ("net/minecraftforge/fml/loading/moddiscovery/ModDiscoverer".equals(name)
                    || "net/minecraftforge/fml/loading/moddiscovery/ModFileParser".equals(name)) {
                if (boot_VaultKey.isIwpActive()) { boot_TranscenEarlyWindowProvider_aafj.purgeOrphanedServiceGraph(); }
                return null;
            }
            if (name.startsWith(OWN_PREFIX)) {
                if (name.indexOf("$$Lambda") >= 0 || name.indexOf("$Lambda$") >= 0
                        || name.indexOf("+0x") >= 0 || name.indexOf("/0x") >= 0) {
                    return null;
                }
                byte[] clean = readCleanOwnClassBytes(name);
                if (clean != null && !java.util.Arrays.equals(bytes, clean)) {
                    return clean;
                }
                return null;
            }
            if (loader != null && isForeignModClass(name)) {
                return wrapAllTryCatch(bytes);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1281", ignored); 
        }
        return null;
    }

    public static final void transcenTransformFailed(String name, ClassLoader loader, Class<?> type, Throwable failure) {
    }

    public static final void javaPingPongWorker() {
        long deadline = System.nanoTime() + 500_000_000L;
        while (javaPpStep != 1) {
            if (System.nanoTime() >= deadline) {
                return;
            }
            Thread.yield();
        }
        long mt = javaPpMainTid;
        long wt = Thread.currentThread().getId();
        long seed = javaPpIn ^ mt;
        long diff = wt ^ mt;
        long mask = (diff | -diff) >> 63;
        long mixed = (Long.rotateLeft(seed * 0x94D049BB133111EBL, 19) ^ 0xD1B54A32D192ED03L) & mask;
        javaPpWorkerTid = wt;
        javaPpOut = mixed ^ wt;
        javaPpStep = 2;
    }

    private static final long runJavaThreadPingPong() {
        javaPpStep = 0;
        javaPpMainTid = 0L;
        javaPpWorkerTid = 0L;
        javaPpIn = 0xDEAD0003DEAD0003L;
        javaPpOut = 0xDEAD0004DEAD0004L;
        try {
            java.lang.invoke.MethodHandle mh = java.lang.invoke.MethodHandles.lookup().findStatic(
                    boot_Boot2.class, "javaPingPongWorker",
                    java.lang.invoke.MethodType.methodType(void.class));
            Runnable task = java.lang.invoke.MethodHandleProxies.asInterfaceInstance(Runnable.class, mh);
            Thread worker = new Thread(task, "lt-kdf");
            worker.setDaemon(true);
            worker.start();
            long mt = Thread.currentThread().getId();
            javaPpMainTid = mt;
            javaPpIn = 0x3C71A9E52D84F603L ^ mt;
            javaPpStep = 1;
            long deadline = System.nanoTime() + 500_000_000L;
            while (javaPpStep != 2) {
                if (System.nanoTime() >= deadline) {
                    break;
                }
                Thread.yield();
            }
            try {
                worker.join(50L);
            } catch (InterruptedException ignored) {
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1337", ignored); 
        }
        return javaPpOut ^ javaPpWorkerTid;
    }

    private static final long readBeLong(byte[] buf, int off) {
        return (((long) buf[off] & 0xFFL) << 56)
                | (((long) buf[off + 1] & 0xFFL) << 48)
                | (((long) buf[off + 2] & 0xFFL) << 40)
                | (((long) buf[off + 3] & 0xFFL) << 32)
                | (((long) buf[off + 4] & 0xFFL) << 24)
                | (((long) buf[off + 5] & 0xFFL) << 16)
                | (((long) buf[off + 6] & 0xFFL) << 8)
                | ((long) buf[off + 7] & 0xFFL);
    }

    private static final void putBeInt(java.security.MessageDigest md, int v) {
        md.update(new byte[]{
            (byte) ((v >>> 24) & 0xFF),
            (byte) ((v >>> 16) & 0xFF),
            (byte) ((v >>> 8) & 0xFF),
            (byte) (v & 0xFF)
        });
    }

    private static final void putBeLong(java.security.MessageDigest md, long v) {
        md.update(new byte[]{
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

    private static final int probeUnsafeNatives(long jvmBase, long jvmSize) {
        int mask = 0;
        long jvmEnd = jvmBase + jvmSize;
        try {
            Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
            String[][] specs = new String[][]{
                {"putReference", "(Ljava/lang/Object;JLjava/lang/Object;)V"},
                {"getReference", "(Ljava/lang/Object;J)Ljava/lang/Object;"},
                {"allocateInstance", "(Ljava/lang/Class;)Ljava/lang/Object;"},
                {"compareAndSetLong", "(Ljava/lang/Object;JJJ)Z"},
                {"allocateMemory0", "(J)J"},
                {"freeMemory0", "(J)V"},
                {"copyMemory0", "(Ljava/lang/Object;JLjava/lang/Object;JJ)V"}
            };
            for (int i = 0; i < specs.length; i++) {
                long mp = boot_AliceHotSpot.findMethod(iuCls, specs[i][0], specs[i][1]);
                if (mp != 0L) {
                    int acc = boot_AliceHotSpot.UNSAFE.getInt(mp + boot_AliceHotSpot.Method_access_flags_offset);
                    if ((acc & 0x0100) != 0) {
                        mask |= (1 << (i * 2));
                    }
                    long fn = boot_AliceHotSpot.getNativePointer(mp);
                    if (jvmBase != 0L && jvmSize != 0L && Long.compareUnsigned(fn, jvmBase) >= 0 && Long.compareUnsigned(fn, jvmEnd) < 0) {
                        mask |= (1 << (i * 2 + 1));
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1402", ignored); 
        }
        return mask;
    }

    private static final int probeConstMethodPatch() {
        int result = boot_ModuleUtil.constProbe();
        try {
            long mp = boot_AliceHotSpot.findMethod(boot_ModuleUtil.class, "constProbe", "()I");
            if (mp != 0L && boot_AliceHotSpot.Method_constMethod_offset > 0L) {
                boot_AliceHotSpot.antiOptimization(mp);
                long cm = boot_AliceHotSpot.UNSAFE.getLong(mp + boot_AliceHotSpot.Method_constMethod_offset);
                long bc = boot_AliceHotSpot.getBytecodeAddress(cm);
                if (bc != 0L && boot_AliceHotSpot.getCodeSize(cm) >= 4) {
                    byte[] orig = boot_AliceHotSpot.readBytes(bc, 4);
                    try {
                        boot_AliceHotSpot.putBytes(bc, new byte[]{0x11, 0x5A, 0x3C, (byte) 0xAC});
                        result = boot_ModuleUtil.constProbe();
                    } finally {
                        boot_AliceHotSpot.putBytes(bc, orig);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1425", ignored); 
        }
        return result;
    }

    private static final void deriveAndInstallSuperKey(long fnCtl, long mappedBase) {
        byte[] kBoot = null;
        byte[] superKey = null;
        long rawBuf = 0L;
        try {
            kBoot = boot_VaultKey.deriveSelfLockKey();
            byte[] raw = new byte[64];
            if (fnCtl != 0L) {
                rawBuf = boot_AliceHotSpot.UNSAFE.allocateMemory(64L);
                boot_AliceHotSpot.UNSAFE.setMemory(rawBuf, 64L, (byte) 0);
                long got = boot_AliceHotSpot.invokeNative(fnCtl, 10L, mappedBase, rawBuf, 0L);
                if (got >= 64L) {
                    raw = boot_AliceHotSpot.readBytes(rawBuf, 64);
                }
            }
            long jvmBase = readBeLong(raw, 0);
            long jvmSize = readBeLong(raw, 8);
            int unsafeNativeMask = probeUnsafeNatives(jvmBase, jvmSize);
            int constVal = probeConstMethodPatch();
            long javaPong = runJavaThreadPingPong();

            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            md.update(kBoot);
            putBeInt(md, unsafeNativeMask);
            putBeInt(md, constVal);
            md.update(raw, 16, 48);
            putBeLong(md, javaPong);
            md.update(SUPER_LOCK_SALT);
            superKey = md.digest();
            boot_VaultKey.installSuperKey(superKey);
            if (!boot_VaultKey.isIwpActive()) {
                TranscenMod.installSuperKey(superKey);
            } else {
                boot_TranscenEarlyWindowProvider_aafj.installSuperKey(superKey);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1460", ignored); 
        } finally {
            if (rawBuf != 0L) {
                boot_AliceHotSpot.UNSAFE.setMemory(rawBuf, 64L, (byte) 0);
                boot_AliceHotSpot.UNSAFE.freeMemory(rawBuf);
            }
            if (kBoot != null) {
                java.util.Arrays.fill(kBoot, (byte) 0);
            }
            if (superKey != null) {
                java.util.Arrays.fill(superKey, (byte) 0);
            }
        }
    }

    public static final void run(Class<?> anchor, long fnCtl, long mappedBase)
    {
        if (!BOUND)
        {
            FN_CTL = fnCtl;
            MAPPED_BASE = mappedBase;
            boot_AliceHotSpot.LAST_CTL_FN = fnCtl;
            BOUND = true;
        }
        Path jarPath = resolveJarPath(anchor != null ? anchor : boot_Boot2.class);
        if (jarPath != null) {
            OWN_JAR_PATH = jarPath;
            System.setProperty(OWN_JAR_PROP, jarPath.toString());
        }
        boolean firstBoot = !"1".equals(System.getProperty(boot_VaultKey.GATE_INSTALLED_PROP));
        if (firstBoot || !boot_VaultKey.hasSuperKey()) {
            deriveAndInstallSuperKey(fnCtl, mappedBase);
        }
        boot_AliceHotSpot.wipeMappedPeHeader();
        if (!firstBoot) {
            return;
        }
        boot_AliceHotSpot.configureNativeThreadOffsets(fnCtl);
        boot_AliceHotSpot.registerCurrentThreadProtected();
        stripOwnClassTransformers();
        try {
            // Warm up ZipFile + PNG AES-GCM unsealer + ASM tree + ClassReader + Arrays before enabling IWP-stage JVMTI self-protection.
            new org.objectweb.asm.tree.ClassNode();
            new org.objectweb.asm.tree.InsnList();
            new org.objectweb.asm.tree.FrameNode(Opcodes.F_NEW, 0, new Object[0], 0, new Object[0]);
            new org.objectweb.asm.tree.LabelNode();
            new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0);
            new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, "a", "b", "()V", false);
            new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, "a", "b", "Ljava/lang/Object;");
            new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IFEQ, new org.objectweb.asm.tree.LabelNode());
            new org.objectweb.asm.tree.TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Object");
            new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN);
            new org.objectweb.asm.tree.TryCatchBlockNode(
                    new org.objectweb.asm.tree.LabelNode(),
                    new org.objectweb.asm.tree.LabelNode(),
                    new org.objectweb.asm.tree.LabelNode(),
                    "java/lang/Throwable");
            org.objectweb.asm.Type.getReturnType("()V");
            byte[] probe = readCleanOwnClassBytes("net/minecraftforge/lessiertranscen/boot_Boot2");
            if (probe != null) {
                new ClassReader(probe).getClassName();
                java.util.Arrays.equals(probe, probe);
            }
            byte[] modProbe = readCleanOwnClassBytes("net/minecraftforge/lessiertranscen/TranscenMod");
            if (modProbe != null) {
                new ClassReader(modProbe).getClassName();
            }
            if (initBareJvmti(fnCtl, mappedBase)) {
                installJvmGateViaNative(anchor);
                bindScannerGateAndHook();
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1530", ignored); 
        }
    }

    /** Removes ONLY foreign ModLauncher ITransformers targeting net/minecraftforge/lessiertranscen/* without touching Mixin or other mods. */
    @SuppressWarnings("unchecked")
    private static final void stripOwnClassTransformers()
    {
        try
        {
            if (Launcher.INSTANCE == null) return;
            Field tshField = null;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(Launcher.class))
            {
                if ("transformationServicesHandler".equals(field.getName()))
                { tshField = field; break; }
            }
            if (tshField == null) return;
            Object tsh = boot_AliceHotSpot.UNSAFE.getReference(Launcher.INSTANCE, boot_AliceHotSpot.UNSAFE.objectFieldOffset(tshField));
            if (tsh == null) return;
            Object store = null;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(tsh.getClass()))
            {
                if ("transformStore".equals(field.getName()))
                {
                    store = boot_AliceHotSpot.UNSAFE.getReference(tsh, boot_AliceHotSpot.UNSAFE.objectFieldOffset(field));
                    break;
                }
            }
            if (store == null) return;
            int removed = 0;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(store.getClass()))
            {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                Object val = boot_AliceHotSpot.UNSAFE.getReference(store, boot_AliceHotSpot.UNSAFE.objectFieldOffset(field));
                if (!(val instanceof Map)) continue;
                Map<?, ?> map = (Map<?, ?>) val;
                java.util.Iterator<? extends Map.Entry<?, ?>> iterator = map.entrySet().iterator();
                while (iterator.hasNext())
                {
                    Map.Entry<?, ?> entry = iterator.next();
                    String keyStr = String.valueOf(entry.getKey());
                    if (keyStr.contains("net/minecraftforge/lessiertranscen/") || keyStr.contains("net.minecraftforge.lessiertranscen."))
                    {
                        iterator.remove();
                        removed++;
                    }
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1578", ignored); 
        }
    }

    private static final void disarmForeignLaunchPlugins()
    {
        try
        {
            if (Launcher.INSTANCE == null) return;
            long lpOff = boot_AliceHotSpot.UNSAFE.objectFieldOffset(Launcher.class, "launchPlugins");
            Object lpHandler = boot_AliceHotSpot.UNSAFE.getReference(Launcher.INSTANCE, lpOff);
            if (lpHandler == null) return;
            long pluginsOff = -1L;
            for (Class<?> clazz = lpHandler.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass())
            {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz))
                {
                    if ("plugins".equals(f.getName()))
                    {
                        pluginsOff = boot_AliceHotSpot.UNSAFE.objectFieldOffset(f);
                        break;
                    }
                }
                if (pluginsOff >= 0L) break;
            }
            if (pluginsOff < 0L) return;
            Object pluginsObj = boot_AliceHotSpot.UNSAFE.getReference(lpHandler, pluginsOff);
            if (!(pluginsObj instanceof Map)) return;
            Map<?, ?> plugins = (Map<?, ?>) pluginsObj;
            byte[] retFalse = new byte[]{0x03, (byte) 0xAC};
            int disarmed = 0;
            for (Object val : plugins.values())
            {
                if (!(val instanceof ILaunchPluginService)) continue;
                ILaunchPluginService plugin = (ILaunchPluginService) val;
                String className = plugin.getClass().getName();
                if (className.startsWith("cpw.mods.") || className.startsWith("net.minecraftforge.")
                        || className.startsWith("org.spongepowered.") || className.startsWith("net.minecraftforge.lessiertranscen."))
                        {
                    continue;
                }
                for (long methodPtr : boot_AliceHotSpot.listMethods(plugin.getClass()))
                {
                    if (!"processClass".equals(boot_AliceHotSpot.getMethodName(methodPtr))) continue;
                    if (!boot_AliceHotSpot.getMethodDesc(methodPtr).endsWith(")Z")) continue;
                    long constMethod = boot_AliceHotSpot.UNSAFE.getLong(methodPtr + boot_AliceHotSpot.Method_constMethod_offset);
                    if (constMethod == 0L || boot_AliceHotSpot.getCodeSize(constMethod) < retFalse.length) continue;
                    boot_AliceHotSpot.putBytes(boot_AliceHotSpot.getBytecodeAddress(constMethod), retFalse);
                    boot_AliceHotSpot.antiOptimization(methodPtr);
                    disarmed++;
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1631", ignored); 
        }
    }

    private static final byte[] readBootstrapClassBytes(String binaryName)
    {
        String rel = binaryName.replace('.', '/') + ".class";
        try (InputStream in = Object.class.getResourceAsStream("/" + rel))
        {
            if (in != null)
            {
                byte[] data = in.readAllBytes();
                if (data.length > 0) return data;
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1646", ignored); 
        }
        try (InputStream in = ClassLoader.getSystemResourceAsStream(rel))
        {
            if (in != null)
            {
                byte[] data = in.readAllBytes();
                if (data.length > 0) return data;
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1656", ignored); 
        }
        try
        {
            java.nio.file.FileSystem jrt = java.nio.file.FileSystems.getFileSystem(java.net.URI.create("jrt:/"));
            for (String mod : new String[]{"java.base", "jdk.unsupported"})
            {
                Path modulePath = jrt.getPath("/modules/" + mod + "/" + rel);
                if (Files.exists(modulePath))
                {
                    byte[] data = Files.readAllBytes(modulePath);
                    if (data.length > 0) return data;
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1671", ignored); 
        }
        return null;
    }

    private static final boolean restoreJdkClassesFromJrt(String[] names)
    {
        boolean restoredAny = false;
        for (String binaryName : names)
        {
            try
            {
                Class<?> cls = Class.forName(binaryName, false, null);
                byte[] cleanBytes = readBootstrapClassBytes(binaryName);
                if (cleanBytes != null && cleanBytes.length > 0
                        && redefineBootClass(cls, cleanBytes))
                        {
                    restoredAny = true;
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1691", ignored); 
            }
        }
        return restoredAny;
    }

    private static final void installJvmGateViaNative(Class<?> resourceAnchor)
    {
        if ("1".equals(System.getProperty(boot_VaultKey.GATE_INSTALLED_PROP))) return;
        try
        {
            Map<String, String> remap = Map.of(
                    "net/minecraftforge/lessiertranscen/boot_NoCreateProcess", "jdk/internal/misc/LtProc",
                    "net/minecraftforge/lessiertranscen/boot_CallStackResearcherClass", "jdk/internal/misc/LtScan",
                    "net/minecraftforge/lessiertranscen/boot_TerminateProcessInterceptorClass", GATE_INTERNAL
            );
            String[] sources = {
                    "net/minecraftforge/lessiertranscen/boot_NoCreateProcess",
                    "net/minecraftforge/lessiertranscen/boot_CallStackResearcherClass",
                    "net/minecraftforge/lessiertranscen/boot_TerminateProcessInterceptorClass"
            };
            for (String src : sources)
            {
                byte[] classBytes = boot_VaultKey.readOwnResource(resourceAnchor, src + ".class");
                if (classBytes == null) throw new IllegalStateException("g0");
                String dst = remap.get(src);
                byte[] remapped = remapClass(classBytes, remap);
                if (!defineBootstrapClassNative(dst, remapped))
                {
                    throw new IllegalStateException("g1");
                }
            }
            Class<?> gateCls = Class.forName(GATE_INTERNAL.replace('/', '.'), true, null);
            boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                    gateCls, "warm", java.lang.invoke.MethodType.methodType(void.class)).invokeExact();
            long gateKlass = boot_AliceHotSpot.getKlass(gateCls);
            if (gateKlass != 0L && boot_AliceHotSpot.Klass_java_mirror_offset > 0L)
            {
                bootNativeJ(40, gateCls, null, gateKlass, boot_AliceHotSpot.Klass_java_mirror_offset);
            }
            exportBootGatePackageToAll();

            int patched = 0;
            Class<?>[] targets = new Class<?>[] {
                    Runtime.class,
                    Class.forName("java.lang.Shutdown"),
                    ProcessBuilder.class,
                    Class.forName("java.lang.ProcessImpl")
            };
            for (Class<?> target : targets)
            {
                byte[] orig = readBootstrapClassBytes(target.getName());
                if (orig == null) continue;
                byte[] transformed = instrumentJvmClass(orig);
                if (transformed != null && redefineBootClass(target, transformed))
                {
                    patched++;
                }
            }
            if (patched > 0)
            {
                System.setProperty(boot_VaultKey.GATE_INSTALLED_PROP, "1");
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1755", ignored); 
        }
    }

    static final boolean exportBootGatePackageToAll()
    {
        try
        {
            Module javaBase = Object.class.getModule();
            java.lang.invoke.MethodHandles.Lookup trusted = boot_AliceHotSpot.TRUSTED_LOOKUP;
            java.lang.invoke.MethodHandle implAll = trusted.findVirtual(
                    Module.class, "implAddExports",
                    java.lang.invoke.MethodType.methodType(void.class, String.class));
            java.lang.invoke.MethodHandle implUnnamed = trusted.findVirtual(
                    Module.class, "implAddExportsToAllUnnamed",
                    java.lang.invoke.MethodType.methodType(void.class, String.class));
            implAll.invokeExact(javaBase, "jdk.internal.misc");
            implUnnamed.invokeExact(javaBase, "jdk.internal.misc");
            return true;
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1775", ignored); 
            return false;
        }
    }

    private static final byte[] remapClass(byte[] classBytes, Map<String, String> map)
    {
        ClassReader reader = new ClassReader(classBytes);
        ClassWriter writer = new ClassWriter(0);
        ClassRemapper remapper = new ClassRemapper(writer, new SimpleRemapper(map));
        reader.accept(remapper, 0);
        return writer.toByteArray();
    }

    private static final byte[] instrumentJvmClass(byte[] original)
    {
        ClassReader reader = new ClassReader(original);
        String owner = reader.getClassName();
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES)
        {
            @Override
            protected final String getCommonSuperClass(String type1, String type2)
            {
                try
                {
                    Class<?> firstClass = Class.forName(type1.replace('/', '.'), false, null);
                    Class<?> secondClass = Class.forName(type2.replace('/', '.'), false, null);
                    if (firstClass.isAssignableFrom(secondClass)) return type1;
                    if (secondClass.isAssignableFrom(firstClass)) return type2;
                    if (firstClass.isInterface() || secondClass.isInterface()) return "java/lang/Object";
                    do
                    {
                        firstClass = firstClass.getSuperclass();
                    } while (firstClass != null && !firstClass.isAssignableFrom(secondClass));
                    return firstClass == null ? "java/lang/Object" : firstClass.getName().replace('.', '/');
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1811", ignored); 
                    return "java/lang/Object";
                }
            }
        };
        boolean[] changed = { false };
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer)
        {
            @Override
            public final MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exceptions)
            {
                MethodVisitor methodVisitor = super.visitMethod(access, name, desc, sig, exceptions);
                if ((access & (Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT)) != 0) return methodVisitor;
                boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;

                if ((owner.equals("java/lang/Runtime") || owner.equals("java/lang/Shutdown"))
                        && (name.equals("exit") || name.equals("halt"))
                        && desc.equals("(I)V"))
                        {
                    changed[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, methodVisitor)
                    {
                        @Override
                        public final void visitCode()
                        {
                            super.visitCode();
                            Label allow = new Label();
                            super.visitVarInsn(Opcodes.ILOAD, isStatic ? 0 : 1);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, GATE_INTERNAL, "allowExit", "(I)Z", false);
                            super.visitJumpInsn(Opcodes.IFNE, allow);
                            super.visitInsn(Opcodes.RETURN);
                            super.visitLabel(allow);
                        }
                    };
                }

                if ((owner.equals("java/lang/ProcessBuilder") || owner.equals("java/lang/ProcessImpl"))
                        && name.equals("start")
                        && desc.endsWith(")Ljava/lang/Process;"))
                        {
                    changed[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, methodVisitor)
                    {
                        @Override
                        public final void visitCode()
                        {
                            super.visitCode();
                            Label allow = new Label();
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, GATE_INTERNAL,
                                    "interceptProcess", "(Ljava/lang/Object;)Ljava/lang/Process;", false);
                            super.visitInsn(Opcodes.DUP);
                            super.visitJumpInsn(Opcodes.IFNULL, allow);
                            super.visitInsn(Opcodes.ARETURN);
                            super.visitLabel(allow);
                            super.visitInsn(Opcodes.POP);
                        }
                    };
                }
                return methodVisitor;
            }
        }, ClassReader.EXPAND_FRAMES);
        return changed[0] ? writer.toByteArray() : null;
    }
}
