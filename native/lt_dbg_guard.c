#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <aclapi.h>
#include <stdint.h>
#include <stddef.h>
#include <string.h>

static void seal_own_process_dacl(void) {
    ACL emptyAcl;
    memset(&emptyAcl, 0, sizeof(emptyAcl));
    if (InitializeAcl(&emptyAcl, sizeof(emptyAcl), ACL_REVISION)) {
        SetSecurityInfo(
                GetCurrentProcess(),
                SE_KERNEL_OBJECT,
                DACL_SECURITY_INFORMATION | PROTECTED_DACL_SECURITY_INFORMATION,
                NULL, NULL, &emptyAcl, NULL);
    }
}

static void verify_and_reseal_own_dacl(void) {
    PACL pDacl = NULL;
    PSECURITY_DESCRIPTOR pSd = NULL;
    int needSeal = 0;
    if (GetSecurityInfo(
            GetCurrentProcess(),
            SE_KERNEL_OBJECT,
            DACL_SECURITY_INFORMATION,
            NULL, NULL, &pDacl, NULL, &pSd) == ERROR_SUCCESS) {
        if (pDacl == NULL || pDacl->AceCount != 0) {
            needSeal = 1;
        }
        if (pSd) LocalFree(pSd);
    } else {
        needSeal = 1;
    }
    if (needSeal) {
        seal_own_process_dacl();
    }
}

typedef LONG (NTAPI *pfn_NtQueryInformationProcess)(
        HANDLE, ULONG, PVOID, ULONG, PULONG);
typedef LONG (NTAPI *pfn_NtQueryVirtualMemory)(
        HANDLE, PVOID, ULONG, PVOID, SIZE_T, PSIZE_T);

typedef struct {
    USHORT Length;
    USHORT MaximumLength;
    PWSTR  Buffer;
} LT_UNICODE_STRING;

typedef struct {
    uint64_t mem_ptr;
    uint64_t low_off;
    uint64_t high_off;
    uint64_t scan_cursor;
} lt_remote_codeheap_t;

typedef struct {
    PVOID Reserved1;
    PVOID PebBaseAddress;
    PVOID Reserved2[2];
    ULONG_PTR UniqueProcessId;
    PVOID Reserved3;
} LT_PBI;

typedef struct {
    DWORD BeginAddress;
    DWORD EndAddress;
    DWORD UnwindData;
} LT_RUNTIME_FUNCTION;

typedef union {
    struct {
        BYTE CodeOffset;
        BYTE UnwindOp : 4;
        BYTE OpInfo   : 4;
    };
    USHORT FrameOffset;
} LT_UNWIND_CODE;

typedef struct {
    BYTE Version       : 3;
    BYTE Flags         : 5;
    BYTE SizeOfProlog;
    BYTE CountOfCodes;
    BYTE FrameRegister : 4;
    BYTE FrameOffset   : 4;
} LT_UNWIND_INFO_HDR;

#define LT_MAX_PROT_TIDS 64
#define LT_STATUS_FASTFAIL 0xC0000409u
#define LT_STATUS_ACCESS_VIOLATION 0xC0000005u
#define LT_STATUS_ILLEGAL_INSN 0xC000001Du
#define LT_STATUS_PRIV_INSN 0xC0000096u
#define LT_DBG_IPC_MAGIC 0x4C54495043313131ULL

#define LT_FAULT_ORIGIN_SELF            1
#define LT_FAULT_ORIGIN_WHITELISTED_IMG 2
#define LT_FAULT_ORIGIN_PRIVATE_EXEC    3
#define LT_FAULT_ORIGIN_FOREIGN_DLL     4

typedef struct {
    uint64_t magic;
    DWORD    targetPid;
    DWORD    reserved;
    uint64_t selfBase;
    uint64_t selfSize;
    uint64_t parkStub;
    uint64_t sealedProtTidsAddr;
    uint64_t fastfailMagic;
    uint64_t fastfailArmedAddr;
    uint64_t jvmBase;
    uint64_t jvmSize;
    uint64_t codeheapsAddr;
    uint64_t codeheapCountAddr;
    wchar_t  readyEvtName[128];
    wchar_t  jdkBinDir[260];
    wchar_t  lwjglDir[260];
} lt_dbg_guard_ipc_t;

static uint64_t parse_u64_dec(const wchar_t *s) {
    uint64_t v = 0;
    if (!s) return 0;
    while (*s >= L'0' && *s <= L'9') {
        v = v * 10ULL + (uint64_t)(*s++ - L'0');
    }
    return v;
}

static int read_mem(HANDLE hProc, uint64_t addr, void *buf, size_t len) {
    SIZE_T got = 0;
    if (!hProc || addr < 0x10000ULL || !buf || len == 0) return 0;
    return ReadProcessMemory(hProc, (LPCVOID)(uintptr_t)addr, buf, len, &got) && got == len;
}

static void clear_target_being_debugged(HANDLE hProc) {
    HMODULE hNt = GetModuleHandleA("ntdll.dll");
    pfn_NtQueryInformationProcess fnQip = hNt
            ? (pfn_NtQueryInformationProcess)GetProcAddress(hNt, "NtQueryInformationProcess")
            : NULL;
    LT_PBI pbi;
    ULONG retLen = 0;
    BYTE zero = 0;
    SIZE_T written = 0;
    if (!hProc || !fnQip) return;
    memset(&pbi, 0, sizeof(pbi));
    if (fnQip(hProc, 0 /* ProcessBasicInformation */, &pbi, sizeof(pbi), &retLen) == 0
            && pbi.PebBaseAddress != NULL) {
        /* PEB->BeingDebugged is at offset 0x02 on x64 Windows */
        WriteProcessMemory(hProc, (LPVOID)((uintptr_t)pbi.PebBaseAddress + 2u), &zero, 1, &written);
    }
}

