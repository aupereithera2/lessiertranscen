package net.minecraftforge.lessiertranscen;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Symmetric HotSpot self-defense shield for all own {@code net.minecraftforge.lessiertranscen.*} classes
 * (including hidden entity classes defined via {@link TranscenHiddenEntities}):
 * <ul>
 *   <li><b>Layer 1 (Constant-return methods)</b>: Automatically classifies pure constant-return methods
 *       from clean {@code ConstMethod} bytecode ({@code void}, {@code boolean}, {@code byte/char/short/int},
 *       {@code long}, {@code float}, {@code double}, {@code null}) and locks all three HotSpot
 *       {@code Method*} entry points ({@code _i2i_entry}, {@code _from_interpreted_entry},
 *       {@code _from_compiled_entry}) onto permanent resident x86-64 machine-code stubs.</li>
 *   <li><b>Layer 2 (Complex-logic methods)</b>: Four-way combined integrity guard:
 *       (A) {@code Method::_constMethod} pointer + head bytecode mirror self-heal (respecting HotSpot
 *       quickened opcodes {@code >= 0xCB}), (B) {@code Method::_access_flags} / {@code _flags} anti-sabotage,
 *       (C) live {@code nmethod} ({@code in_use}) + 3-entry anti-hijack + VEP anti-patch, and
 *       (D) {@code InstanceKlass::_methods} array integrity.</li>
 * </ul>
 */
public final class AntiByteCodeModifying
{
    private static final boolean IS_X64;

    static
    {
        String arch = System.getProperty("os.arch", "").toLowerCase();
        IS_X64 = arch.contains("64") && (arch.contains("amd") || arch.contains("x86"));
    }

    private static final long CM_OFF = boot_AliceHotSpot.Method_constMethod_offset;
    private static final long ACC_OFF = boot_AliceHotSpot.Method_access_flags_offset;
    private static final long FLAGS_OFF = boot_AliceHotSpot.Method_flags_offset;
    private static final long I2I_OFF = boot_AliceHotSpot.Method_i2i_entry_offset;
    private static final long COMP_OFF = boot_AliceHotSpot.Method_from_compiled_entry_offset;
    private static final long INTERP_OFF = boot_AliceHotSpot.Method_from_interpreted_entry_offset;
    private static final long CODE_OFF = boot_AliceHotSpot.Method_code_offset;
    private static final long CODE_SIZE_OFF = boot_AliceHotSpot.ConstMethod_code_size_offset;
    private static final long CM_CONST_OFF = boot_AliceHotSpot.ConstMethod_constants_offset;
    private static final long NM_VEP_OFF = boot_AliceHotSpot.nmethod_verified_entry_point_offset;
    private static final long NM_STATE_OFF = boot_AliceHotSpot.nmethod_state_offset;
    private static final int NM_IN_USE = boot_AliceHotSpot.nmethod_in_use_state;
    private static final long CM_METHOD_OFF = boot_AliceHotSpot.CompiledMethod_method_offset;
    private static final long IK_METHODS_OFF = boot_AliceHotSpot.InstanceKlass_methods_offset;
    // HotSpot 17 accessFlags.hpp: JVM_ACC_IS_OLD (0x10000) | JVM_ACC_IS_OBSOLETE (0x20000) | JVM_ACC_IS_DELETED (0x8000)
    // Must be cleared BEFORE restoring InstanceKlass::_methods to original Method* pointers, otherwise
    // SharedRuntime::resolve_static_call retries 100x on is_old() and aborts at sharedRuntime.cpp:1247.
    private static final int JVM_ACC_REDEF_STALE_MASK = 0x00038000;
    private static final long IK_INIT_STATE_OFF = boot_AliceHotSpot.InstanceKlass_init_state_offset;
    private static final int IK_LINKED_STATE = boot_AliceHotSpot.InstanceKlass_linked_state;

    private static final int STD_ACC_MASK = 0xFFFF;
    private static final int ACC_SYNCHRONIZED = Modifier.SYNCHRONIZED;
    private static final int ACC_NATIVE = Modifier.NATIVE;
    private static final int ACC_ABSTRACT = Modifier.ABSTRACT;
    private static final int QUICKENED_OPCODE_START = 0xCB;

    private static final int CONST_TAG_INTEGER = 3;
    private static final int CONST_TAG_FLOAT = 4;

    private static final class ConstantLockRecord
    {
        final long method;
        final long origConstMethod;
        final long bcAddr;
        final int origCodeSize;
        final byte[] origBytecode;
        final long i2iStub;
        final long interpStub;
        final long compStub;

        ConstantLockRecord(
                long method,
                long origConstMethod,
                long bcAddr,
                int origCodeSize,
                byte[] origBytecode,
                long i2iStub,
                long interpStub,
                long compStub)
        {
            this.method = method;
            this.origConstMethod = origConstMethod;
            this.bcAddr = bcAddr;
            this.origCodeSize = origCodeSize;
            this.origBytecode = origBytecode;
            this.i2iStub = i2iStub;
            this.interpStub = interpStub;
            this.compStub = compStub;
        }
    }

    private static final class ComplexGuardRecord
    {
        final long instanceKlass;
        final long method;
        final long origConstMethod;
        final long bcAddr;
        final int origCodeSize;
        final int headLen;
        final int origStdAccessFlags;
        final int origNoJitBits;
        final boolean isClinit;
        final boolean keepDontInline;
        final long origI2iEntry;
        volatile long headWord;
        volatile boolean headSnapshotLinked;
        volatile int noJitHealCount;
        volatile long knownC2iEntry;
        volatile long knownI2cEntry;
        volatile long goodCodePtr;
        volatile long goodCompiledEntry;
        volatile long goodVepWord0;
        volatile long goodVepWord1;
        volatile boolean hasVepSnapshot;

