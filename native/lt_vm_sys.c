#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <tlhelp32.h>
#include <stdint.h>
#include <string.h>
#include "lt_vm_sys.h"

int32_t g_lt_ssn_alloc = -1;
int32_t g_lt_ssn_protect = -1;
int32_t g_lt_ssn_free = -1;
int32_t g_lt_ssn_query = -1;
int32_t g_lt_ssn_create_thread = -1;
int32_t g_lt_ssn_open_process = -1;
int32_t g_lt_ssn_terminate_process = -1;
int32_t g_lt_ssn_open_thread = -1;
int32_t g_lt_ssn_suspend_thread = -1;
int32_t g_lt_ssn_resume_thread = -1;
int32_t g_lt_ssn_duplicate_object = -1;
int32_t g_lt_ssn_query_sys_info = -1;
int32_t g_lt_ssn_query_info_proc = -1;
int32_t g_lt_ssn_query_info_thr = -1;
static int32_t g_lt_guarded_ssns[32];
static volatile LONG g_lt_guarded_ssn_count = 0;
static volatile LONG g_lt_vm_state = 0; /* 0=uninit, 1=init, 2=ready, -1=failed */
static volatile LONG g_lt_ct_state = 0; /* 0=uninit, 1=init, 2=ready, -1=failed */

typedef struct {
    ULONG  Length;
    ULONG  _pad0;
    HANDLE RootDirectory;
    PVOID  ObjectName;
    ULONG  Attributes;
    ULONG  _pad1;
    PVOID  SecurityDescriptor;
    PVOID  SecurityQualityOfService;
} lt_obj_attr_t;

typedef struct {
    HANDLE UniqueProcess;
    HANDLE UniqueThread;
} lt_client_id_t;

_Static_assert(sizeof(lt_obj_attr_t) == 48, "lt_obj_attr_t size");
_Static_assert(sizeof(lt_client_id_t) == 16, "lt_client_id_t size");

extern LONG NTAPI lt_sys_nt_alloc(
        HANDLE proc, PVOID *base, ULONG_PTR zero_bits, PSIZE_T size, ULONG alloc_type, ULONG protect);
extern LONG NTAPI lt_sys_nt_protect(
        HANDLE proc, PVOID *base, PSIZE_T size, ULONG new_protect, PULONG old_protect);
extern LONG NTAPI lt_sys_nt_free(
        HANDLE proc, PVOID *base, PSIZE_T size, ULONG free_type);
extern LONG NTAPI lt_sys_nt_query(
        HANDLE proc, PVOID base, ULONG info_class, PVOID buf, SIZE_T buf_len, PSIZE_T ret_len);
extern LONG NTAPI lt_sys_nt_create_thread_ex(
        PHANDLE thread_handle, ACCESS_MASK access, PVOID obj_attr, HANDLE proc,
        PVOID start, PVOID arg, ULONG create_flags, SIZE_T zero_bits,
        SIZE_T stack_size, SIZE_T max_stack_size, PVOID attr_list);
extern LONG NTAPI lt_sys_nt_open_process(
        PHANDLE proc_handle, ACCESS_MASK access, lt_obj_attr_t *oa, lt_client_id_t *cid);
extern LONG NTAPI lt_sys_nt_terminate_process(HANDLE proc_handle, LONG status);
extern LONG NTAPI lt_sys_nt_open_thread(
        PHANDLE thr_handle, ACCESS_MASK access, lt_obj_attr_t *oa, lt_client_id_t *cid);
extern LONG NTAPI lt_sys_nt_suspend_thread(HANDLE thr_handle, PULONG prev_count);
extern LONG NTAPI lt_sys_nt_resume_thread(HANDLE thr_handle, PULONG prev_count);
extern LONG NTAPI lt_sys_nt_duplicate_object(
        HANDLE src_proc, HANDLE src_h, HANDLE dst_proc, PHANDLE dst_h,
        ACCESS_MASK access, ULONG handle_attr, ULONG options);
extern LONG NTAPI lt_sys_nt_query_sys_info(ULONG info_class, PVOID buf, ULONG len, PULONG ret_len);
extern LONG NTAPI lt_sys_nt_query_info_proc(HANDLE proc, ULONG info_class, PVOID buf, ULONG len, PULONG ret_len);
extern LONG NTAPI lt_sys_nt_query_info_thr(HANDLE thr, ULONG info_class, PVOID buf, ULONG len, PULONG ret_len);