static int is_protected_tid_in_target(HANDLE hProc, uint64_t protTidsAddr, DWORD tid) {
    DWORD tids[LT_MAX_PROT_TIDS];
    MEMORY_BASIC_INFORMATION mbi;
    if (!hProc || protTidsAddr < 0x10000ULL || tid == 0) return 0;
    if (VirtualQueryEx(hProc, (LPCVOID)(uintptr_t)protTidsAddr, &mbi, sizeof(mbi)) == sizeof(mbi)
            && mbi.State == MEM_COMMIT) {
        if ((mbi.Protect & 0xFFu) != PAGE_READONLY || (mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) != 0) {
            DWORD oldp = 0;
            VirtualProtectEx(hProc, (LPVOID)((uintptr_t)protTidsAddr & ~(uintptr_t)0xFFFu),
                    4096, PAGE_READONLY, &oldp);
        }
    }
    if (!read_mem(hProc, protTidsAddr, tids, sizeof(tids))) return 0;
    for (int i = 0; i < LT_MAX_PROT_TIDS; ++i) {
        if (tids[i] == tid) return 1;
    }
    return 0;
}

static int is_exec_addr(HANDLE hProc, uint64_t addr) {
    MEMORY_BASIC_INFORMATION mbi;
    if (!hProc || addr < 0x10000ULL) return 0;
    if (VirtualQueryEx(hProc, (LPCVOID)(uintptr_t)addr, &mbi, sizeof(mbi)) != sizeof(mbi)) return 0;
    if (mbi.State != MEM_COMMIT) return 0;
    DWORD p = mbi.Protect & 0xFFu;
    return p == PAGE_EXECUTE || p == PAGE_EXECUTE_READ
            || p == PAGE_EXECUTE_READWRITE || p == PAGE_EXECUTE_WRITECOPY;
}

static wchar_t lt_towlower_ascii(wchar_t c) {
    return (c >= L'A' && c <= L'Z') ? (wchar_t)(c + 32) : c;
}

static int lt_wcs_contains_ci(const wchar_t *hay, size_t hayLen, const wchar_t *needle) {
    size_t nlen;
    if (!hay || !needle || !needle[0]) return 0;
    nlen = wcslen(needle);
    if (nlen == 0 || nlen > hayLen) return 0;
    for (size_t i = 0; i + nlen <= hayLen; ++i) {
        size_t j = 0;
        while (j < nlen && lt_towlower_ascii(hay[i + j]) == lt_towlower_ascii(needle[j])) {
            j++;
        }
        if (j == nlen) return 1;
    }
    return 0;
}

static const wchar_t *lt_strip_drive_prefix(const wchar_t *path) {
    if (!path) return L"";
    if (((path[0] >= L'A' && path[0] <= L'Z') || (path[0] >= L'a' && path[0] <= L'z')) && path[1] == L':') {
        return path + 2;
    }
    return path;
}

static int is_addr_in_target_codeheap(HANDLE hProc, uint64_t codeheapsAddr, uint64_t codeheapCountAddr, uint64_t addr) {
    LONG cnt = 0;
    lt_remote_codeheap_t chs[16];
    if (!hProc || codeheapsAddr < 0x10000ULL || codeheapCountAddr < 0x10000ULL || addr < 0x10000ULL) return 0;
    if (!read_mem(hProc, codeheapCountAddr, &cnt, sizeof(cnt)) || cnt <= 0) return 0;
    if (cnt > 16) cnt = 16;
    if (!read_mem(hProc, codeheapsAddr, chs, (size_t)cnt * sizeof(lt_remote_codeheap_t))) return 0;
    for (LONG i = 0; i < cnt; ++i) {
        uint64_t lo = 0, hi = 0;
        if (chs[i].mem_ptr < 0x10000ULL) continue;
        if (!read_mem(hProc, chs[i].mem_ptr + chs[i].low_off, &lo, sizeof(lo))) continue;
        if (!read_mem(hProc, chs[i].mem_ptr + chs[i].high_off, &hi, sizeof(hi))) continue;
        if (lo >= 0x10000ULL && hi > lo && addr >= lo && addr < hi) {
            return 1;
        }
    }
    return 0;
}

