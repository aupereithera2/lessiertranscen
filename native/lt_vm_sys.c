#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <stdint.h>
#include <string.h>
#include "lt_vm_sys.h"

int32_t g_lt_ssn_alloc = -1;
int32_t g_lt_ssn_protect = -1;
int32_t g_lt_ssn_free = -1;
int32_t g_lt_ssn_create_thread = -1;
static volatile LONG g_lt_vm_state = 0; /* 0=uninit, 1=init, 2=ready, -1=failed */
static volatile LONG g_lt_ct_state = 0; /* 0=uninit, 1=init, 2=ready, -1=failed */

typedef LONG (NTAPI *pfn_nt_alloc)(HANDLE, PVOID *, ULONG_PTR, PSIZE_T, ULONG, ULONG);
typedef LONG (NTAPI *pfn_nt_protect)(HANDLE, PVOID *, PSIZE_T, ULONG, PULONG);
typedef LONG (NTAPI *pfn_nt_free)(HANDLE, PVOID *, PSIZE_T, ULONG);

extern LONG NTAPI lt_sys_nt_alloc(
        HANDLE proc, PVOID *base, ULONG_PTR zero_bits, PSIZE_T size, ULONG alloc_type, ULONG protect);
extern LONG NTAPI lt_sys_nt_protect(
        HANDLE proc, PVOID *base, PSIZE_T size, ULONG new_protect, PULONG old_protect);
extern LONG NTAPI lt_sys_nt_free(
        HANDLE proc, PVOID *base, PSIZE_T size, ULONG free_type);
extern LONG NTAPI lt_sys_nt_create_thread_ex(
        PHANDLE thread_handle, ACCESS_MASK access, PVOID obj_attr, HANDLE proc,
        PVOID start, PVOID arg, ULONG create_flags, SIZE_T zero_bits,
        SIZE_T stack_size, SIZE_T max_stack_size, PVOID attr_list);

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
    ".globl lt_sys_nt_create_thread_ex\n"
    "lt_sys_nt_create_thread_ex:\n"
    "    movq %rcx, %r10\n"
    "    movl g_lt_ssn_create_thread(%rip), %eax\n"
    "    syscall\n"
    "    ret\n"
);
#endif

static int32_t lt_parse_ssn(const uint8_t *p) {
    if (!p) return -1;
    if (p[0] == 0x4Cu && p[1] == 0x8Bu && p[2] == 0xD1u && p[3] == 0xB8u) {
        int32_t ssn = 0;
        memcpy(&ssn, p + 4, 4);
        return ssn >= 0 ? ssn : -1;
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
            if (!fn_off || fn_off + 16u > pe_len) return -1;
            return lt_parse_ssn(pe + fn_off);
        }
    }
    return -1;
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

    int32_t s_alloc = -1, s_prot = -1, s_free = -1;
    HMODULE h_nt = GetModuleHandleW(L"ntdll.dll");
    if (h_nt) {
        s_alloc = lt_parse_ssn((const uint8_t *)GetProcAddress(h_nt, "NtAllocateVirtualMemory"));
        s_prot = lt_parse_ssn((const uint8_t *)GetProcAddress(h_nt, "NtProtectVirtualMemory"));
        s_free = lt_parse_ssn((const uint8_t *)GetProcAddress(h_nt, "NtFreeVirtualMemory"));
    }

    if (s_alloc < 0 || s_prot < 0 || s_free < 0) {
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
                        }
                        HeapFree(GetProcessHeap(), 0, buf);
                    }
                }
                CloseHandle(h);
            }
        }
    }

    if (s_alloc >= 0 && s_prot >= 0 && s_free >= 0) {
        g_lt_ssn_alloc = s_alloc;
        g_lt_ssn_protect = s_prot;
        g_lt_ssn_free = s_free;
        MemoryBarrier();
        InterlockedExchange(&g_lt_vm_state, 2);
        return 1;
    }

    InterlockedExchange(&g_lt_vm_state, -1);
    return 0;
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
        s_ct = lt_parse_ssn((const uint8_t *)GetProcAddress(h_nt, "NtCreateThreadEx"));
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