#if defined(_M_X64) || defined(__x86_64__)
__asm__(
    ".text\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_alloc\n"
    "lt_sys_nt_alloc:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_alloc(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_protect\n"
    "lt_sys_nt_protect:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_protect(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_free\n"
    "lt_sys_nt_free:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_free(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_query\n"
    "lt_sys_nt_query:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_query(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_create_thread_ex\n"
    "lt_sys_nt_create_thread_ex:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_create_thread(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_open_process\n"
    "lt_sys_nt_open_process:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_open_process(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_terminate_process\n"
    "lt_sys_nt_terminate_process:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_terminate_process(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_open_thread\n"
    "lt_sys_nt_open_thread:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_open_thread(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_suspend_thread\n"
    "lt_sys_nt_suspend_thread:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_suspend_thread(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_resume_thread\n"
    "lt_sys_nt_resume_thread:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_resume_thread(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_duplicate_object\n"
    "lt_sys_nt_duplicate_object:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_duplicate_object(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_query_sys_info\n"
    "lt_sys_nt_query_sys_info:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_query_sys_info(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_query_info_proc\n"
    "lt_sys_nt_query_info_proc:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_query_info_proc(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
    ".p2align 4\n"
    ".globl lt_sys_nt_query_info_thr\n"
    "lt_sys_nt_query_info_thr:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_query_info_thr(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
);
#endif

static int lt_vm_readable(const void *addr, size_t len) {
    MEMORY_BASIC_INFORMATION mbi;
    if (!addr || len == 0) return 0;
    if (VirtualQuery(addr, &mbi, sizeof(mbi)) == 0) return 0;
    if (mbi.State != MEM_COMMIT || (mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD))) return 0;
    return ((uintptr_t)addr - (uintptr_t)mbi.BaseAddress) + len <= mbi.RegionSize;
}

static int32_t lt_parse_ssn_raw(const uint8_t *p) {
    if (!p) return -1;
    if (p[0] == 0x4Cu && p[1] == 0x8Bu && p[2] == 0xD1u && p[3] == 0xB8u && p[6] == 0x00u && p[7] == 0x00u) {
        int32_t ssn = (int32_t)((uint32_t)p[4] | ((uint32_t)p[5] << 8));
        return (ssn >= 0 && ssn < 0x1000) ? ssn : -1;
    }
    return -1;
}

static int32_t lt_parse_ssn(const uint8_t *p) {
    if (!p || !lt_vm_readable(p, 8u)) return -1;
    return lt_parse_ssn_raw(p);
}

static int32_t lt_parse_ssn_neighbors_safe(const uint8_t *p) {
    int32_t ssn = lt_parse_ssn(p);
    if (ssn >= 0) return ssn;
    if (!p) return -1;
    for (int k = 1; k <= 32; ++k) {
        const uint8_t *prev = p - (size_t)k * 32u;
        if (prev < p && lt_vm_readable(prev, 8u)) {
            int32_t s = lt_parse_ssn_raw(prev);
            if (s >= 0 && s + k < 0x1000) return s + k;
        }
        const uint8_t *next = p + (size_t)k * 32u;
        if (next > p && lt_vm_readable(next, 8u)) {
            int32_t s = lt_parse_ssn_raw(next);
            if (s >= k) return s - k;
        }
    }
    return -1;
}

static uint32_t lt_rva_to_off(const uint8_t *pe, uint32_t pe_len, uint32_t rva) {
    if (pe_len < 0x100u) return 0;
    const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)pe;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew < 0x40 || (uint32_t)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS64) > pe_len) {
        return 0;
    }
    const IMAGE_NT_HEADERS64 *nt = (const IMAGE_NT_HEADERS64 *)(pe + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return 0;
    const IMAGE_SECTION_HEADER *sec = IMAGE_FIRST_SECTION(nt);
    for (WORD i = 0; i < nt->FileHeader.NumberOfSections; ++i) {
        if ((const uint8_t *)(&sec[i + 1]) > pe + pe_len) break;
        uint32_t va = sec[i].VirtualAddress;
        uint32_t span = sec[i].Misc.VirtualSize > sec[i].SizeOfRawData
                ? sec[i].Misc.VirtualSize : sec[i].SizeOfRawData;
        if (rva >= va && rva < va + span) {
            uint32_t delta = rva - va;
            if (delta < sec[i].SizeOfRawData && sec[i].PointerToRawData + delta < pe_len) {
                return sec[i].PointerToRawData + delta;
            }
        }
    }
    return 0;
}

