package net.minecraft.lessiertranscen;

import sun.jvm.hotspot.debugger.Address;
import sun.jvm.hotspot.oops.CompressedKlassPointers;

import java.util.ArrayList;
import java.util.Collection;

public final class MemoryUtil {

    private static final ThreadLocal<Long> OOP_SLOT = new ThreadLocal<Long>() {
        @Override
        protected final Long initialValue() {
            return Long.valueOf(Unsafe.allocateMemory(8L));
        }
    };

    @SuppressWarnings("unchecked")
    static final <T> T getObject(Address address) {
        if (address == null) {
            return null;
        }
        long value = Converter.getAddressValue(address);
        if (value == 0L) {
            return null;
        }
        long slot = OOP_SLOT.get().longValue();
        Unsafe.putLong(slot, value);
        return Unsafe.getUncompressedObject(slot);
    }

    @SuppressWarnings("unchecked")
    public static final <T> T getObjectFromOopHandle(long oopPtr) {
        if (oopPtr == 0L) {
            return null;
        }
        if (Unsafe.getLong(oopPtr) == 0L) {
            return null;
        }
        return Unsafe.getUncompressedObject(oopPtr);
    }

    public static final long _narrow_klass_base = CompressedKlassPointers.getBase();
    public static final int _narrow_klass_shift = CompressedKlassPointers.getShift();

    private static final long decodeNarrowKlass(int narrow) {
        return ((long) narrow << _narrow_klass_shift) + _narrow_klass_base;
    }

    private static final int encodeNarrowKlass(long klass) {
        return (int) ((klass - _narrow_klass_base) >> _narrow_klass_shift);
    }

    private static final boolean inRel32Range(long p1, long p2) {
        long diff = p2 - p1;
        return diff >= -0x7FFFFF00L && diff <= 0x7FFFFF00L;
    }

    private static final ProcReader.MemoryMapping findMapping(long address) {
        Collection<ArrayList<ProcReader.MemoryMapping>> list = ProcReader.parseProcMaps().values();
        for (ArrayList<ProcReader.MemoryMapping> mappings : list) {
            for (ProcReader.MemoryMapping mapping : mappings) {
                if (address > Long.parseLong(mapping.addressRangeStart, 16) && address < Long.parseLong(mapping.addressRangeEnd, 16)) {
                    return mapping;
                }
            }
        }
        return null;
    }

    private static final boolean safeAddress(long address) {
        return findMapping(address) != null;
    }
}
