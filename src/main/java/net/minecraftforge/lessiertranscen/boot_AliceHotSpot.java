package net.minecraftforge.lessiertranscen;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import jdk.internal.misc.Unsafe;

/**
 * Pure-Java HotSpot + PE + Direct-Syscall + Manual-Map engine inspired by AliceAPI (mcst12345),
 * using zero external sa-jdi/HSDB dependencies and zero disk DLL drops.
 */
public final class boot_AliceHotSpot
{
    public static final int JVM_ACC_IS_HIDDEN_CLASS = 0x04000000;
    public static final int JVM_ACC_NOT_C1_COMPILABLE = 0x02000000;
    public static final int JVM_ACC_NOT_C2_COMPILABLE = 0x04000000;
    public static final int JVM_ACC_NOT_C2_OSR_COMPILABLE = 0x08000000;
    public static final int JVM_ACC_NO_JIT_MASK =
            JVM_ACC_NOT_C1_COMPILABLE | JVM_ACC_NOT_C2_COMPILABLE | JVM_ACC_NOT_C2_OSR_COMPILABLE;

    public static final int MEM_COMMIT = 0x1000;
    public static final int MEM_RESERVE = 0x2000;
    public static final int PAGE_EXECUTE_READWRITE = 0x40;

    static final Unsafe UNSAFE = acquireUnsafe();
    private static final long JVM_BASE;
    private static final long JVM_SIZE;
    private static final long NTDLL_BASE;
    private static final long KERNEL32_BASE;
    private static final long METHOD_VTABLE_PTR;
    private static final long SHARED_METHOD_VTABLE_PTR;

    // HotSpot VMStructs offsets resolved dynamically from jvm.dll exports
    public static final int klass_offset;
    public static final long Klass_layout_helper_offset;
    public static final long Klass_access_flags_offset;
    public static final long Klass_vtable_len_offset;
    public static final long oopDesc_compressed_klass_offset;
    public static final long InstanceKlass_methods_offset;
    public static final long InstanceKlass_dep_context_offset;
    public static final long InstanceKlass_osr_nmethods_head_offset;
    public static final long InstanceKlass_itable_len_offset;
    public static final long InstanceKlass_SIZE;
    public static final long vtableEntry_SIZE;
    public static final long Method_constMethod_offset;
    public static final long Method_access_flags_offset;
    public static final long Method_vtable_index_offset;
    public static final long Method_flags_offset;
    public static final int Method_force_inline;
    public static final int Method_dont_inline;
    public static final long Method_i2i_entry_offset;
    public static final long Method_from_compiled_entry_offset;
    public static final long Method_from_interpreted_entry_offset;
    public static final boolean ENTRY_HOOK_SUPPORTED;
    public static final long Method_code_offset;
    public static final long Method_method_data_offset;
    public static final long Method_SIZE;
    public static final long ConstMethod_constants_offset;
    public static final long ConstMethod_code_size_offset;
    public static final long ConstMethod_name_index_offset;
    public static final long ConstMethod_signature_index_offset;
    public static final long ConstMethod_adapter_offset;
    public static final long ConstMethod_flags_offset;
    public static final long ConstMethod_SIZE;
    public static final long AdapterHandlerEntry_i2c_entry_offset;
    public static final long AdapterHandlerEntry_c2i_entry_offset;
    public static final long ConstantPool_SIZE;
    public static final long Symbol_length_offset;
    public static final long Symbol_body_offset;
    public static final long nmethod_entry_point_offset;
    public static final long nmethod_verified_entry_point_offset;
    public static final long nmethod_state_offset;
    public static final int nmethod_in_use_state;
    public static final long nmethod_lock_count_offset;
    public static final long nmethod_comp_level_offset;
    public static final long nmethod_osr_link_offset;
    public static final long nmethod_metadata_offset_offset;
    public static final long nmethod_scopes_pcs_offset_offset;
    public static final long CompiledMethod_method_offset;
    public static final long CompiledMethod_mark_for_deopt_offset;
    public static final long CodeCache_heaps_addr;
    public static final long CodeHeap_memory_offset;
    public static final long CodeHeap_log2_segment_size_offset;
    public static final long VirtualSpace_low_offset;
    public static final long VirtualSpace_high_offset;
    public static final long GrowableArray_len_offset;
    public static final long GrowableArray_data_offset;
    public static final long Klass_java_mirror_offset;
    public static final long Klass_next_link_offset;
    public static final long CompressedOops_base;
    public static final int CompressedOops_shift;
    public static final long JavaThread_osthread_offset;
    public static final long OSThread_thread_id_offset;
    public static final long Thread_eetop_offset;
    public static final long ClassLoaderDataGraph_head_addr;
    public static final long ClassLoaderData_next_offset;
    public static final long ClassLoaderData_klasses_offset;
    public static final long ClassLoaderData_unloading_offset;
    public static final long InstanceKlass_init_state_offset;
    public static final int InstanceKlass_loaded_state;
    public static final int InstanceKlass_linked_state;
    public static final long InstanceKlass_constants_offset;
    public static final long InstanceKlass_fields_offset;
    public static final long InstanceKlass_java_fields_count_offset;
    public static final long ConstantPool_tags_offset;
    public static final long ConstantPool_cache_offset;
    public static final long ConstantPool_length_offset;
    public static final long ConstantPoolCache_resolved_references_offset;

    private static final Map<String, Long> MODULE_CACHE = new HashMap<>();

    static
    {
        JVM_BASE = locateJvmBase();
        if (JVM_BASE == 0)
        {
            throw new IllegalStateException("h0");
        }
        JVM_SIZE = readPeImageSize(JVM_BASE);
        String suffix = dllSuffix();
        NTDLL_BASE = locateImportModuleBase(JVM_BASE, "ntdll" + suffix);
        KERNEL32_BASE = locateImportModuleBase(JVM_BASE, "kernel32" + suffix);
        if (NTDLL_BASE != 0) MODULE_CACHE.put("ntdll" + suffix, NTDLL_BASE);
        if (KERNEL32_BASE != 0) MODULE_CACHE.put("kernel32" + suffix, KERNEL32_BASE);
        MODULE_CACHE.put("jvm" + suffix, JVM_BASE);

        long structs = readExportPointer(JVM_BASE, "gHotSpotVMStructs");
        long stride = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryArrayStride");
        long offType = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryTypeNameOffset");
        long offField = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryFieldNameOffset");
        long offOff = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryOffsetOffset");
        long offAddr = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryAddressOffset");

        long types = readExportPointer(JVM_BASE, "gHotSpotVMTypes");
        long tStride = readExportPointer(JVM_BASE, "gHotSpotVMTypeEntryArrayStride");
        long tOffName = readExportPointer(JVM_BASE, "gHotSpotVMTypeEntryTypeNameOffset");
        long tOffSize = readExportPointer(JVM_BASE, "gHotSpotVMTypeEntrySizeOffset");

        long ints = readExportPointer(JVM_BASE, "gHotSpotVMIntConstants");
        long iStride = readExportPointer(JVM_BASE, "gHotSpotVMIntConstantEntryArrayStride");
        long iOffName = readExportPointer(JVM_BASE, "gHotSpotVMIntConstantEntryNameOffset");
        long iOffVal = readExportPointer(JVM_BASE, "gHotSpotVMIntConstantEntryValueOffset");

        long koAddr = findStaticAddr(structs, stride, offType, offField, offAddr, "java_lang_Class", "_klass_offset");
        klass_offset = koAddr != 0 ? UNSAFE.getInt(koAddr) : 16;
        Klass_layout_helper_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Klass", "_layout_helper", 8L);
        Klass_access_flags_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Klass", "_access_flags", 0L);
        long kVtblLen = findFieldOffset(structs, stride, offType, offField, offOff, "Klass", "_vtable_len", -1L);
        if (kVtblLen < 0)
        {
            kVtblLen = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_vtable_len", -1L);
        }
        Klass_vtable_len_offset = kVtblLen;

        oopDesc_compressed_klass_offset = findFieldOffset(structs, stride, offType, offField, offOff, "oopDesc", "_metadata._compressed_klass", 8L);
        InstanceKlass_methods_offset = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_methods", 0x190L);
        long depOff = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_dep_context", -1L);
        if (depOff < 0)
        {
            depOff = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_dependencies", -1L);
        }
        long osrHeadOff = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_osr_nmethods_head", -1L);
        if (depOff < 0)
        {
            long jmidOff = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_methods_jmethod_ids", -1L);
            if (jmidOff > 0 && osrHeadOff > jmidOff && (osrHeadOff - jmidOff) >= 16L && (osrHeadOff - jmidOff) <= 32L)
            {
                depOff = jmidOff + 8L;
            }
        }
        InstanceKlass_dep_context_offset = depOff;
        InstanceKlass_osr_nmethods_head_offset = osrHeadOff;
        InstanceKlass_itable_len_offset = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_itable_len", -1L);
        InstanceKlass_SIZE = findTypeSize(types, tStride, tOffName, tOffSize, "InstanceKlass", -1L);
        vtableEntry_SIZE = findTypeSize(types, tStride, tOffName, tOffSize, "vtableEntry", 8L);
        Method_constMethod_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_constMethod", 0x8L);
        Method_access_flags_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_access_flags", 0x28L);
        Method_vtable_index_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_vtable_index", -1L);
        Method_flags_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_flags", 0x32L);
        Method_force_inline = findIntConstant(ints, iStride, iOffName, iOffVal, "Method::_force_inline", 0x2);
        Method_dont_inline = findIntConstant(ints, iStride, iOffName, iOffVal, "Method::_dont_inline", 0x4);
        Method_i2i_entry_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_i2i_entry", 0x38L);
        Method_from_compiled_entry_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_from_compiled_entry", 0x40L);
        Method_code_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_code", 0x48L);
        Method_method_data_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_method_data", -1L);
        Method_from_interpreted_entry_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Method", "_from_interpreted_entry", 0x50L);
        ENTRY_HOOK_SUPPORTED = Method_i2i_entry_offset > 0L
                && Method_from_compiled_entry_offset > 0L
                && Method_from_interpreted_entry_offset > 0L;
        Method_SIZE = findTypeSize(types, tStride, tOffName, tOffSize, "Method", 88L);

        ConstMethod_constants_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstMethod", "_constants", 0x8L);
        ConstMethod_code_size_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstMethod", "_code_size", 0x20L);
        ConstMethod_name_index_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstMethod", "_name_index", 0x22L);
        ConstMethod_signature_index_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstMethod", "_signature_index", 0x24L);
        ConstMethod_adapter_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstMethod", "_adapter", -1L);
        ConstMethod_flags_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstMethod", "_flags", -1L);
        ConstMethod_SIZE = findTypeSize(types, tStride, tOffName, tOffSize, "ConstMethod", 48L);
        AdapterHandlerEntry_i2c_entry_offset = findFieldOffset(structs, stride, offType, offField, offOff, "AdapterHandlerEntry", "_i2c_entry", -1L);
        AdapterHandlerEntry_c2i_entry_offset = findFieldOffset(structs, stride, offType, offField, offOff, "AdapterHandlerEntry", "_c2i_entry", -1L);
        ConstantPool_SIZE = findTypeSize(types, tStride, tOffName, tOffSize, "ConstantPool", 72L);

        Symbol_length_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Symbol", "_length", 0x4L);
        Symbol_body_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Symbol", "_body", 0x6L);

        nmethod_entry_point_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_entry_point", 0xD8L);
        nmethod_verified_entry_point_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_verified_entry_point", 0xE0L);
        nmethod_state_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_state", -1L);
        nmethod_in_use_state = findIntConstant(ints, iStride, iOffName, iOffVal, "nmethod::in_use", 0);
        nmethod_lock_count_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_lock_count", 0x140L);
        nmethod_comp_level_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_comp_level", 0x134L);
        nmethod_osr_link_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_osr_link", -1L);
        nmethod_metadata_offset_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_metadata_offset", -1L);
        nmethod_scopes_pcs_offset_offset = findFieldOffset(structs, stride, offType, offField, offOff, "nmethod", "_scopes_pcs_offset", -1L);
        CompiledMethod_method_offset = findFieldOffset(structs, stride, offType, offField, offOff, "CompiledMethod", "_method", -1L);
        CompiledMethod_mark_for_deopt_offset = findFieldOffset(structs, stride, offType, offField, offOff, "CompiledMethod", "_mark_for_deoptimization_status", -1L);
        CodeCache_heaps_addr = findStaticAddr(structs, stride, offType, offField, offAddr, "CodeCache", "_heaps");
        CodeHeap_memory_offset = findFieldOffset(structs, stride, offType, offField, offOff, "CodeHeap", "_memory", -1L);
        CodeHeap_log2_segment_size_offset = findFieldOffset(structs, stride, offType, offField, offOff, "CodeHeap", "_log2_segment_size", -1L);
        VirtualSpace_low_offset = findFieldOffset(structs, stride, offType, offField, offOff, "VirtualSpace", "_low", -1L);
        VirtualSpace_high_offset = findFieldOffset(structs, stride, offType, offField, offOff, "VirtualSpace", "_high", -1L);
        long gaLen = findFieldOffset(structs, stride, offType, offField, offOff, "GrowableArrayBase", "_len", -1L);
        if (gaLen < 0L)
        {
            gaLen = findFieldOffset(structs, stride, offType, offField, offOff, "GenericGrowableArray", "_len", -1L);
        }
        GrowableArray_len_offset = gaLen;
        long gaData = findFieldOffset(structs, stride, offType, offField, offOff, "GrowableArrayView<CodeHeap*>", "_data", -1L);
        if (gaData < 0L)
        {
            gaData = findFieldOffset(structs, stride, offType, offField, offOff, "GrowableArray<CodeHeap*>", "_data", -1L);
        }
        GrowableArray_data_offset = gaData;
        Klass_java_mirror_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Klass", "_java_mirror", 0x70L);
        Klass_next_link_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Klass", "_next_link", 0x88L);
        long coBaseAddr = findStaticAddr(structs, stride, offType, offField, offAddr, "CompressedOops", "_narrow_oop._base");
        long coShiftAddr = findStaticAddr(structs, stride, offType, offField, offAddr, "CompressedOops", "_narrow_oop._shift");
        CompressedOops_base = coBaseAddr != 0L ? UNSAFE.getLong(coBaseAddr) : 0L;
        CompressedOops_shift = coShiftAddr != 0L ? UNSAFE.getInt(coShiftAddr) : 0;
        JavaThread_osthread_offset = findFieldOffset(structs, stride, offType, offField, offOff, "JavaThread", "_osthread", 0x228L);
        OSThread_thread_id_offset = findFieldOffset(structs, stride, offType, offField, offOff, "OSThread", "_thread_id", 0x28L);
        long eetopOff = -1L;
        try {
            eetopOff = UNSAFE.objectFieldOffset(Thread.class, "eetop");
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:219", ignored); 
        }
        Thread_eetop_offset = eetopOff;
        ClassLoaderDataGraph_head_addr = findStaticAddr(structs, stride, offType, offField, offAddr, "ClassLoaderDataGraph", "_head");
        ClassLoaderData_next_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ClassLoaderData", "_next", 0x70L);
        ClassLoaderData_klasses_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ClassLoaderData", "_klasses", 0x38L);
        ClassLoaderData_unloading_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ClassLoaderData", "_unloading", -1L);
        InstanceKlass_init_state_offset = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_init_state", 0x133L);
        InstanceKlass_loaded_state = findIntConstant(ints, iStride, iOffName, iOffVal, "InstanceKlass::loaded", 1);
        InstanceKlass_linked_state = findIntConstant(ints, iStride, iOffName, iOffVal, "InstanceKlass::linked", 2);
        InstanceKlass_constants_offset = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_constants", 0xE0L);
        InstanceKlass_fields_offset = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_fields", 0x1C0L);
        InstanceKlass_java_fields_count_offset = findFieldOffset(structs, stride, offType, offField, offOff, "InstanceKlass", "_java_fields_count", 0x12EL);
        ConstantPool_tags_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstantPool", "_tags", 0x8L);
        ConstantPool_cache_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstantPool", "_cache", 0x10L);
        ConstantPool_length_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstantPool", "_length", 0x3CL);
        ConstantPoolCache_resolved_references_offset = findFieldOffset(structs, stride, offType, offField, offOff, "ConstantPoolCache", "_resolved_references", 0x10L);
        METHOD_VTABLE_PTR = sampleMethodVtable(boot_AliceHotSpot.class, true);
        long sharedVt = sampleMethodVtable(Object.class, false);
        SHARED_METHOD_VTABLE_PTR = (sharedVt != 0L && sharedVt != METHOD_VTABLE_PTR) ? sharedVt : 0L;
    }