static int32_t lt_find_ssn_in_disk(const uint8_t *pe, uint32_t pe_len, const char *name) {
    if (!pe || pe_len < 0x200u || !name) return -1;
    const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)pe;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew < 0x40 || (uint32_t)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS64) > pe_len) {
        return -1;
    }
    const IMAGE_NT_HEADERS64 *nt = (const IMAGE_NT_HEADERS64 *)(pe + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return -1;
    IMAGE_DATA_DIRECTORY exp_dir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
    if (!exp_dir.VirtualAddress || exp_dir.Size < sizeof(IMAGE_EXPORT_DIRECTORY)) return -1;
    uint32_t exp_off = lt_rva_to_off(pe, pe_len, exp_dir.VirtualAddress);
    if (!exp_off || exp_off + sizeof(IMAGE_EXPORT_DIRECTORY) > pe_len) return -1;
    const IMAGE_EXPORT_DIRECTORY *exp = (const IMAGE_EXPORT_DIRECTORY *)(pe + exp_off);
    uint32_t names_off = lt_rva_to_off(pe, pe_len, exp->AddressOfNames);
    uint32_t ords_off = lt_rva_to_off(pe, pe_len, exp->AddressOfNameOrdinals);
    uint32_t funcs_off = lt_rva_to_off(pe, pe_len, exp->AddressOfFunctions);
    if (!names_off || !ords_off || !funcs_off) return -1;
    for (DWORD i = 0; i < exp->NumberOfNames; ++i) {
        if (names_off + (i + 1u) * 4u > pe_len || ords_off + (i + 1u) * 2u > pe_len) break;
        uint32_t name_rva = *(const uint32_t *)(pe + names_off + i * 4u);
        uint32_t name_off = lt_rva_to_off(pe, pe_len, name_rva);
        if (!name_off || name_off >= pe_len) continue;
        if (strncmp((const char *)(pe + name_off), name, pe_len - name_off) == 0) {
            uint16_t ord = *(const uint16_t *)(pe + ords_off + i * 2u);
            if (ord >= exp->NumberOfFunctions || funcs_off + ((uint32_t)ord + 1u) * 4u > pe_len) return -1;
            uint32_t fn_rva = *(const uint32_t *)(pe + funcs_off + (uint32_t)ord * 4u);
            uint32_t fn_off = lt_rva_to_off(pe, pe_len, fn_rva);
            if (!fn_off || fn_off + 8u > pe_len) return -1;
            return lt_parse_ssn_raw(pe + fn_off);
        }
    }
    return -1;
}

void *lt_pe_get_export(HMODULE mod, const char *name) {
    if (!mod || !name) return NULL;
    const uint8_t *base = (const uint8_t *)mod;
    if (!lt_vm_readable(base, sizeof(IMAGE_DOS_HEADER))) {
        return (void *)(uintptr_t)GetProcAddress(mod, name);
    }
    const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)base;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew <= 0 || dos->e_lfanew > 0x10000) {
        return (void *)(uintptr_t)GetProcAddress(mod, name);
    }
    const IMAGE_NT_HEADERS *nt = (const IMAGE_NT_HEADERS *)(base + dos->e_lfanew);
    if (!lt_vm_readable(nt, sizeof(IMAGE_NT_HEADERS)) || nt->Signature != IMAGE_NT_SIGNATURE) {
        return (void *)(uintptr_t)GetProcAddress(mod, name);
    }
    uint32_t img_sz = nt->OptionalHeader.SizeOfImage;
    if (img_sz < 0x1000u) {
        return (void *)(uintptr_t)GetProcAddress(mod, name);
    }
    const IMAGE_DATA_DIRECTORY *dir = &nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
    uint32_t exp_rva = dir->VirtualAddress;
    uint32_t exp_sz = dir->Size;
    if (!exp_rva || !exp_sz || exp_rva >= img_sz || exp_rva + sizeof(IMAGE_EXPORT_DIRECTORY) > img_sz) {
        return NULL;
    }
    const IMAGE_EXPORT_DIRECTORY *exp = (const IMAGE_EXPORT_DIRECTORY *)(base + exp_rva);
    if (!lt_vm_readable(exp, sizeof(IMAGE_EXPORT_DIRECTORY))) {
        return (void *)(uintptr_t)GetProcAddress(mod, name);
    }
    if (!exp->AddressOfFunctions || exp->AddressOfFunctions >= img_sz) {
        return NULL;
    }
    const uint32_t *funcs = (const uint32_t *)(base + exp->AddressOfFunctions);
    uint32_t fn_rva = 0;

    if (((uintptr_t)name) <= 0xFFFFu) {
        uint32_t ord = (uint32_t)(uintptr_t)name;
        if (ord < exp->Base) return NULL;
        uint32_t idx = ord - exp->Base;
        if (idx >= exp->NumberOfFunctions) return NULL;
        if (exp->AddressOfFunctions + (idx + 1u) * 4u > img_sz) return NULL;
        fn_rva = funcs[idx];
    } else {
        if (!exp->AddressOfNames || !exp->AddressOfNameOrdinals || exp->NumberOfNames == 0) {
            return NULL;
        }
        if (exp->AddressOfNames >= img_sz || exp->AddressOfNameOrdinals >= img_sz) {
            return NULL;
        }
        const uint32_t *names = (const uint32_t *)(base + exp->AddressOfNames);
        const uint16_t *ords = (const uint16_t *)(base + exp->AddressOfNameOrdinals);
        int found = 0;
        for (uint32_t i = 0; i < exp->NumberOfNames; ++i) {
            if (exp->AddressOfNames + (i + 1u) * 4u > img_sz) break;
            uint32_t nrva = names[i];
            if (!nrva || nrva >= img_sz) continue;
            if (strcmp((const char *)(base + nrva), name) == 0) {
                if (exp->AddressOfNameOrdinals + (i + 1u) * 2u > img_sz) return NULL;
                uint16_t oidx = ords[i];
                if (oidx >= exp->NumberOfFunctions) return NULL;
                if (exp->AddressOfFunctions + ((uint32_t)oidx + 1u) * 4u > img_sz) return NULL;
                fn_rva = funcs[oidx];
                found = 1;
                break;
            }
        }
        if (!found) return NULL;
    }

    if (!fn_rva || fn_rva >= img_sz) return NULL;
    /* Forwarded export (RVA lies inside export directory): resolve via OS loader. */
    if (fn_rva >= exp_rva && fn_rva < exp_rva + exp_sz) {
        return (void *)(uintptr_t)GetProcAddress(mod, name);
    }
    return (void *)(base + fn_rva);
}

