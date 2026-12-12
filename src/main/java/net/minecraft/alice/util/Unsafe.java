package net.minecraft.alice.util;

import net.minecraft.alice.Platform;
import net.minecraft.alice.exception.BadEnvironment;
import net.minecraft.alice.log.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.security.ProtectionDomain;

/**
 * Wrapper of Unsafe class. No longer necessary to obtain an Unsafe instance next time!
 */
public final class Unsafe {

    private static boolean INTERNAL_UNSAFE_AVAILABLE = false;
    public static final int ADDRESS_SIZE = addressSize();
    public static final int PAGE_SIZE = pageSize();

    static {
        if (ADDRESS_SIZE == 4) {
            throw new BadEnvironment("32bit isn't supported!");
        } else if (ADDRESS_SIZE != 8) {
            throw new BadEnvironment("Unsupported address size: " + ADDRESS_SIZE);
        }
    }

    static final void enableInternalUnsafe() {
        INTERNAL_UNSAFE_AVAILABLE = true;
        Logger.info(Logger.MAIN, "Switching to InternalUnsafe.");
    }

    public static final Object getUnsafeInstance() {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            return InternalUnsafe.UNSAFE;
        } else {
            return LegacyUnsafe.UNSAFE;
        }
    }

    public static final <T> T allocateInstance(Class<T> cls) {
        try {
            return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.<T>allocateInstance(cls) : LegacyUnsafe.allocateInstance(cls);
        } catch (InstantiationException e) {
            throw new RuntimeException(e);
        }
    }

    public static final void ensureClassInitialized(Class<?> cls) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.ensureClassInitialized(cls);
        } else {
            LegacyUnsafe.ensureClassInitialized(cls);
        }
    }

    public static final boolean shouldBeInitialized(Class<?> cls) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.shouldBeInitialized(cls) : LegacyUnsafe.shouldBeInitialized(cls);
    }

    static final long staticFieldOffset(Field f) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.staticFieldOffset(f) : LegacyUnsafe.staticFieldOffset(f);
    }

    public static final long objectFieldOffset(Field f) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.objectFieldOffset(f) : LegacyUnsafe.objectFieldOffset(f);
    }

    static final Object staticFieldBase(Field f) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.staticFieldBase(f) : LegacyUnsafe.staticFieldBase(f);
    }

    public static final <T> T getObjectVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.<T>getObjectVolatile(o, offset) : LegacyUnsafe.<T>getObjectVolatile(o, offset);
    }

    public static final <T> T getObject(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.<T>getObject(o, offset) : LegacyUnsafe.<T>getObject(o, offset);
    }

    public static final int getIntVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getIntVolatile(o, offset) : LegacyUnsafe.getIntVolatile(o, offset);
    }

    public static final boolean getBooleanVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getBooleanVolatile(o, offset) : LegacyUnsafe.getBooleanVolatile(o, offset);
    }

    public static final boolean getBoolean(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getBoolean(o, offset) : LegacyUnsafe.getBoolean(o, offset);
    }

    public static final byte getByteVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getByteVolatile(o, offset) : LegacyUnsafe.getByteVolatile(o, offset);
    }

    public static final byte getByte(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getByte(o, offset) : LegacyUnsafe.getByte(o, offset);
    }

    public static final short getShortVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getShortVolatile(o, offset) : LegacyUnsafe.getShortVolatile(o, offset);
    }

    public static final short getShort(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getShort(o, offset) : LegacyUnsafe.getShort(o, offset);
    }

    public static final char getCharVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getCharVolatile(o, offset) : LegacyUnsafe.getCharVolatile(o, offset);
    }

    public static final char getChar(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getChar(o, offset) : LegacyUnsafe.getChar(o, offset);
    }

    public static final char getChar(long address) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getChar(address) : LegacyUnsafe.getChar(address);
    }

    public static final void putChar(long address, char value) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putChar(address, value);
        } else {
            LegacyUnsafe.putChar(address, value);
        }
    }

    public static final void putByteVolatile(Object o, long offset, byte b) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putByteVolatile(o, offset, b);
        } else {
            LegacyUnsafe.putByteVolatile(o, offset, b);
        }
    }

    public static final void putByte(Object o, long offset, byte b) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putByte(o, offset, b);
        } else {
            LegacyUnsafe.putByte(o, offset, b);
        }
    }

    public static final void putShortVolatile(Object o, long offset, short s) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putShortVolatile(o, offset, s);
        } else {
            LegacyUnsafe.putShortVolatile(o, offset, s);
        }
    }

    public static final void putShort(Object o, long offset, short s) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putShort(o, offset, s);
        } else {
            LegacyUnsafe.putShort(o, offset, s);
        }
    }

    public static final void putCharVolatile(Object o, long offset, char c) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putCharVolatile(o, offset, c);
        } else {
            LegacyUnsafe.putCharVolatile(o, offset, c);
        }
    }

    public static final void putChar(Object o, long offset, char c) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putChar(o, offset, c);
        } else {
            LegacyUnsafe.putChar(o, offset, c);
        }
    }

    public static final void putBooleanVolatile(Object o, long offset, boolean b) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putBooleanVolatile(o, offset, b);
        } else {
            LegacyUnsafe.putBooleanVolatile(o, offset, b);
        }
    }

    public static final void putBoolean(Object o, long offset, boolean b) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putBoolean(o, offset, b);
        } else {
            LegacyUnsafe.putBoolean(o, offset, b);
        }
    }

    public static final int getInt(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getInt(o, offset) : LegacyUnsafe.getInt(o, offset);
    }

    public static final int getInt(long address) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getInt(null, address) : LegacyUnsafe.getInt(address);
    }

    public static final long getLongVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getLongVolatile(o, offset) : LegacyUnsafe.getLongVolatile(o, offset);
    }

    static final long getLong(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getLong(o, offset) : LegacyUnsafe.getLong(o, offset);
    }

    public static final long getLong(long address) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getLong(null, address) : LegacyUnsafe.getLong(address);
    }

    public static final void putLong(long address, long value) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putLong(null, address, value);
        } else {
            LegacyUnsafe.putLong(address, value);
        }
    }

    public static final void putInt(long address, int value) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putInt(null, address, value);
        } else {
            LegacyUnsafe.putInt(address, value);
        }
    }

    public static final void putObjectVolatile(Object o, long offset, Object x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putReferenceVolatile(o, offset, x);
        } else {
            LegacyUnsafe.putObjectVolatile(o, offset, x);
        }
    }

    public static final void putObject(Object o, long offset, Object x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putReference(o, offset, x);
        } else {
            LegacyUnsafe.putObject(o, offset, x);
        }
    }

    public static final void putLongVolatile(Object o, long offset, long x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putLongVolatile(o, offset, x);
        } else {
            LegacyUnsafe.putLongVolatile(o, offset, x);
        }
    }

    public static final void putLong(Object o, long offset, long x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putLong(o, offset, x);
        } else {
            LegacyUnsafe.putLong(o, offset, x);
        }
    }

    public static final void putIntVolatile(Object o, long offset, int x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putIntVolatile(o, offset, x);
        } else {
            LegacyUnsafe.putIntVolatile(o, offset, x);
        }
    }

    public static final void putFloatVolatile(Object o, long offset, float x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putFloatVolatile(o, offset, x);
        } else {
            LegacyUnsafe.putFloatVolatile(o, offset, x);
        }
    }

    public static final void putFloat(Object o, long offset, float x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putFloat(o, offset, x);
        } else {
            LegacyUnsafe.putFloat(o, offset, x);
        }
    }

    public static final void putDoubleVolatile(Object o, long offset, double x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putDoubleVolatile(o, offset, x);
        } else {
            LegacyUnsafe.putDoubleVolatile(o, offset, x);
        }
    }

    static final long arrayBaseOffset(Class<?> ac) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.arrayBaseOffset(ac) : LegacyUnsafe.arrayBaseOffset(ac);
    }

    static final int arrayIndexScale(Class<?> ac) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.arrayIndexScale(ac) : LegacyUnsafe.arrayIndexScale(ac);
    }

    public static final void putInt(Object o, long offset, int x) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putInt(o, offset, x);
        } else {
            LegacyUnsafe.putInt(o, offset, x);
        }
    }

    private static final int pageSize() {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.pageSize() : LegacyUnsafe.pageSize();
    }

    private static final int addressSize() {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.addressSize() : LegacyUnsafe.addressSize();
    }

    static final long getAddress(long address) {
        return getLong(address);
    }

    public static final void putAddress(long address, long value) {
        putLong(address, value);
    }

    public static final short getShort(long address) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getShort(null, address) : LegacyUnsafe.getShort(address);
    }

    public static final void putShort(long address, short value) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putShort(null, address, value);
        } else {
            LegacyUnsafe.putShort(address, value);
        }
    }

    public static final byte getByte(long address) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getByte(null, address) : LegacyUnsafe.getByte(address);
    }

    public static final void putByte(long address, byte value) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putByte(null, address, value);
        } else {
            LegacyUnsafe.putByte(address, value);
        }
    }

    public static final long getAddress(Object obj) {
        Object[] array = new Object[]{obj};
        long baseOffset = arrayBaseOffset(Object[].class);
        long location;
        switch (ADDRESS_SIZE) {
            case 4:
                location = getInt(array, baseOffset);
                break;
            case 8:
                location = getLong(array, baseOffset);
                break;
            default:
                throw new Error("unsupported address size: " + ADDRESS_SIZE);
        }
        return (location) * 8L;
    }

    static final long allocateMemory(long bytes) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.allocateMemory(bytes) : LegacyUnsafe.allocateMemory(bytes);
    }

    public static final long reallocateMemory(long address, long bytes) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.reallocateMemory(address, bytes) : LegacyUnsafe.reallocateMemory(address, bytes);
    }

    public static final void freeMemory(long address) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.freeMemory(address);
        } else {
            LegacyUnsafe.freeMemory(address);
        }
    }

    public static final byte[] readBytes(long address, long numBytes) {
        if (address == 0L) {
            throw new IllegalArgumentException("null address");
        }
        byte[] bytes = new byte[Math.toIntExact(numBytes)];
        for (int i = 0; i < numBytes; i++) {
            bytes[i] = getByte(address + i);
        }
        return bytes;
    }

    public static final void writeBytes(long address, byte[] payload) {
        writeBytes(address, payload, payload.length);
    }

    private static final void writeBytes(long address, byte[] payload, long numBytes) {
        for (int i = 0; i < numBytes; i++) {
            putByte(address + i, payload[i]);
        }
    }

    public static final void copy(long source, long target, long numBytes) {
        for (long i = 0; i < numBytes; i++) {
            putByte(target + i, getByte(source + i));
        }
    }

    public static final Class<?> defineClass(String name, byte[] b, int off, int len, ClassLoader loader, ProtectionDomain protectionDomain) {
        if (Platform.jigsaw) {
            return ClassUtil.defineClass1(loader, name, b, off, len, protectionDomain, "Alice");
        }
        throw new IllegalStateException();
    }

    public static final boolean compareAndSwapObject(Object o, long offset, Object expected, Object x) {
        return LegacyUnsafe.compareAndSwapObject(o, offset, expected, x);
    }

    public static final boolean compareAndSwapInt(Object o, long offset, int expected, int x) {
        return LegacyUnsafe.compareAndSwapInt(o, offset, expected, x);
    }

    public static final boolean compareAndSwapLong(Object o, long offset, long expected, long x) {
        return LegacyUnsafe.compareAndSwapLong(o, offset, expected, x);
    }

    static final <T> T getUncompressedObject(long address) {
        if (Platform.jigsaw && INTERNAL_UNSAFE_AVAILABLE) {
            return InternalUnsafe.getUncompressedObject(address);
        }
        throw new IllegalStateException();
    }

    public static final long objectFieldOffset(Class<?> c, String name) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            return InternalUnsafe.objectFieldOffset(c, name);
        } else {
            return LegacyUnsafe.objectFieldOffset(ReflectionUtil.getField(c, name));
        }
    }

    public static final double getDouble(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getDouble(o, offset) : LegacyUnsafe.getDouble(o, offset);
    }

    public static final double getDoubleVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getDoubleVolatile(o, offset) : LegacyUnsafe.getDoubleVolatile(o, offset);
    }

    public static final float getFloat(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getFloat(o, offset) : LegacyUnsafe.getFloat(o, offset);
    }

    public static final float getFloatVolatile(Object o, long offset) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getFloatVolatile(o, offset) : LegacyUnsafe.getFloatVolatile(o, offset);
    }

    public static final void putDouble(Object o, long offset, double value) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putDouble(o, offset, value);
        } else {
            LegacyUnsafe.putDouble(o, offset, value);
        }
    }

    public static final double getDouble(long address) {
        return INTERNAL_UNSAFE_AVAILABLE ? InternalUnsafe.getDouble(address) : LegacyUnsafe.getDouble(address);
    }

    public static final void putDouble(long address, double value) {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.putDouble(address, value);
        } else {
            LegacyUnsafe.putDouble(address, value);
        }
    }

    public static final void loadFence() {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.loadFence();
        } else {
            LegacyUnsafe.loadFence();
        }
    }

    public static final void storeFence() {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.storeFence();
        } else {
            LegacyUnsafe.storeFence();
        }
    }

    public static final void fullFence() {
        if (INTERNAL_UNSAFE_AVAILABLE) {
            InternalUnsafe.fullFence();
        } else {
            LegacyUnsafe.fullFence();
        }
    }

    public static final long createPointer() {
        return allocateMemory(ADDRESS_SIZE);
    }

    private static final class LegacyUnsafe {
        private static final sun.misc.Unsafe UNSAFE;

        static {
            sun.misc.Unsafe u;
            try {
                Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
                f.setAccessible(true);
                u = (sun.misc.Unsafe) f.get(null);
            } catch (Throwable ignored) {
                try {
                    Constructor<sun.misc.Unsafe> constructor = sun.misc.Unsafe.class.getDeclaredConstructor();
                    constructor.setAccessible(true);
                    u = constructor.newInstance();
                } catch (NoSuchMethodException | InstantiationException | IllegalAccessException |
                         InvocationTargetException e) {
                    throw new RuntimeException(e);
                }
            }
            UNSAFE = u;
        }

        @SuppressWarnings("unchecked")
        private static final <T> T allocateInstance(Class<T> cls) {
            try {
                return (T) UNSAFE.allocateInstance(cls);
            } catch (InstantiationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("deprecation")
        private static final void ensureClassInitialized(Class<?> cls) {
            UNSAFE.ensureClassInitialized(cls);
        }

        @SuppressWarnings("deprecation")
        private static final boolean shouldBeInitialized(Class<?> cls) {
            return UNSAFE.shouldBeInitialized(cls);
        }

        @SuppressWarnings("deprecation")
        private static final long staticFieldOffset(Field f) {
            return UNSAFE.staticFieldOffset(f);
        }

        @SuppressWarnings("deprecation")
        private static final long objectFieldOffset(Field f) {
            return UNSAFE.objectFieldOffset(f);
        }

        @SuppressWarnings("deprecation")
        private static final Object staticFieldBase(Field f) {
            return UNSAFE.staticFieldBase(f);
        }

        @SuppressWarnings("unchecked")
        private static final <T> T getObjectVolatile(Object o, long offset) {
            return (T) UNSAFE.getObjectVolatile(o, offset);
        }

        @SuppressWarnings("unchecked")
        private static final <T> T getObject(Object o, long offset) {
            return (T) UNSAFE.getObject(o, offset);
        }

        private static final int getIntVolatile(Object o, long offset) {
            return UNSAFE.getIntVolatile(o, offset);
        }

        private static final boolean getBooleanVolatile(Object o, long offset) {
            return UNSAFE.getBooleanVolatile(o, offset);
        }

        private static final boolean getBoolean(Object o, long offset) {
            return UNSAFE.getBoolean(o, offset);
        }

        private static final byte getByteVolatile(Object o, long offset) {
            return UNSAFE.getByteVolatile(o, offset);
        }

        private static final byte getByte(Object o, long offset) {
            return UNSAFE.getByte(o, offset);
        }

        private static final short getShortVolatile(Object o, long offset) {
            return UNSAFE.getShortVolatile(o, offset);
        }

        private static final short getShort(Object o, long offset) {
            return UNSAFE.getShort(o, offset);
        }

        private static final char getCharVolatile(Object o, long offset) {
            return UNSAFE.getCharVolatile(o, offset);
        }

        private static final char getChar(Object o, long offset) {
            return UNSAFE.getChar(o, offset);
        }

        private static final char getChar(long address) {
            return UNSAFE.getChar(address);
        }

        private static final double getDoubleVolatile(Object o, long offset) {
            return UNSAFE.getDoubleVolatile(o, offset);
        }

        private static final float getFloatVolatile(Object o, long offset) {
            return UNSAFE.getFloatVolatile(o, offset);
        }

        private static final float getFloat(Object o, long offset) {
            return UNSAFE.getFloat(o, offset);
        }

        public static final void putByteVolatile(Object o, long offset, byte b) {
            UNSAFE.putByteVolatile(o, offset, b);
        }

        public static final void putByte(Object o, long offset, byte b) {
            UNSAFE.putByte(o, offset, b);
        }

        public static final void putShortVolatile(Object o, long offset, short s) {
            UNSAFE.putShortVolatile(o, offset, s);
        }

        public static final void putShort(Object o, long offset, short s) {
            UNSAFE.putShort(o, offset, s);
        }

        public static final void putCharVolatile(Object o, long offset, char c) {
            UNSAFE.putCharVolatile(o, offset, c);
        }

        public static final void putChar(Object o, long offset, char c) {
            UNSAFE.putChar(o, offset, c);
        }

        public static final void putBooleanVolatile(Object o, long offset, boolean b) {
            UNSAFE.putBooleanVolatile(o, offset, b);
        }

        public static final void putBoolean(Object o, long offset, boolean b) {
            UNSAFE.putBoolean(o, offset, b);
        }

        private static final int getInt(Object o, long offset) {
            return UNSAFE.getInt(o, offset);
        }

        private static final int getInt(long address) {
            return UNSAFE.getInt(address);
        }

        private static final long getLongVolatile(Object o, long offset) {
            return UNSAFE.getLongVolatile(o, offset);
        }

        private static final long getLong(Object o, long offset) {
            return UNSAFE.getLong(o, offset);
        }

        private static final long getLong(long address) {
            return UNSAFE.getLong(address);
        }

        public static final void putLong(long address, long value) {
            UNSAFE.putLong(address, value);
        }

        public static final void putInt(long address, int value) {
            UNSAFE.putInt(address, value);
        }

        public static final void putObjectVolatile(Object o, long offset, Object x) {
            UNSAFE.putObjectVolatile(o, offset, x);
        }

        public static final void putObject(Object o, long offset, Object x) {
            UNSAFE.putObject(o, offset, x);
        }

        public static final void putLongVolatile(Object o, long offset, long x) {
            UNSAFE.putLongVolatile(o, offset, x);
        }

        public static final void putLong(Object o, long offset, long x) {
            UNSAFE.putLong(o, offset, x);
        }

        public static final void putIntVolatile(Object o, long offset, int x) {
            UNSAFE.putIntVolatile(o, offset, x);
        }

        public static final void putFloatVolatile(Object o, long offset, float x) {
            UNSAFE.putFloatVolatile(o, offset, x);
        }

        public static final void putFloat(Object o, long offset, float x) {
            UNSAFE.putFloat(o, offset, x);
        }

        public static final void putDoubleVolatile(Object o, long offset, double x) {
            UNSAFE.putDoubleVolatile(o, offset, x);
        }

        private static final int arrayBaseOffset(Class<?> ac) {
            return UNSAFE.arrayBaseOffset(ac);
        }

        private static final int arrayIndexScale(Class<?> ac) {
            return UNSAFE.arrayIndexScale(ac);
        }

        public static final void putInt(Object o, long offset, int x) {
            UNSAFE.putInt(o, offset, x);
        }

        private static final int pageSize() {
            return UNSAFE.pageSize();
        }

        private static final int addressSize() {
            return UNSAFE.addressSize();
        }

        public static final long getAddress(long address) {
            return UNSAFE.getAddress(address);
        }

        public static final void putAddress(long address, long value) {
            UNSAFE.putAddress(address, value);
        }

        private static final short getShort(long address) {
            return UNSAFE.getShort(address);
        }

        public static final void putShort(long address, short value) {
            UNSAFE.putShort(address, value);
        }

        private static final byte getByte(long address) {
            return UNSAFE.getByte(address);
        }

        public static final void putByte(long address, byte value) {
            UNSAFE.putByte(address, value);
        }

        private static final long allocateMemory(long bytes) {
            return UNSAFE.allocateMemory(bytes);
        }

        private static final long reallocateMemory(long address, long bytes) {
            return UNSAFE.reallocateMemory(address, bytes);
        }

        private static final void freeMemory(long address) {
            UNSAFE.freeMemory(address);
        }

        public static final boolean compareAndSwapObject(Object o, long offset, Object expected, Object x) {
            return UNSAFE.compareAndSwapObject(o, offset, expected, x);
        }

        public static final boolean compareAndSwapInt(Object o, long offset, int expected, int x) {
            return UNSAFE.compareAndSwapInt(o, offset, expected, x);
        }

        public static final boolean compareAndSwapLong(Object o, long offset, long expected, long x) {
            return UNSAFE.compareAndSwapLong(o, offset, expected, x);
        }

        public static final void putChar(long address, char value) {
            UNSAFE.putChar(address, value);
        }

        private static final double getDouble(Object o, long offset) {
            return UNSAFE.getDouble(o, offset);
        }

        private static final double getDouble(long address) {
            return UNSAFE.getDouble(address);
        }

        public static final void putDouble(Object o, long offset, double value) {
            UNSAFE.putDouble(o, offset, value);
        }

        public static final void putDouble(long address, double value) {
            UNSAFE.putDouble(address, value);
        }

        private static final void loadFence() {
            UNSAFE.loadFence();
        }

        private static final void storeFence() {
            UNSAFE.storeFence();
        }

        private static final void fullFence() {
            UNSAFE.fullFence();
        }
    }

    private static final class InternalUnsafe {
        private static final jdk.internal.misc.Unsafe UNSAFE;

        static {
            UNSAFE = (jdk.internal.misc.Unsafe) ReflectionUtil.findStaticVarHandle(jdk.internal.misc.Unsafe.class, "theUnsafe", jdk.internal.misc.Unsafe.class).get();
        }

        @SuppressWarnings("unchecked")
        private static final <T> T allocateInstance(Class<?> cls) throws InstantiationException {
            return (T) UNSAFE.allocateInstance(cls);
        }

        private static final void ensureClassInitialized(Class<?> c) {
            UNSAFE.ensureClassInitialized(c);
        }

        private static final boolean shouldBeInitialized(Class<?> c) {
            return UNSAFE.shouldBeInitialized(c);
        }

        private static final long staticFieldOffset(Field f) {
            return UNSAFE.staticFieldOffset(f);
        }

        private static final Object staticFieldBase(Field f) {
            return UNSAFE.staticFieldBase(f);
        }

        private static final long arrayBaseOffset(Class<?> arrayClass) {
            return UNSAFE.arrayBaseOffset(arrayClass);
        }

        private static final int arrayIndexScale(Class<?> arrayClass) {
            return UNSAFE.arrayIndexScale(arrayClass);
        }

        @SuppressWarnings("unchecked")
        private static final <T> T getObjectVolatile(Object o, long offset) {
            return (T) UNSAFE.getReferenceVolatile(o, offset);
        }

        @SuppressWarnings("unchecked")
        private static final <T> T getObject(Object o, long offset) {
            return (T) UNSAFE.getReference(o, offset);
        }

        private static final int getIntVolatile(Object o, long offset) {
            return UNSAFE.getIntVolatile(o, offset);
        }

        private static final boolean getBooleanVolatile(Object o, long offset) {
            return UNSAFE.getBooleanVolatile(o, offset);
        }

        private static final boolean getBoolean(Object o, long offset) {
            return UNSAFE.getBoolean(o, offset);
        }

        private static final long allocateMemory(long bytes) {
            return UNSAFE.allocateMemory(bytes);
        }

        private static final long reallocateMemory(long address, long bytes) {
            return UNSAFE.reallocateMemory(address, bytes);
        }

        private static final void freeMemory(long address) {
            UNSAFE.freeMemory(address);
        }

        @SuppressWarnings("unchecked")
        private static final <T> T getUncompressedObject(long address) {
            return (T) UNSAFE.getUncompressedObject(address);
        }

        private static final byte getByteVolatile(Object o, long offset) {
            return UNSAFE.getByteVolatile(o, offset);
        }

        private static final byte getByte(Object o, long offset) {
            return UNSAFE.getByte(o, offset);
        }

        private static final short getShortVolatile(Object o, long offset) {
            return UNSAFE.getShortVolatile(o, offset);
        }

        private static final short getShort(Object o, long offset) {
            return UNSAFE.getShort(o, offset);
        }

        private static final char getCharVolatile(Object o, long offset) {
            return UNSAFE.getCharVolatile(o, offset);
        }

        private static final char getChar(Object o, long offset) {
            return UNSAFE.getChar(o, offset);
        }

        public static final void putByteVolatile(Object o, long offset, byte x) {
            UNSAFE.putByteVolatile(o, offset, x);
        }

        public static final void putByte(Object o, long offset, byte x) {
            UNSAFE.putByte(o, offset, x);
        }

        public static final void putShortVolatile(Object o, long offset, short x) {
            UNSAFE.putShortVolatile(o, offset, x);
        }

        public static final void putShort(Object o, long offset, short x) {
            UNSAFE.putShort(o, offset, x);
        }

        public static final void putCharVolatile(Object o, long offset, char x) {
            UNSAFE.putCharVolatile(o, offset, x);
        }

        public static final void putChar(Object o, long offset, char x) {
            UNSAFE.putChar(o, offset, x);
        }

        public static final void putBooleanVolatile(Object o, long offset, boolean x) {
            UNSAFE.putBooleanVolatile(o, offset, x);
        }

        public static final void putBoolean(Object o, long offset, boolean x) {
            UNSAFE.putBoolean(o, offset, x);
        }

        private static final int getInt(Object o, long offset) {
            return UNSAFE.getInt(o, offset);
        }

        private static final long getLongVolatile(Object o, long offset) {
            return UNSAFE.getLongVolatile(o, offset);
        }

        private static final long getLong(Object o, long offset) {
            return UNSAFE.getLong(o, offset);
        }

        public static final void putLong(Object o, long offset, long x) {
            UNSAFE.putLong(o, offset, x);
        }

        public static final void putLongVolatile(Object o, long offset, long x) {
            UNSAFE.putLongVolatile(o, offset, x);
        }

        public static final void putInt(Object o, long offset, int x) {
            UNSAFE.putInt(o, offset, x);
        }

        public static final void putReferenceVolatile(Object o, long offset, Object x) {
            UNSAFE.putReferenceVolatile(o, offset, x);
        }

        public static final void putReference(Object o, long offset, Object x) {
            UNSAFE.putReference(o, offset, x);
        }

        public static final void putIntVolatile(Object o, long offset, int x) {
            UNSAFE.putIntVolatile(o, offset, x);
        }

        public static final void putFloatVolatile(Object o, long offset, float x) {
            UNSAFE.putFloatVolatile(o, offset, x);
        }

        public static final void putFloat(Object o, long offset, float x) {
            UNSAFE.putFloat(o, offset, x);
        }

        public static final void putDoubleVolatile(Object o, long offset, double x) {
            UNSAFE.putDoubleVolatile(o, offset, x);
        }

        private static final int pageSize() {
            return UNSAFE.pageSize();
        }

        private static final int addressSize() {
            return UNSAFE.addressSize();
        }

        private static final long objectFieldOffset(Field f) {
            return UNSAFE.objectFieldOffset(f);
        }

        private static final long objectFieldOffset(Class<?> c, String name) {
            return UNSAFE.objectFieldOffset(c, name);
        }

        private static final char getChar(long address) {
            return UNSAFE.getChar(address);
        }

        public static final void putChar(long address, char value) {
            UNSAFE.putChar(address, value);
        }

        private static final double getDouble(Object o, long offset) {
            return UNSAFE.getDouble(o, offset);
        }

        private static final double getDoubleVolatile(Object o, long offset) {
            return UNSAFE.getDoubleVolatile(o, offset);
        }

        private static final float getFloatVolatile(Object o, long offset) {
            return UNSAFE.getFloatVolatile(o, offset);
        }

        private static final float getFloat(Object o, long offset) {
            return UNSAFE.getFloat(o, offset);
        }

        private static final double getDouble(long address) {
            return UNSAFE.getDouble(address);
        }

        public static final void putDouble(Object o, long offset, double value) {
            UNSAFE.putDouble(o, offset, value);
        }

        public static final void putDouble(long address, double value) {
            UNSAFE.putDouble(address, value);
        }

        private static final void loadFence() {
            UNSAFE.loadFence();
        }

        private static final void storeFence() {
            UNSAFE.storeFence();
        }

        private static final void fullFence() {
            UNSAFE.fullFence();
        }
    }
}