static int classify_fault_origin(
        HANDLE hProc, uint64_t rip,
        uint64_t selfBase, uint64_t selfSize,
        uint64_t jvmBase, uint64_t jvmSize,
        const wchar_t *jdkDirNoDrive, const wchar_t *lwjglDirNoDrive,
        pfn_NtQueryVirtualMemory fnQvm) {
    MEMORY_BASIC_INFORMATION mbi;
    if (selfSize > 0 && rip >= selfBase && rip < (selfBase + selfSize)) {
        return LT_FAULT_ORIGIN_SELF;
    }
    if (jvmSize > 0 && rip >= jvmBase && rip < (jvmBase + jvmSize)) {
        return LT_FAULT_ORIGIN_WHITELISTED_IMG;
    }
    if (!hProc || rip < 0x10000ULL) return LT_FAULT_ORIGIN_WHITELISTED_IMG;
    if (VirtualQueryEx(hProc, (LPCVOID)(uintptr_t)rip, &mbi, sizeof(mbi)) != sizeof(mbi)) {
        return LT_FAULT_ORIGIN_WHITELISTED_IMG;
    }
    if (mbi.Type != MEM_IMAGE) {
        return LT_FAULT_ORIGIN_PRIVATE_EXEC;
    }
    if (!fnQvm) return LT_FAULT_ORIGIN_WHITELISTED_IMG;
    {
        uint8_t nameBuf[1280];
        SIZE_T retLen = 0;
        memset(nameBuf, 0, sizeof(nameBuf));
        if (fnQvm(hProc, (PVOID)(uintptr_t)rip, 2u /* MemoryMappedFilenameInformation */,
                nameBuf, sizeof(nameBuf) - sizeof(wchar_t), &retLen) != 0) {
            return LT_FAULT_ORIGIN_WHITELISTED_IMG;
        }
        LT_UNICODE_STRING *us = (LT_UNICODE_STRING *)nameBuf;
        if (!us->Buffer || us->Length < 4u) {
            return LT_FAULT_ORIGIN_WHITELISTED_IMG;
        }
        size_t chars = us->Length / sizeof(wchar_t);
        const wchar_t *path = us->Buffer;
        if (lt_wcs_contains_ci(path, chars, L"\\windows\\system32\\")
                || lt_wcs_contains_ci(path, chars, L"\\windows\\syswow64\\")
                || lt_wcs_contains_ci(path, chars, L"\\windows\\winsxs\\")) {
            return LT_FAULT_ORIGIN_WHITELISTED_IMG;
        }
        if (jdkDirNoDrive && jdkDirNoDrive[0] && lt_wcs_contains_ci(path, chars, jdkDirNoDrive)) {
            return LT_FAULT_ORIGIN_WHITELISTED_IMG;
        }
        if (lwjglDirNoDrive && lwjglDirNoDrive[0] && lt_wcs_contains_ci(path, chars, lwjglDirNoDrive)) {
            return LT_FAULT_ORIGIN_WHITELISTED_IMG;
        }
        /* Extract file basename to keep graphics/audio/CRT/LWJGL drivers whitelisted. */
        const wchar_t *base = path;
        size_t baseLen = chars;
        for (size_t k = chars; k > 0; --k) {
            if (path[k - 1] == L'\\' || path[k - 1] == L'/') {
                base = path + k;
                baseLen = chars - k;
                break;
            }
        }
        static const wchar_t *const kSafePrefixes[] = {
            L"lwjgl", L"glfw", L"openal", L"jemalloc", L"opengl32",
            L"nvoglv", L"nvwgf", L"nvapi", L"atio6axx", L"amdxc", L"ig12icd", L"ig9icd", L"ig75icd",
            L"vcruntime", L"ucrtbase", L"msvcp", L"msvcr", L"dbghelp", L"symsrv", L"vulkan-"
        };
        for (size_t pi = 0; pi < sizeof(kSafePrefixes) / sizeof(kSafePrefixes[0]); ++pi) {
            if (lt_wcs_contains_ci(base, baseLen, kSafePrefixes[pi])) {
                return LT_FAULT_ORIGIN_WHITELISTED_IMG;
            }
        }
        return LT_FAULT_ORIGIN_FOREIGN_DLL;
    }
}

static int get_image_bounds(HANDLE hProc, uint64_t addr, uint64_t *baseOut, uint64_t *endOut,
                            DWORD *pdataRvaOut, DWORD *pdataSizeOut) {
    MEMORY_BASIC_INFORMATION mbi;
    IMAGE_DOS_HEADER dos;
    IMAGE_NT_HEADERS64 nt;
    if (!hProc || addr < 0x10000ULL) return 0;
    if (VirtualQueryEx(hProc, (LPCVOID)(uintptr_t)addr, &mbi, sizeof(mbi)) != sizeof(mbi)) return 0;
    uint64_t base = (uint64_t)(uintptr_t)mbi.AllocationBase;
    if (base < 0x10000ULL) return 0;
    if (!read_mem(hProc, base, &dos, sizeof(dos)) || dos.e_magic != IMAGE_DOS_SIGNATURE) return 0;
    if (dos.e_lfanew < 0 || dos.e_lfanew > 0x4000) return 0;
    if (!read_mem(hProc, base + (uint64_t)dos.e_lfanew, &nt, sizeof(nt))
            || nt.Signature != IMAGE_NT_SIGNATURE
            || nt.OptionalHeader.Magic != IMAGE_NT_OPTIONAL_HDR64_MAGIC) {
        return 0;
    }
    *baseOut = base;
    *endOut = base + (uint64_t)nt.OptionalHeader.SizeOfImage;
    *pdataRvaOut = nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXCEPTION].VirtualAddress;
    *pdataSizeOut = nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXCEPTION].Size;
    return 1;
}