static int lt_ensure_vm_ssns(void) {
    LONG st = InterlockedCompareExchange(&g_lt_vm_state, 0, 0);
    if (st == 2) return 1;
    if (st == -1) return 0;
    if (InterlockedCompareExchange(&g_lt_vm_state, 1, 0) != 0) {
        while ((st = InterlockedCompareExchange(&g_lt_vm_state, 0, 0)) == 1) {
            YieldProcessor();
        }
        return st == 2;
    }

    int32_t s_alloc = -1, s_prot = -1, s_free = -1, s_query = -1;
    int32_t s_open_thr = -1, s_res_thr = -1, s_dup_obj = -1;
    int32_t s_qsi = -1, s_qip = -1, s_qit = -1;
    static const char *const kGuardedNames[21] = {
        "NtProtectVirtualMemory",
        "NtWriteVirtualMemory",
        "NtFreeVirtualMemory",
        "NtOpenProcess",
        "NtSuspendThread",
        "NtSuspendProcess",
        "NtTerminateThread",
        "NtTerminateProcess",
        "NtSetContextThread",
        "NtCreateUserProcess",
        "NtSetInformationThread",
        "NtSetInformationProcess",
        "NtContinue",
        "NtOpenFile",
        "NtOpenThread",
        "NtDuplicateObject",
        "NtTerminateJobObject",
        "NtQueueApcThread",
        "NtQueueApcThreadEx",
        "NtCreateThreadEx",
        "NtUnmapViewOfSection"
    };
    int32_t guarded_tmp[21];
    for (int i = 0; i < 21; ++i) guarded_tmp[i] = -1;

    HMODULE h_nt = GetModuleHandleW(L"ntdll.dll");
    if (h_nt) {
        s_alloc = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtAllocateVirtualMemory"));
        s_prot = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtProtectVirtualMemory"));
        s_free = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtFreeVirtualMemory"));
        s_query = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtQueryVirtualMemory"));
        s_open_thr = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtOpenThread"));
        s_res_thr = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtResumeThread"));
        s_dup_obj = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtDuplicateObject"));
        s_qsi = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtQuerySystemInformation"));
        s_qip = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtQueryInformationProcess"));
        s_qit = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtQueryInformationThread"));
        for (int i = 0; i < 21; ++i) {
            guarded_tmp[i] = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, kGuardedNames[i]));
        }
    }

    int need_disk = (s_alloc < 0 || s_prot < 0 || s_free < 0 || s_query < 0
            || s_open_thr < 0 || s_res_thr < 0 || s_dup_obj < 0
            || s_qsi < 0 || s_qip < 0 || s_qit < 0);
    if (!need_disk) {
        for (int i = 0; i < 21; ++i) {
            if (guarded_tmp[i] < 0) { need_disk = 1; break; }
        }
    }

    if (need_disk) {
        wchar_t path[MAX_PATH + 32];
        UINT n = GetSystemDirectoryW(path, MAX_PATH);
        if (n > 0 && n < MAX_PATH) {
            wcscat(path, L"\\ntdll.dll");
            HANDLE h = CreateFileW(path, GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                    NULL, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
            if (h != INVALID_HANDLE_VALUE) {
                DWORD fsz = GetFileSize(h, NULL);
                if (fsz > 0x200u && fsz < 32u * 1024u * 1024u) {
                    uint8_t *buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, fsz);
                    if (buf) {
                        DWORD got = 0;
                        if (ReadFile(h, buf, fsz, &got, NULL) && got == fsz) {
                            if (s_alloc < 0) s_alloc = lt_find_ssn_in_disk(buf, fsz, "NtAllocateVirtualMemory");
                            if (s_prot < 0) s_prot = lt_find_ssn_in_disk(buf, fsz, "NtProtectVirtualMemory");
                            if (s_free < 0) s_free = lt_find_ssn_in_disk(buf, fsz, "NtFreeVirtualMemory");
                            if (s_query < 0) s_query = lt_find_ssn_in_disk(buf, fsz, "NtQueryVirtualMemory");
                            if (s_open_thr < 0) s_open_thr = lt_find_ssn_in_disk(buf, fsz, "NtOpenThread");
                            if (s_res_thr < 0) s_res_thr = lt_find_ssn_in_disk(buf, fsz, "NtResumeThread");
                            if (s_dup_obj < 0) s_dup_obj = lt_find_ssn_in_disk(buf, fsz, "NtDuplicateObject");
                            if (s_qsi < 0) s_qsi = lt_find_ssn_in_disk(buf, fsz, "NtQuerySystemInformation");
                            if (s_qip < 0) s_qip = lt_find_ssn_in_disk(buf, fsz, "NtQueryInformationProcess");
                            if (s_qit < 0) s_qit = lt_find_ssn_in_disk(buf, fsz, "NtQueryInformationThread");
                            for (int i = 0; i < 21; ++i) {
                                if (guarded_tmp[i] < 0) {
                                    guarded_tmp[i] = lt_find_ssn_in_disk(buf, fsz, kGuardedNames[i]);
                                }
                            }
                        }
                        HeapFree(GetProcessHeap(), 0, buf);
                    }
                }
                CloseHandle(h);
            }
        }
    }

    /* Last-resort readable-bounds-checked neighbor fallback only if disk ntdll.dll was unavailable. */
    if (h_nt) {
        if (s_alloc < 0) s_alloc = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtAllocateVirtualMemory"));
        if (s_prot < 0) s_prot = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtProtectVirtualMemory"));
        if (s_free < 0) s_free = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtFreeVirtualMemory"));
        if (s_query < 0) s_query = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtQueryVirtualMemory"));
        if (s_open_thr < 0) s_open_thr = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtOpenThread"));
        if (s_res_thr < 0) s_res_thr = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtResumeThread"));
        if (s_dup_obj < 0) s_dup_obj = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtDuplicateObject"));
        if (s_qsi < 0) s_qsi = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtQuerySystemInformation"));
        if (s_qip < 0) s_qip = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtQueryInformationProcess"));
        if (s_qit < 0) s_qit = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtQueryInformationThread"));
        if (guarded_tmp[3] < 0) guarded_tmp[3] = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtOpenProcess"));
        if (guarded_tmp[4] < 0) guarded_tmp[4] = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtSuspendThread"));
        if (guarded_tmp[7] < 0) guarded_tmp[7] = lt_parse_ssn_neighbors_safe((const uint8_t *)lt_pe_get_export(h_nt, "NtTerminateProcess"));
    }

    {
        int gc = 0;
        for (int i = 0; i < 21; ++i) {
            if (guarded_tmp[i] >= 0 && gc < 32) {
                g_lt_guarded_ssns[gc++] = guarded_tmp[i];
            }
        }
        InterlockedExchange(&g_lt_guarded_ssn_count, gc);
    }

    if (s_alloc >= 0 && s_prot >= 0 && s_free >= 0) {
        g_lt_ssn_alloc = s_alloc;
        g_lt_ssn_protect = s_prot;
        g_lt_ssn_free = s_free;
        g_lt_ssn_query = s_query;
        g_lt_ssn_open_process = guarded_tmp[3];
        g_lt_ssn_suspend_thread = guarded_tmp[4];
        g_lt_ssn_terminate_process = guarded_tmp[7];
        g_lt_ssn_open_thread = s_open_thr;
        g_lt_ssn_resume_thread = s_res_thr;
        g_lt_ssn_duplicate_object = s_dup_obj;
        g_lt_ssn_query_sys_info = s_qsi;
        g_lt_ssn_query_info_proc = s_qip;
        g_lt_ssn_query_info_thr = s_qit;
        MemoryBarrier();
        InterlockedExchange(&g_lt_vm_state, 2);
        return 1;
    }

    InterlockedExchange(&g_lt_vm_state, -1);
    return 0;
}

