#ifndef LESSIER_DLL_UNHOOK_H
#define LESSIER_DLL_UNHOOK_H

#include <windows.h>
#include <tlhelp32.h>
#include <stdint.h>
#include <string.h>
#include "MinHook.h"
#include "lt_vm_sys.h"

/*
 * Whitelisted system/runtime DLL .text unhook & anti-rehook gate for AllReturn.
 *
 * Uses direct-syscall disk PE reads (lt_read_file_direct_syscall) + PE .reloc rebasing
 * to atomically restore foreign inline hooks across ntdll.dll, kernel32.dll, kernelbase.dll,
 * jvm.dll, java.dll, and instrument.dll while preserving own MinHook targets (MH_IsOwnHookTarget).
 *
 * Simultaneously arms a stack-verified write-gate in NtProtectVirtualMemory / NtWriteVirtualMemory
 * so foreign native watchdogs (e.g. 15ms VirtualProtect+memcpy loops) receive STATUS_ACCESS_DENIED
 * instead of re-installing hooks, with a secondary direct-syscall drift patrol that suspends
 * pure-foreign native writer threads if any prologue is modified bypassing ntdll.
 */

#define LT_DU_MAX_EXEC_RANGES 32
#define LT_DU_MAX_MODS        12
#define LT_DU_MAX_WATCH       256

typedef struct {
    uintptr_t base;
    size_t    size;
} lt_du_range_t;

typedef struct {
    uintptr_t target;
    uint8_t   clean[16];
    uint8_t   len;
    uint8_t   is_hotpatch;
    uint8_t   clean_above[5];
} lt_du_watch_t;

typedef struct {
    volatile LONG lock;
    volatile LONG initialized;
    volatile LONG exec_range_count;
    lt_du_range_t exec_ranges[LT_DU_MAX_EXEC_RANGES];

    volatile LONG mod_count;
    lt_du_range_t mods[LT_DU_MAX_MODS];

    volatile LONG watch_count;
    lt_du_watch_t watch[LT_DU_MAX_WATCH];

    volatile LONG64 total_restored;
    volatile LONG64 total_drift_heals;
    volatile LONG64 total_denied_writes;
    volatile LONG64 total_suspended_writers;
    volatile LONG64 last_suspend_ms;
    volatile LONG64 total_write_faults;
    volatile DWORD write_tid;
    volatile uintptr_t write_recover_rip;
    volatile LONG veh_registered;
} lt_dll_unhook_state_t;

static lt_dll_unhook_state_t g_dll_unhook;

#define LT_DU_RO_MAGIC 0x4C544455524F3131ULL
#define LT_DU_RO_ALLOC_SIZE (3u * 4096u)

typedef struct {
    uint64_t      magic;
    LONG          watch_count;
    LONG          mod_count;
    lt_du_range_t mods[LT_DU_MAX_MODS];
    lt_du_watch_t watch[LT_DU_MAX_WATCH];
} lt_du_ro_mirror_t;

static lt_du_ro_mirror_t *volatile g_du_ro_mirror = NULL;
static volatile LONG g_du_ro_busy = 0;