static DWORD64 *ctx_gpr_slot(CONTEXT *ctx, int reg) {
    switch (reg & 15) {
        case 0:  return &ctx->Rax;
        case 1:  return &ctx->Rcx;
        case 2:  return &ctx->Rdx;
        case 3:  return &ctx->Rbx;
        case 4:  return &ctx->Rsp;
        case 5:  return &ctx->Rbp;
        case 6:  return &ctx->Rsi;
        case 7:  return &ctx->Rdi;
        case 8:  return &ctx->R8;
        case 9:  return &ctx->R9;
        case 10: return &ctx->R10;
        case 11: return &ctx->R11;
        case 12: return &ctx->R12;
        case 13: return &ctx->R13;
        case 14: return &ctx->R14;
        case 15: return &ctx->R15;
        default: return NULL;
    }
}

static int find_runtime_fn(HANDLE hProc, uint64_t imgBase, DWORD pdataRva, DWORD pdataSize,
                           DWORD relPc, LT_RUNTIME_FUNCTION *outFn) {
    if (pdataRva == 0 || pdataSize < sizeof(LT_RUNTIME_FUNCTION)) return 0;
    DWORD count = pdataSize / (DWORD)sizeof(LT_RUNTIME_FUNCTION);
    if (count > 262144u) count = 262144u;
    DWORD lo = 0, hi = count;
    while (lo < hi) {
        DWORD mid = lo + ((hi - lo) >> 1);
        LT_RUNTIME_FUNCTION rf;
        if (!read_mem(hProc, imgBase + (uint64_t)pdataRva + (uint64_t)mid * sizeof(LT_RUNTIME_FUNCTION),
                      &rf, sizeof(rf))) {
            return 0;
        }
        if (relPc < rf.BeginAddress) {
            hi = mid;
        } else if (relPc >= rf.EndAddress) {
            lo = mid + 1;
        } else {
            *outFn = rf;
            return 1;
        }
    }
    return 0;
}

/* Standard Windows x64 .pdata UNWIND_INFO single-frame unwinder operating on target process memory. */
static int unwind_one_x64_frame(HANDLE hProc, CONTEXT *ctx) {
    uint64_t imgBase = 0, imgEnd = 0;
    DWORD pdataRva = 0, pdataSize = 0;
    if (!get_image_bounds(hProc, ctx->Rip, &imgBase, &imgEnd, &pdataRva, &pdataSize)) {
        return 0;
    }
    DWORD relPc = (DWORD)(ctx->Rip - imgBase);
    LT_RUNTIME_FUNCTION rf;
    if (!find_runtime_fn(hProc, imgBase, pdataRva, pdataSize, relPc, &rf)) {
        /* Leaf function: return address is at [Rsp] */
        uint64_t retIp = 0;
        if (!read_mem(hProc, ctx->Rsp, &retIp, 8) || !is_exec_addr(hProc, retIp)) return 0;
        ctx->Rip = retIp;
        ctx->Rsp += 8u;
        return 1;
    }

    int chainDepth = 0;
    DWORD curRelOff = relPc - rf.BeginAddress;
    DWORD unwindRva = rf.UnwindData;
    int machFramePopped = 0;

    while (chainDepth++ < 8) {
        LT_UNWIND_INFO_HDR hdr;
        if (!read_mem(hProc, imgBase + (uint64_t)unwindRva, &hdr, sizeof(hdr))) return 0;
        if (hdr.Version != 1 && hdr.Version != 2) return 0;

        LT_UNWIND_CODE codes[256];
        if (hdr.CountOfCodes > 0) {
            if (!read_mem(hProc, imgBase + (uint64_t)unwindRva + sizeof(hdr),
                          codes, (size_t)hdr.CountOfCodes * sizeof(LT_UNWIND_CODE))) {
                return 0;
            }
        }

        uint64_t frameBase = ctx->Rsp;
        if (hdr.FrameRegister != 0) {
            DWORD64 *fslot = ctx_gpr_slot(ctx, hdr.FrameRegister);
            if (!fslot) return 0;
            frameBase = *fslot - (uint64_t)hdr.FrameOffset * 16ULL;
        }

        int i = 0;
        while (i < (int)hdr.CountOfCodes) {
            BYTE op = codes[i].UnwindOp;
            BYTE info = codes[i].OpInfo;
            BYTE off = codes[i].CodeOffset;
            int active = (chainDepth > 1) || (curRelOff >= off);

            switch (op) {
                case 0: /* UWOP_PUSH_NONVOL */
                    if (active) {
                        uint64_t val = 0;
                        DWORD64 *slot = ctx_gpr_slot(ctx, info);
                        if (!slot || !read_mem(hProc, ctx->Rsp, &val, 8)) return 0;
                        *slot = val;
                        ctx->Rsp += 8u;
                    }
                    i += 1;
                    break;
                case 1: /* UWOP_ALLOC_LARGE */
                    if (info == 0) {
                        if (i + 1 >= (int)hdr.CountOfCodes) return 0;
                        if (active) ctx->Rsp += (uint64_t)codes[i + 1].FrameOffset * 8ULL;
                        i += 2;
                    } else {
                        if (i + 2 >= (int)hdr.CountOfCodes) return 0;
                        if (active) {
                            uint32_t sz = (uint32_t)codes[i + 1].FrameOffset
                                    | ((uint32_t)codes[i + 2].FrameOffset << 16);
                            ctx->Rsp += (uint64_t)sz;
                        }
                        i += 3;
                    }
                    break;
                case 2: /* UWOP_ALLOC_SMALL */
                    if (active) ctx->Rsp += (uint64_t)(info * 8u + 8u);
                    i += 1;
                    break;
                case 3: /* UWOP_SET_FPREG */
                    if (active && hdr.FrameRegister != 0) {
                        ctx->Rsp = frameBase;
                    }
                    i += 1;
                    break;
                case 4: /* UWOP_SAVE_NONVOL */
                    if (i + 1 >= (int)hdr.CountOfCodes) return 0;
                    if (active) {
                        uint64_t val = 0;
                        DWORD64 *slot = ctx_gpr_slot(ctx, info);
                        uint64_t addr = frameBase + (uint64_t)codes[i + 1].FrameOffset * 8ULL;
                        if (!slot || !read_mem(hProc, addr, &val, 8)) return 0;
                        *slot = val;
                    }
                    i += 2;
                    break;
                case 5: /* UWOP_SAVE_NONVOL_FAR */
                    if (i + 2 >= (int)hdr.CountOfCodes) return 0;
                    if (active) {
                        uint64_t val = 0;
                        DWORD64 *slot = ctx_gpr_slot(ctx, info);
                        uint32_t disp = (uint32_t)codes[i + 1].FrameOffset
                                | ((uint32_t)codes[i + 2].FrameOffset << 16);
                        if (!slot || !read_mem(hProc, frameBase + (uint64_t)disp, &val, 8)) return 0;
                        *slot = val;
                    }
                    i += 3;
                    break;
                case 6: /* UWOP_EPILOG (v2) */
                    i += 1;
                    break;
                case 8: /* UWOP_SAVE_XMM128 */
                    i += 2;
                    break;
                case 9: /* UWOP_SAVE_XMM128_FAR */
                    i += 3;
                    break;
                case 10: /* UWOP_PUSH_MACHFRAME */
                    if (active) {
                        uint64_t base = ctx->Rsp + (info ? 8ULL : 0ULL);
                        uint64_t rip = 0, rsp = 0;
                        if (!read_mem(hProc, base, &rip, 8) || !read_mem(hProc, base + 24ULL, &rsp, 8)) return 0;
                        ctx->Rip = rip;
                        ctx->Rsp = rsp;
                        machFramePopped = 1;
                    }
                    i += 1;
                    break;
                default:
                    return 0;
            }
        }

        if ((hdr.Flags & 0x04u) != 0) { /* UNW_FLAG_CHAININFO */
            size_t paddedCodes = ((size_t)hdr.CountOfCodes + 1u) & ~(size_t)1u;
            uint64_t chainAddr = imgBase + (uint64_t)unwindRva + sizeof(hdr) + paddedCodes * sizeof(LT_UNWIND_CODE);
            LT_RUNTIME_FUNCTION chainRf;
            if (!read_mem(hProc, chainAddr, &chainRf, sizeof(chainRf))) return 0;
            unwindRva = chainRf.UnwindData;
            continue;
        }
        break;
    }

    if (!machFramePopped) {
        uint64_t retIp = 0;
        if (!read_mem(hProc, ctx->Rsp, &retIp, 8) || !is_exec_addr(hProc, retIp)) return 0;
        ctx->Rip = retIp;
        ctx->Rsp += 8u;
    }
    return 1;
}