void lt_vm_init_ssns(void) {
    (void)lt_ensure_vm_ssns();
}

int lt_vm_get_guarded_ssns(int32_t *out, int max_count) {
    if (!out || max_count <= 0) return 0;
    (void)lt_ensure_vm_ssns();
    int cnt = (int)InterlockedCompareExchange(&g_lt_guarded_ssn_count, 0, 0);
    if (cnt > max_count) cnt = max_count;
    for (int i = 0; i < cnt; ++i) {
        out[i] = g_lt_guarded_ssns[i];
    }
    return cnt;
}

SIZE_T lt_vm_query(LPCVOID addr, PMEMORY_BASIC_INFORMATION mbi, SIZE_T mbi_size) {
    if (!mbi || mbi_size < sizeof(MEMORY_BASIC_INFORMATION)) return 0;
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_query >= 0) {
        SIZE_T ret_len = 0;
        LONG st = lt_sys_nt_query((HANDLE)(LONG_PTR)-1, (PVOID)addr, 0u /* MemoryBasicInformation */,
                mbi, mbi_size, &ret_len);
        return st >= 0 ? ret_len : 0;
    }
#endif
    return VirtualQuery(addr, mbi, mbi_size);
}

LPVOID lt_vm_alloc(LPVOID addr, SIZE_T size, DWORD alloc_type, DWORD protect) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns()) {
        PVOID base = addr;
        SIZE_T region = size;
        LONG status = lt_sys_nt_alloc((HANDLE)(LONG_PTR)-1, &base, 0, &region, alloc_type, protect);
        return status >= 0 ? base : NULL;
    }
    return NULL;
#else
    return VirtualAlloc(addr, size, alloc_type, protect);
#endif
}

