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
    private static final long BYTE_ARRAY_BASE = boot_DirectMemory.directArrayBaseOffset(byte[].class);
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
    private static final String FALLBACK_RM_INTERNAL = "net/minecraft/server/packs/resources/FallbackResourceManager";
    private static final String SCANNER_INTERNAL = "net/minecraftforge/fml/loading/moddiscovery/Scanner";
    private static final String MOD_INFO_INTERNAL = "net/minecraftforge/fml/loading/moddiscovery/ModInfo";
    private static final String FAKE_MOD_ID = "srparasites";
    private static final String STAGE2_HANDOFF_PROP = "lt.s2.0";
    private static volatile boolean STAGE2_LOADED;
    private static volatile Map<String, byte[]> STAGE2_CLASSES = java.util.Collections.emptyMap();
    private static volatile Map<String, byte[]> STAGE2_RESOURCES = java.util.Collections.emptyMap();
    private static volatile String[] STAGE2_UNLINK_SPEC;
    private static volatile String[] STAGE2_META_SPEC;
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
    private static volatile java.lang.invoke.MethodHandle RESOURCE_CTOR_MH;
    private static volatile java.lang.invoke.MethodHandle RESOURCE_SOURCE_MH;
    private static volatile java.lang.invoke.MethodHandle PACK_ENTRY_ID_MH;
    private static volatile java.lang.invoke.MethodHandle PACK_ENTRY_RES_MH;
    private static volatile Object VAULT_PACK_PROXY;
    private static final byte[] SUPER_LOCK_SALT =
            "LT-SUPER-LOCK-V4-FORGE-AES256GCM".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final byte[] SUFFIX_IEND_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x4B, 0x53
    };
    private static final String KEY_SUFFIX_AAD = "LT-KEY-SUFFIX-V1";
    private static final String KEY_SUFFIX_DEFAULT_PASS = "想代注册?闪电旋风劈!";
    private static volatile int javaPpStep;
    private static volatile long javaPpMainTid;
    private static volatile long javaPpWorkerTid;
    private static volatile long javaPpIn;
    private static volatile long javaPpOut;

    private boot_Boot2()
    {}

    private static final String DIRECT_BRIDGE_PROP = "lt.ds.0";
    private static final Object[] BRIDGE_SHARED = initSharedBridgeState();
    static final Object[] DIRECT_SLOTS = (Object[]) BRIDGE_SHARED[0];
    private static final Object CH0_LOCK = BRIDGE_SHARED[1];
    private static final Object CH1_LOCK = BRIDGE_SHARED[2];
    private static volatile long DIRECT_BRIDGE_BLK;

    private static final Object[] initSharedBridgeState() {
        java.util.Properties props = System.getProperties();
        synchronized (props) {
            Object existing = props.get(DIRECT_BRIDGE_PROP);
            if (existing instanceof Object[]) {
                Object[] arr = (Object[]) existing;
                if (arr.length >= 3 && arr[0] instanceof Object[] && arr[1] != null && arr[2] != null) {
                    return arr;
                }
            }
            Object[] created = new Object[] { new Object[8], new Object(), new Object() };
            props.put(DIRECT_BRIDGE_PROP, created);
            return created;
        }
    }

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
            while ((boot_DirectMemory.directGetIntVolatile(blk) & 3) != 3) {
                int err = boot_DirectMemory.directGetIntVolatile(blk + 4L);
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
        int ch0Tid = boot_DirectMemory.directGetIntVolatile(blk + 64L + 12L);
        int chIdx = (curTid != 0 && curTid == ch0Tid) || Thread.holdsLock(CH0_LOCK) ? 1 : 0;
        Object lock = (chIdx == 0) ? CH0_LOCK : CH1_LOCK;
        long chAddr = blk + 64L + (chIdx * 64L);
        int base = chIdx * 4;
        synchronized (lock) {
            DIRECT_SLOTS[base + 0] = a0;
            DIRECT_SLOTS[base + 1] = a1;
            DIRECT_SLOTS[base + 2] = a2;
            DIRECT_SLOTS[base + 3] = null;
            boot_DirectMemory.directPutInt(chAddr + 4L, kind);
            boot_DirectMemory.directPutInt(chAddr + 8L, op);
            boot_DirectMemory.directPutLong(chAddr + 16L, j0);
            boot_DirectMemory.directPutLong(chAddr + 24L, j1);
            boot_DirectMemory.directPutLong(chAddr + 32L, 0L);
            boot_DirectMemory.directPutIntVolatile(chAddr + 0L, 1);
            boot_DirectMemory.directFullFence();
            if (boot_DirectMemory.directGetIntVolatile(chAddr + 56L) != 0) {
                boot_AliceHotSpot.invokeNative(ctl, 42L, chIdx, 0L, 0L);
            }
            int spins = 0;
            long spinStartNs = 0L;
            while (boot_DirectMemory.directGetIntVolatile(chAddr + 0L) != 2) {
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
            long resJ = boot_DirectMemory.directGetLong(chAddr + 32L);
            if (outHolder != null && kind == 2) {
                outHolder[0] = DIRECT_SLOTS[base + 3];
            }
            DIRECT_SLOTS[base + 0] = null;
            DIRECT_SLOTS[base + 1] = null;
            DIRECT_SLOTS[base + 2] = null;
            DIRECT_SLOTS[base + 3] = null;
            boot_DirectMemory.directPutIntVolatile(chAddr + 0L, 0);
            return resJ;
        }
    }

    static final long directNativeJ(int op, Object a0, Object a1, long j0, long j1) {
        long ctl = FN_CTL != 0L ? FN_CTL : boot_AliceHotSpot.LAST_CTL_FN;
        if (ctl != 0L) {
            if (op == 37) {
                return boot_AliceHotSpot.invokeNative(ctl, 76L, 0L, 0L, 0L);
            }
            if (op == 44) {
                return boot_AliceHotSpot.invokeNative(ctl, 78L, j0, j1, 0L);
            }
            if (op == 45) {
                return boot_AliceHotSpot.invokeNative(ctl, 79L, j0, j1, 0L);
            }
        }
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
        while (len < 4096 && boot_DirectMemory.directGetByte(ptr + len) != 0) {
            len++;
        }
        if (len == 0) {
            return "";
        }
        byte[] buf = new byte[len];
        boot_DirectMemory.directCopyMemory(null, ptr, buf, BYTE_ARRAY_BASE, len);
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
        boot_DirectMemory.directCopyMemory(null, dataPtr, classfileBuffer, BYTE_ARRAY_BASE, dataLen);
        byte[] out = runCflhTransform(loader, className, classBeingRedefined, classfileBuffer);
        if (out != null && out.length > 0 && FN_CTL != 0L) {
            long stageMem = boot_AliceHotSpot.invokeNative(FN_CTL, 45L, out.length, 0L, 0L);
            if (stageMem != 0L) {
                boot_DirectMemory.directCopyMemory(out, BYTE_ARRAY_BASE, null, stageMem, out.length);
                boot_DirectMemory.directPutLong(outBoxPtr, stageMem);
                boot_DirectMemory.directPutLong(outBoxPtr + 8L, out.length);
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
        String ownCheckName = className;
        if ((ownCheckName == null || ownCheckName.isEmpty()) && classfileBuffer.length >= 16) {
            try {
                ownCheckName = new ClassReader(classfileBuffer).getClassName();
            } catch (Throwable ignored) {
                ownCheckName = null;
            }
        }
        if (ownCheckName != null && ownCheckName.startsWith(OWN_PREFIX)
                && ownCheckName.indexOf("$$Lambda") < 0 && ownCheckName.indexOf("$Lambda$") < 0
                && ownCheckName.indexOf("+0x") < 0 && ownCheckName.indexOf("/0x") < 0) {
            byte[] clean = readCleanOwnClassBytes(ownCheckName);
            if (clean != null) {
                if (!java.util.Arrays.equals(classfileBuffer, clean)) {
                    return clean;
                }
                if (classBeingRedefined == null) {
                    return null;
                }
            }
        }
        if (Boolean.TRUE.equals(IN_PATCH.get())) {
            String effName = (className != null && !className.isEmpty())
                    ? className
                    : new ClassReader(classfileBuffer).getClassName();
            if (PATH_PACK_INTERNAL.equals(effName)) {
                return instrumentPathPackResources(classfileBuffer);
            }
            if (FALLBACK_RM_INTERNAL.equals(effName)) {
                return instrumentFallbackResourceManager(classfileBuffer);
            }
            if (SCANNER_INTERNAL.equals(effName)) {
                return instrumentModScanner(classfileBuffer);
            }
            if (MOD_INFO_INTERNAL.equals(effName)) {
                return instrumentModInfo(classfileBuffer);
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
                        failMh.invoke(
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
            boot_TranscenLog.traceBoot("redef:skip ready=" + JVMTI_READY + " tgt=" + (target != null ? target.getName() : "null") + " len=" + (bytes != null ? bytes.length : -1), false);
            return false;
        }
        long dataBuf = 0L;
        long reqBuf = 0L;
        try {
            boot_TranscenLog.traceBoot("redef:enter tgt=" + target.getName() + " len=" + bytes.length, false);
            dataBuf = boot_DirectMemory.directAllocateMemory(bytes.length);
            reqBuf = boot_DirectMemory.directAllocateMemory(24L);
            if (dataBuf == 0L || reqBuf == 0L) {
                boot_TranscenLog.traceBoot("redef:allocFail tgt=" + target.getName(), false);
                return false;
            }
            boot_DirectMemory.directCopyMemory(bytes, BYTE_ARRAY_BASE, null, dataBuf, bytes.length);
            boot_DirectMemory.directPutLong(reqBuf + 0L, dataBuf);
            boot_DirectMemory.directPutInt(reqBuf + 8L, bytes.length);
            boot_DirectMemory.directPutInt(reqBuf + 12L, 2);
            boot_DirectMemory.directPutLong(reqBuf + 16L, 0L);
            long rc = bootNativeJ(31, target, null, reqBuf, 0L);
            if (target == boot_DirectMemory.class) {
                boot_DirectMemory.verifyStubLocks();
            }
            long lastErr = bootNativeJ(37, null, null, 0L, 0L);
            boot_TranscenLog.traceBoot("redef:done tgt=" + target.getName() + " rc=" + rc + " lastErr=" + lastErr, false);
            return rc != 0L;
        } catch (Throwable ignored) {
            boot_TranscenLog.traceBootEx("redef:ex tgt=" + target.getName(), ignored);
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:229", ignored);
            return false;
        } finally {
            if (reqBuf != 0L) {
                boot_DirectMemory.directFreeMemory(reqBuf);
            }
            if (dataBuf != 0L) {
                boot_DirectMemory.directFreeMemory(dataBuf);
            }
        }
    }

    private static final boolean defineBootstrapClassNative(String internalName, byte[] bytes) {
        if (!JVMTI_READY || internalName == null || bytes == null || bytes.length < 16) {
            boot_TranscenLog.traceBoot("defBoot:skip ready=" + JVMTI_READY + " name=" + internalName, false);
            return false;
        }
        byte[] nameUtf8 = internalName.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        long nameBuf = 0L;
        long dataBuf = 0L;
        long defBuf = 0L;
        try {
            boot_TranscenLog.traceBoot("defBoot:enter name=" + internalName + " len=" + bytes.length, false);
            nameBuf = boot_DirectMemory.directAllocateMemory(nameUtf8.length + 1L);
            dataBuf = boot_DirectMemory.directAllocateMemory(bytes.length);
            defBuf = boot_DirectMemory.directAllocateMemory(24L);
            if (nameBuf == 0L || dataBuf == 0L || defBuf == 0L) {
                boot_TranscenLog.traceBoot("defBoot:allocFail name=" + internalName, false);
                return false;
            }
            boot_DirectMemory.directCopyMemory(nameUtf8, BYTE_ARRAY_BASE, null, nameBuf, nameUtf8.length);
            boot_DirectMemory.directPutByte(nameBuf + nameUtf8.length, (byte) 0);

            boot_DirectMemory.directCopyMemory(bytes, BYTE_ARRAY_BASE, null, dataBuf, bytes.length);

            boot_DirectMemory.directPutLong(defBuf + 0L, nameBuf);
            boot_DirectMemory.directPutLong(defBuf + 8L, dataBuf);
            boot_DirectMemory.directPutInt(defBuf + 16L, bytes.length);
            boot_DirectMemory.directPutInt(defBuf + 20L, 0);
            long rc = bootNativeJ(38, null, null, defBuf, 0L);
            boot_TranscenLog.traceBoot("defBoot:done name=" + internalName + " rc=" + rc, false);
            return rc != 0L;
        } catch (Throwable ignored) {
            boot_TranscenLog.traceBootEx("defBoot:ex name=" + internalName, ignored);
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:263", ignored);
            return false;
        } finally {
            if (defBuf != 0L) {
                boot_DirectMemory.directFreeMemory(defBuf);
            }
            if (dataBuf != 0L) {
                boot_DirectMemory.directFreeMemory(dataBuf);
            }
            if (nameBuf != 0L) {
                boot_DirectMemory.directFreeMemory(nameBuf);
            }
        }
    }

    private static final boolean initBareJvmti(long fnCtl, long mappedBase) {
        if (JVMTI_READY) {
            return true;
        }
        try {
            if (boot_AliceHotSpot.Klass_access_flags_offset > 0L) {
                boot_TranscenLog.traceBoot("jvmti:op37:start off=" + boot_AliceHotSpot.Klass_access_flags_offset, false);
                boot_AliceHotSpot.invokeNative(fnCtl, 37L, boot_AliceHotSpot.Klass_access_flags_offset, 0L, 0L);
                boot_TranscenLog.traceBoot("jvmti:op37:done", false);
            }
            boot_TranscenLog.traceBoot("jvmti:ensureBridge:start", false);
            if (!ensureDirectBridge(fnCtl)) {
                boot_TranscenLog.traceBoot("jvmti:ensureBridge:FAIL", false);
                return false;
            }
            boot_TranscenLog.traceBoot("jvmti:op41:start", false);
            long rc41 = directNativeJ(41, null, null, 0L, 0L);
            boot_TranscenLog.traceBoot("jvmti:op41:done rc=" + rc41, false);
            if (rc41 <= 0L) {
                return false;
            }
            long boot2Klass = boot_AliceHotSpot.getKlass(boot_Boot2.class);
            long mirrorOff = boot_AliceHotSpot.Klass_java_mirror_offset;
            boot_TranscenLog.traceBoot("jvmti:boot2Meta klass=0x" + Long.toHexString(boot2Klass) + " mirrorOff=" + mirrorOff, false);
            if (boot2Klass == 0L || mirrorOff <= 0L) {
                return false;
            }
            boot_TranscenLog.traceBoot("jvmti:op39:start", false);
            long rc = bootNativeJ(39, boot_Boot2.class, null, boot2Klass, (1L << 32) | (mirrorOff & 0xFFFFFFFFL));
            boot_TranscenLog.traceBoot("jvmti:op39:done rc=" + rc, false);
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
        } catch (Throwable ignored) {
            boot_TranscenLog.traceBootEx("jvmti:ex", ignored);
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:311", ignored);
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

    private static volatile java.util.Map<String, byte[]> OWN_JAR_MEM_CACHE;

    private static final java.util.Map<String, byte[]> ensureOwnJarMemCache(Path jarPath) {
        java.util.Map<String, byte[]> cached = OWN_JAR_MEM_CACHE;
        if (cached != null) {
            return cached;
        }
        if (jarPath == null || Files.isDirectory(jarPath)) {
            return null;
        }
        synchronized (boot_Boot2.class) {
            cached = OWN_JAR_MEM_CACHE;
            if (cached != null) {
                return cached;
            }
            int prevDepth = enterUnsealScope();
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jarPath.toFile())) {
                java.util.HashMap<String, byte[]> map = new java.util.HashMap<String, byte[]>(512);
                java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    java.util.zip.ZipEntry ze = entries.nextElement();
                    if (ze == null || ze.isDirectory()) continue;
                    String name = ze.getName();
                    if (name == null) continue;
                    if (name.startsWith(OWN_PREFIX)) {
                        try (InputStream in = zip.getInputStream(ze)) {
                            if (in != null) {
                                map.put(name, in.readAllBytes());
                            }
                        }
                    }
                }
                OWN_JAR_MEM_CACHE = map;
                return map;
            } catch (Throwable ignored) {
                return null;
            } finally {
                exitUnsealScope(prevDepth);
            }
        }
    }

    static final byte[] readCleanOwnEntryBytes(String entryName) {
        if (entryName == null || entryName.isEmpty()) {
            return null;
        }
        String cleanEntry = entryName;
        while (cleanEntry.startsWith("/")) {
            cleanEntry = cleanEntry.substring(1);
        }
        java.util.Map<String, byte[]> memCache = OWN_JAR_MEM_CACHE;
        if (memCache != null) {
            byte[] hit = memCache.get(cleanEntry);
            if (hit != null) {
                return hit;
            }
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
        if (memCache == null) {
            memCache = ensureOwnJarMemCache(jarPath);
            if (memCache != null) {
                byte[] hit = memCache.get(cleanEntry);
                if (hit != null) {
                    return hit;
                }
            }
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

    private static final int readBeU16(byte[] buf, int off) {
        return ((buf[off] & 0xFF) << 8) | (buf[off + 1] & 0xFF);
    }

    private static final void parseStage2ArchiveBytes(byte[] raw) {
        if (raw == null || raw.length < 20) {
            return;
        }
        int pos = 0;
        int modCount = readBeInt(raw, pos); pos += 4;
        if (modCount < 0 || modCount > 4096) return;
        Map<String, byte[]> clsMap = new java.util.HashMap<String, byte[]>(modCount * 2 + 16);
        for (int i = 0; i < modCount; i++) {
            int nlen = readBeU16(raw, pos); pos += 2;
            String name = new String(raw, pos, nlen, java.nio.charset.StandardCharsets.UTF_8); pos += nlen;
            int clen = readBeInt(raw, pos); pos += 4;
            byte[] cb = java.util.Arrays.copyOfRange(raw, pos, pos + clen); pos += clen;
            clsMap.put(name, cb);
        }
        int hidCount = readBeInt(raw, pos); pos += 4;
        if (hidCount < 0 || hidCount > 256) return;
        for (int i = 0; i < hidCount; i++) {
            int nlen = readBeU16(raw, pos); pos += 2;
            String name = new String(raw, pos, nlen, java.nio.charset.StandardCharsets.UTF_8); pos += nlen;
            int clen = readBeInt(raw, pos); pos += 4;
            byte[] cb = java.util.Arrays.copyOfRange(raw, pos, pos + clen); pos += clen;
            clsMap.put(name, cb);
        }
        int resCount = readBeInt(raw, pos); pos += 4;
        if (resCount < 0 || resCount > 2048) return;
        Map<String, byte[]> resMap = new java.util.LinkedHashMap<String, byte[]>(resCount * 2 + 8);
        java.util.Set<String> nsAssets = new java.util.HashSet<String>();
        java.util.Set<String> nsData = new java.util.HashSet<String>();
        for (int i = 0; i < resCount; i++) {
            int plen = readBeU16(raw, pos); pos += 2;
            String path = new String(raw, pos, plen, java.nio.charset.StandardCharsets.UTF_8); pos += plen;
            int dlen = readBeInt(raw, pos); pos += 4;
            byte[] db = java.util.Arrays.copyOfRange(raw, pos, pos + dlen); pos += dlen;
            resMap.put(path, db);
            if (path.startsWith("assets/")) {
                int slash = path.indexOf('/', 7);
                if (slash > 7) nsAssets.add(path.substring(7, slash));
            } else if (path.startsWith("data/")) {
                int slash = path.indexOf('/', 5);
                if (slash > 5) nsData.add(path.substring(5, slash));
            }
        }
        int ulLen = readBeInt(raw, pos); pos += 4;
        if (ulLen > 0 && pos + ulLen <= raw.length) {
            String ul = new String(raw, pos, ulLen, java.nio.charset.StandardCharsets.UTF_8);
            String[] parts = ul.split("\n");
            if (parts.length >= 5) STAGE2_UNLINK_SPEC = parts;
            pos += ulLen;
        }
        int msLen = readBeInt(raw, pos); pos += 4;
        if (msLen > 0 && pos + msLen <= raw.length) {
            String ms = new String(raw, pos, msLen, java.nio.charset.StandardCharsets.UTF_8);
            String[] parts = ms.indexOf('\u0000') >= 0 ? ms.split("\u0000", 5) : ms.split("\n", 5);
            if (parts.length >= 5) STAGE2_META_SPEC = parts;
            pos += msLen;
        }
        STAGE2_CLASSES = java.util.Collections.unmodifiableMap(clsMap);
        STAGE2_RESOURCES = java.util.Collections.unmodifiableMap(resMap);
        VAULT_CIPHER_INDEX = STAGE2_RESOURCES;
        VAULT_NS_ASSETS = java.util.Collections.unmodifiableSet(nsAssets);
        VAULT_NS_DATA = java.util.Collections.unmodifiableSet(nsData);
        VAULT_LOADED = true;
        STAGE2_LOADED = true;
    }

    static final boolean ensureStage2Loaded(Class<?> anchor) {
        if (STAGE2_LOADED) {
            return !STAGE2_CLASSES.isEmpty();
        }
        if (!boot_VaultKey.hasSuperKey()) {
            return false;
        }
        synchronized (boot_Boot2.class) {
            if (STAGE2_LOADED) {
                return !STAGE2_CLASSES.isEmpty();
            }
            byte[] raw = null;
            try {
                raw = boot_VaultKey.unsealStage2Archive(anchor != null ? anchor : boot_Boot2.class);
                if (raw != null && raw.length >= 20) {
                    if (boot_VaultKey.isIwpActive()) {
                        System.getProperties().put(STAGE2_HANDOFF_PROP, java.util.Arrays.copyOf(raw, raw.length));
                    }
                    parseStage2ArchiveBytes(raw);
                    return !STAGE2_CLASSES.isEmpty();
                }
            } catch (Throwable ignored) {
                boot_TranscenLog.swallowed("boot_Boot2.java:stage2", ignored);
            } finally {
                if (raw != null) java.util.Arrays.fill(raw, (byte) 0);
            }
            return false;
        }
    }

    static final void loadStage2FromHandoff(byte[] raw) {
        if (raw == null || raw.length < 20) return;
        synchronized (boot_Boot2.class) {
            if (STAGE2_LOADED && !STAGE2_CLASSES.isEmpty()) return;
            try {
                parseStage2ArchiveBytes(raw);
            } catch (Throwable ignored) {
                boot_TranscenLog.swallowed("boot_Boot2.java:stage2Handoff", ignored);
            }
        }
    }

    public static final String[] getStage2UnlinkSpec() {
        if (STAGE2_UNLINK_SPEC == null) {
            ensureStage2Loaded(boot_Boot2.class);
        }
        return STAGE2_UNLINK_SPEC;
    }

    public static final java.util.Set<String> copySealedOwnClassNames() {
        ensureStage2Loaded(boot_Boot2.class);
        java.util.HashSet<String> out = new java.util.HashSet<String>(STAGE2_CLASSES.keySet());
        Map<String, byte[]> s1 = boot_VaultKey.STAGE1_CLASS_BYTES;
        if (s1 != null) out.addAll(s1.keySet());
        return out;
    }

    private static final String realModId() {
        String[] m = STAGE2_META_SPEC;
        return (m != null && m.length >= 5) ? m[0] : null;
    }

    private static final String realVersion() {
        String[] m = STAGE2_META_SPEC;
        return (m != null && m.length >= 5) ? m[1] : null;
    }

    private static final String realDisplayName() {
        String[] m = STAGE2_META_SPEC;
        return (m != null && m.length >= 5) ? m[2] : null;
    }

    private static final String realAuthors() {
        String[] m = STAGE2_META_SPEC;
        return (m != null && m.length >= 5) ? m[3] : null;
    }

    private static final String realDescription() {
        String[] m = STAGE2_META_SPEC;
        return (m != null && m.length >= 5) ? m[4] : null;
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
                if (simple.equals("boot_DirectMemory") || simple.startsWith("boot_DirectMemory$")
                        || simple.equals("boot_VaultKey") || simple.startsWith("boot_VaultKey$")) {
                    byte[] dmClean = boot_Stage0.readCleanDirectMemoryClassBytes(boot_Boot2.class, cleanInternal);
                    if (dmClean != null) {
                        return dmClean;
                    }
                }
                Map<String, byte[]> s1 = boot_VaultKey.STAGE1_CLASS_BYTES;
                if (s1 != null) {
                    byte[] s1Bytes = s1.get(cleanInternal);
                    if (s1Bytes != null) {
                        return java.util.Arrays.copyOf(s1Bytes, s1Bytes.length);
                    }
                }
                if (!STAGE2_LOADED && boot_VaultKey.hasSuperKey()) {
                    ensureStage2Loaded(boot_Boot2.class);
                }
                byte[] s2Bytes = STAGE2_CLASSES.get(cleanInternal);
                if (s2Bytes != null) {
                    return s2Bytes;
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
        if (VAULT_LOADED && !STAGE2_RESOURCES.isEmpty()) {
            return;
        }
        ensureStage2Loaded(boot_Boot2.class);
    }

    public static final boolean isOwnPack(String packId, Path source) {
        String rId = realModId();
        boolean match = rId != null && (("mod:" + rId).equals(packId) || rId.equals(packId));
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
        return !STAGE2_RESOURCES.isEmpty();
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
        byte[] data = STAGE2_RESOURCES.get(key);
        return data != null ? java.util.Arrays.copyOf(data, data.length) : null;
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

    private static final boolean isVaultNamespace(Object packType, String namespace) {
        if (namespace == null || namespace.isEmpty()) {
            return false;
        }
        ensureVaultLoaded();
        if (VAULT_CIPHER_INDEX.isEmpty()) {
            return false;
        }
        if (packType instanceof Enum && "CLIENT_RESOURCES".equals(((Enum<?>) packType).name())) {
            return VAULT_NS_ASSETS.contains(namespace);
        }
        return VAULT_NS_DATA.contains(namespace);
    }

    private static final boolean isOwnNamespace(String namespace) {
        String rId = realModId();
        return rId != null && rId.equals(namespace);
    }

    private static final boolean isResourceFromOwnPack(Object res) {
        if (res == null) {
            return false;
        }
        try {
            java.lang.invoke.MethodHandle mh = RESOURCE_SOURCE_MH;
            if (mh == null) {
                Class<?> resCls = res.getClass();
                mh = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                        resCls,
                        "m_215506_",
                        java.lang.invoke.MethodType.methodType(String.class));
                RESOURCE_SOURCE_MH = mh;
            }
            Object srcId = mh.invoke(res);
            return srcId instanceof String && isOwnPack((String) srcId, null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final boolean listContainsOwnPackResource(java.util.List<?> list) {
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (Object r : list) {
            if (isResourceFromOwnPack(r)) {
                return true;
            }
        }
        return false;
    }

    private static final Object findOwnPackRecursive(Object pack, int depth) {
        if (pack == null || depth > 4) {
            return null;
        }
        try {
            java.lang.invoke.MethodHandle mhId = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                    pack.getClass(), "m_5542_", java.lang.invoke.MethodType.methodType(String.class));
            Object id = mhId.invoke(pack);
            if (id instanceof String && isOwnPack((String) id, null)) {
                return pack;
            }
        } catch (Throwable ignored) {
        }
        try {
            java.lang.invoke.MethodHandle mhChildren = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                    pack.getClass(), "getChildren", java.lang.invoke.MethodType.methodType(java.util.Collection.class));
            Object children = mhChildren.invoke(pack);
            if (children instanceof java.util.Collection<?>) {
                for (Object child : (java.util.Collection<?>) children) {
                    Object found = findOwnPackRecursive(child, depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static final Object resolveOwnPackInstance(ClassLoader gameLoader, Object entriesObj, Object packType) {
        if (entriesObj instanceof java.util.List<?>) {
            for (Object entry : (java.util.List<?>) entriesObj) {
                if (entry == null) continue;
                try {
                    Class<?> entryCls = entry.getClass();
                    java.lang.invoke.MethodHandle mId = PACK_ENTRY_ID_MH;
                    java.lang.invoke.MethodHandle mRes = PACK_ENTRY_RES_MH;
                    if (mId == null || mRes == null) {
                        Class<?> prCls = Class.forName("net.minecraft.server.packs.PackResources", false, gameLoader);
                        mId = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                                entryCls,
                                "f_215432_",
                                java.lang.invoke.MethodType.methodType(String.class));
                        mRes = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                                entryCls,
                                "f_215433_",
                                java.lang.invoke.MethodType.methodType(prCls));
                        PACK_ENTRY_ID_MH = mId;
                        PACK_ENTRY_RES_MH = mRes;
                    }
                    Object id = mId.invoke(entry);
                    Object pack = mRes.invoke(entry);
                    if (id instanceof String && isOwnPack((String) id, null) && pack != null) {
                        return pack;
                    }
                    Object child = findOwnPackRecursive(pack, 0);
                    if (child != null) {
                        return child;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        Object cached = VAULT_PACK_PROXY;
        if (cached != null) {
            return cached;
        }
        try {
            Class<?> prIface = Class.forName("net.minecraft.server.packs.PackResources", false, gameLoader);
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                    gameLoader,
                    new Class<?>[]{ prIface },
                    new java.lang.reflect.InvocationHandler() {
                        @Override
                        public Object invoke(Object p, java.lang.reflect.Method method, Object[] args) {
                            String mn = method.getName();
                            if ("m_5542_".equals(mn) || "packId".equals(mn)) {
                                String rId = realModId();
                                return rId != null ? ("mod:" + rId) : "mod:srparasites";
                            }
                            if ("m_5698_".equals(mn) || "getNamespaces".equals(mn)) {
                                return vaultNamespaces(args != null && args.length > 0 ? args[0] : packType);
                            }
                            if ("m_214146_".equals(mn) || "getResource".equals(mn)) {
                                return args != null && args.length >= 2 ? vaultGetResource(args[0], args[1]) : null;
                            }
                            if ("m_8031_".equals(mn) || "listResources".equals(mn)) {
                                if (args != null && args.length >= 4) {
                                    vaultListResources(args[0], (String) args[1], (String) args[2], args[3]);
                                }
                                return null;
                            }
                            if ("m_246538_".equals(mn) || "isBuiltin".equals(mn)) {
                                return Boolean.TRUE;
                            }
                            if ("isHidden".equals(mn)) {
                                return Boolean.FALSE;
                            }
                            if ("getChildren".equals(mn)) {
                                return java.util.Collections.emptyList();
                            }
                            if ("close".equals(mn)) {
                                return null;
                            }
                            if ("equals".equals(mn) && args != null && args.length == 1) {
                                return Boolean.valueOf(p == args[0]);
                            }
                            if ("hashCode".equals(mn)) {
                                return Integer.valueOf(System.identityHashCode(p));
                            }
                            if ("toString".equals(mn)) {
                                String rId = realModId();
                                return rId != null ? ("mod:" + rId) : "mod:srparasites";
                            }
                            Class<?> rt = method.getReturnType();
                            if (rt == boolean.class) {
                                return Boolean.FALSE;
                            }
                            return null;
                        }
                    });
            VAULT_PACK_PROXY = proxy;
            return proxy;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final Object makeVaultResourceObject(ClassLoader gameLoader, Object packType, Object entriesObj, Object ioSupplier) {
        try {
            Object pack = resolveOwnPackInstance(gameLoader, entriesObj, packType);
            if (pack == null || ioSupplier == null) {
                return null;
            }
            java.lang.invoke.MethodHandle ctor = RESOURCE_CTOR_MH;
            if (ctor == null) {
                Class<?> resCls = Class.forName("net.minecraft.server.packs.resources.Resource", false, gameLoader);
                Class<?> prCls = Class.forName("net.minecraft.server.packs.PackResources", false, gameLoader);
                Class<?> ioCls = Class.forName("net.minecraft.server.packs.resources.IoSupplier", false, gameLoader);
                ctor = boot_AliceHotSpot.TRUSTED_LOOKUP.findConstructor(
                        resCls,
                        java.lang.invoke.MethodType.methodType(void.class, prCls, ioCls));
                RESOURCE_CTOR_MH = ctor;
            }
            return ctor.invoke(pack, ioSupplier);
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:makeVaultRes", ignored);
            return null;
        }
    }

    public static final Object vaultHealGetResource(Object packType, String namespace, Object entriesObj, Object resourceLocation) {
        if (!isOwnNamespace(namespace) || !isVaultNamespace(packType, namespace) || resourceLocation == null) {
            return null;
        }
        Object sup = vaultGetResource(packType, resourceLocation);
        if (sup == null) {
            return null;
        }
        Object res = makeVaultResourceObject(packType.getClass().getClassLoader(), packType, entriesObj, sup);
        return res != null ? java.util.Optional.of(res) : null;
    }

    @SuppressWarnings("unchecked")
    public static final Object vaultHealGetStack(Object origList, Object packType, String namespace, Object entriesObj, Object resourceLocation) {
        if (!isVaultNamespace(packType, namespace) || resourceLocation == null) {
            return origList;
        }
        Object sup = vaultGetResource(packType, resourceLocation);
        if (sup == null) {
            return origList;
        }
        boolean ownNs = isOwnNamespace(namespace);
        if (!ownNs && origList instanceof java.util.List && listContainsOwnPackResource((java.util.List<?>) origList)) {
            return origList;
        }
        Object res = makeVaultResourceObject(packType.getClass().getClassLoader(), packType, entriesObj, sup);
        if (res == null) {
            return origList;
        }
        if (ownNs) {
            return java.util.List.of(res);
        }
        java.util.List<Object> merged = origList instanceof java.util.List
                ? new java.util.ArrayList<Object>((java.util.List<Object>) origList)
                : new java.util.ArrayList<Object>(1);
        merged.add(res);
        return merged;
    }

    @SuppressWarnings("unchecked")
    public static final Object vaultHealListResources(Object origMap, Object packType, String namespace, Object entriesObj, String path, Object filterObj) {
        if (!isVaultNamespace(packType, namespace)) {
            return origMap;
        }
        final boolean ownNs = isOwnNamespace(namespace);
        final ClassLoader gameLoader = packType.getClass().getClassLoader();
        final java.util.function.Predicate<Object> filter = filterObj instanceof java.util.function.Predicate
                ? (java.util.function.Predicate<Object>) filterObj : null;
        final Map<Object, Object> out;
        if (origMap instanceof Map) {
            out = new java.util.TreeMap<Object, Object>((Map<Object, Object>) origMap);
        } else {
            out = new java.util.TreeMap<Object, Object>();
        }
        vaultListResources(packType, namespace, path, new java.util.function.BiConsumer<Object, Object>() {
            @Override
            public void accept(Object rl, Object sup) {
                if (rl == null || sup == null) return;
                if (filter != null && !filter.test(rl)) return;
                if (!ownNs && out.containsKey(rl)) return;
                Object res = makeVaultResourceObject(gameLoader, packType, entriesObj, sup);
                if (res != null) {
                    out.put(rl, res);
                }
            }
        });
        return out;
    }

    @SuppressWarnings("unchecked")
    public static final Object vaultHealListStacks(Object origMap, Object packType, String namespace, Object entriesObj, String path, Object filterObj) {
        if (!isVaultNamespace(packType, namespace)) {
            return origMap;
        }
        final boolean ownNs = isOwnNamespace(namespace);
        final ClassLoader gameLoader = packType.getClass().getClassLoader();
        final java.util.function.Predicate<Object> filter = filterObj instanceof java.util.function.Predicate
                ? (java.util.function.Predicate<Object>) filterObj : null;
        final Map<Object, Object> out;
        if (origMap instanceof Map) {
            out = new java.util.TreeMap<Object, Object>((Map<Object, Object>) origMap);
        } else {
            out = new java.util.TreeMap<Object, Object>();
        }
        vaultListResources(packType, namespace, path, new java.util.function.BiConsumer<Object, Object>() {
            @Override
            public void accept(Object rl, Object sup) {
                if (rl == null || sup == null) return;
                if (filter != null && !filter.test(rl)) return;
                Object existing = out.get(rl);
                if (!ownNs && existing instanceof java.util.List && listContainsOwnPackResource((java.util.List<?>) existing)) {
                    return;
                }
                Object res = makeVaultResourceObject(gameLoader, packType, entriesObj, sup);
                if (res == null) return;
                if (ownNs || !(existing instanceof java.util.List)) {
                    out.put(rl, java.util.List.of(res));
                } else {
                    java.util.List<Object> merged = new java.util.ArrayList<Object>((java.util.List<Object>) existing);
                    merged.add(res);
                    out.put(rl, merged);
                }
            }
        });
        return out;
    }

    static final byte[] instrumentFallbackResourceManager(byte[] original) {
        try {
            ClassReader reader = new ClassReader(original);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode(Opcodes.ASM9);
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
                        if (GATE_INTERNAL.equals(callOwner)) {
                            already = true;
                            break;
                        }
                    }
                }
                if (already) {
                    continue;
                }
                if ("m_213713_".equals(mn.name) && "(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional;".equals(mn.desc)) {
                    org.objectweb.asm.tree.InsnList p = new org.objectweb.asm.tree.InsnList();
                    org.objectweb.asm.tree.LabelNode orig = new org.objectweb.asm.tree.LabelNode();
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10601_", "Lnet/minecraft/server/packs/PackType;"));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10602_", "Ljava/lang/String;"));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                    p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10599_", "Ljava/util/List;"));
                    p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 1));
                    p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "vaultHealGetResource", "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
                    p.add(new org.objectweb.asm.tree.InsnNode(Opcodes.DUP));
                    p.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IFNULL, orig));
                    p.add(new org.objectweb.asm.tree.TypeInsnNode(Opcodes.CHECKCAST, "java/util/Optional"));
                    p.add(new org.objectweb.asm.tree.InsnNode(Opcodes.ARETURN));
                    p.add(orig);
                    p.add(new org.objectweb.asm.tree.FrameNode(Opcodes.F_NEW, 2,
                            new Object[]{FALLBACK_RM_INTERNAL, "net/minecraft/resources/ResourceLocation"}, 1, new Object[]{"java/lang/Object"}));
                    p.add(new org.objectweb.asm.tree.InsnNode(Opcodes.POP));
                    mn.instructions.insert(p);
                    changed = true;
                } else if ("m_213829_".equals(mn.name) && "(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/List;".equals(mn.desc)) {
                    for (org.objectweb.asm.tree.AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                        if (insn.getOpcode() == Opcodes.ARETURN) {
                            org.objectweb.asm.tree.InsnList p = new org.objectweb.asm.tree.InsnList();
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10601_", "Lnet/minecraft/server/packs/PackType;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10602_", "Ljava/lang/String;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10599_", "Ljava/util/List;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 1));
                            p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "vaultHealGetStack", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
                            p.add(new org.objectweb.asm.tree.TypeInsnNode(Opcodes.CHECKCAST, "java/util/List"));
                            mn.instructions.insertBefore(insn, p);
                            changed = true;
                        }
                    }
                } else if ("m_214159_".equals(mn.name) && "(Ljava/lang/String;Ljava/util/function/Predicate;)Ljava/util/Map;".equals(mn.desc)) {
                    for (org.objectweb.asm.tree.AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                        if (insn.getOpcode() == Opcodes.ARETURN) {
                            org.objectweb.asm.tree.InsnList p = new org.objectweb.asm.tree.InsnList();
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10601_", "Lnet/minecraft/server/packs/PackType;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10602_", "Ljava/lang/String;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10599_", "Ljava/util/List;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 1));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 2));
                            p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "vaultHealListResources", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/Object;", false));
                            p.add(new org.objectweb.asm.tree.TypeInsnNode(Opcodes.CHECKCAST, "java/util/Map"));
                            mn.instructions.insertBefore(insn, p);
                            changed = true;
                        }
                    }
                } else if ("m_214160_".equals(mn.name) && "(Ljava/lang/String;Ljava/util/function/Predicate;)Ljava/util/Map;".equals(mn.desc)) {
                    for (org.objectweb.asm.tree.AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                        if (insn.getOpcode() == Opcodes.ARETURN) {
                            org.objectweb.asm.tree.InsnList p = new org.objectweb.asm.tree.InsnList();
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10601_", "Lnet/minecraft/server/packs/PackType;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10602_", "Ljava/lang/String;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                            p.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, FALLBACK_RM_INTERNAL, "f_10599_", "Ljava/util/List;"));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 1));
                            p.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 2));
                            p.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKESTATIC, GATE_INTERNAL, "vaultHealListStacks", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/Object;", false));
                            p.add(new org.objectweb.asm.tree.TypeInsnNode(Opcodes.CHECKCAST, "java/util/Map"));
                            mn.instructions.insertBefore(insn, p);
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
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:instFrm", ignored);
            return null;
        }
    }

    static final byte[] instrumentPathPackResources(byte[] original) {
        try {
            ClassReader reader = new ClassReader(original);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode(Opcodes.ASM9);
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
        if (simple.indexOf('/') >= 0) {
            return null;
        }
        if (simple.equals("boot_ModEntry")) {
            byte[] entryBytes = readCleanOwnEntryBytes(OWN_PREFIX + "boot_ModEntry.class");
            byte[] rewritten = entryBytes != null ? rewriteModEntryAnnotation(entryBytes) : null;
            return rewritten != null ? new java.io.ByteArrayInputStream(rewritten) : null;
        }
        if (simple.startsWith("boot_")) {
            return null;
        }
        byte[] plain = readCleanOwnClassBytes(internal);
        if (plain == null || plain.length < 16) {
            return null;
        }
        return new java.io.ByteArrayInputStream(plain);
    }

    private static final byte[] rewriteModEntryAnnotation(byte[] raw) {
        String rId = realModId();
        if (rId == null) {
            return null;
        }
        try {
            ClassReader cr = new ClassReader(raw);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode();
            cr.accept(cn, 0);
            boolean changed = false;
            if (cn.visibleAnnotations != null) {
                for (org.objectweb.asm.tree.AnnotationNode an : cn.visibleAnnotations) {
                    if ("Lnet/minecraftforge/fml/common/Mod;".equals(an.desc) && an.values != null) {
                        for (int i = 0; i + 1 < an.values.size(); i += 2) {
                            if ("value".equals(an.values.get(i)) && FAKE_MOD_ID.equals(an.values.get(i + 1))) {
                                an.values.set(i + 1, rId);
                                changed = true;
                            }
                        }
                    }
                }
            }
            if (!changed) {
                return null;
            }
            ClassWriter cw = new ClassWriter(0);
            cn.accept(cw);
            return cw.toByteArray();
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:rewriteModEntry", ignored);
            return null;
        }
    }

    public static final byte[] instrumentModInfo(byte[] bytes) {
        try {
            ClassReader cr = new ClassReader(bytes);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode();
            cr.accept(cn, 0);
            boolean changed = false;
            for (org.objectweb.asm.tree.MethodNode mn : cn.methods) {
                if (!"<init>".equals(mn.name)
                        || !"(Lnet/minecraftforge/fml/loading/moddiscovery/ModFileInfo;Lnet/minecraftforge/forgespi/language/IConfigurable;)V".equals(mn.desc)) {
                    continue;
                }
                for (org.objectweb.asm.tree.AbstractInsnNode insn = mn.instructions.getFirst();
                     insn != null;
                     insn = insn.getNext()) {
                    if (insn.getOpcode() == Opcodes.RETURN) {
                        org.objectweb.asm.tree.InsnList inject = new org.objectweb.asm.tree.InsnList();
                        inject.add(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ALOAD, 0));
                        inject.add(new org.objectweb.asm.tree.MethodInsnNode(
                                Opcodes.INVOKESTATIC, GATE_INTERNAL,
                                "onModInfoInit", "(Ljava/lang/Object;)V", false));
                        mn.instructions.insertBefore(insn, inject);
                        changed = true;
                    }
                }
            }
            if (!changed) {
                return null;
            }
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cn.accept(cw);
            return cw.toByteArray();
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:instrumentModInfo", ignored);
            return null;
        }
    }

    private static final boolean isOwnJarPath(Path candidate) {
        if (candidate == null) {
            return false;
        }
        Path ownJar = OWN_JAR_PATH;
        if (ownJar == null) {
            ownJar = resolveJarPath(boot_Boot2.class);
            if (ownJar != null) {
                OWN_JAR_PATH = ownJar;
            }
        }
        if (ownJar == null) {
            return false;
        }
        try {
            Path nCand = candidate.toAbsolutePath().normalize();
            Path nOwn = ownJar.toAbsolutePath().normalize();
            if (nCand.equals(nOwn)) {
                return true;
            }
            if (Files.exists(nCand) && Files.exists(nOwn) && Files.isSameFile(nCand, nOwn)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        Path cf = candidate.getFileName();
        Path of = ownJar.getFileName();
        return cf != null && of != null && cf.toString().equalsIgnoreCase(of.toString());
    }

    private static final Field findDeclaredFieldRecursive(Class<?> cls, String name) {
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                    if (name.equals(f.getName())) {
                        return f;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static final Object wrapModInfoConfig(Object origCfg, ClassLoader loader) {
        if (origCfg == null) {
            return null;
        }
        try {
            if (java.lang.reflect.Proxy.isProxyClass(origCfg.getClass())) {
                return origCfg;
            }
            Class<?> icfg = Class.forName("net.minecraftforge.forgespi.language.IConfigurable", false, loader);
            return java.lang.reflect.Proxy.newProxyInstance(
                    loader,
                    new Class<?>[] { icfg },
                    new java.lang.reflect.InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) throws Throwable {
                            String mn = method.getName();
                            if ("getConfigElement".equals(mn) && args != null && args.length == 1 && args[0] instanceof String[]) {
                                String[] key = (String[]) args[0];
                                if (key.length == 1) {
                                    String k = key[0];
                                    if ("authors".equals(k)) {
                                        String v = realAuthors();
                                        if (v != null) return java.util.Optional.of(v);
                                    }
                                    if ("modId".equals(k) || "namespace".equals(k)) {
                                        String v = realModId();
                                        if (v != null) return java.util.Optional.of(v);
                                    }
                                    if ("version".equals(k)) {
                                        String v = realVersion();
                                        if (v != null) return java.util.Optional.of(v);
                                    }
                                    if ("displayName".equals(k)) {
                                        String v = realDisplayName();
                                        if (v != null) return java.util.Optional.of(v);
                                    }
                                    if ("description".equals(k)) {
                                        String v = realDescription();
                                        if (v != null) return java.util.Optional.of(v);
                                    }
                                }
                            }
                            return method.invoke(origCfg, args);
                        }
                    });
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:wrapCfg", ignored);
            return origCfg;
        }
    }

    private static final boolean rebrandModInfo(Object modInfoObj) {
        if (modInfoObj == null) {
            return false;
        }
        String rId = realModId();
        String rVer = realVersion();
        String rDisp = realDisplayName();
        String rDesc = realDescription();
        if (rId == null) {
            return false;
        }
        try {
            Class<?> cls = modInfoObj.getClass();
            Field fModId = findDeclaredFieldRecursive(cls, "modId");
            if (fModId == null) {
                return false;
            }
            Object curId = boot_DirectMemory.directGetFieldReference(modInfoObj, fModId);
            if (!FAKE_MOD_ID.equals(curId) && !rId.equals(curId)) {
                return false;
            }
            Field fOwning = findDeclaredFieldRecursive(cls, "owningFile");
            if (fOwning != null) {
                Object owning = boot_DirectMemory.directGetFieldReference(modInfoObj, fOwning);
                if (owning != null) {
                    Object modFile = null;
                    Field fFile = findDeclaredFieldRecursive(owning.getClass(), "modFile");
                    if (fFile != null) {
                        modFile = boot_DirectMemory.directGetFieldReference(owning, fFile);
                    }
                    if (modFile == null) {
                        try {
                            Class<?> mfCls = boot_AliceHotSpot.findLoadedClass(
                                    owning.getClass().getClassLoader(), "net.minecraftforge.forgespi.locating.IModFile");
                            if (mfCls != null) {
                                modFile = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                                        owning.getClass(), "getFile",
                                        java.lang.invoke.MethodType.methodType(mfCls)).invoke(owning);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    if (modFile != null) {
                        Object pathObj = null;
                        Field fPath = findDeclaredFieldRecursive(modFile.getClass(), "filePath");
                        if (fPath != null) {
                            pathObj = boot_DirectMemory.directGetFieldReference(modFile, fPath);
                        }
                        if (pathObj == null) {
                            try {
                                pathObj = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                                        modFile.getClass(), "getFilePath",
                                        java.lang.invoke.MethodType.methodType(Path.class)).invoke(modFile);
                            } catch (Throwable ignored) {
                            }
                        }
                        if (pathObj instanceof Path && !isOwnJarPath((Path) pathObj)) {
                            return false;
                        }
                    }
                }
            }
            if (rId.equals(curId)) {
                Field fCfgCheck = findDeclaredFieldRecursive(cls, "config");
                if (fCfgCheck != null) {
                    Object existingCfg = boot_DirectMemory.directGetFieldReference(modInfoObj, fCfgCheck);
                    if (existingCfg != null && !java.lang.reflect.Proxy.isProxyClass(existingCfg.getClass())) {
                        boot_DirectMemory.directPutFieldReference(modInfoObj, fCfgCheck, wrapModInfoConfig(existingCfg, cls.getClassLoader()));
                    }
                }
                return true;
            }
            boot_DirectMemory.directPutFieldReference(modInfoObj, fModId, rId);
            Field fNs = findDeclaredFieldRecursive(cls, "namespace");
            if (fNs != null) {
                boot_DirectMemory.directPutFieldReference(modInfoObj, fNs, rId);
            }
            Field fDisp = findDeclaredFieldRecursive(cls, "displayName");
            if (fDisp != null && rDisp != null) {
                boot_DirectMemory.directPutFieldReference(modInfoObj, fDisp, rDisp);
            }
            Field fDesc = findDeclaredFieldRecursive(cls, "description");
            if (fDesc != null && rDesc != null) {
                boot_DirectMemory.directPutFieldReference(modInfoObj, fDesc, rDesc);
            }
            Field fVer = findDeclaredFieldRecursive(cls, "version");
            if (fVer != null && rVer != null) {
                Class<?> verCls = boot_AliceHotSpot.findLoadedClass(
                        cls.getClassLoader(), "org.apache.maven.artifact.versioning.DefaultArtifactVersion");
                if (verCls == null) {
                    verCls = Class.forName(
                            "org.apache.maven.artifact.versioning.DefaultArtifactVersion",
                            true,
                            cls.getClassLoader());
                }
                Object verObj = boot_AliceHotSpot.TRUSTED_LOOKUP.findConstructor(
                        verCls, java.lang.invoke.MethodType.methodType(void.class, String.class)).invoke(rVer);
                boot_DirectMemory.directPutFieldReference(modInfoObj, fVer, verObj);
            }
            Field fCfg = findDeclaredFieldRecursive(cls, "config");
            if (fCfg != null) {
                Object origCfg = boot_DirectMemory.directGetFieldReference(modInfoObj, fCfg);
                if (origCfg != null) {
                    boot_DirectMemory.directPutFieldReference(modInfoObj, fCfg, wrapModInfoConfig(origCfg, cls.getClassLoader()));
                }
            }
            return true;
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:rebrandModInfo", ignored);
            return false;
        }
    }

    public static final void onModInfoInit(Object modInfoObj) {
        rebrandModInfo(modInfoObj);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static final void remapMapKey(Object owner, Field mapField, Object expectedValue) {
        if (owner == null || mapField == null) {
            return;
        }
        try {
            Object obj = boot_DirectMemory.directGetFieldReference(owner, mapField);
            if (!(obj instanceof Map)) {
                return;
            }
            Map map = (Map) obj;
            if (!map.containsKey(FAKE_MOD_ID)) {
                return;
            }
            Object val = map.get(FAKE_MOD_ID);
            if (expectedValue != null && val != expectedValue) {
                return;
            }
            String rId = realModId();
            if (rId == null) {
                return;
            }
            try {
                map.remove(FAKE_MOD_ID);
                map.put(rId, val);
            } catch (UnsupportedOperationException immutable) {
                Map copy = new java.util.LinkedHashMap(map);
                copy.remove(FAKE_MOD_ID);
                copy.put(rId, val);
                boot_DirectMemory.directPutFieldReference(owner, mapField, copy);
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:remapMapKey", ignored);
        }
    }

    public static final void rebrandRuntimeModMetadata() {
        ClassLoader fmlCl = net.minecraftforge.fml.loading.ImmediateWindowProvider.class.getClassLoader();
        ClassLoader ctxCl = Thread.currentThread().getContextClassLoader();
        Object matchedModFileInfo = null;
        try {
            Class<?> lmlCls = boot_AliceHotSpot.findLoadedClass(fmlCl, "net.minecraftforge.fml.loading.LoadingModList");
            if (lmlCls == null) {
                lmlCls = Class.forName("net.minecraftforge.fml.loading.LoadingModList", false, fmlCl);
            }
            Object lml = boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                    lmlCls, "get", java.lang.invoke.MethodType.methodType(lmlCls)).invoke();
            if (lml != null) {
                Field fSorted = findDeclaredFieldRecursive(lmlCls, "sortedList");
                if (fSorted != null) {
                    Object listObj = boot_DirectMemory.directGetFieldReference(lml, fSorted);
                    if (listObj instanceof java.util.List) {
                        for (Object mi : (java.util.List<?>) listObj) {
                            if (rebrandModInfo(mi) && matchedModFileInfo == null) {
                                Field fOwning = findDeclaredFieldRecursive(mi.getClass(), "owningFile");
                                if (fOwning != null) {
                                    matchedModFileInfo = boot_DirectMemory.directGetFieldReference(mi, fOwning);
                                }
                            }
                        }
                    }
                }
                Field fFileById = findDeclaredFieldRecursive(lmlCls, "fileById");
                remapMapKey(lml, fFileById, matchedModFileInfo);
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:rebrandLml", ignored);
        }
        try {
            ClassLoader ownCl = boot_Boot2.class.getClassLoader();
            Class<?> mlCls = boot_AliceHotSpot.findLoadedClass(ownCl, "net.minecraftforge.fml.ModList");
            if (mlCls == null && ctxCl != null) {
                mlCls = boot_AliceHotSpot.findLoadedClass(ctxCl, "net.minecraftforge.fml.ModList");
            }
            if (mlCls == null) {
                try {
                    mlCls = Class.forName("net.minecraftforge.fml.ModList", false, ownCl);
                } catch (Throwable ignored) {
                    if (ctxCl != null) {
                        mlCls = Class.forName("net.minecraftforge.fml.ModList", false, ctxCl);
                    }
                }
            }
            if (mlCls != null) {
                Object ml = boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                        mlCls, "get", java.lang.invoke.MethodType.methodType(mlCls)).invoke();
                if (ml != null) {
                    Field fSorted = findDeclaredFieldRecursive(mlCls, "sortedList");
                    if (fSorted != null) {
                        Object listObj = boot_DirectMemory.directGetFieldReference(ml, fSorted);
                        if (listObj instanceof java.util.List) {
                            for (Object mi : (java.util.List<?>) listObj) {
                                if (rebrandModInfo(mi) && matchedModFileInfo == null) {
                                    Field fOwning = findDeclaredFieldRecursive(mi.getClass(), "owningFile");
                                    if (fOwning != null) {
                                        matchedModFileInfo = boot_DirectMemory.directGetFieldReference(mi, fOwning);
                                    }
                                }
                            }
                        }
                    }
                    Field fFileById = findDeclaredFieldRecursive(mlCls, "fileById");
                    remapMapKey(ml, fFileById, matchedModFileInfo);

                    Object matchedContainer = null;
                    Field fMods = findDeclaredFieldRecursive(mlCls, "mods");
                    if (fMods != null) {
                        Object modsObj = boot_DirectMemory.directGetFieldReference(ml, fMods);
                        if (modsObj instanceof java.util.List) {
                            for (Object mc : (java.util.List<?>) modsObj) {
                                if (mc == null) continue;
                                Field fInfo = findDeclaredFieldRecursive(mc.getClass(), "modInfo");
                                Object mi = fInfo != null ? boot_DirectMemory.directGetFieldReference(mc, fInfo) : null;
                                if (rebrandModInfo(mi)) {
                                    String rId = realModId();
                                    Field fCid = findDeclaredFieldRecursive(mc.getClass(), "modId");
                                    Field fCns = findDeclaredFieldRecursive(mc.getClass(), "namespace");
                                    if (fCid != null && rId != null) boot_DirectMemory.directPutFieldReference(mc, fCid, rId);
                                    if (fCns != null && rId != null) boot_DirectMemory.directPutFieldReference(mc, fCns, rId);
                                    matchedContainer = mc;
                                }
                            }
                        }
                    }
                    Field fIndexed = findDeclaredFieldRecursive(mlCls, "indexedMods");
                    if (matchedContainer != null) {
                        remapMapKey(ml, fIndexed, matchedContainer);
                    }
                }
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:rebrandMl", ignored);
        }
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
        boot_TranscenLog.traceBoot("bindScan:enter", false);
        boolean expOk = exportBootGatePackageToAll();
        boot_TranscenLog.traceBoot("bindScan:export ok=" + expOk, false);
        try {
            Class<?> gateCls = Class.forName(GATE_INTERNAL.replace('/', '.'), false, null);
            java.lang.invoke.MethodHandles.Lookup lk = java.lang.invoke.MethodHandles.lookup();
            java.lang.invoke.MethodHandle mhScan = lk.findStatic(
                    boot_Boot2.class, "openScannerStream",
                    java.lang.invoke.MethodType.methodType(InputStream.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhModInfo = lk.findStatic(
                    boot_Boot2.class, "onModInfoInit",
                    java.lang.invoke.MethodType.methodType(void.class, Object.class));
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
            java.lang.invoke.MethodHandle mhHealGet = lk.findStatic(
                    boot_Boot2.class, "vaultHealGetResource",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, String.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhHealStack = lk.findStatic(
                    boot_Boot2.class, "vaultHealGetStack",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, Object.class, String.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhHealList = lk.findStatic(
                    boot_Boot2.class, "vaultHealListResources",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, Object.class, String.class, Object.class, String.class, Object.class));
            java.lang.invoke.MethodHandle mhHealListStacks = lk.findStatic(
                    boot_Boot2.class, "vaultHealListStacks",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, Object.class, String.class, Object.class, String.class, Object.class));
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(gateCls)) {
                String fn = f.getName();
                Object targetMh = null;
                if ("scanStreamMh".equals(fn)) targetMh = mhScan;
                else if ("modInfoHookMh".equals(fn)) targetMh = mhModInfo;
                else if ("packMatchMh".equals(fn)) targetMh = mhMatch;
                else if ("packNsMh".equals(fn)) targetMh = mhNs;
                else if ("packGetMh".equals(fn)) targetMh = mhGet;
                else if ("packListMh".equals(fn)) targetMh = mhList;
                else if ("packHealGetMh".equals(fn)) targetMh = mhHealGet;
                else if ("packHealStackMh".equals(fn)) targetMh = mhHealStack;
                else if ("packHealListMh".equals(fn)) targetMh = mhHealList;
                else if ("packHealListStacksMh".equals(fn)) targetMh = mhHealListStacks;
                if (targetMh != null) {
                    boot_DirectMemory.directPutFieldReferenceVolatile(null, f, targetMh);
                    boot_TranscenLog.traceBoot("bindScan:fieldBound name=" + fn, false);
                }
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.traceBootEx("bindScan:gateEx", ignored);
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:921", ignored);
        }
        try {
            ClassLoader fmlLoader = net.minecraftforge.fml.loading.ImmediateWindowProvider.class.getClassLoader();
            Class<?> scannerCls = null;
            try {
                scannerCls = Class.forName(SCANNER_INTERNAL.replace('/', '.'), false, fmlLoader);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:928", ignored); 
                scannerCls = Class.forName(SCANNER_INTERNAL.replace('/', '.'), false, Launcher.class.getClassLoader());
            }
            boot_TranscenLog.traceBoot("bindScan:scannerCls=" + (scannerCls != null ? scannerCls.getName() : "null"), false);
            if (scannerCls != null) {
                byte[] orig = null;
                try (InputStream in = scannerCls.getResourceAsStream("/" + SCANNER_INTERNAL + ".class")) {
                    if (in != null) {
                        orig = in.readAllBytes();
                    }
                }
                boot_TranscenLog.traceBoot("bindScan:scannerBytes=" + (orig != null ? orig.length : -1), false);
                if (orig != null && orig.length > 16) {
                    byte[] patched = instrumentModScanner(orig);
                    boot_TranscenLog.traceBoot("bindScan:scannerPatched=" + (patched != null ? patched.length : -1), false);
                    if (patched != null) {
                        boolean r = redefineBootClass(scannerCls, patched);
                        boot_TranscenLog.traceBoot("bindScan:scannerRedef=" + r, false);
                    }
                }
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.traceBootEx("bindScan:scannerEx", ignored);
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:945", ignored);
        }
        try {
            ClassLoader fmlLoader = net.minecraftforge.fml.loading.ImmediateWindowProvider.class.getClassLoader();
            Class<?> modInfoCls = null;
            try {
                modInfoCls = Class.forName(MOD_INFO_INTERNAL.replace('/', '.'), false, fmlLoader);
            } catch (Throwable ignored) {
                modInfoCls = Class.forName(MOD_INFO_INTERNAL.replace('/', '.'), false, Launcher.class.getClassLoader());
            }
            if (modInfoCls != null) {
                byte[] orig = null;
                try (InputStream in = modInfoCls.getResourceAsStream("/" + MOD_INFO_INTERNAL + ".class")) {
                    if (in != null) {
                        orig = in.readAllBytes();
                    }
                }
                if (orig != null && orig.length > 16) {
                    byte[] patched = instrumentModInfo(orig);
                    if (patched != null) {
                        redefineBootClass(modInfoCls, patched);
                    }
                }
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:modInfoRedef", ignored);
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
        try {
            Class<?> frmCls = null;
            ClassLoader[] loaders = new ClassLoader[] {
                boot_Boot2.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader(),
                net.minecraftforge.fml.loading.ImmediateWindowProvider.class.getClassLoader(),
                Launcher.class.getClassLoader()
            };
            String frmBinary = FALLBACK_RM_INTERNAL.replace('/', '.');
            for (ClassLoader cl : loaders) {
                if (cl == null) continue;
                try {
                    frmCls = Class.forName(frmBinary, false, cl);
                    if (frmCls != null) break;
                } catch (Throwable ignored) {
                }
            }
            if (frmCls != null) {
                byte[] orig = null;
                try (InputStream in = frmCls.getResourceAsStream("/" + FALLBACK_RM_INTERNAL + ".class")) {
                    if (in != null) {
                        orig = in.readAllBytes();
                    }
                }
                if (orig != null && orig.length > 16) {
                    byte[] patched = instrumentFallbackResourceManager(orig);
                    if (patched != null) {
                        redefineBootClass(frmCls, patched);
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:frmRedef", ignored);
        }
        preloadOwnInnerClasses();
    }

    private static final void preloadOwnInnerClasses() {
        ClassLoader cl = boot_Boot2.class.getClassLoader();
        for (int i = 1; i <= 24; i++) {
            try {
                Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2$" + i, false, cl);
            } catch (Throwable ignored) {
            }
        }
    }

    private static final void bindGateMethodHandlesOnly() {
        try {
            Class<?> gateCls = Class.forName(GATE_INTERNAL.replace('/', '.'), false, null);
            java.lang.invoke.MethodHandles.Lookup lk = java.lang.invoke.MethodHandles.lookup();
            java.lang.invoke.MethodHandle mhScan = lk.findStatic(
                    boot_Boot2.class, "openScannerStream",
                    java.lang.invoke.MethodType.methodType(InputStream.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhModInfo = lk.findStatic(
                    boot_Boot2.class, "onModInfoInit",
                    java.lang.invoke.MethodType.methodType(void.class, Object.class));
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
            java.lang.invoke.MethodHandle mhHealGet = lk.findStatic(
                    boot_Boot2.class, "vaultHealGetResource",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, String.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhHealStack = lk.findStatic(
                    boot_Boot2.class, "vaultHealGetStack",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, Object.class, String.class, Object.class, Object.class));
            java.lang.invoke.MethodHandle mhHealList = lk.findStatic(
                    boot_Boot2.class, "vaultHealListResources",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, Object.class, String.class, Object.class, String.class, Object.class));
            java.lang.invoke.MethodHandle mhHealListStacks = lk.findStatic(
                    boot_Boot2.class, "vaultHealListStacks",
                    java.lang.invoke.MethodType.methodType(Object.class, Object.class, Object.class, String.class, Object.class, String.class, Object.class));
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(gateCls)) {
                String fn = f.getName();
                Object targetMh = null;
                if ("scanStreamMh".equals(fn)) targetMh = mhScan;
                else if ("modInfoHookMh".equals(fn)) targetMh = mhModInfo;
                else if ("packMatchMh".equals(fn)) targetMh = mhMatch;
                else if ("packNsMh".equals(fn)) targetMh = mhNs;
                else if ("packGetMh".equals(fn)) targetMh = mhGet;
                else if ("packListMh".equals(fn)) targetMh = mhList;
                else if ("packHealGetMh".equals(fn)) targetMh = mhHealGet;
                else if ("packHealStackMh".equals(fn)) targetMh = mhHealStack;
                else if ("packHealListMh".equals(fn)) targetMh = mhHealList;
                else if ("packHealListStacksMh".equals(fn)) targetMh = mhHealListStacks;
                if (targetMh != null) {
                    boot_DirectMemory.directPutFieldReferenceVolatile(null, f, targetMh);
                }
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_Boot2.java:rebindGate", ignored);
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

    private static final boolean hasFramelessTryCatch(org.objectweb.asm.tree.ClassNode cn) {
        if (cn == null || cn.methods == null || (cn.version & 0xFFFF) < Opcodes.V1_6) {
            return false;
        }
        for (org.objectweb.asm.tree.MethodNode mn : cn.methods) {
            if (mn == null || mn.tryCatchBlocks == null || mn.tryCatchBlocks.isEmpty()
                    || mn.instructions == null || mn.instructions.size() == 0) {
                continue;
            }
            boolean hasFrame = false;
            for (org.objectweb.asm.tree.AbstractInsnNode p = mn.instructions.getFirst(); p != null; p = p.getNext()) {
                if (p instanceof org.objectweb.asm.tree.FrameNode) {
                    hasFrame = true;
                    break;
                }
            }
            if (!hasFrame) {
                return true;
            }
        }
        return false;
    }

    static final byte[] wrapAllTryCatch(byte[] bytes) {
        try {
            ClassReader cr = new ClassReader(bytes);
            org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode();
            cr.accept(cn, 0);
            boolean frameless = hasFramelessTryCatch(cn);
            if (!wrapAllTryCatchNode(cn)) {
                return null;
            }
            if (frameless) {
                for (org.objectweb.asm.tree.MethodNode mn : cn.methods) {
                    if (mn != null && (mn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0
                            && mn.instructions != null && mn.instructions.size() > 0) {
                        mn.maxStack = Math.min(0xFFFF, Math.max(mn.maxStack + 2, 4));
                    }
                }
            }
            ClassWriter cw = new ClassWriter(cr, frameless ? 0 : ClassWriter.COMPUTE_MAXS);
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
            if (FALLBACK_RM_INTERNAL.equals(name)) {
                return instrumentFallbackResourceManager(bytes);
            }
            if (SCANNER_INTERNAL.equals(name)) {
                return instrumentModScanner(bytes);
            }
            if (MOD_INFO_INTERNAL.equals(name)) {
                return instrumentModInfo(bytes);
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
        try {
            if (boot_AliceHotSpot.LAST_CTL_FN != 0L) {
                boot_AliceHotSpot.registerCurrentThreadProtected();
            }
        } catch (Throwable ignored) {
        }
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
            long iuKlass = boot_AliceHotSpot.findKlassByNameDirect("jdk/internal/misc/Unsafe");
            if (iuKlass == 0L) {
                Object iuObj = boot_DirectMemory.optionalInternalUnsafe();
                if (iuObj != null && "jdk.internal.misc.Unsafe".equals(iuObj.getClass().getName())) {
                    iuKlass = boot_AliceHotSpot.getKlass(iuObj.getClass());
                }
            }
            if (iuKlass == 0L) {
                Class<?>[] loaded = boot_AliceHotSpot.getLoadedClassesDirect();
                if (loaded != null) {
                    for (Class<?> c : loaded) {
                        if (c != null && "jdk.internal.misc.Unsafe".equals(c.getName())) {
                            iuKlass = boot_AliceHotSpot.getKlass(c);
                            break;
                        }
                    }
                }
            }
            if (iuKlass == 0L) {
                iuKlass = boot_AliceHotSpot.getKlass(Class.forName("jdk.internal.misc.Unsafe", false, null));
            }
            if (iuKlass == 0L) {
                return 0;
            }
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
                long mp = boot_AliceHotSpot.findMethodByKlass(iuKlass, specs[i][0], specs[i][1]);
                if (mp != 0L) {
                    int acc = boot_DirectMemory.directGetInt(mp + boot_AliceHotSpot.Method_access_flags_offset);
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
                long cm = boot_DirectMemory.directGetLong(mp + boot_AliceHotSpot.Method_constMethod_offset);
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

    /** Whitelist cryptographic fingerprint of a genuine Forge 1.20.1 / ModLauncher runtime (expected 0x7F). */
    private static final int probeRealForgeRuntime() {
        int mask = 0;
        try {
            ClassLoader sysCl = ClassLoader.getSystemClassLoader();
            if (sysCl != null) {
                Class<?> bs = Class.forName("cpw.mods.bootstraplauncher.BootstrapLauncher", false, sysCl);
                if (bs != null) {
                    mask |= 0x01;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (Launcher.INSTANCE != null && Launcher.INSTANCE.findLayerManager().isPresent()) {
                if (Launcher.INSTANCE.findLayerManager().get()
                        .getLayer(cpw.mods.modlauncher.api.IModuleLayerManager.Layer.SERVICE).isPresent()) {
                    mask |= 0x02;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            ClassLoader fmlCl = net.minecraftforge.fml.loading.ImmediateWindowProvider.class.getClassLoader();
            Class<?> fmlLoaderCls = Class.forName("net.minecraftforge.fml.loading.FMLLoader", false, fmlCl);
            Path mdir = net.minecraftforge.fml.loading.FMLPaths.MODSDIR.get();
            if (fmlLoaderCls != null && mdir != null && Files.isDirectory(mdir)) {
                mask |= 0x04;
            }
        } catch (Throwable ignored) {
        }
        try {
            Path gdir = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get();
            Path cdir = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
            if (gdir != null && Files.isDirectory(gdir) && cdir != null) {
                mask |= 0x08;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (Launcher.INSTANCE != null) {
                Field tshF = null, lpF = null;
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Launcher.class)) {
                    if ("transformationServicesHandler".equals(f.getName())) tshF = f;
                    else if ("launchPlugins".equals(f.getName())) lpF = f;
                }
                if (tshF != null && lpF != null
                        && boot_DirectMemory.directGetFieldReference(Launcher.INSTANCE, tshF) != null
                        && boot_DirectMemory.directGetFieldReference(Launcher.INSTANCE, lpF) != null) {
                    mask |= 0x10;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            ClassLoader ownCl = boot_Boot2.class.getClassLoader();
            if (ownCl != null
                    && Class.forName("cpw.mods.cl.ModuleClassLoader", false, Launcher.class.getClassLoader())
                            .isInstance(ownCl)) {
                mask |= 0x20;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (boot_AliceHotSpot.findKlassByNameDirect("cpw/mods/modlauncher/Launcher") != 0L
                    && (boot_AliceHotSpot.findKlassByNameDirect("net/minecraftforge/fml/loading/FMLLoader") != 0L
                            || boot_AliceHotSpot.findKlassByNameDirect("net/minecraftforge/fml/loading/ImmediateWindowHandler") != 0L)) {
                mask |= 0x40;
            } else {
                Class<?>[] loaded = boot_AliceHotSpot.getLoadedClassesDirect();
                if (loaded != null) {
                    boolean hasLauncher = false, hasFml = false;
                    for (Class<?> c : loaded) {
                        if (c == null) continue;
                        String cn = c.getName();
                        if ("cpw.mods.modlauncher.Launcher".equals(cn)) hasLauncher = true;
                        else if ("net.minecraftforge.fml.loading.FMLLoader".equals(cn)
                                || "net.minecraftforge.fml.loading.ImmediateWindowHandler".equals(cn)) hasFml = true;
                        if (hasLauncher && hasFml) {
                            mask |= 0x40;
                            break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return mask;
    }

    private static final void deriveAndInstallSuperKey(Class<?> anchor, long fnCtl, long mappedBase) {
        byte[] kBoot = null;
        byte[] superKey = null;
        long rawBuf = 0L;
        try {
            boot_TranscenLog.traceBoot("boot2:derive:kBoot:start", false);
            kBoot = boot_VaultKey.deriveSelfLockKey();
            boot_TranscenLog.traceBoot("boot2:derive:kBoot:done len=" + (kBoot != null ? kBoot.length : -1), false);
            byte[] raw = new byte[64];
            long got = 0L;
            if (fnCtl != 0L) {
                rawBuf = boot_DirectMemory.directAllocateMemory(64L);
                if (rawBuf != 0L) {
                    boot_DirectMemory.directSetMemory(rawBuf, 64L, (byte) 0);
                    got = boot_AliceHotSpot.invokeNative(fnCtl, 10L, mappedBase, rawBuf, 0L);
                    if (got >= 64L) {
                        raw = boot_AliceHotSpot.readBytes(rawBuf, 64);
                    }
                }
            }
            boot_TranscenLog.traceBoot("boot2:derive:op10:done got=" + got, false);
            int healedPreProbe = boot_DirectMemory.verifyStubLocks();
            long jvmBase = readBeLong(raw, 0);
            long jvmSize = readBeLong(raw, 8);
            boot_TranscenLog.traceBoot("boot2:derive:probeUnsafe:start healed=" + healedPreProbe, false);
            int unsafeNativeMask = probeUnsafeNatives(jvmBase, jvmSize);
            boot_TranscenLog.traceBoot("boot2:derive:probeConst:start unsafeMask=0x" + Integer.toHexString(unsafeNativeMask), false);
            int constVal = probeConstMethodPatch();
            boot_TranscenLog.traceBoot("boot2:derive:pingPong:start constVal=0x" + Integer.toHexString(constVal), false);
            long javaPong = runJavaThreadPingPong();
            boot_TranscenLog.traceBoot("boot2:derive:probeForge:start", false);
            int forgeMask = probeRealForgeRuntime();

            long expectedNativePong = Long.rotateLeft(0x5A93E1C47B28D60FL * 0x9E3779B97F4A7C15L, 27) ^ 0xBF58476D1CE4E5B9L;
            long expectedJavaPong = Long.rotateLeft(0x3C71A9E52D84F603L * 0x94D049BB133111EBL, 19) ^ 0xD1B54A32D192ED03L;
            long nativePong = readBeLong(raw, 16);
            int staticAgents = ((raw[56] & 0xFF) << 24) | ((raw[57] & 0xFF) << 16) | ((raw[58] & 0xFF) << 8) | (raw[59] & 0xFF);
            int dbgFlags = ((raw[60] & 0xFF) << 24) | ((raw[61] & 0xFF) << 16) | ((raw[62] & 0xFF) << 8) | (raw[63] & 0xFF);
            boot_TranscenLog.traceBoot("boot2:derive:summary channel=" + boot_DirectMemory.getActiveChannel()
                    + " x64=" + boot_DirectMemory.isX64StubsInstalled()
                    + " stubs=" + boot_DirectMemory.getLockedStubCount()
                    + " cldgOk=" + (boot_AliceHotSpot.ClassLoaderDataGraph_head_addr != 0L)
                    + " got=" + got
                    + " unsafe=0x" + Integer.toHexString(unsafeNativeMask)
                    + " const=0x" + Integer.toHexString(constVal)
                    + " forge=0x" + Integer.toHexString(forgeMask)
                    + " agents=" + staticAgents
                    + " dbg=0x" + Integer.toHexString(dbgFlags)
                    + " nPongOk=" + (nativePong == expectedNativePong)
                    + " jPongOk=" + (javaPong == expectedJavaPong), false);
            if (got < 64L || unsafeNativeMask != 0x3FFF || constVal != 0x5A3C || forgeMask != 0x7F
                    || staticAgents != 0 || dbgFlags != 0
                    || nativePong != expectedNativePong || javaPong != expectedJavaPong) {
                boot_TranscenLog.log("SUPERKEY_DRIFT",
                        "channel=" + boot_DirectMemory.getActiveChannel()
                                + " x64=" + boot_DirectMemory.isX64StubsInstalled()
                                + " stubs=" + boot_DirectMemory.getLockedStubCount()
                                + " healedPreProbe=" + healedPreProbe
                                + " cldgHeadOk=" + (boot_AliceHotSpot.ClassLoaderDataGraph_head_addr != 0L)
                                + " klassNameOff=" + boot_AliceHotSpot.Klass_name_offset
                                + " got=" + got
                                + " unsafeMask=0x" + Integer.toHexString(unsafeNativeMask)
                                + " constVal=0x" + Integer.toHexString(constVal)
                                + " forgeMask=0x" + Integer.toHexString(forgeMask)
                                + " staticAgents=" + staticAgents
                                + " dbgFlags=0x" + Integer.toHexString(dbgFlags)
                                + " nativePongOk=" + (nativePong == expectedNativePong)
                                + " javaPongOk=" + (javaPong == expectedJavaPong),
                        null);
            }

            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            md.update(kBoot);
            putBeInt(md, unsafeNativeMask);
            putBeInt(md, constVal);
            md.update(raw, 16, 48);
            putBeLong(md, javaPong);
            putBeInt(md, forgeMask);
            md.update(SUPER_LOCK_SALT);
            byte[] keySuffix = resolveKeySuffixBytes(anchor);
            if (keySuffix != null && keySuffix.length > 0) {
                md.update(keySuffix);
            }
            superKey = md.digest();
            if (keySuffix != null) {
                java.util.Arrays.fill(keySuffix, (byte) 0);
            }
            boot_VaultKey.installSuperKey(superKey);
            if (boot_VaultKey.isIwpActive()) {
                boot_TranscenEarlyWindowProvider_aafj.installSuperKey(superKey);
            }
            boot_TranscenLog.traceBoot("boot2:derive:superKey:installed", false);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1460", ignored); 
        } finally {
            if (rawBuf != 0L) {
                boot_DirectMemory.directSetMemory(rawBuf, 64L, (byte) 0);
                boot_DirectMemory.directFreeMemory(rawBuf);
            }
            if (kBoot != null) {
                java.util.Arrays.fill(kBoot, (byte) 0);
            }
            if (superKey != null) {
                java.util.Arrays.fill(superKey, (byte) 0);
            }
        }
    }

    private static final byte[] extractKeySuffixBlob(Class<?> anchor) {
        try {
            byte[] blob = boot_VaultKey.readKeySuffixSection(anchor != null ? anchor : boot_Boot2.class);
            return (blob != null && blob.length > 28) ? blob : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final byte[] decryptKeySuffixBlob(byte[] blob, String passphrase) {
        if (blob == null || blob.length <= 28 || passphrase == null || passphrase.isEmpty()) {
            return null;
        }
        byte[] key = null;
        try {
            key = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(passphrase.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] nonce = java.util.Arrays.copyOfRange(blob, 0, 12);
            javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE,
                    new javax.crypto.spec.SecretKeySpec(key, "AES"),
                    new javax.crypto.spec.GCMParameterSpec(128, nonce));
            cipher.updateAAD(KEY_SUFFIX_AAD.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return cipher.doFinal(blob, 12, blob.length - 12);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (key != null) {
                java.util.Arrays.fill(key, (byte) 0);
            }
        }
    }

    private static final String fetchGeoText(String urlStr, String charset) {
        java.net.HttpURLConnection conn = null;
        try {
            java.net.URL url = new java.net.URL(urlStr);
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(2000);
            conn.setReadTimeout(2500);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return null;
            }
            try (InputStream in = conn.getInputStream()) {
                byte[] data = in.readAllBytes();
                if (data.length == 0) {
                    return null;
                }
                return new String(data, java.nio.charset.Charset.forName(charset));
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    /** Returns: 1 = Shanghai, 0 = confirmed non-Shanghai, -1 = offline / unreachable. */
    private static final int probeIpShanghaiStatus() {
        String[][] endpoints = {
            { "http://whois.pconline.com.cn/ipJson.jsp?json=true", "GBK" },
            { "http://ip-api.com/json/?fields=status,regionName,city&lang=zh-CN", "UTF-8" },
            { "https://ipinfo.io/json", "UTF-8" }
        };
        for (int i = 0; i < endpoints.length; i++) {
            String body = fetchGeoText(endpoints[i][0], endpoints[i][1]);
            if (body == null) {
                continue;
            }
            String trimmed = body.trim();
            if (trimmed.length() < 8 || (!trimmed.contains("{") && !trimmed.contains(":"))) {
                continue;
            }
            String lower = trimmed.toLowerCase(java.util.Locale.ROOT);
            if (trimmed.contains("上海") || lower.contains("shanghai")) {
                return 1;
            }
            return 0;
        }
        return -1;
    }

    private static final String resolveCurrentPlayerUsername() {
        try {
            String cmd = System.getProperty("sun.java.command");
            if (cmd != null && !cmd.isEmpty()) {
                String[] tokens = cmd.split("\\s+");
                for (int i = 0; i < tokens.length - 1; i++) {
                    if ("--username".equals(tokens[i])) {
                        String u = tokens[i + 1].trim();
                        if (!u.isEmpty()) {
                            return u;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            ClassLoader cl = Thread.currentThread().getContextClassLoader();
            if (cl != null) {
                Class<?> mcCls = boot_AliceHotSpot.findLoadedClass(cl, "net.minecraft.client.Minecraft");
                if (mcCls != null) {
                    Object mc = null;
                    for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(mcCls)) {
                        if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == mcCls) {
                            mc = boot_DirectMemory.directGetFieldReference(null, f);
                            if (mc != null) break;
                        }
                    }
                    if (mc != null) {
                        for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(mcCls)) {
                            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                                    && f.getType().getName().equals("net.minecraft.client.User")) {
                                Object userObj = boot_DirectMemory.directGetFieldReference(mc, f);
                                if (userObj != null) {
                                    for (java.lang.reflect.Field uf : boot_AliceHotSpot.getDeclaredFieldsBypass(userObj.getClass())) {
                                        if (!java.lang.reflect.Modifier.isStatic(uf.getModifiers())
                                                && uf.getType() == String.class) {
                                            Object nameVal = boot_DirectMemory.directGetFieldReference(userObj, uf);
                                            if (nameVal instanceof String s && !s.isEmpty()) {
                                                return s;
                                            }
                                        }
                                    }
                                }
                                break;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static final javax.swing.JButton makeXpBwButton(String text, java.awt.Font font) {
        javax.swing.JButton btn = new javax.swing.JButton(text) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                int w = getWidth();
                int h = getHeight();
                boolean pressed = getModel().isArmed() && getModel().isPressed();
                g.setColor(java.awt.Color.WHITE);
                g.fillRect(0, 0, w, h);
                g.setColor(java.awt.Color.BLACK);
                g.drawRect(0, 0, w - 2, h - 2);
                g.fillRect(1, h - 2, w - 1, 2);
                g.fillRect(w - 2, 1, 2, h - 1);
                g.setFont(getFont());
                java.awt.FontMetrics fm = g.getFontMetrics();
                int tx = (w - fm.stringWidth(getText())) / 2 + (pressed ? 1 : 0);
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent() + (pressed ? 1 : 0);
                g.drawString(getText(), tx, ty);
            }
        };
        btn.setFont(font);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setContentAreaFilled(false);
        btn.setOpaque(true);
        btn.setBackground(java.awt.Color.WHITE);
        btn.setForeground(java.awt.Color.BLACK);
        btn.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return btn;
    }

    private static final String showMinimalBwXpKeyDialog() {
        final String[] result = new String[1];
        try {
            System.setProperty("java.awt.headless", "false");
            Runnable task = new Runnable() {
                @Override
                public void run() {
                    final java.awt.Font uiFont = new java.awt.Font("Microsoft YaHei UI", java.awt.Font.PLAIN, 13);
                    final java.awt.Font titleFont = new java.awt.Font("Microsoft YaHei UI", java.awt.Font.PLAIN, 13);
                    final javax.swing.JDialog dialog = new javax.swing.JDialog((java.awt.Frame) null, "srparasites", true);
                    dialog.setUndecorated(true);
                    dialog.setAlwaysOnTop(true);
                    dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);

                    javax.swing.JPanel root = new javax.swing.JPanel(new java.awt.BorderLayout());
                    root.setBackground(java.awt.Color.WHITE);
                    root.setBorder(javax.swing.BorderFactory.createLineBorder(java.awt.Color.BLACK, 1));

                    // Minimal B&W XP-style top title bar with draggable area + [_] [X]
                    javax.swing.JPanel titleBar = new javax.swing.JPanel(new java.awt.BorderLayout());
                    titleBar.setBackground(java.awt.Color.WHITE);
                    titleBar.setPreferredSize(new java.awt.Dimension(380, 30));
                    titleBar.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, java.awt.Color.BLACK));

                    javax.swing.JLabel titleLabel = new javax.swing.JLabel("  srparasites");
                    titleLabel.setFont(titleFont);
                    titleLabel.setForeground(java.awt.Color.BLACK);
                    titleBar.add(titleLabel, java.awt.BorderLayout.WEST);

                    javax.swing.JPanel winBtns = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 4, 4));
                    winBtns.setBackground(java.awt.Color.WHITE);
                    javax.swing.JButton minBtn = makeXpBwButton("_", uiFont);
                    minBtn.setPreferredSize(new java.awt.Dimension(24, 21));
                    minBtn.addActionListener(e -> dialog.setLocation(dialog.getX(), dialog.getY()));
                    javax.swing.JButton closeBtn = makeXpBwButton("X", uiFont);
                    closeBtn.setPreferredSize(new java.awt.Dimension(24, 21));
                    closeBtn.addActionListener(e -> {
                        result[0] = null;
                        dialog.dispose();
                    });
                    winBtns.add(minBtn);
                    winBtns.add(closeBtn);
                    titleBar.add(winBtns, java.awt.BorderLayout.EAST);

                    final java.awt.Point[] dragStart = new java.awt.Point[1];
                    titleBar.addMouseListener(new java.awt.event.MouseAdapter() {
                        @Override public void mousePressed(java.awt.event.MouseEvent e) { dragStart[0] = e.getPoint(); }
                    });
                    titleBar.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
                        @Override public void mouseDragged(java.awt.event.MouseEvent e) {
                            if (dragStart[0] != null) {
                                java.awt.Point loc = dialog.getLocation();
                                dialog.setLocation(loc.x + e.getX() - dragStart[0].x, loc.y + e.getY() - dragStart[0].y);
                            }
                        }
                    });

                    // Body panel: prompt label + 1px black-bordered input + classic B&W buttons
                    javax.swing.JPanel body = new javax.swing.JPanel(null);
                    body.setBackground(java.awt.Color.WHITE);
                    body.setPreferredSize(new java.awt.Dimension(380, 118));

                    javax.swing.JLabel lbl = new javax.swing.JLabel("请输入密钥");
                    lbl.setFont(uiFont);
                    lbl.setForeground(java.awt.Color.BLACK);
                    lbl.setBounds(14, 14, 350, 20);
                    body.add(lbl);

                    final javax.swing.JTextField input = new javax.swing.JTextField();
                    input.setFont(uiFont);
                    input.setBackground(java.awt.Color.WHITE);
                    input.setForeground(java.awt.Color.BLACK);
                    input.setCaretColor(java.awt.Color.BLACK);
                    input.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                            javax.swing.BorderFactory.createLineBorder(java.awt.Color.BLACK, 1),
                            javax.swing.BorderFactory.createEmptyBorder(2, 5, 2, 5)));
                    input.setBounds(14, 40, 352, 26);
                    body.add(input);

                    javax.swing.JButton okBtn = makeXpBwButton("确定", uiFont);
                    okBtn.setBounds(14, 78, 86, 26);
                    javax.swing.JButton cancelBtn = makeXpBwButton("取消", uiFont);
                    cancelBtn.setBounds(110, 78, 86, 26);

                    java.awt.event.ActionListener submit = e -> {
                        result[0] = input.getText();
                        dialog.dispose();
                    };
                    okBtn.addActionListener(submit);
                    input.addActionListener(submit);
                    cancelBtn.addActionListener(e -> {
                        result[0] = null;
                        dialog.dispose();
                    });
                    body.add(okBtn);
                    body.add(cancelBtn);

                    root.add(titleBar, java.awt.BorderLayout.NORTH);
                    root.add(body, java.awt.BorderLayout.CENTER);
                    dialog.setContentPane(root);
                    dialog.pack();
                    dialog.setLocationRelativeTo(null);
                    dialog.setVisible(true);
                }
            };
            if (javax.swing.SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                javax.swing.SwingUtilities.invokeAndWait(task);
            }
        } catch (Throwable ignored) {
            return null;
        }
        return result[0];
    }

    private static final byte[] resolveKeySuffixBytes(Class<?> anchor) {
        byte[] blob = extractKeySuffixBlob(anchor);
        int ipStatus = probeIpShanghaiStatus();
        boolean requirePrompt;
        if (ipStatus == 1) {
            requirePrompt = true;
        } else if (ipStatus == 0) {
            requirePrompt = false;
        } else {
            String playerName = resolveCurrentPlayerUsername();
            requirePrompt = playerName != null && "Wgh_Accept".equalsIgnoreCase(playerName.trim());
        }
        String passphrase = requirePrompt ? showMinimalBwXpKeyDialog() : KEY_SUFFIX_DEFAULT_PASS;
        byte[] plain = decryptKeySuffixBlob(blob, passphrase);
        if (plain != null && plain.length > 0) {
            return plain;
        }
        try {
            return java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("bad:" + String.valueOf(passphrase)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            return new byte[] { 0x5A, 0x3C, (byte) 0xA5 };
        }
    }

    private static final void registerNativeJarHashGuard(long fnCtl, Path jarPath)
    {
        if (fnCtl == 0L || jarPath == null)
        {
            return;
        }
        byte[] utf8 = jarPath.toAbsolutePath().normalize().toString()
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (utf8.length == 0 || utf8.length > 2048)
        {
            return;
        }
        long buf = 0L;
        try
        {
            buf = boot_DirectMemory.directAllocateMemory(utf8.length + 1L);
            if (buf != 0L)
            {
                boot_DirectMemory.directCopyMemory(utf8, BYTE_ARRAY_BASE, null, buf, utf8.length);
                boot_DirectMemory.directPutByte(buf + utf8.length, (byte) 0);
                boot_AliceHotSpot.invokeNative(fnCtl, 56L, buf, utf8.length, 0L);
            }
        } finally
        {
            if (buf != 0L)
            {
                boot_DirectMemory.directFreeMemory(buf);
            }
        }
    }

    public static final void attachFromIwp(Class<?> anchor, long fnCtl, long mappedBase)
    {
        if (!BOUND)
        {
            FN_CTL = fnCtl;
            MAPPED_BASE = mappedBase;
            boot_AliceHotSpot.LAST_CTL_FN = fnCtl;
            BOUND = true;
        }
        Path jarPath = resolveJarPath(anchor != null ? anchor : boot_Boot2.class);
        if (jarPath != null)
        {
            OWN_JAR_PATH = jarPath;
            System.setProperty(OWN_JAR_PROP, jarPath.toString());
            registerNativeJarHashGuard(fnCtl, jarPath);
        }
        JVMTI_READY = fnCtl != 0L;
        bindGateMethodHandlesOnly();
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
            registerNativeJarHashGuard(fnCtl, jarPath);
        }
        boolean firstBoot = !"1".equals(System.getProperty(boot_VaultKey.GATE_INSTALLED_PROP));
        if (firstBoot || !boot_VaultKey.hasSuperKey()) {
            deriveAndInstallSuperKey(anchor, fnCtl, mappedBase);
        }
        ensureStage2Loaded(anchor);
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
            boot_TranscenLog.traceBoot("boot2:probe:boot2 ok=" + (probe != null), false);
            if (probe != null) {
                new ClassReader(probe).getClassName();
                java.util.Arrays.equals(probe, probe);
            }
            byte[] modProbe = readCleanOwnClassBytes("net/minecraftforge/lessiertranscen/TranscenMod");
            boot_TranscenLog.traceBoot("boot2:probe:mod ok=" + (modProbe != null), false);
            if (modProbe != null) {
                new ClassReader(modProbe).getClassName();
            }
            boot_TranscenLog.traceBoot("boot2:initBareJvmti:start", false);
            boolean jvmtiOk = initBareJvmti(fnCtl, mappedBase);
            long vehStat = fnCtl != 0L ? boot_AliceHotSpot.invokeNative(fnCtl, 52L, 0L, 0L, 0L) : 0L;
            boot_TranscenLog.traceBoot("boot2:initBareJvmti:done ok=" + jvmtiOk
                    + " veh=0x" + Long.toHexString(vehStat & 0xFFFFFFFFL)
                    + " skip=" + (vehStat >>> 32), false);
            if (jvmtiOk) {
                healEarlyOwnBootClasses();
                installJvmGateViaNative(anchor);
                boot_TranscenLog.traceBoot("boot2:installGate:done", false);
                bindScannerGateAndHook();
                long vehStat2 = fnCtl != 0L ? boot_AliceHotSpot.invokeNative(fnCtl, 52L, 0L, 0L, 0L) : 0L;
                boot_TranscenLog.traceBoot("boot2:bindScanner:done veh=0x"
                        + Long.toHexString(vehStat2 & 0xFFFFFFFFL)
                        + " skip=" + (vehStat2 >>> 32), false);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1530", ignored); 
        }
    }

    /**
     * Immediately purges any early-agent bytecode instrumentation (such as foreign return-policy
     * prologues) from bootstrap classes loaded before our JVMTI ClassFileLoadHook became active,
     * and re-welds {@link boot_DirectMemory}'s x64 leaf/syscall Method* stubs.
     */
    private static final void healEarlyOwnBootClasses() {
        if (!JVMTI_READY) {
            return;
        }
        java.util.List<Class<?>> targets = new java.util.ArrayList<Class<?>>(32);
        java.util.Set<Class<?>> seen = java.util.Collections.newSetFromMap(
                new java.util.IdentityHashMap<Class<?>, Boolean>());
        Class<?>[] roots = new Class<?>[] {
            boot_Boot2.class,
            boot_Stage0.class,
            boot_VaultKey.class,
            boot_TranscenLog.class,
            boot_DirectMemory.class,
            boot_AliceHotSpot.class
        };
        for (Class<?> root : roots) {
            collectLoadedOwnClassTree(root, targets, seen);
        }
        try {
            ClassLoader ownCl = boot_Boot2.class.getClassLoader();
            if (ownCl != null) {
                java.lang.invoke.MethodHandle findLoaded = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                        ClassLoader.class,
                        "findLoadedClass",
                        java.lang.invoke.MethodType.methodType(Class.class, String.class));
                String[] extraEarly = new String[] {
                    "net.minecraftforge.lessiertranscen.boot_TranscenEarlyWindowProvider_aafj",
                    "net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass",
                    "net.minecraftforge.lessiertranscen.boot_UnsafeInterceptor"
                };
                for (String bin : extraEarly) {
                    Class<?> loaded = (Class<?>) findLoaded.invokeExact(ownCl, bin);
                    if (loaded != null) {
                        collectLoadedOwnClassTree(loaded, targets, seen);
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:healEarlyProbe", ignored);
        }
        java.util.Map<String, byte[]> dmCleanMap = null;
        int ok = 0;
        try {
            for (int i = 0; i < targets.size(); i++) {
                Class<?> cls = targets.get(i);
                try {
                    String internal = cls.getName().replace('.', '/');
                    byte[] clean;
                    if (internal.equals("net/minecraftforge/lessiertranscen/boot_DirectMemory")
                            || internal.startsWith("net/minecraftforge/lessiertranscen/boot_DirectMemory$")) {
                        if (dmCleanMap == null) {
                            dmCleanMap = boot_Stage0.extractCleanDirectMemoryClasses(boot_Boot2.class);
                        }
                        clean = dmCleanMap != null ? dmCleanMap.get(internal) : null;
                        if (clean == null) {
                            clean = readCleanOwnClassBytes(internal);
                        }
                    } else {
                        clean = readCleanOwnClassBytes(internal);
                    }
                    if (clean != null && clean.length >= 16 && redefineBootClass(cls, clean)) {
                        ok++;
                    }
                } catch (Throwable ignored) {
                    net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:healEarlyOne", ignored);
                }
            }
        } finally {
            if (dmCleanMap != null) {
                for (byte[] b : dmCleanMap.values()) {
                    if (b != null) {
                        java.util.Arrays.fill(b, (byte) 0);
                    }
                }
            }
        }
        boot_DirectMemory.verifyStubLocks();
        boot_TranscenLog.traceBoot("boot2:healEarlyOwn:done ok=" + ok + " total=" + targets.size(), false);
    }

    private static final void collectLoadedOwnClassTree(
            Class<?> cls,
            java.util.List<Class<?>> out,
            java.util.Set<Class<?>> seen) {
        if (cls == null || cls.isArray() || cls.isPrimitive() || cls.isInterface() || cls.isHidden()) {
            return;
        }
        String name = cls.getName();
        if (name == null || !name.startsWith("net.minecraftforge.lessiertranscen.")
                || name.indexOf("$$Lambda") >= 0 || name.indexOf("$Lambda$") >= 0
                || name.indexOf("/0x") >= 0 || name.indexOf("+0x") >= 0) {
            return;
        }
        if (!seen.add(cls)) {
            return;
        }
        out.add(cls);
        try {
            Class<?>[] nested = cls.getDeclaredClasses();
            if (nested != null) {
                for (int i = 0; i < nested.length; i++) {
                    collectLoadedOwnClassTree(nested[i], out, seen);
                }
            }
        } catch (Throwable ignored) {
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
            Object tsh = boot_DirectMemory.directGetFieldReference(Launcher.INSTANCE, tshField);
            if (tsh == null) return;
            Object store = null;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(tsh.getClass()))
            {
                if ("transformStore".equals(field.getName()))
                {
                    store = boot_DirectMemory.directGetFieldReference(tsh, field);
                    break;
                }
            }
            if (store == null) return;
            int removed = 0;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(store.getClass()))
            {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                Object val = boot_DirectMemory.directGetFieldReference(store, field);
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

    private static final void installJvmGateViaNative(Class<?> resourceAnchor)
    {
        if ("1".equals(System.getProperty(boot_VaultKey.GATE_INSTALLED_PROP))) {
            boot_TranscenLog.traceBoot("gate:skipAlreadyInstalled", false);
            return;
        }
        try
        {
            boot_TranscenLog.traceBoot("gate:enter anchor=" + (resourceAnchor != null ? resourceAnchor.getName() : "null"), false);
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
            Map<String, byte[]> memGate = boot_VaultKey.STAGE1_GATE_CLASSES;
            try
            {
                for (String src : sources)
                {
                    boot_TranscenLog.traceBoot("gate:src:read src=" + src, false);
                    byte[] classBytes = memGate != null ? memGate.get(src) : null;
                    if (classBytes == null)
                    {
                        classBytes = boot_VaultKey.readOwnResource(resourceAnchor, src + ".class");
                    }
                    boot_TranscenLog.traceBoot("gate:src:readDone src=" + src + " len=" + (classBytes != null ? classBytes.length : -1), false);
                    if (classBytes == null) throw new IllegalStateException("g0");
                    String dst = remap.get(src);
                    byte[] remapped = remapClass(classBytes, remap);
                    boot_TranscenLog.traceBoot("gate:src:remapped dst=" + dst + " len=" + remapped.length, false);
                    if (!defineBootstrapClassNative(dst, remapped))
                    {
                        throw new IllegalStateException("g1");
                    }
                }
            } finally
            {
                if (memGate != null)
                {
                    for (byte[] b : memGate.values())
                    {
                        if (b != null) java.util.Arrays.fill(b, (byte) 0);
                    }
                    memGate.clear();
                    boot_VaultKey.STAGE1_GATE_CLASSES = null;
                }
            }
            boot_TranscenLog.traceBoot("gate:forName:start name=" + GATE_INTERNAL, false);
            Class<?> gateCls = Class.forName(GATE_INTERNAL.replace('/', '.'), true, null);
            boot_TranscenLog.traceBoot("gate:warm:start", false);
            boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                    gateCls, "warm", java.lang.invoke.MethodType.methodType(void.class)).invokeExact();
            boot_TranscenLog.traceBoot("gate:warm:done", false);
            long gateKlass = boot_AliceHotSpot.getKlass(gateCls);
            boot_TranscenLog.traceBoot("gate:meta klass=0x" + Long.toHexString(gateKlass) + " mirrorOff=" + boot_AliceHotSpot.Klass_java_mirror_offset, false);
            if (gateKlass != 0L && boot_AliceHotSpot.Klass_java_mirror_offset > 0L)
            {
                boot_TranscenLog.traceBoot("gate:op40:start", false);
                long rc40 = bootNativeJ(40, gateCls, null, gateKlass, boot_AliceHotSpot.Klass_java_mirror_offset);
                boot_TranscenLog.traceBoot("gate:op40:done rc=" + rc40, false);
            }
            boot_TranscenLog.traceBoot("gate:export:start", false);
            boolean expOk = exportBootGatePackageToAll();
            boot_TranscenLog.traceBoot("gate:export:done ok=" + expOk, false);

            int patched = 0;
            Class<?>[] targets = new Class<?>[] {
                    Runtime.class,
                    Class.forName("java.lang.Shutdown"),
                    ProcessBuilder.class,
                    Class.forName("java.lang.ProcessImpl")
            };
            for (Class<?> target : targets)
            {
                boot_TranscenLog.traceBoot("gate:tgt:read start=" + target.getName(), false);
                byte[] orig = readBootstrapClassBytes(target.getName());
                boot_TranscenLog.traceBoot("gate:tgt:readDone name=" + target.getName() + " len=" + (orig != null ? orig.length : -1), false);
                if (orig == null) continue;
                byte[] transformed = instrumentJvmClass(orig);
                boot_TranscenLog.traceBoot("gate:tgt:instDone name=" + target.getName() + " len=" + (transformed != null ? transformed.length : -1), false);
                if (transformed != null && redefineBootClass(target, transformed))
                {
                    patched++;
                }
                long vs = FN_CTL != 0L ? boot_AliceHotSpot.invokeNative(FN_CTL, 52L, 0L, 0L, 0L) : 0L;
                boot_TranscenLog.traceBoot("gate:tgt:after name=" + target.getName() + " patched=" + patched + " veh=0x" + Long.toHexString(vs & 0xFFFFFFFFL) + " skip=" + (vs >>> 32), false);
            }
            if (patched > 0)
            {
                System.setProperty(boot_VaultKey.GATE_INSTALLED_PROP, "1");
            }
            boot_TranscenLog.traceBoot("gate:done patched=" + patched, false);
        } catch (Throwable ignored)
        {
            boot_TranscenLog.traceBootEx("gate:ex", ignored);
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_Boot2.java:1755", ignored);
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