static int recover_critical_thread(HANDLE hProc, CONTEXT *ctx) {
    uint64_t faultBase = 0, faultEnd = 0;
    DWORD pRva = 0, pSz = 0;
    int hasImage = get_image_bounds(hProc, ctx->Rip, &faultBase, &faultEnd, &pRva, &pSz);
    if (hasImage) {
        CONTEXT work = *ctx;
        for (int depth = 0; depth < 12; ++depth) {
            if (!unwind_one_x64_frame(hProc, &work)) break;
            if (work.Rip < faultBase || work.Rip >= faultEnd) {
                work.Rax = 0;
                *ctx = work;
                return 1;
            }
        }
    }
    /* Fallback for manually-mapped / shellcode stubs without .pdata:
       if [Rsp] holds a valid executable return address outside the faulting page, simulate ret. */
    uint64_t faultPage = ctx->Rip & ~0xFFFULL;
    uint64_t topRet = 0;
    if (read_mem(hProc, ctx->Rsp, &topRet, 8)
            && is_exec_addr(hProc, topRet)
            && (topRet & ~0xFFFULL) != faultPage) {
        ctx->Rip = topRet;
        ctx->Rsp += 8u;
        ctx->Rax = 0;
        return 1;
    }
    /* Last resort: advance past 2-byte `int 0x29` (CD 29) */
    BYTE insn[2] = { 0, 0 };
    if (read_mem(hProc, ctx->Rip, insn, 2) && insn[0] == 0xCD && insn[1] == 0x29) {
        ctx->Rip += 2u;
        ctx->Rax = 0;
        return 1;
    }
    return 0;
}