BOOL lt_vm_protect(LPVOID addr, SIZE_T size, DWORD new_protect, PDWORD old_protect) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns()) {
        PVOID base = addr;
        SIZE_T region = size;
        ULONG oldp = 0;
        LONG status = lt_sys_nt_protect((HANDLE)(LONG_PTR)-1, &base, &region, new_protect, &oldp);
        if (status >= 0) {
            if (old_protect) *old_protect = (DWORD)oldp;
            return TRUE;
        }
        return FALSE;
    }
    return FALSE;
#else
    return VirtualProtect(addr, size, new_protect, old_protect);
#endif
}

LONG lt_vm_protect_nt(HANDLE proc, PVOID *base, PSIZE_T region, ULONG new_protect, PULONG old_protect) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns()) {
        return lt_sys_nt_protect(proc, base, region, new_protect, old_protect);
    }
    return (LONG)0xC0000001L;
#else
    (void)proc; (void)base; (void)region; (void)new_protect; (void)old_protect;
    return (LONG)0xC0000002L;
#endif
}

BOOL lt_vm_free(LPVOID addr, SIZE_T size, DWORD free_type) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns()) {
        PVOID base = addr;
        SIZE_T region = (free_type & MEM_RELEASE) ? 0 : size;
        LONG status = lt_sys_nt_free((HANDLE)(LONG_PTR)-1, &base, &region, free_type);
        return status >= 0 ? TRUE : FALSE;
    }
    return FALSE;
#else
    return VirtualFree(addr, size, free_type);
#endif
}

static int lt_ensure_ct_ssn(void) {
    LONG st = InterlockedCompareExchange(&g_lt_ct_state, 0, 0);
    if (st == 2) return 1;
    if (st == -1) return 0;
    if (InterlockedCompareExchange(&g_lt_ct_state, 1, 0) != 0) {
        while ((st = InterlockedCompareExchange(&g_lt_ct_state, 0, 0)) == 1) {
            YieldProcessor();
        }
        return st == 2;
    }

    int32_t s_ct = -1;
    HMODULE h_nt = GetModuleHandleW(L"ntdll.dll");
    if (h_nt) {
        s_ct = lt_parse_ssn((const uint8_t *)lt_pe_get_export(h_nt, "NtCreateThreadEx"));
    }
    if (s_ct < 0) {
        wchar_t path[MAX_PATH + 32];
        UINT n = GetSystemDirectoryW(path, MAX_PATH);
        if (n > 0 && n < MAX_PATH) {
            wcscat(path, L"\\ntdll.dll");
            HANDLE h = CreateFileW(path, GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                    NULL, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
            if (h != INVALID_HANDLE_VALUE) {
                DWORD fsz = GetFileSize(h, NULL);
                if (fsz > 0x200u && fsz < 32u * 1024u * 1024u) {
                    uint8_t *buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, fsz);
                    if (buf) {
                        DWORD got = 0;
                        if (ReadFile(h, buf, fsz, &got, NULL) && got == fsz) {
                            s_ct = lt_find_ssn_in_disk(buf, fsz, "NtCreateThreadEx");
                        }
                        HeapFree(GetProcessHeap(), 0, buf);
                    }
                }
                CloseHandle(h);
            }
        }
    }

    if (s_ct >= 0) {
        g_lt_ssn_create_thread = s_ct;
        MemoryBarrier();
        InterlockedExchange(&g_lt_ct_state, 2);
        return 1;
    }
    InterlockedExchange(&g_lt_ct_state, -1);
    return 0;
}

HANDLE lt_vm_create_thread(LPTHREAD_START_ROUTINE start, LPVOID param, DWORD flags, LPDWORD out_tid) {
#if defined(_M_X64) || defined(__x86_64__)
    if (!start) return NULL;
    if (lt_ensure_ct_ssn()) {
        HANDLE h = NULL;
        ULONG nt_flags = (flags & CREATE_SUSPENDED) ? 1u : 0u;
        LONG status = lt_sys_nt_create_thread_ex(
                &h, THREAD_ALL_ACCESS, NULL, (HANDLE)(LONG_PTR)-1,
                (PVOID)start, param, nt_flags, 0, 0, 0, NULL);
        if (status >= 0 && h != NULL) {
            if (out_tid) {
                *out_tid = GetThreadId(h);
            }
            return h;
        }
    }
    return NULL;
#else
    return CreateThread(NULL, 0, start, param, flags, out_tid);
#endif
}

HANDLE lt_vm_open_process(DWORD access, DWORD pid) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_open_process >= 0) {
        HANDLE h = NULL;
        lt_obj_attr_t oa;
        lt_client_id_t cid;
        memset(&oa, 0, sizeof(oa));
        oa.Length = (ULONG)sizeof(oa);
        cid.UniqueProcess = (HANDLE)(ULONG_PTR)pid;
        cid.UniqueThread = NULL;
        if (lt_sys_nt_open_process(&h, (ACCESS_MASK)access, &oa, &cid) >= 0) {
            return h;
        }
        return NULL;
    }
#endif
    return OpenProcess(access, FALSE, pid);
}

