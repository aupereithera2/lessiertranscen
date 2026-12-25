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
    public static final int PAGE_READONLY = 0x02;
    public static final int PAGE_READWRITE = 0x04;
    public static final int PAGE_EXECUTE_READ = 0x20;
    public static final int PAGE_EXECUTE_READWRITE = 0x40;

    static final Unsafe UNSAFE = (Unsafe) boot_DirectMemory.optionalInternalUnsafe();
    private static final long JVM_BASE;
    private static final long JVM_SIZE;
    private static final long NTDLL_BASE;
    private static final long KERNEL32_BASE;
    private static final long METHOD_VTABLE_PTR;
    private static final long SHARED_METHOD_VTABLE_PTR;

    // HotSpot VMStructs offsets resolved dynamically from jvm.dll exports
    public static final int klass_offset;
    public static final long Klass_layout_helper_offset;
    public static final long Klass_name_offset;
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
    public static final long CompressedKlass_base;
    public static final int CompressedKlass_shift;
    public static final boolean USE_COMPRESSED_KLASS;
    public static final boolean KLASS_HEADER_VALIDATED;
    public static final boolean KLASS_VTABLE_IN_JVM;
    public static final long JAVA_HEAP_START;
    public static final long JAVA_HEAP_END;
    private static final long VIRTUAL_QUERY_FN;
    private static final ThreadLocal<Long> VQ_MBI_BUF = new ThreadLocal<>();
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
    private static DiskJvmTables initDiskTables;

    static
    {
        JVM_BASE = locateJvmBase();
        if (JVM_BASE == 0)
        {
            throw new IllegalStateException("h0");
        }
        JVM_SIZE = readPeImageSize(JVM_BASE);
        String suffix = dllSuffix();
        long dmK32 = boot_DirectMemory.getKernel32Base();
        long dmNtdll = boot_DirectMemory.getNtdllBase();
        KERNEL32_BASE = dmK32 != 0L ? dmK32 : locateImportModuleBase(JVM_BASE, "kernel32" + suffix);
        long ntdll = dmNtdll != 0L ? dmNtdll : locateImportModuleBase(JVM_BASE, "ntdll" + suffix);
        if (ntdll == 0L && KERNEL32_BASE != 0L)
        {
            ntdll = locateImportModuleBase(KERNEL32_BASE, "ntdll" + suffix);
            if (ntdll == 0L)
            {
                long kb = locateImportModuleBase(KERNEL32_BASE, "kernelbase" + suffix);
                if (kb != 0L) ntdll = locateImportModuleBase(kb, "ntdll" + suffix);
            }
        }
        NTDLL_BASE = ntdll;
        if (NTDLL_BASE != 0) MODULE_CACHE.put("ntdll" + suffix, NTDLL_BASE);
        if (KERNEL32_BASE != 0) MODULE_CACHE.put("kernel32" + suffix, KERNEL32_BASE);
        MODULE_CACHE.put("jvm" + suffix, JVM_BASE);

        DiskJvmTables diskTables = DiskJvmTables.tryLoad(JVM_BASE, JVM_SIZE);
        initDiskTables = diskTables;
        long structs = 0L;
        long stride = 0L;
        long offType = 0L;
        long offField = 0L;
        long offOff = 0L;
        long offAddr = 0L;

        long types = 0L;
        long tStride = 0L;
        long tOffName = 0L;
        long tOffSize = 0L;

        long ints = 0L;
        long iStride = 0L;
        long iOffName = 0L;
        long iOffVal = 0L;

        if (diskTables == null)
        {
            structs = readExportPointer(JVM_BASE, "gHotSpotVMStructs");
            stride = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryArrayStride");
            offType = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryTypeNameOffset");
            offField = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryFieldNameOffset");
            offOff = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryOffsetOffset");
            offAddr = readExportPointer(JVM_BASE, "gHotSpotVMStructEntryAddressOffset");

            types = readExportPointer(JVM_BASE, "gHotSpotVMTypes");
            tStride = readExportPointer(JVM_BASE, "gHotSpotVMTypeEntryArrayStride");
            tOffName = readExportPointer(JVM_BASE, "gHotSpotVMTypeEntryTypeNameOffset");
            tOffSize = readExportPointer(JVM_BASE, "gHotSpotVMTypeEntrySizeOffset");

            ints = readExportPointer(JVM_BASE, "gHotSpotVMIntConstants");
            iStride = readExportPointer(JVM_BASE, "gHotSpotVMIntConstantEntryArrayStride");
            iOffName = readExportPointer(JVM_BASE, "gHotSpotVMIntConstantEntryNameOffset");
            iOffVal = readExportPointer(JVM_BASE, "gHotSpotVMIntConstantEntryValueOffset");
        }

        long koAddr = findStaticAddr(structs, stride, offType, offField, offAddr, "java_lang_Class", "_klass_offset");
        klass_offset = koAddr != 0 ? boot_DirectMemory.directGetInt(koAddr) : 16;
        Klass_layout_helper_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Klass", "_layout_helper", 8L);
        Klass_name_offset = findFieldOffset(structs, stride, offType, offField, offOff, "Klass", "_name", 0x10L);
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
        CompressedOops_base = coBaseAddr != 0L ? boot_DirectMemory.directGetLong(coBaseAddr) : 0L;
        CompressedOops_shift = coShiftAddr != 0L ? boot_DirectMemory.directGetInt(coShiftAddr) : 0;
        long ckBaseAddr = findStaticAddr(structs, stride, offType, offField, offAddr, "CompressedKlassPointers", "_narrow_klass._base");
        long ckShiftAddr = findStaticAddr(structs, stride, offType, offField, offAddr, "CompressedKlassPointers", "_narrow_klass._shift");
        CompressedKlass_base = ckBaseAddr != 0L ? boot_DirectMemory.directGetLong(ckBaseAddr) : 0L;
        CompressedKlass_shift = ckShiftAddr != 0L ? boot_DirectMemory.directGetInt(ckShiftAddr) : 0;
        long heapStart = 0L;
        long heapEnd = 0L;
        long chAddr = findStaticAddr(structs, stride, offType, offField, offAddr, "Universe", "_collectedHeap");
        long chReservedOff = findFieldOffset(structs, stride, offType, offField, offOff, "CollectedHeap", "_reserved", -1L);
        long mrStartOff = findFieldOffset(structs, stride, offType, offField, offOff, "MemRegion", "_start", 0L);
        long mrWordSizeOff = findFieldOffset(structs, stride, offType, offField, offOff, "MemRegion", "_word_size", 8L);
        if (chAddr != 0L && chReservedOff >= 0L && mrStartOff >= 0L && mrWordSizeOff >= 0L)
        {
            long chPtr = boot_DirectMemory.directGetLong(chAddr);
            if (isPlausibleMetadataPtr(chPtr))
            {
                long start = boot_DirectMemory.directGetLong(chPtr + chReservedOff + mrStartOff);
                long words = boot_DirectMemory.directGetLong(chPtr + chReservedOff + mrWordSizeOff);
                if (start > 0x10000L && words > 0L)
                {
                    long end = start + (words << 3);
                    if (end > start)
                    {
                        heapStart = start;
                        heapEnd = end;
                    }
                }
            }
        }
        VIRTUAL_QUERY_FN = KERNEL32_BASE != 0L ? lookupExport(KERNEL32_BASE, "VirtualQuery") : 0L;
        JavaThread_osthread_offset = findFieldOffset(structs, stride, offType, offField, offOff, "JavaThread", "_osthread", 0x228L);
        OSThread_thread_id_offset = findFieldOffset(structs, stride, offType, offField, offOff, "OSThread", "_thread_id", 0x28L);
        long eetopOff = -1L;
        try {
            eetopOff = boot_DirectMemory.directObjectFieldOffset(Thread.class, "eetop");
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
        initDiskTables = null;
        Object probeObj = new Object();
        long objKlass = getKlass(Object.class);
        boolean useCompressedKlass = false;
        boolean klassHeaderValid = false;
        if (isPlausibleMetadataPtr(objKlass))
        {
            int sampleNk = boot_DirectMemory.directGetObjInt(probeObj, oopDesc_compressed_klass_offset);
            if (sampleNk != 0
                    && (CompressedKlass_base + (Integer.toUnsignedLong(sampleNk) << CompressedKlass_shift)) == objKlass)
            {
                useCompressedKlass = true;
                klassHeaderValid = true;
            }
            else if (boot_DirectMemory.directGetObjLong(probeObj, 8L) == objKlass)
            {
                useCompressedKlass = false;
                klassHeaderValid = true;
            }
        }
        USE_COMPRESSED_KLASS = useCompressedKlass;
        KLASS_HEADER_VALIDATED = klassHeaderValid;
        KLASS_VTABLE_IN_JVM = isPlausibleMetadataPtr(objKlass) && isInsideJvmImage(boot_DirectMemory.directGetLong(objKlass));
        if (heapStart > 0L && heapEnd > heapStart)
        {
            Object[] probeArr = new Object[]{ probeObj };
            int refBase = boot_DirectMemory.directArrayBaseOffset(Object[].class);
            int refScale = boot_DirectMemory.directArrayIndexScale(Object[].class);
            long probeAddr = 0L;
            if (refBase > 0 && refScale == 4)
            {
                long raw = Integer.toUnsignedLong(boot_DirectMemory.directGetObjInt(probeArr, refBase));
                probeAddr = CompressedOops_base + (raw << CompressedOops_shift);
            }
            else if (refBase > 0 && refScale == 8)
            {
                probeAddr = boot_DirectMemory.directGetObjLong(probeArr, refBase);
            }
            if (probeAddr < heapStart || probeAddr >= heapEnd)
            {
                heapStart = 0L;
                heapEnd = 0L;
            }
        }
        JAVA_HEAP_START = heapStart;
        JAVA_HEAP_END = heapEnd;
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
            boot_DirectMemory.TRUSTED_LOOKUP;

    // --- Locate jvm.dll base without Win32 API calls ---
    private static final long locateJvmBase()
    {
        long dmBase = boot_DirectMemory.getJvmBase();
        if (dmBase > 0x10000L) return dmBase;
        Class<?> probe = boot_AliceHotSpot.class;
        for (int off : new int[] { 16, 24, 12, 8, 32 })
        {
            long klass = boot_DirectMemory.directGetObjLong(probe, (long) off);
            if (klass <= 0x10000000L || (klass & 7L) != 0) continue;
            long vtbl = boot_DirectMemory.directGetLong(klass);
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
            if ((boot_DirectMemory.directGetShort(page) & 0xFFFF) == 0x5A4D)
            {
                int lfanew = boot_DirectMemory.directGetInt(page + 0x3C);
                if (lfanew > 0 && lfanew < 0x1000 && boot_DirectMemory.directGetInt(page + lfanew) == 0x00004550)
                {
                    return page;
                }
            }
        }
        return 0;
    }

    private static final long locateImportModuleBase(long peBase, String targetDllLower)
    {
        int lfanew = boot_DirectMemory.directGetInt(peBase + 0x3C);
        long opt = peBase + lfanew + 24L;
        int impRva = boot_DirectMemory.directGetInt(opt + 112L + 8L); // DataDirectory[1] = IMPORT
        if (impRva == 0) return 0;
        long desc = peBase + (impRva & 0xFFFFFFFFL);
        for (int i = 0; i < 256; i++, desc += 20L)
        {
            int nameRva = boot_DirectMemory.directGetInt(desc + 12L);
            int firstThunk = boot_DirectMemory.directGetInt(desc + 16L);
            if (nameRva == 0 && firstThunk == 0) break;
            if (nameRva == 0 || firstThunk == 0) continue;
            String dllName = readCString(peBase + (nameRva & 0xFFFFFFFFL)).toLowerCase();
            if (dllName.equals(targetDllLower))
            {
                long fnAddr = boot_DirectMemory.directGetLong(peBase + (firstThunk & 0xFFFFFFFFL));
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
            byte b = boot_DirectMemory.directGetByte(addr + i);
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
            buf[i] = (char) boot_DirectMemory.directGetShort(addr + (long) i * 2L);
        }
        return new String(buf);
    }

    // --- PE Export Lookup (memory) ---
    private static final long lookupExport(long moduleBase, String name)
    {
        if (moduleBase == 0 || name == null) return 0;
        int lfanew = boot_DirectMemory.directGetInt(moduleBase + 0x3C);
        long opt = moduleBase + lfanew + 24L;
        int expRva = boot_DirectMemory.directGetInt(opt + 112L);
        int expSize = boot_DirectMemory.directGetInt(opt + 112L + 4L);
        if (expRva == 0) return 0;
        long exp = moduleBase + (expRva & 0xFFFFFFFFL);
        int numNames = boot_DirectMemory.directGetInt(exp + 24L);
        long addrTable = moduleBase + (boot_DirectMemory.directGetInt(exp + 28L) & 0xFFFFFFFFL);
        long nameTable = moduleBase + (boot_DirectMemory.directGetInt(exp + 32L) & 0xFFFFFFFFL);
        long ordTable = moduleBase + (boot_DirectMemory.directGetInt(exp + 36L) & 0xFFFFFFFFL);

        int lo = 0, hi = numNames - 1;
        while (lo <= hi)
        {
            int mid = (lo + hi) >>> 1;
            int nRva = boot_DirectMemory.directGetInt(nameTable + (long) mid * 4L);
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
                int ord = boot_DirectMemory.directGetShort(ordTable + (long) mid * 2L) & 0xFFFF;
                int fnRva = boot_DirectMemory.directGetInt(addrTable + (long) ord * 4L);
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
        int lfanew = boot_DirectMemory.directGetInt(moduleBase + 0x3C);
        long opt = moduleBase + lfanew + 24L;
        int expRva = boot_DirectMemory.directGetInt(opt + 112L);
        int expSize = boot_DirectMemory.directGetInt(opt + 112L + 4L);
        if (expRva == 0) return 0;
        long exp = moduleBase + (expRva & 0xFFFFFFFFL);
        int ordBase = boot_DirectMemory.directGetInt(exp + 16L);
        int numFuncs = boot_DirectMemory.directGetInt(exp + 20L);
        int idx = ordinal - ordBase;
        if (idx < 0 || idx >= numFuncs) return 0;
        long addrTable = moduleBase + (boot_DirectMemory.directGetInt(exp + 28L) & 0xFFFFFFFFL);
        long fnRvaU = boot_DirectMemory.directGetInt(addrTable + (long) idx * 4L) & 0xFFFFFFFFL;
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
        return addr == 0 ? 0 : boot_DirectMemory.directGetLong(addr);
    }

    /**
     * Parses HotSpot Serviceability Agent tables ({@code gHotSpotVMStructs}, {@code gHotSpotVMTypes},
     * {@code gHotSpotVMIntConstants}) directly from the on-disk {@code jvm.dll} PE64 image and
     * relocates static-field VAs against the live {@code JVM_BASE}, making offset discovery immune
     * to in-memory {@code gHotSpotVM*} export pointer blinding or table wiping.
     */
    private static final class DiskJvmTables
    {
        private final Map<String, Long> fieldOffsets = new HashMap<>(1024);
        private final Map<String, Long> staticAddrs = new HashMap<>(256);
        private final Map<String, Long> typeSizes = new HashMap<>(512);
        private final Map<String, Integer> intConstants = new HashMap<>(512);

        private DiskJvmTables()
        {}

        final long findFieldOffset(String owner, String field, long fallback)
        {
            Long v = fieldOffsets.get(owner + '\0' + field);
            return v != null ? v.longValue() : fallback;
        }

        final long findStaticAddr(String owner, String field)
        {
            Long v = staticAddrs.get(owner + '\0' + field);
            return v != null ? v.longValue() : 0L;
        }

        final long findTypeSize(String name, long fallback)
        {
            Long v = typeSizes.get(name);
            return v != null ? v.longValue() : fallback;
        }

        final int findIntConstant(String name, int fallback)
        {
            Integer v = intConstants.get(name);
            return v != null ? v.intValue() : fallback;
        }

        static final DiskJvmTables tryLoad(long liveJvmBase, long liveJvmSize)
        {
            if (liveJvmBase <= 0x10000L || liveJvmSize <= 0L) return null;
            String javaHome = System.getProperty("java.home");
            if (javaHome == null || javaHome.isEmpty()) return null;
            int liveTimestamp = 0;
            boolean haveLiveTimestamp = false;
            try
            {
                int liveLfanew = boot_DirectMemory.directGetInt(liveJvmBase + 0x3CL);
                if (liveLfanew > 0 && liveLfanew < 0x1000)
                {
                    liveTimestamp = boot_DirectMemory.directGetInt(liveJvmBase + liveLfanew + 8L);
                    haveLiveTimestamp = true;
                }
            } catch (Throwable ignored)
            {
            }
            Path home = Path.of(javaHome);
            String dll = "jvm" + dllSuffix();
            Path[] candidates = new Path[]{
                home.resolve("bin").resolve("server").resolve(dll),
                home.resolve("bin").resolve("client").resolve(dll),
                home.resolve("bin").resolve(dll),
                home.resolve("jre").resolve("bin").resolve("server").resolve(dll),
                home.resolve("jre").resolve("bin").resolve("client").resolve(dll)
            };
            for (Path candidate : candidates)
            {
                try
                {
                    if (!Files.isRegularFile(candidate)) continue;
                    byte[] raw = Files.readAllBytes(candidate);
                    DiskJvmTables parsed = parsePe64(raw, liveJvmBase, liveJvmSize, liveTimestamp, haveLiveTimestamp);
                    if (parsed != null) return parsed;
                } catch (Throwable ignored)
                {
                }
            }
            return null;
        }

        private static final int u16(byte[] b, int off)
        {
            return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
        }

        private static final int i32(byte[] b, int off)
        {
            return (b[off] & 0xFF)
                    | ((b[off + 1] & 0xFF) << 8)
                    | ((b[off + 2] & 0xFF) << 16)
                    | ((b[off + 3] & 0xFF) << 24);
        }

        private static final long u32(byte[] b, int off)
        {
            return i32(b, off) & 0xFFFFFFFFL;
        }

        private static final long i64(byte[] b, int off)
        {
            return (u32(b, off)) | (u32(b, off + 4) << 32);
        }

        private static final int rvaToFileOffset(long rva, int numSec, long[] secVa, long[] secVirtSize, long[] secRawPtr, long[] secRawSize, int fileLen)
        {
            if (rva < 0L) return -1;
            for (int i = 0; i < numSec; i++)
            {
                long va = secVa[i];
                long span = Math.max(secVirtSize[i], secRawSize[i]);
                if (rva >= va && rva < va + span)
                {
                    long delta = rva - va;
                    if (delta >= secRawSize[i]) return -2; // zero-initialized .bss tail
                    long fo = secRawPtr[i] + delta;
                    return (fo >= 0L && fo < fileLen) ? (int) fo : -1;
                }
            }
            return -1;
        }

        private static final String readCStrAtOff(byte[] b, int off)
        {
            if (off < 0 || off >= b.length) return "";
            int end = off;
            int limit = Math.min(b.length, off + 512);
            while (end < limit && b[end] != 0) end++;
            return new String(b, off, end - off, StandardCharsets.ISO_8859_1);
        }

        private static final String readCStrAtVa(byte[] b, long va, long imageBase, long imageSize,
                int numSec, long[] secVa, long[] secVirtSize, long[] secRawPtr, long[] secRawSize)
        {
            if (va < imageBase || va >= imageBase + imageSize) return "";
            int fo = rvaToFileOffset(va - imageBase, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
            return fo >= 0 ? readCStrAtOff(b, fo) : "";
        }

        private static final long readExportQword(byte[] b, Map<String, Long> exports, String name,
                int numSec, long[] secVa, long[] secVirtSize, long[] secRawPtr, long[] secRawSize)
        {
            Long rvaObj = exports.get(name);
            if (rvaObj == null) return 0L;
            int fo = rvaToFileOffset(rvaObj.longValue(), numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
            if (fo == -2) return 0L; // .bss zero-initialized scalar (e.g. offset == 0)
            if (fo < 0 || fo + 8 > b.length) return 0L;
            return i64(b, fo);
        }

        private static final DiskJvmTables parsePe64(
                byte[] b, long liveJvmBase, long liveJvmSize, int liveTimestamp, boolean haveLiveTimestamp)
        {
            if (b == null || b.length < 0x200) return null;
            if (b[0] != 'M' || b[1] != 'Z') return null;
            int lfanew = i32(b, 0x3C);
            if (lfanew <= 0 || lfanew + 0x108 > b.length) return null;
            if (b[lfanew] != 'P' || b[lfanew + 1] != 'E' || b[lfanew + 2] != 0 || b[lfanew + 3] != 0) return null;
            int numSec = u16(b, lfanew + 6);
            int diskTimestamp = i32(b, lfanew + 8);
            int optSize = u16(b, lfanew + 20);
            int optOff = lfanew + 24;
            if (optSize < 0x78 || optOff + optSize > b.length) return null;
            if (u16(b, optOff) != 0x20B) return null; // PE32+ only
            long imageBase = i64(b, optOff + 24);
            long imageSize = u32(b, optOff + 56);
            if (imageSize != liveJvmSize) return null;
            if (haveLiveTimestamp && diskTimestamp != liveTimestamp) return null;
            long expRva = u32(b, optOff + 112);
            if (expRva <= 0L || numSec <= 0 || numSec > 128) return null;

            int secOff = optOff + optSize;
            if (secOff + numSec * 40 > b.length) return null;
            long[] secVa = new long[numSec];
            long[] secVirtSize = new long[numSec];
            long[] secRawPtr = new long[numSec];
            long[] secRawSize = new long[numSec];
            for (int i = 0; i < numSec; i++)
            {
                int s = secOff + i * 40;
                secVirtSize[i] = u32(b, s + 8);
                secVa[i] = u32(b, s + 12);
                secRawSize[i] = u32(b, s + 16);
                secRawPtr[i] = u32(b, s + 20);
            }

            int expOff = rvaToFileOffset(expRva, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
            if (expOff < 0 || expOff + 40 > b.length) return null;
            int numNames = (int) u32(b, expOff + 24);
            long funcsRva = u32(b, expOff + 28);
            long namesRva = u32(b, expOff + 32);
            long ordsRva = u32(b, expOff + 36);
            int funcsOff = rvaToFileOffset(funcsRva, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
            int namesOff = rvaToFileOffset(namesRva, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
            int ordsOff = rvaToFileOffset(ordsRva, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
            if (funcsOff < 0 || namesOff < 0 || ordsOff < 0 || numNames <= 0 || numNames > 100000) return null;

            Map<String, Long> saExports = new HashMap<>(32);
            for (int i = 0; i < numNames; i++)
            {
                int nOff = namesOff + i * 4;
                int oOff = ordsOff + i * 2;
                if (nOff + 4 > b.length || oOff + 2 > b.length) break;
                int strOff = rvaToFileOffset(u32(b, nOff), numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
                if (strOff < 0 || strOff + 10 >= b.length) continue;
                // Fast prefix check for "gHotSpotVM"
                if (b[strOff] != 'g' || b[strOff + 1] != 'H' || b[strOff + 2] != 'o' || b[strOff + 3] != 't'
                        || b[strOff + 4] != 'S' || b[strOff + 5] != 'p' || b[strOff + 6] != 'o'
                        || b[strOff + 7] != 't' || b[strOff + 8] != 'V' || b[strOff + 9] != 'M')
                {
                    continue;
                }
                String sym = readCStrAtOff(b, strOff);
                int ord = u16(b, oOff);
                int fOff = funcsOff + ord * 4;
                if (fOff + 4 <= b.length)
                {
                    saExports.put(sym, Long.valueOf(u32(b, fOff)));
                }
            }

            long structsVa = readExportQword(b, saExports, "gHotSpotVMStructs", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long stride = readExportQword(b, saExports, "gHotSpotVMStructEntryArrayStride", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long offType = readExportQword(b, saExports, "gHotSpotVMStructEntryTypeNameOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long offField = readExportQword(b, saExports, "gHotSpotVMStructEntryFieldNameOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long offOff = readExportQword(b, saExports, "gHotSpotVMStructEntryOffsetOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long offAddr = readExportQword(b, saExports, "gHotSpotVMStructEntryAddressOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);

            long typesVa = readExportQword(b, saExports, "gHotSpotVMTypes", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long tStride = readExportQword(b, saExports, "gHotSpotVMTypeEntryArrayStride", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long tOffName = readExportQword(b, saExports, "gHotSpotVMTypeEntryTypeNameOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long tOffSize = readExportQword(b, saExports, "gHotSpotVMTypeEntrySizeOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);

            long intsVa = readExportQword(b, saExports, "gHotSpotVMIntConstants", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long iStride = readExportQword(b, saExports, "gHotSpotVMIntConstantEntryArrayStride", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long iOffName = readExportQword(b, saExports, "gHotSpotVMIntConstantEntryNameOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);
            long iOffVal = readExportQword(b, saExports, "gHotSpotVMIntConstantEntryValueOffset", numSec, secVa, secVirtSize, secRawPtr, secRawSize);

            if (structsVa < imageBase || structsVa >= imageBase + imageSize || stride <= 0L || stride > 256L
                    || offType < 0L || offType + 8L > stride || offField < 0L || offField + 8L > stride
                    || offOff < 0L || offOff + 8L > stride || offAddr < 0L || offAddr + 8L > stride)
            {
                return null;
            }
            if (typesVa < imageBase || typesVa >= imageBase + imageSize || tStride <= 0L || tStride > 256L
                    || tOffName < 0L || tOffName + 8L > tStride || tOffSize < 0L || tOffSize + 8L > tStride)
            {
                return null;
            }
            if (intsVa < imageBase || intsVa >= imageBase + imageSize || iStride <= 0L || iStride > 256L
                    || iOffName < 0L || iOffName + 8L > iStride || iOffVal < 0L || iOffVal + 4L > iStride)
            {
                return null;
            }

            DiskJvmTables out = new DiskJvmTables();
            long structsRva = structsVa - imageBase;
            for (int i = 0; i < 10000; i++)
            {
                int eo = rvaToFileOffset(structsRva + (long) i * stride, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
                if (eo < 0 || eo + stride > b.length) break;
                long typeVa = i64(b, eo + (int) offType);
                if (typeVa == 0L) break;
                long fieldVa = i64(b, eo + (int) offField);
                if (fieldVa == 0L) continue;
                String owner = readCStrAtVa(b, typeVa, imageBase, imageSize, numSec, secVa, secVirtSize, secRawPtr, secRawSize);
                String field = readCStrAtVa(b, fieldVa, imageBase, imageSize, numSec, secVa, secVirtSize, secRawPtr, secRawSize);
                if (owner.isEmpty() || field.isEmpty()) continue;
                String key = owner + '\0' + field;
                out.fieldOffsets.putIfAbsent(key, Long.valueOf(i64(b, eo + (int) offOff)));
                long addrVa = i64(b, eo + (int) offAddr);
                if (addrVa >= imageBase && addrVa < imageBase + imageSize)
                {
                    out.staticAddrs.putIfAbsent(key, Long.valueOf(liveJvmBase + (addrVa - imageBase)));
                }
            }

            long typesRva = typesVa - imageBase;
            for (int i = 0; i < 10000; i++)
            {
                int eo = rvaToFileOffset(typesRva + (long) i * tStride, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
                if (eo < 0 || eo + tStride > b.length) break;
                long nameVa = i64(b, eo + (int) tOffName);
                if (nameVa == 0L) break;
                String typeName = readCStrAtVa(b, nameVa, imageBase, imageSize, numSec, secVa, secVirtSize, secRawPtr, secRawSize);
                if (!typeName.isEmpty())
                {
                    out.typeSizes.putIfAbsent(typeName, Long.valueOf(i64(b, eo + (int) tOffSize)));
                }
            }

            long intsRva = intsVa - imageBase;
            for (int i = 0; i < 10000; i++)
            {
                int eo = rvaToFileOffset(intsRva + (long) i * iStride, numSec, secVa, secVirtSize, secRawPtr, secRawSize, b.length);
                if (eo < 0 || eo + iStride > b.length) break;
                long nameVa = i64(b, eo + (int) iOffName);
                if (nameVa == 0L) break;
                String constName = readCStrAtVa(b, nameVa, imageBase, imageSize, numSec, secVa, secVirtSize, secRawPtr, secRawSize);
                if (!constName.isEmpty())
                {
                    out.intConstants.putIfAbsent(constName, Integer.valueOf(i32(b, eo + (int) iOffVal)));
                }
            }

            return (out.fieldOffsets.size() >= 100 && out.typeSizes.size() >= 50) ? out : null;
        }
    }

    // --- VMStructs queries ---
    private static final long findFieldOffset(long structs, long stride, long offType, long offField, long offOff,
                                        String owner, String field, long fallback)
                                        {
        DiskJvmTables dt = initDiskTables;
        if (dt != null) return dt.findFieldOffset(owner, field, fallback);
        if (structs == 0 || stride == 0) return fallback;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = structs + (long) i * stride;
            long typePtr = boot_DirectMemory.directGetLong(entryAddr + offType);
            if (typePtr == 0) break;
            long fieldPtr = boot_DirectMemory.directGetLong(entryAddr + offField);
            if (fieldPtr != 0 && readCString(typePtr).equals(owner) && readCString(fieldPtr).equals(field))
            {
                return boot_DirectMemory.directGetLong(entryAddr + offOff);
            }
        }
        return fallback;
    }

    private static final long findStaticAddr(long structs, long stride, long offType, long offField, long offAddr,
                                       String owner, String field)
                                       {
        DiskJvmTables dt = initDiskTables;
        if (dt != null) return dt.findStaticAddr(owner, field);
        if (structs == 0 || stride == 0) return 0;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = structs + (long) i * stride;
            long typePtr = boot_DirectMemory.directGetLong(entryAddr + offType);
            if (typePtr == 0) break;
            long fieldPtr = boot_DirectMemory.directGetLong(entryAddr + offField);
            if (fieldPtr != 0 && readCString(typePtr).equals(owner) && readCString(fieldPtr).equals(field))
            {
                return boot_DirectMemory.directGetLong(entryAddr + offAddr);
            }
        }
        return 0;
    }

    private static final long findTypeSize(long types, long stride, long offName, long offSize, String name, long fallback)
    {
        DiskJvmTables dt = initDiskTables;
        if (dt != null) return dt.findTypeSize(name, fallback);
        if (types == 0 || stride == 0) return fallback;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = types + (long) i * stride;
            long namePtr = boot_DirectMemory.directGetLong(entryAddr + offName);
            if (namePtr == 0) break;
            if (readCString(namePtr).equals(name))
            {
                return boot_DirectMemory.directGetLong(entryAddr + offSize);
            }
        }
        return fallback;
    }

    private static final int findIntConstant(long ints, long stride, long offName, long offVal, String name, int fallback)
    {
        DiskJvmTables dt = initDiskTables;
        if (dt != null) return dt.findIntConstant(name, fallback);
        if (ints == 0 || stride == 0) return fallback;
        for (int i = 0; i < 10000; i++)
        {
            long entryAddr = ints + (long) i * stride;
            long namePtr = boot_DirectMemory.directGetLong(entryAddr + offName);
            if (namePtr == 0) break;
            if (readCString(namePtr).equals(name))
            {
                return boot_DirectMemory.directGetInt(entryAddr + offVal);
            }
        }
        return fallback;
    }

    private static final long readPeImageSize(long peBase)
    {
        if (peBase <= 0x10000L) return 0L;
        int lfanew = boot_DirectMemory.directGetInt(peBase + 0x3CL);
        if (lfanew <= 0 || lfanew >= 0x1000) return 0L;
        long size = boot_DirectMemory.directGetInt(peBase + lfanew + 24L + 56L) & 0xFFFFFFFFL;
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
            long ik = boot_DirectMemory.directGetObjLong(holder, (long) klass_offset);
            if (!isPlausibleMetadataPtr(ik)) return 0L;
            long methodsArr = boot_DirectMemory.directGetLong(ik + InstanceKlass_methods_offset);
            if (!isPlausibleMetadataPtr(methodsArr)) return 0L;
            int len = boot_DirectMemory.directGetInt(methodsArr);
            if (len <= 0 || len > 65535) return 0L;
            long m = boot_DirectMemory.directGetLong(methodsArr + 8L);
            if (!isPlausibleMetadataPtr(m)) return 0L;
            long vt = boot_DirectMemory.directGetLong(m);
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
        return (boot_DirectMemory.directGetByte(ik + InstanceKlass_init_state_offset) & 0xFF) >= InstanceKlass_linked_state;
    }

    static final boolean isValidMethodPtr(long method)
    {
        if (!isPlausibleMetadataPtr(method)) return false;
        long vt = boot_DirectMemory.directGetLong(method);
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
        long cm = boot_DirectMemory.directGetLong(method + Method_constMethod_offset);
        return isPlausibleMetadataPtr(cm);
    }

    static final boolean isValidLiveNMethod(long nmethod, long expectedMethod)
    {
        if (!isPlausibleMetadataPtr(nmethod)) return false;
        if (!hasKnownCodeCacheRanges() || !isInsideCodeCache(nmethod)) return false;
        long vt = boot_DirectMemory.directGetLong(nmethod);
        if (!isInsideJvmImage(vt)) return false;
        if (expectedMethod != 0L && CompiledMethod_method_offset > 0L)
        {
            if (boot_DirectMemory.directGetLong(nmethod + CompiledMethod_method_offset) != expectedMethod)
            {
                return false;
            }
        }
        if (nmethod_state_offset > 0L)
        {
            if ((boot_DirectMemory.directGetByte(nmethod + nmethod_state_offset) & 0xFF) != (nmethod_in_use_state & 0xFF))
            {
                return false;
            }
        }
        return true;
    }

    // --- HotSpot InstanceKlass / Method / ConstMethod / Symbol helpers (AliceAPI MethodInjector names) ---
    static final long getKlass(Class<?> clazz)
    {
        return boot_DirectMemory.directGetObjLong(clazz, (long) klass_offset);
    }

    static final boolean isPlausibleMetadataPtr(long ptr) {
        return ptr > 0x10000L && ptr < 0x0000800000000000L && (ptr & 7L) == 0L;
    }

    /**
     * Checks via Win32 {@code VirtualQuery} that the entire native address range
     * {@code [addr, addr + len)} is committed ({@code MEM_COMMIT}) and readable
     * (no {@code PAGE_GUARD} or {@code PAGE_NOACCESS}), so dereferencing it cannot SIGSEGV.
     */
    static final boolean isReadableCommittedAddress(long addr, int len) {
        if (len <= 0 || addr <= 0x10000L || addr >= 0x0000800000000000L) {
            return false;
        }
        long fn = VIRTUAL_QUERY_FN;
        if (fn == 0L) {
            return true;
        }
        Long mbiObj = VQ_MBI_BUF.get();
        long mbi;
        if (mbiObj != null) {
            mbi = mbiObj.longValue();
        } else {
            mbi = boot_DirectMemory.directAllocateMemory(48L);
            if (mbi == 0L) {
                return false;
            }
            VQ_MBI_BUF.set(Long.valueOf(mbi));
        }
        long cur = addr;
        long remaining = len;
        for (int hops = 0; hops < 4 && remaining > 0L; hops++) {
            long ret = invokeNative(fn, cur, mbi, 48L, 0L);
            if (ret < 48L) {
                return false;
            }
            long base = boot_DirectMemory.directGetLong(mbi);
            long regionSize = boot_DirectMemory.directGetLong(mbi + 0x18L);
            int state = boot_DirectMemory.directGetInt(mbi + 0x20L);
            int prot = boot_DirectMemory.directGetInt(mbi + 0x24L);
            if (state != 0x1000 || (prot & 0x100) != 0 || (prot & 0xEE) == 0) {
                return false;
            }
            if (cur < base || regionSize <= 0L) {
                return false;
            }
            long avail = regionSize - (cur - base);
            if (avail <= 0L) {
                return false;
            }
            if (avail >= remaining) {
                return true;
            }
            cur += avail;
            remaining -= avail;
        }
        return remaining <= 0L;
    }

    /**
     * Verifies whether a decoded 64-bit address points to a live, committed Java heap object
     * whose header {@code Klass*} and {@code Klass::_java_mirror} are valid and readable.
     * Used before invoking {@code Object.getClass()} on values returned by raw {@code Unsafe.getObject}
     * reads of non-reference slots or {@code null}-base native addresses so non-oop reads never SIGSEGV
     * while every genuine Java heap object still undergoes full protection filtering.
     */
    static final boolean isCommittedJavaOop(long oopAddr) {
        if (oopAddr == 0L || (oopAddr & 7L) != 0L) {
            return false;
        }
        if (JAVA_HEAP_START != 0L && JAVA_HEAP_END > JAVA_HEAP_START) {
            if (oopAddr < JAVA_HEAP_START || oopAddr >= JAVA_HEAP_END) {
                return false;
            }
        } else if (oopAddr <= 0x10000L || oopAddr >= 0x0000800000000000L) {
            return false;
        }
        if (!isReadableCommittedAddress(oopAddr, 16)) {
            return false;
        }
        if (!KLASS_HEADER_VALIDATED) {
            return true;
        }
        long klassPtr;
        if (USE_COMPRESSED_KLASS) {
            int nk = boot_DirectMemory.directGetInt(oopAddr + oopDesc_compressed_klass_offset);
            if (nk == 0) {
                return false;
            }
            klassPtr = CompressedKlass_base + (Integer.toUnsignedLong(nk) << CompressedKlass_shift);
        } else {
            klassPtr = boot_DirectMemory.directGetLong(oopAddr + 8L);
        }
        if (!isPlausibleMetadataPtr(klassPtr)) {
            return false;
        }
        int klassCheckLen = (int) Math.max(Klass_java_mirror_offset + 16L, 128L);
        if (!isReadableCommittedAddress(klassPtr, klassCheckLen)) {
            return false;
        }
        if (KLASS_VTABLE_IN_JVM) {
            long vt = boot_DirectMemory.directGetLong(klassPtr);
            if (!isInsideJvmImage(vt)) {
                return false;
            }
        }
        if (Klass_java_mirror_offset > 0L) {
            long mirrorHandle = boot_DirectMemory.directGetLong(klassPtr + Klass_java_mirror_offset);
            if (!isPlausibleMetadataPtr(mirrorHandle) || !isReadableCommittedAddress(mirrorHandle, 8)) {
                return false;
            }
            long mirrorOop = boot_DirectMemory.directGetLong(mirrorHandle);
            if (mirrorOop == 0L || (mirrorOop & 7L) != 0L) {
                return false;
            }
            if (JAVA_HEAP_START != 0L && JAVA_HEAP_END > JAVA_HEAP_START
                    && (mirrorOop < JAVA_HEAP_START || mirrorOop >= JAVA_HEAP_END)) {
                return false;
            }
        }
        return true;
    }

    private static final boolean isPlausibleSymbolPtr(long ptr) {
        return ptr > 0x10000L && ptr < 0x0000800000000000L && (ptr & 1L) == 0L;
    }

    static final String readSymbol(long symbolPtr) {
        if (!isPlausibleSymbolPtr(symbolPtr)) {
            return "";
        }
        int len = boot_DirectMemory.directGetShort(symbolPtr + Symbol_length_offset) & 0xFFFF;
        if (len <= 0 || len > 4096) {
            return "";
        }
        byte[] bytes = new byte[len];
        for (int i = 0; i < len; i++) {
            bytes[i] = boot_DirectMemory.directGetByte(symbolPtr + Symbol_body_offset + i);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static final Class<?>[] getLoadedClassesDirect() {
        if (ClassLoaderDataGraph_head_addr == 0L) {
            return null;
        }
        try {
            java.util.ArrayList<Class<?>> list = new java.util.ArrayList<Class<?>>(8192);
            long cld = boot_DirectMemory.directGetLong(ClassLoaderDataGraph_head_addr);
            int cldGuard = 0;
            while (isPlausibleMetadataPtr(cld) && cldGuard++ < 65536) {
                boolean unloading = ClassLoaderData_unloading_offset >= 0L
                        && boot_DirectMemory.directGetByte(cld + ClassLoaderData_unloading_offset) != 0;
                if (!unloading) {
                    long klass = boot_DirectMemory.directGetLong(cld + ClassLoaderData_klasses_offset);
                    int kGuard = 0;
                    while (isPlausibleMetadataPtr(klass) && kGuard++ < 262144) {
                        int lh = boot_DirectMemory.directGetInt(klass + Klass_layout_helper_offset);
                        boolean ok = true;
                        if (lh > 0 && InstanceKlass_init_state_offset > 0L) {
                            int st = boot_DirectMemory.directGetByte(klass + InstanceKlass_init_state_offset) & 0xFF;
                            if (st < InstanceKlass_loaded_state) {
                                ok = false;
                            }
                        }
                        if (ok) {
                            long mirrorHandle = boot_DirectMemory.directGetLong(klass + Klass_java_mirror_offset);
                            if (isPlausibleMetadataPtr(mirrorHandle) && boot_DirectMemory.directGetLong(mirrorHandle) != 0L) {
                                Object mirror = boot_DirectMemory.directGetUncompressedObject(mirrorHandle);
                                if (mirror instanceof Class<?>) {
                                    list.add((Class<?>) mirror);
                                }
                            }
                        }
                        klass = boot_DirectMemory.directGetLong(klass + Klass_next_link_offset);
                    }
                }
                cld = boot_DirectMemory.directGetLong(cld + ClassLoaderData_next_offset);
            }
            return list.isEmpty() ? null : list.toArray(new Class<?>[0]);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:562", ignored); 
            return null;
        }
    }

    /**
     * Walks HotSpot's {@code ClassLoaderDataGraph} and collects ONLY classes not yet present in
     * {@code alreadySeen}, avoiding a 20,000+ element snapshot array allocation on steady-state sweeps.
     * Returns {@code null} only if direct CLDG walking is unavailable or fails.
     */
    static final java.util.List<Class<?>> collectNewLoadedClassesDirect(java.util.Set<Class<?>> alreadySeen) {
        if (ClassLoaderDataGraph_head_addr == 0L || alreadySeen == null) {
            return null;
        }
        try {
            java.util.ArrayList<Class<?>> newlyLoaded = null;
            long cld = boot_DirectMemory.directGetLong(ClassLoaderDataGraph_head_addr);
            int cldGuard = 0;
            while (isPlausibleMetadataPtr(cld) && cldGuard++ < 65536) {
                boolean unloading = ClassLoaderData_unloading_offset >= 0L
                        && boot_DirectMemory.directGetByte(cld + ClassLoaderData_unloading_offset) != 0;
                if (!unloading) {
                    long klass = boot_DirectMemory.directGetLong(cld + ClassLoaderData_klasses_offset);
                    int kGuard = 0;
                    while (isPlausibleMetadataPtr(klass) && kGuard++ < 262144) {
                        int lh = boot_DirectMemory.directGetInt(klass + Klass_layout_helper_offset);
                        boolean ok = true;
                        if (lh > 0 && InstanceKlass_init_state_offset > 0L) {
                            int st = boot_DirectMemory.directGetByte(klass + InstanceKlass_init_state_offset) & 0xFF;
                            if (st < InstanceKlass_loaded_state) {
                                ok = false;
                            }
                        }
                        if (ok) {
                            long mirrorHandle = boot_DirectMemory.directGetLong(klass + Klass_java_mirror_offset);
                            if (isPlausibleMetadataPtr(mirrorHandle) && boot_DirectMemory.directGetLong(mirrorHandle) != 0L) {
                                Object mirror = boot_DirectMemory.directGetUncompressedObject(mirrorHandle);
                                if (mirror instanceof Class<?>) {
                                    Class<?> cls = (Class<?>) mirror;
                                    if (!alreadySeen.contains(cls)) {
                                        if (newlyLoaded == null) {
                                            newlyLoaded = new java.util.ArrayList<Class<?>>(16);
                                        }
                                        newlyLoaded.add(cls);
                                    }
                                }
                            }
                        }
                        klass = boot_DirectMemory.directGetLong(klass + Klass_next_link_offset);
                    }
                }
                cld = boot_DirectMemory.directGetLong(cld + ClassLoaderData_next_offset);
            }
            return newlyLoaded == null ? java.util.Collections.emptyList() : newlyLoaded;
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:collectNewLoadedClassesDirect", ignored);
            return null;
        }
    }

    /** Resolves an InstanceKlass* directly by Symbol name via ClassLoaderDataGraph without touching mirrors or Class.forName. */
    static final long findKlassByNameDirect(String internalName) {
        if (internalName == null || internalName.isEmpty() || ClassLoaderDataGraph_head_addr == 0L || Klass_name_offset <= 0L) {
            return 0L;
        }
        try {
            long cld = boot_DirectMemory.directGetLong(ClassLoaderDataGraph_head_addr);
            int cldGuard = 0;
            while (isPlausibleMetadataPtr(cld) && cldGuard++ < 65536) {
                boolean unloading = ClassLoaderData_unloading_offset >= 0L
                        && boot_DirectMemory.directGetByte(cld + ClassLoaderData_unloading_offset) != 0;
                if (!unloading) {
                    long klass = boot_DirectMemory.directGetLong(cld + ClassLoaderData_klasses_offset);
                    int kGuard = 0;
                    while (isPlausibleMetadataPtr(klass) && kGuard++ < 262144) {
                        long sym = boot_DirectMemory.directGetLong(klass + Klass_name_offset);
                        if (isPlausibleSymbolPtr(sym) && internalName.equals(readSymbol(sym))) {
                            return klass;
                        }
                        klass = boot_DirectMemory.directGetLong(klass + Klass_next_link_offset);
                    }
                }
                cld = boot_DirectMemory.directGetLong(cld + ClassLoaderData_next_offset);
            }
        } catch (Throwable ignored) {
            boot_TranscenLog.swallowed("boot_AliceHotSpot.java:findKlassByNameDirect", ignored);
        }
        return 0L;
    }

    static final long findMethod(Class<?> holder, String name, String desc) {
        if (holder == null || holder.isPrimitive() || holder.isArray()) {
            return 0L;
        }
        return findMethodByKlass(getKlass(holder), name, desc);
    }

    static final long findMethodByKlass(long instanceKlass, String name, String desc) {
        if (!isPlausibleMetadataPtr(instanceKlass)) {
            return 0L;
        }
        long methodsArr = boot_DirectMemory.directGetLong(instanceKlass + InstanceKlass_methods_offset);
        if (!isPlausibleMetadataPtr(methodsArr)) {
            return 0L;
        }
        int len = boot_DirectMemory.directGetInt(methodsArr); // Array<Method*>::_length at +0
        if (len <= 0 || len > 65535) {
            return 0L;
        }
        for (int i = 0; i < len; i++) {
            long methodPtr = boot_DirectMemory.directGetLong(methodsArr + 8L + (long) i * 8L);
            if (!isValidMethodPtr(methodPtr)) {
                continue;
            }
            long constMethod = boot_DirectMemory.directGetLong(methodPtr + Method_constMethod_offset);
            if (!isPlausibleMetadataPtr(constMethod)) {
                continue;
            }
            long constantPool = boot_DirectMemory.directGetLong(constMethod + ConstMethod_constants_offset);
            if (!isPlausibleMetadataPtr(constantPool)) {
                continue;
            }
            int nameIdx = boot_DirectMemory.directGetShort(constMethod + ConstMethod_name_index_offset) & 0xFFFF;
            int sigIdx = boot_DirectMemory.directGetShort(constMethod + ConstMethod_signature_index_offset) & 0xFFFF;
            if (nameIdx == 0 || sigIdx == 0) {
                continue;
            }
            long nameSym = boot_DirectMemory.directGetLong(constantPool + ConstantPool_SIZE + (long) nameIdx * 8L);
            long sigSym = boot_DirectMemory.directGetLong(constantPool + ConstantPool_SIZE + (long) sigIdx * 8L);
            if (readSymbol(nameSym).equals(name) && readSymbol(sigSym).equals(desc)) {
                return methodPtr;
            }
        }
        return 0L;
    }

    private static final long getCompiledEntry(long method)
    {
        return method != 0 ? boot_DirectMemory.directGetLong(method + Method_from_compiled_entry_offset) : 0;
    }

    private static final void setCompiledEntry(long method, long neo)
    {
        if (method != 0) boot_DirectMemory.directPutLong(method + Method_from_compiled_entry_offset, neo);
    }

    private static final long getInterpretedEntry(long method)
    {
        return method != 0 ? boot_DirectMemory.directGetLong(method + Method_from_interpreted_entry_offset) : 0;
    }

    private static final void setInterpretedEntry(long method, long neo)
    {
        if (method != 0) boot_DirectMemory.directPutLong(method + Method_from_interpreted_entry_offset, neo);
    }

    static final long getBytecodeAddress(long constMethod)
    {
        return constMethod + ConstMethod_SIZE;
    }

    static final int getCodeSize(long constMethod)
    {
        return boot_DirectMemory.directGetShort(constMethod + ConstMethod_code_size_offset) & 0xFFFF;
    }

    static final long[] listMethods(Class<?> holder) {
        if (holder == null || holder.isPrimitive() || holder.isArray()) {
            return new long[0];
        }
        long instanceKlass = getKlass(holder);
        if (!isPlausibleMetadataPtr(instanceKlass)) {
            return new long[0];
        }
        long methodsArr = boot_DirectMemory.directGetLong(instanceKlass + InstanceKlass_methods_offset);
        if (!isPlausibleMetadataPtr(methodsArr)) {
            return new long[0];
        }
        int len = boot_DirectMemory.directGetInt(methodsArr);
        if (len <= 0 || len > 65535) {
            return new long[0];
        }
        long[] out = new long[len];
        for (int i = 0; i < len; i++) {
            long m = boot_DirectMemory.directGetLong(methodsArr + 8L + (long) i * 8L);
            out[i] = isValidMethodPtr(m) ? m : 0L;
        }
        return out;
    }

    static final String getMethodName(long method) {
        if (!isPlausibleMetadataPtr(method)) {
            return "";
        }
        long constMethod = boot_DirectMemory.directGetLong(method + Method_constMethod_offset);
        if (!isPlausibleMetadataPtr(constMethod)) {
            return "";
        }
        long constantPool = boot_DirectMemory.directGetLong(constMethod + ConstMethod_constants_offset);
        if (!isPlausibleMetadataPtr(constantPool)) {
            return "";
        }
        int nameIdx = boot_DirectMemory.directGetShort(constMethod + ConstMethod_name_index_offset) & 0xFFFF;
        if (nameIdx == 0) {
            return "";
        }
        long nameSym = boot_DirectMemory.directGetLong(constantPool + ConstantPool_SIZE + (long) nameIdx * 8L);
        return readSymbol(nameSym);
    }

    static final String getMethodDesc(long method) {
        if (!isPlausibleMetadataPtr(method)) {
            return "";
        }
        long constMethod = boot_DirectMemory.directGetLong(method + Method_constMethod_offset);
        if (!isPlausibleMetadataPtr(constMethod)) {
            return "";
        }
        long constantPool = boot_DirectMemory.directGetLong(constMethod + ConstMethod_constants_offset);
        if (!isPlausibleMetadataPtr(constantPool)) {
            return "";
        }
        int sigIdx = boot_DirectMemory.directGetShort(constMethod + ConstMethod_signature_index_offset) & 0xFFFF;
        if (sigIdx == 0) {
            return "";
        }
        long sigSym = boot_DirectMemory.directGetLong(constantPool + ConstantPool_SIZE + (long) sigIdx * 8L);
        return readSymbol(sigSym);
    }

    static final int getMethodAccessFlags(long method) {
        return isPlausibleMetadataPtr(method) ? boot_DirectMemory.directGetInt(method + Method_access_flags_offset) : 0;
    }

    private static final void setMethodAccessFlags(long method, int accessFlags)
    {
        if (method != 0)
        {
            boot_DirectMemory.directPutInt(method + Method_access_flags_offset, accessFlags);
            boot_DirectMemory.directStoreFence();
        }
    }

    static final void restoreMethodAccessFlagsNoJit(long method, int origAccessFlags)
    {
        if (method != 0)
        {
            if (Method_flags_offset > 0)
            {
                short flags = boot_DirectMemory.directGetShort(method + Method_flags_offset);
                boot_DirectMemory.directPutShort(method + Method_flags_offset, (short) ((flags & ~Method_force_inline) | Method_dont_inline));
            }
            boot_DirectMemory.directPutInt(method + Method_access_flags_offset, origAccessFlags | JVM_ACC_NO_JIT_MASK);
            boot_DirectMemory.directStoreFence();
        }
    }

    static final void restoreMethodCompilable(long method, int origAccessFlags) {
        if (method == 0L) {
            return;
        }
        if (Method_flags_offset > 0) {
            byte flags = boot_DirectMemory.directGetByte(method + Method_flags_offset);
            boot_DirectMemory.directPutByte(method + Method_flags_offset, (byte) (flags & ~Method_dont_inline));
        }
        int cleared = origAccessFlags & ~(JVM_ACC_NOT_C1_COMPILABLE | JVM_ACC_NOT_C2_COMPILABLE | JVM_ACC_NOT_C2_OSR_COMPILABLE);
        boot_DirectMemory.directPutInt(method + Method_access_flags_offset, cleared);
        boot_DirectMemory.directFullFence();
    }

    /**
     * Marks a HotSpot {@code Method*} with {@code Method::_dont_inline} (and clears {@code _force_inline})
     * without disabling JIT compilation of the method itself. Prevents C2 from inlining complex guard
     * hooks into foreign {@code try/catch (Throwable)} blocks (avoiding JDK 17 C2 {@code use_exception_state}
     * crash while keeping the guard itself Tier-4 compiled and 100% active).
     */
    static final void markMethodDontInline(long method) {
        if (method == 0L || Method_flags_offset <= 0 || Method_dont_inline == 0) {
            return;
        }
        byte flags = boot_DirectMemory.directGetByte(method + Method_flags_offset);
        byte updated = (byte) ((flags & ~Method_force_inline) | Method_dont_inline);
        if (updated != flags) {
            boot_DirectMemory.directPutByte(method + Method_flags_offset, updated);
            boot_DirectMemory.directStoreFence();
        }
    }

    static final boolean markMethodDontInline(Class<?> owner, String name, String desc) {
        if (owner == null || name == null || Method_flags_offset <= 0 || Method_dont_inline == 0) {
            return false;
        }
        try {
            long ik = getKlass(owner);
            if (!isPlausibleMetadataPtr(ik) || InstanceKlass_methods_offset <= 0) {
                return false;
            }
            long methodsArr = boot_DirectMemory.directGetLong(ik + InstanceKlass_methods_offset);
            if (!isPlausibleMetadataPtr(methodsArr)) {
                return false;
            }
            int len = boot_DirectMemory.directGetInt(methodsArr);
            if (len <= 0 || len > 65535) {
                return false;
            }
            boolean marked = false;
            for (int i = 0; i < len; i++) {
                long m = boot_DirectMemory.directGetLong(methodsArr + 8L + (long) i * 8L);
                if (!isPlausibleMetadataPtr(m)) {
                    continue;
                }
                if (name.equals(getMethodName(m)) && (desc == null || desc.equals(getMethodDesc(m)))) {
                    markMethodDontInline(m);
                    marked = true;
                }
            }
            return marked;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final long getUnverifiedEntryPoint(long method)
    {
        if (!isValidMethodPtr(method)) return 0L;
        long nmethod = boot_DirectMemory.directGetLong(method + Method_code_offset);
        if (!isValidLiveNMethod(nmethod, method)) return 0L;
        return boot_DirectMemory.directGetLong(nmethod + nmethod_entry_point_offset);
    }

    private static final long getVerifiedEntryPoint(long method)
    {
        if (!isValidMethodPtr(method)) return 0L;
        long nmethod = boot_DirectMemory.directGetLong(method + Method_code_offset);
        if (!isValidLiveNMethod(nmethod, method)) return 0L;
        return boot_DirectMemory.directGetLong(nmethod + nmethod_verified_entry_point_offset);
    }

    static final byte[] readBytes(long address, int len)
    {
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++)
        {
            out[i] = boot_DirectMemory.directGetByte(address + i);
        }
        return out;
    }

    static final void putBytes(long address, byte[] data)
    {
        if (address == 0 || data == null || data.length == 0) return;
        int len = data.length;
        if (len == 1)
        {
            boot_DirectMemory.directPutByte(address, data[0]);
            boot_DirectMemory.directStoreFence();
            return;
        }
        if (len == 2)
        {
            short v = (short) ((data[0] & 0xFF) | ((data[1] & 0xFF) << 8));
            boot_DirectMemory.directPutShort(address, v);
            boot_DirectMemory.directStoreFence();
            return;
        }
        if (len <= 4)
        {
            int cur = boot_DirectMemory.directGetInt(address);
            int mask = (len == 4) ? -1 : ((1 << (len * 8)) - 1);
            int val = 0;
            for (int i = 0; i < len; i++)
            {
                val |= (data[i] & 0xFF) << (i * 8);
            }
            boot_DirectMemory.directPutInt(address, (cur & ~mask) | val);
            boot_DirectMemory.directStoreFence();
            return;
        }
        if (len <= 8)
        {
            long cur = boot_DirectMemory.directGetLong(address);
            long mask = (len == 8) ? -1L : ((1L << (len * 8)) - 1L);
            long val = 0L;
            for (int i = 0; i < len; i++)
            {
                val |= (data[i] & 0xFFL) << (i * 8);
            }
            boot_DirectMemory.directPutLong(address, (cur & ~mask) | val);
            boot_DirectMemory.directStoreFence();
            return;
        }
        writeBytes(address, data);
        boot_DirectMemory.directStoreFence();
    }

    private static final long getVtableStart(long ik)
    {
        if (ik == 0L || InstanceKlass_SIZE <= 0L) return 0L;
        return ik + ((InstanceKlass_SIZE + 7L) & ~7L);
    }

    static final int getVtableLength(long ik)
    {
        if (ik == 0L || Klass_vtable_len_offset <= 0L) return 0;
        int len = boot_DirectMemory.directGetInt(ik + Klass_vtable_len_offset);
        return (len > 0 && len < 65536) ? len : 0;
    }

    private static final int getItableLength(long ik)
    {
        if (ik == 0L || InstanceKlass_itable_len_offset <= 0L) return 0;
        int len = boot_DirectMemory.directGetInt(ik + InstanceKlass_itable_len_offset);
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
        return slotAddr != 0L ? boot_DirectMemory.directGetLong(slotAddr) : 0L;
    }

    static final void setMethodAtSlot(long slotAddr, long methodPtr)
    {
        if (slotAddr != 0L && methodPtr != 0L)
        {
            boot_DirectMemory.directPutLong(slotAddr, methodPtr);
            boot_DirectMemory.directStoreFence();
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
            long iface = boot_DirectMemory.directGetLong(offsetCursor);
            if (iface == 0L)
            {
                offsetCursor += 16L;
                break;
            }
            int byteOff = boot_DirectMemory.directGetInt(offsetCursor + 8L);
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
            if (boot_DirectMemory.directGetLong(a) == targetMethod) count++;
        }
        if (count == 0) return new long[0];
        long[] slots = new long[count];
        int idx = 0;
        for (long a = scanStart; a + 8L <= itableEnd && idx < count; a += 8L)
        {
            if (boot_DirectMemory.directGetLong(a) == targetMethod)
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
        return (method != 0 && Method_SIZE > 0) ? boot_DirectMemory.directGetLong(method + Method_SIZE) : 0L;
    }

    /**
     * Overwrites HotSpot's native function pointer slot ({@code Method + sizeof(Method)}),
     * preserving mcst12345's {@code MethodInjector.setNativePointer} naming.
     */
    static final void setNativePointer(long method, long value)
    {
        if (method != 0 && Method_SIZE > 0 && value != 0)
        {
            boot_DirectMemory.directPutLong(method + Method_SIZE, value);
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
                            boot_DirectMemory.directPutByte(page + i, (byte) 0xCC);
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
                        boot_DirectMemory.directFullFence();
                        protectMemory(page, 4096L, PAGE_EXECUTE_READ);
                        registerNativeProtectedRange(page, 4096L, PAGE_EXECUTE_READ);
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
    private static final int TRAMPOLINE_PAGE_BYTES = 4096;
    private static long currentTrampolineSlabBase;
    private static int currentTrampolinePageOff;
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
        long adapter = boot_DirectMemory.directGetLong(constMethod + ConstMethod_adapter_offset);
        if (!isPlausibleMetadataPtr(adapter)) return 0L;
        long entry = boot_DirectMemory.directGetLong(adapter + AdapterHandlerEntry_c2i_entry_offset);
        return entry > 0x10000L ? entry : 0L;
    }

    static final long getAdapterI2cEntry(long constMethod)
    {
        if (constMethod <= 0x10000L || ConstMethod_adapter_offset < 0L || AdapterHandlerEntry_i2c_entry_offset < 0L)
        {
            return 0L;
        }
        long adapter = boot_DirectMemory.directGetLong(constMethod + ConstMethod_adapter_offset);
        if (!isPlausibleMetadataPtr(adapter)) return 0L;
        long entry = boot_DirectMemory.directGetLong(adapter + AdapterHandlerEntry_i2c_entry_offset);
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
                    long heapsPtr = boot_DirectMemory.directGetLong(CodeCache_heaps_addr);
                    if (isPlausibleMetadataPtr(heapsPtr))
                    {
                        long lenOff = GrowableArray_len_offset >= 0L ? GrowableArray_len_offset : 0L;
                        long dataOff = GrowableArray_data_offset >= 0L ? GrowableArray_data_offset : 8L;
                        int len = boot_DirectMemory.directGetInt(heapsPtr + lenOff);
                        long dataPtr = boot_DirectMemory.directGetLong(heapsPtr + dataOff);
                        if (len > 0 && len <= 16 && isPlausibleMetadataPtr(dataPtr))
                        {
                            long[] tmp = new long[len];
                            int count = 0;
                            for (int i = 0; i < len; i++)
                            {
                                long heap = boot_DirectMemory.directGetLong(dataPtr + (long) i * 8L);
                                if (!isPlausibleMetadataPtr(heap)) continue;
                                long mem = heap + CodeHeap_memory_offset;
                                long low = boot_DirectMemory.directGetLong(mem + VirtualSpace_low_offset);
                                long high = boot_DirectMemory.directGetLong(mem + VirtualSpace_high_offset);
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
            long low = boot_DirectMemory.directGetLong(mem + VirtualSpace_low_offset);
            long high = boot_DirectMemory.directGetLong(mem + VirtualSpace_high_offset);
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
            try
            {
            if (normKind == 'I')
            {
                int val = (int) normBits;
                interpStub = allocateTrampolineBytes(32);
                if (interpStub == 0L) return null;
                compStub = interpStub + 16L;
                // Interpreter ABI: pop rcx; mov rsp, r13; mov rax, sign_ext(imm32); jmp rcx
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x48, (byte) 0xC7, (byte) 0xC0 });
                boot_DirectMemory.directPutInt(interpStub + 7L, val);
                writeBytes(interpStub + 11L, new byte[]{ (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: mov rax, sign_ext(imm32); ret
                writeBytes(compStub, new byte[]{ 0x48, (byte) 0xC7, (byte) 0xC0 });
                boot_DirectMemory.directPutInt(compStub + 3L, val);
                boot_DirectMemory.directPutByte(compStub + 7L, RET_OPCODE);
            } else if (normKind == 'J')
            {
                interpStub = allocateTrampolineBytes(32);
                if (interpStub == 0L) return null;
                compStub = interpStub + 16L;
                // Interpreter ABI: pop rcx; mov rsp, r13; movabs rax, imm64; jmp rcx (16 bytes exact)
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x48, (byte) 0xB8 });
                boot_DirectMemory.directPutLong(interpStub + 6L, normBits);
                writeBytes(interpStub + 14L, new byte[]{ (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: movabs rax, imm64; ret
                writeBytes(compStub, new byte[]{ 0x48, (byte) 0xB8 });
                boot_DirectMemory.directPutLong(compStub + 2L, normBits);
                boot_DirectMemory.directPutByte(compStub + 10L, RET_OPCODE);
            } else if (normKind == 'F')
            {
                int fbits = (int) normBits;
                interpStub = allocateTrampolineBytes(32);
                if (interpStub == 0L) return null;
                compStub = interpStub + 16L;
                // Interpreter ABI: pop rcx; mov rsp, r13; mov eax, imm32; movd xmm0, eax; jmp rcx (15 bytes)
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xB8 });
                boot_DirectMemory.directPutInt(interpStub + 5L, fbits);
                writeBytes(interpStub + 9L, new byte[]{ 0x66, 0x0F, 0x6E, (byte) 0xC0, (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: mov eax, imm32; movd xmm0, eax; ret (10 bytes)
                boot_DirectMemory.directPutByte(compStub, (byte) 0xB8);
                boot_DirectMemory.directPutInt(compStub + 1L, fbits);
                writeBytes(compStub + 5L, new byte[]{ 0x66, 0x0F, 0x6E, (byte) 0xC0, RET_OPCODE });
            } else if (normKind == 'D')
            {
                interpStub = allocateTrampolineBytes(48);
                if (interpStub == 0L) return null;
                compStub = interpStub + 32L;
                // Interpreter ABI: pop rcx; mov rsp, r13; movabs rax, imm64; movq xmm0, rax; jmp rcx (21 bytes)
                writeBytes(interpStub, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, 0x48, (byte) 0xB8 });
                boot_DirectMemory.directPutLong(interpStub + 6L, normBits);
                writeBytes(interpStub + 14L, new byte[]{ 0x66, 0x48, 0x0F, 0x6E, (byte) 0xC0, (byte) 0xFF, (byte) 0xE1 });
                // Compiled VEP ABI: movabs rax, imm64; movq xmm0, rax; ret (16 bytes)
                writeBytes(compStub, new byte[]{ 0x48, (byte) 0xB8 });
                boot_DirectMemory.directPutLong(compStub + 2L, normBits);
                writeBytes(compStub + 10L, new byte[]{ 0x66, 0x48, 0x0F, 0x6E, (byte) 0xC0, RET_OPCODE });
            } else
            {
                return null;
            }
            boot_DirectMemory.directFullFence();
            } finally
            {
                sealCurrentTrampolineSlab();
            }
            long[] triple = new long[]{ interpStub, interpStub, compStub };
            CONSTANT_RETURN_STUBS.put(key, triple);
            return triple;
        }
    }

    private static final void sealCurrentTrampolineSlab()
    {
        if (currentTrampolineSlabBase != 0L)
        {
            protectMemory(currentTrampolineSlabBase + currentTrampolinePageOff, TRAMPOLINE_PAGE_BYTES, PAGE_EXECUTE_READ);
        }
    }

    /**
     * Retires the active 4KB trampoline sub-page, seals it RX, and registers it with the native
     * memory-protection watchdog so live stubs are immediately guarded without risking a mid-write race.
     */
    static final void lockActiveTrampolinePage()
    {
        synchronized (TRAMPOLINE_SLAB_LOCK)
        {
            if (currentTrampolineSlabBase != 0L && currentTrampolineSlabUsed > 0)
            {
                long pageAddr = currentTrampolineSlabBase + currentTrampolinePageOff;
                protectMemory(pageAddr, TRAMPOLINE_PAGE_BYTES, PAGE_EXECUTE_READ);
                registerNativeProtectedRange(pageAddr, TRAMPOLINE_PAGE_BYTES, PAGE_EXECUTE_READ);
                currentTrampolinePageOff += TRAMPOLINE_PAGE_BYTES;
                currentTrampolineSlabUsed = 0;
                if (currentTrampolinePageOff >= TRAMPOLINE_SLAB_BYTES)
                {
                    currentTrampolineSlabBase = 0L;
                    currentTrampolinePageOff = 0;
                }
            }
        }
    }

    private static final long allocateTrampolineBytes(int byteCount)
    {
        if (byteCount <= 0 || byteCount > TRAMPOLINE_PAGE_BYTES) return 0L;
        if (currentTrampolineSlabBase != 0L && currentTrampolineSlabUsed + byteCount > TRAMPOLINE_PAGE_BYTES)
        {
            // Current 4KB sub-page is full: retire, seal RX, and register with native watchdog immediately.
            long fullPage = currentTrampolineSlabBase + currentTrampolinePageOff;
            protectMemory(fullPage, TRAMPOLINE_PAGE_BYTES, PAGE_EXECUTE_READ);
            registerNativeProtectedRange(fullPage, TRAMPOLINE_PAGE_BYTES, PAGE_EXECUTE_READ);
            currentTrampolinePageOff += TRAMPOLINE_PAGE_BYTES;
            currentTrampolineSlabUsed = 0;
            if (currentTrampolinePageOff >= TRAMPOLINE_SLAB_BYTES)
            {
                currentTrampolineSlabBase = 0L;
                currentTrampolinePageOff = 0;
            }
        }
        if (currentTrampolineSlabBase == 0L)
        {
            long base = boot_DirectMemory.allocateMemoryProt(TRAMPOLINE_SLAB_BYTES, PAGE_READWRITE);
            if (base == 0L) return 0L;
            for (int i = 0; i < TRAMPOLINE_SLAB_BYTES; i++)
            {
                boot_DirectMemory.directPutByte(base + i, (byte) 0xCC);
            }
            protectMemory(base, TRAMPOLINE_SLAB_BYTES, PAGE_EXECUTE_READ);
            recordOwnStubRange(base, TRAMPOLINE_SLAB_BYTES);
            currentTrampolineSlabBase = base;
            currentTrampolinePageOff = 0;
            currentTrampolineSlabUsed = 0;
        }
        // Temporarily unseal ONLY the active 4KB sub-page (keeping X for concurrent callers) under TRAMPOLINE_SLAB_LOCK.
        long activePage = currentTrampolineSlabBase + currentTrampolinePageOff;
        protectMemory(activePage, TRAMPOLINE_PAGE_BYTES, PAGE_EXECUTE_READWRITE);
        long addr = activePage + currentTrampolineSlabUsed;
        currentTrampolineSlabUsed += byteCount;
        return addr;
    }

    private static final void emitMethodRedirectStub(long addr, long superMethodPtr, int entryFieldOff)
    {
        // 48 BB <8B imm64>        : movabs rbx, superMethodPtr
        boot_DirectMemory.directPutByte(addr + 0L, (byte) 0x48);
        boot_DirectMemory.directPutByte(addr + 1L, (byte) 0xBB);
        boot_DirectMemory.directPutLong(addr + 2L, superMethodPtr);
        // FF A3 <4B disp32>       : jmp qword ptr [rbx + entryFieldOff]
        boot_DirectMemory.directPutByte(addr + 10L, (byte) 0xFF);
        boot_DirectMemory.directPutByte(addr + 11L, (byte) 0xA3);
        boot_DirectMemory.directPutInt(addr + 12L, entryFieldOff);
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
            try
            {
                emitMethodRedirectStub(i2iStub, superMethodPtr, (int) Method_i2i_entry_offset);
                emitMethodRedirectStub(interpStub, superMethodPtr, (int) Method_from_interpreted_entry_offset);
                emitMethodRedirectStub(compStub, superMethodPtr, (int) Method_from_compiled_entry_offset);
                boot_DirectMemory.directFullFence();
            } finally
            {
                sealCurrentTrampolineSlab();
            }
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
        int slotIdx = isStatic ? 0 : 1;
        return getOrCreatePassThroughStubAt(isStatic, retKind, slotIdx, totalSlots, slotIdx);
    }

    /**
     * Generates/caches an x64 3-entry pass-through trampoline that returns an arbitrary Java parameter
     * slot {@code paramSlot} (integer/ref register ordinal {@code intArgOrdinal} in 0..5 on HotSpot
     * Windows x64 ABI: rdx, r8, r9, rdi, rsi, rcx) unmodified.
     * {@code retKind}: 0=ref/int/boolean/byte/char/short, 1=float, 2=double, 3=long.
     */
    static final long[] getOrCreatePassThroughStubAt(
            boolean isStatic, int retKind, int paramSlot, int totalSlots, int intArgOrdinal)
    {
        if (!ENTRY_HOOK_SUPPORTED || totalSlots <= 0 || paramSlot < 0 || paramSlot >= totalSlots)
        {
            return null;
        }
        if (retKind != 1 && retKind != 2 && (intArgOrdinal < 0 || intArgOrdinal > 5))
        {
            return null;
        }
        if ((retKind == 1 || retKind == 2) && paramSlot != (isStatic ? 0 : 1))
        {
            return null;
        }
        int isWide = (retKind == 2 || retKind == 3) ? 1 : 0;
        int disp = 8 * (totalSlots - paramSlot - isWide);
        if (disp < 8 || disp > 4096) return null;
        long key = ((long) (isStatic ? 1 : 0) << 44)
                | ((long) (intArgOrdinal & 0xF) << 40)
                | ((long) (retKind & 0xF) << 32)
                | (disp & 0xFFFFFFFFL);
        synchronized (TRAMPOLINE_SLAB_LOCK)
        {
            long[] cached = PASSTHROUGH_STUBS.get(key);
            if (cached != null) return cached;
            long interpStub = allocateTrampolineBytes(32);
            if (interpStub == 0L) return null;
            long compStub = interpStub + 16L;
            try
            {
                if (retKind == 1)
                {
                    // F3 0F 10 84 24 <disp32> : movss xmm0, dword ptr [rsp + disp]
                    writeBytes(interpStub, new byte[]{ (byte) 0xF3, 0x0F, 0x10, (byte) 0x84, 0x24 });
                    boot_DirectMemory.directPutInt(interpStub + 5L, disp);
                    writeBytes(interpStub + 9L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });
                } else if (retKind == 2)
                {
                    // F2 0F 10 84 24 <disp32> : movsd xmm0, qword ptr [rsp + disp]
                    writeBytes(interpStub, new byte[]{ (byte) 0xF2, 0x0F, 0x10, (byte) 0x84, 0x24 });
                    boot_DirectMemory.directPutInt(interpStub + 5L, disp);
                    writeBytes(interpStub + 9L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });
                } else
                {
                    // 48 8B 84 24 <disp32> : mov rax, qword ptr [rsp + disp]
                    writeBytes(interpStub, new byte[]{ 0x48, (byte) 0x8B, (byte) 0x84, 0x24 });
                    boot_DirectMemory.directPutInt(interpStub + 4L, disp);
                    writeBytes(interpStub + 8L, new byte[]{ 0x59, 0x4C, (byte) 0x89, (byte) 0xEC, (byte) 0xFF, (byte) 0xE1 });
                }
                if (retKind == 1 || retKind == 2)
                {
                    // First FP arg is already in xmm0 under Windows x64 HotSpot ABI
                    boot_DirectMemory.directPutByte(compStub, RET_OPCODE);
                } else
                {
                    // HotSpot Windows x64 Java calling convention: j_rarg0..5 = rdx, r8, r9, rdi, rsi, rcx
                    byte[] movRet;
                    switch (intArgOrdinal)
                    {
                        case 0: movRet = new byte[]{ 0x48, (byte) 0x89, (byte) 0xD0, RET_OPCODE }; break; // mov rax, rdx; ret
                        case 1: movRet = new byte[]{ 0x4C, (byte) 0x89, (byte) 0xC0, RET_OPCODE }; break; // mov rax, r8; ret
                        case 2: movRet = new byte[]{ 0x4C, (byte) 0x89, (byte) 0xC8, RET_OPCODE }; break; // mov rax, r9; ret
                        case 3: movRet = new byte[]{ 0x48, (byte) 0x89, (byte) 0xF8, RET_OPCODE }; break; // mov rax, rdi; ret
                        case 4: movRet = new byte[]{ 0x48, (byte) 0x89, (byte) 0xF0, RET_OPCODE }; break; // mov rax, rsi; ret
                        case 5: movRet = new byte[]{ 0x48, (byte) 0x89, (byte) 0xC8, RET_OPCODE }; break; // mov rax, rcx; ret
                        default: return null;
                    }
                    writeBytes(compStub, movRet);
                }
                boot_DirectMemory.directFullFence();
            } finally
            {
                sealCurrentTrampolineSlab();
            }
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
                        boot_DirectMemory.directFullFence();
                        protectMemory(page, 4096L, PAGE_EXECUTE_READ);
                        registerNativeProtectedRange(page, 4096L, PAGE_EXECUTE_READ);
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

    private static final java.util.Set<Class<?>> UNRESOLVABLE_FIELD_CLASSES =
            java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<Class<?>, Boolean>()));
    private static final Field[] EMPTY_FIELDS = new Field[0];

    /**
     * Reads declared fields directly from HotSpot via MethodHandle to Class.getDeclaredFields0(false),
     * bypassing Class.reflectionData poisoning (such as antiRefGetMF) with zero reflective invoke overhead.
     */
    static final Field[] getDeclaredFieldsBypass(Class<?> clazz)
    {
        if (clazz == null) return EMPTY_FIELDS;
        if (UNRESOLVABLE_FIELD_CLASSES.contains(clazz)) return EMPTY_FIELDS;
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
            } catch (LinkageError le)
            {
                UNRESOLVABLE_FIELD_CLASSES.add(clazz);
                return EMPTY_FIELDS;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1370", ignored); 
            }
        }
        try
        {
            return clazz.getDeclaredFields();
        } catch (LinkageError le)
        {
            UNRESOLVABLE_FIELD_CLASSES.add(clazz);
            return EMPTY_FIELDS;
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:1377", ignored); 
            return EMPTY_FIELDS;
        }
    }

    static final void antiOptimization(long method)
    {
        if (method == 0) return;
        if (Method_flags_offset > 0)
        {
            byte flags = boot_DirectMemory.directGetByte(method + Method_flags_offset);
            boot_DirectMemory.directPutByte(method + Method_flags_offset, (byte) ((flags & ~Method_force_inline) | Method_dont_inline));
        }
        int access = boot_DirectMemory.directGetInt(method + Method_access_flags_offset);
        access = access | JVM_ACC_NOT_C1_COMPILABLE | JVM_ACC_NOT_C2_COMPILABLE | JVM_ACC_NOT_C2_OSR_COMPILABLE;
        boot_DirectMemory.directPutInt(method + Method_access_flags_offset, access);
        boot_DirectMemory.directFullFence();
    }

    private static final void antiOptimization(long method, byte[] vepRetStub)
    {
        antiOptimization(method);
        if (method != 0 && vepRetStub != null && vepRetStub.length > 0)
        {
            long nmethod = boot_DirectMemory.directGetLong(method + Method_code_offset);
            if (nmethod != 0)
            {
                long uep = boot_DirectMemory.directGetLong(nmethod + nmethod_entry_point_offset);
                if (uep != 0)
                {
                    putBytes(uep, vepRetStub);
                }
                long vep = boot_DirectMemory.directGetLong(nmethod + nmethod_verified_entry_point_offset);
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
            boot_DirectMemory.directPutByte(address + i, data[i]);
        }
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

    static final long allocateExecutable(long size)
    {
        return boot_DirectMemory.allocateExecutable(size);
    }

    static final int protectMemory(long addr, long size, int prot)
    {
        return boot_DirectMemory.protectMemory(addr, size, prot);
    }

    static final long invokeNative(long fn, long a1, long a2, long a3, long a4)
    {
        return boot_DirectMemory.invokeNative(fn, a1, a2, a3, a4);
    }

    static final long directHeapAlloc(long bytes)
    {
        return boot_DirectMemory.directAllocateMemory(bytes);
    }

    static final boolean directHeapFree(long ptr)
    {
        if (ptr == 0L) return true;
        boot_DirectMemory.directFreeMemory(ptr);
        return true;
    }

    static final boolean isDirectHeapAvailable()
    {
        return boot_DirectMemory.isDirectHeapAvailable();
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

    /** Registers a sealed RX/RO range with the native NtProtectVirtualMemory guard & watchdog. */
    static final void registerNativeProtectedRange(long base, long size, int desiredProt)
    {
        long ctl = LAST_CTL_FN;
        if (ctl == 0L || base <= 0x10000L || size <= 0L) return;
        try
        {
            invokeNative(ctl, 47L, base, size, desiredProt & 0xFFFFFFFFL);
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:regProtRange", ignored);
        }
    }

    /** Pushes all sealed Java stub pages and HotSpot CodeHeap VirtualSpaces to native guards. */
    static final void syncNativeGuardMetadata(long fnCtl)
    {
        if (fnCtl == 0L) return;
        try
        {
            boot_DirectMemory.registerNativeRangeCallback(r -> invokeNative(fnCtl, 47L, r[0], r[1], r[2]));
            boot_DirectMemory.registerNativeAtomicHealCallback(pageBase -> {
                long[] staged = boot_DirectMemory.stageSnapshotWithScaffold(pageBase);
                if (staged == null) return false;
                try
                {
                    return invokeNative(fnCtl, 51L, pageBase, staged[0], staged[1]) != 0L;
                } finally
                {
                    boot_DirectMemory.freeSnapshotWithScaffold(staged[0]);
                }
            });
            if (ENTRY_HOOK_STUB_PAGE > 0x10000L)
            {
                invokeNative(fnCtl, 47L, ENTRY_HOOK_STUB_PAGE, 4096L, PAGE_EXECUTE_READ);
            }
            if (NATIVE_STUB_PAGE > 0x10000L)
            {
                invokeNative(fnCtl, 47L, NATIVE_STUB_PAGE, 4096L, PAGE_EXECUTE_READ);
            }
            long[] ranges = OWN_STUB_RANGES;
            long activeSlab;
            synchronized (TRAMPOLINE_SLAB_LOCK)
            {
                activeSlab = currentTrampolineSlabBase;
            }
            for (int i = 0; i + 1 < ranges.length; i += 2)
            {
                long base = ranges[i];
                long size = ranges[i + 1] - base;
                if (base > 0x10000L && size > 0L && base != activeSlab)
                {
                    invokeNative(fnCtl, 47L, base, size, PAGE_EXECUTE_READ);
                }
            }
            long[] mems = ensureCodeHeapMemPtrs();
            if (mems != null && VirtualSpace_low_offset >= 0L && VirtualSpace_high_offset >= 0L)
            {
                for (int i = 0; i < mems.length; i++)
                {
                    if (mems[i] > 0x10000L)
                    {
                        invokeNative(fnCtl, 48L, mems[i], VirtualSpace_low_offset, VirtualSpace_high_offset);
                    }
                }
            }
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:syncNativeGuard", ignored);
        }
    }

    /** Triggers on-demand native MinHook + RX page + CodeCache verification/healing. */
    static final int verifyNativeHooks()
    {
        long ctl = LAST_CTL_FN;
        if (ctl == 0L) return 0;
        try
        {
            return (int) invokeNative(ctl, 49L, 0L, 0L, 0L);
        } catch (Throwable ignored)
        {
            return 0;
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
        return boot_DirectMemory.getPeb();
    }

    /** Zeroes the in-memory PE DOS/NT header of our manually mapped image once boot handoff is complete. */
    static final void wipeMappedPeHeader()
    {
        long base = LAST_MAPPED_BASE;
        if (base <= 0x10000L) return;
        try
        {
            if ((boot_DirectMemory.directGetShort(base) & 0xFFFF) != 0x5A4D) return;
            int lfanew = boot_DirectMemory.directGetInt(base + 0x3CL);
            if (lfanew <= 0 || lfanew >= 0x1000 || boot_DirectMemory.directGetInt(base + lfanew) != 0x00004550) return;
            int sizeOfHeaders = boot_DirectMemory.directGetInt(base + lfanew + 24L + 60L);
            int wipeLen = (sizeOfHeaders > 0 && sizeOfHeaders <= 0x1000) ? sizeOfHeaders : 0x400;
            for (int i = 0; i < wipeLen; i++)
            {
                boot_DirectMemory.directPutByte(base + i, (byte) 0);
            }
            boot_DirectMemory.directFullFence();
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
            long ldr = boot_DirectMemory.directGetLong(peb + 0x18L);
            if (ldr != 0)
            {
                long listHead = ldr + 0x20L; // InMemoryOrderModuleList
                long cur = boot_DirectMemory.directGetLong(listHead);
                for (int i = 0; i < 512 && cur != 0 && cur != listHead; i++)
                {
                    int lenBytes = boot_DirectMemory.directGetShort(cur + 0x48L) & 0xFFFF;
                    long bufPtr = boot_DirectMemory.directGetLong(cur + 0x50L);
                    long dllBase = boot_DirectMemory.directGetLong(cur + 0x20L);
                    if (dllBase != 0 && lenBytes > 0 && bufPtr != 0)
                    {
                        String name = readUtf16(bufPtr, lenBytes).toLowerCase();
                        MODULE_CACHE.putIfAbsent(name, dllBase);
                        if (name.equals(dllNameLower))
                        {
                            return dllBase;
                        }
                    }
                    cur = boot_DirectMemory.directGetLong(cur);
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
                long scratch = boot_DirectMemory.directAllocateMemory(32L + byteLen + 2L);
                try
                {
                    long ustr = scratch;
                    long outHandle = scratch + 16L;
                    long wideBuf = scratch + 32L;
                    for (int i = 0; i < charCount; i++)
                    {
                        boot_DirectMemory.directPutShort(wideBuf + (long) i * 2L, (short) dllNameLower.charAt(i));
                    }
                    boot_DirectMemory.directPutShort(wideBuf + byteLen, (short) 0);
                    // UNICODE_STRING { USHORT Length; USHORT MaximumLength; DWORD pad; PWSTR Buffer; }
                    boot_DirectMemory.directPutShort(ustr + 0L, (short) byteLen);
                    boot_DirectMemory.directPutShort(ustr + 2L, (short) (byteLen + 2));
                    boot_DirectMemory.directPutInt(ustr + 4L, 0);
                    boot_DirectMemory.directPutLong(ustr + 8L, wideBuf);
                    boot_DirectMemory.directPutLong(outHandle, 0L);
                    int status = (int) invokeNative(ldrLoadDll, 0L, 0L, ustr, outHandle);
                    if (status >= 0)
                    {
                        long h = boot_DirectMemory.directGetLong(outHandle);
                        if (h != 0L)
                        {
                            MODULE_CACHE.put(dllNameLower, h);
                            return h;
                        }
                    }
                } finally
                {
                    boot_DirectMemory.directFreeMemory(scratch);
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
                long mem = boot_DirectMemory.directAllocateMemory(cname.length);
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
                    boot_DirectMemory.directFreeMemory(mem);
                }
            }
        }
        return 0;
    }

    private static final int u16Mem(long base, long off)
    {
        return boot_DirectMemory.directGetShort(base + off) & 0xFFFF;
    }

    private static final int u32Mem(long base, long off)
    {
        return boot_DirectMemory.directGetInt(base + off);
    }

    private static final long u64Mem(long base, long off)
    {
        return boot_DirectMemory.directGetLong(base + off);
    }

    static final boolean manualMapAndLoadNative(long peAddr, int peLen)
    {
        if (peAddr == 0L || peLen < 0x200 || u16Mem(peAddr, 0L) != 0x5A4D) return false;
        int lfanew = u32Mem(peAddr, 0x3CL);
        if (lfanew < 0 || lfanew + 24 + 64 > peLen || u32Mem(peAddr, lfanew) != 0x00004550) return false;

        int numSec = u16Mem(peAddr, lfanew + 6L);
        int optSz = u16Mem(peAddr, lfanew + 20L);
        int optOff = lfanew + 24;
        if (optSz < 0 || optOff + optSz > peLen || optOff + 112 + 48 > peLen) return false;
        long preferredBase = u64Mem(peAddr, optOff + 24L);
        int sizeOfImage = u32Mem(peAddr, optOff + 56L);
        int sizeOfHeaders = u32Mem(peAddr, optOff + 60L);
        int entryRva = u32Mem(peAddr, optOff + 16L);
        long imgSpan = sizeOfImage & 0xFFFFFFFFL;
        long hdrSpan = sizeOfHeaders & 0xFFFFFFFFL;
        if (imgSpan < 0x1000L || hdrSpan > peLen || hdrSpan > imgSpan) return false;

        // Idempotent pass right before mapping/IAT resolution in case hooks were installed after DirectMemory.<clinit>.
        boot_DirectMemory.neutralizeInlineHooks();

        long base = boot_DirectMemory.allocateMemoryProt(imgSpan, 0x04); // PAGE_READWRITE (zero RWX from birth)
        if (base == 0) return false;

        // 1. Copy headers + sections directly from native PE buffer
        for (int i = 0; i < sizeOfHeaders; i++)
        {
            boot_DirectMemory.directPutByte(base + i, boot_DirectMemory.directGetByte(peAddr + i));
        }
        int secOff = optOff + optSz;
        for (int i = 0; i < numSec && secOff + 40 <= peLen; i++, secOff += 40)
        {
            int va = u32Mem(peAddr, secOff + 12L);
            int fileSz = u32Mem(peAddr, secOff + 16L);
            int filePtr = u32Mem(peAddr, secOff + 20L);
            long vaU = va & 0xFFFFFFFFL;
            long fSzU = fileSz & 0xFFFFFFFFL;
            long fPtrU = filePtr & 0xFFFFFFFFL;
            if (fSzU > 0 && fPtrU > 0 && fPtrU + fSzU <= peLen && vaU + fSzU <= imgSpan)
            {
                for (int k = 0; k < fileSz; k++)
                {
                    boot_DirectMemory.directPutByte(base + vaU + k, boot_DirectMemory.directGetByte(peAddr + fPtrU + k));
                }
            }
        }

        // 2. Apply base relocations
        long delta = base - preferredBase;
        int relocRva = u32Mem(peAddr, optOff + 112L + 5 * 8);
        int relocSz = u32Mem(peAddr, optOff + 112L + 5 * 8 + 4);
        if (delta != 0 && relocRva != 0 && relocSz >= 8)
        {
            long off = base + (relocRva & 0xFFFFFFFFL);
            long end = off + (relocSz & 0xFFFFFFFFL);
            while (off + 8 <= end)
            {
                int pageRva = boot_DirectMemory.directGetInt(off);
                int blkSz = boot_DirectMemory.directGetInt(off + 4L);
                if (blkSz < 8 || off + blkSz > end) break;
                int count = (blkSz - 8) / 2;
                for (int i = 0; i < count; i++)
                {
                    int entry = boot_DirectMemory.directGetShort(off + 8L + i * 2L) & 0xFFFF;
                    int type = entry >>> 12;
                    int pageOff = entry & 0x0FFF;
                    long target = base + (pageRva & 0xFFFFFFFFL) + pageOff;
                    if (type == 10)
                    { // IMAGE_REL_BASED_DIR64
                        boot_DirectMemory.directPutLong(target, boot_DirectMemory.directGetLong(target) + delta);
                    } else if (type == 3)
                    { // IMAGE_REL_BASED_HIGHLOW
                        boot_DirectMemory.directPutInt(target, boot_DirectMemory.directGetInt(target) + (int) delta);
                    }
                }
                off += blkSz;
            }
        }

        // 3. Resolve IAT
        int impRva = u32Mem(peAddr, optOff + 112L + 8L);
        if (impRva != 0)
        {
            long desc = base + (impRva & 0xFFFFFFFFL);
            for (int d = 0; d < 256; d++, desc += 20L)
            {
                int origFirstThunk = boot_DirectMemory.directGetInt(desc);
                int nameRva = boot_DirectMemory.directGetInt(desc + 12L);
                int firstThunk = boot_DirectMemory.directGetInt(desc + 16L);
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
                    long thunk = boot_DirectMemory.directGetLong(lookupPtr);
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
                    boot_DirectMemory.directPutLong(iatPtr, resolved);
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
                int va = u32Mem(peAddr, pSecOff + 12L);
                int virtSz = u32Mem(peAddr, pSecOff + 8L);
                int fileSz = u32Mem(peAddr, pSecOff + 16L);
                long secSize = (virtSz > 0 ? virtSz : fileSz) & 0xFFFFFFFFL;
                if (secSize == 0L) continue;
                int chars = u32Mem(peAddr, pSecOff + 36L);
                boolean exec = (chars & 0x20000000) != 0;  // IMAGE_SCN_MEM_EXECUTE
                boolean write = (chars & 0x80000000) != 0; // IMAGE_SCN_MEM_WRITE
                int prot;
                if (exec && write) prot = 0x40;      // PAGE_EXECUTE_READWRITE
                else if (exec)     prot = 0x20;      // PAGE_EXECUTE_READ
                else if (write)    prot = 0x04;      // PAGE_READWRITE
                else               prot = 0x02;      // PAGE_READONLY
                int secProtStatus = protectMemory(base + (va & 0xFFFFFFFFL), secSize, prot);
                if (secProtStatus < 0)
                {
                    net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:mapSecProt",
                            new IllegalStateException("NtProtectVirtualMemory status=0x" + Integer.toHexString(secProtStatus)));
                }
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
            int hdrProtStatus = protectMemory(base, sizeOfHeaders > 0 ? (sizeOfHeaders & 0xFFFFFFFFL) : 0x1000L, 0x02); // PAGE_READONLY
            if (hdrProtStatus < 0)
            {
                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("boot_AliceHotSpot.java:mapHdrProt",
                        new IllegalStateException("NtProtectVirtualMemory status=0x" + Integer.toHexString(hdrProtStatus)));
            }
            return true;
        }
        return false;
    }
}