static void lt_du_sync_ro_mirror_locked(void) {
    lt_du_ro_mirror_t *m = g_du_ro_mirror;
    DWORD oldp = 0, tmp = 0;
    int first = 0;
    InterlockedExchange(&g_du_ro_busy, 1);
    if (!m) {
        m = (lt_du_ro_mirror_t *)lt_vm_alloc(NULL, LT_DU_RO_ALLOC_SIZE, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
        if (!m) {
            InterlockedExchange(&g_du_ro_busy, 0);
            return;
        }
        memset(m, 0, LT_DU_RO_ALLOC_SIZE);
        first = 1;
    } else if (!lt_vm_protect(m, LT_DU_RO_ALLOC_SIZE, PAGE_READWRITE, &oldp)) {
        InterlockedExchange(&g_du_ro_busy, 0);
        return;
    }
    m->watch_count = g_dll_unhook.watch_count;
    m->mod_count = g_dll_unhook.mod_count;
    if (m->mod_count > LT_DU_MAX_MODS) m->mod_count = LT_DU_MAX_MODS;
    if (m->watch_count > LT_DU_MAX_WATCH) m->watch_count = LT_DU_MAX_WATCH;
    if (m->mod_count > 0) {
        memcpy(m->mods, g_dll_unhook.mods, (size_t)m->mod_count * sizeof(lt_du_range_t));
    }
    if (m->watch_count > 0) {
        memcpy(m->watch, g_dll_unhook.watch, (size_t)m->watch_count * sizeof(lt_du_watch_t));
    }
    m->magic = LT_DU_RO_MAGIC;
    MemoryBarrier();
    lt_vm_protect(m, LT_DU_RO_ALLOC_SIZE, PAGE_READONLY, &tmp);
    g_du_ro_mirror = m;
    InterlockedExchange(&g_du_ro_busy, 0);
    if (first) {
        lt_veh_register_ro_range((uintptr_t)m, LT_DU_RO_ALLOC_SIZE, &g_du_ro_busy);
    }
}

static int lt_dll_unhook_is_exec_range(const void *addr, size_t size);
static int lt_du_is_whitelisted_mod_addr(const void *addr);
static void lt_dll_unhook_suspend_foreign_writers(void);

static void __attribute__((noreturn, noinline)) lt_du_park_foreign_writer_thread(void) {
    for (;;) {
        Sleep(60000);
    }
}

/* Minimal x64 instruction-length decoder for common memory-write instructions
 * (mov/xchg/cmpxchg/stos/movs with optional prefixes, REX, ModRM/SIB/disp/imm).
 * Returns instruction length in bytes (1..15) or 0 if unrecognized. */
static int lt_du_decode_write_insn_len(const uint8_t *p, int *out_is_rep_string) {
    int i = 0;
    int has_66 = 0;
    int has_rex = 0;
    int rex_w = 0;
    int has_rep = 0;
    if (out_is_rep_string) *out_is_rep_string = 0;
    while (i < 6) {
        uint8_t b = p[i];
        if (b == 0x66) { has_66 = 1; i++; }
        else if (b == 0xF2 || b == 0xF3) { has_rep = 1; i++; }
        else if (b == 0xF0 || b == 0x2E || b == 0x3E || b == 0x26 || b == 0x36 || b == 0x64 || b == 0x65 || b == 0x67) { i++; }
        else break;
    }
    if (i < 15 && (p[i] & 0xF0) == 0x40) {
        has_rex = 1;
        rex_w = (p[i] & 0x08) != 0;
        i++;
    }
    if (i >= 15) return 0;
    uint8_t op = p[i++];
    /* String store/move: movsb(A4), movsw/d/q(A5), stosb(AA), stosw/d/q(AB) */
    if (op == 0xA4 || op == 0xA5 || op == 0xAA || op == 0xAB) {
        if (has_rep && out_is_rep_string) *out_is_rep_string = 1;
        return i;
    }
    int imm_bytes = 0;
    int has_modrm = 0;
    if (op == 0x88 || op == 0x89 || op == 0x86 || op == 0x87) {
        /* mov r/m, r ; xchg r/m, r */
        has_modrm = 1;
    } else if (op == 0xC6) {
        /* mov r/m8, imm8 */
        has_modrm = 1;
        imm_bytes = 1;
    } else if (op == 0xC7) {
        /* mov r/m16/32/64, imm16/32 */
        has_modrm = 1;
        imm_bytes = (has_66 && !rex_w) ? 2 : 4;
    } else if (op == 0x0F && i < 15) {
        uint8_t op2 = p[i++];
        if (op2 == 0xB0 || op2 == 0xB1 || op2 == 0xC0 || op2 == 0xC1 || op2 == 0xC7
                || op2 == 0x11 || op2 == 0x29 || op2 == 0x7F || op2 == 0xD6 || op2 == 0xE7) {
            /* cmpxchg, xadd, cmpxchg8b/16b, movups/movaps/movdqu/movdqa/movq/movntdq store */
            has_modrm = 1;
        } else {
            return 0;
        }
    } else {
        (void)has_rex;
        return 0;
    }
    if (has_modrm) {
        if (i >= 15) return 0;
        uint8_t modrm = p[i++];
        uint8_t mod = (modrm >> 6) & 3;
        uint8_t rm = modrm & 7;
        if (mod != 3) {
            if (rm == 4) {
                if (i >= 15) return 0;
                uint8_t sib = p[i++];
                uint8_t base = sib & 7;
                if (mod == 0 && base == 5) i += 4;
            } else if (mod == 0 && rm == 5) {
                i += 4;
            }
            if (mod == 1) i += 1;
            else if (mod == 2) i += 4;
        }
    }
    i += imm_bytes;
    return (i > 0 && i <= 15) ? i : 0;
}

static LONG CALLBACK lt_du_write_veh(PEXCEPTION_POINTERS ep) {
    if (ep && ep->ExceptionRecord && ep->ContextRecord
            && ep->ExceptionRecord->ExceptionCode == EXCEPTION_ACCESS_VIOLATION) {
        DWORD tid = GetCurrentThreadId();
        DWORD wtid = (DWORD)InterlockedCompareExchange((volatile LONG *)&g_dll_unhook.write_tid, 0, 0);
        uintptr_t rec = (uintptr_t)InterlockedCompareExchange64((volatile LONG64 *)&g_dll_unhook.write_recover_rip, 0, 0);
        if (wtid != 0 && rec != 0 && tid == wtid) {
            InterlockedExchange64((volatile LONG64 *)&g_dll_unhook.write_recover_rip, 0);
            InterlockedIncrement64(&g_dll_unhook.total_write_faults);
            ep->ContextRecord->Rip = (DWORD64)rec;
            return EXCEPTION_CONTINUE_EXECUTION;
        }
        /* If non-whitelisted foreign native code writes directly to a protected read-only
         * system/JDK DLL .text page while AllReturn is active (e.g. ignoring VirtualProtect
         * failure or racing with full_restore), neutralize it cleanly instead of crashing the JVM:
         * - Foreign background thread: park cleanly.
         * - Protected JVM/MC thread (e.g. Server/Render thread inside a foreign hook): skip the
         *   faulting store instruction (turning the unauthorized patch write into a safe NOP). */
        if (InterlockedCompareExchange(&g_tguard.all_return_active, 0, 0) != 0
                && ep->ExceptionRecord->NumberParameters >= 2
                && ep->ExceptionRecord->ExceptionInformation[0] == 1) {
            const void *fault_addr = (const void *)(uintptr_t)ep->ExceptionRecord->ExceptionInformation[1];
            const void *fault_rip = (const void *)(uintptr_t)ep->ContextRecord->Rip;
            if (lt_dll_unhook_is_exec_range(fault_addr, 1u)
                    && !lt_du_is_whitelisted_mod_addr(fault_rip)) {
                if (!lt_is_protected_tid(tid)) {
                    InterlockedIncrement64(&g_dll_unhook.total_suspended_writers);
                    ep->ContextRecord->Rsp = (ep->ContextRecord->Rsp & ~(DWORD64)0xFULL) - 8ULL;
                    ep->ContextRecord->Rip = (DWORD64)(uintptr_t)&lt_du_park_foreign_writer_thread;
                    return EXCEPTION_CONTINUE_EXECUTION;
                }
                int is_rep = 0;
                int insn_len = lt_du_decode_write_insn_len((const uint8_t *)fault_rip, &is_rep);
                if (insn_len > 0) {
                    InterlockedIncrement64(&g_dll_unhook.total_write_faults);
                    if (is_rep) {
                        ep->ContextRecord->Rcx = 0;
                    }
                    ep->ContextRecord->Rip += (DWORD64)(unsigned int)insn_len;
                    return EXCEPTION_CONTINUE_EXECUTION;
                }
            }
        }
    }
    return EXCEPTION_CONTINUE_SEARCH;
}

static void lt_du_ensure_veh(void) {
    if (InterlockedCompareExchange(&g_dll_unhook.veh_registered, 1, 0) == 0) {
        PVOID h = AddVectoredExceptionHandler(1, lt_du_write_veh);
        lt_register_own_veh_handle(h);
    }
}

static __attribute__((noinline)) int lt_du_try_xchg64(void *dst, uint64_t val) {
    int ok = 1;
    InterlockedExchange((volatile LONG *)&g_dll_unhook.write_tid, (LONG)GetCurrentThreadId());
    __asm__ __volatile__(
        "lea 1f(%%rip), %%r10\n\t"
        "movq %%r10, %[rec]\n\t"
        "xchgq %[val], (%[dst])\n\t"
        "movq $0, %[rec]\n\t"
        "jmp 2f\n\t"
        "1:\n\t"
        "movl $0, %[ok]\n\t"
        "2:\n\t"
        : [val] "+r"(val), [ok] "+r"(ok), [rec] "=m"(g_dll_unhook.write_recover_rip)
        : [dst] "r"(dst)
        : "r10", "cc", "memory"
    );
    InterlockedExchange((volatile LONG *)&g_dll_unhook.write_tid, 0);
    return ok;
}

static __attribute__((noinline)) int lt_du_try_cmpxchg16(
        void *aligned16, uint64_t exp_lo, uint64_t exp_hi, uint64_t des_lo, uint64_t des_hi, int *out_faulted) {
    unsigned char eq = 0;
    int faulted = 0;
    InterlockedExchange((volatile LONG *)&g_dll_unhook.write_tid, (LONG)GetCurrentThreadId());
    __asm__ __volatile__(
        "lea 1f(%%rip), %%r10\n\t"
        "movq %%r10, %[rec]\n\t"
        "lock cmpxchg16b (%[dst])\n\t"
        "sete %[eq]\n\t"
        "movq $0, %[rec]\n\t"
        "jmp 2f\n\t"
        "1:\n\t"
        "movb $0, %[eq]\n\t"
        "movl $1, %[flt]\n\t"
        "2:\n\t"
        : [eq] "=q"(eq), [flt] "+r"(faulted), "+a"(exp_lo), "+d"(exp_hi), [rec] "=m"(g_dll_unhook.write_recover_rip)
        : [dst] "r"(aligned16), "b"(des_lo), "c"(des_hi)
        : "r10", "cc", "memory"
    );
    InterlockedExchange((volatile LONG *)&g_dll_unhook.write_tid, 0);
    if (out_faulted) *out_faulted = faulted;
    return (int)eq;
}

static void lt_du_lock(void) {
    while (InterlockedCompareExchange(&g_dll_unhook.lock, 1, 0) != 0) {
        YieldProcessor();
    }
}

static void lt_du_unlock(void) {
    InterlockedExchange(&g_dll_unhook.lock, 0);
}

static int lt_du_addr_in_ranges(const lt_du_range_t *arr, LONG count, uintptr_t lo, uintptr_t hi) {
    LONG i;
    for (i = 0; i < count; ++i) {
        uintptr_t rlo = arr[i].base;
        uintptr_t rhi = rlo + arr[i].size;
        if (lo < rhi && hi > rlo) return 1;
    }
    return 0;
}

static int lt_dll_unhook_is_exec_range(const void *addr, size_t size) {
    uintptr_t lo, hi;
    LONG cnt;
    if (!addr) return 0;
    cnt = InterlockedCompareExchange(&g_dll_unhook.exec_range_count, 0, 0);
    if (cnt <= 0) return 0;
    lo = (uintptr_t)addr;
    hi = lo + (size > 0 ? size : 1u);
    if (hi < lo) hi = ~(uintptr_t)0;
    return lt_du_addr_in_ranges(g_dll_unhook.exec_ranges, cnt, lo, hi);
}

static int lt_du_is_whitelisted_mod_addr(const void *addr) {
    uintptr_t p;
    LONG cnt;
    if (!addr) return 0;
    if (lt_is_self_caller((void *)addr)) return 1;
    if (lt_is_system_runtime_caller((void *)addr)) return 1;
    p = (uintptr_t)addr;
    cnt = InterlockedCompareExchange(&g_dll_unhook.mod_count, 0, 0);
    return cnt > 0 && lt_du_addr_in_ranges(g_dll_unhook.mods, cnt, p, p + 1u);
}

static int lt_du_is_win32_wrapper_addr(void *addr) {
    return lt_addr_in_module(addr, g_tguard.mod_ntdll)
        || lt_addr_in_module(addr, g_tguard.mod_kernelbase)
        || lt_addr_in_module(addr, g_tguard.mod_kernel32);
}

/*
 * Invoked from NtProtectVirtualMemory / NtWriteVirtualMemory hooks while AllReturn is active.
 * Fast-exits in O(N) for any address outside whitelisted DLL .text ranges.
 * When targeting a whitelisted DLL .text range, walks stack past Win32 wrappers (ntdll/kernelbase/kernel32)
 * and denies non-whitelisted foreign callers.
 */
static int lt_dll_unhook_should_deny_write(const void *addr, size_t size) {
    void *frames[12];
    USHORT n, i;
    if (!InterlockedCompareExchange(&g_tguard.all_return_active, 0, 0)) return 0;
    if (!lt_dll_unhook_is_exec_range(addr, size)) return 0;

    n = RtlCaptureStackBackTrace(1, 10, frames, NULL);
    for (i = 0; i < n; ++i) {
        void *f = frames[i];
        if (!f) break;
        if (lt_is_self_caller(f)) return 0;
        if (lt_du_is_win32_wrapper_addr(f)) continue;
        if (lt_du_is_whitelisted_mod_addr(f)) return 0;
        InterlockedIncrement64(&g_dll_unhook.total_denied_writes);
        return 1;
    }
    return 0;
}

static void lt_du_record_exec_range(uintptr_t base, size_t size) {
    LONG cnt, i;
    if (base < 0x10000ULL || size == 0) return;
    cnt = g_dll_unhook.exec_range_count;
    for (i = 0; i < cnt; ++i) {
        if (g_dll_unhook.exec_ranges[i].base == base && g_dll_unhook.exec_ranges[i].size == size) return;
    }
    if (cnt < LT_DU_MAX_EXEC_RANGES) {
        g_dll_unhook.exec_ranges[cnt].base = base;
        g_dll_unhook.exec_ranges[cnt].size = size;
        MemoryBarrier();
        InterlockedExchange(&g_dll_unhook.exec_range_count, cnt + 1);
    }
}

static void lt_du_record_mod(HMODULE mod) {
    uintptr_t base;
    const IMAGE_DOS_HEADER *dos;
    const IMAGE_NT_HEADERS64 *nt;
    size_t sz;
    LONG cnt, i;
    if (!mod || !lt_mem_readable(mod, sizeof(IMAGE_DOS_HEADER))) return;
    base = (uintptr_t)mod;
    dos = (const IMAGE_DOS_HEADER *)base;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew <= 0 || dos->e_lfanew > 0x1000) return;
    nt = (const IMAGE_NT_HEADERS64 *)(base + (uintptr_t)dos->e_lfanew);
    if (!lt_mem_readable(nt, sizeof(IMAGE_NT_HEADERS64)) || nt->Signature != IMAGE_NT_SIGNATURE) return;
    sz = (size_t)nt->OptionalHeader.SizeOfImage;
    cnt = g_dll_unhook.mod_count;
    for (i = 0; i < cnt; ++i) {
        if (g_dll_unhook.mods[i].base == base) return;
    }
    if (cnt < LT_DU_MAX_MODS) {
        g_dll_unhook.mods[cnt].base = base;
        g_dll_unhook.mods[cnt].size = sz;
        MemoryBarrier();
        InterlockedExchange(&g_dll_unhook.mod_count, cnt + 1);
    }
}