LONG lt_vm_terminate_process(HANDLE proc, LONG status) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_terminate_process >= 0) {
        return lt_sys_nt_terminate_process(proc, status);
    }
#endif
    return TerminateProcess(proc, (UINT)status) ? 0 : (LONG)0xC0000001L;
}

HANDLE lt_vm_open_thread(DWORD access, DWORD tid) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_open_thread >= 0) {
        HANDLE h = NULL;
        lt_obj_attr_t oa;
        lt_client_id_t cid;
        memset(&oa, 0, sizeof(oa));
        oa.Length = (ULONG)sizeof(oa);
        cid.UniqueProcess = NULL;
        cid.UniqueThread = (HANDLE)(ULONG_PTR)tid;
        if (lt_sys_nt_open_thread(&h, (ACCESS_MASK)access, &oa, &cid) >= 0) {
            return h;
        }
        return NULL;
    }
#endif
    return OpenThread(access, FALSE, tid);
}

LONG lt_vm_suspend_thread(HANDLE thread, PULONG prev_count) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_suspend_thread >= 0) {
        return lt_sys_nt_suspend_thread(thread, prev_count);
    }
#endif
    {
        DWORD r = SuspendThread(thread);
        if (r == (DWORD)-1) return (LONG)0xC0000001L;
        if (prev_count) *prev_count = (ULONG)r;
        return 0;
    }
}

LONG lt_vm_resume_thread(HANDLE thread, PULONG prev_count) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_resume_thread >= 0) {
        return lt_sys_nt_resume_thread(thread, prev_count);
    }
#endif
    {
        DWORD r = ResumeThread(thread);
        if (r == (DWORD)-1) return (LONG)0xC0000001L;
        if (prev_count) *prev_count = (ULONG)r;
        return 0;
    }
}

LONG lt_vm_duplicate_object(HANDLE src_proc, HANDLE src_h, HANDLE dst_proc, PHANDLE dst_h,
                            ACCESS_MASK access, ULONG handle_attr, ULONG options) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_duplicate_object >= 0) {
        return lt_sys_nt_duplicate_object(src_proc, src_h, dst_proc, dst_h, access, handle_attr, options);
    }
#endif
    return DuplicateHandle(src_proc, src_h, dst_proc, dst_h, (DWORD)access, FALSE, (DWORD)options)
            ? 0 : (LONG)0xC0000001L;
}

LONG lt_vm_query_system_info(ULONG info_class, PVOID buf, ULONG len, PULONG ret_len) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_query_sys_info >= 0) {
        return lt_sys_nt_query_sys_info(info_class, buf, len, ret_len);
    }
#endif
    {
        typedef LONG (NTAPI *pfn_qsi)(ULONG, PVOID, ULONG, PULONG);
        HMODULE hNt = GetModuleHandleW(L"ntdll.dll");
        pfn_qsi fn = hNt ? (pfn_qsi)(uintptr_t)lt_pe_get_export(hNt, "NtQuerySystemInformation") : NULL;
        return fn ? fn(info_class, buf, len, ret_len) : (LONG)0xC0000002L;
    }
}

LONG lt_vm_query_info_process(HANDLE proc, ULONG info_class, PVOID buf, ULONG len, PULONG ret_len) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_query_info_proc >= 0) {
        return lt_sys_nt_query_info_proc(proc, info_class, buf, len, ret_len);
    }
#endif
    {
        typedef LONG (NTAPI *pfn_qip)(HANDLE, ULONG, PVOID, ULONG, PULONG);
        HMODULE hNt = GetModuleHandleW(L"ntdll.dll");
        pfn_qip fn = hNt ? (pfn_qip)(uintptr_t)lt_pe_get_export(hNt, "NtQueryInformationProcess") : NULL;
        return fn ? fn(proc, info_class, buf, len, ret_len) : (LONG)0xC0000002L;
    }
}

LONG lt_vm_query_info_thread(HANDLE thread, ULONG info_class, PVOID buf, ULONG len, PULONG ret_len) {
#if defined(_M_X64) || defined(__x86_64__)
    if (lt_ensure_vm_ssns() && g_lt_ssn_query_info_thr >= 0) {
        return lt_sys_nt_query_info_thr(thread, info_class, buf, len, ret_len);
    }
#endif
    {
        typedef LONG (NTAPI *pfn_qit)(HANDLE, ULONG, PVOID, ULONG, PULONG);
        HMODULE hNt = GetModuleHandleW(L"ntdll.dll");
        pfn_qit fn = hNt ? (pfn_qit)(uintptr_t)lt_pe_get_export(hNt, "NtQueryInformationThread") : NULL;
        return fn ? fn(thread, info_class, buf, len, ret_len) : (LONG)0xC0000002L;
    }
}