    private boot_AliceHotSpot()
    {}

    private static final byte RET_OPCODE = (byte) Integer.parseInt("c3", 16);

    static final String dllSuffix()
    {
        return new String(new char[]{'.', 'd', 'l', 'l'});
    }

    static final java.lang.invoke.MethodHandles.Lookup TRUSTED_LOOKUP =
            boot_VaultKey.bootstrapTrustedLookup();

    private static final Unsafe acquireUnsafe()
    {
        return (Unsafe) boot_VaultKey.bootstrapInternalUnsafe();
    }

    // --- Locate jvm.dll base without Win32 API calls ---
    private static final long locateJvmBase()
    {
        Class<?> probe = boot_AliceHotSpot.class;
        for (int off : new int[] { 16, 24, 12, 8, 32 })
        {
            long klass = UNSAFE.getLong(probe, (long) off);
            if (klass <= 0x10000000L || (klass & 7L) != 0) continue;
            long vtbl = UNSAFE.getLong(klass);
            if (vtbl <= 0x7FF000000000L || (vtbl & 7L) != 0) continue;
            long base = walkBackToPeHeader(vtbl, 32 * 1024 * 1024);
            if (base != 0) return base;
        }
        return 0;
    }

    private static final long walkBackToPeHeader(long codeOrDataPtr, int maxBackBytes)
    {
        long page = codeOrDataPtr & ~0xFFFL;
        int steps = maxBackBytes >>> 12;
        for (int i = 0; i < steps; i++, page -= 0x1000L)
        {
            if (page < 0x10000L) break;
            if ((UNSAFE.getShort(page) & 0xFFFF) == 0x5A4D)
            {
                int lfanew = UNSAFE.getInt(page + 0x3C);
                if (lfanew > 0 && lfanew < 0x1000 && UNSAFE.getInt(page + lfanew) == 0x00004550)
                {
                    return page;
                }
            }
        }
        return 0;
    }

    private static final long locateImportModuleBase(long peBase, String targetDllLower)
    {
        int lfanew = UNSAFE.getInt(peBase + 0x3C);
        long opt = peBase + lfanew + 24L;
        int impRva = UNSAFE.getInt(opt + 112L + 8L); // DataDirectory[1] = IMPORT
        if (impRva == 0) return 0;
        long desc = peBase + (impRva & 0xFFFFFFFFL);
        for (int i = 0; i < 256; i++, desc += 20L)
        {
            int nameRva = UNSAFE.getInt(desc + 12L);
            int firstThunk = UNSAFE.getInt(desc + 16L);
            if (nameRva == 0 && firstThunk == 0) break;
            if (nameRva == 0 || firstThunk == 0) continue;
            String dllName = readCString(peBase + (nameRva & 0xFFFFFFFFL)).toLowerCase();
            if (dllName.equals(targetDllLower))
            {
                long fnAddr = UNSAFE.getLong(peBase + (firstThunk & 0xFFFFFFFFL));
                if (fnAddr != 0)
                {
                    return walkBackToPeHeader(fnAddr, 16 * 1024 * 1024);
                }
            }
        }
        return 0;
    }

    private static final String readCString(long addr)
    {
        if (addr == 0) return "";
        StringBuilder sb = new StringBuilder(32);
        for (int i = 0; i < 512; i++)
        {
            byte b = UNSAFE.getByte(addr + i);
            if (b == 0) break;
            sb.append((char) (b & 0xFF));
        }
        return sb.toString();
    }

    private static final String readUtf16(long addr, int byteLen)
    {
        int chars = byteLen >>> 1;
        char[] buf = new char[chars];
        for (int i = 0; i < chars; i++)
        {
            buf[i] = UNSAFE.getChar(addr + (long) i * 2L);
        }
        return new String(buf);
    }

    // --- PE Export Lookup (memory) ---
    private static final long lookupExport(long moduleBase, String name)
    {
        if (moduleBase == 0 || name == null) return 0;
        int lfanew = UNSAFE.getInt(moduleBase + 0x3C);
        long opt = moduleBase + lfanew + 24L;
        int expRva = UNSAFE.getInt(opt + 112L);
        int expSize = UNSAFE.getInt(opt + 112L + 4L);
        if (expRva == 0) return 0;
        long exp = moduleBase + (expRva & 0xFFFFFFFFL);
        int numNames = UNSAFE.getInt(exp + 24L);
        long addrTable = moduleBase + (UNSAFE.getInt(exp + 28L) & 0xFFFFFFFFL);
        long nameTable = moduleBase + (UNSAFE.getInt(exp + 32L) & 0xFFFFFFFFL);
        long ordTable = moduleBase + (UNSAFE.getInt(exp + 36L) & 0xFFFFFFFFL);

        int lo = 0, hi = numNames - 1;
        while (lo <= hi)
        {
            int mid = (lo + hi) >>> 1;
            int nRva = UNSAFE.getInt(nameTable + (long) mid * 4L);
            String cur = readCString(moduleBase + (nRva & 0xFFFFFFFFL));
            int cmp = cur.compareTo(name);
            if (cmp < 0)
            {
                lo = mid + 1;
            } else if (cmp > 0)
            {
                hi = mid - 1;
            } else
            {
                int ord = UNSAFE.getShort(ordTable + (long) mid * 2L) & 0xFFFF;
                int fnRva = UNSAFE.getInt(addrTable + (long) ord * 4L);
                long fnRvaU = fnRva & 0xFFFFFFFFL;
                if (fnRvaU >= (expRva & 0xFFFFFFFFL) && fnRvaU < (expRva & 0xFFFFFFFFL) + (expSize & 0xFFFFFFFFL))
                {
                    return resolveForwardedExport(readCString(moduleBase + fnRvaU));
                }
                return moduleBase + fnRvaU;
            }
        }
        return 0;
    }

    private static final long lookupExportByOrdinal(long moduleBase, int ordinal)
    {
        if (moduleBase == 0) return 0;
        int lfanew = UNSAFE.getInt(moduleBase + 0x3C);
        long opt = moduleBase + lfanew + 24L;
        int expRva = UNSAFE.getInt(opt + 112L);
        int expSize = UNSAFE.getInt(opt + 112L + 4L);
        if (expRva == 0) return 0;
        long exp = moduleBase + (expRva & 0xFFFFFFFFL);
        int ordBase = UNSAFE.getInt(exp + 16L);
        int numFuncs = UNSAFE.getInt(exp + 20L);
        int idx = ordinal - ordBase;
        if (idx < 0 || idx >= numFuncs) return 0;
        long addrTable = moduleBase + (UNSAFE.getInt(exp + 28L) & 0xFFFFFFFFL);
        long fnRvaU = UNSAFE.getInt(addrTable + (long) idx * 4L) & 0xFFFFFFFFL;
        if (fnRvaU >= (expRva & 0xFFFFFFFFL) && fnRvaU < (expRva & 0xFFFFFFFFL) + (expSize & 0xFFFFFFFFL))
        {
            return resolveForwardedExport(readCString(moduleBase + fnRvaU));
        }
        return moduleBase + fnRvaU;
    }

    private static final long resolveForwardedExport(String forward)
    {
        int dot = forward.indexOf('.');
        if (dot <= 0) return 0;
        String modName = forward.substring(0, dot).toLowerCase() + dllSuffix();
        String sym = forward.substring(dot + 1);
        long modBase = resolveModuleBase(modName);
        if (modBase == 0) return 0;
        if (sym.startsWith("#"))
        {
            return lookupExportByOrdinal(modBase, Integer.parseInt(sym.substring(1)));
        }
        return lookupExport(modBase, sym);
    }

    private static final long readExportPointer(long modBase, String sym)
    {
        long addr = lookupExport(modBase, sym);
        return addr == 0 ? 0 : UNSAFE.getLong(addr);
    }

