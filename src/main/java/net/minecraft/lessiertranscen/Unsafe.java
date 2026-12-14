package net.minecraft.lessiertranscen;

import java.lang.reflect.Field;

public final class Unsafe {

    static final jdk.internal.misc.Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    public static final int ADDRESS_SIZE = UNSAFE.addressSize();
    public static final int PAGE_SIZE = UNSAFE.pageSize();

    static {
        if (ADDRESS_SIZE == 4) {
            throw new BadEnvironment("32bit isn't supported!");
        } else if (ADDRESS_SIZE != 8) {
            throw new BadEnvironment("Unsupported address size: " + ADDRESS_SIZE);
        }
    }

    private Unsafe() {
    }

    @SuppressWarnings("unchecked")
    static final <T> T allocateInstance(Class<T> cls) {
        try {
            return (T) UNSAFE.allocateInstance(cls);
        } catch (InstantiationException e) {
            throw new RuntimeException(e);
        }
    }

    static final void ensureClassInitialized(Class<?> cls) {
        UNSAFE.ensureClassInitialized(cls);
    }

    static final long staticFieldOffset(Field f) {
        return UNSAFE.staticFieldOffset(f);
    }

    static final long objectFieldOffset(Field f) {
        return UNSAFE.objectFieldOffset(f);
    }

    static final Object staticFieldBase(Field f) {
        return UNSAFE.staticFieldBase(f);
    }

    @SuppressWarnings("unchecked")
    static final <T> T getObjectVolatile(Object o, long offset) {
        return (T) UNSAFE.getReferenceVolatile(o, offset);
    }

    @SuppressWarnings("unchecked")
    static final <T> T getObject(Object o, long offset) {
        return (T) UNSAFE.getReference(o, offset);
    }

    static final void putObject(Object o, long offset, Object x) {
        UNSAFE.putReference(o, offset, x);
    }

    static final int getInt(Object o, long offset) {
        return UNSAFE.getInt(o, offset);
    }

    static final int getInt(long address) {
        return UNSAFE.getInt(null, address);
    }

    static final void putInt(Object o, long offset, int x) {
        UNSAFE.putInt(o, offset, x);
    }

    static final long getLong(Object o, long offset) {
        return UNSAFE.getLong(o, offset);
    }

    static final long getLong(long address) {
        return UNSAFE.getLong(null, address);
    }

    static final void putLong(long address, long value) {
        UNSAFE.putLong(null, address, value);
    }

    static final long getAddress(long address) {
        return UNSAFE.getLong(null, address);
    }

    static final byte getByte(long address) {
        return UNSAFE.getByte(null, address);
    }

    static final long arrayBaseOffset(Class<?> ac) {
        return UNSAFE.arrayBaseOffset(ac);
    }

    static final int arrayIndexScale(Class<?> ac) {
        return UNSAFE.arrayIndexScale(ac);
    }

    static final long allocateMemory(long bytes) {
        return UNSAFE.allocateMemory(bytes);
    }

    @SuppressWarnings("unchecked")
    static final <T> T getUncompressedObject(long address) {
        return (T) UNSAFE.getUncompressedObject(address);
    }

    public static final byte[] readBytes(long address, long numBytes) {
        if (address == 0L) {
            throw new IllegalArgumentException("null address");
        }
        int len = Math.toIntExact(numBytes);
        byte[] bytes = new byte[len];
        for (int i = 0; i < len; i++) {
            bytes[i] = UNSAFE.getByte(null, address + i);
        }
        return bytes;
    }
}