static void lt_du_record_watch(uintptr_t target, const uint8_t *clean, uint8_t len, int is_hotpatch, const uint8_t *clean_above) {
    LONG cnt, i;
    if (!target || !clean || len == 0 || len > 16) return;
    cnt = g_dll_unhook.watch_count;
    for (i = 0; i < cnt; ++i) {
        if (g_dll_unhook.watch[i].target == target) return;
    }
    if (cnt < LT_DU_MAX_WATCH) {
        lt_du_watch_t *w = &g_dll_unhook.watch[cnt];
        w->target = target;
        memcpy(w->clean, clean, len);
        w->len = len;
        w->is_hotpatch = is_hotpatch ? 1u : 0u;
        if (is_hotpatch && clean_above) {
            memcpy(w->clean_above, clean_above, 5);
        }
        MemoryBarrier();
        InterlockedExchange(&g_dll_unhook.watch_count, cnt + 1);
    }
}

static int lt_du_atomic_write_code(void *target, const uint8_t *clean, size_t len) {
    DWORD old_prot = 0, tmp_prot = 0;
    if (!target || !clean || len == 0 || len > 16 || !lt_mem_readable(target, len)) return 0;
    if (memcmp(target, clean, len) == 0) return 0;
    lt_du_ensure_veh();
    {
        uintptr_t p = (uintptr_t)target;
        uintptr_t a = p & ~(uintptr_t)15u;
        size_t span = (len <= 8u) ? 8u : 16u;
        void *prot_base = (void *)a;
        size_t prot_len = (p - a) + span;
        int attempt;
        int wrote = 0;
        if (prot_len < 16u) prot_len = 16u;

        for (attempt = 0; attempt < 4 && !wrote; ++attempt) {
            PVOID b1 = prot_base;
            SIZE_T r1 = prot_len;
            ULONG old_u = 0, tmp_u = 0;
            if (lt_vm_protect_nt((HANDLE)(intptr_t)-1, &b1, &r1, PAGE_EXECUTE_READWRITE, &old_u) < 0) {
                return 0;
            }
            old_prot = (DWORD)old_u;

            if (len <= 8u) {
                uint64_t val = 0;
                memcpy(&val, target, 8u);
                memcpy(&val, clean, len);
                wrote = lt_du_try_xchg64(target, val);
            } else if (p + len <= a + 16u) {
                uint8_t desired[16];
                uint64_t exp_lo = 0, exp_hi = 0, des_lo = 0, des_hi = 0;
                int tries = 0;
                for (; tries < 16; ++tries) {
                    uint8_t cur[16];
                    int flt = 0;
                    memcpy(cur, (const void *)a, 16u);
                    memcpy(desired, cur, 16u);
                    memcpy(desired + (p - a), clean, len);
                    memcpy(&exp_lo, cur, 8u);
                    memcpy(&exp_hi, cur + 8u, 8u);
                    memcpy(&des_lo, desired, 8u);
                    memcpy(&des_hi, desired + 8u, 8u);
                    if (lt_du_try_cmpxchg16((void *)a, exp_lo, exp_hi, des_lo, des_hi, &flt)) {
                        wrote = 1;
                        break;
                    }
                    if (flt) break;
                }
            } else {
                uint64_t v0 = 0, v1 = 0;
                memcpy(&v0, target, 8u);
                memcpy(&v0, clean, 8u);
                memcpy(&v1, (uint8_t *)target + 8u, 8u);
                memcpy(&v1, clean + 8u, len - 8u);
                if (lt_du_try_xchg64(target, v0) && lt_du_try_xchg64((uint8_t *)target + 8u, v1)) {
                    wrote = 1;
                }
            }

            {
                DWORD restore_prot = ((old_prot & 0xFFu) == PAGE_EXECUTE_READWRITE
                        || (old_prot & 0xFFu) == PAGE_EXECUTE_WRITECOPY
                        || (old_prot & 0xFFu) == PAGE_READWRITE
                        || (old_prot & 0xFFu) == PAGE_WRITECOPY
                        || (old_prot & 0xFFu) == 0) ? PAGE_EXECUTE_READ : old_prot;
                PVOID b2 = prot_base;
                SIZE_T r2 = prot_len;
                lt_vm_protect_nt((HANDLE)(intptr_t)-1, &b2, &r2, (ULONG)restore_prot, &tmp_u);
                (void)tmp_prot;
            }
        }
        if (wrote) {
            FlushInstructionCache(GetCurrentProcess(), prot_base, prot_len);
        }
        return wrote;
    }
}

static int lt_du_looks_like_hook(const uint8_t *live, size_t max_len) {
    if (!live || max_len < 2) return 0;
    if (live[0] == 0xE9u || live[0] == 0xEBu || live[0] == 0xE8u) return 1;
    if (live[0] == 0xFFu && (live[1] == 0x25u || live[1] == 0x15u || live[1] == 0xE0u)) return 1;
    if ((live[0] == 0x48u || live[0] == 0x49u) && (live[1] == 0xB8u || live[1] == 0xBAu || live[1] == 0xBBu)) return 1;
    if (live[0] == 0x68u || live[0] == 0xCCu || live[0] == 0x90u) return 1;
    return 0;
}

