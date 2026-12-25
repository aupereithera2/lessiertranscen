package net.minecraftforge.lessiertranscen;

import jdk.internal.misc.Unsafe;

/**
 * Unsafe write-target validator inspired by mcst12345's AliceAPI boot_UnsafeInterceptor.
 * Preserves original field and method names (narrow_klass_offset, checkPutIntTarget, putInt, putIntVolatile).
 * Protects ALL fields of protected Avatars and own classes, header offsets of protected Levels,
 * and native HotSpot metadata address ranges of protected classes.
 */
public final class boot_UnsafeInterceptor
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static volatile Unsafe FALLBACK_UNSAFE;
    private static final long REF_WIDTH = resolveRefWidth();
    private static final long REF_ARRAY_BASE = resolveRefArrayBase();
    private static final long[] EMPTY_OFFSETS = new long[0];

    private static final ClassValue<long[]> INSTANCE_REF_OFFSETS = new ClassValue<>() {
        @Override
        protected long[] computeValue(Class<?> type) {
            if (type == null || type.isPrimitive() || type.isArray() || type.isInterface()) {
                return EMPTY_OFFSETS;
            }
            try {
                long[] tmp = new long[32];
                int count = 0;
                for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                    java.lang.reflect.Field[] fields = boot_AliceHotSpot.getDeclaredFieldsBypass(c);
                    if (fields == null) continue;
                    for (java.lang.reflect.Field f : fields) {
                        if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                        if (f.getType().isPrimitive()) continue;
                        long off = UNSAFE != null ? UNSAFE.objectFieldOffset(f) : boot_DirectMemory.directObjectFieldOffset(f);
                        if (off >= 12L) {
                            if (count == tmp.length) {
                                tmp = java.util.Arrays.copyOf(tmp, tmp.length * 2);
                            }
                            tmp[count++] = off;
                        }
                    }
                }
                if (count == 0) return EMPTY_OFFSETS;
                long[] res = java.util.Arrays.copyOf(tmp, count);
                java.util.Arrays.sort(res);
                return res;
            } catch (Throwable ignored) {
                return EMPTY_OFFSETS;
            }
        }
    };

    private static final ClassValue<long[]> STATIC_REF_OFFSETS = new ClassValue<>() {
        @Override
        protected long[] computeValue(Class<?> type) {
            if (type == null || type.isPrimitive() || type.isArray()) {
                return EMPTY_OFFSETS;
            }
            try {
                java.lang.reflect.Field[] fields = boot_AliceHotSpot.getDeclaredFieldsBypass(type);
                if (fields == null || fields.length == 0) return EMPTY_OFFSETS;
                long[] tmp = new long[16];
                int count = 0;
                for (java.lang.reflect.Field f : fields) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    if (f.getType().isPrimitive()) continue;
                    long off = UNSAFE != null ? UNSAFE.staticFieldOffset(f) : boot_DirectMemory.directObjectFieldOffset(f);
                    if (off >= 12L) {
                        if (count == tmp.length) {
                            tmp = java.util.Arrays.copyOf(tmp, tmp.length * 2);
                        }
                        tmp[count++] = off;
                    }
                }
                if (count == 0) return EMPTY_OFFSETS;
                long[] res = java.util.Arrays.copyOf(tmp, count);
                java.util.Arrays.sort(res);
                return res;
            } catch (Throwable ignored) {
                return EMPTY_OFFSETS;
            }
        }
    };

    private static final Unsafe resolveUnsafe(Object unsafe) {
        if (UNSAFE != null) return UNSAFE;
        if (unsafe instanceof Unsafe) return (Unsafe) unsafe;
        Unsafe cached = FALLBACK_UNSAFE;
        if (cached != null) return cached;
        if (unsafe != null) {
            try {
                java.lang.reflect.Field f = unsafe.getClass().getDeclaredField("theInternalUnsafe");
                Object inner = boot_DirectMemory.directGetFieldReference(unsafe, f);
                if (inner instanceof Unsafe) {
                    FALLBACK_UNSAFE = (Unsafe) inner;
                    return (Unsafe) inner;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static final long resolveRefWidth() {
        int scale = UNSAFE != null
                ? UNSAFE.arrayIndexScale(Object[].class)
                : boot_DirectMemory.directArrayIndexScale(Object[].class);
        return scale > 0 ? scale : 8L;
    }

    private static final long resolveRefArrayBase() {
        int base = UNSAFE != null
                ? UNSAFE.arrayBaseOffset(Object[].class)
                : boot_DirectMemory.directArrayBaseOffset(Object[].class);
        return base > 0 ? base : 16L;
    }
    public static final long narrow_klass_offset = boot_AliceHotSpot.oopDesc_compressed_klass_offset;

    private boot_UnsafeInterceptor()
    {}

    static final boolean checkPutIntTarget(Object o, long offset, int x) {
        if (!checkWriteTarget(o, offset, 4L)) {
            return false;
        }
        if (o != null && offset == narrow_klass_offset && x == 0) {
            return false;
        }
        return true;
    }

    static final boolean checkWriteTarget(Object o, long offset) {
        return checkWriteTarget(o, offset, 8L);
    }

    static final boolean checkWriteTarget(Object o, long offset, long bytes) {
        if (o == null) {
            return !boot_KlassptrAvatarClass.isProtectedNativeAddress(offset, bytes > 0L ? bytes : 8L);
        }
        if (TranscenHolderProtect.isProtectedStoreWrite(o, offset, bytes)) {
            AvatarDefense1.transcenDetail("BLOCK_STORAGE_UNSAFE", "owner=" + o.getClass().getName() + " offset=" + offset + " bytes=" + bytes);
            return false;
        }
        if (o.getClass().isArray() && TranscenHolderProtect.isProtectedArrayRangeWrite(o, offset, bytes)) {
            return false;
        }
        if (TranscenHolderProtect.isProtectedContainerInternalWrite(o)) {
            return false;
        }
        if (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                || TranscenHolderProtect.transcenProtected(o)) {
            boot_KlassptrAvatarClass.ensureAvatarKlass(o);
            return false;
        }
        if (boot_KlassptrAvatarClass.isHeaderOffset(offset)) {
            if (o instanceof Class<?>) {
                return false;
            }
            if (boot_KlassptrAvatarClass.isProtectedTarget(o)) {
                boot_KlassptrAvatarClass.ensureAvatarKlass(o);
                boot_KlassptrAvatarClass.ensureLevelKlass(o);
                return false;
            }
        }
        if (o instanceof Class<?> && offset == boot_AliceHotSpot.klass_offset) {
            Class<?> targetClass = (Class<?>) o;
            if (net.minecraftforge.lessiertranscen.InterceptedWhitelist.isOwn(targetClass)) {
                return false;
            }
        }
        if (o instanceof net.minecraft.world.entity.Entity) {
            net.minecraft.world.entity.Entity entity = (net.minecraft.world.entity.Entity) o;
            if (net.minecraftforge.lessiertranscen.EternalIceBlock.isFrozen(entity)) {
                return false;
            }
        }
        return true;
    }

    static final boolean checkNativeWrite(long address, long bytes)
    {
        return !boot_KlassptrAvatarClass.isProtectedNativeAddress(address, bytes);
    }

    public static final void putInt(Object o, long offset, int x)
    {
        if (!checkPutIntTarget(o, offset, x)) return;
        Unsafe u = resolveUnsafe(null);
        if (u != null) u.putInt(o, offset, x);
        else if (o == null) boot_DirectMemory.directPutInt(offset, x);
    }

    public static final void putIntVolatile(Object o, long offset, int x)
    {
        if (!checkPutIntTarget(o, offset, x)) return;
        Unsafe u = resolveUnsafe(null);
        if (u != null) u.putIntVolatile(o, offset, x);
        else if (o == null) { boot_DirectMemory.directPutInt(offset, x); boot_DirectMemory.directFullFence(); }
    }

    public static final void callPutBoolean(Object unsafe, Object o, long offset, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putBoolean(o, offset, x);
    }

    public static final void callPutBooleanVolatile(Object unsafe, Object o, long offset, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putBooleanVolatile(o, offset, x);
    }

    public static final void callPutByte(Object unsafe, Object o, long offset, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putByte(o, offset, x);
    }

    public static final void callPutByteVolatile(Object unsafe, Object o, long offset, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putByteVolatile(o, offset, x);
    }

    public static final void callPutShort(Object unsafe, Object o, long offset, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putShort(o, offset, x);
    }

    public static final void callPutShortVolatile(Object unsafe, Object o, long offset, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putShortVolatile(o, offset, x);
    }

    public static final void callPutChar(Object unsafe, Object o, long offset, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putChar(o, offset, x);
    }

    public static final void callPutCharVolatile(Object unsafe, Object o, long offset, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putCharVolatile(o, offset, x);
    }

    public static final void callPutInt(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putInt(o, offset, x);
    }

    public static final void callPutIntVolatile(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putIntVolatile(o, offset, x);
    }

    public static final void callPutOrderedInt(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putIntRelease(o, offset, x);
    }

    public static final void callPutLong(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putLong(o, offset, x);
    }

    public static final void callPutLongVolatile(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putLongVolatile(o, offset, x);
    }

    public static final void callPutOrderedLong(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putLongRelease(o, offset, x);
    }

    public static final void callPutFloat(Object unsafe, Object o, long offset, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putFloat(o, offset, x);
    }

    public static final void callPutFloatVolatile(Object unsafe, Object o, long offset, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putFloatVolatile(o, offset, x);
    }

    public static final void callPutDouble(Object unsafe, Object o, long offset, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putDouble(o, offset, x);
    }

    public static final void callPutDoubleVolatile(Object unsafe, Object o, long offset, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putDoubleVolatile(o, offset, x);
    }

    private static final Object filterReadResult(Object val) {
        return TranscenHolderProtect.isBlockedOwnReadValue(val) ? null : val;
    }

    private static final boolean isKnownReferenceSlot(Object o, long offset) {
        if (o == null || offset < 12L) {
            return false;
        }
        if (o instanceof Object[]) {
            if (offset < REF_ARRAY_BASE) return false;
            long rel = offset - REF_ARRAY_BASE;
            if ((rel % REF_WIDTH) != 0L) return false;
            long idx = rel / REF_WIDTH;
            return idx >= 0L && idx < ((Object[]) o).length;
        }
        Class<?> cls = o.getClass();
        if (cls.isArray()) {
            return false;
        }
        if (o instanceof Class<?>) {
            long[] staticOffs = STATIC_REF_OFFSETS.get((Class<?>) o);
            if (staticOffs.length > 0 && java.util.Arrays.binarySearch(staticOffs, offset) >= 0) {
                return true;
            }
            long[] clsInstOffs = INSTANCE_REF_OFFSETS.get(Class.class);
            return clsInstOffs.length > 0 && java.util.Arrays.binarySearch(clsInstOffs, offset) >= 0;
        }
        long[] instOffs = INSTANCE_REF_OFFSETS.get(cls);
        return instOffs.length > 0 && java.util.Arrays.binarySearch(instOffs, offset) >= 0;
    }

    private static final long readRawRefBits(Unsafe u, Object o, long offset, boolean isVolatile) {
        if (REF_WIDTH == 4L) {
            int bits;
            if (u != null) {
                bits = isVolatile ? u.getIntVolatile(o, offset) : u.getInt(o, offset);
            } else if (o == null) {
                bits = boot_DirectMemory.directGetInt(offset);
            } else {
                bits = isVolatile ? boot_DirectMemory.directGetObjIntVolatile(o, offset) : boot_DirectMemory.directGetObjInt(o, offset);
            }
            return Integer.toUnsignedLong(bits);
        }
        if (u != null) {
            return isVolatile ? u.getLongVolatile(o, offset) : u.getLong(o, offset);
        }
        if (o == null) {
            return boot_DirectMemory.directGetLong(offset);
        }
        return isVolatile ? boot_DirectMemory.directGetObjLongVolatile(o, offset) : boot_DirectMemory.directGetObjLong(o, offset);
    }

    private static final Object readRefDirect(Unsafe u, Object o, long offset, boolean isVolatile) {
        if (u != null) {
            return isVolatile ? u.getReferenceVolatile(o, offset) : u.getReference(o, offset);
        }
        return isVolatile ? boot_DirectMemory.directGetReferenceVolatile(o, offset) : boot_DirectMemory.directGetReference(o, offset);
    }

    private static final long decodeRawOop(long raw) {
        if (raw == 0L) return 0L;
        if (REF_WIDTH == 4L) {
            return boot_AliceHotSpot.CompressedOops_base + (raw << boot_AliceHotSpot.CompressedOops_shift);
        }
        return raw;
    }

    private static final Object materializeVerifiedOop(Unsafe u, long raw) {
        Object[] box = new Object[1];
        if (REF_WIDTH == 4L) {
            if (u != null) u.putInt(box, REF_ARRAY_BASE, (int) raw);
            else boot_DirectMemory.directPutObjInt(box, REF_ARRAY_BASE, (int) raw);
        } else {
            if (u != null) u.putLong(box, REF_ARRAY_BASE, raw);
            else boot_DirectMemory.directPutObjLong(box, REF_ARRAY_BASE, raw);
        }
        Object val = box[0];
        box[0] = null;
        return val;
    }

    /**
     * Reads a reference slot safely without crashing when foreign callers invoke
     * {@code Unsafe.getObject} on raw primitive slots or native addresses, while ensuring
     * EVERY genuine Java heap object is filtered by {@link #filterReadResult(Object)}.
     */
    private static final Object readReferenceSafe(Unsafe u, Object o, long offset, boolean isVolatile) {
        if (isKnownReferenceSlot(o, offset)) {
            return filterReadResult(readRefDirect(u, o, offset, isVolatile));
        }
        if (o == null && !boot_AliceHotSpot.isReadableCommittedAddress(offset, (int) REF_WIDTH)) {
            return readRefDirect(u, null, offset, isVolatile);
        }
        long lastValidRaw = 0L;
        Object lastVal = null;
        for (int attempt = 0; attempt < 8; attempt++) {
            long raw1 = readRawRefBits(u, o, offset, isVolatile);
            if (raw1 == 0L) {
                return null;
            }
            boolean valid1 = boot_AliceHotSpot.isCommittedJavaOop(decodeRawOop(raw1));
            if (valid1) {
                lastValidRaw = raw1;
            }
            Object val = readRefDirect(u, o, offset, isVolatile);
            lastVal = val;
            long raw2 = readRawRefBits(u, o, offset, isVolatile);
            if (raw2 == raw1) {
                return valid1 ? filterReadResult(val) : val;
            }
        }
        if (lastValidRaw != 0L && boot_AliceHotSpot.isCommittedJavaOop(decodeRawOop(lastValidRaw))) {
            return filterReadResult(materializeVerifiedOop(u, lastValidRaw));
        }
        return lastVal;
    }

    public static final Object callGetObject(Object unsafe, Object o, long offset) {
        if (o != null && (offset < 12L || TranscenHolderProtect.isBlockedOwnReadTarget(o))) return null;
        Unsafe u = resolveUnsafe(unsafe);
        return readReferenceSafe(u, o, offset, false);
    }

    public static final Object callGetObjectVolatile(Object unsafe, Object o, long offset) {
        if (o != null && (offset < 12L || TranscenHolderProtect.isBlockedOwnReadTarget(o))) return null;
        Unsafe u = resolveUnsafe(unsafe);
        return readReferenceSafe(u, o, offset, true);
    }

    public static final void callPutObject(Object unsafe, Object o, long offset, Object x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return;
            }
            if (u != null) u.putReference(o, offset, x);
            else boot_DirectMemory.directPutReference(o, offset, x);
            return;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            Object v = TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x);
            if (u != null) u.putReference(o, offset, v);
            else boot_DirectMemory.directPutReference(o, offset, v);
            return;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return;
        if (u != null) u.putReference(o, offset, x);
        else boot_DirectMemory.directPutReference(o, offset, x);
    }

    public static final void callPutObjectVolatile(Object unsafe, Object o, long offset, Object x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return;
            }
            if (u != null) u.putReferenceVolatile(o, offset, x);
            else boot_DirectMemory.directPutReferenceVolatile(o, offset, x);
            return;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            Object v = TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x);
            if (u != null) u.putReferenceVolatile(o, offset, v);
            else boot_DirectMemory.directPutReferenceVolatile(o, offset, v);
            return;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return;
        if (u != null) u.putReferenceVolatile(o, offset, x);
        else boot_DirectMemory.directPutReferenceVolatile(o, offset, x);
    }

    public static final void callPutOrderedObject(Object unsafe, Object o, long offset, Object x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return;
            }
            if (u != null) u.putReferenceRelease(o, offset, x);
            else boot_DirectMemory.directPutReferenceVolatile(o, offset, x);
            return;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            Object v = TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x);
            if (u != null) u.putReferenceRelease(o, offset, v);
            else boot_DirectMemory.directPutReferenceVolatile(o, offset, v);
            return;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return;
        if (u != null) u.putReferenceRelease(o, offset, x);
        else boot_DirectMemory.directPutReferenceVolatile(o, offset, x);
    }

    public static final boolean callCompareAndSwapInt(Object unsafe, Object o, long offset, int expected, int x) {
        if (!checkPutIntTarget(o, offset, x)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetInt(o, offset, expected, x);
    }

    public static final boolean callCompareAndSwapLong(Object unsafe, Object o, long offset, long expected, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetLong(o, offset, expected, x);
    }

    public static final boolean callCompareAndSwapObject(Object unsafe, Object o, long offset, Object expected, Object x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return false;
            }
            return u != null ? u.compareAndSetReference(o, offset, expected, x) : boot_DirectMemory.directCasReference(o, offset, expected, x);
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            Object v = TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x);
            return u != null ? u.compareAndSetReference(o, offset, expected, v) : boot_DirectMemory.directCasReference(o, offset, expected, v);
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return false;
        return u != null ? u.compareAndSetReference(o, offset, expected, x) : boot_DirectMemory.directCasReference(o, offset, expected, x);
    }

    public static final int callGetAndSetInt(Object unsafe, Object o, long offset, int x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkPutIntTarget(o, offset, x)) return u.getIntVolatile(o, offset);
        return u.getAndSetInt(o, offset, x);
    }

    public static final long callGetAndSetLong(Object unsafe, Object o, long offset, long x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0L;
        if (!checkWriteTarget(o, offset, 8L)) return u.getLongVolatile(o, offset);
        return u.getAndSetLong(o, offset, x);
    }

    public static final Object callGetAndSetObject(Object unsafe, Object o, long offset, Object x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : readReferenceSafe(u, o, offset, true);
            }
            return u != null ? u.getAndSetReference(o, offset, x) : null;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            return u != null ? u.getAndSetReference(o, offset, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x)) : null;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) {
            return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : readReferenceSafe(u, o, offset, true);
        }
        return u != null ? u.getAndSetReference(o, offset, x) : null;
    }

    public static final boolean callCompareAndSetBoolean(Object unsafe, Object o, long offset, boolean expected, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetBoolean(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetByte(Object unsafe, Object o, long offset, byte expected, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetByte(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetShort(Object unsafe, Object o, long offset, short expected, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetShort(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetChar(Object unsafe, Object o, long offset, char expected, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetChar(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetFloat(Object unsafe, Object o, long offset, float expected, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetFloat(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetDouble(Object unsafe, Object o, long offset, double expected, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return false;
        Unsafe u = resolveUnsafe(unsafe);
        return u != null && u.compareAndSetDouble(o, offset, expected, x);
    }

    public static final boolean callCompareAndExchangeBoolean(Object unsafe, Object o, long offset, boolean expected, boolean x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return false;
        if (!checkWriteTarget(o, offset, 1L)) return u.getBooleanVolatile(o, offset);
        return u.compareAndExchangeBoolean(o, offset, expected, x);
    }

    public static final byte callCompareAndExchangeByte(Object unsafe, Object o, long offset, byte expected, byte x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 1L)) return u.getByteVolatile(o, offset);
        return u.compareAndExchangeByte(o, offset, expected, x);
    }

    public static final short callCompareAndExchangeShort(Object unsafe, Object o, long offset, short expected, short x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getShortVolatile(o, offset);
        return u.compareAndExchangeShort(o, offset, expected, x);
    }

    public static final char callCompareAndExchangeChar(Object unsafe, Object o, long offset, char expected, char x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getCharVolatile(o, offset);
        return u.compareAndExchangeChar(o, offset, expected, x);
    }

    public static final int callCompareAndExchangeInt(Object unsafe, Object o, long offset, int expected, int x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkPutIntTarget(o, offset, x)) return u.getIntVolatile(o, offset);
        return u.compareAndExchangeInt(o, offset, expected, x);
    }

    public static final long callCompareAndExchangeLong(Object unsafe, Object o, long offset, long expected, long x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0L;
        if (!checkWriteTarget(o, offset, 8L)) return u.getLongVolatile(o, offset);
        return u.compareAndExchangeLong(o, offset, expected, x);
    }

    public static final float callCompareAndExchangeFloat(Object unsafe, Object o, long offset, float expected, float x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0f;
        if (!checkWriteTarget(o, offset, 4L)) return u.getFloatVolatile(o, offset);
        return u.compareAndExchangeFloat(o, offset, expected, x);
    }

    public static final double callCompareAndExchangeDouble(Object unsafe, Object o, long offset, double expected, double x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0d;
        if (!checkWriteTarget(o, offset, 8L)) return u.getDoubleVolatile(o, offset);
        return u.compareAndExchangeDouble(o, offset, expected, x);
    }

    public static final Object callCompareAndExchangeObject(Object unsafe, Object o, long offset, Object expected, Object x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : readReferenceSafe(u, o, offset, true);
            }
            return u != null ? u.compareAndExchangeReference(o, offset, expected, x) : null;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            return u != null ? u.compareAndExchangeReference(o, offset, expected, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x)) : null;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) {
            return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : readReferenceSafe(u, o, offset, true);
        }
        return u != null ? u.compareAndExchangeReference(o, offset, expected, x) : null;
    }

    public static final boolean callGetAndSetBoolean(Object unsafe, Object o, long offset, boolean x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return false;
        if (!checkWriteTarget(o, offset, 1L)) return u.getBooleanVolatile(o, offset);
        return u.getAndSetBoolean(o, offset, x);
    }

    public static final byte callGetAndSetByte(Object unsafe, Object o, long offset, byte x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 1L)) return u.getByteVolatile(o, offset);
        return u.getAndSetByte(o, offset, x);
    }

    public static final short callGetAndSetShort(Object unsafe, Object o, long offset, short x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getShortVolatile(o, offset);
        return u.getAndSetShort(o, offset, x);
    }

    public static final char callGetAndSetChar(Object unsafe, Object o, long offset, char x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getCharVolatile(o, offset);
        return u.getAndSetChar(o, offset, x);
    }

    public static final float callGetAndSetFloat(Object unsafe, Object o, long offset, float x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0f;
        if (!checkWriteTarget(o, offset, 4L)) return u.getFloatVolatile(o, offset);
        return u.getAndSetFloat(o, offset, x);
    }

    public static final double callGetAndSetDouble(Object unsafe, Object o, long offset, double x) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0d;
        if (!checkWriteTarget(o, offset, 8L)) return u.getDoubleVolatile(o, offset);
        return u.getAndSetDouble(o, offset, x);
    }

    public static final byte callGetAndAddByte(Object unsafe, Object o, long offset, byte delta) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 1L)) return u.getByteVolatile(o, offset);
        return u.getAndAddByte(o, offset, delta);
    }

    public static final short callGetAndAddShort(Object unsafe, Object o, long offset, short delta) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getShortVolatile(o, offset);
        return u.getAndAddShort(o, offset, delta);
    }

    public static final int callGetAndAddInt(Object unsafe, Object o, long offset, int delta) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 4L)) return u.getIntVolatile(o, offset);
        return u.getAndAddInt(o, offset, delta);
    }

    public static final long callGetAndAddLong(Object unsafe, Object o, long offset, long delta) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0L;
        if (!checkWriteTarget(o, offset, 8L)) return u.getLongVolatile(o, offset);
        return u.getAndAddLong(o, offset, delta);
    }

    public static final byte callGetAndBitwiseOrByte(Object unsafe, Object o, long offset, byte mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 1L)) return u.getByteVolatile(o, offset);
        return u.getAndBitwiseOrByte(o, offset, mask);
    }

    public static final short callGetAndBitwiseOrShort(Object unsafe, Object o, long offset, short mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getShortVolatile(o, offset);
        return u.getAndBitwiseOrShort(o, offset, mask);
    }

    public static final int callGetAndBitwiseOrInt(Object unsafe, Object o, long offset, int mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 4L)) return u.getIntVolatile(o, offset);
        return u.getAndBitwiseOrInt(o, offset, mask);
    }

    public static final long callGetAndBitwiseOrLong(Object unsafe, Object o, long offset, long mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0L;
        if (!checkWriteTarget(o, offset, 8L)) return u.getLongVolatile(o, offset);
        return u.getAndBitwiseOrLong(o, offset, mask);
    }

    public static final byte callGetAndBitwiseAndByte(Object unsafe, Object o, long offset, byte mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 1L)) return u.getByteVolatile(o, offset);
        return u.getAndBitwiseAndByte(o, offset, mask);
    }

    public static final short callGetAndBitwiseAndShort(Object unsafe, Object o, long offset, short mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getShortVolatile(o, offset);
        return u.getAndBitwiseAndShort(o, offset, mask);
    }

    public static final int callGetAndBitwiseAndInt(Object unsafe, Object o, long offset, int mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 4L)) return u.getIntVolatile(o, offset);
        return u.getAndBitwiseAndInt(o, offset, mask);
    }

    public static final long callGetAndBitwiseAndLong(Object unsafe, Object o, long offset, long mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0L;
        if (!checkWriteTarget(o, offset, 8L)) return u.getLongVolatile(o, offset);
        return u.getAndBitwiseAndLong(o, offset, mask);
    }

    public static final byte callGetAndBitwiseXorByte(Object unsafe, Object o, long offset, byte mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 1L)) return u.getByteVolatile(o, offset);
        return u.getAndBitwiseXorByte(o, offset, mask);
    }

    public static final short callGetAndBitwiseXorShort(Object unsafe, Object o, long offset, short mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 2L)) return u.getShortVolatile(o, offset);
        return u.getAndBitwiseXorShort(o, offset, mask);
    }

    public static final int callGetAndBitwiseXorInt(Object unsafe, Object o, long offset, int mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0;
        if (!checkWriteTarget(o, offset, 4L)) return u.getIntVolatile(o, offset);
        return u.getAndBitwiseXorInt(o, offset, mask);
    }

    public static final long callGetAndBitwiseXorLong(Object unsafe, Object o, long offset, long mask) {
        Unsafe u = resolveUnsafe(unsafe);
        if (u == null) return 0L;
        if (!checkWriteTarget(o, offset, 8L)) return u.getLongVolatile(o, offset);
        return u.getAndBitwiseXorLong(o, offset, mask);
    }

    public static final void callPutShortUnaligned(Object unsafe, Object o, long offset, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putShortUnaligned(o, offset, x);
    }

    public static final void callPutShortUnalignedBE(Object unsafe, Object o, long offset, short x, boolean bigEndian) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putShortUnaligned(o, offset, x, bigEndian);
    }

    public static final void callPutCharUnaligned(Object unsafe, Object o, long offset, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putCharUnaligned(o, offset, x);
    }

    public static final void callPutCharUnalignedBE(Object unsafe, Object o, long offset, char x, boolean bigEndian) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putCharUnaligned(o, offset, x, bigEndian);
    }

    public static final void callPutIntUnaligned(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putIntUnaligned(o, offset, x);
    }

    public static final void callPutIntUnalignedBE(Object unsafe, Object o, long offset, int x, boolean bigEndian) {
        if (!checkPutIntTarget(o, offset, x)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putIntUnaligned(o, offset, x, bigEndian);
    }

    public static final void callPutLongUnaligned(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putLongUnaligned(o, offset, x);
    }

    public static final void callPutLongUnalignedBE(Object unsafe, Object o, long offset, long x, boolean bigEndian) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putLongUnaligned(o, offset, x, bigEndian);
    }

    public static final void callCopySwapMemory(Object unsafe, Object srcBase, long srcOffset, Object destBase, long destOffset, long bytes, long elemSize) {
        if (!checkWriteTarget(destBase, destOffset, bytes)) return;
        if (destBase == null && !checkNativeWrite(destOffset, bytes)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.copySwapMemory(srcBase, srcOffset, destBase, destOffset, bytes, elemSize);
    }

    public static final void callSetMemoryObj(Object unsafe, Object o, long offset, long bytes, byte value) {
        if (!checkWriteTarget(o, offset, bytes)) return;
        if (o == null && !checkNativeWrite(offset, bytes)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.setMemory(o, offset, bytes, value);
        else if (o == null) boot_DirectMemory.directSetMemory(offset, bytes, value);
    }

    public static final void callCopyMemoryObj(Object unsafe, Object srcBase, long srcOffset, Object destBase, long destOffset, long bytes) {
        if (!checkWriteTarget(destBase, destOffset, bytes)) return;
        if (destBase == null && !checkNativeWrite(destOffset, bytes)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.copyMemory(srcBase, srcOffset, destBase, destOffset, bytes);
        else if (srcBase == null && destBase == null) boot_DirectMemory.directCopyMemory(null, srcOffset, null, destOffset, bytes);
    }

    public static final void callPutByteAddr(Object unsafe, long addr, byte x)
    {
        if (!checkNativeWrite(addr, 1L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putByte(addr, x);
        else boot_DirectMemory.directPutByte(addr, x);
    }

    public static final void callPutShortAddr(Object unsafe, long addr, short x)
    {
        if (!checkNativeWrite(addr, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putShort(addr, x);
        else boot_DirectMemory.directPutShort(addr, x);
    }

    public static final void callPutCharAddr(Object unsafe, long addr, char x)
    {
        if (!checkNativeWrite(addr, 2L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putChar(addr, x);
        else boot_DirectMemory.directPutShort(addr, (short) x);
    }

    public static final void callPutIntAddr(Object unsafe, long addr, int x)
    {
        if (!checkNativeWrite(addr, 4L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putInt(addr, x);
        else boot_DirectMemory.directPutInt(addr, x);
    }

    public static final void callPutLongAddr(Object unsafe, long addr, long x)
    {
        if (!checkNativeWrite(addr, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putLong(addr, x);
        else boot_DirectMemory.directPutLong(addr, x);
    }

    public static final void callPutFloatAddr(Object unsafe, long addr, float x)
    {
        if (!checkNativeWrite(addr, 4L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putFloat(addr, x);
        else boot_DirectMemory.directPutInt(addr, Float.floatToRawIntBits(x));
    }

    public static final void callPutDoubleAddr(Object unsafe, long addr, double x)
    {
        if (!checkNativeWrite(addr, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putDouble(addr, x);
        else boot_DirectMemory.directPutLong(addr, Double.doubleToRawLongBits(x));
    }

    public static final void callPutAddress(Object unsafe, long addr, long x)
    {
        if (!checkNativeWrite(addr, 8L)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.putAddress(addr, x);
        else boot_DirectMemory.directPutLong(addr, x);
    }

    public static final void callSetMemoryAddr(Object unsafe, long addr, long bytes, byte value)
    {
        if (!checkNativeWrite(addr, bytes)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.setMemory(addr, bytes, value);
        else boot_DirectMemory.directSetMemory(addr, bytes, value);
    }

    public static final void callCopyMemoryAddr(Object unsafe, long src, long dest, long bytes)
    {
        if (!checkNativeWrite(dest, bytes)) return;
        Unsafe u = resolveUnsafe(unsafe);
        if (u != null) u.copyMemory(src, dest, bytes);
        else boot_DirectMemory.directCopyMemory(null, src, null, dest, bytes);
    }
}
