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

    private static final Object filterReadResult(Object val) {
        return TranscenHolderProtect.isBlockedOwnReadValue(val) ? null : val;
    }

    public static final Object callGetObject(Object unsafe, Object o, long offset) {
        if (o != null && (offset < 12L || TranscenHolderProtect.isBlockedOwnReadTarget(o))) return null;
        return filterReadResult(UNSAFE.getReference(o, offset));
    }

    public static final Object callGetObjectVolatile(Object unsafe, Object o, long offset) {
        if (o != null && (offset < 12L || TranscenHolderProtect.isBlockedOwnReadTarget(o))) return null;
        return filterReadResult(UNSAFE.getReferenceVolatile(o, offset));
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
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            return UNSAFE.compareAndSetReference(o, offset, expected, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x));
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
                return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : filterReadResult(UNSAFE.getReferenceVolatile(o, offset));
            }
            return UNSAFE.getAndSetReference(o, offset, x);
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            return UNSAFE.getAndSetReference(o, offset, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x));
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) {
            return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : filterReadResult(UNSAFE.getReferenceVolatile(o, offset));
        }
        return UNSAFE.getAndSetReference(o, offset, x);
    }

    public static final boolean callCompareAndSetBoolean(Object unsafe, Object o, long offset, boolean expected, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return false;
        return UNSAFE.compareAndSetBoolean(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetByte(Object unsafe, Object o, long offset, byte expected, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return false;
        return UNSAFE.compareAndSetByte(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetShort(Object unsafe, Object o, long offset, short expected, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return false;
        return UNSAFE.compareAndSetShort(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetChar(Object unsafe, Object o, long offset, char expected, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return false;
        return UNSAFE.compareAndSetChar(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetFloat(Object unsafe, Object o, long offset, float expected, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return false;
        return UNSAFE.compareAndSetFloat(o, offset, expected, x);
    }

    public static final boolean callCompareAndSetDouble(Object unsafe, Object o, long offset, double expected, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return false;
        return UNSAFE.compareAndSetDouble(o, offset, expected, x);
    }

    public static final boolean callCompareAndExchangeBoolean(Object unsafe, Object o, long offset, boolean expected, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getBooleanVolatile(o, offset);
        return UNSAFE.compareAndExchangeBoolean(o, offset, expected, x);
    }

    public static final byte callCompareAndExchangeByte(Object unsafe, Object o, long offset, byte expected, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getByteVolatile(o, offset);
        return UNSAFE.compareAndExchangeByte(o, offset, expected, x);
    }

    public static final short callCompareAndExchangeShort(Object unsafe, Object o, long offset, short expected, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getShortVolatile(o, offset);
        return UNSAFE.compareAndExchangeShort(o, offset, expected, x);
    }

    public static final char callCompareAndExchangeChar(Object unsafe, Object o, long offset, char expected, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getCharVolatile(o, offset);
        return UNSAFE.compareAndExchangeChar(o, offset, expected, x);
    }

    public static final int callCompareAndExchangeInt(Object unsafe, Object o, long offset, int expected, int x) {
        if (!checkPutIntTarget(o, offset, x)) return UNSAFE.getIntVolatile(o, offset);
        return UNSAFE.compareAndExchangeInt(o, offset, expected, x);
    }

    public static final long callCompareAndExchangeLong(Object unsafe, Object o, long offset, long expected, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getLongVolatile(o, offset);
        return UNSAFE.compareAndExchangeLong(o, offset, expected, x);
    }

    public static final float callCompareAndExchangeFloat(Object unsafe, Object o, long offset, float expected, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return UNSAFE.getFloatVolatile(o, offset);
        return UNSAFE.compareAndExchangeFloat(o, offset, expected, x);
    }

    public static final double callCompareAndExchangeDouble(Object unsafe, Object o, long offset, double expected, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getDoubleVolatile(o, offset);
        return UNSAFE.compareAndExchangeDouble(o, offset, expected, x);
    }

    public static final Object callCompareAndExchangeObject(Object unsafe, Object o, long offset, Object expected, Object x) {
        if (o != null && o.getClass().isArray()) {
            if (boot_KlassptrAvatarClass.isHeaderOffset(offset) || TranscenHolderProtect.isProtectedArrayOffsetWrite(o, offset, x)) {
                return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : filterReadResult(UNSAFE.getReferenceVolatile(o, offset));
            }
            return UNSAFE.compareAndExchangeReference(o, offset, expected, x);
        }
        if (o != null
                && !boot_KlassptrAvatarClass.isOwnOrAvatarTarget(o)
                && !TranscenHolderProtect.transcenProtected(o)
                && TranscenHolderProtect.isComposableStoreOffset(o, offset)) {
            return UNSAFE.compareAndExchangeReference(o, offset, expected, TranscenHolderProtect.composeStoreOffsetWrite(o, offset, x));
        }
        if (!checkWriteTarget(o, offset, REF_WIDTH)) {
            return TranscenHolderProtect.isBlockedOwnReadTarget(o) ? null : filterReadResult(UNSAFE.getReferenceVolatile(o, offset));
        }
        return UNSAFE.compareAndExchangeReference(o, offset, expected, x);
    }

    public static final boolean callGetAndSetBoolean(Object unsafe, Object o, long offset, boolean x) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getBooleanVolatile(o, offset);
        return UNSAFE.getAndSetBoolean(o, offset, x);
    }

    public static final byte callGetAndSetByte(Object unsafe, Object o, long offset, byte x) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getByteVolatile(o, offset);
        return UNSAFE.getAndSetByte(o, offset, x);
    }

    public static final short callGetAndSetShort(Object unsafe, Object o, long offset, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getShortVolatile(o, offset);
        return UNSAFE.getAndSetShort(o, offset, x);
    }

    public static final char callGetAndSetChar(Object unsafe, Object o, long offset, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getCharVolatile(o, offset);
        return UNSAFE.getAndSetChar(o, offset, x);
    }

    public static final float callGetAndSetFloat(Object unsafe, Object o, long offset, float x) {
        if (!checkWriteTarget(o, offset, 4L)) return UNSAFE.getFloatVolatile(o, offset);
        return UNSAFE.getAndSetFloat(o, offset, x);
    }

    public static final double callGetAndSetDouble(Object unsafe, Object o, long offset, double x) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getDoubleVolatile(o, offset);
        return UNSAFE.getAndSetDouble(o, offset, x);
    }

    public static final byte callGetAndAddByte(Object unsafe, Object o, long offset, byte delta) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getByteVolatile(o, offset);
        return UNSAFE.getAndAddByte(o, offset, delta);
    }

    public static final short callGetAndAddShort(Object unsafe, Object o, long offset, short delta) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getShortVolatile(o, offset);
        return UNSAFE.getAndAddShort(o, offset, delta);
    }

    public static final int callGetAndAddInt(Object unsafe, Object o, long offset, int delta) {
        if (!checkWriteTarget(o, offset, 4L)) return UNSAFE.getIntVolatile(o, offset);
        return UNSAFE.getAndAddInt(o, offset, delta);
    }

    public static final long callGetAndAddLong(Object unsafe, Object o, long offset, long delta) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getLongVolatile(o, offset);
        return UNSAFE.getAndAddLong(o, offset, delta);
    }

    public static final byte callGetAndBitwiseOrByte(Object unsafe, Object o, long offset, byte mask) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getByteVolatile(o, offset);
        return UNSAFE.getAndBitwiseOrByte(o, offset, mask);
    }

    public static final short callGetAndBitwiseOrShort(Object unsafe, Object o, long offset, short mask) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getShortVolatile(o, offset);
        return UNSAFE.getAndBitwiseOrShort(o, offset, mask);
    }

    public static final int callGetAndBitwiseOrInt(Object unsafe, Object o, long offset, int mask) {
        if (!checkWriteTarget(o, offset, 4L)) return UNSAFE.getIntVolatile(o, offset);
        return UNSAFE.getAndBitwiseOrInt(o, offset, mask);
    }

    public static final long callGetAndBitwiseOrLong(Object unsafe, Object o, long offset, long mask) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getLongVolatile(o, offset);
        return UNSAFE.getAndBitwiseOrLong(o, offset, mask);
    }

    public static final byte callGetAndBitwiseAndByte(Object unsafe, Object o, long offset, byte mask) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getByteVolatile(o, offset);
        return UNSAFE.getAndBitwiseAndByte(o, offset, mask);
    }

    public static final short callGetAndBitwiseAndShort(Object unsafe, Object o, long offset, short mask) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getShortVolatile(o, offset);
        return UNSAFE.getAndBitwiseAndShort(o, offset, mask);
    }

    public static final int callGetAndBitwiseAndInt(Object unsafe, Object o, long offset, int mask) {
        if (!checkWriteTarget(o, offset, 4L)) return UNSAFE.getIntVolatile(o, offset);
        return UNSAFE.getAndBitwiseAndInt(o, offset, mask);
    }

    public static final long callGetAndBitwiseAndLong(Object unsafe, Object o, long offset, long mask) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getLongVolatile(o, offset);
        return UNSAFE.getAndBitwiseAndLong(o, offset, mask);
    }

    public static final byte callGetAndBitwiseXorByte(Object unsafe, Object o, long offset, byte mask) {
        if (!checkWriteTarget(o, offset, 1L)) return UNSAFE.getByteVolatile(o, offset);
        return UNSAFE.getAndBitwiseXorByte(o, offset, mask);
    }

    public static final short callGetAndBitwiseXorShort(Object unsafe, Object o, long offset, short mask) {
        if (!checkWriteTarget(o, offset, 2L)) return UNSAFE.getShortVolatile(o, offset);
        return UNSAFE.getAndBitwiseXorShort(o, offset, mask);
    }

    public static final int callGetAndBitwiseXorInt(Object unsafe, Object o, long offset, int mask) {
        if (!checkWriteTarget(o, offset, 4L)) return UNSAFE.getIntVolatile(o, offset);
        return UNSAFE.getAndBitwiseXorInt(o, offset, mask);
    }

    public static final long callGetAndBitwiseXorLong(Object unsafe, Object o, long offset, long mask) {
        if (!checkWriteTarget(o, offset, 8L)) return UNSAFE.getLongVolatile(o, offset);
        return UNSAFE.getAndBitwiseXorLong(o, offset, mask);
    }

    public static final void callPutShortUnaligned(Object unsafe, Object o, long offset, short x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putShortUnaligned(o, offset, x);
    }

    public static final void callPutShortUnalignedBE(Object unsafe, Object o, long offset, short x, boolean bigEndian) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putShortUnaligned(o, offset, x, bigEndian);
    }

    public static final void callPutCharUnaligned(Object unsafe, Object o, long offset, char x) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putCharUnaligned(o, offset, x);
    }

    public static final void callPutCharUnalignedBE(Object unsafe, Object o, long offset, char x, boolean bigEndian) {
        if (!checkWriteTarget(o, offset, 2L)) return;
        UNSAFE.putCharUnaligned(o, offset, x, bigEndian);
    }

    public static final void callPutIntUnaligned(Object unsafe, Object o, long offset, int x) {
        if (!checkPutIntTarget(o, offset, x)) return;
        UNSAFE.putIntUnaligned(o, offset, x);
    }

    public static final void callPutIntUnalignedBE(Object unsafe, Object o, long offset, int x, boolean bigEndian) {
        if (!checkPutIntTarget(o, offset, x)) return;
        UNSAFE.putIntUnaligned(o, offset, x, bigEndian);
    }

    public static final void callPutLongUnaligned(Object unsafe, Object o, long offset, long x) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        UNSAFE.putLongUnaligned(o, offset, x);
    }

    public static final void callPutLongUnalignedBE(Object unsafe, Object o, long offset, long x, boolean bigEndian) {
        if (!checkWriteTarget(o, offset, 8L)) return;
        UNSAFE.putLongUnaligned(o, offset, x, bigEndian);
    }

    public static final void callCopySwapMemory(Object unsafe, Object srcBase, long srcOffset, Object destBase, long destOffset, long bytes, long elemSize) {
        if (!checkWriteTarget(destBase, destOffset, bytes)) return;
        if (destBase == null && !checkNativeWrite(destOffset, bytes)) return;
        UNSAFE.copySwapMemory(srcBase, srcOffset, destBase, destOffset, bytes, elemSize);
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

    public static final void callPutCharAddr(Object unsafe, long addr, char x)
    {
        if (!checkNativeWrite(addr, 2L)) return;
        UNSAFE.putChar(addr, x);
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

    public static final void callPutFloatAddr(Object unsafe, long addr, float x)
    {
        if (!checkNativeWrite(addr, 4L)) return;
        UNSAFE.putFloat(addr, x);
    }

    public static final void callPutDoubleAddr(Object unsafe, long addr, double x)
    {
        if (!checkNativeWrite(addr, 8L)) return;
        UNSAFE.putDouble(addr, x);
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