        ComplexGuardRecord(
                long instanceKlass,
                long method,
                long origConstMethod,
                long bcAddr,
                int origCodeSize,
                int headLen,
                long headWord,
                boolean headSnapshotLinked,
                int origStdAccessFlags,
                int origNoJitBits,
                boolean isClinit,
                boolean keepDontInline,
                long origI2iEntry,
                long knownC2iEntry,
                long knownI2cEntry)
        {
            this.instanceKlass = instanceKlass;
            this.method = method;
            this.origConstMethod = origConstMethod;
            this.bcAddr = bcAddr;
            this.origCodeSize = origCodeSize;
            this.headLen = headLen;
            this.headWord = headWord;
            this.headSnapshotLinked = headSnapshotLinked;
            this.origStdAccessFlags = origStdAccessFlags;
            this.origNoJitBits = origNoJitBits;
            this.isClinit = isClinit;
            this.keepDontInline = keepDontInline;
            this.origI2iEntry = origI2iEntry;
            this.knownC2iEntry = knownC2iEntry;
            this.knownI2cEntry = knownI2cEntry;
        }
    }

    private static final class ClassGuardRecord
    {
        final long instanceKlass;
        final long origMethodsArr;
        final long[] origMethods;

        ClassGuardRecord(long instanceKlass, long origMethodsArr, long[] origMethods)
        {
            this.instanceKlass = instanceKlass;
            this.origMethodsArr = origMethodsArr;
            this.origMethods = origMethods;
        }
    }