static uintptr_t lt_du_resolve_detour_target(uintptr_t va, const uint8_t *live, size_t max_len, int depth) {
    if (!live || max_len < 2 || depth > 3) return 0;
    if (live[0] == 0xE9u && max_len >= 5) {
        int32_t rel = 0;
        memcpy(&rel, live + 1, 4);
        uintptr_t dst = (uintptr_t)((intptr_t)(va + 5u) + (intptr_t)rel);
        if (depth < 3 && lt_mem_readable((const void *)dst, 14)) {
            uintptr_t sub = lt_du_resolve_detour_target(dst, (const uint8_t *)dst, 14, depth + 1);
            if (sub) return sub;
        }
        return dst;
    }
    if (live[0] == 0xEBu && max_len >= 2) {
        int8_t rel8 = (int8_t)live[1];
        uintptr_t dst = (uintptr_t)((intptr_t)(va + 2u) + (intptr_t)rel8);
        if (depth < 3 && lt_mem_readable((const void *)dst, 14)) {
            uintptr_t sub = lt_du_resolve_detour_target(dst, (const uint8_t *)dst, 14, depth + 1);
            if (sub) return sub;
        }
        return dst;
    }
    if (live[0] == 0xFFu && live[1] == 0x25u && max_len >= 6) {
        int32_t disp = 0;
        uintptr_t slot, dst = 0;
        memcpy(&disp, live + 2, 4);
        slot = (uintptr_t)((intptr_t)(va + 6u) + (intptr_t)disp);
        if (lt_mem_readable((const void *)slot, sizeof(uintptr_t))) {
            memcpy(&dst, (const void *)slot, sizeof(uintptr_t));
            return dst;
        }
        return 0;
    }
    if ((live[0] == 0x48u || live[0] == 0x49u) && (live[1] == 0xB8u || live[1] == 0xBAu || live[1] == 0xBBu) && max_len >= 10) {
        uintptr_t dst = 0;
        memcpy(&dst, live + 2, sizeof(uintptr_t));
        return dst;
    }
    if (live[0] == 0x68u && max_len >= 14 && live[5] == 0xC7u && live[6] == 0x44u && live[7] == 0x24u && live[8] == 0x04u) {
        uint32_t lo = 0, hi = 0;
        memcpy(&lo, live + 1, 4);
        memcpy(&hi, live + 9, 4);
        return ((uintptr_t)hi << 32) | (uintptr_t)lo;
    }
    return 0;
}

static int lt_du_get_module_bounds_for_addr(uintptr_t addr, uintptr_t *out_lo, uintptr_t *out_hi, wchar_t *out_path, size_t path_cap) {
    HMODULE hm = NULL;
    const IMAGE_DOS_HEADER *dos;
    const IMAGE_NT_HEADERS64 *nt;
    if (addr < 0x10000u) return 0;
    if (!GetModuleHandleExW(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
            (LPCWSTR)addr, &hm) || !hm) {
        return 0;
    }
    if (!lt_mem_readable(hm, sizeof(IMAGE_DOS_HEADER))) return 0;
    dos = (const IMAGE_DOS_HEADER *)hm;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew <= 0 || dos->e_lfanew > 0x1000) return 0;
    nt = (const IMAGE_NT_HEADERS64 *)((const uint8_t *)hm + dos->e_lfanew);
    if (!lt_mem_readable(nt, sizeof(IMAGE_NT_HEADERS64)) || nt->Signature != IMAGE_NT_SIGNATURE) return 0;
    if (out_lo) *out_lo = (uintptr_t)hm;
    if (out_hi) *out_hi = (uintptr_t)hm + (uintptr_t)nt->OptionalHeader.SizeOfImage;
    if (out_path && path_cap > 0) {
        DWORD n = GetModuleFileNameW(hm, out_path, (DWORD)path_cap);
        if (n == 0 || n >= path_cap) out_path[0] = L'\0';
    }
    return 1;
}

static int lt_du_apply_relocs(uint8_t *mapped, size_t image_size, const IMAGE_NT_HEADERS64 *nt, int64_t delta) {
    const IMAGE_DATA_DIRECTORY *rel_dir;
    size_t pos, end;
    if (delta == 0) return 1;
    rel_dir = &nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_BASERELOC];
    if (!rel_dir->VirtualAddress || !rel_dir->Size) return 1;
    if ((size_t)rel_dir->VirtualAddress + (size_t)rel_dir->Size > image_size) return 0;
    pos = rel_dir->VirtualAddress;
    end = pos + rel_dir->Size;
    while (pos + sizeof(IMAGE_BASE_RELOCATION) <= end) {
        const IMAGE_BASE_RELOCATION *blk = (const IMAGE_BASE_RELOCATION *)(mapped + pos);
        if (blk->SizeOfBlock < sizeof(IMAGE_BASE_RELOCATION) || pos + blk->SizeOfBlock > end) break;
        {
            size_t count = (blk->SizeOfBlock - sizeof(IMAGE_BASE_RELOCATION)) / sizeof(uint16_t);
            const uint16_t *entries = (const uint16_t *)(blk + 1);
            size_t i;
            for (i = 0; i < count; ++i) {
                uint16_t type = entries[i] >> 12;
                uint16_t off  = entries[i] & 0x0FFFu;
                size_t rva = (size_t)blk->VirtualAddress + (size_t)off;
                if (type == IMAGE_REL_BASED_DIR64 && rva + 8u <= image_size) {
                    uint64_t v = 0;
                    memcpy(&v, mapped + rva, 8u);
                    v = (uint64_t)((int64_t)v + delta);
                    memcpy(mapped + rva, &v, 8u);
                } else if (type == IMAGE_REL_BASED_HIGHLOW && rva + 4u <= image_size) {
                    uint32_t v = 0;
                    memcpy(&v, mapped + rva, 4u);
                    v = (uint32_t)((int32_t)v + (int32_t)delta);
                    memcpy(mapped + rva, &v, 4u);
                }
            }
        }
        pos += blk->SizeOfBlock;
    }
    return 1;
}

static int lt_du_rva_in_exec(const IMAGE_SECTION_HEADER *secs, WORD nsec, uint32_t rva, size_t *out_sec_start, size_t *out_sec_end) {
    WORD i;
    for (i = 0; i < nsec; ++i) {
        if ((secs[i].Characteristics & IMAGE_SCN_MEM_EXECUTE) == 0) continue;
        {
            size_t vsz = secs[i].Misc.VirtualSize ? secs[i].Misc.VirtualSize : secs[i].SizeOfRawData;
            size_t start = secs[i].VirtualAddress;
            size_t end = start + vsz;
            if ((size_t)rva >= start && (size_t)rva < end) {
                if (out_sec_start) *out_sec_start = start;
                if (out_sec_end) *out_sec_end = end;
                return 1;
            }
        }
    }
    return 0;
}