static uint8_t *lt_vm_alloc_spi_snapshot(ULONG *out_len) {
    ULONG buf_sz = 256u * 1024u;
    if (out_len) *out_len = 0;
    for (int attempt = 0; attempt < 5; ++attempt) {
        ULONG ret_len = 0;
        uint8_t *buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, buf_sz);
        if (!buf) return NULL;
        LONG st = lt_vm_query_system_info(5u /* SystemProcessInformation */, buf, buf_sz, &ret_len);
        if (st >= 0) {
            if (out_len) *out_len = (ret_len > 0 && ret_len <= buf_sz) ? ret_len : buf_sz;
            return buf;
        }
        HeapFree(GetProcessHeap(), 0, buf);
        if (st == (LONG)0xC0000004L /* STATUS_INFO_LENGTH_MISMATCH */) {
            buf_sz = (ret_len > buf_sz ? ret_len : buf_sz * 2u) + 65536u;
            if (buf_sz > 16u * 1024u * 1024u) return NULL;
        } else {
            return NULL;
        }
    }
    return NULL;
}

int lt_vm_enum_processes(lt_vm_proc_cb_t cb, void *ctx) {
    if (!cb) return 0;
#if defined(_M_X64) || defined(__x86_64__)
    ULONG snap_len = 0;
    uint8_t *buf = lt_vm_alloc_spi_snapshot(&snap_len);
    if (buf) {
        size_t off = 0;
        while (off + 0x60u <= snap_len) {
            uint32_t next_off = *(const uint32_t *)(buf + off);
            uint16_t name_bytes = *(const uint16_t *)(buf + off + 0x38u);
            const wchar_t *name_buf = *(const wchar_t *const *)(buf + off + 0x40u);
            DWORD pid = (DWORD)*(const ULONG_PTR *)(buf + off + 0x50u);
            DWORD ppid = (DWORD)*(const ULONG_PTR *)(buf + off + 0x58u);
            if (!cb(pid, ppid, name_buf, (size_t)(name_bytes / sizeof(wchar_t)), ctx)) {
                break;
            }
            if (next_off == 0) break;
            if (off + next_off <= off || off + next_off >= snap_len) break;
            off += next_off;
        }
        HeapFree(GetProcessHeap(), 0, buf);
        return 1;
    }
#endif
    {
        HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
        if (snap == INVALID_HANDLE_VALUE) return 0;
        PROCESSENTRY32W pe;
        memset(&pe, 0, sizeof(pe));
        pe.dwSize = sizeof(pe);
        if (Process32FirstW(snap, &pe)) {
            do {
                if (!cb(pe.th32ProcessID, pe.th32ParentProcessID, pe.szExeFile, wcslen(pe.szExeFile), ctx)) {
                    break;
                }
            } while (Process32NextW(snap, &pe));
        }
        CloseHandle(snap);
        return 1;
    }
}

int lt_vm_enum_self_threads(DWORD *out_tids, int max_count) {
    if (!out_tids || max_count <= 0) return 0;
    DWORD self_pid = GetCurrentProcessId();
#if defined(_M_X64) || defined(__x86_64__)
    ULONG snap_len = 0;
    uint8_t *buf = lt_vm_alloc_spi_snapshot(&snap_len);
    if (buf) {
        int cnt = 0;
        int matched_proc = 0;
        size_t off = 0;
        while (off + 0x100u <= snap_len) {
            uint32_t next_off = *(const uint32_t *)(buf + off);
            uint32_t num_threads = *(const uint32_t *)(buf + off + 0x04u);
            DWORD pid = (DWORD)*(const ULONG_PTR *)(buf + off + 0x50u);
            if (pid == self_pid) {
                size_t entry_end = (next_off != 0 && off + next_off <= snap_len) ? (off + next_off) : (size_t)snap_len;
                for (uint32_t t = 0; t < num_threads && cnt < max_count; ++t) {
                    size_t toff = off + 0x100u + (size_t)t * 0x50u;
                    if (toff + 0x50u > entry_end) break;
                    DWORD t_pid = (DWORD)*(const ULONG_PTR *)(buf + toff + 0x28u);
                    DWORD t_tid = (DWORD)*(const ULONG_PTR *)(buf + toff + 0x30u);
                    if (t_pid == self_pid && t_tid != 0) {
                        out_tids[cnt++] = t_tid;
                    }
                }
                matched_proc = 1;
                break;
            }
            if (next_off == 0) break;
            if (off + next_off <= off || off + next_off >= snap_len) break;
            off += next_off;
        }
        HeapFree(GetProcessHeap(), 0, buf);
        if (matched_proc && cnt > 0) {
            return cnt;
        }
    }
#endif
    {
        HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPTHREAD, 0);
        if (snap == INVALID_HANDLE_VALUE) return -1;
        THREADENTRY32 te;
        memset(&te, 0, sizeof(te));
        te.dwSize = sizeof(te);
        int cnt = 0;
        if (Thread32First(snap, &te)) {
            do {
                if (te.dwSize >= (FIELD_OFFSET(THREADENTRY32, th32OwnerProcessID) + sizeof(DWORD))
                        && te.th32OwnerProcessID == self_pid && cnt < max_count) {
                    out_tids[cnt++] = te.th32ThreadID;
                }
                te.dwSize = sizeof(te);
            } while (Thread32Next(snap, &te));
        }
        CloseHandle(snap);
        return cnt;
    }
}