    // --- VMStructs queries ---
    private static final long findFieldOffset(long structs, long stride, long offType, long offField, long offOff,
                                        String owner, String field, long fallback)
                                        {
        if (structs == 0 || stride == 0) return fallback;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = structs + (long) i * stride;
            long typePtr = UNSAFE.getLong(entryAddr + offType);
            if (typePtr == 0) break;
            long fieldPtr = UNSAFE.getLong(entryAddr + offField);
            if (fieldPtr != 0 && readCString(typePtr).equals(owner) && readCString(fieldPtr).equals(field))
            {
                return UNSAFE.getLong(entryAddr + offOff);
            }
        }
        return fallback;
    }

    private static final long findStaticAddr(long structs, long stride, long offType, long offField, long offAddr,
                                       String owner, String field)
                                       {
        if (structs == 0 || stride == 0) return 0;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = structs + (long) i * stride;
            long typePtr = UNSAFE.getLong(entryAddr + offType);
            if (typePtr == 0) break;
            long fieldPtr = UNSAFE.getLong(entryAddr + offField);
            if (fieldPtr != 0 && readCString(typePtr).equals(owner) && readCString(fieldPtr).equals(field))
            {
                return UNSAFE.getLong(entryAddr + offAddr);
            }
        }
        return 0;
    }

    private static final long findTypeSize(long types, long stride, long offName, long offSize, String name, long fallback)
    {
        if (types == 0 || stride == 0) return fallback;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = types + (long) i * stride;
            long namePtr = UNSAFE.getLong(entryAddr + offName);
            if (namePtr == 0) break;
            if (readCString(namePtr).equals(name))
            {
                return UNSAFE.getLong(entryAddr + offSize);
            }
        }
        return fallback;
    }

    private static final int findIntConstant(long ints, long stride, long offName, long offVal, String name, int fallback)
    {
        if (ints == 0 || stride == 0) return fallback;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = ints + (long) i * stride;
            long namePtr = UNSAFE.getLong(entryAddr + offName);
            if (namePtr == 0) break;
            if (readCString(namePtr).equals(name))
            {
                return UNSAFE.getInt(entryAddr + offVal);
            }
        }
        return fallback;
    }

    private static final long readPeImageSize(long peBase)
    {
        if (peBase <= 0x10000L) return 0L;
        int lfanew = UNSAFE.getInt(peBase + 0x3CL);
        if (lfanew <= 0 || lfanew >= 0x1000) return 0L;
        long size = UNSAFE.getInt(peBase + lfanew + 24L + 56L) & 0xFFFFFFFFL;
        return (size >= 0x100000L && size <= 0x20000000L) ? size : 0L;
    }

    static final boolean isInsideJvmImage(long addr)
    {
        return JVM_BASE != 0L && JVM_SIZE > 0L && addr >= JVM_BASE && addr < (JVM_BASE + JVM_SIZE);
    }

    private static final long sampleMethodVtable(Class<?> holder, boolean requireJvmImage)
    {
        try
        {
            long ik = UNSAFE.getLong(holder, (long) klass_offset);
            if (!isPlausibleMetadataPtr(ik)) return 0L;
            long methodsArr = UNSAFE.getLong(ik + InstanceKlass_methods_offset);
            if (!isPlausibleMetadataPtr(methodsArr)) return 0L;
            int len = UNSAFE.getInt(methodsArr);
            if (len <= 0 || len > 65535) return 0L;
            long m = UNSAFE.getLong(methodsArr + 8L);
            if (!isPlausibleMetadataPtr(m)) return 0L;
            long vt = UNSAFE.getLong(m);
            if (!isPlausibleMetadataPtr(vt)) return 0L;
            if (requireJvmImage && !isInsideJvmImage(vt)) return 0L;
            return vt;
        } catch (Throwable ignored)
        {
            return 0L;
        }
    }

    static final boolean isInstanceKlassLinked(long ik)
    {
        if (!isPlausibleMetadataPtr(ik)) return false;
        if (InstanceKlass_init_state_offset <= 0L) return true;
        return (UNSAFE.getByte(ik + InstanceKlass_init_state_offset) & 0xFF) >= InstanceKlass_linked_state;
    }

    static final boolean isValidMethodPtr(long method)
    {
        if (!isPlausibleMetadataPtr(method)) return false;
        long vt = UNSAFE.getLong(method);
        if (METHOD_VTABLE_PTR != 0L)
        {
            if (vt != METHOD_VTABLE_PTR && (SHARED_METHOD_VTABLE_PTR == 0L || vt != SHARED_METHOD_VTABLE_PTR))
            {
                return false;
            }
        } else if (!isInsideJvmImage(vt))
        {
            return false;
        }
        long cm = UNSAFE.getLong(method + Method_constMethod_offset);
        return isPlausibleMetadataPtr(cm);
    }

    static final boolean isValidLiveNMethod(long nmethod, long expectedMethod)
    {
        if (!isPlausibleMetadataPtr(nmethod)) return false;
        if (!hasKnownCodeCacheRanges() || !isInsideCodeCache(nmethod)) return false;
        long vt = UNSAFE.getLong(nmethod);
        if (!isInsideJvmImage(vt)) return false;
        if (expectedMethod != 0L && CompiledMethod_method_offset > 0L)
        {
            if (UNSAFE.getLong(nmethod + CompiledMethod_method_offset) != expectedMethod)
            {
                return false;
            }
        }
        if (nmethod_state_offset > 0L)
        {
            if ((UNSAFE.getByte(nmethod + nmethod_state_offset) & 0xFF) != (nmethod_in_use_state & 0xFF))
            {
                return false;
            }
        }
        return true;
    }

    // --- HotSpot InstanceKlass / Method / ConstMethod / Symbol helpers (AliceAPI MethodInjector names) ---
    static final long getKlass(Class<?> clazz)
    {
        return UNSAFE.getLong(clazz, (long) klass_offset);
    }

    static final boolean isPlausibleMetadataPtr(long ptr) {
        return ptr > 0x10000L && ptr < 0x0000800000000000L && (ptr & 7L) == 0L;
    }

    private static final boolean isPlausibleSymbolPtr(long ptr) {
        return ptr > 0x10000L && ptr < 0x0000800000000000L && (ptr & 1L) == 0L;
    }

    static final String readSymbol(long symbolPtr) {
        if (!isPlausibleSymbolPtr(symbolPtr)) {
            return "";
        }
        int len = UNSAFE.getShort(symbolPtr + Symbol_length_offset) & 0xFFFF;
        if (len <= 0 || len > 4096) {
            return "";
        }
        byte[] bytes = new byte[len];
        for (int i = 0; i < len; i++) {
            bytes[i] = UNSAFE.getByte(symbolPtr + Symbol_body_offset + i);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static final Class<?>[] getLoadedClassesDirect() {
        if (ClassLoaderDataGraph_head_addr == 0L) {
            return null;
        }
        try {
            java.util.ArrayList<Class<?>> list = new java.util.ArrayList<Class<?>>(8192);
            long cld = UNSAFE.getLong(ClassLoaderDataGraph_head_addr);
            int cldGuard = 0;
            while (isPlausibleMetadataPtr(cld) && cldGuard++ < 65536) {
                boolean unloading = ClassLoaderData_unloading_offset >= 0L
                        && UNSAFE.getByte(cld + ClassLoaderData_unloading_offset) != 0;
                if (!unloading) {
                    long klass = UNSAFE.getLong(cld + ClassLoaderData_klasses_offset);
                    int kGuard = 0;
                    while (isPlausibleMetadataPtr(klass) && kGuard++ < 262144) {
                        int lh = UNSAFE.getInt(klass + Klass_layout_helper_offset);
                        boolean ok = true;
                        if (lh > 0 && InstanceKlass_init_state_offset > 0L) {
                            int st = UNSAFE.getByte(klass + InstanceKlass_init_state_offset) & 0xFF;
                            if (st < InstanceKlass_loaded_state) {
                                ok = false;
                            }
                        }
                        if (ok) {
                            long mirrorHandle = UNSAFE.getLong(klass + Klass_java_mirror_offset);
                            if (isPlausibleMetadataPtr(mirrorHandle) && UNSAFE.getLong(mirrorHandle) != 0L) {
                                Object mirror = UNSAFE.getUncompressedObject(mirrorHandle);
                                if (mirror instanceof Class<?>) {
                                    list.add((Class<?>) mirror);
                                }
                            }
                        }
                        klass = UNSAFE.getLong(klass + Klass_next_link_offset);
                    }
                }
                cld = UNSAFE.getLong(cld + ClassLoaderData_next_offset);
            }
            return list.isEmpty() ? null : list.toArray(new Class<?>[0]);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:562", ignored); 
            return null;
        }
    }

    static final long findMethod(Class<?> holder, String name, String desc) {
        if (holder == null || holder.isPrimitive() || holder.isArray()) {
            return 0L;
        }
        long instanceKlass = getKlass(holder);
        if (!isPlausibleMetadataPtr(instanceKlass)) {
            return 0L;
        }
        long methodsArr = UNSAFE.getLong(instanceKlass + InstanceKlass_methods_offset);
        if (!isPlausibleMetadataPtr(methodsArr)) {
            return 0L;
        }
        int len = UNSAFE.getInt(methodsArr); // Array<Method*>::_length at +0
        if (len <= 0 || len > 65535) {
            return 0L;
        }
        for (int i = 0; i < len; i++) {
            long methodPtr = UNSAFE.getLong(methodsArr + 8L + (long) i * 8L);
            if (!isValidMethodPtr(methodPtr)) {
                continue;
            }
            long constMethod = UNSAFE.getLong(methodPtr + Method_constMethod_offset);
            if (!isPlausibleMetadataPtr(constMethod)) {
                continue;
            }
            long constantPool = UNSAFE.getLong(constMethod + ConstMethod_constants_offset);
            if (!isPlausibleMetadataPtr(constantPool)) {
                continue;
            }
            int nameIdx = UNSAFE.getShort(constMethod + ConstMethod_name_index_offset) & 0xFFFF;
            int sigIdx = UNSAFE.getShort(constMethod + ConstMethod_signature_index_offset) & 0xFFFF;
            if (nameIdx == 0 || sigIdx == 0) {
                continue;
            }
            long nameSym = UNSAFE.getLong(constantPool + ConstantPool_SIZE + (long) nameIdx * 8L);
            long sigSym = UNSAFE.getLong(constantPool + ConstantPool_SIZE + (long) sigIdx * 8L);
            if (readSymbol(nameSym).equals(name) && readSymbol(sigSym).equals(desc)) {
                return methodPtr;
            }
        }
        return 0L;
    }

    private static final long getCompiledEntry(long method)
    {
        return method != 0 ? UNSAFE.getLong(method + Method_from_compiled_entry_offset) : 0;
    }

    private static final void setCompiledEntry(long method, long neo)
    {
        if (method != 0) UNSAFE.putLong(method + Method_from_compiled_entry_offset, neo);
    }

    private static final long getInterpretedEntry(long method)
    {
        return method != 0 ? UNSAFE.getLong(method + Method_from_interpreted_entry_offset) : 0;
    }

    private static final void setInterpretedEntry(long method, long neo)
    {
        if (method != 0) UNSAFE.putLong(method + Method_from_interpreted_entry_offset, neo);
    }

    static final long getBytecodeAddress(long constMethod)
    {
        return constMethod + ConstMethod_SIZE;
    }

    static final int getCodeSize(long constMethod)
    {
        return UNSAFE.getShort(constMethod + ConstMethod_code_size_offset) & 0xFFFF;
    }

    static final long[] listMethods(Class<?> holder) {
        if (holder == null || holder.isPrimitive() || holder.isArray()) {
            return new long[0];
        }
        long instanceKlass = getKlass(holder);
        if (!isPlausibleMetadataPtr(instanceKlass)) {
            return new long[0];
        }
        long methodsArr = UNSAFE.getLong(instanceKlass + InstanceKlass_methods_offset);
        if (!isPlausibleMetadataPtr(methodsArr)) {
            return new long[0];
        }
        int len = UNSAFE.getInt(methodsArr);
        if (len <= 0 || len > 65535) {
            return new long[0];
        }
        long[] out = new long[len];
        for (int i = 0; i < len; i++) {
            long m = UNSAFE.getLong(methodsArr + 8L + (long) i * 8L);
            out[i] = isValidMethodPtr(m) ? m : 0L;
        }
        return out;
    }

    static final String getMethodName(long method) {
        if (!isPlausibleMetadataPtr(method)) {
            return "";
        }
        long constMethod = UNSAFE.getLong(method + Method_constMethod_offset);
        if (!isPlausibleMetadataPtr(constMethod)) {
            return "";
        }
        long constantPool = UNSAFE.getLong(constMethod + ConstMethod_constants_offset);
        if (!isPlausibleMetadataPtr(constantPool)) {
            return "";
        }
        int nameIdx = UNSAFE.getShort(constMethod + ConstMethod_name_index_offset) & 0xFFFF;
        if (nameIdx == 0) {
            return "";
        }
        long nameSym = UNSAFE.getLong(constantPool + ConstantPool_SIZE + (long) nameIdx * 8L);
        return readSymbol(nameSym);
    }

    static final String getMethodDesc(long method) {
        if (!isPlausibleMetadataPtr(method)) {
            return "";
        }
        long constMethod = UNSAFE.getLong(method + Method_constMethod_offset);
        if (!isPlausibleMetadataPtr(constMethod)) {
            return "";
        }
        long constantPool = UNSAFE.getLong(constMethod + ConstMethod_constants_offset);
        if (!isPlausibleMetadataPtr(constantPool)) {
            return "";
        }
        int sigIdx = UNSAFE.getShort(constMethod + ConstMethod_signature_index_offset) & 0xFFFF;
        if (sigIdx == 0) {
            return "";
        }
        long sigSym = UNSAFE.getLong(constantPool + ConstantPool_SIZE + (long) sigIdx * 8L);
        return readSymbol(sigSym);
    }

    static final int getMethodAccessFlags(long method) {
        return isPlausibleMetadataPtr(method) ? UNSAFE.getInt(method + Method_access_flags_offset) : 0;
    }

    private static final void setMethodAccessFlags(long method, int accessFlags)
    {
        if (method != 0)
        {
            UNSAFE.putInt(method + Method_access_flags_offset, accessFlags);
            UNSAFE.storeFence();
        }
    }

    static final void restoreMethodAccessFlagsNoJit(long method, int origAccessFlags)
    {
        if (method != 0)
        {
            if (Method_flags_offset > 0)
            {
                short flags = UNSAFE.getShort(null, method + Method_flags_offset);
                UNSAFE.putShort(null, method + Method_flags_offset, (short) ((flags & ~Method_force_inline) | Method_dont_inline));
            }
            UNSAFE.putInt(method + Method_access_flags_offset, origAccessFlags | JVM_ACC_NO_JIT_MASK);
            UNSAFE.storeFence();
        }
    }

    static final void restoreMethodCompilable(long method, int origAccessFlags) {
        if (method == 0L) {
            return;
        }
        if (Method_flags_offset > 0) {
            byte flags = UNSAFE.getByte(null, method + Method_flags_offset);
            UNSAFE.putByte(null, method + Method_flags_offset, (byte) (flags & ~Method_dont_inline));
        }
        int cleared = origAccessFlags & ~(JVM_ACC_NOT_C1_COMPILABLE | JVM_ACC_NOT_C2_COMPILABLE | JVM_ACC_NOT_C2_OSR_COMPILABLE);
        UNSAFE.putInt(method + Method_access_flags_offset, cleared);
        UNSAFE.fullFence();
    }

    private static final long getUnverifiedEntryPoint(long method)
    {
        if (!isValidMethodPtr(method)) return 0L;
        long nmethod = UNSAFE.getLong(method + Method_code_offset);
        if (!isValidLiveNMethod(nmethod, method)) return 0L;
        return UNSAFE.getLong(nmethod + nmethod_entry_point_offset);
    }

    private static final long getVerifiedEntryPoint(long method)
    {
        if (!isValidMethodPtr(method)) return 0L;
        long nmethod = UNSAFE.getLong(method + Method_code_offset);
        if (!isValidLiveNMethod(nmethod, method)) return 0L;
        return UNSAFE.getLong(nmethod + nmethod_verified_entry_point_offset);
    }

    static final byte[] readBytes(long address, int len)
    {
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++)
        {
            out[i] = UNSAFE.getByte(address + i);
        }
        return out;
    }

    static final void putBytes(long address, byte[] data)
    {
        if (address == 0 || data == null || data.length == 0) return;
        int len = data.length;
        if (len == 1)
        {
            UNSAFE.putByte(null, address, data[0]);
            UNSAFE.storeFence();
            return;
        }
        if (len == 2)
        {
            short v = (short) ((data[0] & 0xFF) | ((data[1] & 0xFF) << 8));
            UNSAFE.putShort(null, address, v);
            UNSAFE.storeFence();
            return;
        }
        if (len <= 4)
        {
            int cur = UNSAFE.getInt(null, address);
            int mask = (len == 4) ? -1 : ((1 << (len * 8)) - 1);
            int val = 0;
            for (int i = 0; i < len; i++)
            {
                val |= (data[i] & 0xFF) << (i * 8);
            }
            UNSAFE.putInt(null, address, (cur & ~mask) | val);
            UNSAFE.storeFence();
            return;
        }
        if (len <= 8)
        {
            long cur = UNSAFE.getLong(null, address);
            long mask = (len == 8) ? -1L : ((1L << (len * 8)) - 1L);
            long val = 0L;
            for (int i = 0; i < len; i++)
            {
                val |= (data[i] & 0xFFL) << (i * 8);
            }
            UNSAFE.putLong(null, address, (cur & ~mask) | val);
            UNSAFE.storeFence();
            return;
        }
        writeBytes(address, data);
        UNSAFE.storeFence();
    }

    private static final long getVtableStart(long ik)
    {
        if (ik == 0L || InstanceKlass_SIZE <= 0L) return 0L;
        return ik + ((InstanceKlass_SIZE + 7L) & ~7L);
    }

    static final int getVtableLength(long ik)
    {
        if (ik == 0L || Klass_vtable_len_offset <= 0L) return 0;
        int len = UNSAFE.getInt(ik + Klass_vtable_len_offset);
        return (len > 0 && len < 65536) ? len : 0;
    }

    private static final int getItableLength(long ik)
    {
        if (ik == 0L || InstanceKlass_itable_len_offset <= 0L) return 0;
        int len = UNSAFE.getInt(ik + InstanceKlass_itable_len_offset);
        return (len > 0 && len < 65536) ? len : 0;
    }

    static final long getVtableSlotAddress(long ik, int index)
    {
        if (index < 0 || vtableEntry_SIZE <= 0L) return 0L;
        int len = getVtableLength(ik);
        if (index >= len) return 0L;
        long start = getVtableStart(ik);
        return start != 0L ? (start + (long) index * vtableEntry_SIZE) : 0L;
    }

    static final long getMethodAtSlot(long slotAddr)
    {
        return slotAddr != 0L ? UNSAFE.getLong(slotAddr) : 0L;
    }

    static final void setMethodAtSlot(long slotAddr, long methodPtr)
    {
        if (slotAddr != 0L && methodPtr != 0L)
        {
            UNSAFE.putLong(slotAddr, methodPtr);
            UNSAFE.storeFence();
        }
    }

    /**
     * Scans HotSpot {@code InstanceKlass} itable method entries for any slot holding {@code targetMethod}.
     * Layout: immediately after vtable, a null-terminated table of {@code itableOffsetEntry}
     * ({@code Klass* _interface} + {@code int _offset} + 4B pad = 16B each), followed by
     * {@code itableMethodEntry} ({@code Method* _method} = 8B each) up to {@code _itable_len * 8}.
     */
    static final long[] findItableSlotsForMethod(long ik, long targetMethod)
    {
        if (ik == 0L || targetMethod == 0L) return new long[0];
        int vlen = getVtableLength(ik);
        int ilen = getItableLength(ik);
        if (ilen <= 0 || vtableEntry_SIZE <= 0L) return new long[0];
        long vstart = getVtableStart(ik);
        if (vstart == 0L) return new long[0];
        long itableStart = vstart + (long) vlen * vtableEntry_SIZE;
        long itableEnd = itableStart + (long) ilen * 8L;
        long offsetCursor = itableStart;
        long minMethodTableStart = Long.MAX_VALUE;
        while (offsetCursor + 16L <= itableEnd)
        {
            long iface = UNSAFE.getLong(offsetCursor);
            if (iface == 0L)
            {
                offsetCursor += 16L;
                break;
            }
            int byteOff = UNSAFE.getInt(offsetCursor + 8L);
            if (byteOff > 0)
            {
                long mStart = ik + (byteOff & 0xFFFFFFFFL);
                if (mStart >= itableStart && mStart < itableEnd && mStart < minMethodTableStart)
                {
                    minMethodTableStart = mStart;
                }
            }
            offsetCursor += 16L;
        }
        long scanStart = (minMethodTableStart != Long.MAX_VALUE && minMethodTableStart >= offsetCursor)
                ? minMethodTableStart
                : offsetCursor;
        if (scanStart < itableStart || scanStart >= itableEnd) return new long[0];
        int count = 0;
        for (long a = scanStart; a + 8L <= itableEnd; a += 8L)
        {
            if (UNSAFE.getLong(a) == targetMethod) count++;
        }
        if (count == 0) return new long[0];
        long[] slots = new long[count];
        int idx = 0;
        for (long a = scanStart; a + 8L <= itableEnd && idx < count; a += 8L)
        {
            if (UNSAFE.getLong(a) == targetMethod)
            {
                slots[idx++] = a;
            }
        }
        return slots;
    }

    /**
     * Reads HotSpot's native function pointer slot ({@code Method + sizeof(Method)}),
     * preserving mcst12345's {@code MethodInjector.getNativePointer} naming.
     */
    static final long getNativePointer(long method)
    {
        return (method != 0 && Method_SIZE > 0) ? UNSAFE.getLong(method + Method_SIZE) : 0L;
    }

    /**
     * Overwrites HotSpot's native function pointer slot ({@code Method + sizeof(Method)}),
     * preserving mcst12345's {@code MethodInjector.setNativePointer} naming.
     */
    static final void setNativePointer(long method, long value)
    {
        if (method != 0 && Method_SIZE > 0 && value != 0)
        {
            UNSAFE.putLong(method + Method_SIZE, value);
        }
    }

    private static volatile long ENTRY_HOOK_STUB_PAGE;

    /**
     * Lazily allocates a single 4KB RWX stub page containing x86-64 leaf early-return stubs for
     * HotSpot 17 {@code Method::_i2i_entry}, {@code Method::_from_interpreted_entry}, and
     * {@code Method::_from_compiled_entry}.
     * Returns {@code [i2iStub, interpStub, compiledStub]} matching the exact return type & boolean flag.
     */
    static final long[] entryHookStubsFor(char returnTypeChar, boolean returnTrueBool)
    {
        if (!ENTRY_HOOK_SUPPORTED) return null;
        long page = ENTRY_HOOK_STUB_PAGE;
        if (page == 0L)
        {
            synchronized (boot_AliceHotSpot.class)
            {
                page = ENTRY_HOOK_STUB_PAGE;
                if (page == 0L)
                {
                    page = allocateExecutable(4096L);
                    if (page != 0L)
                    {
                        for (int i = 0; i < 4096; i++)
                        {
                            UNSAFE.putByte(null, page + i, (byte) 0xCC);
                        }
                        // HotSpot x64 template interpreter ABI: [rsp] = return PC, r13 = sender_sp
                        // +0x00: void -> pop rcx; mov rsp, r13; jmp rcx
                        writeBytes(page + 0x00L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });
                        // +0x10: zero/false/null -> pop rcx; mov rsp, r13; xor eax, eax; jmp rcx
                        writeBytes(page + 0x10L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x31, (byte) 0xC0, (byte) 0xFF, (byte) 0xE1 });
                        // +0x20: true -> pop rcx; mov rsp, r13; mov eax, 1; jmp rcx
                        writeBytes(page + 0x20L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xB8, 0x01, 0x00, 0x00, 0x00, (byte) 0xFF, (byte) 0xE1 });
                        // +0x30: float/double 0.0 -> pop rcx; mov rsp, r13; xorps xmm0, xmm0; jmp rcx
                        writeBytes(page + 0x30L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x0F, 0x57, (byte) 0xC0, (byte) 0xFF, (byte) 0xE1 });
                        // HotSpot x64 compiled VEP ABI: [rsp] = return PC, caller cleans stack args
                        // +0x40: void -> ret
                        writeBytes(page + 0x40L, new byte[]{ RET_OPCODE });
                        // +0x50: zero/false/null -> xor eax, eax; ret
                        writeBytes(page + 0x50L, new byte[]{ 0x31, (byte) 0xC0, RET_OPCODE });
                        // +0x60: true -> mov eax, 1; ret
                        writeBytes(page + 0x60L, new byte[]{ (byte) 0xB8, 0x01, 0x00, 0x00, 0x00, RET_OPCODE });
                        // +0x70: float/double 0.0 -> xorps xmm0, xmm0; ret
                        writeBytes(page + 0x70L, new byte[]{ 0x0F, 0x57, (byte) 0xC0, RET_OPCODE });
                        UNSAFE.fullFence();
                        ENTRY_HOOK_STUB_PAGE = page;
                    }
                }
            }
        }
        if (page == 0L) return null;
        switch (returnTypeChar)
        {
            case 'V':
                return new long[]{ page + 0x00L, page + 0x00L, page + 0x40L };
            case 'Z':
                if (returnTrueBool)
                {
                    return new long[]{ page + 0x20L, page + 0x20L, page + 0x60L };
                }
                return new long[]{ page + 0x10L, page + 0x10L, page + 0x50L };
            case 'B':
            case 'C':
            case 'S':
            case 'I':
            case 'J':
            case 'L':
            case '[':
                return new long[]{ page + 0x10L, page + 0x10L, page + 0x50L };
            case 'F':
            case 'D':
                return new long[]{ page + 0x30L, page + 0x30L, page + 0x70L };
            default:
                return null;
        }
    }

    private static final Object TRAMPOLINE_SLAB_LOCK = new Object();
    private static final java.util.Map<Long, long[]> SUPER_TRAMPOLINES = new HashMap<>();
    private static final java.util.Map<Long, long[]> PASSTHROUGH_STUBS = new HashMap<>();
    private static final java.util.Map<String, long[]> CONSTANT_RETURN_STUBS = new HashMap<>();
    private static final int TRAMPOLINE_SLAB_BYTES = 65536;
    private static long currentTrampolineSlabBase;
    private static int currentTrampolineSlabUsed;
    private static volatile long[] OWN_STUB_RANGES = new long[0];

    private static volatile long[] CODEHEAP_MEM_PTRS;
    private static volatile boolean CODECACHE_PROBED;

    static final void recordOwnStubRange(long base, long size)
    {
        if (base <= 0x10000L || size <= 0L) return;
        synchronized (TRAMPOLINE_SLAB_LOCK)
        {
            long[] prev = OWN_STUB_RANGES;
            long[] next = java.util.Arrays.copyOf(prev, prev.length + 2);
            next[prev.length] = base;
            next[prev.length + 1] = base + size;
            OWN_STUB_RANGES = next;
        }
    }

    static final boolean isOwnStubAddress(long addr)
    {
        if (addr <= 0x10000L) return false;
        long page = ENTRY_HOOK_STUB_PAGE;
        if (page != 0L && addr >= page && addr < page + 4096L) return true;
        long[] ranges = OWN_STUB_RANGES;
        for (int i = 0; i + 1 < ranges.length; i += 2)
        {
            if (addr >= ranges[i] && addr < ranges[i + 1]) return true;
        }
        return false;
    }

    static final long getAdapterC2iEntry(long constMethod)
    {
        if (constMethod <= 0x10000L || ConstMethod_adapter_offset < 0L || AdapterHandlerEntry_c2i_entry_offset < 0L)
        {
            return 0L;
        }
        long adapter = UNSAFE.getLong(constMethod + ConstMethod_adapter_offset);
        if (!isPlausibleMetadataPtr(adapter)) return 0L;
        long entry = UNSAFE.getLong(adapter + AdapterHandlerEntry_c2i_entry_offset);
        return entry > 0x10000L ? entry : 0L;
    }

    static final long getAdapterI2cEntry(long constMethod)
    {
        if (constMethod <= 0x10000L || ConstMethod_adapter_offset < 0L || AdapterHandlerEntry_i2c_entry_offset < 0L)
        {
            return 0L;
        }
        long adapter = UNSAFE.getLong(constMethod + ConstMethod_adapter_offset);
        if (!isPlausibleMetadataPtr(adapter)) return 0L;
        long entry = UNSAFE.getLong(adapter + AdapterHandlerEntry_i2c_entry_offset);
        return entry > 0x10000L ? entry : 0L;
    }

    private static final long[] ensureCodeHeapMemPtrs()
    {
        if (CODECACHE_PROBED) return CODEHEAP_MEM_PTRS;
        synchronized (TRAMPOLINE_SLAB_LOCK)
        {
            if (CODECACHE_PROBED) return CODEHEAP_MEM_PTRS;
            long[] found = null;
            try
            {
                if (CodeCache_heaps_addr != 0L
                        && CodeHeap_memory_offset >= 0L
                        && VirtualSpace_low_offset >= 0L
                        && VirtualSpace_high_offset >= 0L)
                {
                    long heapsPtr = UNSAFE.getLong(CodeCache_heaps_addr);
                    if (isPlausibleMetadataPtr(heapsPtr))
                    {
                        long lenOff = GrowableArray_len_offset >= 0L ? GrowableArray_len_offset : 0L;
                        long dataOff = GrowableArray_data_offset >= 0L ? GrowableArray_data_offset : 8L;
                        int len = UNSAFE.getInt(heapsPtr + lenOff);
                        long dataPtr = UNSAFE.getLong(heapsPtr + dataOff);
                        if (len > 0 && len <= 16 && isPlausibleMetadataPtr(dataPtr))
                        {
                            long[] tmp = new long[len];
                            int count = 0;
                            for (int i = 0; i < len; i++)
                            {
                                long heap = UNSAFE.getLong(dataPtr + (long) i * 8L);
                                if (!isPlausibleMetadataPtr(heap)) continue;
                                long mem = heap + CodeHeap_memory_offset;
                                long low = UNSAFE.getLong(mem + VirtualSpace_low_offset);
                                long high = UNSAFE.getLong(mem + VirtualSpace_high_offset);
                                if (low > 0x10000L && high > low && (high - low) <= (1L << 34))
                                {
                                    tmp[count++] = mem;
                                }
                            }
                            if (count > 0)
                            {
                                found = java.util.Arrays.copyOf(tmp, count);
                            }
                        }
                    }
                }
            } catch (Throwable ignored)
            {
                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:codeCacheRanges", ignored);
            }
            CODEHEAP_MEM_PTRS = found;
            CODECACHE_PROBED = true;
            return found;
        }
    }

    /**
     * Returns {@code true} if {@code addr} lies inside a currently committed HotSpot CodeHeap
     * VirtualSpace {@code [_low, _high)}, dynamically tracking CodeHeap growth as JIT compiles new code.
     */
    static final boolean isInsideCodeCache(long addr)
    {
        if (addr <= 0x10000L) return false;
        long[] mems = ensureCodeHeapMemPtrs();
        if (mems == null || mems.length == 0) return true;
        for (int i = 0; i < mems.length; i++)
        {
            long mem = mems[i];
            long low = UNSAFE.getLong(mem + VirtualSpace_low_offset);
            long high = UNSAFE.getLong(mem + VirtualSpace_high_offset);
            if (addr >= low && addr < high) return true;
        }
        return false;
    }

    static final boolean hasKnownCodeCacheRanges()
    {
        long[] mems = ensureCodeHeapMemPtrs();
        return mems != null && mems.length > 0;
    }

    /**
     * Returns permanent resident x86-64 {@code [i2iStub, interpStub, compiledStub]} returning the exact
     * compile-time constant for any primitive/void/null constant-return Java method.
     */
    static final long[] entryHookConstantStubs(char returnTypeChar, long rawBits)
    {
        if (!ENTRY_HOOK_SUPPORTED) return null;
        switch (returnTypeChar)
        {
            case 'V':
                return entryHookStubsFor('V', false);
            case 'Z':
                return entryHookStubsFor('Z', rawBits != 0L);
            case 'L':
            case '[':
                return rawBits == 0L ? entryHookStubsFor('L', false) : null;
            case 'B':
            case 'C':
            case 'S':
            case 'I':
                if (rawBits == 0L) return entryHookStubsFor('I', false);
                if (rawBits == 1L) return entryHookStubsFor('Z', true);
                break;
            case 'J':
                if (rawBits == 0L) return entryHookStubsFor('J', false);
                if (rawBits == 1L) return entryHookStubsFor('Z', true);
                break;
            case 'F':
                if ((rawBits & 0xFFFFFFFFL) == 0L) return entryHookStubsFor('F', false);
                break;
            case 'D':
                if (rawBits == 0L) return entryHookStubsFor('D', false);
                break;
            default:
                return null;
        }
        char normKind = (returnTypeChar == 'B' || returnTypeChar == 'C' || returnTypeChar == 'S') ? 'I' : returnTypeChar;
        long normBits = (normKind == 'I' || normKind == 'F') ? (rawBits & 0xFFFFFFFFL) : rawBits;
        String key = normKind + ":" + Long.toHexString(normBits);
        synchronized (TRAMPOLINE_SLAB_LOCK)
        {
            long[] cached = CONSTANT_RETURN_STUBS.get(key);
            if (cached != null) return cached;
            long interpStub;
            long compStub;
            if (normKind == 'I')
            {
                int val = (int) normBits;
                interpStub = allocateTrampolineBytes(32);
                if (interpStub == 0L) return null;
                compStub = interpStub + 16L;
                // Interpreter ABI: pop rcx; mov rsp, r13; mov rax, sign_ext(imm32); jmp rcx
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x48, (byte) 0xC7, (byte) 0xC0 });
                UNSAFE.putInt(null, interpStub + 7L, val);
                writeBytes(interpStub + 11L, new byte[]{ (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: mov rax, sign_ext(imm32); ret
                writeBytes(compStub, new byte[]{ 0x48, (byte) 0xC7, (byte) 0xC0 });
                UNSAFE.putInt(null, compStub + 3L, val);
                UNSAFE.putByte(null, compStub + 7L, RET_OPCODE);
            } else if (normKind == 'J')
            {
                interpStub = allocateTrampolineBytes(32);
                if (interpStub == 0L) return null;
                compStub = interpStub + 16L;
                // Interpreter ABI: pop rcx; mov rsp, r13; movabs rax, imm64; jmp rcx (16 bytes exact)
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x48, (byte) 0xB8 });
                UNSAFE.putLong(null, interpStub + 6L, normBits);
                writeBytes(interpStub + 14L, new byte[]{ (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: movabs rax, imm64; ret
                writeBytes(compStub, new byte[]{ 0x48, (byte) 0xB8 });
                UNSAFE.putLong(null, compStub + 2L, normBits);
                UNSAFE.putByte(null, compStub + 10L, RET_OPCODE);
            } else if (normKind == 'F')
            {
                int fbits = (int) normBits;
                interpStub = allocateTrampolineBytes(32);
                if (interpStub == 0L) return null;
                compStub = interpStub + 16L;
                // Interpreter ABI: pop rcx; mov rsp, r13; mov eax, imm32; movd xmm0, eax; jmp rcx (15 bytes)
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xB8 });
                UNSAFE.putInt(null, interpStub + 5L, fbits);
                writeBytes(interpStub + 9L, new byte[]{ 0x66, 0x0F, 0x6E, (byte) 0xC0, (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: mov eax, imm32; movd xmm0, eax; ret (10 bytes)
                UNSAFE.putByte(null, compStub, (byte) 0xB8);
                UNSAFE.putInt(null, compStub + 1L, fbits);
                writeBytes(compStub + 5L, new byte[]{ 0x66, 0x0F, 0x6E, (byte) 0xC0, RET_OPCODE });
            } else if (normKind == 'D')
            {
                interpStub = allocateTrampolineBytes(48);
                if (interpStub == 0L) return null;
                compStub = interpStub + 32L;
                // Interpreter ABI: pop rcx; mov rsp, r13; movabs rax, imm64; movq xmm0, rax; jmp rcx (21 bytes)
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x48, (byte) 0xB8 });
                UNSAFE.putLong(null, interpStub + 6L, normBits);
                writeBytes(interpStub + 14L, new byte[]{ 0x66, 0x48, 0x0F, 0x6E, (byte) 0xC0, (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: movabs rax, imm64; movq xmm0, rax; ret (16 bytes)
                writeBytes(compStub, new byte[]{ 0x48, (byte) 0xB8 });
                UNSAFE.putLong(null, compStub + 2L, normBits);
                writeBytes(compStub + 10L, new byte[]{ 0x66, 0x48, 0x0F, 0x6E, (byte) 0xC0, RET_OPCODE });
            } else
            {
                return null;
            }
            UNSAFE.fullFence();
            long[] triple = new long[]{ interpStub, interpStub, compStub };
            CONSTANT_RETURN_STUBS.put(key, triple);
            return triple;
        }
    }

    private static final long allocateTrampolineBytes(int byteCount)
    {
        if (currentTrampolineSlabBase == 0L || currentTrampolineSlabUsed + byteCount > TRAMPOLINE_SLAB_BYTES)
        {
            long base = allocateExecutable(TRAMPOLINE_SLAB_BYTES);
            if (base == 0L) return 0L;
            for (int i = 0; i < TRAMPOLINE_SLAB_BYTES; i++)
            {
                UNSAFE.putByte(null, base + i, (byte) 0xCC);
            }
            recordOwnStubRange(base, TRAMPOLINE_SLAB_BYTES);
            currentTrampolineSlabBase = base;
            currentTrampolineSlabUsed = 0;
        }
        long addr = currentTrampolineSlabBase + currentTrampolineSlabUsed;
        currentTrampolineSlabUsed += byteCount;
        return addr;
    }

    private static final void emitMethodRedirectStub(long addr, long superMethodPtr, int entryFieldOff)
    {
        // 48 BB <8B imm64>        : movabs rbx, superMethodPtr
        UNSAFE.putByte(null, addr + 0L, (byte) 0x48);
        UNSAFE.putByte(null, addr + 1L, (byte) 0xBB);
        UNSAFE.putLong(null, addr + 2L, superMethodPtr);
        // FF A3 <4B disp32>       : jmp qword ptr [rbx + entryFieldOff]
        UNSAFE.putByte(null, addr + 10L, (byte) 0xFF);
        UNSAFE.putByte(null, addr + 11L, (byte) 0xA3);
        UNSAFE.putInt(null, addr + 12L, entryFieldOff);
    }

    /**
     * Returns a cached triple {@code [i2iTrampoline, interpTrampoline, compiledTrampoline]} that swaps
     * {@code rbx = superMethodPtr} and tail-jumps to {@code [rbx + _i2i_entry]} /
     * {@code [rbx + _from_interpreted_entry]} / {@code [rbx + _from_compiled_entry]}.
     */
    static final long[] getOrCreateSuperTrampoline(long superMethodPtr)
    {
        if (!ENTRY_HOOK_SUPPORTED || superMethodPtr <= 0x10000L || (superMethodPtr & 7L) != 0L)
        {
            return null;
        }
        synchronized (TRAMPOLINE_SLAB_LOCK)
        {
            long[] cached = SUPER_TRAMPOLINES.get(superMethodPtr);
            if (cached != null) return cached;
            long i2iStub = allocateTrampolineBytes(48);
            if (i2iStub == 0L) return null;
            long interpStub = i2iStub + 16L;
            long compStub = i2iStub + 32L;
            emitMethodRedirectStub(i2iStub, superMethodPtr, (int) Method_i2i_entry_offset);
            emitMethodRedirectStub(interpStub, superMethodPtr, (int) Method_from_interpreted_entry_offset);
            emitMethodRedirectStub(compStub, superMethodPtr, (int) Method_from_compiled_entry_offset);
            UNSAFE.fullFence();
            long[] triple = new long[]{ i2iStub, interpStub, compStub };
            SUPER_TRAMPOLINES.put(superMethodPtr, triple);
            return triple;
        }
    }

    /**
     * Returns a cached triple {@code [i2iStub, interpStub, compiledStub]} that immediately returns
     * the first Java parameter unmodified (neutralizing Mixin {@code @ModifyVariable} / {@code @ModifyArg} /
     * {@code @ModifyReturnValue} / {@code @ModifyConstant} woven into vanilla classes).
     * {@code retKind}: 0=ref/int/boolean/byte/char/short, 1=float, 2=double, 3=long.
     */
    static final long[] getOrCreatePassThroughStub(boolean isStatic, int retKind, int totalSlots)
    {
        if (!ENTRY_HOOK_SUPPORTED || totalSlots <= 0)
        {
            return null;
        }
        int slotIdx = isStatic ? 0 : 1;
        int isWide = (retKind == 2 || retKind == 3) ? 1 : 0;
        int disp = 8 * (totalSlots - slotIdx - isWide);
        if (disp < 8 || disp > 4096) return null;
        long key = ((long) (isStatic ? 1 : 0) << 40) | ((long) retKind << 32) | (disp & 0xFFFFFFFFL);
        synchronized (TRAMPOLINE_SLAB_LOCK)
        {
            long[] cached = PASSTHROUGH_STUBS.get(key);
            if (cached != null) return cached;
            long interpStub = allocateTrampolineBytes(32);
            if (interpStub == 0L) return null;
            long compStub = interpStub + 16L;
            if (retKind == 1)
            {
                // F3 0F 10 84 24 <disp32> : movss xmm0, dword ptr [rsp + disp]
                writeBytes(interpStub, new byte[]{ (byte) 0xF3, 0x0F, 0x10, (byte) 0x84, 0x24 });
                UNSAFE.putInt(null, interpStub + 5L, disp);
                writeBytes(interpStub + 9L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });
            } else if (retKind == 2)
            {
                // F2 0F 10 84 24 <disp32> : movsd xmm0, qword ptr [rsp + disp]
                writeBytes(interpStub, new byte[]{ (byte) 0xF2, 0x0F, 0x10, (byte) 0x84, 0x24 });
                UNSAFE.putInt(null, interpStub + 5L, disp);
                writeBytes(interpStub + 9L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });
            } else
            {
                // 48 8B 84 24 <disp32> : mov rax, qword ptr [rsp + disp]
                writeBytes(interpStub, new byte[]{ 0x48, (byte) 0x8B, (byte) 0x84, 0x24 });
                UNSAFE.putInt(null, interpStub + 4L, disp);
                writeBytes(interpStub + 8L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });
            }
            if (retKind == 1 || retKind == 2)
            {
                // First FP arg is already in xmm0 under Windows x64 HotSpot ABI
                UNSAFE.putByte(null, compStub, RET_OPCODE);
            } else if (isStatic)
            {
                // 48 89 D0 C3 : mov rax, rdx; ret
                writeBytes(compStub, new byte[]{ 0x48, (byte) 0x89, (byte) 0xD0, RET_OPCODE });
            } else
            {
                // 4C 89 C0 C3 : mov rax, r8; ret
                writeBytes(compStub, new byte[]{ 0x4C, (byte) 0x89, (byte) 0xC0, RET_OPCODE });
            }
            UNSAFE.fullFence();
            long[] triple = new long[]{ interpStub, interpStub, compStub };
            PASSTHROUGH_STUBS.put(key, triple);
            return triple;
        }
    }

    private static volatile long NATIVE_STUB_PAGE;

    /**
     * Lazily allocates a single tiny RWX stub page (only when {@code allReturn} disarms a foreign
     * {@code native} method) containing x86-64 zero/void early-return stubs.
     */
    static final long nativeEarlyReturnStubAddress(char returnTypeChar)
    {
        long page = NATIVE_STUB_PAGE;
        if (page == 0)
        {
            synchronized (boot_AliceHotSpot.class)
            {
                page = NATIVE_STUB_PAGE;
                if (page == 0)
                {
                    page = allocateExecutable(4096L);
                    if (page != 0)
                    {
                        // +0x00: void -> ret
                        writeBytes(page + 0x00L, new byte[]{RET_OPCODE});
                        // +0x10: int/long/boolean/Object -> xor eax, eax; ret
                        writeBytes(page + 0x10L, new byte[]{0x31, (byte) 0xC0, RET_OPCODE});
                        // +0x20: float/double -> xorps xmm0, xmm0; ret
                        writeBytes(page + 0x20L, new byte[]{0x0F, 0x57, (byte) 0xC0, RET_OPCODE});
                        NATIVE_STUB_PAGE = page;
                    }
                }
            }
        }
        if (page == 0) return 0L;
        switch (returnTypeChar)
        {
            case 'V':
                return page + 0x00L;
            case 'F':
            case 'D':
                return page + 0x20L;
            default:
                return page + 0x10L;
        }
    }

    private static volatile java.lang.invoke.MethodHandle CLASS_DEFINE_CLASS_0;
    private static volatile java.lang.invoke.MethodHandle CLASS_DEFINE_CLASS_1;
    private static volatile boolean CLASS_DEFINE_HANDLES_INIT;

    private static final void ensureClassDefineHandles()
    {
        if (CLASS_DEFINE_HANDLES_INIT) return;
        synchronized (boot_AliceHotSpot.class)
        {
            if (CLASS_DEFINE_HANDLES_INIT) return;
            try
            {
                CLASS_DEFINE_CLASS_0 = TRUSTED_LOOKUP.findStatic(
                        ClassLoader.class,
                        "defineClass0",
                        java.lang.invoke.MethodType.methodType(
                                Class.class,
                                ClassLoader.class,
                                Class.class,
                                String.class,
                                byte[].class,
                                int.class,
                                int.class,
                                java.security.ProtectionDomain.class,
                                boolean.class,
                                int.class,
                                Object.class));
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1216", ignored); 
                CLASS_DEFINE_CLASS_0 = null;
            }
            try
            {
                CLASS_DEFINE_CLASS_1 = TRUSTED_LOOKUP.findStatic(
                        ClassLoader.class,
                        "defineClass1",
                        java.lang.invoke.MethodType.methodType(
                                Class.class,
                                ClassLoader.class,
                                String.class,
                                byte[].class,
                                int.class,
                                int.class,
                                java.security.ProtectionDomain.class,
                                String.class));
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1234", ignored); 
                CLASS_DEFINE_CLASS_1 = null;
            }
            CLASS_DEFINE_HANDLES_INIT = true;
        }
    }

    /**
     * Pure-JDK hidden-class definition via {@code ClassLoader.defineClass0} (zero JNA),
     * preserving mcst12345's {@code ClassUtil.defineClass0} naming.
     */
    static final Class<?> defineClass0(
            ClassLoader loader,
            Class<?> lookup,
            String name,
            byte[] bytes,
            int off,
            int len,
            java.security.ProtectionDomain protectionDomain,
            boolean initialize,
            int flags,
            Object classData) throws Throwable
            {
        ensureClassDefineHandles();
        java.lang.invoke.MethodHandle handle = CLASS_DEFINE_CLASS_0;
        if (handle == null) return null;
        return (Class<?>) handle.invokeExact(loader, lookup, name, bytes, off, len, protectionDomain, initialize, flags, classData);
    }

    /**
     * Fallback class definition via {@code ClassLoader.defineClass1} (zero JNA),
     * preserving mcst12345's {@code ClassUtil.defineClass1} naming.
     */
    static final Class<?> defineClass1(
            ClassLoader loader,
            String name,
            byte[] bytes,
            int off,
            int len,
            java.security.ProtectionDomain protectionDomain,
            String source) throws Throwable
            {
        ensureClassDefineHandles();
        java.lang.invoke.MethodHandle handle = CLASS_DEFINE_CLASS_1;
        if (handle == null) return null;
        return (Class<?>) handle.invokeExact(loader, name, bytes, off, len, protectionDomain, source);
    }

    private static volatile java.lang.invoke.MethodHandle CLASS_GET_DECLARED_FIELDS_0;
    private static volatile boolean CLASS_GET_DECLARED_FIELDS_0_INIT;
    private static volatile java.lang.invoke.MethodHandle FIND_LOADED_CLASS_0;
    private static volatile boolean FIND_LOADED_CLASS_0_INIT;

    /** Read-only check for an already-loaded class without triggering class loading. */
    static final Class<?> findLoadedClass(ClassLoader loader, String binaryName)
    {
        if (binaryName == null || binaryName.isEmpty()) return null;
        if (loader == null && (binaryName.startsWith("java.")
                || binaryName.startsWith("jdk.")
                || binaryName.startsWith("sun.")))
                {
            try
            {
                return Class.forName(binaryName, false, null);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1299", ignored); 
                return null;
            }
        }
        if (!FIND_LOADED_CLASS_0_INIT)
        {
            try
            {
                FIND_LOADED_CLASS_0 = TRUSTED_LOOKUP.findVirtual(
                        ClassLoader.class,
                        "findLoadedClass0",
                        java.lang.invoke.MethodType.methodType(Class.class, String.class));
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1312", ignored); 
                FIND_LOADED_CLASS_0 = null;
            }
            FIND_LOADED_CLASS_0_INIT = true;
        }
        java.lang.invoke.MethodHandle handle = FIND_LOADED_CLASS_0;
        if (handle == null) return null;
        for (ClassLoader cur = loader; cur != null; cur = cur.getParent())
        {
            try
            {
                Class<?> found = (Class<?>) handle.invokeExact(cur, binaryName);
                if (found != null) return found;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1326", ignored); 
            }
        }
        if (binaryName.startsWith("java.") || binaryName.startsWith("jdk."))
        {
            try
            {
                return Class.forName(binaryName, false, null);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1335", ignored); 
            }
        }
        return null;
    }

    /**
     * Reads declared fields directly from HotSpot via MethodHandle to Class.getDeclaredFields0(false),
     * bypassing Class.reflectionData poisoning (such as antiRefGetMF) with zero reflective invoke overhead.
     */
    static final Field[] getDeclaredFieldsBypass(Class<?> clazz)
    {
        if (clazz == null) return new Field[0];
        if (!CLASS_GET_DECLARED_FIELDS_0_INIT)
        {
            try
            {
                CLASS_GET_DECLARED_FIELDS_0 = TRUSTED_LOOKUP.findVirtual(
                        Class.class,
                        "getDeclaredFields0",
                        java.lang.invoke.MethodType.methodType(Field[].class, boolean.class));
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1357", ignored); 
                CLASS_GET_DECLARED_FIELDS_0 = null;
            }
            CLASS_GET_DECLARED_FIELDS_0_INIT = true;
        }
        java.lang.invoke.MethodHandle handle = CLASS_GET_DECLARED_FIELDS_0;
        if (handle != null)
        {
            try
            {
                Field[] fields = (Field[]) handle.invokeExact(clazz, false);
                if (fields != null) return fields;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1370", ignored); 
            }
        }
        try
        {
            return clazz.getDeclaredFields();
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1377", ignored); 
            return new Field[0];
        }
    }

    static final void antiOptimization(long method)
    {
        if (method == 0) return;
        if (Method_flags_offset > 0)
        {
            byte flags = UNSAFE.getByte(null, method + Method_flags_offset);
            UNSAFE.putByte(null, method + Method_flags_offset, (byte) ((flags & ~Method_force_inline) | Method_dont_inline));
        }
        int access = UNSAFE.getInt(null, method + Method_access_flags_offset);
        access = access | JVM_ACC_NOT_C1_COMPILABLE | JVM_ACC_NOT_C2_COMPILABLE | JVM_ACC_NOT_C2_OSR_COMPILABLE;
        UNSAFE.putInt(null, method + Method_access_flags_offset, access);
        UNSAFE.fullFence();
    }

    private static final void antiOptimization(long method, byte[] vepRetStub)
    {
        antiOptimization(method);
        if (method != 0 && vepRetStub != null && vepRetStub.length > 0)
        {
            long nmethod = UNSAFE.getLong(null, method + Method_code_offset);
            if (nmethod != 0)
            {
                long uep = UNSAFE.getLong(null, nmethod + nmethod_entry_point_offset);
                if (uep != 0)
                {
                    putBytes(uep, vepRetStub);
                }
                long vep = UNSAFE.getLong(null, nmethod + nmethod_verified_entry_point_offset);
                if (vep != 0 && vep != uep)
                {
                    putBytes(vep, vepRetStub);
                }
            }
        }
    }

    private static final void writeBytes(long address, byte[] data)
    {
        for (int i = 0; i < data.length; i++)
        {
            UNSAFE.putByte(null, address + i, data[i]);
        }
    }

    // --- Direct Syscall SSN resolution from ntdll.dll (memory + clean disk fallback) ---
    private static final int resolveSyscall(String ntName)
    {
        if (NTDLL_BASE != 0)
        {
            long addr = lookupExport(NTDLL_BASE, ntName);
            if (addr != 0)
            {
                int ssn = parseSyscallStubFromMemory(addr);
                if (ssn >= 0) return ssn;
            }
        }
        try
        {
            String sysRoot = System.getenv("SystemRoot");
            if (sysRoot == null || sysRoot.isEmpty()) sysRoot = "C:\\Windows";
            byte[] ntdllDisk = Files.readAllBytes(Path.of(sysRoot, "System32", "ntdll" + dllSuffix()));
            int rva = findExportRvaInDiskPe(ntdllDisk, ntName);
            if (rva > 0)
            {
                int fileOff = rvaToFileOffset(ntdllDisk, rva);
                if (fileOff > 0 && fileOff + 16 <= ntdllDisk.length)
                {
                    if ((ntdllDisk[fileOff] & 0xFF) == 0x4C &&
                        (ntdllDisk[fileOff + 1] & 0xFF) == 0x8B &&
                        (ntdllDisk[fileOff + 2] & 0xFF) == 0xD1 &&
                        (ntdllDisk[fileOff + 3] & 0xFF) == 0xB8)
                        {
                        return (ntdllDisk[fileOff + 4] & 0xFF)
                             | ((ntdllDisk[fileOff + 5] & 0xFF) << 8)
                             | ((ntdllDisk[fileOff + 6] & 0xFF) << 16)
                             | ((ntdllDisk[fileOff + 7] & 0xFF) << 24);
                    }
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1462", ignored); 
        }
        return -1;
    }

    private static final int parseSyscallStubFromMemory(long addr)
    {
        if ((UNSAFE.getByte(addr) & 0xFF) == 0x4C &&
            (UNSAFE.getByte(addr + 1) & 0xFF) == 0x8B &&
            (UNSAFE.getByte(addr + 2) & 0xFF) == 0xD1 &&
            (UNSAFE.getByte(addr + 3) & 0xFF) == 0xB8)
            {
            return UNSAFE.getInt(addr + 4);
        }
        return -1;
    }

    private static final int u16(byte[] b, int off)
    {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static final int u32(byte[] b, int off)
    {
        return (b[off] & 0xFF)
             | ((b[off + 1] & 0xFF) << 8)
             | ((b[off + 2] & 0xFF) << 16)
             | ((b[off + 3] & 0xFF) << 24);
    }

    private static final long u64(byte[] b, int off)
    {
        return (u32(b, off) & 0xFFFFFFFFL) | ((long) u32(b, off + 4) << 32);
    }

    private static final int rvaToFileOffset(byte[] pe, int rva)
    {
        int lfanew = u32(pe, 0x3C);
        int numSec = u16(pe, lfanew + 6);
        int optSz = u16(pe, lfanew + 20);
        int secOff = lfanew + 24 + optSz;
        for (int i = 0; i < numSec; i++, secOff += 40)
        {
            int va = u32(pe, secOff + 12);
            int fileSz = u32(pe, secOff + 16);
            int filePtr = u32(pe, secOff + 20);
            int vSz = u32(pe, secOff + 8);
            int span = Math.max(fileSz, vSz);
            if (rva >= va && rva < va + span)
            {
                return filePtr + (rva - va);
            }
        }
        return -1;
    }

    private static final int findExportRvaInDiskPe(byte[] pe, String name)
    {
        int lfanew = u32(pe, 0x3C);
        int expRva = u32(pe, lfanew + 24 + 112);
        if (expRva == 0) return 0;
        int exp = rvaToFileOffset(pe, expRva);
        int numNames = u32(pe, exp + 24);
        int addrTable = rvaToFileOffset(pe, u32(pe, exp + 28));
        int nameTable = rvaToFileOffset(pe, u32(pe, exp + 32));
        int ordTable = rvaToFileOffset(pe, u32(pe, exp + 36));
        for (int i = 0; i < numNames; i++)
        {
            int nOff = rvaToFileOffset(pe, u32(pe, nameTable + i * 4));
            if (nOff < 0) continue;
            int end = nOff;
            while (end < pe.length && pe[end] != 0) end++;
            String s = new String(pe, nOff, end - nOff, StandardCharsets.US_ASCII);
            if (s.equals(name))
            {
                int ord = u16(pe, ordTable + i * 2);
                return u32(pe, addrTable + ord * 4);
            }
        }
        return 0;
    }

    // --- CodeCache JIT Bootstrap for Direct Syscalls (NtAllocateVirtualMemory / NtProtectVirtualMemory) & Native Call ---
    private static final class Bootstrap
    {
        private static final long CODE_ALLOC_PTR = UNSAFE.allocateMemory(8L);
        private static final long CODE_SIZE_PTR = UNSAFE.allocateMemory(8L);
        private static final long CODE_PROT_OLD = UNSAFE.allocateMemory(8L);
        private static final long FN_ARGS_BUF = UNSAFE.allocateMemory(64L); // [0]=fn, [8]=a1, [16]=a2, [24]=a3, [32]=a4
        private static final long CALLER_STUB;
        private static final long ALLOC_STUB;
        private static final long PROTECT_STUB;
        private static final long PEB_STUB;
        private static final long ALLOC_METHOD;
        private static final long CALL_METHOD;
        private static final long ALLOC_I2C_ENTRY;
        private static final long CALL_I2C_ENTRY;

        private static final void markNoInlineAndNoJit(long method)
        {
            if (method == 0L) return;
            if (Method_flags_offset >= 0L && Method_dont_inline != 0)
            {
                byte fl = UNSAFE.getByte(method + Method_flags_offset);
                if ((fl & Method_dont_inline) == 0)
                {
                    UNSAFE.putByte(method + Method_flags_offset, (byte) (fl | Method_dont_inline));
                }
            }
            int acc = UNSAFE.getInt(method + Method_access_flags_offset);
            if ((acc & JVM_ACC_NO_JIT_MASK) != JVM_ACC_NO_JIT_MASK)
            {
                UNSAFE.putInt(method + Method_access_flags_offset, acc | JVM_ACC_NO_JIT_MASK);
            }
        }

        @SuppressWarnings({"ReassignedVariable", "ConstantValue"})
        private static final long allocHolder()
        {
            long acc = 0x11223344L;
            for (int i = 0; i < 400; i++)
            {
                acc = (acc * 31L) ^ (i + 7L);
                switch (i & 7)
                {
                    case 0: acc += 17L; break;
                    case 1: acc ^= 0x9E3779B9L; break;
                    case 2: acc -= 5L; break;
                    case 3: acc = (acc << 3) ^ (acc >>> 5); break;
                    case 4: acc += 29L; break;
                    case 5: acc ^= (long) i * 131L; break;
                    case 6: acc -= 11L; break;
                    default: acc = (acc * 13L) + 3L; break;
                }
                if ((acc & 3L) == 1L) acc += 17L; else acc -= 5L;
                if ((acc & 7L) == 3L) acc ^= 0x55AAL; else acc += 1L;
                if ((acc & 15L) == 5L) acc -= 31L; else acc ^= 0x33L;
                if ((acc & 31L) == 7L) acc += 41L; else acc -= 2L;
                if ((acc & 63L) == 9L) acc ^= 0x7711L; else acc += 9L;
                if ((acc & 127L) == 11L) acc -= 53L; else acc ^= 0x123L;
            }
            return acc;
        }

        @SuppressWarnings({"ReassignedVariable", "ConstantValue"})
        private static final long callHolder()
        {
            long acc = 0x55667788L;
            for (int i = 0; i < 400; i++)
            {
                acc = (acc * 33L) ^ (i + 13L);
                switch (i & 7)
                {
                    case 0: acc += 19L; break;
                    case 1: acc ^= 0x85EBCA6BL; break;
                    case 2: acc -= 7L; break;
                    case 3: acc = (acc << 5) ^ (acc >>> 3); break;
                    case 4: acc += 37L; break;
                    case 5: acc ^= (long) i * 137L; break;
                    case 6: acc -= 13L; break;
                    default: acc = (acc * 17L) + 5L; break;
                }
                if ((acc & 3L) == 2L) acc += 19L; else acc -= 7L;
                if ((acc & 7L) == 4L) acc ^= 0xAA55L; else acc += 3L;
                if ((acc & 15L) == 6L) acc -= 43L; else acc ^= 0x66L;
                if ((acc & 31L) == 8L) acc += 59L; else acc -= 4L;
                if ((acc & 63L) == 10L) acc ^= 0x8822L; else acc += 11L;
                if ((acc & 127L) == 12L) acc -= 67L; else acc ^= 0x456L;
            }
            return acc;
        }

        static
        {
            for (int i = 0; i < 25000; i++)
            {
                allocHolder();
                callHolder();
            }
            long allocMethod = findMethod(Bootstrap.class, "allocHolder", "()J");
            long callMethod = findMethod(Bootstrap.class, "callHolder", "()J");
            long allocEntry = getCompiledEntry(allocMethod);
            long callEntry = getCompiledEntry(callMethod);
            if (allocEntry == 0 || callEntry == 0)
            {
                throw new IllegalStateException("JIT bootstrap unavailable");
            }

            int ssnAlloc = resolveSyscall("NtAllocateVirtualMemory");
            int ssnProtect = resolveSyscall("NtProtectVirtualMemory");
            if (ssnAlloc < 0 || ssnProtect < 0)
            {
                throw new IllegalStateException("Syscall SSN resolution failed");
            }

            // Inject minimal NtAllocateVirtualMemory direct syscall into allocHolder's CodeCache slot first
            // Args read from FN_ARGS_BUF: [0]=BaseAddress*, [8]=RegionSize*, [16]=AllocType, [24]=Protect
            byte[] allocBoot = buildNtAllocStub(ssnAlloc, FN_ARGS_BUF);
            byte[] savedAllocBytes = new byte[allocBoot.length];
            for (int i = 0; i < allocBoot.length; i++)
            {
                savedAllocBytes[i] = UNSAFE.getByte(allocEntry + i);
            }
            writeBytes(allocEntry, allocBoot);

            // Allocate clean RWX page via direct syscall (no ntdll!)
            long rwxPage;
            try
            {
                rwxPage = syscallAlloc(1L << 12);
            } finally
            {
                writeBytes(allocEntry, savedAllocBytes);
            }
            if (rwxPage == 0)
            {
                throw new IllegalStateException("Direct syscall NtAllocateVirtualMemory failed");
            }
            ALLOC_STUB = rwxPage;
            PROTECT_STUB = rwxPage + 256L;
            CALLER_STUB = rwxPage + 512L;
            PEB_STUB = rwxPage + 768L;

            writeBytes(ALLOC_STUB, allocBoot);
            writeBytes(PROTECT_STUB, buildNtProtectStub(ssnProtect, FN_ARGS_BUF));
            writeBytes(CALLER_STUB, buildGenericCall4Stub(FN_ARGS_BUF));
            // mov rax, gs:[0x60]; ret
            writeBytes(PEB_STUB, new byte[] {
                (byte) 0x65, (byte) 0x48, (byte) 0x8B, (byte) 0x04, (byte) 0x25, 0x60, 0, 0, 0, (byte) 0xC3
            });

            ALLOC_METHOD = allocMethod;
            CALL_METHOD = callMethod;
            ALLOC_I2C_ENTRY = getInterpretedEntry(allocMethod);
            CALL_I2C_ENTRY = getInterpretedEntry(callMethod);
            setCompiledEntry(allocMethod, ALLOC_STUB);
            setCompiledEntry(callMethod, CALLER_STUB);
            markNoInlineAndNoJit(allocMethod);
            markNoInlineAndNoJit(callMethod);
            markNoInlineAndNoJit(findMethod(Bootstrap.class, "invokeNative4", "(JJJJJ)J"));
            markNoInlineAndNoJit(findMethod(Bootstrap.class, "syscallAlloc", "(J)J"));
            markNoInlineAndNoJit(findMethod(Bootstrap.class, "syscallAllocProt", "(JI)J"));
            markNoInlineAndNoJit(findMethod(Bootstrap.class, "syscallProtect", "(JJI)I"));
            markNoInlineAndNoJit(findMethod(Bootstrap.class, "getPeb", "()J"));
            markNoInlineAndNoJit(findMethod(boot_AliceHotSpot.class, "invokeNative", "(JJJJJ)J"));

            // Seal stub page to RX (no permanent RWX page) after all entries are saved and marked.
            syscallProtect(rwxPage, 1L << 12, 0x20);
        }

        private static final byte[] buildNtAllocStub(int ssn, long argsBuf)
        {
            // sub rsp, 0x48
            // movabs rax, argsBuf
            // mov r10, -1 (ProcessHandle)
            // mov rdx, [rax+0]  (BaseAddress*)
            // xor r8d, r8d      (ZeroBits)
            // mov r9, [rax+8]   (RegionSize*)
            // mov rcx, [rax+16] (AllocType) -> [rsp+0x20]
            // mov rcx, [rax+24] (Protect)   -> [rsp+0x28]
            // mov rcx, -1
            // mov eax, ssn
            // syscall
            // test eax, eax; js fail
            // movabs rax, argsBuf; mov rax, [rax+0]; mov rax, [rax]; add rsp, 0x48; ret
            // fail: xor eax, eax; add rsp, 0x48; ret
            ByteVec v = new ByteVec(128);
            ByteVec.emit(v, 0x48, 0x83, 0xEC, 0x48); // sub rsp, 0x48
            ByteVec.emit(v, 0x48, 0xB8); ByteVec.emit64(v, argsBuf); // movabs rax, argsBuf
            ByteVec.emit(v, 0x48, 0x8B, 0x50, 0x00); // mov rdx, [rax+0]
            ByteVec.emit(v, 0x45, 0x31, 0xC0);       // xor r8d, r8d
            ByteVec.emit(v, 0x4C, 0x8B, 0x48, 0x08); // mov r9, [rax+8]
            ByteVec.emit(v, 0x48, 0x8B, 0x48, 0x10); // mov rcx, [rax+16]
            ByteVec.emit(v, 0x48, 0x89, 0x4C, 0x24, 0x28); // mov [rsp+0x28], rcx (5th arg)
            ByteVec.emit(v, 0x48, 0x8B, 0x48, 0x18); // mov rcx, [rax+24]
            ByteVec.emit(v, 0x48, 0x89, 0x4C, 0x24, 0x30); // mov [rsp+0x30], rcx (6th arg)
            ByteVec.emit(v, 0x48, 0xC7, 0xC1, 0xFF, 0xFF, 0xFF, 0xFF); // mov rcx, -1
            ByteVec.emit(v, 0x49, 0x89, 0xCA);       // mov r10, rcx
            ByteVec.emit(v, 0xB8); ByteVec.emit32(v, ssn);    // mov eax, ssn
            ByteVec.emit(v, 0x0F, 0x05);             // syscall
            ByteVec.emit(v, 0x85, 0xC0);             // test eax, eax
            ByteVec.emit(v, 0x78, 0x12);             // js +18
            ByteVec.emit(v, 0x48, 0xB8); ByteVec.emit64(v, argsBuf); // movabs rax, argsBuf (10 bytes)
            ByteVec.emit(v, 0x48, 0x8B, 0x00);       // mov rax, [rax] (3 bytes)
            ByteVec.emit(v, 0x48, 0x8B, 0x00);       // mov rax, [rax] (3 bytes)
            ByteVec.emit(v, 0x48, 0x83, 0xC4, 0x48); // add rsp, 0x48 (4 bytes -> wait: 10+3+3+4+1 = 21! fix js offset!)
            ByteVec.emit(v, 0xC3);
            ByteVec.emit(v, 0x31, 0xC0);             // xor eax, eax
            ByteVec.emit(v, 0x48, 0x83, 0xC4, 0x48); // add rsp, 0x48
            ByteVec.emit(v, 0xC3);
            byte[] out = ByteVec.toArray(v);
            // Patch js offset cleanly: target is fail (out.length - 7), instruction after js is out.length - 7 - 21
            int jsPos = 0;
            for (int i = 0; i < out.length - 1; i++)
            {
                if ((out[i] & 0xFF) == 0x78 && (out[i + 1] & 0xFF) == 0x12)
                { jsPos = i; break; }
            }
            int failPos = out.length - 7;
            out[jsPos + 1] = (byte) (failPos - (jsPos + 2));
            return out;
        }

        private static final byte[] buildNtProtectStub(int ssn, long argsBuf)
        {
            // [0]=BaseAddress*, [8]=RegionSize*, [16]=NewProtect, [24]=OldProtect*
            ByteVec v = new ByteVec(96);
            ByteVec.emit(v, 0x48, 0x83, 0xEC, 0x38); // sub rsp, 0x38
            ByteVec.emit(v, 0x48, 0xB8); ByteVec.emit64(v, argsBuf); // movabs rax, argsBuf
            ByteVec.emit(v, 0x48, 0x8B, 0x50, 0x00); // mov rdx, [rax+0]
            ByteVec.emit(v, 0x4C, 0x8B, 0x40, 0x08); // mov r8, [rax+8]
            ByteVec.emit(v, 0x44, 0x8B, 0x48, 0x10); // mov r9d, [rax+16]
            ByteVec.emit(v, 0x48, 0x8B, 0x48, 0x18); // mov rcx, [rax+24]
            ByteVec.emit(v, 0x48, 0x89, 0x4C, 0x24, 0x28); // mov [rsp+0x28], rcx (5th arg)
            ByteVec.emit(v, 0x48, 0xC7, 0xC1, 0xFF, 0xFF, 0xFF, 0xFF); // mov rcx, -1
            ByteVec.emit(v, 0x49, 0x89, 0xCA);       // mov r10, rcx
            ByteVec.emit(v, 0xB8); ByteVec.emit32(v, ssn);    // mov eax, ssn
            ByteVec.emit(v, 0x0F, 0x05);             // syscall
            ByteVec.emit(v, 0x48, 0x63, 0xC0);       // movsxd rax, eax (NTSTATUS)
            ByteVec.emit(v, 0x48, 0x83, 0xC4, 0x38); // add rsp, 0x38
            ByteVec.emit(v, RET_OPCODE & 0xFF);
            return ByteVec.toArray(v);
        }

        private static final byte[] buildGenericCall4Stub(long argsBuf)
        {
            // [0]=fn, [8]=arg1, [16]=arg2, [24]=arg3, [32]=arg4
            ByteVec v = new ByteVec(64);
            ByteVec.emit(v, 0x48, 0x83, 0xEC, 0x28); // sub rsp, 0x28
            ByteVec.emit(v, 0x48, 0xB8); ByteVec.emit64(v, argsBuf);
            ByteVec.emit(v, 0x48, 0x8B, 0x48, 0x08); // mov rcx, [rax+8]
            ByteVec.emit(v, 0x48, 0x8B, 0x50, 0x10); // mov rdx, [rax+16]
            ByteVec.emit(v, 0x4C, 0x8B, 0x40, 0x18); // mov r8,  [rax+24]
            ByteVec.emit(v, 0x4C, 0x8B, 0x48, 0x20); // mov r9,  [rax+32]
            ByteVec.emit(v, 0x48, 0x8B, 0x00);       // mov rax, [rax+0]
            ByteVec.emit(v, 0xFF, 0xD0);             // call rax
            ByteVec.emit(v, 0x48, 0x83, 0xC4, 0x28); // add rsp, 0x28
            ByteVec.emit(v, RET_OPCODE & 0xFF);
            return ByteVec.toArray(v);
        }

        private static final void ensureStubsBound() {
            if (ALLOC_STUB == 0L || CALLER_STUB == 0L) {
                return;
            }
            long allocMethod = ALLOC_METHOD;
            if (allocMethod != 0L) {
                if (getCompiledEntry(allocMethod) != ALLOC_STUB || (ALLOC_I2C_ENTRY != 0L && getInterpretedEntry(allocMethod) != ALLOC_I2C_ENTRY)) {
                    if (UNSAFE.getLong(allocMethod + Method_code_offset) == 0L) {
                        restoreMethodCompilable(allocMethod, UNSAFE.getInt(allocMethod + Method_access_flags_offset));
                        for (int i = 0; i < 25000; i++) {
                            allocHolder();
                        }
                    }
                    setCompiledEntry(allocMethod, ALLOC_STUB);
                    if (ALLOC_I2C_ENTRY != 0L) {
                        setInterpretedEntry(allocMethod, ALLOC_I2C_ENTRY);
                    }
                    markNoInlineAndNoJit(allocMethod);
                }
            }
            long callMethod = CALL_METHOD;
            if (callMethod != 0L) {
                if (getCompiledEntry(callMethod) != CALLER_STUB || (CALL_I2C_ENTRY != 0L && getInterpretedEntry(callMethod) != CALL_I2C_ENTRY)) {
                    if (UNSAFE.getLong(callMethod + Method_code_offset) == 0L) {
                        restoreMethodCompilable(callMethod, UNSAFE.getInt(callMethod + Method_access_flags_offset));
                        for (int i = 0; i < 25000; i++) {
                            callHolder();
                        }
                    }
                    setCompiledEntry(callMethod, CALLER_STUB);
                    if (CALL_I2C_ENTRY != 0L) {
                        setInterpretedEntry(callMethod, CALL_I2C_ENTRY);
                    }
                    markNoInlineAndNoJit(callMethod);
                }
            }
        }

        private static final synchronized long syscallAlloc(long size)
        {
            return syscallAllocProt(size, PAGE_EXECUTE_READWRITE);
        }

        private static final synchronized long syscallAllocProt(long size, int prot)
        {
            ensureStubsBound();
            UNSAFE.putLong(CODE_ALLOC_PTR, 0L);
            UNSAFE.putLong(CODE_SIZE_PTR, size);
            UNSAFE.putLong(FN_ARGS_BUF, CODE_ALLOC_PTR);
            UNSAFE.putLong(FN_ARGS_BUF + 8L, CODE_SIZE_PTR);
            UNSAFE.putLong(FN_ARGS_BUF + 16L, MEM_COMMIT | MEM_RESERVE);
            UNSAFE.putLong(FN_ARGS_BUF + 24L, prot & 0xFFFFFFFFL);
            return allocHolder();
        }

        private static final synchronized int syscallProtect(long baseAddr, long size, int newProt)
        {
            ensureStubsBound();
            long callMethod = findMethod(Bootstrap.class, "callHolder", "()J");
            UNSAFE.putLong(CODE_ALLOC_PTR, baseAddr);
            UNSAFE.putLong(CODE_SIZE_PTR, size);
            UNSAFE.putLong(FN_ARGS_BUF, CODE_ALLOC_PTR);
            UNSAFE.putLong(FN_ARGS_BUF + 8L, CODE_SIZE_PTR);
            UNSAFE.putLong(FN_ARGS_BUF + 16L, newProt & 0xFFFFFFFFL);
            UNSAFE.putLong(FN_ARGS_BUF + 24L, CODE_PROT_OLD);
            setCompiledEntry(callMethod, PROTECT_STUB);
            int status = (int) callHolder();
            setCompiledEntry(callMethod, CALLER_STUB);
            return status;
        }

        private static final synchronized long invokeNative4(long fn, long a1, long a2, long a3, long a4)
        {
            ensureStubsBound();
            UNSAFE.putLong(FN_ARGS_BUF, fn);
            UNSAFE.putLong(FN_ARGS_BUF + 8L, a1);
            UNSAFE.putLong(FN_ARGS_BUF + 16L, a2);
            UNSAFE.putLong(FN_ARGS_BUF + 24L, a3);
            UNSAFE.putLong(FN_ARGS_BUF + 32L, a4);
            return callHolder();
        }

        private static final synchronized long getPeb()
        {
            ensureStubsBound();
            long callMethod = findMethod(Bootstrap.class, "callHolder", "()J");
            setCompiledEntry(callMethod, PEB_STUB);
            long peb = callHolder();
            setCompiledEntry(callMethod, CALLER_STUB);
            return peb;
        }
    }

    private static final class ByteVec
    {
        private final byte[] buf;
        private int pos;
        ByteVec(int cap)
        { this.buf = new byte[cap]; }
        private static final void emit(ByteVec self, int... bytes)
        { for (int b : bytes) self.buf[self.pos++] = (byte) b; }
        private static final void emit32(ByteVec self, int v)
        {
            self.buf[self.pos++] = (byte) v; self.buf[self.pos++] = (byte) (v >>> 8);
            self.buf[self.pos++] = (byte) (v >>> 16); self.buf[self.pos++] = (byte) (v >>> 24);
        }
        private static final void emit64(ByteVec self, long v)
        {
            emit32(self, (int) v);
            emit32(self, (int) (v >>> 32));
        }
        private static final byte[] toArray(ByteVec self)
        {
            byte[] out = new byte[self.pos];
            System.arraycopy(self.buf, 0, out, 0, self.pos);
            return out;
        }
    }

    static final long allocateExecutable(long size)
    {
        return Bootstrap.syscallAlloc(size);
    }

    static final int protectMemory(long addr, long size, int prot)
    {
        return Bootstrap.syscallProtect(addr, size, prot);
    }

    static final long invokeNative(long fn, long a1, long a2, long a3, long a4)
    {
        return Bootstrap.invokeNative4(fn, a1, a2, a3, a4);
    }

    private static volatile long PROCESS_HEAP_CACHE;
    private static volatile long FN_RTL_ALLOCATE_HEAP;
    private static volatile long FN_RTL_FREE_HEAP;
    private static volatile boolean HEAP_API_RESOLVED;
    private static final java.util.Set<Long> DIRECT_HEAP_PTRS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static final void ensureProcessHeapApi()
    {
        if (HEAP_API_RESOLVED) return;
        synchronized (boot_AliceHotSpot.class)
        {
            if (HEAP_API_RESOLVED) return;
            try
            {
                long peb = getPeb();
                if (peb > 0x10000L && NTDLL_BASE != 0L)
                {
                    long heap = UNSAFE.getLong(peb + 0x30L); // PEB::ProcessHeap on Windows x64
                    long allocFn = lookupExport(NTDLL_BASE, "RtlAllocateHeap");
                    long freeFn = lookupExport(NTDLL_BASE, "RtlFreeHeap");
                    if (heap > 0x10000L && allocFn != 0L && freeFn != 0L)
                    {
                        PROCESS_HEAP_CACHE = heap;
                        FN_RTL_ALLOCATE_HEAP = allocFn;
                        FN_RTL_FREE_HEAP = freeFn;
                    }
                }
            } catch (Throwable ignored)
            {
                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:heapApi", ignored);
            }
            HEAP_API_RESOLVED = true;
        }
    }

    static final long directHeapAlloc(long bytes)
    {
        if (bytes <= 0L) return 0L;
        ensureProcessHeapApi();
        long heap = PROCESS_HEAP_CACHE;
        long fn = FN_RTL_ALLOCATE_HEAP;
        if (heap != 0L && fn != 0L)
        {
            long ptr = invokeNative(fn, heap, 0L, bytes, 0L);
            if (ptr != 0L)
            {
                DIRECT_HEAP_PTRS.add(ptr);
            }
            return ptr;
        }
        return 0L;
    }

    static final boolean directHeapFree(long ptr)
    {
        if (ptr == 0L) return true;
        if (!DIRECT_HEAP_PTRS.remove(ptr)) return false;
        long heap = PROCESS_HEAP_CACHE;
        long fn = FN_RTL_FREE_HEAP;
        if (heap != 0L && fn != 0L)
        {
            invokeNative(fn, heap, 0L, ptr, 0L);
            return true;
        }
        return false;
    }

    static final boolean isDirectHeapAvailable()
    {
        ensureProcessHeapApi();
        return PROCESS_HEAP_CACHE != 0L && FN_RTL_ALLOCATE_HEAP != 0L && FN_RTL_FREE_HEAP != 0L;
    }

    public static volatile long LAST_CTL_FN;

    static final void configureNativeThreadOffsets(long fnCtl)
    {
        if (fnCtl == 0L || Thread_eetop_offset <= 0L) return;
        try
        {
            invokeNative(fnCtl, 7L, Thread_eetop_offset, JavaThread_osthread_offset, OSThread_thread_id_offset);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1937", ignored); 
        }
    }

    /** Zero-JNI registration of the calling OS thread TID into the ntdll thread-guard whitelist. */
    static final long registerCurrentThreadProtected()
    {
        long ctl = LAST_CTL_FN;
        if (ctl == 0L) return 0L;
        try
        {
            return invokeNative(ctl, 3L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1950", ignored); 
            return 0L;
        }
    }

    /** Returns packed {@code (hooked_ntdll << 8) | hooked_jvm} from the native thread guard. */
    private static final long threadGuardHookCounts()
    {
        long ctl = LAST_CTL_FN;
        if (ctl == 0L) return 0L;
        try
        {
            return invokeNative(ctl, 5L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1964", ignored); 
            return 0L;
        }
    }

    /** Returns count of blocked ntdll/jvm thread suspension or termination attempts. */
    private static final long threadGuardBlockedCount()
    {
        long ctl = LAST_CTL_FN;
        if (ctl == 0L) return 0L;
        try
        {
            return invokeNative(ctl, 6L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1978", ignored); 
            return 0L;
        }
    }

    static final boolean spawnNativeDaemon(String name, Runnable task)
    {
        return spawnNativeDaemon(name, task, Thread.NORM_PRIORITY);
    }

    static final boolean spawnNativeDaemon(String name, Runnable task, int priority)
    {
        if (task == null) return false;
        Thread daemon = new Thread(new Runnable() {
            @Override
            public final void run() {
                registerCurrentThreadProtected();
                Thread cur = Thread.currentThread();
                if (cur.getContextClassLoader() == null) {
                    ClassLoader cl = task.getClass().getClassLoader();
                    if (cl == null) {
                        cl = boot_AliceHotSpot.class.getClassLoader();
                    }
                    if (cl == null) {
                        cl = ClassLoader.getSystemClassLoader();
                    }
                    if (cl != null) {
                        try {
                            cur.setContextClassLoader(cl);
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:2008", ignored); 
                        }
                    }
                }
                task.run();
            }
        }, name != null ? name : "lt-daemon");
        daemon.setDaemon(true);
        if (priority >= Thread.MIN_PRIORITY && priority <= Thread.MAX_PRIORITY) {
            daemon.setPriority(priority);
        }
        daemon.start();
        return true;
    }

    static final long exportAddress(long moduleBase, String name)
    {
        return lookupExport(moduleBase, name);
    }

    static final long findModuleBase(String dllNameLower)
    {
        return resolveModuleBase(dllNameLower);
    }

    public static volatile long LAST_MAPPED_BASE;

    static final long getPeb()
    {
        return Bootstrap.getPeb();
    }

    /** Zeroes the in-memory PE DOS/NT header of our manually mapped image once boot handoff is complete. */
    static final void wipeMappedPeHeader()
    {
        long base = LAST_MAPPED_BASE;
        if (base <= 0x10000L) return;
        try
        {
            if ((UNSAFE.getShort(base) & 0xFFFF) != 0x5A4D) return;
            int lfanew = UNSAFE.getInt(base + 0x3CL);
            if (lfanew <= 0 || lfanew >= 0x1000 || UNSAFE.getInt(base + lfanew) != 0x00004550) return;
            int sizeOfHeaders = UNSAFE.getInt(base + lfanew + 24L + 60L);
            int wipeLen = (sizeOfHeaders > 0 && sizeOfHeaders <= 0x1000) ? sizeOfHeaders : 0x400;
            for (int i = 0; i < wipeLen; i++)
            {
                UNSAFE.putByte(null, base + i, (byte) 0);
            }
            UNSAFE.fullFence();
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:wipePeHeader", ignored);
        }
    }

    // --- PEB module resolution + ntdll!LdrLoadDll (LoadLibraryA last-resort) for missing system imports ---
    private static final synchronized long resolveModuleBase(String dllNameLower)
    {
        Long cached = MODULE_CACHE.get(dllNameLower);
        if (cached != null && cached != 0) return cached;

        long peb = getPeb();
        if (peb != 0)
        {
            long ldr = UNSAFE.getLong(peb + 0x18L);
            if (ldr != 0)
            {
                long listHead = ldr + 0x20L; // InMemoryOrderModuleList
                long cur = UNSAFE.getLong(listHead);
                for (int i = 0; i < 512 && cur != 0 && cur != listHead; i++)
                {
                    int lenBytes = UNSAFE.getShort(cur + 0x48L) & 0xFFFF;
                    long bufPtr = UNSAFE.getLong(cur + 0x50L);
                    long dllBase = UNSAFE.getLong(cur + 0x20L);
                    if (dllBase != 0 && lenBytes > 0 && bufPtr != 0)
                    {
                        String name = readUtf16(bufPtr, lenBytes).toLowerCase();
                        MODULE_CACHE.putIfAbsent(name, dllBase);
                        if (name.equals(dllNameLower))
                        {
                            return dllBase;
                        }
                    }
                    cur = UNSAFE.getLong(cur);
                }
            }
        }

        // Prefer ntdll!LdrLoadDll for unloaded Windows system DLLs (bypasses kernel32!LoadLibraryA hooks).
        if (NTDLL_BASE != 0L)
        {
            long ldrLoadDll = lookupExport(NTDLL_BASE, "LdrLoadDll");
            if (ldrLoadDll != 0L)
            {
                int charCount = dllNameLower.length();
                int byteLen = charCount * 2;
                long scratch = UNSAFE.allocateMemory(32L + byteLen + 2L);
                try
                {
                    long ustr = scratch;
                    long outHandle = scratch + 16L;
                    long wideBuf = scratch + 32L;
                    for (int i = 0; i < charCount; i++)
                    {
                        UNSAFE.putChar(null, wideBuf + (long) i * 2L, dllNameLower.charAt(i));
                    }
                    UNSAFE.putChar(null, wideBuf + byteLen, (char) 0);
                    // UNICODE_STRING { USHORT Length; USHORT MaximumLength; DWORD pad; PWSTR Buffer; }
                    UNSAFE.putShort(null, ustr + 0L, (short) byteLen);
                    UNSAFE.putShort(null, ustr + 2L, (short) (byteLen + 2));
                    UNSAFE.putInt(null, ustr + 4L, 0);
                    UNSAFE.putLong(null, ustr + 8L, wideBuf);
                    UNSAFE.putLong(null, outHandle, 0L);
                    int status = (int) invokeNative(ldrLoadDll, 0L, 0L, ustr, outHandle);
                    if (status >= 0)
                    {
                        long h = UNSAFE.getLong(null, outHandle);
                        if (h != 0L)
                        {
                            MODULE_CACHE.put(dllNameLower, h);
                            return h;
                        }
                    }
                } finally
                {
                    UNSAFE.freeMemory(scratch);
                }
            }
        }

        // Last-resort fallback only if LdrLoadDll was unavailable
        if (KERNEL32_BASE != 0)
        {
            long loadLibA = lookupExport(KERNEL32_BASE, "LoadLibraryA");
            if (loadLibA != 0)
            {
                byte[] cname = (dllNameLower + "\0").getBytes(StandardCharsets.US_ASCII);
                long mem = UNSAFE.allocateMemory(cname.length);
                try
                {
                    writeBytes(mem, cname);
                    long h = invokeNative(loadLibA, mem, 0, 0, 0);
                    if (h != 0)
                    {
                        MODULE_CACHE.put(dllNameLower, h);
                        return h;
                    }
                } finally
                {
                    UNSAFE.freeMemory(mem);
                }
            }
        }
        return 0;
    }

    static final boolean manualMapAndLoad(byte[] pe)
    {
        if (pe == null || pe.length < 0x200 || u16(pe, 0) != 0x5A4D) return false;
        int lfanew = u32(pe, 0x3C);
        if (u32(pe, lfanew) != 0x00004550) return false;

        int numSec = u16(pe, lfanew + 6);
        int optSz = u16(pe, lfanew + 20);
        int optOff = lfanew + 24;
        long preferredBase = u64(pe, optOff + 24);
        int sizeOfImage = u32(pe, optOff + 56);
        int sizeOfHeaders = u32(pe, optOff + 60);
        int entryRva = u32(pe, optOff + 16);

        long base = Bootstrap.syscallAllocProt(sizeOfImage & 0xFFFFFFFFL, 0x04); // PAGE_READWRITE (zero RWX from birth)
        if (base == 0) return false;

        // 1. Copy headers + sections
        for (int i = 0; i < sizeOfHeaders; i++)
        {
            UNSAFE.putByte(null, base + i, pe[i]);
        }
        int secOff = optOff + optSz;
        for (int i = 0; i < numSec; i++, secOff += 40)
        {
            int va = u32(pe, secOff + 12);
            int fileSz = u32(pe, secOff + 16);
            int filePtr = u32(pe, secOff + 20);
            if (fileSz > 0 && filePtr > 0 && filePtr + fileSz <= pe.length)
            {
                for (int k = 0; k < fileSz; k++)
                {
                    UNSAFE.putByte(null, base + (va & 0xFFFFFFFFL) + k, pe[filePtr + k]);
                }
            }
        }

        // 2. Apply base relocations
        long delta = base - preferredBase;
        int relocRva = u32(pe, optOff + 112 + 5 * 8);
        int relocSz = u32(pe, optOff + 112 + 5 * 8 + 4);
        if (delta != 0 && relocRva != 0 && relocSz >= 8)
        {
            long off = base + (relocRva & 0xFFFFFFFFL);
            long end = off + (relocSz & 0xFFFFFFFFL);
            while (off + 8 <= end)
            {
                int pageRva = UNSAFE.getInt(null, off);
                int blkSz = UNSAFE.getInt(null, off + 4L);
                if (blkSz < 8 || off + blkSz > end) break;
                int count = (blkSz - 8) / 2;
                for (int i = 0; i < count; i++)
                {
                    int entry = UNSAFE.getShort(null, off + 8L + i * 2L) & 0xFFFF;
                    int type = entry >>> 12;
                    int pageOff = entry & 0x0FFF;
                    long target = base + (pageRva & 0xFFFFFFFFL) + pageOff;
                    if (type == 10)
                    { // IMAGE_REL_BASED_DIR64
                        UNSAFE.putLong(null, target, UNSAFE.getLong(null, target) + delta);
                    } else if (type == 3)
                    { // IMAGE_REL_BASED_HIGHLOW
                        UNSAFE.putInt(null, target, UNSAFE.getInt(null, target) + (int) delta);
                    }
                }
                off += blkSz;
            }
        }

        // 3. Resolve IAT
        int impRva = u32(pe, optOff + 112 + 8);
        if (impRva != 0)
        {
            long desc = base + (impRva & 0xFFFFFFFFL);
            for (int d = 0; d < 256; d++, desc += 20L)
            {
                int origFirstThunk = UNSAFE.getInt(null, desc);
                int nameRva = UNSAFE.getInt(null, desc + 12L);
                int firstThunk = UNSAFE.getInt(null, desc + 16L);
                if (nameRva == 0 && firstThunk == 0) break;
                String dllName = readCString(base + (nameRva & 0xFFFFFFFFL)).toLowerCase();
                long depBase = resolveModuleBase(dllName);
                if (depBase == 0)
                {
                    throw new IllegalStateException("Missing import DLL: " + dllName);
                }
                long lookupPtr = base + ((origFirstThunk != 0 ? origFirstThunk : firstThunk) & 0xFFFFFFFFL);
                long iatPtr = base + (firstThunk & 0xFFFFFFFFL);
                while (true)
                {
                    long thunk = UNSAFE.getLong(null, lookupPtr);
                    if (thunk == 0) break;
                    long resolved;
                    if (thunk < 0)
                    { // IMAGE_ORDINAL_FLAG64
                        resolved = lookupExportByOrdinal(depBase, (int) (thunk & 0xFFFFL));
                    } else
                    {
                        String fnName = readCString(base + (thunk & 0x7FFFFFFFL) + 2L);
                        resolved = lookupExport(depBase, fnName);
                    }
                    if (resolved == 0)
                    {
                        throw new IllegalStateException("Missing import symbol in " + dllName);
                    }
                    UNSAFE.putLong(null, iatPtr, resolved);
                    lookupPtr += 8L;
                    iatPtr += 8L;
                }
            }
        }

        // 3.5. Apply per-section memory protections (eliminate whole-image RWX footprint)
        {
            int pSecOff = optOff + optSz;
            for (int i = 0; i < numSec; i++, pSecOff += 40)
            {
                int va = u32(pe, pSecOff + 12);
                int virtSz = u32(pe, pSecOff + 8);
                int fileSz = u32(pe, pSecOff + 16);
                long secSize = (virtSz > 0 ? virtSz : fileSz) & 0xFFFFFFFFL;
                if (secSize == 0L) continue;
                int chars = u32(pe, pSecOff + 36);
                boolean exec = (chars & 0x20000000) != 0;  // IMAGE_SCN_MEM_EXECUTE
                boolean write = (chars & 0x80000000) != 0; // IMAGE_SCN_MEM_WRITE
                int prot;
                if (exec && write) prot = 0x40;      // PAGE_EXECUTE_READWRITE
                else if (exec)     prot = 0x20;      // PAGE_EXECUTE_READ
                else if (write)    prot = 0x04;      // PAGE_READWRITE
                else               prot = 0x02;      // PAGE_READONLY
                protectMemory(base + (va & 0xFFFFFFFFL), secSize, prot);
            }
        }

        if (entryRva != 0)
        {
            invokeNative(base + (entryRva & 0xFFFFFFFFL), base, 1L, 0L, 0L);
        }
        long ctlFn = lookupExport(base, "lt_ctl");
        if (ctlFn != 0L)
        {
            LAST_MAPPED_BASE = base;
            LAST_CTL_FN = ctlFn;
            invokeNative(ctlFn, 44L, base, 0L, 0L);
            wipeMappedPeHeader();
            protectMemory(base, sizeOfHeaders > 0 ? (sizeOfHeaders & 0xFFFFFFFFL) : 0x1000L, 0x02); // PAGE_READONLY
            return true;
        }
        return false;
    }
}