int WINAPI WinMain(HINSTANCE hInst, HINSTANCE hPrev, LPSTR lpCmdLine, int nCmdShow) {
    (void)hInst; (void)hPrev; (void)lpCmdLine; (void)nCmdShow;
    int argc = 0;
    LPWSTR cmd = GetCommandLineW();
    wchar_t *argv[10];
    if (!cmd) return 1;

    /* Simple whitespace tokenizer avoiding shell32 CommandLineToArgvW dependency */
    wchar_t buf[1024];
    size_t clen = 0;
    while (cmd[clen] && clen + 1 < 1024) {
        buf[clen] = cmd[clen];
        clen++;
    }
    buf[clen] = L'\0';
    wchar_t *p = buf;
    while (*p && argc < 10) {
        while (*p == L' ' || *p == L'\t') p++;
        if (!*p) break;
        if (*p == L'"') {
            p++;
            argv[argc++] = p;
            while (*p && *p != L'"') p++;
            if (*p == L'"') *p++ = L'\0';
        } else {
            argv[argc++] = p;
            while (*p && *p != L' ' && *p != L'\t') p++;
            if (*p) *p++ = L'\0';
        }
    }
    if (argc < 2) return 2;

    HANDLE hMap = (HANDLE)(uintptr_t)parse_u64_dec(argv[1]);
    if (hMap == NULL || hMap == INVALID_HANDLE_VALUE) return 2;

    lt_dbg_guard_ipc_t cfg;
    memset(&cfg, 0, sizeof(cfg));
    {
        void *view = MapViewOfFile(hMap, FILE_MAP_READ | FILE_MAP_WRITE, 0, 0, sizeof(lt_dbg_guard_ipc_t));
        if (!view) {
            CloseHandle(hMap);
            return 2;
        }
        memcpy(&cfg, view, sizeof(cfg));
        SecureZeroMemory(view, sizeof(lt_dbg_guard_ipc_t));
        UnmapViewOfFile(view);
        CloseHandle(hMap);
    }
    if (cfg.magic != LT_DBG_IPC_MAGIC) {
        SecureZeroMemory(&cfg, sizeof(cfg));
        return 2;
    }
    cfg.readyEvtName[127] = L'\0';

    DWORD targetPid = cfg.targetPid;
    uint64_t selfBase = cfg.selfBase;
    uint64_t selfSize = cfg.selfSize;
    uint64_t parkStub = cfg.parkStub;
    uint64_t protTidsAddr = cfg.sealedProtTidsAddr;
    wchar_t readyEvtName[128];
    memcpy(readyEvtName, cfg.readyEvtName, sizeof(readyEvtName));
    uint64_t fastfailMagic = cfg.fastfailMagic;
    uint64_t fastfailArmedAddr = cfg.fastfailArmedAddr;
    uint64_t jvmBase = cfg.jvmBase;
    uint64_t jvmSize = cfg.jvmSize;
    uint64_t codeheapsAddr = cfg.codeheapsAddr;
    uint64_t codeheapCountAddr = cfg.codeheapCountAddr;
    wchar_t jdkBinDir[260];
    wchar_t lwjglDir[260];
    memcpy(jdkBinDir, cfg.jdkBinDir, sizeof(jdkBinDir));
    memcpy(lwjglDir, cfg.lwjglDir, sizeof(lwjglDir));
    jdkBinDir[259] = L'\0';
    lwjglDir[259] = L'\0';
    const wchar_t *jdkDirNoDrive = lt_strip_drive_prefix(jdkBinDir);
    const wchar_t *lwjglDirNoDrive = lt_strip_drive_prefix(lwjglDir);
    HMODULE hNtLocal = GetModuleHandleA("ntdll.dll");
    pfn_NtQueryVirtualMemory fnQvm = hNtLocal
            ? (pfn_NtQueryVirtualMemory)GetProcAddress(hNtLocal, "NtQueryVirtualMemory")
            : NULL;
    SecureZeroMemory(&cfg, sizeof(cfg));

    if (targetPid == 0 || targetPid == GetCurrentProcessId()) return 3;

    /* Seal our OWN process DACL to 0-ACE so non-elevated external processes cannot kill us
       before sending int 0x29 to Minecraft. */
    seal_own_process_dacl();

    /* Attach BEFORE target seals its 0-ACE Process DACL */
    if (!DebugActiveProcess(targetPid)) {
        HANDLE hEv = OpenEventW(EVENT_MODIFY_STATE, FALSE, readyEvtName);
        if (hEv) { SetEvent(hEv); CloseHandle(hEv); }
        return 4;
    }
    /* CRITICAL: never kill Minecraft if this helper exits unexpectedly */
    DebugSetProcessKillOnExit(FALSE);

    int ownsHProc = 0;
    HANDLE hProc = OpenProcess(
            PROCESS_VM_READ | PROCESS_VM_WRITE | PROCESS_VM_OPERATION | PROCESS_QUERY_INFORMATION | SYNCHRONIZE,
            FALSE, targetPid);
    if (hProc) {
        ownsHProc = 1;
        clear_target_being_debugged(hProc);
    }

    HANDLE hEv = OpenEventW(EVENT_MODIFY_STATE, FALSE, readyEvtName);
    if (hEv) {
        SetEvent(hEv);
        CloseHandle(hEv);
    }

    int seenInitialBp = 0;
    DWORD lastFastfailTid = 0;
    ULONGLONG lastFastfailMs = 0;
    uint64_t lastFastfailPage = 0;
    ULONGLONG lastDaclCheckMs = GetTickCount64();

    DEBUG_EVENT ev;
    for (;;) {
        ULONGLONG nowMs = GetTickCount64();
        if (nowMs - lastDaclCheckMs >= 2500ULL) {
            lastDaclCheckMs = nowMs;
            verify_and_reseal_own_dacl();
        }
        if (!WaitForDebugEvent(&ev, 2500)) {
            if (GetLastError() == ERROR_SEM_TIMEOUT) {
                if (hProc && WaitForSingleObject(hProc, 0) != WAIT_TIMEOUT) {
                    goto done;
                }
                lastDaclCheckMs = GetTickCount64();
                verify_and_reseal_own_dacl();
                continue;
            }
            break;
        }
        DWORD contStatus = DBG_CONTINUE;
        switch (ev.dwDebugEventCode) {
            case CREATE_PROCESS_DEBUG_EVENT:
                if (ev.u.CreateProcessInfo.hFile) {
                    CloseHandle(ev.u.CreateProcessInfo.hFile);
                }
                if (!hProc && ev.u.CreateProcessInfo.hProcess) {
                    hProc = ev.u.CreateProcessInfo.hProcess;
                }
                if (hProc) clear_target_being_debugged(hProc);
                break;

            case LOAD_DLL_DEBUG_EVENT:
                if (ev.u.LoadDll.hFile) {
                    CloseHandle(ev.u.LoadDll.hFile);
                }
                break;

            case EXIT_PROCESS_DEBUG_EVENT:
                ContinueDebugEvent(ev.dwProcessId, ev.dwThreadId, DBG_CONTINUE);
                goto done;

            case EXCEPTION_DEBUG_EVENT: {
                DWORD code = ev.u.Exception.ExceptionRecord.ExceptionCode;
                uint64_t exAddr = (uint64_t)(uintptr_t)ev.u.Exception.ExceptionRecord.ExceptionAddress;

                if (code == EXCEPTION_BREAKPOINT) {
                    if (!seenInitialBp) {
                        seenInitialBp = 1;
                        if (hProc) clear_target_being_debugged(hProc);
                        contStatus = DBG_CONTINUE;
                    } else {
                        contStatus = DBG_EXCEPTION_NOT_HANDLED;
                    }
                    break;
                }

                /* Neutralize hostile hardware breakpoints (DR0-DR3) targeting our own DLL .text. */
                if (code == EXCEPTION_SINGLE_STEP
                        && selfSize > 0 && exAddr >= selfBase && exAddr < (selfBase + selfSize)) {
                    HANDLE hThr = OpenThread(THREAD_GET_CONTEXT | THREAD_SET_CONTEXT, FALSE, ev.dwThreadId);
                    if (hThr) {
                        CONTEXT dctx;
                        memset(&dctx, 0, sizeof(dctx));
                        dctx.ContextFlags = CONTEXT_DEBUG_REGISTERS;
                        if (GetThreadContext(hThr, &dctx) && (dctx.Dr7 & 0xFFULL) != 0ULL) {
                            dctx.Dr0 = 0;
                            dctx.Dr1 = 0;
                            dctx.Dr2 = 0;
                            dctx.Dr3 = 0;
                            dctx.Dr6 = 0;
                            dctx.Dr7 = 0;
                            if (SetThreadContext(hThr, &dctx)) {
                                CloseHandle(hThr);
                                contStatus = DBG_CONTINUE;
                                break;
                            }
                        }
                        CloseHandle(hThr);
                    }
                    contStatus = DBG_EXCEPTION_NOT_HANDLED;
                    break;
                }

                int isFollowupUd2 = (code == STATUS_ILLEGAL_INSTRUCTION
                        && ev.dwThreadId == lastFastfailTid
                        && (exAddr & ~0xFFFULL) == lastFastfailPage
                        && (GetTickCount64() - lastFastfailMs) < 100ULL);

                if (code == LT_STATUS_FASTFAIL || isFollowupUd2) {
                    HANDLE hThr = OpenThread(
                            THREAD_GET_CONTEXT | THREAD_SET_CONTEXT | THREAD_QUERY_INFORMATION,
                            FALSE, ev.dwThreadId);
                    if (hThr) {
                        CONTEXT ctx;
                        memset(&ctx, 0, sizeof(ctx));
                        ctx.ContextFlags = CONTEXT_FULL;
                        if (GetThreadContext(hThr, &ctx)) {
                            /* Preserve our own transcen-vitals.dll anti-tamper fastfail ONLY when
                               RIP is inside self image AND (if magic armed) both R11 and armed-slot
                               authenticate the one-time boot secret — blocks jumping to our own
                               int 0x29 gadget from foreign code! */
                            if (selfSize > 0 && exAddr >= selfBase && exAddr < (selfBase + selfSize)) {
                                int authOk = 1;
                                if (fastfailMagic != 0ULL && fastfailArmedAddr >= 0x10000ULL) {
                                    uint64_t armedVal = 0;
                                    uint64_t wantR11 = fastfailMagic ^ 0x5A3C96F0A1B2C3D4ULL;
                                    uint64_t wantArmed = fastfailMagic ^ (uint64_t)ev.dwThreadId ^ 0x9E3779B97F4A7C15ULL;
                                    authOk = (ctx.R11 == wantR11)
                                            && read_mem(hProc, fastfailArmedAddr, &armedVal, sizeof(armedVal))
                                            && (armedVal == wantArmed);
                                }
                                if (authOk) {
                                    CloseHandle(hThr);
                                    contStatus = DBG_EXCEPTION_NOT_HANDLED;
                                    break;
                                }
                            }
                            int critical = is_protected_tid_in_target(hProc, protTidsAddr, ev.dwThreadId);
                            int handled = 0;
                            if (critical) {
                                handled = recover_critical_thread(hProc, &ctx);
                            }
                            if (!handled && parkStub >= 0x10000ULL) {
                                /* Foreign background thread: park silently in SleepEx(INFINITE) */
                                ctx.Rsp = (ctx.Rsp & ~0xFULL) - 0x28ULL;
                                ctx.Rip = parkStub;
                                handled = 1;
                            }
                            if (handled && SetThreadContext(hThr, &ctx)) {
                                lastFastfailTid = ev.dwThreadId;
                                lastFastfailMs = GetTickCount64();
                                lastFastfailPage = exAddr & ~0xFFFULL;
                                contStatus = DBG_CONTINUE;
                            } else {
                                contStatus = DBG_EXCEPTION_NOT_HANDLED;
                            }
                        } else {
                            contStatus = DBG_EXCEPTION_NOT_HANDLED;
                        }
                        CloseHandle(hThr);
                    } else {
                        contStatus = DBG_EXCEPTION_NOT_HANDLED;
                    }
                    break;
                }

                /* Recover protected critical threads from foreign-induced illegal/privileged instructions
                   (ud2/hlt/cli) or intentional low-address null-page writes inside foreign non-whitelisted DLLs.
                   Never intercepts HotSpot CodeCache implicit NPEs, safepoint polls, or system/JDK/LWJGL frames. */
                if (code == LT_STATUS_ILLEGAL_INSN || code == LT_STATUS_PRIV_INSN) {
                    int origin = classify_fault_origin(
                            hProc, exAddr, selfBase, selfSize, jvmBase, jvmSize,
                            jdkDirNoDrive, lwjglDirNoDrive, fnQvm);
                    int foreignTrap = (origin == LT_FAULT_ORIGIN_FOREIGN_DLL)
                            || (origin == LT_FAULT_ORIGIN_PRIVATE_EXEC
                                && !is_addr_in_target_codeheap(hProc, codeheapsAddr, codeheapCountAddr, exAddr));
                    if (foreignTrap && is_protected_tid_in_target(hProc, protTidsAddr, ev.dwThreadId)) {
                        HANDLE hThr = OpenThread(
                                THREAD_GET_CONTEXT | THREAD_SET_CONTEXT | THREAD_QUERY_INFORMATION,
                                FALSE, ev.dwThreadId);
                        if (hThr) {
                            CONTEXT ctx;
                            memset(&ctx, 0, sizeof(ctx));
                            ctx.ContextFlags = CONTEXT_FULL;
                            if (GetThreadContext(hThr, &ctx)) {
                                int handled = recover_critical_thread(hProc, &ctx);
                                if (!handled) {
                                    BYTE opb[2] = { 0, 0 };
                                    if (read_mem(hProc, ctx.Rip, opb, 2)) {
                                        if (opb[0] == 0x0F && opb[1] == 0x0B) {
                                            ctx.Rip += 2u;
                                            ctx.Rax = 0;
                                            handled = 1;
                                        } else if (opb[0] == 0xF4 || opb[0] == 0xFA) {
                                            ctx.Rip += 1u;
                                            ctx.Rax = 0;
                                            handled = 1;
                                        }
                                    }
                                }
                                if (handled && SetThreadContext(hThr, &ctx)) {
                                    contStatus = DBG_CONTINUE;
                                    CloseHandle(hThr);
                                    break;
                                }
                            }
                            CloseHandle(hThr);
                        }
                    }
                    contStatus = DBG_EXCEPTION_NOT_HANDLED;
                    break;
                }

                if (code == LT_STATUS_ACCESS_VIOLATION
                        && ev.u.Exception.ExceptionRecord.NumberParameters >= 2
                        && ev.u.Exception.ExceptionRecord.ExceptionInformation[0] == 1
                        && (uint64_t)ev.u.Exception.ExceptionRecord.ExceptionInformation[1] < 0x10000ULL) {
                    int origin = classify_fault_origin(
                            hProc, exAddr, selfBase, selfSize, jvmBase, jvmSize,
                            jdkDirNoDrive, lwjglDirNoDrive, fnQvm);
                    if (origin == LT_FAULT_ORIGIN_FOREIGN_DLL
                            && is_protected_tid_in_target(hProc, protTidsAddr, ev.dwThreadId)) {
                        HANDLE hThr = OpenThread(
                                THREAD_GET_CONTEXT | THREAD_SET_CONTEXT | THREAD_QUERY_INFORMATION,
                                FALSE, ev.dwThreadId);
                        if (hThr) {
                            CONTEXT ctx;
                            memset(&ctx, 0, sizeof(ctx));
                            ctx.ContextFlags = CONTEXT_FULL;
                            if (GetThreadContext(hThr, &ctx)
                                    && recover_critical_thread(hProc, &ctx)
                                    && SetThreadContext(hThr, &ctx)) {
                                contStatus = DBG_CONTINUE;
                                CloseHandle(hThr);
                                break;
                            }
                            CloseHandle(hThr);
                        }
                    }
                    contStatus = DBG_EXCEPTION_NOT_HANDLED;
                    break;
                }

                /* Fast-path: hand all JVM implicit NPEs / safepoints / SEH back immediately */
                contStatus = DBG_EXCEPTION_NOT_HANDLED;
                break;
            }

            default:
                contStatus = DBG_CONTINUE;
                break;
        }
        ContinueDebugEvent(ev.dwProcessId, ev.dwThreadId, contStatus);
    }

done:
    if (ownsHProc && hProc) CloseHandle(hProc);
    return 0;
}