static int lt_du_check_and_heal_entry_filtered(
        uintptr_t live_base,
        const uint8_t *mapped,
        size_t sec_start,
        size_t sec_end,
        uint32_t rva,
        size_t max_func_len,
        int force_watch,
        uintptr_t victim_lo,
        uintptr_t victim_hi) {
    uintptr_t va = live_base + (uintptr_t)rva;
    size_t avail, cmp_len;
    const uint8_t *live_p;
    const uint8_t *clean_p;
    int filtered = (victim_lo < victim_hi);

    if ((size_t)rva < sec_start || (size_t)rva >= sec_end) return 0;
    avail = sec_end - (size_t)rva;
    cmp_len = max_func_len;
    if (cmp_len > 16u) cmp_len = 16u;
    if (cmp_len > avail) cmp_len = avail;
    if (cmp_len < 5u) return 0;

    if (MH_IsOwnHookTarget((LPCVOID)va, cmp_len)) return 0;
    if (!lt_mem_readable((const void *)va, cmp_len)) return 0;

    live_p = (const uint8_t *)va;
    clean_p = mapped + rva;

    if (memcmp(live_p, clean_p, cmp_len) != 0) {
        /* Hotpatch form: EB F9 at va + E9 rel32 at va - 5. Restore va FIRST, then va - 5! */
        if (live_p[0] == 0xEBu && live_p[1] == 0xF9u
                && (size_t)rva >= sec_start + 5u
                && lt_mem_readable((const void *)(va - 5u), 5u)
                && *(const uint8_t *)(va - 5u) == 0xE9u) {
            if (filtered) {
                uintptr_t dst = lt_du_resolve_detour_target(va - 5u, (const uint8_t *)(va - 5u), 5u, 0);
                if (dst < victim_lo || dst >= victim_hi) return 0;
            }
            if (!MH_IsOwnHookTarget((LPCVOID)(va - 5u), 7u)) {
                size_t patch_len = cmp_len;
                while (patch_len > 2u && live_p[patch_len - 1u] == clean_p[patch_len - 1u]) patch_len--;
                if (lt_du_atomic_write_code((void *)va, clean_p, patch_len)) {
                    lt_du_atomic_write_code((void *)(va - 5u), clean_p - 5u, 5u);
                    if (!filtered) lt_du_record_watch(va, clean_p, (uint8_t)patch_len, 1, clean_p - 5u);
                    InterlockedIncrement64(&g_dll_unhook.total_restored);
                    return 1;
                }
            }
            return 0;
        }
        if (force_watch || lt_du_looks_like_hook(live_p, cmp_len)) {
            if (filtered) {
                uintptr_t dst = lt_du_resolve_detour_target(va, live_p, cmp_len, 0);
                if (dst < victim_lo || dst >= victim_hi) return 0;
            }
            size_t patch_len = cmp_len;
            while (patch_len > 1u && live_p[patch_len - 1u] == clean_p[patch_len - 1u]) patch_len--;
            if (lt_du_atomic_write_code((void *)va, clean_p, patch_len)) {
                if (!filtered) lt_du_record_watch(va, clean_p, (uint8_t)patch_len, 0, NULL);
                InterlockedIncrement64(&g_dll_unhook.total_restored);
                return 1;
            }
            return 0;
        }
    }

    if (force_watch && !filtered) {
        lt_du_record_watch(va, clean_p, (uint8_t)cmp_len, 0, NULL);
    }
    return 0;
}

static int lt_du_is_sentinel_export(const char *name) {
    if (!name) return 0;
    return strcmp(name, "Java_java_lang_ClassLoader_defineClass0") == 0
        || strcmp(name, "JVM_LookupDefineClass") == 0
        || strcmp(name, "JVM_DefineClassWithSource") == 0
        || strcmp(name, "JVM_DefineClass") == 0
        || strcmp(name, "WriteProcessMemory") == 0
        || strcmp(name, "NtCreateThreadEx") == 0
        || strcmp(name, "NtCreateThread") == 0
        || strcmp(name, "NtQueueApcThread") == 0
        || strcmp(name, "LdrLoadDll") == 0
        || strcmp(name, "NtCreateSection") == 0
        || strcmp(name, "SwapBuffers") == 0
        || strcmp(name, "glfwSwapBuffers") == 0
        || strcmp(name, "wglSwapBuffers") == 0;
}

static int lt_du_path_starts_with_ci(const wchar_t *path, const wchar_t *prefix) {
    size_t n;
    if (!path || !prefix || !*prefix) return 0;
    n = wcslen(prefix);
    if (wcslen(path) < n) return 0;
    return _wcsnicmp(path, prefix, n) == 0;
}

static int lt_du_is_whitelisted_dll_path(
        const wchar_t *full_path, const wchar_t *sys32_dir, const wchar_t *jdk_bin_dir, const wchar_t *lwjgl_dir) {
    if (!full_path || !*full_path) return 0;
    if (full_path[0] == L'\\' && full_path[1] == L'\\' && full_path[2] == L'?' && full_path[3] == L'\\') {
        full_path += 4;
    }
    if (sys32_dir && *sys32_dir && lt_du_path_starts_with_ci(full_path, sys32_dir)) return 1;
    if (jdk_bin_dir && *jdk_bin_dir && lt_du_path_starts_with_ci(full_path, jdk_bin_dir)) return 1;
    if (lwjgl_dir && *lwjgl_dir && lt_du_path_starts_with_ci(full_path, lwjgl_dir)) return 1;
    return 0;
}

static int lt_du_restore_iat_filtered(
        HMODULE mod,
        const uint8_t *mapped,
        size_t image_size,
        const IMAGE_NT_HEADERS64 *disk_nt,
        const wchar_t *sys32_dir,
        const wchar_t *jdk_bin_dir,
        const wchar_t *lwjgl_dir,
        uintptr_t victim_lo,
        uintptr_t victim_hi) {
    const IMAGE_DATA_DIRECTORY *imp_dir = &disk_nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT];
    int filtered = (victim_lo < victim_hi);
    int restored = 0;
    uintptr_t own_lo = 0, own_hi = 0;
    wchar_t win_dir[MAX_PATH + 8];
    size_t pos;

    if (!imp_dir->VirtualAddress || !imp_dir->Size
            || (size_t)imp_dir->VirtualAddress + sizeof(IMAGE_IMPORT_DESCRIPTOR) > image_size) {
        return 0;
    }
    lt_du_get_module_bounds_for_addr((uintptr_t)&lt_du_restore_iat_filtered, &own_lo, &own_hi, NULL, 0);
    win_dir[0] = L'\0';
    {
        UINT wn = GetWindowsDirectoryW(win_dir, (UINT)(sizeof(win_dir) / sizeof(win_dir[0]) - 2));
        if (wn > 0 && win_dir[wn - 1] != L'\\') {
            win_dir[wn] = L'\\';
            win_dir[wn + 1] = L'\0';
        }
    }

    for (pos = imp_dir->VirtualAddress; pos + sizeof(IMAGE_IMPORT_DESCRIPTOR) <= image_size; pos += sizeof(IMAGE_IMPORT_DESCRIPTOR)) {
        const IMAGE_IMPORT_DESCRIPTOR *desc = (const IMAGE_IMPORT_DESCRIPTOR *)(mapped + pos);
        const char *dep_name;
        HMODULE dep;
        uint32_t ilt_rva, iat_rva;
        size_t idx;
        if (!desc->Name && !desc->FirstThunk) break;
        if (!desc->Name || desc->Name >= image_size || !desc->FirstThunk) continue;
        dep_name = (const char *)(mapped + desc->Name);
        dep = GetModuleHandleA(dep_name);
        if (!dep) continue;
        ilt_rva = desc->OriginalFirstThunk ? desc->OriginalFirstThunk : desc->FirstThunk;
        iat_rva = desc->FirstThunk;
        for (idx = 0; ; ++idx) {
            size_t ilt_off = (size_t)ilt_rva + idx * sizeof(uint64_t);
            size_t iat_off = (size_t)iat_rva + idx * sizeof(uintptr_t);
            uint64_t thunk = 0;
            uintptr_t *live_slot;
            uintptr_t cur_fn = 0, expected = 0;
            if (ilt_off + sizeof(uint64_t) > image_size || iat_off + sizeof(uintptr_t) > image_size) break;
            memcpy(&thunk, mapped + ilt_off, sizeof(uint64_t));
            if (thunk == 0) break;
            live_slot = (uintptr_t *)((uintptr_t)mod + iat_off);
            if (!lt_mem_readable(live_slot, sizeof(uintptr_t))) break;
            cur_fn = *live_slot;
            if (cur_fn < 0x10000u) continue;
            if (cur_fn >= own_lo && cur_fn < own_hi) continue;

            if (filtered) {
                if (cur_fn < victim_lo || cur_fn >= victim_hi) continue;
            } else {
                wchar_t tgt_path[MAX_PATH * 2];
                tgt_path[0] = L'\0';
                if (lt_du_get_module_bounds_for_addr(cur_fn, NULL, NULL, tgt_path, sizeof(tgt_path) / sizeof(tgt_path[0]))) {
                    if (lt_du_is_whitelisted_dll_path(tgt_path, sys32_dir, jdk_bin_dir, lwjgl_dir)) continue;
                    if (win_dir[0] && lt_du_path_starts_with_ci(tgt_path, win_dir)) continue;
                }
            }

            if ((thunk & IMAGE_ORDINAL_FLAG64) != 0) {
                expected = (uintptr_t)lt_pe_get_export(dep, (LPCSTR)(uintptr_t)(thunk & 0xFFFFu));
            } else {
                size_t hint_off = (size_t)(thunk & 0x7FFFFFFFu);
                if (hint_off + 3u < image_size) {
                    const char *fname = (const char *)(mapped + hint_off + 2u);
                    expected = (uintptr_t)lt_pe_get_export(dep, fname);
                }
            }
            if (expected >= 0x10000u && expected != cur_fn) {
                if (lt_du_atomic_write_code((void *)live_slot, (const uint8_t *)&expected, sizeof(uintptr_t))) {
                    if (!filtered) lt_du_record_watch((uintptr_t)live_slot, (const uint8_t *)&expected, (uint8_t)sizeof(uintptr_t), 0, NULL);
                    InterlockedIncrement64(&g_dll_unhook.total_restored);
                    restored++;
                }
            }
        }
    }
    return restored;
}

