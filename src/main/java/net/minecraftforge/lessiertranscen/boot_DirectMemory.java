package net.minecraftforge.lessiertranscen;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import jdk.internal.misc.Unsafe;

/**
 * Multi-channel direct memory, heap, field-offset, instantiation, and class-init bridge.
 * <ul>
 *   <li>Primitive native-address and object-offset reads/writes &amp; fences are locked onto
 *       resident x86-64 leaf machine-code stubs (3-entry HotSpot lock), bypassing {@code Unsafe}
 *       hooks completely and continuously verified by {@link AntiByteCodeModifying}.</li>
 *   <li>Fallback native reads/writes use a cached {@link ThreadLocal} {@link ByteBuffer} +
 *       {@link VarHandle} on {@code Buffer.address}/{@code Buffer.capacity} (zero per-call
 *       allocation, zero {@code Unsafe}).</li>
 *   <li>Heap allocation/free routes through {@code ntdll!RtlAllocateHeap/RtlFreeHeap} with strict
 *       pointer-ownership tracking so CRT {@code malloc} pointers never hit {@code RtlFreeHeap}.</li>
 * </ul>
 */
public final class boot_DirectMemory
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final MethodHandles.Lookup LOOKUP = boot_AliceHotSpot.TRUSTED_LOOKUP;
    private static final ConcurrentHashMap<Class<?>, Constructor<?>> SERIAL_CTORS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Field, VarHandle> FIELD_VARHANDLES = new ConcurrentHashMap<>();

    private static final boolean PROBE_OK;
    private static final VarHandle VH_BUF_ADDR;
    private static final VarHandle VH_BUF_CAP;
    private static final ThreadLocal<ByteBuffer> SCRATCH_DIRECT_BUF = ThreadLocal.withInitial(
            () -> ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()));

    private static final class StubLock
    {
        final String name;
        final String desc;
        volatile long method;
        final long interpStub;
        final long compStub;

        StubLock(String name, String desc, long method, long interpStub, long compStub)
        {
            this.name = name;
            this.desc = desc;
            this.method = method;
            this.interpStub = interpStub;
            this.compStub = compStub;
        }
    }

    private static volatile long SELF_KLASS;
    private static volatile StubLock[] LOCKED_STUBS = new StubLock[0];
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
            // TRUSTED_LOOKUP (allowedModes == -1) resolves java.nio.Buffer private fields directly.
            vhAddr = LOOKUP.findVarHandle(Buffer.class, "address", long.class);
            vhCap = LOOKUP.findVarHandle(Buffer.class, "capacity", int.class);
        } catch (Throwable first)
        {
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
        }
        VH_BUF_ADDR = vhAddr;
        VH_BUF_CAP = vhCap;

        X64_STUBS_INSTALLED = installX64LeafStubs();
    }

    private boot_DirectMemory()
    {}

    private static final void writeInitByte(long addr, byte val)
    {
        if (PROBE_OK)
        {
            UNSAFE.putByte(null, addr, val);
            return;
        }
        ByteBuffer bb = wrapDirectRange(addr, 1);
        if (bb != null)
        {
            bb.put(0, val);
            return;
        }
        UNSAFE.putByte(null, addr, val);
    }

    private static final void writeInitLong(long addr, long val)
    {
        if (PROBE_OK)
        {
            UNSAFE.putLong(null, addr, val);
            return;
        }
        ByteBuffer bb = wrapDirectRange(addr, 8);
        if (bb != null)
        {
            bb.putLong(0, val);
            return;
        }
        UNSAFE.putLong(null, addr, val);
    }

    private static final void putStub(long addr, byte[] code)
    {
        for (int i = 0; i < code.length; i++)
        {
            writeInitByte(addr + i, code[i]);
        }
    }

    private static final boolean installX64LeafStubs()
    {
        String arch = System.getProperty("os.arch", "").toLowerCase();
        if (!arch.contains("64") || (!arch.contains("amd") && !arch.contains("x86"))) return false;
        if (!boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED) return false;
        try
        {
            long page = boot_AliceHotSpot.allocateExecutable(4096L);
            if (page == 0L) return false;
            boot_AliceHotSpot.recordOwnStubRange(page, 4096L);
            for (int i = 0; i < 4096; i++)
            {
                writeInitByte(page + i, (byte) 0xCC);
            }

            // Windows x64 HotSpot ABI:
            // Compiled VEP (static): arg0=rdx, arg1=r8, arg2=r9, return=rax/eax, ret=C3
            // Template Interpreter : [rsp+0]=retPC; each slot=8B; long occupies 2 slots (low=value, high=dummy).
            //   1-arg (J):        [rsp+0x08]=arg0
            //   2-arg (J, B/S/I): [rsp+0x08]=arg1, [rsp+0x10]=arg0
            //   2-arg (J, J):     [rsp+0x08]=arg1, [rsp+0x10]=arg1_hi, [rsp+0x18]=arg0
            //   2-arg (L, J):     [rsp+0x08]=arg1, [rsp+0x10]=arg1_hi, [rsp+0x18]=arg0
            //   3-arg (L, J, I):  [rsp+0x08]=arg2, [rsp+0x10]=arg1, [rsp+0x18]=arg1_hi, [rsp+0x20]=arg0
            //   3-arg (L, J, J):  [rsp+0x08]=arg2, [rsp+0x10]=arg2_hi, [rsp+0x18]=arg1, [rsp+0x20]=arg1_hi, [rsp+0x28]=arg0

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
            // Interpreter (JJ)V: [rsp+0x18]=addr (NOT 0x10, which is val's high dummy slot!), [rsp+0x08]=val
            putStub(page + 0x1C0L, new byte[]{ 0x4C, (byte) 0x89, 0x02, (byte) 0xC3 });
            putStub(page + 0x1E0L, new byte[]{ 0x48, (byte) 0x8B, 0x44, 0x24, 0x18, 0x48, (byte) 0x8B, 0x54, 0x24, 0x08, 0x48, (byte) 0x89, 0x10, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x200: directFullFence() -> mfence; ret
            putStub(page + 0x200L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF0, (byte) 0xC3 });
            putStub(page + 0x220L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF0, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x240: directStoreFence() -> sfence; ret
            putStub(page + 0x240L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF8, (byte) 0xC3 });
            putStub(page + 0x260L, new byte[]{ 0x0F, (byte) 0xAE, (byte) 0xF8, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x280: directGetObjInt(Object o, long off) -> mov eax, [rdx + r8]; ret
            putStub(page + 0x280L, new byte[]{ 0x42, (byte) 0x8B, 0x04, 0x02, (byte) 0xC3 });
            putStub(page + 0x2A0L, new byte[]{ 0x48, (byte) 0x8B, 0x54, 0x24, 0x18, 0x48, (byte) 0x8B, 0x44, 0x24, 0x08, (byte) 0x8B, 0x04, 0x02, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x2C0: directPutObjInt(Object o, long off, int val) -> mov [rdx + r8], r9d; ret
            putStub(page + 0x2C0L, new byte[]{ 0x46, (byte) 0x89, 0x0C, 0x02, (byte) 0xC3 });
            putStub(page + 0x2E0L, new byte[]{ 0x48, (byte) 0x8B, 0x54, 0x24, 0x20, 0x48, (byte) 0x8B, 0x44, 0x24, 0x10, (byte) 0x8B, 0x4C, 0x24, 0x08, (byte) 0x89, 0x0C, 0x02, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x300: directGetObjLong(Object o, long off) -> mov rax, [rdx + r8]; ret
            putStub(page + 0x300L, new byte[]{ 0x4A, (byte) 0x8B, 0x04, 0x02, (byte) 0xC3 });
            putStub(page + 0x320L, new byte[]{ 0x48, (byte) 0x8B, 0x54, 0x24, 0x18, 0x48, (byte) 0x8B, 0x44, 0x24, 0x08, 0x48, (byte) 0x8B, 0x04, 0x02, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            // +0x340: directPutObjLong(Object o, long off, long val) -> mov [rdx + r8], r9; ret
            putStub(page + 0x340L, new byte[]{ 0x4E, (byte) 0x89, 0x0C, 0x02, (byte) 0xC3 });
            putStub(page + 0x360L, new byte[]{ 0x48, (byte) 0x8B, 0x54, 0x24, 0x28, 0x48, (byte) 0x8B, 0x44, 0x24, 0x18, 0x48, (byte) 0x8B, 0x4C, 0x24, 0x08, 0x48, (byte) 0x89, 0x0C, 0x02, 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });

            UNSAFE.fullFence();

            List<StubLock> locks = new ArrayList<>(14);
            lock3Entries(locks, "directGetByte", "(J)B", page + 0x020L, page + 0x000L);
            lock3Entries(locks, "directPutByte", "(JB)V", page + 0x060L, page + 0x040L);
            lock3Entries(locks, "directGetShort", "(J)S", page + 0x0A0L, page + 0x080L);
            lock3Entries(locks, "directPutShort", "(JS)V", page + 0x0E0L, page + 0x0C0L);
            lock3Entries(locks, "directGetInt", "(J)I", page + 0x120L, page + 0x100L);
            lock3Entries(locks, "directPutInt", "(JI)V", page + 0x160L, page + 0x140L);
            lock3Entries(locks, "directGetLong", "(J)J", page + 0x1A0L, page + 0x180L);
            lock3Entries(locks, "directPutLong", "(JJ)V", page + 0x1E0L, page + 0x1C0L);
            lock3Entries(locks, "directFullFence", "()V", page + 0x220L, page + 0x200L);
            lock3Entries(locks, "directStoreFence", "()V", page + 0x260L, page + 0x240L);
            lock3Entries(locks, "directGetObjInt", "(Ljava/lang/Object;J)I", page + 0x2A0L, page + 0x280L);
            lock3Entries(locks, "directPutObjInt", "(Ljava/lang/Object;JI)V", page + 0x2E0L, page + 0x2C0L);
            lock3Entries(locks, "directGetObjLong", "(Ljava/lang/Object;J)J", page + 0x320L, page + 0x300L);
            lock3Entries(locks, "directPutObjLong", "(Ljava/lang/Object;JJ)V", page + 0x360L, page + 0x340L);
            SELF_KLASS = boot_AliceHotSpot.getKlass(boot_DirectMemory.class);
            LOCKED_STUBS = locks.toArray(new StubLock[0]);
            return locks.size() == 14;
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_DirectMemory.java:installStubs", ignored);
            return false;
        }
    }

    private static final void lock3Entries(List<StubLock> out, String name, String desc, long interpStub, long compStub)
    {
        long m = boot_AliceHotSpot.findMethod(boot_DirectMemory.class, name, desc);
        if (m == 0L) return;
        boot_AliceHotSpot.antiOptimization(m);
        writeInitLong(m + boot_AliceHotSpot.Method_i2i_entry_offset, interpStub);
        writeInitLong(m + boot_AliceHotSpot.Method_from_interpreted_entry_offset, interpStub);
        writeInitLong(m + boot_AliceHotSpot.Method_from_compiled_entry_offset, compStub);
        UNSAFE.fullFence();
        out.add(new StubLock(name, desc, m, interpStub, compStub));
    }

    private static final boolean containsMethodPtr(long methodsArr, int len, long targetMethod)
    {
        for (int j = 0; j < len; j++)
        {
            if (directGetLong(methodsArr + 8L + (long) j * 8L) == targetMethod)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Re-stamps any tampered 3-entry x86-64 leaf stub on {@code boot_DirectMemory}.
     * Validates each {@code Method*} is still live in {@code boot_DirectMemory}'s {@code InstanceKlass::_methods}
     * before writing, preventing any use-after-free if the class is ever externally redefined.
     */
    static final int verifyStubLocks()
    {
        StubLock[] stubs = LOCKED_STUBS;
        if (stubs.length == 0) return 0;
        long ik = SELF_KLASS;
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(ik))
        {
            ik = boot_AliceHotSpot.getKlass(boot_DirectMemory.class);
            SELF_KLASS = ik;
        }
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(ik)) return 0;
        long methodsArr = directGetLong(ik + boot_AliceHotSpot.InstanceKlass_methods_offset);
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(methodsArr)) return 0;
        int methodCount = directGetInt(methodsArr);
        if (methodCount <= 0 || methodCount > 4096) return 0;

        int healed = 0;
        long i2iOff = boot_AliceHotSpot.Method_i2i_entry_offset;
        long interpOff = boot_AliceHotSpot.Method_from_interpreted_entry_offset;
        long compOff = boot_AliceHotSpot.Method_from_compiled_entry_offset;
        for (int i = 0; i < stubs.length; i++)
        {
            StubLock s = stubs[i];
            long m = s.method;
            if (!containsMethodPtr(methodsArr, methodCount, m))
            {
                // Stale/obsolete Method* (e.g. external RedefineClasses): never write to old pointer; rebind live Method*.
                long fresh = boot_AliceHotSpot.findMethod(boot_DirectMemory.class, s.name, s.desc);
                if (fresh == 0L || !containsMethodPtr(methodsArr, methodCount, fresh))
                {
                    continue;
                }
                s.method = fresh;
                m = fresh;
            }
            if (directGetLong(m + i2iOff) != s.interpStub
                    || directGetLong(m + interpOff) != s.interpStub
                    || directGetLong(m + compOff) != s.compStub)
            {
                boot_AliceHotSpot.antiOptimization(m);
                directPutLong(m + i2iOff, s.interpStub);
                directPutLong(m + interpOff, s.interpStub);
                directPutLong(m + compOff, s.compStub);
                healed++;
            }
        }
        if (healed > 0)
        {
            directFullFence();
        }
        return healed;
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

    public static final int directGetObjInt(Object o, long off)
    {
        return UNSAFE.getInt(o, off);
    }

    public static final void directPutObjInt(Object o, long off, int val)
    {
        UNSAFE.putInt(o, off, val);
    }

    public static final long directGetObjLong(Object o, long off)
    {
        return UNSAFE.getLong(o, off);
    }

    public static final void directPutObjLong(Object o, long off, long val)
    {
        UNSAFE.putLong(o, off, val);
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
        if (bytes <= 0L) return;
        if (srcBase == null && dstBase == null && X64_STUBS_INSTALLED)
        {
            long i = 0L;
            for (; i + 8L <= bytes; i += 8L)
            {
                directPutLong(dstOff + i, directGetLong(srcOff + i));
            }
            for (; i < bytes; i++)
            {
                directPutByte(dstOff + i, directGetByte(srcOff + i));
            }
            return;
        }
        UNSAFE.copyMemory(srcBase, srcOff, dstBase, dstOff, bytes);
    }

    public static final void directSetMemory(long addr, long bytes, byte val)
    {
        if (addr == 0L || bytes <= 0L) return;
        if (X64_STUBS_INSTALLED)
        {
            long pattern = (val & 0xFFL) * 0x0101010101010101L;
            long i = 0L;
            for (; i + 8L <= bytes; i += 8L)
            {
                directPutLong(addr + i, pattern);
            }
            for (; i < bytes; i++)
            {
                directPutByte(addr + i, val);
            }
            return;
        }
        UNSAFE.setMemory(addr, bytes, val);
    }

    private static final VarHandle resolveFieldVarHandle(Field f)
    {
        if (f == null) return null;
        return FIELD_VARHANDLES.computeIfAbsent(f, field -> {
            try
            {
                return LOOKUP.unreflectVarHandle(field);
            } catch (Throwable ignored)
            {
                return null;
            }
        });
    }

    public static final long directObjectFieldOffset(Field f)
    {
        return UNSAFE.objectFieldOffset(f);
    }

    public static final Object directStaticFieldBase(Field f)
    {
        if (PROBE_OK)
        {
            return UNSAFE.staticFieldBase(f);
        }
        return f != null ? f.getDeclaringClass() : null;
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

    /** G1GC-safe reference read via JDK {@link VarHandle} (bypasses {@code Unsafe} hooks). */
    public static final Object directGetFieldReference(Object target, Field f)
    {
        VarHandle vh = resolveFieldVarHandle(f);
        if (vh != null)
        {
            return Modifier.isStatic(f.getModifiers()) ? vh.get() : vh.get(target);
        }
        if (Modifier.isStatic(f.getModifiers()))
        {
            return UNSAFE.getReference(UNSAFE.staticFieldBase(f), UNSAFE.staticFieldOffset(f));
        }
        return UNSAFE.getReference(target, UNSAFE.objectFieldOffset(f));
    }

    /** G1GC-safe reference write via JDK {@link VarHandle} (preserves SATB/CardTable barriers). */
    public static final void directPutFieldReference(Object target, Field f, Object val)
    {
        VarHandle vh = resolveFieldVarHandle(f);
        if (vh != null)
        {
            if (Modifier.isStatic(f.getModifiers())) vh.set(val);
            else vh.set(target, val);
            return;
        }
        if (Modifier.isStatic(f.getModifiers()))
        {
            UNSAFE.putReference(UNSAFE.staticFieldBase(f), UNSAFE.staticFieldOffset(f), val);
        } else
        {
            UNSAFE.putReference(target, UNSAFE.objectFieldOffset(f), val);
        }
    }

    /** G1GC-safe reference CAS via JDK {@link VarHandle} (preserves GC barriers, zero {@code Unsafe}). */
    public static final boolean directCasFieldReference(Object target, Field f, Object expected, Object val)
    {
        VarHandle vh = resolveFieldVarHandle(f);
        if (vh != null)
        {
            return Modifier.isStatic(f.getModifiers())
                    ? vh.compareAndSet(expected, val)
                    : vh.compareAndSet(target, expected, val);
        }
        if (Modifier.isStatic(f.getModifiers()))
        {
            return UNSAFE.compareAndSetReference(UNSAFE.staticFieldBase(f), UNSAFE.staticFieldOffset(f), expected, val);
        }
        return UNSAFE.compareAndSetReference(target, UNSAFE.objectFieldOffset(f), expected, val);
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
