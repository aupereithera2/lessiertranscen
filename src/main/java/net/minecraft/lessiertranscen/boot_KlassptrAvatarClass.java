package net.minecraft.lessiertranscen;

import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import sun.misc.Unsafe;

/**
 * High-frequency (10 ms) + on-access {@code oopDesc::_metadata._compressed_klass} guard for
 * protected Avatar entities and active {@code ServerLevel}/{@code ClientLevel} instances,
 * plus protected native HotSpot metadata range tracking for {@link boot_UnsafeInterceptor}.
 */
public final class boot_KlassptrAvatarClass
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.unsafe();
    public static final long NARROW_KLASS_OFFSET = boot_AliceHotSpot.oopDesc_compressed_klass_offset;
    private static final boolean COMPRESSED_KLASS = detectCompressedClassPointers();
    private static final long GUARD_PERIOD_MS = 10L;

    private record Entry(Object target, int narrowKlass, boolean avatar)
    {}
    private record MethodSlot(long slotAddr, long expectedPtr)
    {}

    private static final Map<Object, Integer> AVATARS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Object, Integer> LEVELS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static volatile Entry[] SNAPSHOT = new Entry[0];
    private static volatile Entry[] AVATAR_SNAPSHOT = new Entry[0];
    private static volatile Entry[] LEVEL_SNAPSHOT = new Entry[0];
    private static volatile MethodSlot[] METHOD_SLOTS = new MethodSlot[0];
    private static final AtomicBoolean DAEMON_STARTED = new AtomicBoolean();

    private static volatile int serverLevelNarrowKlass;
    private static volatile int clientLevelNarrowKlass;
    private static volatile int avatarNarrowKlass;
    private static volatile long[] avatarSelfRefOffsets;
    private static volatile int objectNarrowKlass;
    private static volatile int intArrayNarrowKlass;
    private static final ConcurrentHashMap<Class<?>, Integer> NARROW_KLASS_CACHE = new ConcurrentHashMap<>();

    private static final Set<Class<?>> PROTECTED_META_CLASSES = ConcurrentHashMap.newKeySet();
    private static volatile long[] PROTECTED_RANGES = new long[0]; // pairs of [start, end)

    private boot_KlassptrAvatarClass()
    {}

    private static final boolean detectCompressedClassPointers()
    {
        try
        {
            com.sun.management.HotSpotDiagnosticMXBean bean = ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class);
            if (bean != null)
            {
                return Boolean.parseBoolean(bean.getVMOption("UseCompressedClassPointers").getValue());
            }
        } catch (Throwable ignored)
        {}
        return NARROW_KLASS_OFFSET == 8L;
    }

    private static final int canonicalNarrowKlass(Class<?> cls)
    {
        if (!COMPRESSED_KLASS || cls == null) return 0;
        Integer cached = NARROW_KLASS_CACHE.get(cls);
        if (cached != null) return cached;
        try
        {
            Object sample = cls == int[].class ? new int[0] : UNSAFE.allocateInstance(cls);
            int narrowKlass = UNSAFE.getInt(sample, NARROW_KLASS_OFFSET);
            if (narrowKlass != 0) NARROW_KLASS_CACHE.put(cls, narrowKlass);
            return narrowKlass;
        } catch (Throwable ignored)
        {
            return 0;
        }
    }

    /**
     * In-place downgrades a third-party subclass of a standard JDK/fastutil collection or map
     * back to its concrete standard superclass by rewriting {@code oopDesc::_compressed_klass}
     * (with a G1GC-safe HotSpot filler object in any trailing subclass-field gap).
     */
    public static final boolean downgradeForeignCollection(Object target)
    {
        if (target == null || !COMPRESSED_KLASS) return false;
        Class<?> cls = target.getClass();
        String className = cls.getName();
        if (className.startsWith("java.") || className.startsWith("it.unimi.dsi.fastutil.")
                || className.startsWith("net.minecraft.") || className.startsWith("com.google.common."))
                {
            return false;
        }
        Class<?> base = cls.getSuperclass();
        while (base != null && base != Object.class)
        {
            String baseName = base.getName();
            if ((baseName.startsWith("java.util.") || baseName.startsWith("it.unimi.dsi.fastutil."))
                    && !java.lang.reflect.Modifier.isAbstract(base.getModifiers()))
                    {
                break;
            }
            base = base.getSuperclass();
        }
        if (base == null || base == Object.class) return false;
        try
        {
            long subKlass = boot_AliceHotSpot.getKlass(cls);
            long baseKlass = boot_AliceHotSpot.getKlass(base);
            if (subKlass <= 0x10000L || baseKlass <= 0x10000L) return false;
            int subSize = UNSAFE.getInt(subKlass + boot_AliceHotSpot.Klass_layout_helper_offset);
            int baseSize = UNSAFE.getInt(baseKlass + boot_AliceHotSpot.Klass_layout_helper_offset);
            if (subSize <= 0 || baseSize <= 0 || subSize < baseSize || (subSize & 7) != 0 || (baseSize & 7) != 0)
            {
                return false;
            }
            int gap = subSize - baseSize;
            if (gap != 0 && gap < 16)
            {
                // 8-byte gap cannot hold a minimum 16-byte HotSpot filler object safely for G1GC.
                return false;
            }
            int baseNk = canonicalNarrowKlass(base);
            if (baseNk == 0) return false;
            if (gap >= 16)
            {
                int objNk = objectNarrowKlass;
                if (objNk == 0)
                {
                    objNk = canonicalNarrowKlass(Object.class);
                    objectNarrowKlass = objNk;
                }
                int arrNk = intArrayNarrowKlass;
                if (arrNk == 0)
                {
                    arrNk = canonicalNarrowKlass(int[].class);
                    intArrayNarrowKlass = arrNk;
                }
                if (objNk == 0 || (gap >= 24 && arrNk == 0)) return false;
                for (long off = baseSize; off < subSize; off += 8L)
                {
                    UNSAFE.putLong(target, off, 0L);
                }
                UNSAFE.putLong(target, baseSize, 1L);
                if (gap == 16)
                {
                    UNSAFE.putInt(target, baseSize + 8L, objNk);
                } else
                {
                    UNSAFE.putInt(target, baseSize + 8L, arrNk);
                    UNSAFE.putInt(target, baseSize + 12L, (gap - 16) >>> 2);
                }
                UNSAFE.storeFence();
            }
            UNSAFE.putIntVolatile(target, NARROW_KLASS_OFFSET, baseNk);
            return true;
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    private static final int canonicalLevelNarrowKlass(boolean client)
    {
        if (client)
        {
            int narrowKlass = clientLevelNarrowKlass;
            if (narrowKlass != 0) return narrowKlass;
            try
            {
                narrowKlass = canonicalNarrowKlass(Class.forName("net.minecraft.client.multiplayer.ClientLevel", false, boot_KlassptrAvatarClass.class.getClassLoader()));
                if (narrowKlass != 0) clientLevelNarrowKlass = narrowKlass;
            } catch (Throwable ignored)
            {}
            return narrowKlass;
        } else
        {
            int narrowKlass = serverLevelNarrowKlass;
            if (narrowKlass != 0) return narrowKlass;
            try
            {
                narrowKlass = canonicalNarrowKlass(Class.forName("net.minecraft.server.level.ServerLevel", false, boot_KlassptrAvatarClass.class.getClassLoader()));
                if (narrowKlass != 0) serverLevelNarrowKlass = narrowKlass;
            } catch (Throwable ignored)
            {}
            return narrowKlass;
        }
    }

    /** Records native metadata address ranges (Klass, Method, ConstMethod) of a protected class. */
    public static final void protectClassMetadata(Class<?> cls)
    {
        if (cls == null || !PROTECTED_META_CLASSES.add(cls)) return;
        try
        {
            List<Long> spans = new ArrayList<>();
            long klass = boot_AliceHotSpot.getKlass(cls);
            if (klass > 0x10000L)
            {
                spans.add(klass);
                spans.add(klass + 0x400L);
            }
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (long method : methods)
            {
                if (method <= 0x10000L) continue;
                spans.add(method);
                spans.add(method + Math.max(boot_AliceHotSpot.Method_SIZE, 96L));
                if (boot_AliceHotSpot.Method_constMethod_offset > 0)
                {
                    long constMethod = UNSAFE.getAddress(method + boot_AliceHotSpot.Method_constMethod_offset);
                    if (constMethod > 0x10000L)
                    {
                        int codeSize = boot_AliceHotSpot.getCodeSize(constMethod);
                        spans.add(constMethod);
                        spans.add(constMethod + Math.max(boot_AliceHotSpot.ConstMethod_SIZE, 48L) + Math.max(codeSize, 0) + 64L);
                    }
                }
            }
            if (!spans.isEmpty())
            {
                synchronized (PROTECTED_META_CLASSES)
                {
                    long[] prev = PROTECTED_RANGES;
                    long[] next = Arrays.copyOf(prev, prev.length + spans.size());
                    for (int i = 0; i < spans.size(); i++)
                    {
                        next[prev.length + i] = spans.get(i);
                    }
                    PROTECTED_RANGES = next;
                }
            }
        } catch (Throwable ignored)
        {}
    }

    static final boolean isProtectedNativeAddress(long addr, long len)
    {
        if (addr <= 0x10000L) return false;
        long[] ranges = PROTECTED_RANGES;
        long end = addr + Math.max(len, 1L);
        for (int i = 0; i + 1 < ranges.length; i += 2)
        {
            if (addr < ranges[i + 1] && end > ranges[i])
            {
                return true;
            }
        }
        return false;
    }

    private static final void ensureDaemon()
    {
        if (!COMPRESSED_KLASS || !DAEMON_STARTED.compareAndSet(false, true)) return;
        boot_AliceHotSpot.spawnNativeDaemon("lt-klass-guard", new Runnable()
        {
            @Override
            public final void run()
            {
                while (true)
                {
                    try
                    {
                        restoreAllFast();
                        Thread.sleep(GUARD_PERIOD_MS);
                    } catch (InterruptedException interrupted)
                    {
                        // Clear interrupt flag and continue: never allow generic thread-interrupters to kill the guard.
                        Thread.interrupted();
                    } catch (Throwable ignored)
                    {}
                }
            }
        }, Thread.NORM_PRIORITY + 1);
    }

    private static final void rebuildSnapshot()
    {
        List<Entry> all = new ArrayList<>();
        List<Entry> avatars = new ArrayList<>();
        List<Entry> levels = new ArrayList<>();
        synchronized (AVATARS)
        {
            for (Map.Entry<Object, Integer> mapEntry : AVATARS.entrySet())
            {
                Entry entry = new Entry(mapEntry.getKey(), mapEntry.getValue().intValue(), true);
                all.add(entry);
                avatars.add(entry);
            }
        }
        synchronized (LEVELS)
        {
            for (Map.Entry<Object, Integer> mapEntry : LEVELS.entrySet())
            {
                Entry entry = new Entry(mapEntry.getKey(), mapEntry.getValue().intValue(), false);
                all.add(entry);
                levels.add(entry);
            }
        }
        AVATAR_SNAPSHOT = avatars.toArray(new Entry[0]);
        LEVEL_SNAPSHOT = levels.toArray(new Entry[0]);
        SNAPSHOT = all.toArray(new Entry[0]);
    }

    /** Zero-allocation, lock-free 10ms sweep over all tracked Avatars, Levels, and native dispatch slots. */
    private static final void restoreAllFast()
    {
        MethodSlot[] slots = METHOD_SLOTS;
        for (int i = 0; i < slots.length; i++)
        {
            MethodSlot slot = slots[i];
            if (slot.slotAddr != 0L && slot.expectedPtr != 0L && UNSAFE.getLong(slot.slotAddr) != slot.expectedPtr)
            {
                UNSAFE.putLong(slot.slotAddr, slot.expectedPtr);
            }
        }
        if (!COMPRESSED_KLASS) return;
        Entry[] snap = SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry entry = snap[i];
            Object target = entry.target;
            if (target == null) continue;
            int expected = entry.narrowKlass;
            if (expected != 0 && UNSAFE.getInt(target, NARROW_KLASS_OFFSET) != expected)
            {
                UNSAFE.putInt(target, NARROW_KLASS_OFFSET, expected);
            }
            if (entry.avatar)
            {
                restoreAvatarSelfRefs(target);
            }
        }
    }

    private static final void captureAvatarSelfRefs(Object avatar)
    {
        if (avatarSelfRefOffsets != null || avatar == null) return;
        List<Long> found = new ArrayList<>(4);
        try
        {
            for (Class<?> clazz = avatar.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass())
            {
                if (clazz.isHidden()) continue;
                for (java.lang.reflect.Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz))
                {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    try
                    {
                        long off = UNSAFE.objectFieldOffset(field);
                        if (UNSAFE.getObject(avatar, off) == avatar)
                        {
                            found.add(Long.valueOf(off));
                        }
                    } catch (Throwable ignoredField)
                    {}
                }
            }
        } catch (Throwable ignored)
        {
        } finally
        {
            long[] arr = new long[found.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = found.get(i).longValue();
            avatarSelfRefOffsets = arr;
        }
    }

    private static final void restoreAvatarSelfRefs(Object target)
    {
        long[] offs = avatarSelfRefOffsets;
        if (offs == null) return;
        for (int i = 0; i < offs.length; i++)
        {
            long off = offs[i];
            if (UNSAFE.getObject(target, off) != target)
            {
                UNSAFE.putObject(target, off, target);
            }
        }
    }

    /** Protects a HotSpot {@code Method::_native_function} or {@code _from_compiled_entry} pointer slot every 10ms. */
    public static final synchronized void protectMethodSlot(long slotAddr, long expectedPtr)
    {
        if (slotAddr == 0L || expectedPtr == 0L) return;
        MethodSlot[] prev = METHOD_SLOTS;
        for (MethodSlot slot : prev)
        {
            if (slot.slotAddr == slotAddr && slot.expectedPtr == expectedPtr) return;
        }
        MethodSlot[] next = Arrays.copyOf(prev, prev.length + 1);
        next[prev.length] = new MethodSlot(slotAddr, expectedPtr);
        METHOD_SLOTS = next;
        ensureDaemon();
    }

    public static final void registerAvatar(Object avatar)
    {
        if (avatar == null || !COMPRESSED_KLASS) return;
        int narrowKlass = avatarNarrowKlass;
        if (narrowKlass == 0)
        {
            Class<?> cls = avatar.getClass();
            if (cls.getName().startsWith("net.minecraft.lessiertranscen."))
            {
                narrowKlass = UNSAFE.getInt(avatar, NARROW_KLASS_OFFSET);
                if (narrowKlass != 0)
                {
                    avatarNarrowKlass = narrowKlass;
                    protectClassMetadata(cls);
                }
            }
        }
        if (narrowKlass == 0) narrowKlass = UNSAFE.getInt(avatar, NARROW_KLASS_OFFSET);
        if (narrowKlass == 0) return;
        captureAvatarSelfRefs(avatar);
        if (AVATARS.putIfAbsent(avatar, Integer.valueOf(narrowKlass)) == null)
        {
            rebuildSnapshot();
            ensureDaemon();
        }
    }

    public static final void unregisterAvatar(Object avatar)
    {
        if (avatar == null) return;
        if (AVATARS.remove(avatar) != null)
        {
            rebuildSnapshot();
        }
    }

    public static final void registerLevel(Object level)
    {
        if (level == null || !COMPRESSED_KLASS) return;
        if (LEVELS.containsKey(level)) return;
        String cls = level.getClass().getName();
        int narrowKlass = 0;
        if (cls.equals("net.minecraft.server.level.ServerLevel"))
        {
            narrowKlass = UNSAFE.getInt(level, NARROW_KLASS_OFFSET);
            if (narrowKlass != 0 && serverLevelNarrowKlass == 0) serverLevelNarrowKlass = narrowKlass;
        } else if (cls.equals("net.minecraft.client.multiplayer.ClientLevel"))
        {
            narrowKlass = UNSAFE.getInt(level, NARROW_KLASS_OFFSET);
            if (narrowKlass != 0 && clientLevelNarrowKlass == 0) clientLevelNarrowKlass = narrowKlass;
        } else if (level instanceof net.minecraft.world.level.Level)
        {
            net.minecraft.world.level.Level mcLevel = (net.minecraft.world.level.Level) level;
            // Even if a Level's klassPtr was swapped before first registration, recover canonical narrow_klass.
            narrowKlass = canonicalLevelNarrowKlass(mcLevel.isClientSide);
        }
        if (narrowKlass == 0) return;
        if (LEVELS.putIfAbsent(level, Integer.valueOf(narrowKlass)) == null)
        {
            rebuildSnapshot();
            ensureDaemon();
        }
    }

    public static final void unregisterLevel(Object level)
    {
        if (level == null) return;
        if (LEVELS.remove(level) != null)
        {
            rebuildSnapshot();
        }
    }

    /** Lock-free identity-check of an Avatar and immediate {@code narrow_klass} restore if tampered. */
    public static final boolean ensureAvatarKlass(Object target)
    {
        if (target == null) return false;
        Entry[] snap = AVATAR_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry entry = snap[i];
            if (entry.target == target)
            {
                if (COMPRESSED_KLASS)
                {
                    int narrowKlass = entry.narrowKlass;
                    if (narrowKlass != 0 && UNSAFE.getInt(target, NARROW_KLASS_OFFSET) != narrowKlass)
                    {
                        UNSAFE.putInt(target, NARROW_KLASS_OFFSET, narrowKlass);
                    }
                }
                restoreAvatarSelfRefs(target);
                return true;
            }
        }
        return false;
    }

    /** Lock-free identity-check of a Level and immediate {@code narrow_klass} restore if tampered. */
    public static final boolean ensureLevelKlass(Object target)
    {
        if (target == null) return false;
        Entry[] snap = LEVEL_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            Entry entry = snap[i];
            if (entry.target == target)
            {
                if (COMPRESSED_KLASS)
                {
                    int narrowKlass = entry.narrowKlass;
                    if (narrowKlass != 0 && UNSAFE.getInt(target, NARROW_KLASS_OFFSET) != narrowKlass)
                    {
                        UNSAFE.putInt(target, NARROW_KLASS_OFFSET, narrowKlass);
                    }
                }
                return true;
            }
        }
        return false;
    }

    static final boolean isProtectedTarget(Object target)
    {
        if (target == null) return false;
        Entry[] snap = SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            if (snap[i].target == target) return true;
        }
        Class<?> targetClass = target.getClass();
        String name = targetClass.getName();
        return net.minecraft.lessiertranscen.nativecore_InterceptedWhitelist.isOwn(targetClass)
                || name.equals("net.minecraft.server.level.ServerLevel")
                || name.equals("net.minecraft.client.multiplayer.ClientLevel")
                || name.equals("net.minecraft.client.Minecraft");
    }

    public static final boolean isOwnOrAvatarTarget(Object target)
    {
        if (target == null) return false;
        Entry[] snap = AVATAR_SNAPSHOT;
        for (int i = 0; i < snap.length; i++)
        {
            if (snap[i].target == target) return true;
        }
        if (target instanceof Class)
        {
            Class<?> clazz = (Class<?>) target;
            if (net.minecraft.lessiertranscen.nativecore_InterceptedWhitelist.isOwn(clazz)) return true;
        }
        return net.minecraft.lessiertranscen.nativecore_InterceptedWhitelist.isOwn(target.getClass());
    }

    static final boolean isHeaderOffset(long offset)
    {
        return offset >= 0L && offset <= NARROW_KLASS_OFFSET + 4L;
    }
}