static int lt_du_restore_one_dll_filtered(
        const wchar_t *dll_name, const wchar_t *sys32_dir, const wchar_t *jdk_bin_dir, const wchar_t *lwjgl_dir,
        uintptr_t victim_lo, uintptr_t victim_hi) {
    wchar_t full_path[MAX_PATH * 2];
    HMODULE mod;
    uint8_t *file_buf = NULL;
    size_t file_len = 0;
    const IMAGE_DOS_HEADER *live_dos, *disk_dos;
    const IMAGE_NT_HEADERS64 *live_nt, *disk_nt;
    const IMAGE_SECTION_HEADER *secs;
    size_t image_size;
    uint8_t *mapped = NULL;
    WORD i;
    int64_t delta;
    int restored = 0;
    int filtered = (victim_lo < victim_hi);

    mod = lt_peb_find_module(dll_name, full_path, sizeof(full_path) / sizeof(full_path[0]));
    if (!mod || !full_path[0]) return 0;
    if (!lt_du_is_whitelisted_dll_path(full_path, sys32_dir, jdk_bin_dir, lwjgl_dir)) return 0;

    if (!filtered) lt_du_record_mod(mod);

    if (!lt_mem_readable(mod, sizeof(IMAGE_DOS_HEADER))) return 0;
    live_dos = (const IMAGE_DOS_HEADER *)mod;
    if (live_dos->e_magic != IMAGE_DOS_SIGNATURE || live_dos->e_lfanew <= 0 || live_dos->e_lfanew > 0x1000) return 0;
    live_nt = (const IMAGE_NT_HEADERS64 *)((const uint8_t *)mod + live_dos->e_lfanew);
    if (!lt_mem_readable(live_nt, sizeof(IMAGE_NT_HEADERS64)) || live_nt->Signature != IMAGE_NT_SIGNATURE) return 0;
    if (live_nt->FileHeader.Machine != IMAGE_FILE_MACHINE_AMD64) return 0;

    if (!filtered) {
        const IMAGE_SECTION_HEADER *lsecs = IMAGE_FIRST_SECTION(live_nt);
        for (i = 0; i < live_nt->FileHeader.NumberOfSections; ++i) {
            if ((lsecs[i].Characteristics & IMAGE_SCN_MEM_EXECUTE) != 0) {
                size_t vsz = lsecs[i].Misc.VirtualSize ? lsecs[i].Misc.VirtualSize : lsecs[i].SizeOfRawData;
                if (vsz > 0) {
                    lt_du_record_exec_range((uintptr_t)mod + lsecs[i].VirtualAddress, vsz);
                }
            }
        }
    }

    file_buf = lt_read_file_direct_syscall(full_path, &file_len);
    if (!file_buf || file_len < sizeof(IMAGE_DOS_HEADER) + sizeof(IMAGE_NT_HEADERS64)) {
        if (file_buf) HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }

    disk_dos = (const IMAGE_DOS_HEADER *)file_buf;
    if (disk_dos->e_magic != IMAGE_DOS_SIGNATURE || disk_dos->e_lfanew <= 0
            || (size_t)disk_dos->e_lfanew + sizeof(IMAGE_NT_HEADERS64) > file_len) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }
    disk_nt = (const IMAGE_NT_HEADERS64 *)(file_buf + disk_dos->e_lfanew);
    if (disk_nt->Signature != IMAGE_NT_SIGNATURE
            || disk_nt->FileHeader.Machine != IMAGE_FILE_MACHINE_AMD64
            || disk_nt->FileHeader.TimeDateStamp != live_nt->FileHeader.TimeDateStamp
            || disk_nt->OptionalHeader.SizeOfImage != live_nt->OptionalHeader.SizeOfImage) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }

    image_size = disk_nt->OptionalHeader.SizeOfImage;
    if (image_size < 0x1000u || image_size > 128u * 1024u * 1024u) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }

    mapped = (uint8_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, image_size);
    if (!mapped) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }

    {
        size_t hdr_sz = disk_nt->OptionalHeader.SizeOfHeaders;
        if (hdr_sz > file_len) hdr_sz = file_len;
        if (hdr_sz > image_size) hdr_sz = image_size;
        memcpy(mapped, file_buf, hdr_sz);
    }

    secs = IMAGE_FIRST_SECTION(disk_nt);
    for (i = 0; i < disk_nt->FileHeader.NumberOfSections; ++i) {
        size_t raw_off = secs[i].PointerToRawData;
        size_t raw_sz  = secs[i].SizeOfRawData;
        size_t va_off  = secs[i].VirtualAddress;
        if (raw_sz == 0 || raw_off >= file_len || va_off >= image_size) continue;
        if (raw_off + raw_sz > file_len) raw_sz = file_len - raw_off;
        if (va_off + raw_sz > image_size) raw_sz = image_size - va_off;
        memcpy(mapped + va_off, file_buf + raw_off, raw_sz);
    }

    delta = (int64_t)((uintptr_t)mod - (uintptr_t)disk_nt->OptionalHeader.ImageBase);
    if (lt_du_apply_relocs(mapped, image_size, disk_nt, delta)) {
        const IMAGE_DATA_DIRECTORY *exp_dir = &disk_nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
        const IMAGE_DATA_DIRECTORY *exc_dir = &disk_nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXCEPTION];

        /* 1. Scan all Export Table entries (catches ntdll leaf syscalls, JNI/JVM/Win32 exports). */
        if (exp_dir->VirtualAddress && exp_dir->Size
                && (size_t)exp_dir->VirtualAddress + sizeof(IMAGE_EXPORT_DIRECTORY) <= image_size) {
            const IMAGE_EXPORT_DIRECTORY *exp = (const IMAGE_EXPORT_DIRECTORY *)(mapped + exp_dir->VirtualAddress);
            uint32_t nfuncs = exp->NumberOfFunctions;
            uint32_t nnames = exp->NumberOfNames;
            if (exp->AddressOfFunctions && (size_t)exp->AddressOfFunctions + (size_t)nfuncs * 4u <= image_size) {
                const uint32_t *funcs = (const uint32_t *)(mapped + exp->AddressOfFunctions);
                if (exp->AddressOfNames && exp->AddressOfNameOrdinals
                        && (size_t)exp->AddressOfNames + (size_t)nnames * 4u <= image_size
                        && (size_t)exp->AddressOfNameOrdinals + (size_t)nnames * 2u <= image_size) {
                    const uint32_t *names = (const uint32_t *)(mapped + exp->AddressOfNames);
                    const uint16_t *ords  = (const uint16_t *)(mapped + exp->AddressOfNameOrdinals);
                    uint32_t k;
                    for (k = 0; k < nnames; ++k) {
                        uint16_t ord = ords[k];
                        uint32_t rva;
                        size_t s_lo = 0, s_hi = 0;
                        const char *ename = NULL;
                        if (ord >= nfuncs) continue;
                        rva = funcs[ord];
                        if (!rva || (rva >= exp_dir->VirtualAddress && rva < exp_dir->VirtualAddress + exp_dir->Size)) continue;
                        if (!lt_du_rva_in_exec(secs, disk_nt->FileHeader.NumberOfSections, rva, &s_lo, &s_hi)) continue;
                        if (names[k] < image_size) ename = (const char *)(mapped + names[k]);
                        restored += lt_du_check_and_heal_entry_filtered(
                                (uintptr_t)mod, mapped, s_lo, s_hi, rva, 16u,
                                !filtered && lt_du_is_sentinel_export(ename), victim_lo, victim_hi);
                    }
                }
            }
        }

        /* 2. Scan all .pdata RUNTIME_FUNCTION entries (catches non-exported HotSpot/JVMTI/JNI internal functions). */
        if (exc_dir->VirtualAddress && exc_dir->Size
                && (size_t)exc_dir->VirtualAddress + (size_t)exc_dir->Size <= image_size) {
            const IMAGE_RUNTIME_FUNCTION_ENTRY *rf = (const IMAGE_RUNTIME_FUNCTION_ENTRY *)(mapped + exc_dir->VirtualAddress);
            size_t count = exc_dir->Size / sizeof(IMAGE_RUNTIME_FUNCTION_ENTRY);
            size_t k;
            for (k = 0; k < count; ++k) {
                uint32_t b = rf[k].BeginAddress;
                uint32_t e = rf[k].EndAddress;
                size_t s_lo = 0, s_hi = 0;
                if (!b || e <= b) continue;
                if (!lt_du_rva_in_exec(secs, disk_nt->FileHeader.NumberOfSections, b, &s_lo, &s_hi)) continue;
                restored += lt_du_check_and_heal_entry_filtered(
                        (uintptr_t)mod, mapped, s_lo, s_hi, b, (size_t)(e - b), 0, victim_lo, victim_hi);
            }
        }

        /* 3. Scan Import Address Table (IAT) entries (catches SwapBuffers / Win32 IAT hooks in glfw.dll / opengl32.dll / etc.). */
        restored += lt_du_restore_iat_filtered(
                mod, mapped, image_size, disk_nt, sys32_dir, jdk_bin_dir, lwjgl_dir, victim_lo, victim_hi);
    }

    HeapFree(GetProcessHeap(), 0, mapped);
    HeapFree(GetProcessHeap(), 0, file_buf);
    return restored;
}