    private static final Object SHIELD_LOCK = new Object();
    static volatile int GUARDS_REV = 2;
    /** Strong references keep guarded own (including hidden) classes alive in Metaspace. */
    private static final Set<Class<?>> SHIELDED_CLASSES = Collections.synchronizedSet(
            Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>()));
    private static final Set<Long> SHIELDED_METHOD_PTRS = Collections.newSetFromMap(
            new java.util.concurrent.ConcurrentHashMap<Long, Boolean>());

    static
    {
        TranscenHolderProtect.registerProtectedContainer(SHIELDED_CLASSES);
        TranscenHolderProtect.registerProtectedContainer(SHIELDED_METHOD_PTRS);
    }

    private static volatile ConstantLockRecord[] CONSTANT_LOCKS = new ConstantLockRecord[0];
    private static volatile ComplexGuardRecord[] COMPLEX_GUARDS = new ComplexGuardRecord[0];
    private static volatile ClassGuardRecord[] CLASS_GUARDS = new ClassGuardRecord[0];
    private static volatile ComplexGuardRecord[] CORE_COMPLEX_GUARDS = new ComplexGuardRecord[0];
    private static volatile ClassGuardRecord[] CORE_CLASS_GUARDS = new ClassGuardRecord[0];

    private static final boolean isIntentionalDontInline(Class<?> cls, String methodName)
    {
        if (cls == null || methodName == null)
        {
            return false;
        }
        if ("net.minecraftforge.lessiertranscen.TranscenHolderProtect".equals(cls.getName()))
        {
            return "guardedArrayStore".equals(methodName)
                    || "guardedArrayCopy".equals(methodName)
                    || "guardedArraysFill".equals(methodName)
                    || "guardedArraysFillRange".equals(methodName);
        }
        if ("net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass".equals(cls.getName()))
        {
            return "tryRedirectRedTintColor".equals(methodName)
                    || "tryRedirectRedTintVertex".equals(methodName);
        }
        return false;
    }

    private static final boolean isCoreDefenseClass(Class<?> cls)
    {
        if (cls == null) return false;
        if (cls.isHidden()) return true;
        String name = cls.getName();
        if (name == null) return false;
        int dot = name.lastIndexOf('.');
        String simple = dot >= 0 ? name.substring(dot + 1) : name;
        int dollar = simple.indexOf('$');
        String base = dollar >= 0 ? simple.substring(0, dollar) : simple;
        return base.equals("TranscenHolderProtect")
                || base.equals("AvatarRessurectClass")
                || base.equals("AvatarEntityDefenseClass")
                || base.equals("AvatarLevelDefenseClass")
                || base.equals("AvatarEntityGetterClass")
                || base.equals("ClientDefenseAvatar")
                || base.equals("boot_KlassptrAvatarClass")
                || base.equals("boot_UnsafeInterceptor")
                || base.equals("boot_Boot2")
                || base.equals("boot_Stage0")
                || base.equals("boot_VaultKey")
                || base.equals("boot_DirectMemory")
                || base.equals("boot_AliceHotSpot")
                || base.equals("boot_TranscenLog")
                || base.equals("TranscenMod")
                || base.equals("AntiByteCodeModifying")
                || base.equals("ReflectionInterceptor")
                || base.equals("TranscenNative")
                || base.equals("EngenderHooks")
                || base.equals("HealthClampAgent")
                || base.equals("InterceptedWhitelist")
                || base.equals("TranscenHiddenEntities")
                || base.equals("AvatarDefense1")
                || base.equals("AllReturnClass")
                || base.equals("ConstMethodPatcher");
    }

    private static final AtomicLong TOTAL_HEALS = new AtomicLong();
    private static volatile long lastScanMs;
    private static volatile long lastHealLogMs;

    private AntiByteCodeModifying()
    {}

    private static final boolean isExcludedOwnClass(Class<?> cls)
    {
        if (cls == null || cls.isPrimitive() || cls.isArray() || cls.isInterface()
                || cls.isEnum() || cls.isAnnotation())
        {
            return true;
        }
        String name = cls.getName();
        if (name == null || !InterceptedWhitelist.isOwn(cls))
        {
            return true;
        }
        if (name.contains("$$Lambda") || name.contains("$Lambda$") || name.contains("$Proxy"))
        {
            return true;
        }
        return false;
    }

    private static final char returnTypeChar(String desc)
    {
        if (desc == null) return 0;
        int close = desc.lastIndexOf(')');
        if (close < 0 || close + 1 >= desc.length()) return 0;
        return desc.charAt(close + 1);
    }

    /**
     * Classifies a clean {@code ConstMethod} as a pure side-effect-free constant-return method.
     * Returns {@code [1L, rawBits]} on match, or {@code null} if the method has non-constant logic.
     */
    private static final long[] detectConstantReturn(long constMethod, long bcAddr, int codeSize, char retChar)
    {
        if (codeSize <= 0 || codeSize > 4 || retChar == 0)
        {
            return null;
        }
        int b0 = boot_DirectMemory.directGetByte(bcAddr) & 0xFF;
        if (codeSize == 1)
        {
            if (b0 == 0xB1 && retChar == 'V')
            {
                return new long[]{ 1L, 0L };
            }
            return null;
        }
        int b1 = boot_DirectMemory.directGetByte(bcAddr + 1L) & 0xFF;
        if (codeSize == 2)
        {
            if (b0 == 0x01 && b1 == 0xB0 && (retChar == 'L' || retChar == '['))
            {
                return new long[]{ 1L, 0L };
            }
            if (b0 >= 0x02 && b0 <= 0x08 && b1 == 0xAC
                    && (retChar == 'Z' || retChar == 'B' || retChar == 'C' || retChar == 'S' || retChar == 'I'))
            {
                int val = b0 - 0x03; // ICONST_M1(0x02)->-1 .. ICONST_5(0x08)->5
                return new long[]{ 1L, val & 0xFFFFFFFFL };
            }
            if ((b0 == 0x09 || b0 == 0x0A) && b1 == 0xAD && retChar == 'J')
            {
                return new long[]{ 1L, b0 == 0x0A ? 1L : 0L };
            }
            if ((b0 == 0x0B || b0 == 0x0C || b0 == 0x0D) && b1 == 0xAE && retChar == 'F')
            {
                float fv = (b0 == 0x0B) ? 0.0F : ((b0 == 0x0C) ? 1.0F : 2.0F);
                return new long[]{ 1L, Float.floatToRawIntBits(fv) & 0xFFFFFFFFL };
            }
            if ((b0 == 0x0E || b0 == 0x0F) && b1 == 0xAF && retChar == 'D')
            {
                double dv = (b0 == 0x0E) ? 0.0D : 1.0D;
                return new long[]{ 1L, Double.doubleToRawLongBits(dv) };
            }
            return null;
        }
        int b2 = boot_DirectMemory.directGetByte(bcAddr + 2L) & 0xFF;
        if (codeSize == 3)
        {
            if (b0 == 0x10 && b2 == 0xAC
                    && (retChar == 'Z' || retChar == 'B' || retChar == 'C' || retChar == 'S' || retChar == 'I'))
            {
                int val = (byte) b1;
                return new long[]{ 1L, val & 0xFFFFFFFFL };
            }
            if (b0 == 0x12 && (b2 == 0xAC || b2 == 0xAE))
            {
                return readConstantPoolPrimitive32(constMethod, b1, b2, retChar);
            }
            return null;
        }
        int b3 = boot_DirectMemory.directGetByte(bcAddr + 3L) & 0xFF;
        if (codeSize == 4)
        {
            if (b0 == 0x11 && b3 == 0xAC
                    && (retChar == 'Z' || retChar == 'B' || retChar == 'C' || retChar == 'S' || retChar == 'I'))
            {
                int val = (short) ((b1 << 8) | b2);
                return new long[]{ 1L, val & 0xFFFFFFFFL };
            }
            if (b0 == 0x13 && (b3 == 0xAC || b3 == 0xAE))
            {
                int idx = (b1 << 8) | b2;
                return readConstantPoolPrimitive32(constMethod, idx, b3, retChar);
            }
        }
        return null;
    }

    private static final long[] readConstantPoolPrimitive32(long constMethod, int cpIdx, int retOp, char retChar)
    {
        if (cpIdx <= 0) return null;
        boolean wantInt = (retOp == 0xAC)
                && (retChar == 'Z' || retChar == 'B' || retChar == 'C' || retChar == 'S' || retChar == 'I');
        boolean wantFloat = (retOp == 0xAE) && (retChar == 'F');
        if (!wantInt && !wantFloat) return null;

        long cp = boot_DirectMemory.directGetLong(constMethod + CM_CONST_OFF);
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(cp)) return null;
        int cpLen = boot_DirectMemory.directGetInt(cp + boot_AliceHotSpot.ConstantPool_length_offset);
        if (cpLen <= 0 || cpIdx >= cpLen) return null;
        long tagsArr = boot_DirectMemory.directGetLong(cp + boot_AliceHotSpot.ConstantPool_tags_offset);
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(tagsArr)) return null;
        int tagsLen = boot_DirectMemory.directGetInt(tagsArr);
        if (tagsLen != cpLen) return null;
        int tag = boot_DirectMemory.directGetByte(tagsArr + 4L + (long) cpIdx) & 0xFF;
        if (wantInt && tag != CONST_TAG_INTEGER) return null;
        if (wantFloat && tag != CONST_TAG_FLOAT) return null;

        int raw32 = boot_DirectMemory.directGetInt(cp + boot_AliceHotSpot.ConstantPool_SIZE + (long) cpIdx * 8L);
        return new long[]{ 1L, raw32 & 0xFFFFFFFFL };
    }

    private static final boolean isInstanceKlassLinked(long ik)
    {
        if (IK_INIT_STATE_OFF <= 0L)
        {
            return true;
        }
        return (boot_DirectMemory.directGetByte(ik + IK_INIT_STATE_OFF) & 0xFF) >= IK_LINKED_STATE;
    }

    private static final long packHeadBytes(long bcAddr, int len)
    {
        long w = 0L;
        for (int i = 0; i < len; i++)
        {
            w |= (boot_DirectMemory.directGetByte(bcAddr + i) & 0xFFL) << (i * 8);
        }
        return w;
    }

    /**
     * Returns true if {@code op} is a classic early-return / constant-return / nop / throw tamper opcode
     * written at BCI 0 by bytecode-neutering attacks (never produced by HotSpot quickening at BCI 0).
     */
    private static final boolean isEarlyReturnTamperOpcode(int op)
    {
        return (op >= 0x00 && op <= 0x11)
                || (op >= 0xAC && op <= 0xB1)
                || op == 0xBF;
    }

    /**
     * Returns true if the first bytes at a compiled {@code nmethod} VEP look like an external
     * early-return machine-code patch (e.g. {@code ret}, {@code xor eax,eax; ret}, {@code mov eax,imm; ret},
     * {@code xorps xmm0,xmm0; ret}), never HotSpot's {@code 0xE9} make_not_entrant jump or normal prologue.
     */
    private static final boolean isForeignRetPrologue(long w0)
    {
        int b0 = (int) (w0 & 0xFFL);
        int b1 = (int) ((w0 >>> 8) & 0xFFL);
        int b2 = (int) ((w0 >>> 16) & 0xFFL);
        int b3 = (int) ((w0 >>> 24) & 0xFFL);
        int b4 = (int) ((w0 >>> 32) & 0xFFL);
        int b5 = (int) ((w0 >>> 40) & 0xFFL);
        if (b0 == 0xC3) return true; // ret
        if ((b0 == 0x31 || b0 == 0x33) && b1 == 0xC0 && b2 == 0xC3) return true; // xor eax,eax; ret
        if (b0 == 0x48 && (b1 == 0x31 || b1 == 0x33) && b2 == 0xC0 && b3 == 0xC3) return true; // xor rax,rax; ret
        if (b0 == 0xB8 && b5 == 0xC3) return true; // mov eax, imm32; ret
        if (b0 == 0x0F && b1 == 0x57 && b2 == 0xC0 && b3 == 0xC3) return true; // xorps xmm0,xmm0; ret
        if (b0 == 0x66 && b1 == 0x0F && b2 == 0x57 && b3 == 0xC0 && b4 == 0xC3) return true; // xorpd xmm0,xmm0; ret
        return false;
    }

    private static final boolean isNmethodLiveFor(long nmethod, long method)
    {
        return boot_AliceHotSpot.isValidLiveNMethod(nmethod, method);
    }

    /**
     * Shields all declared methods of a single own class (including hidden entity classes).
     * Safe to call repeatedly; already-shielded classes return immediately.
     */
    static final void shieldClass(Class<?> cls)
    {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED || isExcludedOwnClass(cls))
        {
            return;
        }
        if (SHIELDED_CLASSES.contains(cls))
        {
            return;
        }
        synchronized (SHIELD_LOCK)
        {
            if (SHIELDED_CLASSES.contains(cls))
            {
                return;
            }
            long ik = boot_AliceHotSpot.getKlass(cls);
            if (!boot_AliceHotSpot.isPlausibleMetadataPtr(ik))
            {
                return;
            }
            long methodsArr = boot_DirectMemory.directGetLong(ik + IK_METHODS_OFF);
            if (!boot_AliceHotSpot.isPlausibleMetadataPtr(methodsArr))
            {
                return;
            }
            int len = boot_DirectMemory.directGetInt(methodsArr);
            if (len <= 0 || len > 65535)
            {
                SHIELDED_CLASSES.add(cls);
                return;
            }

            long[] methodPtrs = new long[len];
            List<ConstantLockRecord> newConsts = new ArrayList<>();
            List<ComplexGuardRecord> newComplex = new ArrayList<>();

            for (int i = 0; i < len; i++)
            {
                long m = boot_DirectMemory.directGetLong(methodsArr + 8L + (long) i * 8L);
                methodPtrs[i] = m;
                if (!boot_AliceHotSpot.isPlausibleMetadataPtr(m))
                {
                    continue;
                }
                if (!SHIELDED_METHOD_PTRS.add(m))
                {
                    continue;
                }
                int acc = boot_DirectMemory.directGetInt(m + ACC_OFF);
                if ((acc & (ACC_NATIVE | ACC_ABSTRACT)) != 0)
                {
                    continue;
                }
                long cm = boot_DirectMemory.directGetLong(m + CM_OFF);
                if (!boot_AliceHotSpot.isPlausibleMetadataPtr(cm))
                {
                    continue;
                }
                int codeSize = boot_AliceHotSpot.getCodeSize(cm);
                if (codeSize <= 0 || codeSize > 65535)
                {
                    continue;
                }
                long bcAddr = boot_AliceHotSpot.getBytecodeAddress(cm);
                String name = boot_AliceHotSpot.getMethodName(m);
                String desc = boot_AliceHotSpot.getMethodDesc(m);
                boolean isCtor = "<init>".equals(name) || "<clinit>".equals(name);
                boolean isSync = (acc & ACC_SYNCHRONIZED) != 0;

                long curI2i = boot_DirectMemory.directGetLong(m + I2I_OFF);
                if (curI2i <= 0x10000L
                        || boot_AliceHotSpot.isOwnStubAddress(curI2i)
                        || boot_DirectMemory.isOwnStubAddress(curI2i))
                {
                    continue;
                }

                // Layer 1: Pure constant-return own methods -> permanent 3-entry x64 machine-code lock.
                if (!isCtor && !isSync && codeSize <= 4)
                {
                    char retChar = returnTypeChar(desc);
                    long[] constMatch = detectConstantReturn(cm, bcAddr, codeSize, retChar);
                    if (constMatch != null)
                    {
                        long[] stubs = boot_AliceHotSpot.entryHookConstantStubs(retChar, constMatch[1]);
                        if (stubs != null && stubs.length >= 3
                                && stubs[0] != 0L && stubs[1] != 0L && stubs[2] != 0L)
                        {
                            byte[] origBc = boot_AliceHotSpot.readBytes(bcAddr, codeSize);
                            boot_AliceHotSpot.antiOptimization(m);
                            boot_DirectMemory.directPutLong(m + I2I_OFF, stubs[0]);
                            boot_DirectMemory.directPutLong(m + INTERP_OFF, stubs[1]);
                            boot_DirectMemory.directPutLong(m + COMP_OFF, stubs[2]);
                            boot_DirectMemory.directFullFence();
                            newConsts.add(new ConstantLockRecord(
                                    m, cm, bcAddr, codeSize, origBc, stubs[0], stubs[1], stubs[2]));
                            continue;
                        }
                    }
                }

                // Layer 2: Complex-logic own methods -> 4-way combined integrity guard.
                long curCode = boot_DirectMemory.directGetLong(m + CODE_OFF);
                long curInterp = boot_DirectMemory.directGetLong(m + INTERP_OFF);
                long curComp = boot_DirectMemory.directGetLong(m + COMP_OFF);

                long adapterC2i = boot_AliceHotSpot.getAdapterC2iEntry(cm);
                long adapterI2c = boot_AliceHotSpot.getAdapterI2cEntry(cm);
                long knownC2i = adapterC2i;
                long knownI2c = adapterI2c;
                if (curCode == 0L && curInterp == curI2i && knownC2i == 0L
                        && curComp > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(curComp))
                {
                    knownC2i = curComp;
                }
                if (curCode != 0L && knownI2c == 0L && curInterp != curI2i
                        && curInterp > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(curInterp))
                {
                    knownI2c = curInterp;
                }

                int headLen = Math.min(codeSize, 4);
                boolean linkedNow = isInstanceKlassLinked(ik);
                long headWord = linkedNow ? packHeadBytes(bcAddr, headLen) : 0L;
                boolean isClinit = "<clinit>".equals(name);
                boolean keepDontInline = isIntentionalDontInline(cls, name);
                if (keepDontInline)
                {
                    boot_AliceHotSpot.markMethodDontInline(m);
                }
                ComplexGuardRecord rec = new ComplexGuardRecord(
                        ik, m, cm, bcAddr, codeSize, headLen, headWord, linkedNow,
                        acc & STD_ACC_MASK, acc & boot_AliceHotSpot.JVM_ACC_NO_JIT_MASK,
                        isClinit, keepDontInline, curI2i, knownC2i, knownI2c);

                if (curCode != 0L && isNmethodLiveFor(curCode, m))
                {
                    long vep = boot_DirectMemory.directGetLong(curCode + NM_VEP_OFF);
                    if (vep > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(vep))
                    {
                        rec.goodCodePtr = curCode;
                        rec.goodCompiledEntry = vep;
                        captureVepSnapshot(rec, vep);
                    }
                }
                newComplex.add(rec);
            }

            int seq = GUARDS_REV;
            GUARDS_REV = seq + 1;
            if (!newConsts.isEmpty())
            {
                ConstantLockRecord[] prev = CONSTANT_LOCKS;
                ConstantLockRecord[] next = Arrays.copyOf(prev, prev.length + newConsts.size());
                for (int i = 0; i < newConsts.size(); i++)
                {
                    next[prev.length + i] = newConsts.get(i);
                }
                CONSTANT_LOCKS = next;
            }
            if (!newComplex.isEmpty())
            {
                ComplexGuardRecord[] prev = COMPLEX_GUARDS;
                ComplexGuardRecord[] next = Arrays.copyOf(prev, prev.length + newComplex.size());
                for (int i = 0; i < newComplex.size(); i++)
                {
                    next[prev.length + i] = newComplex.get(i);
                }
                COMPLEX_GUARDS = next;
                if (isCoreDefenseClass(cls))
                {
                    ComplexGuardRecord[] prevCore = CORE_COMPLEX_GUARDS;
                    ComplexGuardRecord[] nextCore = Arrays.copyOf(prevCore, prevCore.length + newComplex.size());
                    for (int i = 0; i < newComplex.size(); i++)
                    {
                        nextCore[prevCore.length + i] = newComplex.get(i);
                    }
                    CORE_COMPLEX_GUARDS = nextCore;
                }
            }

            TranscenHolderProtect.registerProtectedArray(methodPtrs);
            ClassGuardRecord newClsRec = new ClassGuardRecord(ik, methodsArr, methodPtrs);
            ClassGuardRecord[] prevCls = CLASS_GUARDS;
            ClassGuardRecord[] nextCls = Arrays.copyOf(prevCls, prevCls.length + 1);
            nextCls[prevCls.length] = newClsRec;
            CLASS_GUARDS = nextCls;
            if (isCoreDefenseClass(cls))
            {
                ClassGuardRecord[] prevCoreCls = CORE_CLASS_GUARDS;
                ClassGuardRecord[] nextCoreCls = Arrays.copyOf(prevCoreCls, prevCoreCls.length + 1);
                nextCoreCls[prevCoreCls.length] = newClsRec;
                CORE_CLASS_GUARDS = nextCoreCls;
            }
            GUARDS_REV = seq + 2;

            SHIELDED_CLASSES.add(cls);
            // Also register native metadata spans in boot_KlassptrAvatarClass for Unsafe write blocking.
            boot_KlassptrAvatarClass.protectClassMetadata(cls);
            if (cls.isHidden())
            {
                AvatarDefense1.logToFile(
                        "ANTI_BYTECODE_MODIFYING_HIDDEN",
                        "class=" + cls.getName()
                                + " constLocked=" + newConsts.size()
                                + " complexGuarded=" + newComplex.size(),
                        null);
            }
        }
    }

    private static final void captureVepSnapshot(ComplexGuardRecord rec, long vep)
    {
        long w0 = boot_DirectMemory.directGetLong(vep);
        int first = (int) (w0 & 0xFFL);
        // Never snapshot an already-patched not_entrant jmp (0xE9) or external early-return stub.
        if (first == 0xE9 || isForeignRetPrologue(w0))
        {
            return;
        }
        rec.goodVepWord0 = w0;
        rec.goodVepWord1 = boot_DirectMemory.directGetLong(vep + 8L);
        rec.hasVepSnapshot = true;
    }

    private static final java.util.Set<Class<?>> SEEN_SCAN_CLASSES =
            java.util.Collections.newSetFromMap(new TranscenWeakIdentityMap<Class<?>, Boolean>());

    /** Scans all currently loaded own classes and shields any not yet covered. */
    static final void scanLoadedOwnClasses(Class<?>[] loadedHint)
    {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED)
        {
            return;
        }
        int beforeConst = CONSTANT_LOCKS.length;
        int beforeComplex = COMPLEX_GUARDS.length;
        int beforeClasses = CLASS_GUARDS.length;

        java.util.List<Class<?>> incremental = null;
        Class<?>[] loaded = loadedHint;
        if (loaded == null)
        {
            incremental = boot_AliceHotSpot.collectNewLoadedClassesDirect(SEEN_SCAN_CLASSES);
            if (incremental == null)
            {
                try
                {
                    loaded = TranscenNative.loadedClasses();
                } catch (Throwable ignored)
                {
                    net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AntiByteCodeModifying.java:scan", ignored);
                }
            }
        }
        if (incremental != null)
        {
            for (int i = 0, n = incremental.size(); i < n; i++)
            {
                Class<?> cls = incremental.get(i);
                if (cls == null) continue;
                SEEN_SCAN_CLASSES.add(cls);
                if (!SHIELDED_CLASSES.contains(cls) && !isExcludedOwnClass(cls))
                {
                    try
                    {
                        shieldClass(cls);
                    } catch (Throwable ignored)
                    {
                        net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AntiByteCodeModifying.java:shieldClass", ignored);
                    }
                }
            }
        } else if (loaded != null)
        {
            for (int i = 0; i < loaded.length; i++)
            {
                Class<?> cls = loaded[i];
                if (cls == null) continue;
                SEEN_SCAN_CLASSES.add(cls);
                if (!SHIELDED_CLASSES.contains(cls) && !isExcludedOwnClass(cls))
                {
                    try
                    {
                        shieldClass(cls);
                    } catch (Throwable ignored)
                    {
                        net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AntiByteCodeModifying.java:shieldClass", ignored);
                    }
                }
            }
        }
        lastScanMs = System.currentTimeMillis();

        int addedCls = CLASS_GUARDS.length - beforeClasses;
        int addedConst = CONSTANT_LOCKS.length - beforeConst;
        int addedComplex = COMPLEX_GUARDS.length - beforeComplex;
        if (addedCls > 0)
        {
            AvatarDefense1.logToFile(
                    "ANTI_BYTECODE_MODIFYING",
                    "classes=+" + addedCls + " (total=" + CLASS_GUARDS.length + ")"
                            + " constLocked=+" + addedConst + " (total=" + CONSTANT_LOCKS.length + ")"
                            + " complexGuarded=+" + addedComplex + " (total=" + COMPLEX_GUARDS.length + ")"
                            + " codeCacheKnown=" + boot_AliceHotSpot.hasKnownCodeCacheRanges()
                            + " directStubs=" + boot_DirectMemory.isX64StubsInstalled(),
                    null);
        }
    }

    static final void scanLoadedOwnClassesThrottled(long minIntervalMs)
    {
        long now = System.currentTimeMillis();
        if (now - lastScanMs < minIntervalMs)
        {
            return;
        }
        lastScanMs = now;
        scanLoadedOwnClasses(null);
    }

    private static int incrementalSliceCursor;

    /**
     * Low-overhead incremental sweep for {@code lt-klass-guard}:
     * always checks 100% of direct x64 stubs and Layer 1 constant locks, rotates through
     * {@code 1/slices} of {@code CLASS_GUARDS} and {@code COMPLEX_GUARDS}, and immediately
     * escalates to a full 100% {@link #verifyAndHeal()} sweep if any tamper is detected.
     */
    static final int verifyAndHealIncremental(int slices)
    {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED)
        {
            return 0;
        }
        int nSlices = slices > 1 ? slices : 1;
        int slice = incrementalSliceCursor;
        incrementalSliceCursor = (slice + 1 >= nSlices) ? 0 : (slice + 1);
        ClassGuardRecord[] coreClasses = CORE_CLASS_GUARDS;
        ComplexGuardRecord[] coreComplex = CORE_COMPLEX_GUARDS;
        int heals = 0;
        if (coreClasses.length > 0 || coreComplex.length > 0)
        {
            heals += verifyAndHealRange(coreClasses, 0, coreClasses.length, coreComplex, 0, coreComplex.length, false);
        }
        ClassGuardRecord[] classes = CLASS_GUARDS;
        ComplexGuardRecord[] complex = COMPLEX_GUARDS;
        int cLen = classes.length;
        int mLen = complex.length;
        int cStart = (cLen * slice) / nSlices;
        int cEnd = (slice == nSlices - 1) ? cLen : (cLen * (slice + 1)) / nSlices;
        int mStart = (mLen * slice) / nSlices;
        int mEnd = (slice == nSlices - 1) ? mLen : (mLen * (slice + 1)) / nSlices;
        heals += verifyAndHealRange(classes, cStart, cEnd, complex, mStart, mEnd, true);
        if (heals > 0 && nSlices > 1)
        {
            heals += verifyAndHeal();
        }
        return heals;
    }

    /**
     * Lock-free, zero-allocation sweep that verifies and immediately heals:
     * <ul>
     *   <li>Layer 1 constant-return 3-entry x64 locks + {@code ConstMethod} mirror</li>
     *   <li>Layer 2 complex-logic {@code ConstMethod} + head bytecode, access flags,
     *       live {@code nmethod} + 3-entry anti-hijack + VEP anti-patch</li>
     *   <li>{@code InstanceKlass::_methods} array integrity</li>
     * </ul>
     */
    static final int verifyAndHeal()
    {
        if (!IS_X64 || !boot_AliceHotSpot.ENTRY_HOOK_SUPPORTED)
        {
            return 0;
        }
        ClassGuardRecord[] classes = CLASS_GUARDS;
        ComplexGuardRecord[] complex = COMPLEX_GUARDS;
        return verifyAndHealRange(classes, 0, classes.length, complex, 0, complex.length, true);
    }

    private static final int verifyAndHealRange(
            ClassGuardRecord[] classes, int cStart, int cEnd,
            ComplexGuardRecord[] complex, int mStart, int mEnd,
            boolean includeConstsAndDirect)
    {
        int directHeals = includeConstsAndDirect ? (boot_DirectMemory.verifyStubLocks() + boot_AliceHotSpot.verifyNativeHooks()) : 0;
        int classHeals = 0;
        int constHeals = 0;
        int guardAHeals = 0;
        int guardBHeals = 0;
        int guardCHeals = 0;

        // Guard D: InstanceKlass::_methods array integrity
        for (int i = cStart; i < cEnd; i++)
        {
            ClassGuardRecord cg = classes[i];
            if (cg == null) continue;
            long ik = cg.instanceKlass;
            long expectedArr = cg.origMethodsArr;
            long[] expectedMethods = cg.origMethods;
            boolean clearedStaleAcc = false;
            if (expectedMethods != null)
            {
                for (int j = 0; j < expectedMethods.length; j++)
                {
                    long exp = expectedMethods[j];
                    if (exp == 0L) continue;
                    int acc = boot_DirectMemory.directGetInt(exp + ACC_OFF);
                    if ((acc & JVM_ACC_REDEF_STALE_MASK) != 0)
                    {
                        boot_DirectMemory.directPutInt(exp + ACC_OFF, acc & ~JVM_ACC_REDEF_STALE_MASK);
                        clearedStaleAcc = true;
                        classHeals++;
                    }
                    long slot = expectedArr + 8L + (long) j * 8L;
                    if (boot_DirectMemory.directGetLong(slot) != exp)
                    {
                        boot_DirectMemory.directPutLong(slot, exp);
                        classHeals++;
                    }
                }
            }
            if (boot_DirectMemory.directGetLong(ik + IK_METHODS_OFF) != expectedArr)
            {
                if (clearedStaleAcc)
                {
                    boot_DirectMemory.directFullFence();
                }
                boot_DirectMemory.directPutLong(ik + IK_METHODS_OFF, expectedArr);
                classHeals++;
            }
        }

        // Layer 1: Constant-return methods (permanent 3-entry x64 stub lock)
        ConstantLockRecord[] consts = CONSTANT_LOCKS;
        if (includeConstsAndDirect)
        {
        for (int i = 0; i < consts.length; i++)
        {
            ConstantLockRecord c = consts[i];
            if (c == null) continue;
            long m = c.method;
            boolean dirty = false;
            if (boot_DirectMemory.directGetLong(m + CM_OFF) != c.origConstMethod)
            {
                boot_DirectMemory.directPutLong(m + CM_OFF, c.origConstMethod);
                dirty = true;
            }
            if ((boot_DirectMemory.directGetShort(c.origConstMethod + CODE_SIZE_OFF) & 0xFFFF) != c.origCodeSize)
            {
                boot_DirectMemory.directPutShort(c.origConstMethod + CODE_SIZE_OFF, (short) c.origCodeSize);
                dirty = true;
            }
            byte[] obc = c.origBytecode;
            if (obc != null)
            {
                for (int b = 0; b < obc.length; b++)
                {
                    if (boot_DirectMemory.directGetByte(c.bcAddr + b) != obc[b])
                    {
                        for (int k = 0; k < obc.length; k++)
                        {
                            boot_DirectMemory.directPutByte(c.bcAddr + k, obc[k]);
                        }
                        dirty = true;
                        break;
                    }
                }
            }
            if (boot_DirectMemory.directGetLong(m + I2I_OFF) != c.i2iStub
                    || boot_DirectMemory.directGetLong(m + INTERP_OFF) != c.interpStub
                    || boot_DirectMemory.directGetLong(m + COMP_OFF) != c.compStub)
            {
                boot_AliceHotSpot.antiOptimization(m);
                boot_DirectMemory.directPutLong(m + I2I_OFF, c.i2iStub);
                boot_DirectMemory.directPutLong(m + INTERP_OFF, c.interpStub);
                boot_DirectMemory.directPutLong(m + COMP_OFF, c.compStub);
                dirty = true;
            }
            if (dirty)
            {
                constHeals++;
            }
        }
        }

        // Layer 2: Complex-logic methods (4-way combined integrity guard)
        for (int i = mStart; i < mEnd; i++)
        {
            ComplexGuardRecord r = complex[i];
            if (r == null) continue;
            long m = r.method;
            boolean dirtyA = false;
            boolean dirtyB = false;
            boolean dirtyC = false;

            // Guard A: ConstMethod* pointer + codeSize + post-Rewriter BCI-0 anti-return guard.
            // Never overwrite Rewriter-rewritten operand bytes (b=1..3) on unlinked or quickened methods.
            if (boot_DirectMemory.directGetLong(m + CM_OFF) != r.origConstMethod)
            {
                boot_DirectMemory.directPutLong(m + CM_OFF, r.origConstMethod);
                dirtyA = true;
            }
            if ((boot_DirectMemory.directGetShort(r.origConstMethod + CODE_SIZE_OFF) & 0xFFFF) != r.origCodeSize)
            {
                boot_DirectMemory.directPutShort(r.origConstMethod + CODE_SIZE_OFF, (short) r.origCodeSize);
                dirtyA = true;
            }
            if (!r.headSnapshotLinked)
            {
                if (isInstanceKlassLinked(r.instanceKlass))
                {
                    r.headWord = packHeadBytes(r.bcAddr, r.headLen);
                    r.headSnapshotLinked = true;
                }
            } else if (r.headLen > 0)
            {
                int cur0 = boot_DirectMemory.directGetByte(r.bcAddr) & 0xFF;
                int exp0 = (int) (r.headWord & 0xFFL);
                if (cur0 != exp0
                        && cur0 < QUICKENED_OPCODE_START
                        && exp0 < QUICKENED_OPCODE_START
                        && isEarlyReturnTamperOpcode(cur0))
                {
                    long hw = r.headWord;
                    for (int b = 0; b < r.headLen; b++)
                    {
                        boot_DirectMemory.directPutByte(r.bcAddr + b, (byte) ((hw >>> (b * 8)) & 0xFFL));
                    }
                    dirtyA = true;
                }
            }

            // Guard B: Access flags + bounded anti-no-JIT restoration (skip <clinit> and respect C2 bailouts)
            int curAcc = boot_DirectMemory.directGetInt(m + ACC_OFF);
            boolean redefStale = (curAcc & JVM_ACC_REDEF_STALE_MASK) != 0;
            boolean stdMismatch = (curAcc & STD_ACC_MASK) != r.origStdAccessFlags;
            int forbiddenNoJit = r.isClinit ? 0 : (boot_AliceHotSpot.JVM_ACC_NO_JIT_MASK & ~r.origNoJitBits);
            boolean noJitMismatch = forbiddenNoJit != 0
                    && (curAcc & forbiddenNoJit) != 0
                    && (r.noJitHealCount < 4 || dirtyA);
            if (redefStale || stdMismatch || noJitMismatch)
            {
                int healedAcc = ((curAcc & ~STD_ACC_MASK) | r.origStdAccessFlags) & ~JVM_ACC_REDEF_STALE_MASK;
                if (noJitMismatch)
                {
                    healedAcc &= ~forbiddenNoJit;
                    r.noJitHealCount++;
                    if (FLAGS_OFF > 0L && boot_AliceHotSpot.Method_dont_inline != 0)
                    {
                        byte fl = boot_DirectMemory.directGetByte(m + FLAGS_OFF);
                        if (!r.keepDontInline && (fl & boot_AliceHotSpot.Method_dont_inline) != 0)
                        {
                            boot_DirectMemory.directPutByte(m + FLAGS_OFF, (byte) (fl & ~boot_AliceHotSpot.Method_dont_inline));
                        }
                        else if (r.keepDontInline && (fl & boot_AliceHotSpot.Method_dont_inline) == 0)
                        {
                            boot_AliceHotSpot.markMethodDontInline(m);
                        }
                    }
                }
                boot_DirectMemory.directPutInt(m + ACC_OFF, healedAcc);
                dirtyB = true;
            }

            // Guard C: _i2i_entry + foreign-stub anti-hijack + VEP anti-ret-patch (zero race with C1/C2/Sweeper)
            if (boot_DirectMemory.directGetLong(m + I2I_OFF) != r.origI2iEntry)
            {
                boot_DirectMemory.directPutLong(m + I2I_OFF, r.origI2iEntry);
                dirtyC = true;
            }

            long curCode = boot_DirectMemory.directGetLong(m + CODE_OFF);
            long curInterp = boot_DirectMemory.directGetLong(m + INTERP_OFF);
            long curComp = boot_DirectMemory.directGetLong(m + COMP_OFF);

            if (curCode != 0L && isNmethodLiveFor(curCode, m))
            {
                long vep = boot_DirectMemory.directGetLong(curCode + NM_VEP_OFF);
                if (vep > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(vep))
                {
                    if (curCode != r.goodCodePtr)
                    {
                        r.goodCodePtr = curCode;
                        r.goodCompiledEntry = vep;
                        r.hasVepSnapshot = false;
                        captureVepSnapshot(r, vep);
                        if (r.knownI2cEntry == 0L && curInterp != r.origI2iEntry
                                && curInterp > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(curInterp))
                        {
                            r.knownI2cEntry = curInterp;
                        }
                    } else if (r.hasVepSnapshot)
                    {
                        long w0 = boot_DirectMemory.directGetLong(vep);
                        if (w0 != r.goodVepWord0 && isForeignRetPrologue(w0))
                        {
                            // Re-verify nmethod is still live & in_use before restoring VEP prologue.
                            if (boot_DirectMemory.directGetLong(m + CODE_OFF) == curCode
                                    && isNmethodLiveFor(curCode, m))
                            {
                                boot_DirectMemory.directPutLong(vep, r.goodVepWord0);
                                boot_DirectMemory.directPutLong(vep + 8L, r.goodVepWord1);
                                dirtyC = true;
                            }
                        }
                    }
                }
            } else if (curCode == 0L && curInterp == r.origI2iEntry && r.knownC2iEntry == 0L
                    && curComp > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(curComp))
            {
                r.knownC2iEntry = curComp;
            }

            // Only heal _from_interpreted_entry / _from_compiled_entry when pointed OUTSIDE CodeCache (definite hijack).
            // Never fight HotSpot's lock-free transitions between valid CodeCache addresses (i2i<->i2c, c2i<->vep).
            if (boot_AliceHotSpot.hasKnownCodeCacheRanges())
            {
                if (curInterp != r.origI2iEntry && !boot_AliceHotSpot.isInsideCodeCache(curInterp))
                {
                    boot_DirectMemory.directPutLong(m + INTERP_OFF, r.origI2iEntry);
                    dirtyC = true;
                }
                if (!boot_AliceHotSpot.isInsideCodeCache(curComp))
                {
                    long restoreComp = r.knownC2iEntry;
                    if (curCode != 0L && isNmethodLiveFor(curCode, m))
                    {
                        long vep = boot_DirectMemory.directGetLong(curCode + NM_VEP_OFF);
                        if (vep > 0x10000L && boot_AliceHotSpot.isInsideCodeCache(vep)
                                && boot_DirectMemory.directGetLong(m + CODE_OFF) == curCode)
                        {
                            restoreComp = vep;
                        }
                    }
                    if (restoreComp != 0L && restoreComp != curComp)
                    {
                        boot_DirectMemory.directPutLong(m + COMP_OFF, restoreComp);
                        dirtyC = true;
                    }
                }
            }

            if (dirtyA) guardAHeals++;
            if (dirtyB) guardBHeals++;
            if (dirtyC) guardCHeals++;
        }

        int heals = directHeals + classHeals + constHeals + guardAHeals + guardBHeals + guardCHeals;
        if (heals > 0)
        {
            boot_DirectMemory.directFullFence();
            long total = TOTAL_HEALS.addAndGet(heals);
            long now = System.currentTimeMillis();
            if (now - lastHealLogMs >= 2000L)
            {
                lastHealLogMs = now;
                AvatarDefense1.logToFile(
                        "ANTI_BYTECODE_MODIFYING_HEAL",
                        "healed=" + heals + " totalHeals=" + total
                                + " (direct=" + directHeals
                                + " cls=" + classHeals
                                + " const=" + constHeals
                                + " gA=" + guardAHeals
                                + " gB=" + guardBHeals
                                + " gC=" + guardCHeals + ")"
                                + " constLocked=" + consts.length
                                + " complexGuarded=" + complex.length,
                        null);
            }
        }
        return heals;
    }
}
