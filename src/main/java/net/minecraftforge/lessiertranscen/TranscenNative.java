package net.minecraftforge.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Pure Zero-JNI / Zero-Instrumentation native bridge invoking {@code lt_ctl} via
 * {@link boot_AliceHotSpot#invokeNative} ({@code Method::_from_compiled_entry} CodeCache stub)
 * and driving bare-C JVMTI operations via {@link boot_AliceHotSpot#setNativePointer}.
 */
public final class TranscenNative
{
    private static final long BYTE_ARRAY_BASE = boot_DirectMemory.directArrayBaseOffset(byte[].class);
    private static final long FN_CTL;
    private static final Consumer<Object[]> HOOK_BINDER;
    private static volatile String LAST_RETRANSFORM_FAILURE;

    /** Non-Map, non-array GC strong-root node for anchored Avatars (invisible to Map/Object[] sweepers). */
    private static final class AnchorNode
    {
        final Object entity;
        final Object world;
        final long entityId;
        final long worldId;
        AnchorNode next;

        AnchorNode(Object entity, Object world, long entityId, long worldId, AnchorNode next)
        {
            this.entity = entity;
            this.world = world;
            this.entityId = entityId;
            this.worldId = worldId;
            this.next = next;
        }
    }

    private static final Object ANCHOR_LOCK = new Object();
    private static volatile AnchorNode anchorHead;
    private static final java.util.concurrent.atomic.AtomicLong NEXT_OBJECT_TAG =
            new java.util.concurrent.atomic.AtomicLong(1L);
    private static final TranscenWeakIdentityMap<Object, Long> OBJECT_TAGS =
            new TranscenWeakIdentityMap<>();

    private static final long tagOf(Object obj, boolean create)
    {
        if (obj == null) return 0L;
        Long cached = OBJECT_TAGS.get(obj);
        if (cached != null)
        {
            return cached.longValue();
        }
        for (AnchorNode cur = anchorHead; cur != null; cur = cur.next)
        {
            if (cur.entity == obj && cur.entityId != 0L)
            {
                OBJECT_TAGS.putIfAbsent(obj, Long.valueOf(cur.entityId));
                return cur.entityId;
            }
            if (cur.world == obj && cur.worldId != 0L)
            {
                OBJECT_TAGS.putIfAbsent(obj, Long.valueOf(cur.worldId));
                return cur.worldId;
            }
        }
        if (!create) return 0L;
        long fresh = NEXT_OBJECT_TAG.getAndIncrement();
        Long prev = OBJECT_TAGS.putIfAbsent(obj, Long.valueOf(fresh));
        return prev != null ? prev.longValue() : fresh;
    }

    private static final void pinAnchor(Object entity, Object world, long entityId, long worldId)
    {
        if (entity == null) return;
        synchronized (ANCHOR_LOCK)
        {
            for (AnchorNode cur = anchorHead; cur != null; cur = cur.next)
            {
                if (cur.entity == entity) return;
            }
            anchorHead = new AnchorNode(entity, world, entityId, worldId, anchorHead);
        }
    }

    private static final void unpinAnchor(Object entity)
    {
        if (entity == null) return;
        synchronized (ANCHOR_LOCK)
        {
            AnchorNode prev = null;
            AnchorNode cur = anchorHead;
            while (cur != null)
            {
                if (cur.entity == entity)
                {
                    if (prev == null) anchorHead = cur.next;
                    else prev.next = cur.next;
                } else
                {
                    prev = cur;
                }
                cur = cur.next;
            }
        }
    }

    private static final void unpinAnchorsForWorld(Object world)
    {
        if (world == null) return;
        synchronized (ANCHOR_LOCK)
        {
            AnchorNode prev = null;
            AnchorNode cur = anchorHead;
            while (cur != null)
            {
                if (cur.world == world)
                {
                    if (prev == null) anchorHead = cur.next;
                    else prev.next = cur.next;
                } else
                {
                    prev = cur;
                }
                cur = cur.next;
            }
        }
    }

    static
    {
        try
        {
            Path base = FMLPaths.CONFIGDIR.get().resolve("lessiertranscen");
            Files.createDirectories(base.resolve("native"));
            TranscenMod.bootstrapOnce();
            Object bridgeValue = System.getProperties().remove("lt.nb.0");
            if (!(bridgeValue instanceof Object[]))
            {
                throw new IllegalStateException("n0");
            }
            Object[] arr = (Object[]) bridgeValue;
            if (arr.length < 2 || !(arr[0] instanceof long[])
                    || !(arr[1] instanceof Consumer))
            {
                throw new IllegalStateException("n0");
            }
            long[] ptrs = (long[]) arr[0];
            if (ptrs.length < 1 || ptrs[0] == 0L)
            {
                throw new IllegalStateException("n1");
            }
            FN_CTL = ptrs[0];
            ptrs[0] = 0L;
            if (ptrs.length >= 2)
            {
                ptrs[1] = 0L;
            }
            @SuppressWarnings("unchecked")
            Consumer<Object[]> binder = (Consumer<Object[]>) arr[1];
            HOOK_BINDER = binder;
            if (arr.length >= 3 && arr[2] instanceof byte[])
            {
                java.util.Arrays.fill((byte[]) arr[2], (byte) 0);
                arr[2] = null;
            }

            boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
            boot_AliceHotSpot.configureNativeThreadOffsets(FN_CTL);
            boot_AliceHotSpot.syncNativeGuardMetadata(FN_CTL);
            if (boot_AliceHotSpot.Klass_access_flags_offset > 0L)
            {
                boot_AliceHotSpot.invokeNative(FN_CTL, 37L, boot_AliceHotSpot.Klass_access_flags_offset, 0L, 0L);
            }
            boot_AliceHotSpot.registerCurrentThreadProtected();

            if (!boot_Boot2.ensureDirectBridge(FN_CTL))
            {
                throw new IllegalStateException("n2");
            }

            boot(base.resolve("health-key.bin").toAbsolutePath().toString());
            try
            {
                TranscenHolderProtect.registerProtectedContainer(OBJECT_TAGS);
            } catch (Throwable ignored)
            {
            }
            try
            {
                Class<?> ppr = Class.forName(
                        "net.minecraftforge.resource.PathPackResources",
                        false,
                        TranscenNative.class.getClassLoader());
                doRetransformSingle(ppr);
                Class<?> frm = Class.forName(
                        "net.minecraft.server.packs.resources.FallbackResourceManager",
                        false,
                        TranscenNative.class.getClassLoader());
                doRetransformSingle(frm);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:178", ignored); 
            }
        } catch (Exception failure)
        {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final StackWalker CALLER_WALKER = StackWalker.getInstance(
            EnumSet.of(StackWalker.Option.RETAIN_CLASS_REFERENCE, StackWalker.Option.SHOW_HIDDEN_FRAMES));

    private TranscenNative()
    {}

    static final boolean isOwnCaller()
    {
        return isOwnCaller(TranscenNative.class);
    }

    static final boolean isOwnCaller(final Class<?> gateClass)
    {
        StackWalker walker = CALLER_WALKER;
        if (walker == null || walker.getClass() != StackWalker.class)
        {
            return false;
        }
        return walker.walk(new Function<Stream<StackWalker.StackFrame>, Boolean>()
        {
            @Override
            public final Boolean apply(Stream<StackWalker.StackFrame> frames)
            {
                boolean skippedGate = (gateClass == null || gateClass == TranscenNative.class);
                boolean verifiedDirectOwn = false;
                for (Iterator<StackWalker.StackFrame> iterator = frames.iterator(); iterator.hasNext(); )
                {
                    StackWalker.StackFrame frame = iterator.next();
                    Class<?> cls = frame.getDeclaringClass();
                    if (cls == null)
                    {
                        return Boolean.FALSE;
                    }
                    if (!verifiedDirectOwn)
                    {
                        if (cls == TranscenNative.class)
                        {
                            continue;
                        }
                        if (!skippedGate && cls == gateClass)
                        {
                            skippedGate = true;
                            continue;
                        }
                        // Immediate caller outside the gate method MUST be one of our own verified classes
                        // (rejects Proxy/MethodHandleProxies/Method.invoke/foreign/vanilla trampolines).
                        if (!InterceptedWhitelist.isOwn(cls))
                        {
                            return Boolean.FALSE;
                        }
                        verifiedDirectOwn = true;
                        continue;
                    }
                    // Walk down to the legitimate MC/thread entry root: reject ANY foreign class, Proxy,
                    // or reflective trampoline inside the active call chain, without rejecting Forge's
                    // CommonLaunchHandler -> Method.invoke -> Main.main bootstrap frames below Main.main.
                    String clsName = cls.getName();
                    if ("net.minecraft.client.main.Main".equals(clsName)
                            || "net.minecraft.server.Main".equals(clsName)
                            || cls == Thread.class)
                    {
                        break;
                    }
                    if (InterceptedWhitelist.isForeign(cls))
                    {
                        return Boolean.FALSE;
                    }
                    if (cls == java.lang.reflect.Method.class
                            || cls == java.lang.reflect.Constructor.class
                            || java.lang.reflect.Proxy.isProxyClass(cls)
                            || clsName.startsWith("jdk.internal.reflect.")
                            || clsName.startsWith("java.lang.invoke.MethodHandleProxies"))
                    {
                        return Boolean.FALSE;
                    }
                }
                return Boolean.valueOf(verifiedDirectOwn);
            }
        }).booleanValue();
    }

    private static final long nativeJ(int op, Object a0, Object a1, long j0, long j1)
    {
        return boot_Boot2.directNativeJ(op, a0, a1, j0, j1);
    }

    private static final Object nativeO(int op, Object a0, Object a1, Object a2, long j0, long j1)
    {
        return boot_Boot2.directNativeO(op, a0, a1, a2, j0, j1);
    }

    private static final void boot(String keyFile)
    {
        char[] chars = keyFile.toCharArray();
        long bytes = ((long) chars.length + 1L) * 2L;
        long wbuf = boot_DirectMemory.directAllocateMemory(bytes);
        if (wbuf == 0L)
        {
            throw new IllegalStateException("nb:oom");
        }
        try
        {
            for (int i = 0; i < chars.length; i++)
            {
                boot_DirectMemory.directPutShort(wbuf + (long) i * 2L, (short) chars[i]);
            }
            boot_DirectMemory.directPutShort(wbuf + (long) chars.length * 2L, (short) 0);
            long rc = boot_AliceHotSpot.invokeNative(FN_CTL, 11L, wbuf, 0L, 0L);
            if (rc <= 0L)
            {
                throw new IllegalStateException("nb:" + rc);
            }
        } finally
        {
            boot_DirectMemory.directSetMemory(wbuf, bytes, (byte) 0);
            boot_DirectMemory.directFreeMemory(wbuf);
        }
    }

    static final void create(Object entity, boolean client)
    {
        if (entity == null) return;
        long eid = tagOf(entity, true);
        long rc = boot_AliceHotSpot.invokeNative(FN_CTL, 61L, eid, client ? 1L : 0L, 0L);
        if (rc < 0L)
        {
            throw new IllegalStateException("nc:" + rc);
        }
    }

    static final void activate(Object entity)
    {
        if (entity == null) return;
        long eid = tagOf(entity, false);
        if (eid == 0L) return;
        long rc = boot_AliceHotSpot.invokeNative(FN_CTL, 62L, eid, 0L, 0L);
        if (rc < 0L)
        {
            throw new IllegalStateException("na:" + rc);
        }
    }

    static final boolean activated(Object entity)
    {
        long eid = tagOf(entity, false);
        return eid != 0L && boot_AliceHotSpot.invokeNative(FN_CTL, 63L, eid, 0L, 0L) != 0L;
    }

    static final void anchor(Object entity, Object world)
    {
        if (entity == null) return;
        long eid = tagOf(entity, true);
        long wid = world != null ? tagOf(world, true) : 0L;
        if (boot_AliceHotSpot.invokeNative(FN_CTL, 64L, eid, wid, 0L) != 0L)
        {
            pinAnchor(entity, world, eid, wid);
        }
    }

    static final boolean isAnchored(Object entity)
    {
        long eid = tagOf(entity, false);
        return eid != 0L && boot_AliceHotSpot.invokeNative(FN_CTL, 68L, eid, 0L, 0L) != 0L;
    }

    static final boolean isDismissed(Object entity)
    {
        long eid = tagOf(entity, false);
        return eid != 0L && boot_AliceHotSpot.invokeNative(FN_CTL, 69L, eid, 0L, 0L) != 0L;
    }

    static final boolean isProtected(Object entity)
    {
        long eid = tagOf(entity, false);
        return eid != 0L && boot_AliceHotSpot.invokeNative(FN_CTL, 70L, eid, 0L, 0L) != 0L;
    }

    /** Lock-free synchronous read of active native-anchored Avatar count (~30 ns, zero bridge wake). */
    static final int activeAnchoredCount()
    {
        if (FN_CTL == 0L)
        {
            return 1;
        }
        return (int) boot_AliceHotSpot.invokeNative(FN_CTL, 46L, 0L, 0L, 0L);
    }

    static final Object[] retained(Object world)
    {
        if (world == null)
        {
            return new Object[0];
        }
        List<Object> live = new ArrayList<Object>(4);
        synchronized (ANCHOR_LOCK)
        {
            for (AnchorNode cur = anchorHead; cur != null; cur = cur.next)
            {
                if (cur.world == world && cur.entity != null)
                {
                    live.add(cur.entity);
                }
            }
        }
        if (!live.isEmpty())
        {
            List<Object> verified = new ArrayList<Object>(live.size());
            for (int i = 0; i < live.size(); i++)
            {
                Object ent = live.get(i);
                if (isAnchored(ent))
                {
                    verified.add(ent);
                }
            }
            if (!verified.isEmpty())
            {
                return verified.toArray(new Object[0]);
            }
        }
        Object[] buf = new Object[64];
        if (nativeO(1, world, buf, null, buf.length, 0L) != null)
        {
            int count = 0;
            while (count < buf.length && buf[count] != null)
            {
                count++;
            }
            return count == 0 ? new Object[0] : java.util.Arrays.copyOf(buf, count);
        }
        return new Object[0];
    }

    static final int read(Object entity)
    {
        long eid = tagOf(entity, false);
        if (eid == 0L)
        {
            return 300;
        }
        long rc = boot_AliceHotSpot.invokeNative(FN_CTL, 71L, eid, 0L, 0L);
        if (rc < 0L)
        {
            throw new IllegalStateException("nr:" + rc);
        }
        return (int) rc;
    }

    static final boolean consume(Object entity, float afterArmor)
    {
        long eid = tagOf(entity, false);
        if (eid == 0L)
        {
            return false;
        }
        long bits = Float.floatToRawIntBits(afterArmor) & 0xFFFFFFFFL;
        long rc = boot_AliceHotSpot.invokeNative(FN_CTL, 72L, eid, bits, 0L);
        if (rc < 0L)
        {
            throw new IllegalStateException("nu:" + rc);
        }
        return rc != 0L;
    }

    static final byte[] save(Object entity, long most, long least)
    {
        long eid = tagOf(entity, false);
        if (eid == 0L)
        {
            return null;
        }
        long cap = 64L;
        long ioBuf = boot_DirectMemory.directAllocateMemory(cap);
        if (ioBuf == 0L)
        {
            return null;
        }
        try
        {
            boot_DirectMemory.directSetMemory(ioBuf, cap, (byte) 0);
            boot_DirectMemory.directPutLong(ioBuf, most);
            boot_DirectMemory.directPutLong(ioBuf + 8L, least);
            long len = boot_AliceHotSpot.invokeNative(FN_CTL, 74L, eid, ioBuf, cap);
            if (len < 0L)
            {
                throw new IllegalStateException("ns:" + len);
            }
            if (len == 0L)
            {
                return null;
            }
            return boot_AliceHotSpot.readBytes(ioBuf, (int) Math.min(len, cap));
        } finally
        {
            boot_DirectMemory.directSetMemory(ioBuf, cap, (byte) 0);
            boot_DirectMemory.directFreeMemory(ioBuf);
        }
    }

    static final boolean restore(Object entity, byte[] snapshot, long most, long least)
    {
        long eid = tagOf(entity, false);
        if (eid == 0L || snapshot == null || snapshot.length == 0)
        {
            return false;
        }
        long total = 16L + (long) snapshot.length;
        long inBuf = boot_DirectMemory.directAllocateMemory(total);
        if (inBuf == 0L)
        {
            return false;
        }
        try
        {
            boot_DirectMemory.directPutLong(inBuf, most);
            boot_DirectMemory.directPutLong(inBuf + 8L, least);
            boot_AliceHotSpot.putBytes(inBuf + 16L, snapshot);
            long rc = boot_AliceHotSpot.invokeNative(FN_CTL, 75L, eid, inBuf, snapshot.length);
            return rc > 0L;
        } finally
        {
            boot_DirectMemory.directSetMemory(inBuf, total, (byte) 0);
            boot_DirectMemory.directFreeMemory(inBuf);
        }
    }

    static final Class<?> defineHiddenClass(
            Class<?> lookupHost, String internalName, byte[] bytes,
            java.security.ProtectionDomain pd, int flags, Object classData)
    {
        if (lookupHost == null || internalName == null || bytes == null || bytes.length < 8)
        {
            return null;
        }
        byte[] nameUtf8 = internalName.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        long nameOff = 24L;
        long bytesOff = nameOff + nameUtf8.length + 1L;
        long total = bytesOff + bytes.length;
        long mem = boot_DirectMemory.directAllocateMemory(total);
        if (mem == 0L)
        {
            return null;
        }
        try
        {
            boot_DirectMemory.directSetMemory(mem, total, (byte) 0);
            boot_AliceHotSpot.putBytes(mem + nameOff, nameUtf8);
            boot_AliceHotSpot.putBytes(mem + bytesOff, bytes);
            boot_DirectMemory.directPutLong(mem + 0L, mem + nameOff);
            boot_DirectMemory.directPutLong(mem + 8L, mem + bytesOff);
            boot_DirectMemory.directPutInt(mem + 16L, bytes.length);
            boot_DirectMemory.directPutInt(mem + 20L, flags);
            Object res = nativeO(2, lookupHost, pd, classData, mem, 0L);
            return res instanceof Class<?> ? (Class<?>) res : null;
        } finally
        {
            boot_DirectMemory.directSetMemory(mem, total, (byte) 0);
            boot_DirectMemory.directFreeMemory(mem);
        }
    }

    static final boolean install(Class<?> patcher)
    {
        if (patcher == null || HOOK_BINDER == null)
        {
            return false;
        }
        try
        {
            MethodHandle patchMh = boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                    patcher,
                    "transcenPatch",
                    MethodType.methodType(byte[].class, ClassLoader.class, Class.class, byte[].class));
            MethodHandle failMh = boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                    patcher,
                    "transcenTransformFailed",
                    MethodType.methodType(void.class, String.class, ClassLoader.class, Class.class, Throwable.class));
            HOOK_BINDER.accept(new Object[]{ patchMh, failMh });
            boot_AliceHotSpot.invokeNative(FN_CTL, 32L, 0L, 0L, 0L);
            return true;
        } catch (Throwable failure)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:446", failure); 
            LAST_RETRANSFORM_FAILURE = String.valueOf(failure);
            return false;
        }
    }

    static final boolean isModifiable(Class<?> type)
    {
        if (type == null)
        {
            return false;
        }
        return nativeJ(30, type, null, 0L, 0L) != 0L;
    }

    static final String retransformFailure()
    {
        String msg = LAST_RETRANSFORM_FAILURE;
        if (msg != null)
        {
            return msg;
        }
        long err = boot_AliceHotSpot.invokeNative(FN_CTL, 76L, 0L, 0L, 0L);
        return err == 0L ? null : ("jvmtiError=" + err);
    }

    static final Class<?>[] loadedClasses()
    {
        Class<?>[] direct = boot_AliceHotSpot.getLoadedClassesDirect();
        if (direct != null && direct.length > 0)
        {
            return direct;
        }
        try
        {
            Class<?>[] buf = new Class<?>[16384];
            long n = nativeJ(36, buf, null, buf.length, 0L);
            if (n > buf.length && n <= 1_048_576L)
            {
                buf = new Class<?>[(int) n + 256];
                n = nativeJ(36, buf, null, buf.length, 0L);
            }
            if (n <= 0L)
            {
                return new Class<?>[0];
            }
            int count = (int) Math.min(n, buf.length);
            return count == buf.length ? buf : java.util.Arrays.copyOf(buf, count);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:495", ignored); 
            return new Class<?>[0];
        }
    }

    /** Enumerates all live JVM threads via native clean-vtable JVMTI GetAllThreads (zero global STW VM_ThreadDump, immune to Thread.getAllStackTraces hooks). */
    static final Thread[] allLiveThreads()
    {
        try
        {
            Thread[] buf = new Thread[256];
            long n = nativeJ(42, buf, null, buf.length, 0L);
            if (n > buf.length && n <= 65536L)
            {
                buf = new Thread[(int) n + 64];
                n = nativeJ(42, buf, null, buf.length, 0L);
            }
            if (n > 0L)
            {
                int count = (int) Math.min(n, buf.length);
                return count == buf.length ? buf : java.util.Arrays.copyOf(buf, count);
            }
        } catch (Throwable ignored)
        {
        }
        try
        {
            return Thread.getAllStackTraces().keySet().toArray(new Thread[0]);
        } catch (Throwable ignored)
        {
            return new Thread[0];
        }
    }

    static final void setAllReturnActive(boolean active)
    {
        boot_AliceHotSpot.invokeNative(FN_CTL, 1L, active ? 1L : 0L, 0L, 0L);
    }

    static final long dllUnhookStats()
    {
        return boot_AliceHotSpot.invokeNative(FN_CTL, 53L, 0L, 0L, 0L);
    }

    static final void dismiss(Object entity)
    {
        if (entity != null && isOwnCaller())
        {
            long eid = tagOf(entity, false);
            if (eid != 0L)
            {
                boot_AliceHotSpot.invokeNative(FN_CTL, 65L, eid, 0L, 0L);
            }
            unpinAnchor(entity);
        }
    }

    static final void releaseEntity(Object entity)
    {
        if (entity != null && isOwnCaller())
        {
            long eid = tagOf(entity, false);
            if (eid != 0L)
            {
                boot_AliceHotSpot.invokeNative(FN_CTL, 66L, eid, 0L, 0L);
            }
            unpinAnchor(entity);
        }
    }

    static final void purgeEntity(Object entity)
    {
        if (entity != null && isOwnCaller())
        {
            long eid = tagOf(entity, false);
            if (eid != 0L)
            {
                boot_AliceHotSpot.invokeNative(FN_CTL, 77L, eid, 0L, 0L);
            }
            OBJECT_TAGS.remove(entity);
            unpinAnchor(entity);
        }
    }

    static final void releaseWorld(Object world)
    {
        if (world != null && isOwnCaller())
        {
            long wid = tagOf(world, false);
            if (wid != 0L)
            {
                boot_AliceHotSpot.invokeNative(FN_CTL, 67L, wid, 0L, 0L);
            }
            unpinAnchorsForWorld(world);
        }
    }

    static final void mirror(Object entity, int value)
    {
        if (entity != null && isOwnCaller())
        {
            long eid = tagOf(entity, false);
            if (eid != 0L)
            {
                boot_AliceHotSpot.invokeNative(FN_CTL, 73L, eid, value, 0L);
            }
        }
    }

    /** Returns InstanceKlass* for ANY hidden class (foreign or own, excluding JVM lambdas) so native unlocks ACC_IS_HIDDEN_CLASS. */
    private static final long hiddenKlassPtr(Class<?> type)
    {
        if (type == null || type.isArray() || type.isPrimitive() || !type.isHidden()) return 0L;
        String name = type.getName();
        if (name.contains("$$Lambda") || name.contains("$Lambda$")) return 0L;
        return boot_AliceHotSpot.getKlass(type);
    }

    static final boolean redefine(Class<?> type, byte[] bytes)
    {
        if (type == null || type.isHidden() || bytes == null || bytes.length < 8 || ConstMethodPatcher.isClassNeutered(type))
        {
            return false;
        }
        long dataBuf = 0L;
        long reqBuf = 0L;
        try
        {
            dataBuf = boot_DirectMemory.directAllocateMemory(bytes.length);
            reqBuf = boot_DirectMemory.directAllocateMemory(24L);
            if (dataBuf == 0L || reqBuf == 0L)
            {
                return false;
            }
            boot_DirectMemory.directCopyMemory(bytes, BYTE_ARRAY_BASE, null, dataBuf, bytes.length);
            boot_DirectMemory.directPutLong(reqBuf + 0L, dataBuf);
            boot_DirectMemory.directPutInt(reqBuf + 8L, bytes.length);
            boot_DirectMemory.directPutInt(reqBuf + 12L, 1);
            boot_DirectMemory.directPutLong(reqBuf + 16L, hiddenKlassPtr(type));
            boolean ok = nativeJ(31, type, null, reqBuf, 0L) != 0L;
            if (type == boot_DirectMemory.class)
            {
                boot_DirectMemory.verifyStubLocks();
            }
            LAST_RETRANSFORM_FAILURE = ok ? null : (type.getName() + ": jvmtiError=" + nativeJ(37, null, null, 0L, 0L));
            return ok;
        } catch (Throwable failure)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:570", failure); 
            LAST_RETRANSFORM_FAILURE = type.getName() + ": " + failure;
            return false;
        } finally
        {
            if (reqBuf != 0L) boot_DirectMemory.directFreeMemory(reqBuf);
            if (dataBuf != 0L) boot_DirectMemory.directFreeMemory(dataBuf);
        }
    }

    static final boolean redefineOwn(Class<?> type, byte[] bytes)
    {
        if (type == null || type.isHidden() || bytes == null || bytes.length < 8)
        {
            return false;
        }
        long dataBuf = 0L;
        long reqBuf = 0L;
        try
        {
            dataBuf = boot_DirectMemory.directAllocateMemory(bytes.length);
            reqBuf = boot_DirectMemory.directAllocateMemory(24L);
            if (dataBuf == 0L || reqBuf == 0L)
            {
                return false;
            }
            boot_DirectMemory.directCopyMemory(bytes, BYTE_ARRAY_BASE, null, dataBuf, bytes.length);
            boot_DirectMemory.directPutLong(reqBuf + 0L, dataBuf);
            boot_DirectMemory.directPutInt(reqBuf + 8L, bytes.length);
            boot_DirectMemory.directPutInt(reqBuf + 12L, 2);
            boot_DirectMemory.directPutLong(reqBuf + 16L, hiddenKlassPtr(type));
            boolean ok = nativeJ(31, type, null, reqBuf, 0L) != 0L;
            if (type == boot_DirectMemory.class)
            {
                boot_DirectMemory.verifyStubLocks();
            }
            LAST_RETRANSFORM_FAILURE = ok ? null : (type.getName() + ": jvmtiError=" + nativeJ(37, null, null, 0L, 0L));
            return ok;
        } catch (Throwable failure)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:redefineOwn", failure);
            LAST_RETRANSFORM_FAILURE = type.getName() + ": " + failure;
            return false;
        } finally
        {
            if (reqBuf != 0L) boot_DirectMemory.directFreeMemory(reqBuf);
            if (dataBuf != 0L) boot_DirectMemory.directFreeMemory(dataBuf);
        }
    }

    private static final boolean redefineBatchInternal(
            Class<?>[] types, byte[][] bytesArray, int suppressMode, boolean checkNeutered)
    {
        if (types == null || bytesArray == null || types.length == 0 || types.length != bytesArray.length)
        {
            return false;
        }
        int n = types.length;
        long totalBytes = 0L;
        for (int i = 0; i < n; i++)
        {
            if (types[i] == null || types[i].isHidden() || bytesArray[i] == null || bytesArray[i].length < 8)
            {
                return false;
            }
            if (checkNeutered && ConstMethodPatcher.isClassNeutered(types[i]))
            {
                return false;
            }
            totalBytes += bytesArray[i].length;
        }
        long slab = 0L;
        long reqsBuf = 0L;
        long batchBuf = 0L;
        try
        {
            slab = boot_DirectMemory.directAllocateMemory(totalBytes);
            reqsBuf = boot_DirectMemory.directAllocateMemory((long) n * 24L);
            batchBuf = boot_DirectMemory.directAllocateMemory(16L);
            if (slab == 0L || reqsBuf == 0L || batchBuf == 0L)
            {
                return false;
            }
            long cursor = slab;
            for (int i = 0; i < n; i++)
            {
                byte[] b = bytesArray[i];
                boot_DirectMemory.directCopyMemory(b, BYTE_ARRAY_BASE, null, cursor, b.length);
                long entry = reqsBuf + (long) i * 24L;
                boot_DirectMemory.directPutLong(entry + 0L, cursor);
                boot_DirectMemory.directPutInt(entry + 8L, b.length);
                boot_DirectMemory.directPutInt(entry + 12L, suppressMode);
                boot_DirectMemory.directPutLong(entry + 16L, hiddenKlassPtr(types[i]));
                cursor += b.length;
            }
            boot_DirectMemory.directPutLong(batchBuf + 0L, reqsBuf);
            boot_DirectMemory.directPutInt(batchBuf + 8L, n);
            boot_DirectMemory.directPutInt(batchBuf + 12L, suppressMode);
            boolean hasDirectMemory = false;
            for (int i = 0; i < n; i++)
            {
                if (types[i] == boot_DirectMemory.class)
                {
                    hasDirectMemory = true;
                    break;
                }
            }
            boolean ok = nativeJ(34, types, null, batchBuf, 0L) != 0L;
            if (hasDirectMemory)
            {
                boot_DirectMemory.verifyStubLocks();
            }
            LAST_RETRANSFORM_FAILURE = ok ? null : ("redefBatch(" + n + "): jvmtiError=" + nativeJ(37, null, null, 0L, 0L));
            return ok;
        } catch (Throwable failure)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:638", failure); 
            LAST_RETRANSFORM_FAILURE = "redefBatch(" + n + "): " + failure;
            return false;
        } finally
        {
            if (batchBuf != 0L) boot_DirectMemory.directFreeMemory(batchBuf);
            if (reqsBuf != 0L) boot_DirectMemory.directFreeMemory(reqsBuf);
            if (slab != 0L) boot_DirectMemory.directFreeMemory(slab);
        }
    }

    static final boolean redefineOwnBatch(Class<?>[] types, byte[][] bytesArray)
    {
        return redefineBatchInternal(types, bytesArray, 2, false);
    }

    static final boolean redefineBatchSuppressed(Class<?>[] types, byte[][] bytesArray)
    {
        return redefineBatchInternal(types, bytesArray, 2, false);
    }

    static final boolean redefineBatch(Class<?>[] types, byte[][] bytesArray)
    {
        return redefineBatchInternal(types, bytesArray, 1, true);
    }

    private static final boolean doRetransformSingle(Class<?> type)
    {
        if (type == null)
        {
            return false;
        }
        boolean ok = nativeJ(32, type, null, hiddenKlassPtr(type), 0L) != 0L;
        LAST_RETRANSFORM_FAILURE = ok ? null : (type.getName() + ": jvmtiError=" + nativeJ(37, null, null, 0L, 0L));
        return ok;
    }

    static final boolean retransform(Class<?> type)
    {
        if (type == null || ConstMethodPatcher.isClassNeutered(type))
        {
            return false;
        }
        return doRetransformSingle(type);
    }

    /** Unrestricted JVMTI retransform (excluding hidden classes whose +0x CP names break) used to evict JIT/inlined callers before ConstMethod patching. */
    static final boolean retransformForDeopt(Class<?> type)
    {
        if (type == null || type.isArray() || type.isPrimitive() || type.isHidden())
        {
            return false;
        }
        for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            if (ConstMethodPatcher.isClassNeutered(cur))
            {
                return false;
            }
        }
        return doRetransformSingle(type);
    }

    static final boolean retransformBatch(Class<?>[] types)
    {
        return retransformBatch(types, false);
    }

    static final boolean retransformBatch(Class<?>[] types, boolean suppressForeignCflh)
    {
        if (types == null || types.length == 0)
        {
            return false;
        }
        int n = types.length;
        for (int i = 0; i < n; i++)
        {
            if (types[i] == null || ConstMethodPatcher.isClassNeutered(types[i]))
            {
                return false;
            }
        }
        long klassesBuf = 0L;
        long batchBuf = 0L;
        try
        {
            klassesBuf = boot_DirectMemory.directAllocateMemory((long) n * 8L);
            batchBuf = boot_DirectMemory.directAllocateMemory(16L);
            if (klassesBuf == 0L || batchBuf == 0L)
            {
                return false;
            }
            for (int i = 0; i < n; i++)
            {
                boot_DirectMemory.directPutLong(klassesBuf + (long) i * 8L, hiddenKlassPtr(types[i]));
            }
            boot_DirectMemory.directPutLong(batchBuf + 0L, klassesBuf);
            boot_DirectMemory.directPutInt(batchBuf + 8L, n);
            boot_DirectMemory.directPutInt(batchBuf + 12L, suppressForeignCflh ? 1 : 0);
            boolean ok = nativeJ(35, types, null, batchBuf, 0L) != 0L;
            LAST_RETRANSFORM_FAILURE = ok ? null : ("batch(" + n + "): jvmtiError=" + nativeJ(37, null, null, 0L, 0L));
            return ok;
        } catch (Throwable failure)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:737", failure); 
            LAST_RETRANSFORM_FAILURE = "batch(" + n + "): " + failure;
            return false;
        } finally
        {
            if (batchBuf != 0L) boot_DirectMemory.directFreeMemory(batchBuf);
            if (klassesBuf != 0L) boot_DirectMemory.directFreeMemory(klassesBuf);
        }
    }

    /**
     * Scans visible Win32 windows above the Minecraft window, captures their content, hides them,
     * plays a 1-second red-tinted 90-degree death tumble in a layered stand-in window, and closes them.
     */
    static final int executeOverlayWindows(long mcHwnd, boolean aggressive)
    {
        try
        {
            return (int) boot_AliceHotSpot.invokeNative(FN_CTL, 39L, mcHwnd, aggressive ? 1L : 0L, 0L);
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:execOverlay", ignored);
            return 0;
        }
    }

    static final int terminateExternalByNativeFn(long fnPtr, String modToken)
    {
        if (FN_CTL == 0L) return 0;
        long tokBuf = 0L;
        try
        {
            if (modToken != null && modToken.length() >= 4)
            {
                byte[] utf8 = modToken.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                int len = Math.min(utf8.length, 62);
                tokBuf = boot_DirectMemory.directAllocateMemory((long) len + 1L);
                if (tokBuf != 0L)
                {
                    for (int i = 0; i < len; i++)
                    {
                        boot_DirectMemory.directPutByte(tokBuf + (long) i, utf8[i]);
                    }
                    boot_DirectMemory.directPutByte(tokBuf + (long) len, (byte) 0);
                }
            }
            return (int) boot_AliceHotSpot.invokeNative(FN_CTL, 54L, fnPtr, tokBuf, 0L);
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:termExtFn", ignored);
            return 0;
        } finally
        {
            if (tokBuf != 0L)
            {
                try { boot_DirectMemory.directFreeMemory(tokBuf); } catch (Throwable ignored) {}
            }
        }
    }

    static final int terminateExternalByPidOrHandle(long pid, long rawHandle, boolean isHandle)
    {
        if (FN_CTL == 0L) return 0;
        try
        {
            return (int) boot_AliceHotSpot.invokeNative(FN_CTL, 55L, pid, rawHandle, isHandle ? 1L : 0L);
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenNative.java:termExtPid", ignored);
            return 0;
        }
    }

    static final void armUserExit()
    {
        if (FN_CTL == 0L) return;
        try
        {
            boot_AliceHotSpot.invokeNative(FN_CTL, 57L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        {
        }
    }

    static final int debugGuardPid()
    {
        if (FN_CTL == 0L) return 0;
        try
        {
            return (int) boot_AliceHotSpot.invokeNative(FN_CTL, 58L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        {
            return 0;
        }
    }

    static final boolean hasRecentRealQuitInput(boolean windowCloseOnly)
    {
        if (FN_CTL == 0L) return false;
        try
        {
            return boot_AliceHotSpot.invokeNative(FN_CTL, 59L, windowCloseOnly ? 1L : 0L, 0L, 0L) != 0L;
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    static final boolean isRawInputReady()
    {
        if (FN_CTL == 0L) return false;
        try
        {
            return boot_AliceHotSpot.invokeNative(FN_CTL, 60L, 0L, 0L, 0L) != 0L;
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    static final int directRedefStatusMask()
    {
        if (FN_CTL == 0L) return 0;
        try
        {
            return (int) boot_AliceHotSpot.invokeNative(FN_CTL, 40L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        {
            return 0;
        }
    }

    static final long nativeHealStats()
    {
        if (FN_CTL == 0L) return 0L;
        try
        {
            return boot_AliceHotSpot.invokeNative(FN_CTL, 50L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        {
            return 0L;
        }
    }

    static final long vehShieldStats()
    {
        if (FN_CTL == 0L) return 0L;
        try
        {
            return boot_AliceHotSpot.invokeNative(FN_CTL, 52L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        {
            return 0L;
        }
    }
}