static void lt_du_compute_whitelist_dirs(
        wchar_t *sys32_dir, size_t sys32_cap,
        wchar_t *jdk_bin_dir, size_t jdk_cap,
        wchar_t *lwjgl_dir, size_t lwjgl_cap) {
    wchar_t jvm_path[MAX_PATH * 2];
    wchar_t lwjgl_path[MAX_PATH * 2];
    UINT n;
    sys32_dir[0] = L'\0';
    jdk_bin_dir[0] = L'\0';
    if (lwjgl_dir && lwjgl_cap > 0) lwjgl_dir[0] = L'\0';
    n = GetSystemDirectoryW(sys32_dir, (UINT)sys32_cap);
    if (n > 0 && n + 2 < sys32_cap && sys32_dir[n - 1] != L'\\') {
        sys32_dir[n] = L'\\';
        sys32_dir[n + 1] = L'\0';
    }
    if (lt_peb_find_module(L"jvm.dll", jvm_path, sizeof(jvm_path) / sizeof(jvm_path[0])) && jvm_path[0]) {
        /* jvm.dll is typically <JAVA_HOME>\bin\server\jvm.dll -> strip \server\jvm.dll to <JAVA_HOME>\bin\ */
        wchar_t *last_sep = wcsrchr(jvm_path, L'\\');
        if (last_sep) {
            *last_sep = L'\0';
            wchar_t *parent_sep = wcsrchr(jvm_path, L'\\');
            if (parent_sep && (_wcsicmp(parent_sep + 1, L"server") == 0 || _wcsicmp(parent_sep + 1, L"client") == 0)) {
                parent_sep[1] = L'\0';
            } else {
                size_t l = wcslen(jvm_path);
                if (l + 2 < sizeof(jvm_path) / sizeof(jvm_path[0])) {
                    jvm_path[l] = L'\\';
                    jvm_path[l + 1] = L'\0';
                }
            }
            wcsncpy(jdk_bin_dir, jvm_path, jdk_cap - 1);
            jdk_bin_dir[jdk_cap - 1] = L'\0';
        }
    }
    if (lwjgl_dir && lwjgl_cap > 2
            && lt_peb_find_module(L"lwjgl.dll", lwjgl_path, sizeof(lwjgl_path) / sizeof(lwjgl_path[0]))
            && lwjgl_path[0]) {
        wchar_t *last_sep = wcsrchr(lwjgl_path, L'\\');
        if (last_sep) {
            last_sep[1] = L'\0';
            wcsncpy(lwjgl_dir, lwjgl_path, lwjgl_cap - 1);
            lwjgl_dir[lwjgl_cap - 1] = L'\0';
        }
    }
}

/*
 * Full one-shot whitelisted DLL unhook pass invoked on AllReturn activation.
 */
static void lt_dll_unhook_full_restore(void) {
    static const wchar_t *const kDlls[] = {
        L"ntdll.dll",
        L"kernelbase.dll",
        L"kernel32.dll",
        L"user32.dll",
        L"gdi32.dll",
        L"gdi32full.dll",
        L"opengl32.dll",
        L"glfw.dll",
        L"lwjgl.dll",
        L"lwjgl_opengl.dll",
        L"java.dll",
        L"jvm.dll",
        L"instrument.dll"
    };
    wchar_t sys32_dir[MAX_PATH + 8];
    wchar_t jdk_bin_dir[MAX_PATH * 2];
    wchar_t lwjgl_dir[MAX_PATH * 2];
    size_t i;

    lt_du_ensure_veh();
    lt_du_lock();
    lt_du_compute_whitelist_dirs(sys32_dir, sizeof(sys32_dir) / sizeof(sys32_dir[0]),
            jdk_bin_dir, sizeof(jdk_bin_dir) / sizeof(jdk_bin_dir[0]),
            lwjgl_dir, sizeof(lwjgl_dir) / sizeof(lwjgl_dir[0]));
    for (i = 0; i < sizeof(kDlls) / sizeof(kDlls[0]); ++i) {
        lt_du_restore_one_dll_filtered(kDlls[i], sys32_dir, jdk_bin_dir, lwjgl_dir, 0, 0);
    }
    lt_du_sync_ro_mirror_locked();
    InterlockedExchange(&g_dll_unhook.initialized, 1);
    if (InterlockedCompareExchange64(&g_dll_unhook.total_restored, 0, 0) > 0) {
        lt_dll_unhook_suspend_foreign_writers();
    }
    lt_du_unlock();

    lt_ntrace_kv_u("DLL_UNHOOK_DONE",
            "restored", (uint64_t)InterlockedCompareExchange64(&g_dll_unhook.total_restored, 0, 0),
            "ranges", (uint64_t)InterlockedCompareExchange(&g_dll_unhook.exec_range_count, 0, 0),
            "watched", (uint64_t)InterlockedCompareExchange(&g_dll_unhook.watch_count, 0, 0));
}

/*
 * Targeted victim-module unhook (inline .text + IAT + GWLP_WNDPROC) for EOSL reinforced execution:
 * ONLY restores hooks whose target lands inside victim_fn_addr's DLL.
 */
static int64_t lt_dll_unhook_restore_victim_fn(uintptr_t victim_fn_addr, HWND hwnd) {
    static const wchar_t *const kDlls[] = {
        L"ntdll.dll",
        L"kernelbase.dll",
        L"kernel32.dll",
        L"user32.dll",
        L"gdi32.dll",
        L"gdi32full.dll",
        L"opengl32.dll",
        L"glfw.dll",
        L"lwjgl.dll",
        L"lwjgl_opengl.dll",
        L"java.dll",
        L"jvm.dll",
        L"instrument.dll"
    };
    wchar_t sys32_dir[MAX_PATH + 8];
    wchar_t jdk_bin_dir[MAX_PATH * 2];
    wchar_t lwjgl_dir[MAX_PATH * 2];
    wchar_t victim_path[MAX_PATH * 2];
    uintptr_t victim_lo = 0, victim_hi = 0;
    uintptr_t own_lo = 0, own_hi = 0;
    int restored = 0;
    size_t i;

    victim_path[0] = L'\0';
    if (!lt_du_get_module_bounds_for_addr(victim_fn_addr, &victim_lo, &victim_hi, victim_path, sizeof(victim_path) / sizeof(victim_path[0]))) {
        return 0;
    }
    if (lt_du_get_module_bounds_for_addr((uintptr_t)&lt_dll_unhook_restore_victim_fn, &own_lo, &own_hi, NULL, 0)) {
        if (victim_lo == own_lo) return 0;
    }
    lt_du_compute_whitelist_dirs(sys32_dir, sizeof(sys32_dir) / sizeof(sys32_dir[0]),
            jdk_bin_dir, sizeof(jdk_bin_dir) / sizeof(jdk_bin_dir[0]),
            lwjgl_dir, sizeof(lwjgl_dir) / sizeof(lwjgl_dir[0]));
    if (victim_path[0] && lt_du_is_whitelisted_dll_path(victim_path, sys32_dir, jdk_bin_dir, lwjgl_dir)) {
        return 0;
    }

    if (hwnd != NULL) {
        LONG_PTR cur, orig;
        if (!IsWindow(hwnd)) return 0;
        cur = GetWindowLongPtrW(hwnd, GWLP_WNDPROC);
        orig = GetClassLongPtrW(hwnd, GCLP_WNDPROC);
        if ((uintptr_t)cur >= victim_lo && (uintptr_t)cur < victim_hi && orig != 0 && cur != orig) {
            SetWindowLongPtrW(hwnd, GWLP_WNDPROC, orig);
            return 0x10000LL;
        }
        return 0;
    }

    lt_du_ensure_veh();
    lt_du_lock();
    for (i = 0; i < sizeof(kDlls) / sizeof(kDlls[0]); ++i) {
        restored += lt_du_restore_one_dll_filtered(kDlls[i], sys32_dir, jdk_bin_dir, lwjgl_dir, victim_lo, victim_hi);
    }
    if (restored > 0) {
        lt_du_sync_ro_mirror_locked();
    }
    lt_du_unlock();
    return (int64_t)restored;
}

