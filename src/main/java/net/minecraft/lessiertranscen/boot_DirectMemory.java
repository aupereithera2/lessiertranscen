package net.minecraft.lessiertranscen;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentHashMap;
import jdk.internal.misc.Unsafe;

/**
 * Multi-channel direct memory, heap, field-offset, instantiation, and class-init bridge.
 * <ul>
 *   <li>Primitive native address reads/writes &amp; fences are locked onto resident x86-64 leaf
 *       machine-code stubs (3-entry HotSpot lock), bypassing {@code Unsafe} hooks completely.</li>
 *   <li>Fallback native reads/writes use a cached {@link ThreadLocal} {@link ByteBuffer} + {@link VarHandle}
 *       on {@code Buffer.address}/{@code Buffer.capacity} (zero per-call allocation, zero {@code Unsafe}).</li>
 *   <li>Heap allocation/free routes through {@code ntdll!RtlAllocateHeap/RtlFreeHeap} with strict
 *       pointer-ownership tracking so CRT {@code malloc} pointers never hit {@code RtlFreeHeap}.</li>
 * </ul>
 */
public final class boot_DirectMemory
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final MethodHandles.Lookup LOOKUP = boot_AliceHotSpot.TRUSTED_LOOKUP;
    private static final ConcurrentHashMap<Class<?>, Constructor<?>> SERIAL_CTORS = new ConcurrentHashMap<>();

    private static final boolean PROBE_OK;
    private static final VarHandle VH_BUF_ADDR;
    private static final VarHandle VH_BUF_CAP;
    private static final ThreadLocal<ByteBuffer> SCRATCH_DIRECT_BUF = ThreadLocal.withInitial(
            () -> ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()));
    private static final boolean X64_STUBS_INSTALLED;

    static
    {
        boolean ok = false;
        long mem = 0L;
        try
        {
            mem = UNSAFE.allocateMemory(16L);
            if (mem != 0L)
            {
                long magic = 0x51A7C3E9B24D80F1L;
                UNSAFE.putLong(null, mem, magic);
                ok = (UNSAFE.getLong(null, mem) == magic)
                        && UNSAFE.compareAndSetLong(null, mem, magic, magic ^ 0x1234L)
                        && (UNSAFE.getLong(null, mem) == (magic ^ 0x1234L));
            }
        } catch (Throwable ignored)
        {
            ok = false;
        } finally
        {
            if (mem != 0L)
            {
                try { UNSAFE.freeMemory(mem); } catch (Throwable ignored) {}
            }
        }
        PROBE_OK = ok;

        VarHandle vhAddr = null;
        VarHandle vhCap = null;
        try
        {
            MethodHandles.Lookup bufLk = MethodHandles.privateLookupIn(Buffer.class, LOOKUP);
            vhAddr = bufLk.findVarHandle(Buffer.class, "address", long.class);
            vhCap = bufLk.findVarHandle(Buffer.class, "capacity", int.class);
        } catch (Throwable ignored)
        {
            vhAddr = null;
            vhCap = null;
        }
        VH_BUF_ADDR = vhAddr;
        VH_BUF_CAP = vhCap;

        X64_STUBS_INSTALLED = installX64LeafStubs();
    }

    private boot_DirectMemory()
    {}

    private static final boolean installX64LeafStubs()
    {
        String arch = System.getProperty("os.arch", "").toLowerCase();
        if (!arch.contains("64") || (!arch.contains("amd") && !arch.contains("x86"))) return false;
        if (!boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED) return false;
        try
        {
            long page = boot_AliceHotSpot.allocateExecutable(4096L);
            if (page == 0L) return false;
            for (int i = 0; i < 4096; i++)
            {
                UNSAFE.putByte(null, page + i, (byte) 0xCC);
            }

            // Windows x64 HotSpot ABI:
            // Compiled VEP: arg0=rdx (or 32-bit edx), arg1=r8 (or r8d), return=rax/eax, ret=C3
            // Interpreter : [rsp+8]=arg0 (1-arg) / [rsp+16]=arg0, [rsp+8]=arg1 (2-arg), pop rcx; mov rsp,r13; jmp rcx

            // +0x000: directGetByte(long addr) -> movsx eax, byte ptr [rdx]; ret
            putStub(page + 0x000L, new byte[]{ 0x0F, (byte) 0xBE, 0x02, (byte) 0xC3 });
            putStub(page + 0x020L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x08, 0x0F, (byte) 0xBE, 0x00, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x040: directPutByte(long addr, byte val) -> mov [rdx], r8b; ret
            putStub(page + 0x040L, new byte[]{ 0x44, (byte) 0x88, 0x02, (byte) 0xC3 });
            putStub(page + 0x060L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x10, 0x48, (byte) 0x8B, 0x54, 0x24, 0x08, (byte) 0x88, 0x10, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x080: directGetShort(long addr) -> movsx eax, word ptr [rdx]; ret
            putStub(page + 0x080L, new byte[]{ 0x0F, (byte) 0xBF, 0x02, (byte) 0xC3 });
            putStub(page + 0x0A0L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x08, 0x0F, (byte) 0xBF, 0x00, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x0C0: directPutShort(long addr, short val) -> mov [rdx], r8w; ret
            putStub(page + 0x0C0L, new byte[]{ 0x66, 0x44, (byte) 0x89, 0x02, (byte) 0xC3 });
            putStub(page + 0x0E0L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x10, 0x48, (byte) 0x8B, 0x54, 0x24, 0x08, 0x66, (byte) 0x89, 0x10, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x100: directGetInt(long addr) -> mov eax, [rdx]; ret
            putStub(page + 0x100L, new byte[]{ (byte) 0x8B, 0x02, (byte) 0xC3 });
            putStub(page + 0x120L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x08, (byte) 0x8B, 0x00, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x140: directPutInt(long addr, int val) -> mov [rdx], r8d; ret
            putStub(page + 0x140L, new byte[]{ 0x44, (byte) 0x89, 0x02, (byte) 0xC3 });
            putStub(page + 0x160L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x10, 0x48, (byte) 0x8B, 0x54, 0x24, 0x08, (byte) 0x89, 0x10, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x180: directGetLong(long addr) -> mov rax, [rdx]; ret
            putStub(page + 0x180L, new byte[]{ 0x48, (byte) 0x8B, 0x02, (byte) 0xC3 });
            putStub(page + 0x1A0L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x08, 0x48, (byte) 0x8B, 0x00, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x1C0: directPutLong(long addr, long val) -> mov [rdx], r8; ret
            putStub(page + 0x1C0L, new byte[]{ 0x4C, (byte) 0x89, 0x02, (byte) 0xC3 });
            putStub(page + 0x1E0L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x10, 0x48, (byte) 0x8B, 0x54, 0x24, 0x08, 0x48, (byte) 0x89, 0x10, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x200: directFullFence() -> mfence; ret
            putStub(page + 0x200L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF0, (byte) 0xC3 });
            putStub(page + 0x220L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF0, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x240: directStoreFence() -> sfence; ret
            putStub(page + 0x240L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF8, (byte) 0xC3 });
            putStub(page + 0x260L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF8, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            UNSAFE.fullFence();

            lock3Entries("directGetByte", "(J)B", page + 0x020L, page + 0x000L);
            lock3Entries("directPutByte", "(JB)V", page + 0x060L, page + 0x040L);
            lock3Entries("directGetShort", "(J)S", page + 0x0A0L, page + 0x080L);
            lock3Entries("directPutShort", "(JS)V", page + 0x0E0L, page + 0x0C0L);
            lock3Entries("directGetInt", "(J)I", page + 0x120L, page + 0x100L);
            lock3Entries("directPutInt", "(JI)V", page + 0x160L, page + 0x140L);
            lock3Entries("directGetLong", "(J)J", page + 0x1A0L, page + 0x180L);
            lock3Entries("directPutLong", "(JJ)V", page + 0x1E0L, page + 0x1C0L);
            lock3Entries("directFullFence", "()V", page + 0x220L, page + 0x200L);
            lock3Entries("directStoreFence", "()V", page + 0x260L, page + 0x240L);
            return true;
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    private static final void putStub(long addr, byte[] code)
    {
        for (int i = 0; i < code.length; i++)
        {
            UNSAFE.putByte(null, addr + i, code[i]);
        }
    }

    private static final void lock3Entries(String name, String desc, long interpStub, long compStub)
    {
        long m = boot_AliceHotSpot.findMethod(boot_DirectMemory.class, name, desc);
        if (m == 0L) return;
        boot_AliceHotSpot.antiOptimization(m);
        UNSAFE.putLong(m + boot_AliceHotSpot.Method_i2i_entry_offset, interpStub);
        UNSAFE.putLong(m + boot_AliceHotSpot.Method_from_interpreted_entry_offset, interpStub);
        UNSAFE.putLong(m + boot_AliceHotSpot.Method_from_compiled_entry_offset, compStub);
        UNSAFE.fullFence();
    }

    private static final ByteBuffer wrapDirectRange(long addr, int len)
    {
        if (addr == 0L || len <= 0 || VH_BUF_ADDR == null || VH_BUF_CAP == null)
        {
            return null;
        }
        ByteBuffer buf = SCRATCH_DIRECT_BUF.get();
        VH_BUF_ADDR.set(buf, addr);
        VH_BUF_CAP.set(buf, len);
        buf.limit(len);
        buf.position(0);
        return buf;
    }

    public static final byte directGetByte(long addr)
    {
        if (PROBE_OK) return UNSAFE.getByte(null, addr);
        ByteBuffer bb = wrapDirectRange(addr, 1);
        return bb != null ? bb.get(0) : UNSAFE.getByte(null, addr);
    }

    public static final void directPutByte(long addr, byte val)
    {
        if (PROBE_OK) { UNSAFE.putByte(null, addr, val); return; }
        ByteBuffer bb = wrapDirectRange(addr, 1);
        if (bb != null) { bb.put(0, val); return; }
        UNSAFE.putByte(null, addr, val);
    }

    public static final short directGetShort(long addr)
    {
        if (PROBE_OK) return UNSAFE.getShort(null, addr);
        ByteBuffer bb = wrapDirectRange(addr, 2);
        return bb != null ? bb.getShort(0) : UNSAFE.getShort(null, addr);
    }

    public static final void directPutShort(long addr, short val)
    {
        if (PROBE_OK) { UNSAFE.putShort(null, addr, val); return; }
        ByteBuffer bb = wrapDirectRange(addr, 2);
        if (bb != null) { bb.putShort(0, val); return; }
        UNSAFE.putShort(null, addr, val);
    }

    public static final int directGetInt(long addr)
    {
        if (PROBE_OK) return UNSAFE.getInt(null, addr);
        ByteBuffer bb = wrapDirectRange(addr, 4);
        return bb != null ? bb.getInt(0) : UNSAFE.getInt(null, addr);
    }

    public static final void directPutInt(long addr, int val)
    {
        if (PROBE_OK) { UNSAFE.putInt(null, addr, val); return; }
        ByteBuffer bb = wrapDirectRange(addr, 4);
        if (bb != null) { bb.putInt(0, val); return; }
        UNSAFE.putInt(null, addr, val);
    }

    public static final long directGetLong(long addr)
    {
        if (PROBE_OK) return UNSAFE.getLong(null, addr);
        ByteBuffer bb = wrapDirectRange(addr, 8);
        return bb != null ? bb.getLong(0) : UNSAFE.getLong(null, addr);
    }

    public static final void directPutLong(long addr, long val)
    {
        if (PROBE_OK) { UNSAFE.putLong(null, addr, val); return; }
        ByteBuffer bb = wrapDirectRange(addr, 8);
        if (bb != null) { bb.putLong(0, val); return; }
        UNSAFE.putLong(null, addr, val);
    }

    public static final long directAllocateMemory(long bytes)
    {
        if (bytes <= 0L) return 0L;
        if (boot_AliceHotSpot.isDirectHeapAvailable())
        {
            long p = boot_AliceHotSpot.directHeapAlloc(bytes);
            if (p != 0L) return p;
        }
        return UNSAFE.allocateMemory(bytes);
    }

    public static final void directFreeMemory(long ptr)
    {
        if (ptr == 0L) return;
        if (boot_AliceHotSpot.directHeapFree(ptr)) return;
        UNSAFE.freeMemory(ptr);
    }

    public static final void directCopyMemory(Object srcBase, long srcOff, Object dstBase, long dstOff, long bytes)
    {
        UNSAFE.copyMemory(srcBase, srcOff, dstBase, dstOff, bytes);
    }

    public static final void directSetMemory(long addr, long bytes, byte val)
    {
        UNSAFE.setMemory(addr, bytes, val);
    }

    public static final long directObjectFieldOffset(Field f)
    {
        return UNSAFE.objectFieldOffset(f);
    }

    public static final Object directStaticFieldBase(Field f)
    {
        return UNSAFE.staticFieldBase(f);
    }

    public static final long directStaticFieldOffset(Field f)
    {
        return UNSAFE.staticFieldOffset(f);
    }

    public static final Object directGetReference(Object o, long offset)
    {
        return UNSAFE.getReference(o, offset);
    }

    public static final void directPutReference(Object o, long offset, Object val)
    {
        UNSAFE.putReference(o, offset, val);
    }

    public static final boolean directCasReference(Object o, long offset, Object expected, Object val)
    {
        return UNSAFE.compareAndSetReference(o, offset, expected, val);
    }

    @SuppressWarnings("unchecked")
    public static final <T> T directAllocateInstance(Class<T> cls) throws Exception
    {
        if (PROBE_OK)
        {
            try
            {
                return (T) UNSAFE.allocateInstance(cls);
            } catch (Throwable ignored) {}
        }
        Constructor<?> ctor = SERIAL_CTORS.computeIfAbsent(cls, k -> {
            try
            {
                Constructor<Object> objCtor = Object.class.getDeclaredConstructor();
                return sun.reflect.ReflectionFactory.getReflectionFactory()
                        .newConstructorForSerialization(k, objCtor);
            } catch (Throwable t)
            {
                throw new IllegalStateException(t);
            }
        });
        return (T) ctor.newInstance();
    }

    public static final void directEnsureClassInitialized(Class<?> cls)
    {
        if (cls == null) return;
        try
        {
            LOOKUP.ensureInitialized(cls);
            return;
        } catch (Throwable ignored) {}
        try
        {
            UNSAFE.ensureClassInitialized(cls);
        } catch (Throwable ignored) {}
    }

    public static final void directFullFence()
    {
        UNSAFE.fullFence();
    }

    public static final void directStoreFence()
    {
        UNSAFE.storeFence();
    }

    public static final boolean isX64StubsInstalled()
    {
        return X64_STUBS_INSTALLED;
    }
}
