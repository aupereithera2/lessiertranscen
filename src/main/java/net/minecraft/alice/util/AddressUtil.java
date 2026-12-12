package net.minecraft.alice.util;

import net.minecraft.alice.exception.BadEnvironment;
import sun.jvm.hotspot.oops.CompressedOops;
import sun.jvm.hotspot.oops.InstanceKlass;
import sun.jvm.hotspot.oops.Metadata;
import sun.jvm.hotspot.oops.Method;
import sun.jvm.hotspot.runtime.VM;
import sun.jvm.hotspot.utilities.MethodArray;

import java.util.List;

import static net.minecraft.alice.HSDB.typeDataBase;

public final class AddressUtil {

    private static final void checkNull(long address) {
        if (address == 0) {
            throw new NullPointerException();
        }
    }

    private static final void checkNull(long... addresses) {
        for (long address : addresses) {
            checkNull(address);
        }
    }

    private static final long getObjAddress(Object object) {
        if (object == null) {
            return 0L;
        } else {
            Object[] array = new Object[]{object};
            long baseOffset = Unsafe.arrayBaseOffset(Object[].class);
            int referenceSize = Unsafe.arrayIndexScale(Object[].class);
            long location;
            switch (referenceSize) {
                case 4:
                    location = decodeNarrowOop(Unsafe.getInt(array, baseOffset));
                    break;
                case 8:
                    location = Unsafe.getLong(array, baseOffset);
                    break;
                default:
                    throw new BadEnvironment("unsupported reference size: " + referenceSize);
            }
            return location;
        }
    }

    public static final long _narrow_oop_base = CompressedOops.getBase();
    public static final int _narrow_oop_shift = CompressedOops.getShift();

    private static final long decodeNarrowOop(int narrow) {
        return ((narrow & 0xffffffffL) << _narrow_oop_shift) + _narrow_oop_base;
    }

    private static final long align_page(long address) {
        return address & -Unsafe.PAGE_SIZE;
    }

    private static final long align(long address, long bound) {
        return (address + bound - 1) & ~(bound - 1);
    }

    private static final long align(long address) {
        return align(address, Unsafe.ADDRESS_SIZE);
    }

    public static final long klass_offset;
    public static final long oopSize;

    static {
        oopSize = VM.getVM().getOopSize();
        klass_offset = typeDataBase.lookupType("java_lang_Class").getCIntegerField("_klass_offset").getValue();
    }

    static final long getKlassAddress(Class<?> cls) {
        return oopSize == 8 ? Unsafe.getLong(cls, klass_offset) : Unsafe.getInt(cls, klass_offset) & 0xffffffffL;
    }

    private static final long getMethodAddress(MethodInfo methodInfo) {
        InstanceKlass klass = ClassUtil.getKlass(methodInfo.holder);
        @SuppressWarnings("unchecked")
        List<Method> methods = klass.getImmediateMethods();
        for (Method method : methods) {
            if (method.getName().asString().equals(methodInfo.name) && method.getSignature().asString().equals(methodInfo.descriptor)) {
                return Converter.getAddressValue(method.getAddress());
            }
        }
        return 0;
    }

    private static final long method_dataFieldOffset;

    static {
        method_dataFieldOffset = typeDataBase.lookupType("Array<Method*>").getField("_data").getOffset();
    }

    private static final long getPointer2Method(MethodInfo methodInfo) {
        InstanceKlass klass = ClassUtil.getKlass(methodInfo.holder);
        MethodArray methods = klass.getMethods();
        long start = Converter.getAddressValue(methods.getAddress());
        long offset = methods.getElemType().getSize();
        for (int i = 0; i < methods.length(); i++) {
            long p = start + method_dataFieldOffset + i * offset;
            long m = Unsafe.getAddress(start + method_dataFieldOffset + i * offset);
            Method method = (Method) Metadata.instantiateWrapperFor(Converter.toAddress(m));
            if (method.getName().asString().equals(methodInfo.name) && method.getSignature().asString().equals(methodInfo.descriptor)) {
                return p;
            }
        }
        return 0;
    }
}