typedef LONG (NTAPI *pfn_NtQueryInformationThread)(HANDLE, ULONG, PVOID, ULONG, PULONG);

/*
 * Secondary escalation: ONLY invoked if a watched DLL prologue is re-tampered AFTER our
 * NtProtectVirtualMemory write-gate is active (meaning a foreign native thread bypassed ntdll
 * via direct syscalls). Suspends pure-foreign native threads whose Win32StartAddress AND Rip
 * are strictly outside every whitelisted System32/JDK/self module.
 */
static void lt_dll_unhook_suspend_foreign_writers(void) {
    LONG64 now_ms = (LONG64)GetTickCount64();
    LONG64 prev_ms = InterlockedCompareExchange64(&g_dll_unhook.last_suspend_ms, 0, 0);
    DWORD tids[1024];
    int n_tids;
    DWORD self_tid = GetCurrentThreadId();
    wchar_t sys32_dir[MAX_PATH + 8];
    wchar_t jdk_bin_dir[MAX_PATH * 2];
    wchar_t lwjgl_dir[MAX_PATH * 2];

    if (prev_ms > 0 && (now_ms - prev_ms) < 500LL) return;
    InterlockedExchange64(&g_dll_unhook.last_suspend_ms, now_ms);

    lt_du_compute_whitelist_dirs(sys32_dir, sizeof(sys32_dir) / sizeof(sys32_dir[0]),
            jdk_bin_dir, sizeof(jdk_bin_dir) / sizeof(jdk_bin_dir[0]),
            lwjgl_dir, sizeof(lwjgl_dir) / sizeof(lwjgl_dir[0]));

    n_tids = lt_vm_enum_self_threads(tids, 1024);
    if (n_tids <= 0) return;

    for (int ti = 0; ti < n_tids; ++ti) {
        HANDLE hThr;
        void *start_addr = NULL;
        DWORD tid = tids[ti];
        if (tid == 0 || tid == self_tid || lt_is_protected_tid(tid)) continue;

        hThr = lt_vm_open_thread(THREAD_QUERY_INFORMATION | THREAD_SUSPEND_RESUME | THREAD_GET_CONTEXT, tid);
        if (!hThr) continue;

        /* ThreadQuerySetWin32StartAddress = 9 */
        if (lt_vm_query_info_thread(hThr, 9u, &start_addr, sizeof(start_addr), NULL) >= 0 && start_addr != NULL) {
            if (!lt_du_is_whitelisted_mod_addr(start_addr)) {
                HMODULE hMod = NULL;
                int trusted_start = 0;
                if (GetModuleHandleExW(
                        GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                        (LPCWSTR)start_addr, &hMod) && hMod != NULL) {
                    wchar_t mpath[MAX_PATH * 2];
                    if (GetModuleFileNameW(hMod, mpath, sizeof(mpath) / sizeof(mpath[0])) > 0) {
                        if (lt_du_is_whitelisted_dll_path(mpath, sys32_dir, jdk_bin_dir, lwjgl_dir)) {
                            trusted_start = 1;
                        }
                    }
                }
                if (!trusted_start) {
                    /* Only suspend if thread is not currently inside System32/JDK (avoids loader lock). */
                    CONTEXT ctx;
                    memset(&ctx, 0, sizeof(ctx));
                    ctx.ContextFlags = CONTEXT_CONTROL;
                    if (lt_vm_suspend_thread(hThr, NULL) >= 0) {
                        int safe_to_keep_suspended = 0;
                        if (GetThreadContext(hThr, &ctx) && ctx.Rip >= 0x10000ULL) {
                            void *rip_p = (void *)(uintptr_t)ctx.Rip;
                            if (!lt_du_is_whitelisted_mod_addr(rip_p) && !lt_du_is_win32_wrapper_addr(rip_p)) {
                                safe_to_keep_suspended = 1;
                            }
                        }
                        if (safe_to_keep_suspended) {
                            InterlockedIncrement64(&g_dll_unhook.total_suspended_writers);
                        } else {
                            lt_vm_resume_thread(hThr, NULL);
                        }
                    }
                }
            }
        }
        CloseHandle(hThr);
    }
}

/*
 * Fast (<0.05ms) periodic patrol called from the shield watchdog while AllReturn is active.
 */
static void lt_dll_unhook_verify_and_heal(int allow_suspend_writers) {
    LONG cnt, i;
    int drifted = 0;
    const lt_du_watch_t *watch_arr;
    const lt_du_ro_mirror_t *ro;
    if (!InterlockedCompareExchange(&g_dll_unhook.initialized, 0, 0)) return;
    if (InterlockedCompareExchange(&g_dll_unhook.lock, 1, 0) != 0) return;
    ro = g_du_ro_mirror;
    if (ro && lt_mem_readable(ro, sizeof(uint64_t) + sizeof(LONG) * 2) && ro->magic == LT_DU_RO_MAGIC) {
        cnt = ro->watch_count;
        if (cnt < 0) cnt = 0;
        if (cnt > LT_DU_MAX_WATCH) cnt = LT_DU_MAX_WATCH;
        watch_arr = ro->watch;
        if (g_dll_unhook.watch_count != cnt) {
            InterlockedExchange(&g_dll_unhook.watch_count, cnt);
        }
    } else {
        cnt = InterlockedCompareExchange(&g_dll_unhook.watch_count, 0, 0);
        watch_arr = g_dll_unhook.watch;
    }
    for (i = 0; i < cnt; ++i) {
        const lt_du_watch_t *w = &watch_arr[i];
        if (!w->target || w->len == 0) continue;
        if (MH_IsOwnHookTarget((LPCVOID)w->target, w->len)) continue;
        if (!lt_mem_readable((const void *)w->target, w->len)) continue;
        if (memcmp((const void *)w->target, w->clean, w->len) != 0) {
            if (lt_du_atomic_write_code((void *)w->target, w->clean, w->len)) {
                if (w->is_hotpatch) {
                    lt_du_atomic_write_code((void *)(w->target - 5u), w->clean_above, 5u);
                }
                InterlockedIncrement64(&g_dll_unhook.total_drift_heals);
                drifted++;
            }
        }
    }
    if (drifted > 0 && allow_suspend_writers) {
        lt_dll_unhook_suspend_foreign_writers();
        /* Re-verify once after suspending any direct-syscall foreign writers. */
        for (i = 0; i < cnt; ++i) {
            const lt_du_watch_t *w = &watch_arr[i];
            if (!w->target || w->len == 0 || MH_IsOwnHookTarget((LPCVOID)w->target, w->len)) continue;
            if (lt_mem_readable((const void *)w->target, w->len)
                    && memcmp((const void *)w->target, w->clean, w->len) != 0) {
                lt_du_atomic_write_code((void *)w->target, w->clean, w->len);
                if (w->is_hotpatch) {
                    lt_du_atomic_write_code((void *)(w->target - 5u), w->clean_above, 5u);
                }
            }
        }
    }
    lt_du_unlock();
}

#endif
