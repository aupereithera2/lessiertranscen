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
    private static final long REF_WIDTH = UNSAFE.arrayIndexScale(Object[].class) > 0 ? UNSAFE.arrayIndexScale(Object[].class) : 8L;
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
        UNSAFE.putInt(o, offset, x);
    }

    public static final void putIntVolatile(Object o, long offset, int x)
    {
        if (!checkPutIntTarget(o, offset, x)) return;
        UNSAFE.putIntVolatile(o, offset, x);
    }

    public static final void callPutBoolean(Object unsafe, Object o, long offset, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        UNSAFE.putBoolean(o, offset, x);
    }

    public static final void callPutBooleanVolatile(Object unsafe, Object o, long offset, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        UNSAFE.putBooleanVolatile(o, offset, x);
    }

    public static final void callPutByte(Object unsafe, Object o, long offset, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        UNSAFE.putByte(o, offset, x);
    }

    public static final void callPutByteVolatile(Object unsafe, Object o, long offset, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return;
        UNSAFE.putByteVolatile(o, offset, x);
    }

    public static final void callPutShort(Object unsafe, Object o, long offset, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putShort(o, offset, x);
    }

    public static final void callPutShortVolatile(Object unsafe, Object o, long offset, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putShortVolatile(o, offset, x);
    }

    public static final void callPutChar(Object unsafe, Object o, long offset, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putChar(o, offset, x);
    }

    public static final void callPutCharVolatile(Object unsafe, Object o, long offset, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putCharVolatile(o, offset, x);
    }

    public static final void callPutInt(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        UNSAFE.putInt(o, offset, x);
    }

    public static final void callPutIntVolatile(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        UNSAFE.putIntVolatile(o, offset, x);
    }

    public static final void callPutOrderedInt(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        UNSAFE.putIntRelease(o, offset, x);
    }

    public static final void callPutLong(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        UNSAFE.putLong(o, offset, x);
    }

    public static final void callPutLongVolatile(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        UNSAFE.putLongVolatile(o, offset, x);
    }

    public static final void callPutOrderedLong(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        UNSAFE.putLongRelease(o, offset, x);
    }

    public static final void callPutFloat(Object unsafe, Object o, long offset, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return;
        UNSAFE.putFloat(o, offset, x);
    }

    public static final void callPutFloatVolatile(Object unsafe, Object o, long offset, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return;
        UNSAFE.putFloatVolatile(o, offset, x);
    }

    public static final void callPutDouble(Object unsafe, Object o, long offset, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        UNSAFE.putDouble(o, offset, x);
    }

    public static final void callPutDoubleVolatile(Object unsafe, Object o, long offset, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        UNSAFE.putDoubleVolatile(o, offset, x);
    }

    public static final Object callGetObject(Object unsafe, Object o, long offset) {
        if (o != null && offset < 12L) return null;
        return UNSAFE.getReference(o, offset);
    }

    public static final Object callGetObjectVolatile(Object unsafe, Object o, long offset) {
        if (o != null && offset < 12L) return null;
        return UNSAFE.getReferenceVolatile(o, offset);
    }

    public static final void callPutObject(Object unsafe, Object o, long offset, Object x) {
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return;
            }
            UNSAFE.putReference(o, offset, x);
            return;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            UNSAFE.putReference(o, offset, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x));
            return;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return;
        UNSAFE.putReference(o, offset, x);
    }

    public static final void callPutObjectVolatile(Object unsafe, Object o, long offset, Object x) {
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return;
            }
            UNSAFE.putReferenceVolatile(o, offset, x);
            return;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            UNSAFE.putReferenceVolatile(o, offset, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x));
            return;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return;
        UNSAFE.putReferenceVolatile(o, offset, x);
    }

    public static final void callPutOrderedObject(Object unsafe, Object o, long offset, Object x) {
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return;
            }
            UNSAFE.putReferenceRelease(o, offset, x);
            return;
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            UNSAFE.putReferenceRelease(o, offset, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x));
            return;
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return;
        UNSAFE.putReferenceRelease(o, offset, x);
    }

    public static final boolean callCompareAndSwapInt(Object unsafe, Object o, long offset, int expected, int x) {
        if (!checkPutIntTarget(o, offset, x)) return false;
        return UNSAFE.compareAndSetInt(o, offset, expected, x);
    }

    public static final boolean callCompareAndSwapLong(Object unsafe, Object o, long offset, long expected, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return false;
        return UNSAFE.compareAndSetLong(o, offset, expected, x);
    }

    public static final boolean callCompareAndSwapObject(Object unsafe, Object o, long offset, Object expected, Object x) {
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return false;
            }
            return UNSAFE.compareAndSetReference(o, offset, expected, x);
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return false;
        return UNSAFE.compareAndSetReference(o, offset, expected, x);
    }

    public static final int callGetAndSetInt(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return UNSAFE.getIntVolatile(o, offset);
        return UNSAFE.getAndSetInt(o, offset, x);
    }

    public static final long callGetAndSetLong(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getLongVolatile(o, offset);
        return UNSAFE.getAndSetLong(o, offset, x);
    }

    public static final Object callGetAndSetObject(Object unsafe, Object o, long offset, Object x) {
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return UNSAFE.getReferenceVolatile(o, offset);
            }
            return UNSAFE.getAndSetReference(o, offset, x);
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) return UNSAFE.getReferenceVolatile(o, offset);
        return UNSAFE.getAndSetReference(o, offset, x);
    }

    public static final void callSetMemoryObj(Object unsafe, Object o, long offset, long bytes, byte value) {
        if (!checkWriteTarget(o, offset, bytes)) return;
        if (o == null && !checkNativeWrite(offset, bytes)) return;
        UNSAFE.setMemory(o, offset, bytes, value);
    }

    public static final void callCopyMemoryObj(Object unsafe, Object srcBase, long srcOffset, Object destBase, long destOffset, long bytes) {
        if (!checkWriteTarget(destBase, destOffset, bytes)) return;
        if (destBase == null && !checkNativeWrite(destOffset, bytes)) return;
        UNSAFE.copyMemory(srcBase, srcOffset, destBase, destOffset, bytes);
    }

    public static final void callPutByteAddr(Object unsafe, long addr, byte x)
    {
        if (!checkNativeWrite(addr, 1L)) return;
        UNSAFE.putByte(addr, x);
    }

    public static final void callPutShortAddr(Object unsafe, long addr, short x)
    {
        if (!checkNativeWrite(addr, 2L)) return;
        UNSAFE.putShort(addr, x);
    }

    public static final void callPutIntAddr(Object unsafe, long addr, int x)
    {
        if (!checkNativeWrite(addr, 4L)) return;
        UNSAFE.putInt(addr, x);
    }

    public static final void callPutLongAddr(Object unsafe, long addr, long x)
    {
        if (!checkNativeWrite(addr, 8L)) return;
        UNSAFE.putLong(addr, x);
    }

    public static final void callPutAddress(Object unsafe, long addr, long x)
    {
        if (!checkNativeWrite(addr, 8L)) return;
        UNSAFE.putAddress(addr, x);
    }

    public static final void callSetMemoryAddr(Object unsafe, long addr, long bytes, byte value)
    {
        if (!checkNativeWrite(addr, bytes)) return;
        UNSAFE.setMemory(addr, bytes, value);
    }

    public static final void callCopyMemoryAddr(Object unsafe, long src, long dest, long bytes)
    {
        if (!checkNativeWrite(dest, bytes)) return;
        UNSAFE.copyMemory(src, dest, bytes);
    }
}
