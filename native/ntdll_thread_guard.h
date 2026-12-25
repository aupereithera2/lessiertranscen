#ifndef LESSIER_NTDLL_THREAD_GUARD_H
#define LESSIER_NTDLL_THREAD_GUARD_H

#include <windows.h>
#include <stdint.h>
#include <string.h>
#include "MinHook.h"
#include "lt_proc_guard.h"

#define LT_MAX_PROT_TIDS 64
#define LT_MAX_EXTRA_PROT_RANGES 64
#define LT_MAX_CODEHEAPS 16

typedef LONG (NTAPI *pfn_NtSuspendThread)(HANDLE, PULONG);
typedef LONG (NTAPI *pfn_NtResumeThread)(HANDLE, PULONG);
typedef LONG (NTAPI *pfn_NtSuspendProcess)(HANDLE);
typedef LONG (NTAPI *pfn_NtTerminateThread)(HANDLE, LONG);
typedef LONG (NTAPI *pfn_NtSetContextThread)(HANDLE, PCONTEXT);
typedef LONG (NTAPI *pfn_NtTerminateProcess)(HANDLE, LONG);
typedef LONG (NTAPI *pfn_NtProtectVirtualMemory)(HANDLE, PVOID *, PSIZE_T, ULONG, PULONG);
typedef LONG (NTAPI *pfn_NtWriteVirtualMemory)(HANDLE, PVOID, PVOID, SIZE_T, PSIZE_T);
typedef LONG (NTAPI *pfn_NtFreeVirtualMemory)(HANDLE, PVOID *, PSIZE_T, ULONG);
typedef LONG (NTAPI *pfn_NtOpenSection)(PHANDLE, ACCESS_MASK, PVOID);
typedef LONG (NTAPI *pfn_NtUnmapViewOfSection)(HANDLE, PVOID);
typedef LONG (NTAPI *pfn_NtOpenProcess)(PHANDLE, ACCESS_MASK, PVOID, PVOID);
typedef LONG (NTAPI *pfn_NtQueueApcThread)(HANDLE, PVOID, PVOID, PVOID, PVOID);
typedef LONG (NTAPI *pfn_NtQueueApcThreadEx)(HANDLE, HANDLE, PVOID, PVOID, PVOID, PVOID);
typedef LONG (NTAPI *pfn_NtTerminateJobObject)(HANDLE, LONG);
typedef PVOID (NTAPI *pfn_RtlAddVectoredExceptionHandler)(ULONG, PVECTORED_EXCEPTION_HANDLER);
typedef ULONG (NTAPI *pfn_RtlRemoveVectoredExceptionHandler)(PVOID);
typedef PVOID (NTAPI *pfn_RtlAddVectoredContinueHandler)(ULONG, PVECTORED_EXCEPTION_HANDLER);
typedef LONG (NTAPI *pfn_NtSetInformationThread)(HANDLE, ULONG, PVOID, ULONG);
typedef LONG (NTAPI *pfn_NtSetInformationProcess)(HANDLE, ULONG, PVOID, ULONG);
typedef LONG (NTAPI *pfn_NtContinue)(PCONTEXT, BOOLEAN);
typedef LONG (NTAPI *pfn_NtContinueEx)(PCONTEXT, PVOID);
typedef LONG (NTAPI *pfn_NtOpenFile)(PHANDLE, ACCESS_MASK, PVOID, PVOID, ULONG, ULONG);
typedef LONG (NTAPI *pfn_NtCreateFile)(
    PHANDLE, ACCESS_MASK, PVOID, PVOID, PLARGE_INTEGER, ULONG, ULONG, ULONG, ULONG, PVOID, ULONG);
typedef LONG (NTAPI *pfn_NtCreateUserProcess)(
    PHANDLE, PHANDLE, ACCESS_MASK, ACCESS_MASK, PVOID, PVOID, ULONG, ULONG, PVOID, PVOID, PVOID);
typedef HANDLE (WINAPI *pfn_CreateFileW)(
    LPCWSTR, DWORD, DWORD, LPSECURITY_ATTRIBUTES, DWORD, DWORD, HANDLE);
typedef BOOL (WINAPI *pfn_CreateProcessW)(
    LPCWSTR, LPWSTR, LPSECURITY_ATTRIBUTES, LPSECURITY_ATTRIBUTES, BOOL, DWORD, LPVOID, LPCWSTR, LPSTARTUPINFOW, LPPROCESS_INFORMATION);
typedef BOOL (WINAPI *pfn_CreateProcessA)(
    LPCSTR, LPSTR, LPSECURITY_ATTRIBUTES, LPSECURITY_ATTRIBUTES, BOOL, DWORD, LPVOID, LPCSTR, LPSTARTUPINFOA, LPPROCESS_INFORMATION);
typedef void (__stdcall *pfn_JVM_SuspendThread)(void *, void *);
typedef void (__stdcall *pfn_JVM_StopThread)(void *, void *, void *);
typedef void (__cdecl *pfn_JVM_Halt)(int);
typedef void (WINAPI *pfn_ExitProcess)(UINT);
typedef void (NTAPI *pfn_RtlExitUserProcess)(LONG);
typedef void (WINAPI *pfn_RaiseFailFastException)(PEXCEPTION_RECORD, PCONTEXT, DWORD);
typedef void (__cdecl *pfn_c_exit)(int);
typedef void (__cdecl *pfn_c_abort)(void);

typedef struct {
    uintptr_t base;
    size_t    size;
    DWORD     desired_prot;
} lt_prot_range_t;

typedef struct {
    uintptr_t mem_ptr;
    size_t    low_off;
    size_t    high_off;
    uintptr_t scan_cursor;
} lt_codeheap_t;

typedef struct {
    volatile LONG installed;
    volatile LONG prot_tids[LT_MAX_PROT_TIDS];
    volatile LONG64 blocked_ops;
    volatile LONG64 healed_hooks;
    volatile LONG64 neutralized_syscalls;
    volatile LONG all_return_active;
    volatile LONG user_exit_armed;
    volatile DWORD dbg_guard_pid;
    DWORD tls_in_self_spawn;
    volatile LONG raw_input_started;
    volatile LONG raw_input_ready;
    volatile LONG real_alt_down;
    volatile LONG64 real_alt_down_ms;
    volatile LONG64 last_real_x_click_ms;
    volatile LONG64 last_real_x_click_sig;
    volatile LONG64 last_real_alt_f4_ms;
    volatile LONG64 last_real_alt_f4_sig;
    volatile LONG64 last_real_ui_input_ms;
    volatile LONG64 last_real_ui_input_sig;

    lt_prot_range_t extra_ranges[LT_MAX_EXTRA_PROT_RANGES];
    volatile LONG   extra_range_count;
    volatile LONG   extra_reg_lock;
    lt_codeheap_t   codeheaps[LT_MAX_CODEHEAPS];
    volatile LONG   codeheap_count;
    volatile LONG64 last_full_scan_ms;

    HMODULE mod_self;
    HMODULE mod_exe;
    uintptr_t self_base;
    size_t self_size;
    HMODULE mod_jvm;
    HMODULE mod_java;
    HMODULE mod_instrument;
    HMODULE mod_ntdll;
    HMODULE mod_kernel32;
    HMODULE mod_kernelbase;
    HMODULE mod_ucrtbase;
    HMODULE mod_msvcrt;
    wchar_t jdk_bin_dir[512];
    size_t  jdk_bin_dir_len;
    wchar_t win_sys_dir[512];
    size_t  win_sys_dir_len;

    pfn_NtSuspendThread orig_nt_suspend_thread;
    pfn_NtResumeThread fn_nt_resume_thread;
    pfn_NtSuspendProcess orig_nt_suspend_process;
    pfn_NtTerminateThread orig_nt_terminate_thread;
    pfn_NtSetContextThread orig_nt_set_context_thread;
    pfn_NtTerminateProcess orig_nt_terminate_process;
    pfn_NtProtectVirtualMemory orig_nt_protect_vm;
    pfn_NtWriteVirtualMemory orig_nt_write_vm;
    pfn_NtFreeVirtualMemory orig_nt_free_vm;
    pfn_NtOpenSection orig_nt_open_section;
    pfn_NtUnmapViewOfSection orig_nt_unmap_view;
    pfn_NtOpenProcess orig_nt_open_process;
    pfn_NtQueueApcThread orig_nt_queue_apc;
    pfn_NtQueueApcThreadEx orig_nt_queue_apc_ex;
    pfn_NtTerminateJobObject orig_nt_terminate_job;
    pfn_RtlAddVectoredExceptionHandler orig_rtl_add_veh;
    pfn_RtlRemoveVectoredExceptionHandler orig_rtl_remove_veh;
    pfn_RtlAddVectoredContinueHandler orig_rtl_add_vch;
    pfn_NtSetInformationThread orig_nt_set_info_thread;
    pfn_NtSetInformationProcess orig_nt_set_info_process;
    pfn_NtContinue orig_nt_continue;
    pfn_NtContinueEx orig_nt_continue_ex;
    pfn_NtOpenFile orig_nt_open_file;
    pfn_NtCreateFile orig_nt_create_file;
    pfn_NtCreateUserProcess orig_nt_create_user_process;
    pfn_NtCreateProcessEx orig_nt_create_process_ex;
    pfn_NtCreateProcess orig_nt_create_process;
    pfn_CreateFileW orig_kb_create_file_w;
    pfn_CreateFileW orig_k32_create_file_w;
    int k32_cfw_hooked;
    pfn_CreateProcessInternalW orig_kb_create_process_internal_w;
    pfn_CreateProcessW orig_kb_create_process_w;
    pfn_CreateProcessA orig_kb_create_process_a;
    pfn_CreateProcessW orig_k32_create_process_w;
    pfn_CreateProcessA orig_k32_create_process_a;
    pfn_ExitProcess orig_k32_exit_process;
    pfn_ExitProcess orig_kb_exit_process;
    pfn_RtlExitUserProcess orig_rtl_exit_user_process;
    pfn_RaiseFailFastException orig_raise_fail_fast;
    pfn_c_exit orig_ucrt_exit;
    pfn_c_exit orig_ucrt_exit_fn;
    pfn_c_exit orig_ucrt_Exit_fn;
    pfn_c_exit orig_ucrt_quick_exit;
    pfn_c_abort orig_ucrt_abort;
    pfn_c_exit orig_msvcrt_exit;
    pfn_c_exit orig_msvcrt_exit_fn;
    pfn_c_abort orig_msvcrt_abort;

    pfn_JVM_SuspendThread orig_jvm_suspend_thread;
    pfn_JVM_StopThread orig_jvm_stop_thread;
    pfn_JVM_Halt orig_jvm_halt;

    ptrdiff_t off_thread_eetop;
    ptrdiff_t off_jt_osthread;
    ptrdiff_t off_ost_tid;
    jvmtiEnv *ti;
    const struct jvmtiInterface_1_ *ti_api;
    lt_vm_t *vm;
    lt_ref gate_mirror_ref;
    void *allow_thread_ctrl_mid;
    void *allow_process_mid;
    void *allow_exit_mid;
    DWORD tls_in_gate;

    int hooked_ntdll;
    int hooked_jvm;
} lt_thread_guard_t;

static lt_thread_guard_t g_tguard;

#define LT_TG_SEALED_MAGIC 0x4C545447u
#define LT_MAX_OWN_VEHS 8

/* PAGE_READONLY sealed control vault: holds authoritative copies of protected TIDs,
   protected memory ranges, own VEH handles, user_exit_armed, dbg_guard_pid,
   golden .text metadata, and per-boot HMAC secrets so writable .data tampering fails. */
typedef struct {
    uint32_t        magic;
    uint32_t        reserved;
    uint64_t        exit_secret;
    uint64_t        input_secret;
    LONG            user_exit_armed;
    DWORD           dbg_guard_pid;
    uint64_t        user_exit_sig;
    LONG            extra_range_count;
    LONG            own_veh_count;
    uintptr_t       self_text_base;
    size_t          self_text_size;
    uint8_t        *self_text_golden;
    size_t          self_text_golden_alloc;
    DWORD           prot_tids[LT_MAX_PROT_TIDS];
    PVOID           own_veh_handles[LT_MAX_OWN_VEHS];
    lt_prot_range_t extra_ranges[LT_MAX_EXTRA_PROT_RANGES];
} lt_tguard_sealed_t;

static lt_tguard_sealed_t *g_tg_sealed = NULL;
static volatile LONG g_tg_sealed_lock = 0;

#define LT_TG_RO_MAGIC 0x4C54524Fu

typedef struct {
    pfn_NtSuspendThread orig_nt_suspend_thread;
    pfn_NtSuspendProcess orig_nt_suspend_process;
    pfn_NtTerminateThread orig_nt_terminate_thread;
    pfn_NtSetContextThread orig_nt_set_context_thread;
    pfn_NtTerminateProcess orig_nt_terminate_process;
    pfn_NtProtectVirtualMemory orig_nt_protect_vm;
    pfn_NtWriteVirtualMemory orig_nt_write_vm;
    pfn_NtFreeVirtualMemory orig_nt_free_vm;
    pfn_NtOpenSection orig_nt_open_section;
    pfn_NtUnmapViewOfSection orig_nt_unmap_view;
    pfn_NtOpenProcess orig_nt_open_process;
    pfn_NtQueueApcThread orig_nt_queue_apc;
    pfn_NtQueueApcThreadEx orig_nt_queue_apc_ex;
    pfn_NtTerminateJobObject orig_nt_terminate_job;
    pfn_RtlAddVectoredExceptionHandler orig_rtl_add_veh;
    pfn_RtlRemoveVectoredExceptionHandler orig_rtl_remove_veh;
    pfn_RtlAddVectoredContinueHandler orig_rtl_add_vch;
    pfn_NtSetInformationThread orig_nt_set_info_thread;
    pfn_NtSetInformationProcess orig_nt_set_info_process;
    pfn_NtContinue orig_nt_continue;
    pfn_NtContinueEx orig_nt_continue_ex;
    pfn_NtOpenFile orig_nt_open_file;
    pfn_NtCreateFile orig_nt_create_file;
    pfn_NtCreateUserProcess orig_nt_create_user_process;
    pfn_NtCreateProcessEx orig_nt_create_process_ex;
    pfn_NtCreateProcess orig_nt_create_process;
    pfn_CreateFileW orig_kb_create_file_w;
    pfn_CreateFileW orig_k32_create_file_w;
    pfn_CreateProcessInternalW orig_kb_create_process_internal_w;
    pfn_CreateProcessW orig_kb_create_process_w;
    pfn_CreateProcessA orig_kb_create_process_a;
    pfn_CreateProcessW orig_k32_create_process_w;
    pfn_CreateProcessA orig_k32_create_process_a;
    pfn_ExitProcess orig_k32_exit_process;
    pfn_ExitProcess orig_kb_exit_process;
    pfn_RtlExitUserProcess orig_rtl_exit_user_process;
    pfn_RaiseFailFastException orig_raise_fail_fast;
    pfn_c_exit orig_ucrt_exit;
    pfn_c_exit orig_ucrt_exit_fn;
    pfn_c_exit orig_ucrt_Exit_fn;
    pfn_c_exit orig_ucrt_quick_exit;
    pfn_c_abort orig_ucrt_abort;
    pfn_c_exit orig_msvcrt_exit;
    pfn_c_exit orig_msvcrt_exit_fn;
    pfn_c_abort orig_msvcrt_abort;
    pfn_JVM_SuspendThread orig_jvm_suspend_thread;
    pfn_JVM_StopThread orig_jvm_stop_thread;
    pfn_JVM_Halt orig_jvm_halt;
} lt_tg_origs_t;

/* Dedicated 4KB PAGE_READONLY anchor page: locks security-critical pointers, hook
   trampolines, self image bounds, JVM gate references, dbg guard handle/magic, and
   own JAR baseline so writable .data tampering cannot null or hijack them. */
typedef union {
    struct {
        uint32_t            magic;
        uint32_t            gate_bound;
        lt_tguard_sealed_t *sealed;
        uintptr_t           self_base;
        size_t              self_size;
        HMODULE             mod_self;
        lt_ref              gate_mirror_ref;
        void               *allow_thread_ctrl_mid;
        void               *allow_process_mid;
        void               *allow_exit_mid;
        HANDLE              dbg_guard_handle;
        DWORD               dbg_guard_pid;
        uint64_t            fastfail_magic;
        LONG                own_jar_locked;
        LONG                boot_jar_baseline_ready;
        uint64_t            boot_jar_full_size;
        uint8_t             boot_jar_full_sha256[32];
        wchar_t             own_jar_wpath[1024];
        lt_tg_origs_t       orig;
    } s;
    uint8_t pad[4096];
} lt_tg_ro_anchor_t;

_Static_assert(sizeof(lt_tg_ro_anchor_t) == 4096, "lt_tg_ro_anchor_t must fit in 4KB");
static lt_tg_ro_anchor_t g_tg_ro_anchor __attribute__((aligned(4096)));
static volatile LONG g_tg_ro_lock = 0;

#define LT_ORIG(field) \
    ((g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.orig.field) \
        ? g_tg_ro_anchor.s.orig.field : g_tguard.field)

static int lt_ro_anchor_begin_write(void) {
    DWORD oldp = 0;
    while (InterlockedCompareExchange(&g_tg_ro_lock, 1, 0) != 0) {
        YieldProcessor();
    }
    if (!lt_vm_protect(&g_tg_ro_anchor, sizeof(g_tg_ro_anchor), PAGE_READWRITE, &oldp)) {
        InterlockedExchange(&g_tg_ro_lock, 0);
        return 0;
    }
    return 1;
}

static void lt_ro_anchor_end_write(void) {
    DWORD tmp = 0;
    g_tg_ro_anchor.s.magic = LT_TG_RO_MAGIC;
    MemoryBarrier();
    lt_vm_protect(&g_tg_ro_anchor, sizeof(g_tg_ro_anchor), PAGE_READONLY, &tmp);
    InterlockedExchange(&g_tg_ro_lock, 0);
}

static lt_tguard_sealed_t *lt_get_sealed_vault(void) {
    if (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.sealed != NULL) {
        return g_tg_ro_anchor.s.sealed;
    }
    return g_tg_sealed;
}

static uint64_t lt_mix64(uint64_t x, uint64_t k) {
    uint64_t z = x ^ k ^ 0x9E3779B97F4A7C15ULL;
    z = (z ^ (z >> 30)) * 0xBF58476D1CE4E5B9ULL;
    z = (z ^ (z >> 27)) * 0x94D049BB133111EBULL;
    return z ^ (z >> 31);
}

static void lt_tg_sealed_acquire(void) {
    while (InterlockedCompareExchange(&g_tg_sealed_lock, 1, 0) != 0) {
        YieldProcessor();
    }
}

static void lt_tg_sealed_release(void) {
    InterlockedExchange(&g_tg_sealed_lock, 0);
}

static lt_tguard_sealed_t *lt_tg_sealed_ensure_writable_locked(void) {
    DWORD oldp = 0;
    lt_tguard_sealed_t *cur = lt_get_sealed_vault();
    if (cur == NULL) {
        lt_tguard_sealed_t *v = (lt_tguard_sealed_t *)lt_vm_alloc(
                NULL, 4096, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
        if (!v) return NULL;
        memset(v, 0, sizeof(*v));
        uint64_t s1 = ((uint64_t)GetTickCount64() << 19) ^ ((uint64_t)GetCurrentProcessId() * 0x9E3779B97F4A7C15ULL) ^ ((uintptr_t)v);
        uint64_t s2 = ((uint64_t)GetTickCount64() << 31) ^ ((uint64_t)GetCurrentThreadId() * 0xBF58476D1CE4E5B9ULL) ^ 0xD6E8FEB86659FD93ULL;
        v->exit_secret = lt_mix64(s1, 0xA55A1337C0DECAFEULL);
        v->input_secret = lt_mix64(s2, 0x5A3C96F0F1E2D3C4ULL);
        v->magic = LT_TG_SEALED_MAGIC;
        MemoryBarrier();
        g_tg_sealed = v;
        if (lt_ro_anchor_begin_write()) {
            g_tg_ro_anchor.s.sealed = v;
            lt_ro_anchor_end_write();
        }
        return v;
    }
    if (g_tg_sealed != cur) g_tg_sealed = cur;
    if (!lt_vm_protect(cur, 4096, PAGE_READWRITE, &oldp)) {
        return NULL;
    }
    return cur;
}

static void lt_tg_sealed_reseal_locked(void) {
    DWORD tmp = 0;
    lt_tguard_sealed_t *cur = lt_get_sealed_vault();
    if (cur != NULL) {
        MemoryBarrier();
        lt_vm_protect(cur, 4096, PAGE_READONLY, &tmp);
    }
}

static uintptr_t lt_tguard_get_sealed_prot_tids_addr(void) {
    uintptr_t addr = 0;
    lt_tg_sealed_acquire();
    lt_tguard_sealed_t *v = lt_tg_sealed_ensure_writable_locked();
    if (v) {
        addr = (uintptr_t)&v->prot_tids[0];
        lt_tg_sealed_reseal_locked();
    }
    lt_tg_sealed_release();
    return addr;
}

static void lt_tguard_seal_self_bounds(uintptr_t base, size_t size, HMODULE mod_self) {
    if (lt_ro_anchor_begin_write()) {
        if (base >= 0x10000ULL && size > 0) {
            g_tg_ro_anchor.s.self_base = base;
            g_tg_ro_anchor.s.self_size = size;
        }
        if (mod_self != NULL) {
            g_tg_ro_anchor.s.mod_self = mod_self;
        }
        lt_ro_anchor_end_write();
    }
}

static void lt_tguard_seal_dbg_guard_info(DWORD pid, HANDLE hGuard, uint64_t magic) {
    if (lt_ro_anchor_begin_write()) {
        g_tg_ro_anchor.s.dbg_guard_pid = pid;
        g_tg_ro_anchor.s.dbg_guard_handle = hGuard;
        if (magic != 0) {
            g_tg_ro_anchor.s.fastfail_magic = magic;
        }
        lt_ro_anchor_end_write();
    }
}

static void lt_tguard_seal_own_jar_path(const wchar_t *wpath) {
    if (!wpath || !wpath[0]) return;
    if (lt_ro_anchor_begin_write()) {
        if (g_tg_ro_anchor.s.own_jar_locked == 0) {
            size_t n = wcslen(wpath);
            if (n > 1020) n = 1020;
            memcpy(g_tg_ro_anchor.s.own_jar_wpath, wpath, n * sizeof(wchar_t));
            g_tg_ro_anchor.s.own_jar_wpath[n] = L'\0';
            g_tg_ro_anchor.s.own_jar_locked = 1;
        }
        lt_ro_anchor_end_write();
    }
}

static void lt_tguard_seal_jar_baseline(uint64_t fsize, const uint8_t sha[32]) {
    if (!sha || fsize == 0) return;
    if (lt_ro_anchor_begin_write()) {
        if (g_tg_ro_anchor.s.boot_jar_baseline_ready == 0) {
            g_tg_ro_anchor.s.boot_jar_full_size = fsize;
            memcpy(g_tg_ro_anchor.s.boot_jar_full_sha256, sha, 32);
            g_tg_ro_anchor.s.boot_jar_baseline_ready = 1;
        }
        lt_ro_anchor_end_write();
    }
}

static int lt_is_user_exit_armed(void) {
    lt_tguard_sealed_t *v = lt_get_sealed_vault();
    if (v != NULL && v->magic == LT_TG_SEALED_MAGIC) {
        return (v->user_exit_armed == 1 && v->user_exit_sig == lt_mix64(1ULL, v->exit_secret)) ? 1 : 0;
    }
    /* Fail-closed once RO anchor has been initialized: never trust writable .data fallback. */
    if (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC) {
        return 0;
    }
    return InterlockedCompareExchange(&g_tguard.user_exit_armed, 0, 0) != 0 ? 1 : 0;
}

static DWORD lt_get_sealed_dbg_guard_pid(void) {
    if (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.dbg_guard_pid != 0) {
        return g_tg_ro_anchor.s.dbg_guard_pid;
    }
    lt_tguard_sealed_t *v = lt_get_sealed_vault();
    if (v != NULL && v->magic == LT_TG_SEALED_MAGIC && v->dbg_guard_pid != 0) {
        return v->dbg_guard_pid;
    }
    return g_tguard.dbg_guard_pid;
}

static DWORD lt_ro_get_dbg_guard_pid(void) {
    return lt_get_sealed_dbg_guard_pid();
}

static HANDLE lt_ro_get_dbg_guard_handle(void) {
    if (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.dbg_guard_handle != NULL) {
        return g_tg_ro_anchor.s.dbg_guard_handle;
    }
    return NULL;
}

static uint64_t lt_ro_get_fastfail_magic(void) {
    if (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.fastfail_magic != 0) {
        return g_tg_ro_anchor.s.fastfail_magic;
    }
    return 0;
}

static int lt_ro_copy_prot_tids(DWORD *out, int max_out) {
    int n = 0;
    if (!out || max_out <= 0) return 0;
    lt_tguard_sealed_t *v = lt_get_sealed_vault();
    if (v != NULL && v->magic == LT_TG_SEALED_MAGIC) {
        for (int i = 0; i < LT_MAX_PROT_TIDS && n < max_out; ++i) {
            if (v->prot_tids[i] != 0) {
                out[n++] = v->prot_tids[i];
            }
        }
        return n;
    }
    for (int i = 0; i < LT_MAX_PROT_TIDS && n < max_out; ++i) {
        DWORD tid = (DWORD)InterlockedCompareExchange(&g_tguard.prot_tids[i], 0, 0);
        if (tid != 0) out[n++] = tid;
    }
    return n;
}

static void lt_tguard_set_dbg_guard_pid(DWORD pid) {
    lt_tg_sealed_acquire();
    lt_tguard_sealed_t *v = lt_tg_sealed_ensure_writable_locked();
    if (v) {
        v->dbg_guard_pid = pid;
        lt_tg_sealed_reseal_locked();
    }
    lt_tg_sealed_release();
}

static void lt_register_own_veh_handle(PVOID h) {
    if (!h) return;
    lt_tg_sealed_acquire();
    lt_tguard_sealed_t *v = lt_tg_sealed_ensure_writable_locked();
    if (v) {
        int dup = 0;
        for (LONG i = 0; i < v->own_veh_count && i < LT_MAX_OWN_VEHS; ++i) {
            if (v->own_veh_handles[i] == h) { dup = 1; break; }
        }
        if (!dup && v->own_veh_count < LT_MAX_OWN_VEHS) {
            v->own_veh_handles[v->own_veh_count++] = h;
        }
        lt_tg_sealed_reseal_locked();
    }
    lt_tg_sealed_release();
}

static int lt_is_own_veh_handle(PVOID h) {
    lt_tguard_sealed_t *v = lt_get_sealed_vault();
    if (!h || !v || v->magic != LT_TG_SEALED_MAGIC) return 0;
    LONG cnt = v->own_veh_count;
    if (cnt > LT_MAX_OWN_VEHS) cnt = LT_MAX_OWN_VEHS;
    for (LONG i = 0; i < cnt; ++i) {
        if (v->own_veh_handles[i] == h) return 1;
    }
    return 0;
}

static void lt_register_protected_range(uintptr_t base, size_t size, DWORD desired_prot);

static void lt_capture_self_text_golden(uintptr_t textBase, size_t textSize) {
    if (textBase < 0x10000ULL || textSize < 64u || textSize > 8u * 1024u * 1024u) return;
    lt_tg_sealed_acquire();
    lt_tguard_sealed_t *v = lt_tg_sealed_ensure_writable_locked();
    if (!v) { lt_tg_sealed_release(); return; }
    if (v->self_text_golden != NULL) {
        lt_tg_sealed_reseal_locked();
        lt_tg_sealed_release();
        return;
    }
    size_t allocSz = (textSize + 0xFFFu) & ~(size_t)0xFFFu;
    uint8_t *copy = (uint8_t *)lt_vm_alloc(NULL, allocSz, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    if (copy) {
        DWORD tmp = 0;
        memcpy(copy, (const void *)textBase, textSize);
        lt_vm_protect(copy, allocSz, PAGE_READONLY, &tmp);
        v->self_text_base = textBase;
        v->self_text_size = textSize;
        v->self_text_golden = copy;
        v->self_text_golden_alloc = allocSz;
    }
    lt_tg_sealed_reseal_locked();
    lt_tg_sealed_release();
    if (copy) {
        lt_register_protected_range((uintptr_t)copy, allocSz, PAGE_READONLY);
    }
}

static UINT lt_verify_and_heal_self_text(void) {
    lt_tguard_sealed_t *v = lt_get_sealed_vault();
    UINT healed = 0;
    if (!v || v->magic != LT_TG_SEALED_MAGIC || !v->self_text_golden || !v->self_text_base || !v->self_text_size) {
        return 0;
    }
    if (memcmp((const void *)v->self_text_base, v->self_text_golden, v->self_text_size) == 0) {
        return 0;
    }
    /* Restore only modified pages inside our .text section and re-seal RX. */
    size_t off = 0;
    while (off < v->self_text_size) {
        size_t chunk = v->self_text_size - off;
        if (chunk > 4096u) chunk = 4096u;
        uint8_t *dst = (uint8_t *)(v->self_text_base + off);
        const uint8_t *src = v->self_text_golden + off;
        if (memcmp(dst, src, chunk) != 0) {
            DWORD oldp = 0, tmp = 0;
            if (lt_vm_protect(dst, chunk, PAGE_EXECUTE_READWRITE, &oldp)) {
                memcpy(dst, src, chunk);
                lt_vm_protect(dst, chunk, PAGE_EXECUTE_READ, &tmp);
                FlushInstructionCache(GetCurrentProcess(), dst, chunk);
                healed++;
            }
        }
        off += chunk;
    }
    return healed;
}

static void lt_tguard_bind_jvmti(jvmtiEnv *ti, const struct jvmtiInterface_1_ *api, lt_vm_t *vm) {
    g_tguard.ti = ti;
    g_tguard.ti_api = api;
    if (vm) g_tguard.vm = vm;
    if (g_tguard.tls_in_gate == 0 || g_tguard.tls_in_gate == TLS_OUT_OF_INDEXES) {
        g_tguard.tls_in_gate = TlsAlloc();
    }
}

static void lt_tguard_bind_gate(lt_ref mirror_ref, void *allow_proc_mid, void *allow_thr_mid, void *allow_exit_mid) {
    if (g_tguard.tls_in_gate == 0 || g_tguard.tls_in_gate == TLS_OUT_OF_INDEXES) {
        g_tguard.tls_in_gate = TlsAlloc();
    }
    g_tguard.allow_process_mid = allow_proc_mid;
    g_tguard.allow_thread_ctrl_mid = allow_thr_mid;
    g_tguard.allow_exit_mid = allow_exit_mid;
    MemoryBarrier();
    g_tguard.gate_mirror_ref = mirror_ref;
    if (lt_ro_anchor_begin_write()) {
        g_tg_ro_anchor.s.gate_mirror_ref = mirror_ref;
        g_tg_ro_anchor.s.allow_process_mid = allow_proc_mid;
        g_tg_ro_anchor.s.allow_thread_ctrl_mid = allow_thr_mid;
        g_tg_ro_anchor.s.allow_exit_mid = allow_exit_mid;
        if (mirror_ref && allow_exit_mid) {
            g_tg_ro_anchor.s.gate_bound = 1u;
        }
        lt_ro_anchor_end_write();
    }
}

static void lt_tguard_arm_user_exit(void) {
    InterlockedExchange(&g_tguard.user_exit_armed, 1);
    lt_tg_sealed_acquire();
    lt_tguard_sealed_t *v = lt_tg_sealed_ensure_writable_locked();
    if (v) {
        v->user_exit_armed = 1;
        v->user_exit_sig = lt_mix64(1ULL, v->exit_secret);
        lt_tg_sealed_reseal_locked();
    }
    lt_tg_sealed_release();
}

static int lt_is_point_on_self_close_box(POINT pt) {
    HWND hHit = WindowFromPoint(pt);
    HWND hRoot = hHit ? GetAncestor(hHit, GA_ROOT) : NULL;
    DWORD pid = 0;
    DWORD_PTR hitRes = 0;
    RECT wr, cr;
    POINT ctl;
    if (!hRoot) return 0;
    GetWindowThreadProcessId(hRoot, &pid);
    if (pid != GetCurrentProcessId()) return 0;
    if (SendMessageTimeoutW(
            hRoot, WM_NCHITTEST, 0, MAKELPARAM(pt.x, pt.y),
            SMTO_ABORTIFHUNG | SMTO_NORMAL, 40, &hitRes)
            && hitRes == HTCLOSE) {
        return 1;
    }
    ctl.x = 0;
    ctl.y = 0;
    if (GetWindowRect(hRoot, &wr) && GetClientRect(hRoot, &cr) && ClientToScreen(hRoot, &ctl)) {
        int capH = (int)(ctl.y - wr.top);
        if (capH >= 16 && capH <= 180) {
            int closeW = capH * 2;
            if (closeW < 80) closeW = 80;
            if (closeW > 220) closeW = 220;
            if (pt.y >= wr.top - 2 && pt.y <= ctl.y + 4
                    && pt.x >= wr.right - closeW && pt.x <= wr.right + 2) {
                return 1;
            }
        }
    }
    return 0;
}

static int lt_is_self_window_active_or_under_cursor(POINT pt) {
    DWORD selfPid = GetCurrentProcessId();
    HWND fg = GetForegroundWindow();
    if (fg) {
        DWORD fgPid = 0;
        GetWindowThreadProcessId(fg, &fgPid);
        if (fgPid == selfPid) return 1;
    }
    HWND hHit = WindowFromPoint(pt);
    HWND hRoot = hHit ? GetAncestor(hHit, GA_ROOT) : NULL;
    if (hRoot) {
        DWORD pid = 0;
        GetWindowThreadProcessId(hRoot, &pid);
        if (pid == selfPid) return 1;
    }
    return 0;
}

static void lt_stamp_real_input(volatile LONG64 *tsSlot, volatile LONG64 *sigSlot, LONG64 now, uint64_t tag) {
    lt_tguard_sealed_t *v = lt_get_sealed_vault();
    uint64_t secret = (v && v->magic == LT_TG_SEALED_MAGIC) ? v->input_secret : 0x5A3C96F0F1E2D3C4ULL;
    InterlockedExchange64(tsSlot, now);
    InterlockedExchange64(sigSlot, (LONG64)lt_mix64((uint64_t)now ^ tag, secret));
}

static int lt_check_real_input(volatile LONG64 *tsSlot, volatile LONG64 *sigSlot, LONG64 now, uint64_t tag, LONG64 maxAgeMs) {
    lt_tguard_sealed_t *v = lt_get_sealed_vault();
    uint64_t secret = (v && v->magic == LT_TG_SEALED_MAGIC) ? v->input_secret : 0x5A3C96F0F1E2D3C4ULL;
    LONG64 ts = InterlockedCompareExchange64(tsSlot, 0, 0);
    LONG64 sig = InterlockedCompareExchange64(sigSlot, 0, 0);
    if (ts <= 0 || now < ts || (now - ts) > maxAgeMs) return 0;
    return ((uint64_t)sig == lt_mix64((uint64_t)ts ^ tag, secret)) ? 1 : 0;
}

static int lt_is_cursor_visible(void) {
    CURSORINFO ci;
    ci.cbSize = sizeof(ci);
    return GetCursorInfo(&ci) && ((ci.flags & CURSOR_SHOWING) != 0);
}

static LRESULT CALLBACK lt_raw_input_wndproc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
    if (msg == WM_CLOSE || msg == WM_DESTROY || msg == WM_QUIT) {
        return 0;
    }
    if (msg == WM_INPUT) {
        BYTE buf[256];
        UINT sz = sizeof(buf);
        if (GetRawInputData((HRAWINPUT)lp, RID_INPUT, buf, &sz, sizeof(RAWINPUTHEADER)) != (UINT)-1
                && sz >= sizeof(RAWINPUTHEADER)) {
            const RAWINPUT *ri = (const RAWINPUT *)buf;
            /* Strictly require hDevice != NULL: rejects all software-simulated input
               (SendInput, mouse_event, keybd_event, PostMessage/CloseMainWindow). */
            if (ri->header.hDevice != NULL) {
                LONG64 now = (LONG64)GetTickCount64();
                if (ri->header.dwType == RIM_TYPEMOUSE) {
                    USHORT bf = ri->data.mouse.usButtonFlags;
                    if (bf & (RI_MOUSE_LEFT_BUTTON_DOWN | RI_MOUSE_LEFT_BUTTON_UP)) {
                        POINT pt;
                        if (GetCursorPos(&pt)) {
                            if (lt_is_point_on_self_close_box(pt)) {
                                lt_stamp_real_input(&g_tguard.last_real_x_click_ms, &g_tguard.last_real_x_click_sig, now, 0x1111ULL);
                            } else if (lt_is_cursor_visible() && lt_is_self_window_active_or_under_cursor(pt)) {
                                /* Only stamp UI quit input when the OS cursor is visible (menus/screens),
                                   never during grabbed in-world gameplay clicks! */
                                lt_stamp_real_input(&g_tguard.last_real_ui_input_ms, &g_tguard.last_real_ui_input_sig, now, 0x3333ULL);
                            }
                        }
                    }
                } else if (ri->header.dwType == RIM_TYPEKEYBOARD) {
                    USHORT vk = ri->data.keyboard.VKey;
                    USHORT fl = ri->data.keyboard.Flags;
                    int isUp = (fl & RI_KEY_BREAK) ? 1 : 0;
                    if (vk == VK_MENU || vk == VK_LMENU || vk == VK_RMENU) {
                        InterlockedExchange(&g_tguard.real_alt_down, isUp ? 0 : 1);
                        if (!isUp) {
                            InterlockedExchange64(&g_tguard.real_alt_down_ms, now);
                        }
                    } else if (vk == VK_F4 && !isUp) {
                        LONG altDown = InterlockedCompareExchange(&g_tguard.real_alt_down, 0, 0);
                        LONG64 altMs = InterlockedCompareExchange64(&g_tguard.real_alt_down_ms, 0, 0);
                        if (altDown || (altMs > 0 && (now - altMs) < 5000LL && (GetAsyncKeyState(VK_MENU) & 0x8000))) {
                            HWND fg = GetForegroundWindow();
                            DWORD fgPid = 0;
                            if (fg) GetWindowThreadProcessId(fg, &fgPid);
                            if (fgPid == GetCurrentProcessId()) {
                                lt_stamp_real_input(&g_tguard.last_real_alt_f4_ms, &g_tguard.last_real_alt_f4_sig, now, 0x2222ULL);
                            }
                        }
                    } else if ((vk == VK_RETURN || vk == VK_SPACE) && lt_is_cursor_visible()) {
                        HWND fg = GetForegroundWindow();
                        DWORD fgPid = 0;
                        if (fg) GetWindowThreadProcessId(fg, &fgPid);
                        if (fgPid == GetCurrentProcessId()) {
                            lt_stamp_real_input(&g_tguard.last_real_ui_input_ms, &g_tguard.last_real_ui_input_sig, now, 0x3333ULL);
                        }
                    }
                }
            }
        }
        return 0;
    }
    return DefWindowProcW(hwnd, msg, wp, lp);
}

static void lt_protect_tid(DWORD tid);

static DWORD WINAPI lt_raw_input_thread(LPVOID param) {
    WNDCLASSEXW wc;
    HWND hwnd;
    RAWINPUTDEVICE rids[2];
    MSG msg;
    wchar_t clsName[32];
    static const wchar_t kHex[] = L"0123456789abcdef";
    uint64_t rseed = lt_mix64((uint64_t)GetTickCount64() ^ ((uint64_t)GetCurrentThreadId() << 24), (uint64_t)GetCurrentProcessId());
    (void)param;
    lt_protect_tid(GetCurrentThreadId());

    clsName[0] = L'W';
    clsName[1] = L'_';
    for (int i = 0; i < 16; ++i) {
        clsName[2 + i] = kHex[(rseed >> (i * 4)) & 0xFULL];
    }
    clsName[18] = L'\0';

    memset(&wc, 0, sizeof(wc));
    wc.cbSize = sizeof(wc);
    wc.lpfnWndProc = lt_raw_input_wndproc;
    wc.hInstance = g_tguard.mod_self ? g_tguard.mod_self : GetModuleHandleW(NULL);
    wc.lpszClassName = clsName;
    RegisterClassExW(&wc);

    hwnd = CreateWindowExW(0, clsName, L"", 0, 0, 0, 0, 0, HWND_MESSAGE, NULL, wc.hInstance, NULL);
    if (!hwnd) {
        return 0;
    }

    rids[0].usUsagePage = 0x01;
    rids[0].usUsage = 0x02; /* Mouse */
    rids[0].dwFlags = RIDEV_INPUTSINK;
    rids[0].hwndTarget = hwnd;
    rids[1].usUsagePage = 0x01;
    rids[1].usUsage = 0x06; /* Keyboard */
    rids[1].dwFlags = RIDEV_INPUTSINK;
    rids[1].hwndTarget = hwnd;

    if (RegisterRawInputDevices(rids, 2, sizeof(RAWINPUTDEVICE))) {
        InterlockedExchange(&g_tguard.raw_input_ready, 1);
    }

    /* Resilient message pump: ignore injected WM_QUIT instead of exiting. */
    for (;;) {
        BOOL gm = GetMessageW(&msg, NULL, 0, 0);
        if (gm > 0) {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        } else {
            Sleep(10);
        }
    }
}

static void lt_start_real_input_monitor(void) {
    DWORD tid = 0;
    HANDLE h;
    if (InterlockedCompareExchange(&g_tguard.raw_input_started, 1, 0) != 0) {
        return;
    }
    /* Win32 message-pump thread requires CSRSS registration via CreateThread;
       fall back to direct syscall lt_vm_create_thread if CreateThread is blocked. */
    h = CreateThread(NULL, 65536, lt_raw_input_thread, NULL, 0, &tid);
    if (!h) {
        h = lt_vm_create_thread(lt_raw_input_thread, NULL, 0, &tid);
    }
    if (h) {
        if (tid != 0) lt_protect_tid(tid);
        CloseHandle(h);
    }
}

static int lt_has_recent_real_quit_input(int window_close_only) {
    LONG64 now = (LONG64)GetTickCount64();
    if (lt_check_real_input(&g_tguard.last_real_x_click_ms, &g_tguard.last_real_x_click_sig, now, 0x1111ULL, 2000LL)
            || lt_check_real_input(&g_tguard.last_real_alt_f4_ms, &g_tguard.last_real_alt_f4_sig, now, 0x2222ULL, 2000LL)) {
        return 1;
    }
    if (!window_close_only) {
        if (lt_check_real_input(&g_tguard.last_real_ui_input_ms, &g_tguard.last_real_ui_input_sig, now, 0x3333ULL, 800LL)) {
            return 1;
        }
    }
    return 0;
}

static void __attribute__((noinline)) lt_fastfail_park_stub(void) {
    for (;;) {
        SleepEx(INFINITE, FALSE);
    }
}

static void lt_set_thread_offsets(ptrdiff_t off_eetop, ptrdiff_t off_osthread, ptrdiff_t off_tid) {
    g_tguard.off_thread_eetop = off_eetop;
    g_tguard.off_jt_osthread = off_osthread;
    g_tguard.off_ost_tid = off_tid;
}

static void lt_protect_tid(DWORD tid) {
    int i;
    int added = 0;
    if (tid == 0) return;
    for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
        LONG cur = InterlockedCompareExchange(&g_tguard.prot_tids[i], 0, 0);
        if ((DWORD)cur == tid) break;
        if (cur == 0 && InterlockedCompareExchange(&g_tguard.prot_tids[i], (LONG)tid, 0) == 0) { added = 1; break; }
    }
    lt_tg_sealed_acquire();
    lt_tguard_sealed_t *v = lt_tg_sealed_ensure_writable_locked();
    if (v) {
        int found = 0;
        for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
            if (v->prot_tids[i] == tid) { found = 1; break; }
        }
        if (!found) {
            for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
                if (v->prot_tids[i] == 0) { v->prot_tids[i] = tid; added = 1; break; }
            }
        }
        lt_tg_sealed_reseal_locked();
    }
    lt_tg_sealed_release();
    if (added) {
        lt_seal_thread_dacl_by_tid(tid);
    }
}

static int lt_is_protected_tid(DWORD tid) {
    int i;
    lt_tguard_sealed_t *v;
    if (tid == 0) return 0;
    v = lt_get_sealed_vault();
    if (v != NULL && v->magic == LT_TG_SEALED_MAGIC) {
        for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
            if (v->prot_tids[i] == tid) return 1;
        }
    }
    for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
        LONG cur = InterlockedCompareExchange(&g_tguard.prot_tids[i], 0, 0);
        if (cur != 0 && (DWORD)cur == tid) return 1;
    }
    return 0;
}

static int lt_tguard_readable(const void *addr, size_t len) {
    MEMORY_BASIC_INFORMATION mbi;
    if (!addr || len == 0) return 0;
    if (!lt_vm_query(addr, &mbi, sizeof(mbi))) return 0;
    if (mbi.State != MEM_COMMIT || (mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD))) return 0;
    return ((uintptr_t)addr - (uintptr_t)mbi.BaseAddress) + len <= mbi.RegionSize;
}

static void lt_extra_reg_acquire(void) {
    while (InterlockedCompareExchange(&g_tguard.extra_reg_lock, 1, 0) != 0) {
        YieldProcessor();
    }
}

static void lt_extra_reg_release(void) {
    InterlockedExchange(&g_tguard.extra_reg_lock, 0);
}

static void lt_register_protected_range(uintptr_t base, size_t size, DWORD desired_prot) {
    LONG cnt, i;
    uintptr_t aligned_base, aligned_end;
    size_t aligned_sz;
    if (base < 0x10000ULL || size == 0) return;
    aligned_base = base & ~(uintptr_t)0xFFFu;
    aligned_end = (base + size + 0xFFFu) & ~(uintptr_t)0xFFFu;
    if (aligned_end <= aligned_base) return;
    aligned_sz = (size_t)(aligned_end - aligned_base);
    if (desired_prot == 0) desired_prot = PAGE_EXECUTE_READ;
    lt_extra_reg_acquire();
    cnt = g_tguard.extra_range_count;
    int exists = 0;
    for (i = 0; i < cnt; ++i) {
        if (g_tguard.extra_ranges[i].base == aligned_base && g_tguard.extra_ranges[i].size == aligned_sz) {
            exists = 1;
            break;
        }
    }
    if (!exists && cnt < LT_MAX_EXTRA_PROT_RANGES) {
        g_tguard.extra_ranges[cnt].base = aligned_base;
        g_tguard.extra_ranges[cnt].size = aligned_sz;
        g_tguard.extra_ranges[cnt].desired_prot = desired_prot;
        MemoryBarrier();
        InterlockedExchange(&g_tguard.extra_range_count, cnt + 1);
    }
    lt_extra_reg_release();

    lt_tg_sealed_acquire();
    lt_tguard_sealed_t *v = lt_tg_sealed_ensure_writable_locked();
    if (v) {
        int sexists = 0;
        for (i = 0; i < v->extra_range_count && i < LT_MAX_EXTRA_PROT_RANGES; ++i) {
            if (v->extra_ranges[i].base == aligned_base && v->extra_ranges[i].size == aligned_sz) {
                sexists = 1;
                break;
            }
        }
        if (!sexists && v->extra_range_count < LT_MAX_EXTRA_PROT_RANGES) {
            LONG sc = v->extra_range_count;
            v->extra_ranges[sc].base = aligned_base;
            v->extra_ranges[sc].size = aligned_sz;
            v->extra_ranges[sc].desired_prot = desired_prot;
            v->extra_range_count = sc + 1;
        }
        lt_tg_sealed_reseal_locked();
    }
    lt_tg_sealed_release();
}

static int lt_is_extra_protected_range(const void *addr, size_t size) {
    uintptr_t lo, hi;
    LONG cnt, i;
    lt_tguard_sealed_t *v;
    if (!addr) return 0;
    lo = (uintptr_t)addr;
    hi = lo + (size > 0 ? size : 1u);
    if (hi < lo) hi = ~(uintptr_t)0;
    {
        uintptr_t alo = (uintptr_t)&g_tg_ro_anchor;
        uintptr_t ahi = alo + sizeof(g_tg_ro_anchor);
        if (lo < ahi && hi > alo) return 1;
    }
    v = lt_get_sealed_vault();
    if (v != NULL) {
        uintptr_t vlo = (uintptr_t)v;
        uintptr_t vhi = vlo + 4096u;
        if (lo < vhi && hi > vlo) return 1;
        if (v->magic == LT_TG_SEALED_MAGIC) {
            LONG scnt = v->extra_range_count;
            if (scnt > LT_MAX_EXTRA_PROT_RANGES) scnt = LT_MAX_EXTRA_PROT_RANGES;
            for (i = 0; i < scnt; ++i) {
                uintptr_t rlo = v->extra_ranges[i].base;
                uintptr_t rhi = rlo + v->extra_ranges[i].size;
                if (lo < rhi && hi > rlo) return 1;
            }
        }
    }
    cnt = InterlockedCompareExchange(&g_tguard.extra_range_count, 0, 0);
    if (cnt > LT_MAX_EXTRA_PROT_RANGES) cnt = LT_MAX_EXTRA_PROT_RANGES;
    for (i = 0; i < cnt; ++i) {
        uintptr_t rlo = g_tguard.extra_ranges[i].base;
        uintptr_t rhi = rlo + g_tguard.extra_ranges[i].size;
        if (lo < rhi && hi > rlo) return 1;
    }
    return 0;
}

static int lt_extra_range_denies_protect(const void *addr, size_t size, ULONG new_prot) {
    uintptr_t lo, hi;
    LONG cnt, i;
    lt_tguard_sealed_t *v;
    DWORD base_prot = new_prot & 0xFFu;
    int is_guard_or_na = (new_prot & (PAGE_NOACCESS | PAGE_GUARD)) != 0 || base_prot == PAGE_NOACCESS;
    if (!addr) return 0;
    lo = (uintptr_t)addr;
    hi = lo + (size > 0 ? size : 1u);
    if (hi < lo) hi = ~(uintptr_t)0;
    {
        uintptr_t alo = (uintptr_t)&g_tg_ro_anchor;
        uintptr_t ahi = alo + sizeof(g_tg_ro_anchor);
        if (lo < ahi && hi > alo) {
            if (is_guard_or_na || base_prot != PAGE_READONLY) return 1;
        }
    }
    v = lt_get_sealed_vault();
    if (v != NULL) {
        uintptr_t vlo = (uintptr_t)v;
        uintptr_t vhi = vlo + 4096u;
        if (lo < vhi && hi > vlo) {
            if (is_guard_or_na || base_prot != PAGE_READONLY) return 1;
        }
        if (v->magic == LT_TG_SEALED_MAGIC) {
            LONG scnt = v->extra_range_count;
            if (scnt > LT_MAX_EXTRA_PROT_RANGES) scnt = LT_MAX_EXTRA_PROT_RANGES;
            for (i = 0; i < scnt; ++i) {
                uintptr_t rlo = v->extra_ranges[i].base;
                uintptr_t rhi = rlo + v->extra_ranges[i].size;
                if (lo < rhi && hi > rlo) {
                    DWORD want = v->extra_ranges[i].desired_prot & 0xFFu;
                    if (is_guard_or_na) return 1;
                    if (want == PAGE_READONLY) {
                        if (base_prot != PAGE_READONLY) return 1;
                    } else {
                        if (base_prot != PAGE_EXECUTE_READ && base_prot != PAGE_EXECUTE) return 1;
                    }
                }
            }
        }
    }
    cnt = InterlockedCompareExchange(&g_tguard.extra_range_count, 0, 0);
    if (cnt > LT_MAX_EXTRA_PROT_RANGES) cnt = LT_MAX_EXTRA_PROT_RANGES;
    for (i = 0; i < cnt; ++i) {
        uintptr_t rlo = g_tguard.extra_ranges[i].base;
        uintptr_t rhi = rlo + g_tguard.extra_ranges[i].size;
        if (lo < rhi && hi > rlo) {
            DWORD want = g_tguard.extra_ranges[i].desired_prot & 0xFFu;
            if (is_guard_or_na) return 1;
            if (want == PAGE_READONLY) {
                if (base_prot != PAGE_READONLY) return 1;
            } else {
                if (base_prot != PAGE_EXECUTE_READ && base_prot != PAGE_EXECUTE) return 1;
            }
        }
    }
    return 0;
}

static int lt_heal_extra_range(uintptr_t base, const void *data, size_t len) {
    LONG cnt, i;
    int ok = 0;
    if (base < 0x10000ULL || !data || len == 0 || !lt_tguard_readable(data, len)) return 0;
    lt_extra_reg_acquire();
    cnt = g_tguard.extra_range_count;
    for (i = 0; i < cnt; ++i) {
        uintptr_t rlo = g_tguard.extra_ranges[i].base;
        size_t rsz = g_tguard.extra_ranges[i].size;
        uintptr_t rhi = rlo + rsz;
        if (base == rlo && rsz >= len && rhi > rlo) {
            DWORD want = g_tguard.extra_ranges[i].desired_prot;
            DWORD oldp = 0, tmp = 0;
            if (lt_vm_protect((LPVOID)rlo, rsz, PAGE_EXECUTE_READWRITE, &oldp)) {
                memcpy((void *)base, data, len);
                lt_vm_protect((LPVOID)rlo, rsz, want, &tmp);
                FlushInstructionCache(GetCurrentProcess(), (LPCVOID)base, len);
                ok = 1;
            }
            break;
        }
    }
    lt_extra_reg_release();
    return ok;
}

static volatile LONG *g_lt_ext_veh_lock = NULL;
static volatile DWORD *g_lt_ext_veh_owner = NULL;

static UINT lt_verify_extra_protected_ranges(void) {
    UINT healed = 0;
    /* Verify PAGE_READONLY anchor page first so .data g_tg_sealed tampering cannot break verification. */
    if (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC) {
        MEMORY_BASIC_INFORMATION ambi;
        if (lt_vm_query(&g_tg_ro_anchor, &ambi, sizeof(ambi)) && ambi.State == MEM_COMMIT
                && ((ambi.Protect & 0xFFu) != PAGE_READONLY || (ambi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) != 0)) {
            DWORD oldp = 0;
            if (lt_vm_protect(&g_tg_ro_anchor, sizeof(g_tg_ro_anchor), PAGE_READONLY, &oldp)) healed++;
        }
        if (g_tg_ro_anchor.s.sealed != NULL && g_tg_sealed != g_tg_ro_anchor.s.sealed) {
            g_tg_sealed = g_tg_ro_anchor.s.sealed;
            healed++;
        }
    }
    /* Verify PAGE_READONLY sealed vault & heal any tampered .data mirrors (prot_tids / extra_ranges). */
    lt_tguard_sealed_t *sv = lt_get_sealed_vault();
    if (sv != NULL && sv->magic == LT_TG_SEALED_MAGIC) {
        MEMORY_BASIC_INFORMATION vmbi;
        if (lt_vm_query(sv, &vmbi, sizeof(vmbi)) && vmbi.State == MEM_COMMIT
                && ((vmbi.Protect & 0xFFu) != PAGE_READONLY || (vmbi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) != 0)) {
            DWORD oldp = 0;
            if (lt_vm_protect(sv, 4096, PAGE_READONLY, &oldp)) healed++;
        }
        for (int t = 0; t < LT_MAX_PROT_TIDS; ++t) {
            DWORD stid = sv->prot_tids[t];
            if (stid != 0 && (DWORD)InterlockedCompareExchange(&g_tguard.prot_tids[t], 0, 0) != stid) {
                InterlockedExchange(&g_tguard.prot_tids[t], (LONG)stid);
                healed++;
            }
        }
        if (sv->extra_range_count > 0 && sv->extra_range_count <= LT_MAX_EXTRA_PROT_RANGES) {
            lt_extra_reg_acquire();
            LONG sc = sv->extra_range_count;
            if (g_tguard.extra_range_count < sc) {
                for (LONG k = 0; k < sc; ++k) g_tguard.extra_ranges[k] = sv->extra_ranges[k];
                MemoryBarrier();
                InterlockedExchange(&g_tguard.extra_range_count, sc);
                healed++;
            }
            lt_extra_reg_release();
        }
    }
    LONG cnt = InterlockedCompareExchange(&g_tguard.extra_range_count, 0, 0);
    for (LONG i = 0; i < cnt; ++i) {
        int took_veh_lock = 0;
        lt_extra_reg_acquire();
        uintptr_t cur = g_tguard.extra_ranges[i].base;
        uintptr_t end = cur + g_tguard.extra_ranges[i].size;
        DWORD want = g_tguard.extra_ranges[i].desired_prot;
        /* Never race PAGE_READONLY restoration against an active VEH single-step or repair window. */
        if ((want & 0xFFu) == PAGE_READONLY && g_lt_ext_veh_lock != NULL) {
            if (InterlockedCompareExchange(g_lt_ext_veh_lock, 1, 0) != 0) {
                lt_extra_reg_release();
                continue;
            }
            if (g_lt_ext_veh_owner != NULL) {
                *g_lt_ext_veh_owner = GetCurrentThreadId();
            }
            took_veh_lock = 1;
        }
        while (cur < end) {
            MEMORY_BASIC_INFORMATION mbi;
            uintptr_t r_end;
            if (!lt_vm_query((LPCVOID)cur, &mbi, sizeof(mbi))) break;
            r_end = (uintptr_t)mbi.BaseAddress + mbi.RegionSize;
            if (r_end <= cur) break;
            if (r_end > end) r_end = end;
            if (mbi.State == MEM_COMMIT) {
                DWORD baseProt = mbi.Protect & 0xFFu;
                DWORD wantBase = want & 0xFFu;
                if (baseProt != wantBase || (mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) != 0) {
                    DWORD oldp = 0;
                    if (lt_vm_protect((LPVOID)cur, (SIZE_T)(r_end - cur), want, &oldp)) {
                        healed++;
                    }
                }
            }
            cur = r_end;
        }
        if (took_veh_lock) {
            if (g_lt_ext_veh_owner != NULL) {
                *g_lt_ext_veh_owner = 0;
            }
            InterlockedExchange(g_lt_ext_veh_lock, 0);
        }
        lt_extra_reg_release();
    }
    return healed;
}

static void lt_register_codeheap(uintptr_t mem_ptr, size_t low_off, size_t high_off) {
    LONG cnt, i;
    if (mem_ptr < 0x10000ULL || low_off > 0x200u || high_off > 0x200u) return;
    lt_extra_reg_acquire();
    cnt = g_tguard.codeheap_count;
    for (i = 0; i < cnt; ++i) {
        if (g_tguard.codeheaps[i].mem_ptr == mem_ptr) {
            lt_extra_reg_release();
            return;
        }
    }
    if (cnt < LT_MAX_CODEHEAPS) {
        g_tguard.codeheaps[cnt].mem_ptr = mem_ptr;
        g_tguard.codeheaps[cnt].low_off = low_off;
        g_tguard.codeheaps[cnt].high_off = high_off;
        g_tguard.codeheaps[cnt].scan_cursor = 0;
        MemoryBarrier();
        InterlockedExchange(&g_tguard.codeheap_count, cnt + 1);
    }
    lt_extra_reg_release();
}

static int lt_is_guarded_ssn(int32_t ssn, const int32_t *guarded, int n_guarded) {
    for (int i = 0; i < n_guarded; ++i) {
        if (guarded[i] == ssn) return 1;
    }
    return 0;
}

/* Detects and neutralizes exact direct-syscall stubs injected into HotSpot RWX CodeCache
   (strict contiguous stub encoding only, avoiding false positives on live C2 JIT code/constants).
   Replaces only `0F 05` with `F7 D0` (`not eax`), turning positive SSN into negative NTSTATUS. */
static UINT lt_scan_codecache_syscalls(int full_scan) {
    LONG cnt = InterlockedCompareExchange(&g_tguard.codeheap_count, 0, 0);
    int32_t guarded[16];
    int n_guarded;
    UINT neutralized = 0;
    size_t budget = full_scan ? (size_t)0x20000000u : (size_t)(256u * 1024u);
    if (cnt <= 0) return 0;
    if (full_scan) {
        LONG64 now_ms = (LONG64)GetTickCount64();
        LONG64 prev_ms = InterlockedCompareExchange64(&g_tguard.last_full_scan_ms, 0, 0);
        if (prev_ms > 0 && (now_ms - prev_ms) < 2000LL) {
            return 0;
        }
        InterlockedExchange64(&g_tguard.last_full_scan_ms, now_ms);
    }
    n_guarded = lt_vm_get_guarded_ssns(guarded, 16);

    for (LONG idx = 0; idx < cnt && budget > 0; ++idx) {
        lt_codeheap_t *ch = &g_tguard.codeheaps[idx];
        uintptr_t low = 0, high = 0, cur;
        if (!lt_tguard_readable((const void *)(ch->mem_ptr + ch->low_off), sizeof(uintptr_t))
                || !lt_tguard_readable((const void *)(ch->mem_ptr + ch->high_off), sizeof(uintptr_t))) {
            continue;
        }
        low = *(const uintptr_t *)(ch->mem_ptr + ch->low_off);
        high = *(const uintptr_t *)(ch->mem_ptr + ch->high_off);
        if (low < 0x10000ULL || high <= low || (high - low) > (1ULL << 34)) continue;

        cur = (full_scan || ch->scan_cursor < low || ch->scan_cursor >= high) ? low : ch->scan_cursor;
        while (cur < high && budget > 0) {
            MEMORY_BASIC_INFORMATION mbi;
            uintptr_t r_end, slice_end;
            if (!lt_vm_query((LPCVOID)cur, &mbi, sizeof(mbi))) break;
            r_end = (uintptr_t)mbi.BaseAddress + mbi.RegionSize;
            if (r_end <= cur) break;
            if (r_end > high) r_end = high;

            if (mbi.State == MEM_COMMIT && ((mbi.Protect & 0xFFu) == PAGE_EXECUTE_READWRITE)) {
                size_t span = (size_t)(r_end - cur);
                if (span > budget) span = budget;
                slice_end = cur + span;
                if (!lt_is_extra_protected_range((const void *)cur, span)
                        && !MH_IsProtectedRange((LPCVOID)cur, span)) {
                    uint8_t *base = (uint8_t *)cur;
                    size_t len = (size_t)(slice_end - cur);
                    for (size_t off = 5; off + 2 <= len; ++off) {
                        if (base[off] != 0x0Fu || base[off + 1] != 0x05u) continue;
                        if (base[off - 5] != 0xB8u || base[off - 2] != 0x00u || base[off - 1] != 0x00u) continue;
                        int32_t ssn = (int32_t)((uint32_t)base[off - 4] | ((uint32_t)base[off - 3] << 8));
                        int has_ret = (off + 2 < len && base[off + 2] == 0xC3u);
                        int hit = 0;

                        /* Exact Form A/B: contiguous `mov r10, rcx; mov eax, imm32; syscall` (10 bytes exact)
                           plus either immediate `ret` or a known guarded SSN. */
                        if (off >= 8) {
                            int is_mov_r10 = ((base[off - 8] == 0x4Cu && base[off - 7] == 0x8Bu && base[off - 6] == 0xD1u)
                                    || (base[off - 8] == 0x49u && base[off - 7] == 0x89u && base[off - 6] == 0xCAu));
                            if (is_mov_r10 && (has_ret || lt_is_guarded_ssn(ssn, guarded, n_guarded))) {
                                hit = 1;
                            }
                        }
                        /* Exact Form C: contiguous `mov eax, <guarded_ssn>; syscall; ret` (8 bytes exact). */
                        if (!hit && has_ret && lt_is_guarded_ssn(ssn, guarded, n_guarded)) {
                            hit = 1;
                        }

                        if (hit) {
                            uint16_t expected16 = 0x050Fu;
                            __atomic_compare_exchange_n((uint16_t *)(base + off), &expected16, (uint16_t)0xD0F7u,
                                    0, __ATOMIC_SEQ_CST, __ATOMIC_SEQ_CST);
                            FlushInstructionCache(GetCurrentProcess(), base + off, 2);
                            InterlockedIncrement64(&g_tguard.neutralized_syscalls);
                            InterlockedIncrement64(&g_tguard.blocked_ops);
                            neutralized++;
                        }
                    }
                }
                budget -= span;
                cur = slice_end;
            } else {
                cur = r_end;
            }
        }
        if (!full_scan) {
            ch->scan_cursor = (cur >= high) ? low : cur;
        }
    }
    return neutralized;
}

static int lt_addr_in_module(void *addr, HMODULE mod) {
    uintptr_t p, base;
    const IMAGE_DOS_HEADER *dos;
    const IMAGE_NT_HEADERS *nt;
    if (!addr || !mod) return 0;
    p = (uintptr_t)addr;
    base = (uintptr_t)mod;
    if (p < base) return 0;
    dos = (const IMAGE_DOS_HEADER *)base;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return 0;
    nt = (const IMAGE_NT_HEADERS *)(base + (uintptr_t)dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return 0;
    return p < base + (uintptr_t)nt->OptionalHeader.SizeOfImage;
}

static int lt_is_system_runtime_caller(void *retAddr) {
    return lt_addr_in_module(retAddr, g_tguard.mod_jvm)
        || lt_addr_in_module(retAddr, g_tguard.mod_java)
        || lt_addr_in_module(retAddr, g_tguard.mod_instrument)
        || lt_addr_in_module(retAddr, g_tguard.mod_ntdll)
        || lt_addr_in_module(retAddr, g_tguard.mod_kernel32)
        || lt_addr_in_module(retAddr, g_tguard.mod_kernelbase)
        || lt_addr_in_module(retAddr, g_tguard.mod_ucrtbase)
        || lt_addr_in_module(retAddr, g_tguard.mod_msvcrt);
}

static LONG NTAPI lt_hook_nt_suspend_thread(HANDLE ThreadHandle, PULONG PreviousSuspendCount) {
    DWORD tid = 0;
    if (ThreadHandle == (HANDLE)(LONG_PTR)-2) {
        tid = GetCurrentThreadId();
    } else if (ThreadHandle != NULL) {
        tid = GetThreadId(ThreadHandle);
    }
    if ((tid != 0 && lt_is_protected_tid(tid))
            || (tid == 0 && ThreadHandle != NULL && !lt_addr_in_module(__builtin_return_address(0), g_tguard.mod_jvm))) {
        if (PreviousSuspendCount) *PreviousSuspendCount = 0;
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return 0;
    }
    {
        pfn_NtSuspendThread orig = LT_ORIG(orig_nt_suspend_thread);
        return orig ? orig(ThreadHandle, PreviousSuspendCount) : 0;
    }
}

static LONG NTAPI lt_hook_nt_suspend_process(HANDLE ProcessHandle) {
    DWORD targetPid = (ProcessHandle != NULL && ProcessHandle != (HANDLE)(LONG_PTR)-1) ? GetProcessId(ProcessHandle) : 0;
    DWORD dbgPid = lt_get_sealed_dbg_guard_pid();
    if (ProcessHandle == (HANDLE)(LONG_PTR)-1
            || (targetPid != 0 && (targetPid == GetCurrentProcessId() || (dbgPid != 0 && targetPid == dbgPid)))) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return 0;
    }
    {
        pfn_NtSuspendProcess orig = LT_ORIG(orig_nt_suspend_process);
        return orig ? orig(ProcessHandle) : 0;
    }
}

static LONG NTAPI lt_hook_nt_terminate_thread(HANDLE ThreadHandle, LONG ExitStatus) {
    if (ThreadHandle != NULL && ThreadHandle != (HANDLE)(LONG_PTR)-2) {
        DWORD tid = GetThreadId(ThreadHandle);
        if ((tid != 0 && tid != GetCurrentThreadId() && lt_is_protected_tid(tid))
                || (tid == 0 && !lt_addr_in_module(__builtin_return_address(0), g_tguard.mod_jvm))) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            return 0;
        }
    }
    {
        pfn_NtTerminateThread orig = LT_ORIG(orig_nt_terminate_thread);
        return orig ? orig(ThreadHandle, ExitStatus) : 0;
    }
}

static int lt_is_self_caller(void *retAddr);
static int lt_is_trusted_caller_addr(void *addr);
static int lt_gate_allows_exit(int status, int *isJavaThreadOut);

static int lt_is_hwbp_protected_addr(uintptr_t addr) {
    void *p;
    if (addr < 0x10000ULL) return 0;
    p = (void *)addr;
    return lt_is_self_caller(p)
        || MH_IsProtectedRange(p, 16u)
        || lt_is_extra_protected_range(p, 16u)
        || lt_addr_in_module(p, g_tguard.mod_ntdll)
        || lt_addr_in_module(p, g_tguard.mod_jvm)
        || lt_addr_in_module(p, g_tguard.mod_kernelbase)
        || lt_addr_in_module(p, g_tguard.mod_kernel32);
}

/* Ultra-fast O(1) HWBP detector: exits in 2 loads when CONTEXT_DEBUG_REGISTERS or Dr7 == 0. */
static int lt_ctx_has_hostile_hwbp(const CONTEXT *ctx) {
    if (!ctx || ((uintptr_t)ctx < 0x10000ULL)) return 0;
    if ((ctx->ContextFlags & 0x10u) == 0) return 0;
    if ((ctx->Dr7 & 0xFFULL) == 0ULL) return 0;
    if (((ctx->Dr7 & 0x03ULL) && lt_is_hwbp_protected_addr((uintptr_t)ctx->Dr0))
            || ((ctx->Dr7 & 0x0CULL) && lt_is_hwbp_protected_addr((uintptr_t)ctx->Dr1))
            || ((ctx->Dr7 & 0x30ULL) && lt_is_hwbp_protected_addr((uintptr_t)ctx->Dr2))
            || ((ctx->Dr7 & 0xC0ULL) && lt_is_hwbp_protected_addr((uintptr_t)ctx->Dr3))) {
        return 1;
    }
    return 0;
}

static LONG NTAPI lt_hook_nt_set_context_thread(HANDLE ThreadHandle, PCONTEXT Context) {
    void *caller = __builtin_return_address(0);
    if (ThreadHandle != NULL && ThreadHandle != (HANDLE)(LONG_PTR)-2) {
        DWORD tid = GetThreadId(ThreadHandle);
        if ((tid != 0 && tid != GetCurrentThreadId() && lt_is_protected_tid(tid))
                || tid == 0) {
            if (!lt_addr_in_module(caller, g_tguard.mod_jvm)) {
                InterlockedIncrement64(&g_tguard.blocked_ops);
                return 0;
            }
        }
    }
    /* Block hardware breakpoints (DR0-DR3) targeting protected code even on self thread (-2 / selfTid). */
    if (Context != NULL && !lt_is_self_caller(caller)
            && lt_tguard_readable(Context, sizeof(CONTEXT))
            && lt_ctx_has_hostile_hwbp(Context)) {
        CONTEXT cleanCtx = *Context;
        cleanCtx.Dr0 = 0;
        cleanCtx.Dr1 = 0;
        cleanCtx.Dr2 = 0;
        cleanCtx.Dr3 = 0;
        cleanCtx.Dr6 = 0;
        cleanCtx.Dr7 = 0;
        InterlockedIncrement64(&g_tguard.blocked_ops);
        pfn_NtSetContextThread orig = LT_ORIG(orig_nt_set_context_thread);
        return orig ? orig(ThreadHandle, &cleanCtx) : 0;
    }
    {
        pfn_NtSetContextThread orig = LT_ORIG(orig_nt_set_context_thread);
        return orig ? orig(ThreadHandle, Context) : 0;
    }
}

static LONG NTAPI lt_hook_nt_set_information_thread(
        HANDLE ThreadHandle, ULONG ThreadInformationClass,
        PVOID ThreadInformation, ULONG ThreadInformationLength) {
    /* Block ThreadHideFromDebugger (0x11) so no thread can hide int 0x29 fastfail from lt_dbg_guard. */
    if (ThreadInformationClass == 0x11u) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L; /* STATUS_ACCESS_DENIED */
    }
    {
        pfn_NtSetInformationThread orig = LT_ORIG(orig_nt_set_info_thread);
        return orig ? orig(ThreadHandle, ThreadInformationClass, ThreadInformation, ThreadInformationLength)
                    : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_set_information_process(
        HANDLE ProcessHandle, ULONG ProcessInformationClass,
        PVOID ProcessInformation, ULONG ProcessInformationLength) {
    if (ProcessInformationClass == 0x28u /* ProcessInstrumentationCallback */
            || ProcessInformationClass == 0x1Du /* ProcessBreakOnTermination */
            || ProcessInformationClass == 0x1Fu /* ProcessDebugFlags */) {
        DWORD dbgPid = lt_get_sealed_dbg_guard_pid();
        DWORD targetPid = (ProcessHandle != NULL && ProcessHandle != (HANDLE)(LONG_PTR)-1)
                ? GetProcessId(ProcessHandle) : 0;
        if (ProcessHandle == (HANDLE)(LONG_PTR)-1
                || (targetPid != 0 && (targetPid == GetCurrentProcessId() || (dbgPid != 0 && targetPid == dbgPid)))) {
            if (!lt_is_self_caller(__builtin_return_address(0))) {
                InterlockedIncrement64(&g_tguard.blocked_ops);
                return (LONG)0xC0000022L;
            }
        }
    }
    {
        pfn_NtSetInformationProcess orig = LT_ORIG(orig_nt_set_info_process);
        return orig ? orig(ProcessHandle, ProcessInformationClass, ProcessInformation, ProcessInformationLength)
                    : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_continue(PCONTEXT Context, BOOLEAN TestAlert) {
    if (Context != NULL && ((uintptr_t)Context >= 0x10000ULL)
            && (Context->ContextFlags & 0x10u) != 0
            && (Context->Dr7 & 0xFFULL) != 0ULL) {
        if (!lt_is_self_caller(__builtin_return_address(0)) && lt_ctx_has_hostile_hwbp(Context)) {
            CONTEXT cleanCtx = *Context;
            cleanCtx.Dr0 = 0;
            cleanCtx.Dr1 = 0;
            cleanCtx.Dr2 = 0;
            cleanCtx.Dr3 = 0;
            cleanCtx.Dr6 = 0;
            cleanCtx.Dr7 = 0;
            InterlockedIncrement64(&g_tguard.blocked_ops);
            pfn_NtContinue orig = LT_ORIG(orig_nt_continue);
            return orig ? orig(&cleanCtx, TestAlert) : (LONG)0xC0000001L;
        }
    }
    {
        pfn_NtContinue orig = LT_ORIG(orig_nt_continue);
        return orig ? orig(Context, TestAlert) : (LONG)0xC0000001L;
    }
}

static LONG NTAPI lt_hook_nt_continue_ex(PCONTEXT Context, PVOID ContinueArgument) {
    if (Context != NULL && ((uintptr_t)Context >= 0x10000ULL)
            && (Context->ContextFlags & 0x10u) != 0
            && (Context->Dr7 & 0xFFULL) != 0ULL) {
        if (!lt_is_self_caller(__builtin_return_address(0)) && lt_ctx_has_hostile_hwbp(Context)) {
            CONTEXT cleanCtx = *Context;
            cleanCtx.Dr0 = 0;
            cleanCtx.Dr1 = 0;
            cleanCtx.Dr2 = 0;
            cleanCtx.Dr3 = 0;
            cleanCtx.Dr6 = 0;
            cleanCtx.Dr7 = 0;
            InterlockedIncrement64(&g_tguard.blocked_ops);
            pfn_NtContinueEx orig = LT_ORIG(orig_nt_continue_ex);
            return orig ? orig(&cleanCtx, ContinueArgument) : (LONG)0xC0000001L;
        }
    }
    {
        pfn_NtContinueEx orig = LT_ORIG(orig_nt_continue_ex);
        return orig ? orig(Context, ContinueArgument) : (LONG)0xC0000001L;
    }
}

static PVOID NTAPI lt_hook_rtl_add_vch(ULONG First, PVECTORED_EXCEPTION_HANDLER Handler) {
    if (First != 0) {
        void *caller = __builtin_return_address(0);
        if (!lt_is_trusted_caller_addr(caller) && !lt_is_trusted_caller_addr((void *)(uintptr_t)Handler)) {
            First = 0;
            InterlockedIncrement64(&g_tguard.blocked_ops);
        }
    }
    {
        pfn_RtlAddVectoredContinueHandler orig = LT_ORIG(orig_rtl_add_vch);
        return orig ? orig(First, Handler) : NULL;
    }
}

static int lt_wprefix_ci(const wchar_t *path, const wchar_t *prefix, size_t plen) {
    if (!path || !prefix || plen == 0) return 0;
    for (size_t i = 0; i < plen; ++i) {
        wchar_t a = path[i], b = prefix[i];
        if (a == L'\0') return 0;
        if (a == L'/') a = L'\\';
        if (b == L'/') b = L'\\';
        if (a >= L'A' && a <= L'Z') a = (wchar_t)(a + (L'a' - L'A'));
        if (b >= L'A' && b <= L'Z') b = (wchar_t)(b + (L'a' - L'A'));
        if (a != b) return 0;
    }
    return 1;
}

static int lt_addr_in_codeheap(void *addr) {
    uintptr_t p = (uintptr_t)addr;
    LONG cnt = InterlockedCompareExchange(&g_tguard.codeheap_count, 0, 0);
    for (LONG i = 0; i < cnt; ++i) {
        const lt_codeheap_t *ch = &g_tguard.codeheaps[i];
        if (!ch->mem_ptr) continue;
        uintptr_t lo = 0, hi = 0;
        if (lt_tguard_readable((const void *)(ch->mem_ptr + ch->low_off), sizeof(uintptr_t))
                && lt_tguard_readable((const void *)(ch->mem_ptr + ch->high_off), sizeof(uintptr_t))) {
            lo = *(const uintptr_t *)(ch->mem_ptr + ch->low_off);
            hi = *(const uintptr_t *)(ch->mem_ptr + ch->high_off);
            if (lo >= 0x10000ULL && hi > lo && p >= lo && p < hi) {
                return 1;
            }
        }
    }
    return 0;
}

static int lt_is_trusted_exit_module(HMODULE hMod) {
    wchar_t modPath[512];
    DWORD len;
    if (!hMod) return 0;
    if (hMod == g_tguard.mod_exe
            || hMod == g_tguard.mod_jvm
            || hMod == g_tguard.mod_java
            || hMod == g_tguard.mod_instrument
            || hMod == g_tguard.mod_ntdll
            || hMod == g_tguard.mod_kernel32
            || hMod == g_tguard.mod_kernelbase
            || hMod == g_tguard.mod_ucrtbase
            || hMod == g_tguard.mod_msvcrt
            || hMod == g_tguard.mod_self) {
        return 1;
    }
    len = GetModuleFileNameW(hMod, modPath, 510);
    if (len == 0 || len >= 510) return 0;
    modPath[len] = L'\0';
    if (g_tguard.win_sys_dir_len > 0 && lt_wprefix_ci(modPath, g_tguard.win_sys_dir, g_tguard.win_sys_dir_len)) {
        return 1;
    }
    if (g_tguard.jdk_bin_dir_len > 0 && lt_wprefix_ci(modPath, g_tguard.jdk_bin_dir, g_tguard.jdk_bin_dir_len)) {
        return 1;
    }
    return 0;
}

static int lt_should_allow_process_exit(int status, int *isJavaThreadOut) {
    void *frames[24];
    USHORT nFrames;
    int sawExeFrame = 0;
    int sawForeignNative = 0;
    int isJavaThread = 0;

    if (isJavaThreadOut) *isJavaThreadOut = 0;
    if (lt_is_user_exit_armed()) {
        return 1;
    }

    nFrames = RtlCaptureStackBackTrace(1, 24, frames, NULL);
    for (USHORT i = 0; i < nFrames; ++i) {
        void *addr = frames[i];
        HMODULE hMod = NULL;
        if (!addr) continue;
        if (lt_is_self_caller(addr)) {
            continue;
        }
        if (GetModuleHandleExW(
                GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                (LPCWSTR)addr, &hMod) && hMod != NULL) {
            if (hMod == g_tguard.mod_exe) {
                sawExeFrame = 1;
            }
            if (!lt_is_trusted_exit_module(hMod)) {
                sawForeignNative = 1;
                break;
            }
        } else {
            /* Not in any registered module: only allow if inside HotSpot JIT CodeCache */
            if (!lt_addr_in_codeheap(addr)) {
                sawForeignNative = 1;
                break;
            }
        }
    }

    if (sawForeignNative) {
        if (isJavaThreadOut && g_tguard.vm && lt_tguard_readable(g_tguard.vm, sizeof(void *))
                && *g_tguard.vm && (*g_tguard.vm)->GetEnv) {
            void *env = NULL;
            if ((*g_tguard.vm)->GetEnv(g_tguard.vm, &env, LT_RT_VERSION_1_6) == LT_VM_OK && env != NULL) {
                *isJavaThreadOut = 1;
            }
        }
        return 0;
    }

    /* Check Java call stack via boot_TerminateProcessInterceptorClass.allowExit(status) */
    int javaAllowed = lt_gate_allows_exit(status, &isJavaThread);
    if (isJavaThreadOut) *isJavaThreadOut = isJavaThread;
    if (isJavaThread) {
        if (javaAllowed) {
            lt_tguard_arm_user_exit();
            return 1;
        }
        return 0;
    }

    /* Pure native thread (not attached to JVM) while user_exit_armed == 0:
       require recent genuine user quit input even when java.exe/javaw.exe is on the stack
       so hostile native threads cannot piggyback on an exe trampoline. */
    if (sawExeFrame && (lt_is_user_exit_armed() || lt_has_recent_real_quit_input(0))) {
        lt_tguard_arm_user_exit();
        return 1;
    }
    return 0;
}

static LONG NTAPI lt_hook_nt_terminate_process(HANDLE ProcessHandle, LONG ExitStatus) {
    DWORD dbgPid = lt_get_sealed_dbg_guard_pid();
    DWORD targetPid = (ProcessHandle != NULL && ProcessHandle != (HANDLE)(LONG_PTR)-1) ? GetProcessId(ProcessHandle) : 0;
    if (dbgPid != 0 && targetPid == dbgPid && !lt_is_self_caller(__builtin_return_address(0))) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L;
    }
    if (ProcessHandle != NULL
            && (ProcessHandle == (HANDLE)(LONG_PTR)-1 || targetPid == GetCurrentProcessId())) {
        if (!lt_should_allow_process_exit((int)ExitStatus, NULL)) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            return 0;
        }
    }
    {
        pfn_NtTerminateProcess orig = LT_ORIG(orig_nt_terminate_process);
        return orig ? orig(ProcessHandle, ExitStatus) : 0;
    }
}

static void WINAPI lt_hook_k32_exit_process(UINT uExitCode) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit((int)uExitCode, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) {
            lt_fastfail_park_stub();
        }
        return;
    }
    {
        pfn_ExitProcess orig = LT_ORIG(orig_k32_exit_process);
        if (orig) orig(uExitCode);
    }
}

static void WINAPI lt_hook_kb_exit_process(UINT uExitCode) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit((int)uExitCode, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) {
            lt_fastfail_park_stub();
        }
        return;
    }
    {
        pfn_ExitProcess orig = LT_ORIG(orig_kb_exit_process);
        if (orig) orig(uExitCode);
    }
}

static void NTAPI lt_hook_rtl_exit_user_process(LONG ExitStatus) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit((int)ExitStatus, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) {
            lt_fastfail_park_stub();
        }
        return;
    }
    {
        pfn_RtlExitUserProcess orig = LT_ORIG(orig_rtl_exit_user_process);
        if (orig) orig(ExitStatus);
    }
}

static void WINAPI lt_hook_raise_fail_fast(PEXCEPTION_RECORD pEx, PCONTEXT pCtx, DWORD dwFlags) {
    if (!lt_is_self_caller(__builtin_return_address(0))) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return;
    }
    {
        pfn_RaiseFailFastException orig = LT_ORIG(orig_raise_fail_fast);
        if (orig) orig(pEx, pCtx, dwFlags);
    }
}

static void __cdecl lt_hook_ucrt_exit(int code) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(code, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_exit orig = LT_ORIG(orig_ucrt_exit);
    if (orig) orig(code);
}

static void __cdecl lt_hook_ucrt_exit_fn(int code) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(code, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_exit orig = LT_ORIG(orig_ucrt_exit_fn);
    if (orig) orig(code);
}

static void __cdecl lt_hook_ucrt_Exit_fn(int code) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(code, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_exit orig = LT_ORIG(orig_ucrt_Exit_fn);
    if (orig) orig(code);
}

static void __cdecl lt_hook_ucrt_quick_exit(int code) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(code, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_exit orig = LT_ORIG(orig_ucrt_quick_exit);
    if (orig) orig(code);
}

static void __cdecl lt_hook_ucrt_abort(void) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(3, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_abort orig = LT_ORIG(orig_ucrt_abort);
    if (orig) orig();
}

static void __cdecl lt_hook_msvcrt_exit(int code) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(code, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_exit orig = LT_ORIG(orig_msvcrt_exit);
    if (orig) orig(code);
}

static void __cdecl lt_hook_msvcrt_exit_fn(int code) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(code, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_exit orig = LT_ORIG(orig_msvcrt_exit_fn);
    if (orig) orig(code);
}

static void __cdecl lt_hook_msvcrt_abort(void) {
    int isJavaThread = 0;
    if (!lt_should_allow_process_exit(3, &isJavaThread)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        if (!isJavaThread) lt_fastfail_park_stub();
        return;
    }
    pfn_c_abort orig = LT_ORIG(orig_msvcrt_abort);
    if (orig) orig();
}

static void __cdecl lt_hook_jvm_halt(int code) {
    if (!lt_should_allow_process_exit(code, NULL)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return;
    }
    {
        pfn_JVM_Halt orig = LT_ORIG(orig_jvm_halt);
        if (orig) orig(code);
    }
}

static int lt_prot_grants_write(ULONG prot) {
    ULONG baseProt = prot & 0xFFu;
    return baseProt == PAGE_READWRITE
        || baseProt == PAGE_WRITECOPY
        || baseProt == PAGE_EXECUTE_READWRITE
        || baseProt == PAGE_EXECUTE_WRITECOPY;
}

static int lt_is_self_caller(void *retAddr) {
    uintptr_t p = (uintptr_t)retAddr;
    uintptr_t sb = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.self_base >= 0x10000ULL)
            ? g_tg_ro_anchor.s.self_base : g_tguard.self_base;
    size_t ss = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.self_size > 0)
            ? g_tg_ro_anchor.s.self_size : g_tguard.self_size;
    HMODULE ms = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.mod_self != NULL)
            ? g_tg_ro_anchor.s.mod_self : g_tguard.mod_self;
    if (!retAddr) return 0;
    if (sb >= 0x10000ULL && ss > 0 && p >= sb && (p - sb) < ss) {
        return 1;
    }
    return ms != NULL && lt_addr_in_module(retAddr, ms);
}

static int lt_prot_is_mh_hostile(ULONG prot) {
    DWORD baseProt = prot & 0xFFu;
    return (prot & (PAGE_NOACCESS | PAGE_GUARD)) != 0
        || baseProt == PAGE_NOACCESS
        || baseProt == PAGE_READONLY
        || lt_prot_grants_write(prot);
}

static LONG NTAPI lt_hook_nt_protect_virtual_memory(
        HANDLE ProcessHandle, PVOID *BaseAddress, PSIZE_T NumberOfBytesToProtect,
        ULONG NewAccessProtection, PULONG OldAccessProtection) {
    if (BaseAddress != NULL && NumberOfBytesToProtect != NULL
            && (ProcessHandle == (HANDLE)(LONG_PTR)-1
                || (ProcessHandle != NULL && GetProcessId(ProcessHandle) == GetCurrentProcessId()))) {
        if (lt_tguard_readable(BaseAddress, sizeof(PVOID))
                && lt_tguard_readable(NumberOfBytesToProtect, sizeof(SIZE_T))) {
            PVOID reqBase = *BaseAddress;
            SIZE_T reqSize = *NumberOfBytesToProtect;
            if (reqBase != NULL && !lt_is_self_caller(__builtin_return_address(0))) {
                int blocked = lt_extra_range_denies_protect(reqBase, reqSize, NewAccessProtection)
                        || (lt_prot_is_mh_hostile(NewAccessProtection) && MH_IsProtectedRange(reqBase, reqSize))
                        || ((lt_prot_grants_write(NewAccessProtection)
                                || (NewAccessProtection & (PAGE_NOACCESS | PAGE_GUARD)) != 0
                                || (NewAccessProtection & 0xFFu) == PAGE_NOACCESS)
                            && lt_dll_unhook_should_deny_write(reqBase, reqSize));
                if (blocked) {
                    InterlockedIncrement64(&g_tguard.blocked_ops);
                    return (LONG)0xC0000022L; /* STATUS_ACCESS_DENIED */
                }
            }
        }
    }
    if (InterlockedCompareExchange(&g_tguard.all_return_active, 0, 0)) {
        return lt_vm_protect_nt(ProcessHandle, BaseAddress, NumberOfBytesToProtect,
                NewAccessProtection, OldAccessProtection);
    }
    {
        pfn_NtProtectVirtualMemory orig = LT_ORIG(orig_nt_protect_vm);
        return orig
            ? orig(ProcessHandle, BaseAddress, NumberOfBytesToProtect,
                    NewAccessProtection, OldAccessProtection)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_write_virtual_memory(
        HANDLE ProcessHandle, PVOID BaseAddress, PVOID Buffer,
        SIZE_T NumberOfBytesToWrite, PSIZE_T NumberOfBytesWritten) {
    if (BaseAddress != NULL && NumberOfBytesToWrite > 0
            && (ProcessHandle == (HANDLE)(LONG_PTR)-1
                || (ProcessHandle != NULL && GetProcessId(ProcessHandle) == GetCurrentProcessId()))) {
        if (MH_IsProtectedRange(BaseAddress, NumberOfBytesToWrite)
                || lt_is_extra_protected_range(BaseAddress, NumberOfBytesToWrite)
                || lt_dll_unhook_should_deny_write(BaseAddress, NumberOfBytesToWrite)) {
            if (NumberOfBytesWritten && lt_tguard_readable(NumberOfBytesWritten, sizeof(SIZE_T))) {
                *NumberOfBytesWritten = 0;
            }
            InterlockedIncrement64(&g_tguard.blocked_ops);
            return (LONG)0xC0000022L; /* STATUS_ACCESS_DENIED */
        }
    }
    {
        pfn_NtWriteVirtualMemory orig = LT_ORIG(orig_nt_write_vm);
        return orig
            ? orig(ProcessHandle, BaseAddress, Buffer,
                    NumberOfBytesToWrite, NumberOfBytesWritten)
            : (LONG)0xC0000022L;
    }
}

static int lt_wbuf_ends_with_ascii_dll(const wchar_t *buf, size_t wlen, const char *tail, size_t tlen) {
    if (!buf || wlen < tlen) return 0;
    if (wlen > tlen && buf[wlen - tlen - 1u] != L'\\' && buf[wlen - tlen - 1u] != L'/') return 0;
    for (size_t i = 0; i < tlen; ++i) {
        wchar_t wc = buf[wlen - tlen + i];
        int c = (wc < 128) ? ((wc >= L'A' && wc <= L'Z') ? (int)(wc + (L'a' - L'A')) : (int)wc) : (int)wc;
        if (c != (int)tail[i]) return 0;
    }
    return 1;
}

static int lt_wbuf_is_guarded_sysdll(const wchar_t *buf, size_t wlen, int *isNtdllOut) {
    wchar_t last;
    if (isNtdllOut) *isNtdllOut = 0;
    if (!buf || wlen < 9u) return 0;
    /* O(1) fast reject: 99% of file opens do not end with ".dll" */
    last = buf[wlen - 1u];
    if ((last != L'l' && last != L'L') || buf[wlen - 4u] != L'.') return 0;
    if (lt_wbuf_ends_with_ascii_dll(buf, wlen, "ntdll.dll", 9u)) {
        if (isNtdllOut) *isNtdllOut = 1;
        return 1;
    }
    if (lt_wbuf_ends_with_ascii_dll(buf, wlen, "kernelbase.dll", 14u)
            || lt_wbuf_ends_with_ascii_dll(buf, wlen, "kernel32.dll", 12u)) {
        return 1;
    }
    return 0;
}

static int lt_path_is_guarded_sysdll_w(LPCWSTR path, int *isNtdllOut) {
    if (!path) {
        if (isNtdllOut) *isNtdllOut = 0;
        return 0;
    }
    return lt_wbuf_is_guarded_sysdll(path, wcslen(path), isNtdllOut);
}

static int lt_wbuf_ends_with_ntdll(const wchar_t *buf, size_t wlen) {
    return lt_wbuf_is_guarded_sysdll(buf, wlen, NULL);
}

static int lt_is_trusted_caller_addr(void *addr) {
    HMODULE hMod = NULL;
    if (!addr) return 0;
    if (lt_is_self_caller(addr) || lt_is_system_runtime_caller(addr)) return 1;
    if (GetModuleHandleExW(
            GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
            (LPCWSTR)addr, &hMod) && hMod != NULL) {
        return lt_is_trusted_exit_module(hMod);
    }
    return 0;
}

typedef struct {
    USHORT Length;
    USHORT MaximumLength;
    PWSTR  Buffer;
} lt_nt_unicode_str_t;

typedef struct {
    ULONG                Length;
    HANDLE               RootDirectory;
    lt_nt_unicode_str_t *ObjectName;
    ULONG                Attributes;
    PVOID                SecurityDescriptor;
    PVOID                SecurityQualityOfService;
} lt_nt_obj_attr_t;

typedef struct {
    HANDLE UniqueProcess;
    HANDLE UniqueThread;
} lt_nt_client_id_t;

static LONG NTAPI lt_hook_nt_free_virtual_memory(
        HANDLE ProcessHandle, PVOID *BaseAddress, PSIZE_T RegionSize, ULONG FreeType) {
    if (BaseAddress != NULL && RegionSize != NULL
            && (ProcessHandle == (HANDLE)(LONG_PTR)-1
                || (ProcessHandle != NULL && GetProcessId(ProcessHandle) == GetCurrentProcessId()))) {
        if (lt_tguard_readable(BaseAddress, sizeof(PVOID)) && lt_tguard_readable(RegionSize, sizeof(SIZE_T))) {
            PVOID reqBase = *BaseAddress;
            SIZE_T reqSize = *RegionSize > 0 ? *RegionSize : 4096u;
            if (reqBase != NULL && !lt_is_self_caller(__builtin_return_address(0))) {
                if (MH_IsProtectedRange(reqBase, reqSize) || lt_is_extra_protected_range(reqBase, reqSize)) {
                    InterlockedIncrement64(&g_tguard.blocked_ops);
                    return (LONG)0xC0000022L;
                }
            }
        }
    }
    {
        pfn_NtFreeVirtualMemory orig = LT_ORIG(orig_nt_free_vm);
        return orig
            ? orig(ProcessHandle, BaseAddress, RegionSize, FreeType)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_open_section(
        PHANDLE SectionHandle, ACCESS_MASK DesiredAccess, PVOID ObjectAttributes) {
    if (ObjectAttributes != NULL && lt_tguard_readable(ObjectAttributes, sizeof(lt_nt_obj_attr_t))) {
        const lt_nt_obj_attr_t *oa = (const lt_nt_obj_attr_t *)ObjectAttributes;
        if (oa->ObjectName != NULL && lt_tguard_readable(oa->ObjectName, sizeof(lt_nt_unicode_str_t))) {
            const lt_nt_unicode_str_t *us = oa->ObjectName;
            if (us->Buffer != NULL && us->Length >= 18u && us->Length <= 1024u
                    && lt_tguard_readable(us->Buffer, us->Length)) {
                if (lt_wbuf_ends_with_ntdll(us->Buffer, (size_t)(us->Length / sizeof(wchar_t)))) {
                    void *caller = __builtin_return_address(0);
                    if (!lt_is_self_caller(caller) && !lt_is_system_runtime_caller(caller)) {
                        InterlockedIncrement64(&g_tguard.blocked_ops);
                        return (LONG)0xC0000022L;
                    }
                }
            }
        }
    }
    {
        pfn_NtOpenSection orig = LT_ORIG(orig_nt_open_section);
        return orig
            ? orig(SectionHandle, DesiredAccess, ObjectAttributes)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_unmap_view_of_section(HANDLE ProcessHandle, PVOID BaseAddress) {
    if (BaseAddress != NULL
            && (ProcessHandle == (HANDLE)(LONG_PTR)-1
                || (ProcessHandle != NULL && GetProcessId(ProcessHandle) == GetCurrentProcessId()))) {
        void *caller = __builtin_return_address(0);
        if (!lt_is_self_caller(caller)) {
            if (lt_is_self_caller(BaseAddress)
                    || lt_addr_in_module(BaseAddress, g_tguard.mod_ntdll)
                    || lt_addr_in_module(BaseAddress, g_tguard.mod_kernel32)
                    || lt_addr_in_module(BaseAddress, g_tguard.mod_kernelbase)
                    || lt_addr_in_module(BaseAddress, g_tguard.mod_jvm)
                    || MH_IsProtectedRange(BaseAddress, 4096u)
                    || lt_is_extra_protected_range(BaseAddress, 4096u)) {
                InterlockedIncrement64(&g_tguard.blocked_ops);
                return (LONG)0xC0000022L;
            }
        }
    }
    {
        pfn_NtUnmapViewOfSection orig = LT_ORIG(orig_nt_unmap_view);
        return orig
            ? orig(ProcessHandle, BaseAddress)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_open_process(
        PHANDLE ProcessHandle, ACCESS_MASK DesiredAccess, PVOID ObjectAttributes, PVOID ClientId) {
    DWORD dbgPid = lt_get_sealed_dbg_guard_pid();
    if (dbgPid != 0 && ClientId != NULL && lt_tguard_readable(ClientId, sizeof(lt_nt_client_id_t))) {
        const lt_nt_client_id_t *cid = (const lt_nt_client_id_t *)ClientId;
        if ((DWORD)(uintptr_t)cid->UniqueProcess == dbgPid) {
            /* Block terminate/suspend/vm-write/dup/dacl-write access to our debugger guard process. */
            if ((DesiredAccess & 0x000D08FBu) != 0 && !lt_is_self_caller(__builtin_return_address(0))) {
                InterlockedIncrement64(&g_tguard.blocked_ops);
                return (LONG)0xC0000022L;
            }
        }
    }
    {
        pfn_NtOpenProcess orig = LT_ORIG(orig_nt_open_process);
        return orig
            ? orig(ProcessHandle, DesiredAccess, ObjectAttributes, ClientId)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_queue_apc_thread(
        HANDLE ThreadHandle, PVOID ApcRoutine, PVOID ApcArgument1, PVOID ApcArgument2, PVOID ApcArgument3) {
    if (ThreadHandle != NULL) {
        DWORD tid = (ThreadHandle == (HANDLE)(LONG_PTR)-2) ? GetCurrentThreadId() : GetThreadId(ThreadHandle);
        if (tid != 0 && lt_is_protected_tid(tid) && !lt_is_trusted_caller_addr(__builtin_return_address(0))) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            return (LONG)0xC0000022L;
        }
    }
    {
        pfn_NtQueueApcThread orig = LT_ORIG(orig_nt_queue_apc);
        return orig
            ? orig(ThreadHandle, ApcRoutine, ApcArgument1, ApcArgument2, ApcArgument3)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_queue_apc_thread_ex(
        HANDLE ThreadHandle, HANDLE UserApcReserveHandle, PVOID ApcRoutine,
        PVOID ApcArgument1, PVOID ApcArgument2, PVOID ApcArgument3) {
    if (ThreadHandle != NULL) {
        DWORD tid = (ThreadHandle == (HANDLE)(LONG_PTR)-2) ? GetCurrentThreadId() : GetThreadId(ThreadHandle);
        if (tid != 0 && lt_is_protected_tid(tid) && !lt_is_trusted_caller_addr(__builtin_return_address(0))) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            return (LONG)0xC0000022L;
        }
    }
    {
        pfn_NtQueueApcThreadEx orig = LT_ORIG(orig_nt_queue_apc_ex);
        return orig
            ? orig(ThreadHandle, UserApcReserveHandle, ApcRoutine, ApcArgument1, ApcArgument2, ApcArgument3)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_terminate_job_object(HANDLE JobHandle, LONG ExitStatus) {
    if (JobHandle != NULL) {
        BOOL inJob = FALSE;
        if (IsProcessInJob(GetCurrentProcess(), JobHandle, &inJob) && inJob) {
            if (!lt_should_allow_process_exit((int)ExitStatus, NULL)) {
                InterlockedIncrement64(&g_tguard.blocked_ops);
                return 0;
            }
        }
    }
    {
        pfn_NtTerminateJobObject orig = LT_ORIG(orig_nt_terminate_job);
        return orig ? orig(JobHandle, ExitStatus) : 0;
    }
}

static PVOID NTAPI lt_hook_rtl_add_veh(ULONG First, PVECTORED_EXCEPTION_HANDLER Handler) {
    if (First != 0) {
        void *caller = __builtin_return_address(0);
        if (!lt_is_trusted_caller_addr(caller) && !lt_is_trusted_caller_addr((void *)(uintptr_t)Handler)) {
            First = 0; /* Foreign VEHs cannot preempt our own VEH priority */
            InterlockedIncrement64(&g_tguard.blocked_ops);
        }
    }
    {
        pfn_RtlAddVectoredExceptionHandler orig = LT_ORIG(orig_rtl_add_veh);
        return orig ? orig(First, Handler) : NULL;
    }
}

static ULONG NTAPI lt_hook_rtl_remove_veh(PVOID Handle) {
    if (lt_is_own_veh_handle(Handle) && !lt_is_self_caller(__builtin_return_address(0))) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return 0;
    }
    {
        pfn_RtlRemoveVectoredExceptionHandler orig = LT_ORIG(orig_rtl_remove_veh);
        return orig ? orig(Handle) : 0;
    }
}

static int lt_nt_oa_blocks_sysdll_open(PVOID ObjectAttributes, void *caller) {
    uintptr_t oaAddr, usAddr, bufAddr;
    const lt_nt_obj_attr_t *oa;
    const lt_nt_unicode_str_t *us;
    int isNtdll = 0;
    if (ObjectAttributes == NULL) return 0;
    oaAddr = (uintptr_t)ObjectAttributes;
    if (oaAddr < 0x10000ULL || oaAddr >= 0x00007FFFFFFF0000ULL || (oaAddr & 3u) != 0) return 0;
    oa = (const lt_nt_obj_attr_t *)ObjectAttributes;
    usAddr = (uintptr_t)oa->ObjectName;
    if (usAddr < 0x10000ULL || usAddr >= 0x00007FFFFFFF0000ULL || (usAddr & 1u) != 0) return 0;
    us = oa->ObjectName;
    if (us->Length < 18u || us->Length > 1024u || (us->Length & 1u) != 0) return 0;
    bufAddr = (uintptr_t)us->Buffer;
    if (bufAddr < 0x10000ULL || bufAddr >= 0x00007FFFFFFF0000ULL) return 0;
    if (!lt_wbuf_is_guarded_sysdll(us->Buffer, (size_t)(us->Length / sizeof(wchar_t)), &isNtdll)) {
        return 0;
    }
    if (isNtdll) {
        if (lt_is_self_caller(caller) || lt_is_system_runtime_caller(caller)) return 0;
    } else {
        if (lt_is_trusted_caller_addr(caller)) return 0;
    }
    return 1;
}

static LONG NTAPI lt_hook_nt_open_file(
        PHANDLE FileHandle, ACCESS_MASK DesiredAccess, PVOID ObjectAttributes,
        PVOID IoStatusBlock, ULONG ShareAccess, ULONG OpenOptions) {
    if (lt_nt_oa_blocks_sysdll_open(ObjectAttributes, __builtin_return_address(0))) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L;
    }
    {
        pfn_NtOpenFile orig = LT_ORIG(orig_nt_open_file);
        return orig ? orig(FileHandle, DesiredAccess, ObjectAttributes, IoStatusBlock, ShareAccess, OpenOptions)
                    : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_create_file(
        PHANDLE FileHandle, ACCESS_MASK DesiredAccess, PVOID ObjectAttributes,
        PVOID IoStatusBlock, PLARGE_INTEGER AllocationSize, ULONG FileAttributes,
        ULONG ShareAccess, ULONG CreateDisposition, ULONG CreateOptions,
        PVOID EaBuffer, ULONG EaLength) {
    if (lt_nt_oa_blocks_sysdll_open(ObjectAttributes, __builtin_return_address(0))) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L;
    }
    {
        pfn_NtCreateFile orig = LT_ORIG(orig_nt_create_file);
        return orig ? orig(FileHandle, DesiredAccess, ObjectAttributes, IoStatusBlock, AllocationSize,
                FileAttributes, ShareAccess, CreateDisposition, CreateOptions, EaBuffer, EaLength)
                    : (LONG)0xC0000022L;
    }
}

static HANDLE WINAPI lt_hook_k32_create_file_w(
        LPCWSTR lpFileName, DWORD dwDesiredAccess, DWORD dwShareMode,
        LPSECURITY_ATTRIBUTES lpSecurityAttributes, DWORD dwCreationDisposition,
        DWORD dwFlagsAndAttributes, HANDLE hTemplateFile) {
    int isNtdll = 0;
    if (lpFileName && lt_path_is_guarded_sysdll_w(lpFileName, &isNtdll)) {
        void *caller = __builtin_return_address(0);
        int allowed = isNtdll
                ? (lt_is_self_caller(caller) || lt_is_system_runtime_caller(caller))
                : lt_is_trusted_caller_addr(caller);
        if (!allowed) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            SetLastError(ERROR_ACCESS_DENIED);
            return INVALID_HANDLE_VALUE;
        }
    }
    {
        pfn_CreateFileW orig = LT_ORIG(orig_k32_create_file_w);
        return orig
            ? orig(lpFileName, dwDesiredAccess, dwShareMode,
                    lpSecurityAttributes, dwCreationDisposition, dwFlagsAndAttributes, hTemplateFile)
            : INVALID_HANDLE_VALUE;
    }
}

static HANDLE WINAPI lt_hook_kb_create_file_w(
        LPCWSTR lpFileName, DWORD dwDesiredAccess, DWORD dwShareMode,
        LPSECURITY_ATTRIBUTES lpSecurityAttributes, DWORD dwCreationDisposition,
        DWORD dwFlagsAndAttributes, HANDLE hTemplateFile) {
    int isNtdll = 0;
    if (lpFileName && lt_path_is_guarded_sysdll_w(lpFileName, &isNtdll)) {
        void *caller = __builtin_return_address(0);
        /* Only callers forwarded from our hooked kernel32!CreateFileW wrapper bypass here;
           direct calls into kernelbase!CreateFileW are verified against self/runtime/trusted modules. */
        int allowed = (g_tguard.k32_cfw_hooked && lt_addr_in_module(caller, g_tguard.mod_kernel32))
                || (isNtdll
                    ? (lt_is_self_caller(caller) || lt_is_system_runtime_caller(caller))
                    : lt_is_trusted_caller_addr(caller));
        if (!allowed) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            SetLastError(ERROR_ACCESS_DENIED);
            return INVALID_HANDLE_VALUE;
        }
    }
    {
        pfn_CreateFileW orig = LT_ORIG(orig_kb_create_file_w);
        return orig
            ? orig(lpFileName, dwDesiredAccess, dwShareMode,
                    lpSecurityAttributes, dwCreationDisposition, dwFlagsAndAttributes, hTemplateFile)
            : INVALID_HANDLE_VALUE;
    }
}

static DWORD lt_resolve_jthread_tid(void *jthread_handle) {
    uintptr_t oop, jt, ost;
    if (!jthread_handle || g_tguard.off_thread_eetop <= 0
            || g_tguard.off_jt_osthread <= 0 || g_tguard.off_ost_tid <= 0) {
        return 0;
    }
    if (!lt_tguard_readable(jthread_handle, sizeof(uintptr_t))) return 0;
    oop = *(const uintptr_t *)jthread_handle;
    if (oop < 0x10000ULL || !lt_tguard_readable((const void *)(oop + (uintptr_t)g_tguard.off_thread_eetop), sizeof(uintptr_t))) {
        return 0;
    }
    jt = *(const uintptr_t *)(oop + (uintptr_t)g_tguard.off_thread_eetop);
    if (jt < 0x10000ULL || !lt_tguard_readable((const void *)(jt + (uintptr_t)g_tguard.off_jt_osthread), sizeof(uintptr_t))) {
        return 0;
    }
    ost = *(const uintptr_t *)(jt + (uintptr_t)g_tguard.off_jt_osthread);
    if (ost < 0x10000ULL || !lt_tguard_readable((const void *)(ost + (uintptr_t)g_tguard.off_ost_tid), sizeof(DWORD))) {
        return 0;
    }
    return *(const DWORD *)(ost + (uintptr_t)g_tguard.off_ost_tid);
}

static int lt_is_in_self_spawn(void) {
    return g_tguard.tls_in_self_spawn != 0
            && g_tguard.tls_in_self_spawn != TLS_OUT_OF_INDEXES
            && TlsGetValue(g_tguard.tls_in_self_spawn) != NULL;
}

static int lt_gate_allows_exit(int status, int *isJavaThreadOut) {
    void *env = NULL;
    const struct lt_rt_table_ *rt;
    lt_val_t arg;
    lt_u8 ok;
    int roBound = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.gate_bound != 0);
    lt_ref gateRef = roBound ? g_tg_ro_anchor.s.gate_mirror_ref : g_tguard.gate_mirror_ref;
    void *exitMid = roBound ? g_tg_ro_anchor.s.allow_exit_mid : g_tguard.allow_exit_mid;
    if (isJavaThreadOut) *isJavaThreadOut = 0;
    if (!g_tguard.vm || !lt_tguard_readable(g_tguard.vm, sizeof(void *))
            || !*g_tguard.vm || !(*g_tguard.vm)->GetEnv) {
        return roBound ? 0 : 1;
    }
    if ((*g_tguard.vm)->GetEnv(g_tguard.vm, &env, LT_RT_VERSION_1_6) != LT_VM_OK || !env) {
        return 0; /* Pure native thread */
    }
    if (isJavaThreadOut) *isJavaThreadOut = 1;
    if (!gateRef || !exitMid) {
        /* Fail-closed once gate has been bound in RO anchor; only allow during early pre-bind bootstrap. */
        return roBound ? 0 : 1;
    }
    if (g_tguard.tls_in_gate != 0 && g_tguard.tls_in_gate != TLS_OUT_OF_INDEXES) {
        if (TlsGetValue(g_tguard.tls_in_gate) != NULL) return 1;
    }
    if (!lt_tguard_readable(env, sizeof(void *))) return 0;
    rt = *(const struct lt_rt_table_ *const *)env;
    if (!rt || !rt->CallStaticBooleanMethodA) return 0;
    if (g_tguard.tls_in_gate != 0 && g_tguard.tls_in_gate != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tguard.tls_in_gate, (LPVOID)1);
    }
    arg.j = 0;
    arg.i = (lt_i32)status;
    ok = rt->CallStaticBooleanMethodA(env, gateRef, exitMid, &arg);
    if (rt->ExceptionCheck && rt->ExceptionCheck(env)) {
        if (rt->ExceptionClear) rt->ExceptionClear(env);
        ok = 0;
    }
    if (g_tguard.tls_in_gate != 0 && g_tguard.tls_in_gate != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tguard.tls_in_gate, NULL);
    }
    return ok ? 1 : 0;
}

static int lt_gate_allows_thread_control(void *ctx) {
    const struct lt_rt_table_ *rt;
    lt_u8 ok;
    int roBound = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.gate_bound != 0);
    lt_ref gateRef = roBound ? g_tg_ro_anchor.s.gate_mirror_ref : g_tguard.gate_mirror_ref;
    void *thrMid = roBound ? g_tg_ro_anchor.s.allow_thread_ctrl_mid : g_tguard.allow_thread_ctrl_mid;
    if (!ctx) return 0;
    if (!gateRef || !thrMid) return roBound ? 0 : 1;
    if (g_tguard.tls_in_gate != 0 && g_tguard.tls_in_gate != TLS_OUT_OF_INDEXES) {
        if (TlsGetValue(g_tguard.tls_in_gate) != NULL) return 1;
    }
    if (!lt_tguard_readable(ctx, sizeof(void *))) return 0;
    rt = *(const struct lt_rt_table_ *const *)ctx;
    if (!rt || !rt->CallStaticBooleanMethodA) return 0;
    if (g_tguard.tls_in_gate != 0 && g_tguard.tls_in_gate != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tguard.tls_in_gate, (LPVOID)1);
    }
    ok = rt->CallStaticBooleanMethodA(ctx, gateRef, thrMid, NULL);
    if (rt->ExceptionCheck && rt->ExceptionCheck(ctx)) {
        if (rt->ExceptionClear) rt->ExceptionClear(ctx);
        ok = 0;
    }
    if (g_tguard.tls_in_gate != 0 && g_tguard.tls_in_gate != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tguard.tls_in_gate, NULL);
    }
    return ok ? 1 : 0;
}

static BOOL WINAPI lt_hook_kb_create_process_internal_w(
        HANDLE hUserToken, LPCWSTR app, LPWSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCWSTR cwd, LPSTARTUPINFOW si, LPPROCESS_INFORMATION pi,
        PHANDLE hNewToken) {
    if (!lt_is_in_self_spawn() && lt_pg_should_block_win32_w(app, cmd)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    {
        pfn_CreateProcessInternalW orig = LT_ORIG(orig_kb_create_process_internal_w);
        return orig
            ? orig(hUserToken, app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi, hNewToken)
            : FALSE;
    }
}

static BOOL WINAPI lt_hook_kb_create_process_w(
        LPCWSTR app, LPWSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCWSTR cwd, LPSTARTUPINFOW si, LPPROCESS_INFORMATION pi) {
    if (!lt_is_in_self_spawn() && lt_pg_should_block_win32_w(app, cmd)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    {
        pfn_CreateProcessW orig = LT_ORIG(orig_kb_create_process_w);
        return orig ? orig(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi) : FALSE;
    }
}

static BOOL WINAPI lt_hook_kb_create_process_a(
        LPCSTR app, LPSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCSTR cwd, LPSTARTUPINFOA si, LPPROCESS_INFORMATION pi) {
    if (!lt_is_in_self_spawn() && lt_pg_should_block_win32_a(app, cmd)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    {
        pfn_CreateProcessA orig = LT_ORIG(orig_kb_create_process_a);
        return orig ? orig(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi) : FALSE;
    }
}

static BOOL WINAPI lt_hook_k32_create_process_w(
        LPCWSTR app, LPWSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCWSTR cwd, LPSTARTUPINFOW si, LPPROCESS_INFORMATION pi) {
    if (!lt_is_in_self_spawn() && lt_pg_should_block_win32_w(app, cmd)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    {
        pfn_CreateProcessW orig = LT_ORIG(orig_k32_create_process_w);
        return orig ? orig(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi) : FALSE;
    }
}

static BOOL WINAPI lt_hook_k32_create_process_a(
        LPCSTR app, LPSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCSTR cwd, LPSTARTUPINFOA si, LPPROCESS_INFORMATION pi) {
    if (!lt_is_in_self_spawn() && lt_pg_should_block_win32_a(app, cmd)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    {
        pfn_CreateProcessA orig = LT_ORIG(orig_k32_create_process_a);
        return orig ? orig(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi) : FALSE;
    }
}

static LONG NTAPI lt_hook_nt_create_user_process(
        PHANDLE ProcessHandle, PHANDLE ThreadHandle, ACCESS_MASK ProcessDesiredAccess, ACCESS_MASK ThreadDesiredAccess,
        PVOID ProcessObjectAttributes, PVOID ThreadObjectAttributes, ULONG ProcessFlags, ULONG ThreadFlags,
        PVOID ProcessParameters, PVOID CreateInfo, PVOID AttributeList) {
    if (!lt_is_in_self_spawn() && lt_pg_should_block_nt_create_user_process(ProcessParameters, AttributeList)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L;
    }
    {
        pfn_NtCreateUserProcess orig = LT_ORIG(orig_nt_create_user_process);
        return orig
            ? orig(ProcessHandle, ThreadHandle, ProcessDesiredAccess, ThreadDesiredAccess,
                ProcessObjectAttributes, ThreadObjectAttributes, ProcessFlags, ThreadFlags,
                ProcessParameters, CreateInfo, AttributeList)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_create_process_ex(
        PHANDLE ProcessHandle, ACCESS_MASK DesiredAccess, PVOID ObjectAttributes, HANDLE ParentProcess,
        ULONG Flags, HANDLE SectionHandle, HANDLE DebugPort, HANDLE ExceptionPort, BOOLEAN InJob) {
    if (!lt_is_in_self_spawn() && lt_pg_section_is_java_variant(SectionHandle)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L;
    }
    {
        pfn_NtCreateProcessEx orig = LT_ORIG(orig_nt_create_process_ex);
        return orig
            ? orig(ProcessHandle, DesiredAccess, ObjectAttributes, ParentProcess,
                Flags, SectionHandle, DebugPort, ExceptionPort, InJob)
            : (LONG)0xC0000022L;
    }
}

static LONG NTAPI lt_hook_nt_create_process(
        PHANDLE ProcessHandle, ACCESS_MASK DesiredAccess, PVOID ObjectAttributes, HANDLE ParentProcess,
        BOOLEAN InheritObjectTable, HANDLE SectionHandle, HANDLE DebugPort, HANDLE ExceptionPort) {
    if (!lt_is_in_self_spawn() && lt_pg_section_is_java_variant(SectionHandle)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L;
    }
    {
        pfn_NtCreateProcess orig = LT_ORIG(orig_nt_create_process);
        return orig
            ? orig(ProcessHandle, DesiredAccess, ObjectAttributes, ParentProcess,
                InheritObjectTable, SectionHandle, DebugPort, ExceptionPort)
            : (LONG)0xC0000022L;
    }
}

static int lt_is_protected_jthread_name(void *jthread) {
    jvmtiEnv *ti = g_tguard.ti;
    const struct jvmtiInterface_1_ *api = g_tguard.ti_api ? g_tguard.ti_api : (ti ? *ti : NULL);
    jvmtiThreadInfo tinfo;
    int prot = 0;
    if (!jthread || !ti || !api || !api->GetThreadInfo) return 0;
    memset(&tinfo, 0, sizeof(tinfo));
    if (api->GetThreadInfo(ti, (lt_ref)jthread, &tinfo) == JVMTI_ERROR_NONE && tinfo.name) {
        const char *cname = tinfo.name;
        if (strcmp(cname, "main") == 0
                || strcmp(cname, "Render thread") == 0
                || strcmp(cname, "Server thread") == 0
                || strncmp(cname, "modloading-worker-", 18) == 0
                || strncmp(cname, "Netty ", 6) == 0
                || strncmp(cname, "Worker-Main-", 12) == 0
                || strncmp(cname, "IO-Worker-", 10) == 0
                || strncmp(cname, "ForkJoinPool", 12) == 0
                || strncmp(cname, "lt-", 3) == 0
                || strncmp(cname, "LessierTranscen", 15) == 0) {
            prot = 1;
        }
        if (api->Deallocate) {
            api->Deallocate(ti, (unsigned char *)tinfo.name);
        }
    }
    return prot;
}

static int lt_is_protected_jthread(void *jthread) {
    DWORD tid = lt_resolve_jthread_tid(jthread);
    if (tid != 0 && lt_is_protected_tid(tid)) {
        return 1;
    }
    return lt_is_protected_jthread_name(jthread);
}

static void __stdcall lt_hook_jvm_suspend_thread(void *ctx, void *jthread) {
    if (lt_is_protected_jthread(jthread)
            || InterlockedCompareExchange(&g_tguard.all_return_active, 0, 0)
            || !lt_gate_allows_thread_control(ctx)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return;
    }
    {
        pfn_JVM_SuspendThread orig = LT_ORIG(orig_jvm_suspend_thread);
        if (orig) orig(ctx, jthread);
    }
}

static void __stdcall lt_hook_jvm_stop_thread(void *ctx, void *jthread, void *throwable) {
    if (lt_is_protected_jthread(jthread)
            || InterlockedCompareExchange(&g_tguard.all_return_active, 0, 0)
            || !lt_gate_allows_thread_control(ctx)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return;
    }
    {
        pfn_JVM_StopThread orig = LT_ORIG(orig_jvm_stop_thread);
        if (orig) orig(ctx, jthread, throwable);
    }
}

static void lt_resume_all_protected_tids(void) {
    DWORD selfTid = GetCurrentThreadId();
    int i;
    for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
        DWORD tid = (DWORD)InterlockedCompareExchange(&g_tguard.prot_tids[i], 0, 0);
        if (tid == 0 || tid == selfTid) continue;
        HANDLE h = OpenThread(THREAD_SUSPEND_RESUME, FALSE, tid);
        if (h) {
            ULONG prev = 0;
            int guard = 0;
            if (g_tguard.fn_nt_resume_thread) {
                while (guard++ < 16 && g_tguard.fn_nt_resume_thread(h, &prev) == 0 && prev > 1) {
                }
            } else {
                while (guard++ < 16 && ResumeThread(h) > 1) {
                }
            }
            CloseHandle(h);
        }
    }
}

static int lt_tguard_hook_one(void *target, void *detour, void **orig_out) {
    void *orig = NULL;
    if (!target || !detour) return 0;
    if (MH_CreateHook(target, detour, &orig) != MH_OK) return 0;
    /* Publish trampoline BEFORE enabling the hook so concurrent callers on hot
       syscalls (NtOpenFile/NtCreateFile/NtContinue) never observe a NULL orig pointer. */
    if (orig_out) *orig_out = orig;
    MemoryBarrier();
    if (MH_EnableHook(target) != MH_OK) {
        if (orig_out) *orig_out = NULL;
        return 0;
    }
    return 1;
}

static void lt_apply_process_mitigations(void) {
    typedef BOOL (WINAPI *pfn_SetProcessMitigationPolicy)(int, PVOID, SIZE_T);
    if (!g_tguard.mod_kernel32) return;
    pfn_SetProcessMitigationPolicy fn = (pfn_SetProcessMitigationPolicy)
            GetProcAddress(g_tguard.mod_kernel32, "SetProcessMitigationPolicy");
    if (!fn) return;
    /* ProcessExtensionPointDisablePolicy (6): block SetWindowsHookEx / AppInit_DLLs injection */
    DWORD extPolicy = 1u;
    fn(6, &extPolicy, sizeof(extPolicy));
    /* ProcessImageLoadPolicy (10): NoRemoteImages (bit 0) | NoLowMandatoryLabelImages (bit 1) */
    DWORD imgPolicy = 0x3u;
    fn(10, &imgPolicy, sizeof(imgPolicy));
}

static void lt_seal_all_orig_ptrs(void) {
    if (!lt_ro_anchor_begin_write()) return;
    g_tg_ro_anchor.s.orig.orig_nt_suspend_thread = g_tguard.orig_nt_suspend_thread;
    g_tg_ro_anchor.s.orig.orig_nt_suspend_process = g_tguard.orig_nt_suspend_process;
    g_tg_ro_anchor.s.orig.orig_nt_terminate_thread = g_tguard.orig_nt_terminate_thread;
    g_tg_ro_anchor.s.orig.orig_nt_set_context_thread = g_tguard.orig_nt_set_context_thread;
    g_tg_ro_anchor.s.orig.orig_nt_terminate_process = g_tguard.orig_nt_terminate_process;
    g_tg_ro_anchor.s.orig.orig_nt_protect_vm = g_tguard.orig_nt_protect_vm;
    g_tg_ro_anchor.s.orig.orig_nt_write_vm = g_tguard.orig_nt_write_vm;
    g_tg_ro_anchor.s.orig.orig_nt_free_vm = g_tguard.orig_nt_free_vm;
    g_tg_ro_anchor.s.orig.orig_nt_open_section = g_tguard.orig_nt_open_section;
    g_tg_ro_anchor.s.orig.orig_nt_unmap_view = g_tguard.orig_nt_unmap_view;
    g_tg_ro_anchor.s.orig.orig_nt_open_process = g_tguard.orig_nt_open_process;
    g_tg_ro_anchor.s.orig.orig_nt_queue_apc = g_tguard.orig_nt_queue_apc;
    g_tg_ro_anchor.s.orig.orig_nt_queue_apc_ex = g_tguard.orig_nt_queue_apc_ex;
    g_tg_ro_anchor.s.orig.orig_nt_terminate_job = g_tguard.orig_nt_terminate_job;
    g_tg_ro_anchor.s.orig.orig_rtl_add_veh = g_tguard.orig_rtl_add_veh;
    g_tg_ro_anchor.s.orig.orig_rtl_remove_veh = g_tguard.orig_rtl_remove_veh;
    g_tg_ro_anchor.s.orig.orig_rtl_add_vch = g_tguard.orig_rtl_add_vch;
    g_tg_ro_anchor.s.orig.orig_nt_set_info_thread = g_tguard.orig_nt_set_info_thread;
    g_tg_ro_anchor.s.orig.orig_nt_set_info_process = g_tguard.orig_nt_set_info_process;
    g_tg_ro_anchor.s.orig.orig_nt_continue = g_tguard.orig_nt_continue;
    g_tg_ro_anchor.s.orig.orig_nt_continue_ex = g_tguard.orig_nt_continue_ex;
    g_tg_ro_anchor.s.orig.orig_nt_open_file = g_tguard.orig_nt_open_file;
    g_tg_ro_anchor.s.orig.orig_nt_create_file = g_tguard.orig_nt_create_file;
    g_tg_ro_anchor.s.orig.orig_nt_create_user_process = g_tguard.orig_nt_create_user_process;
    g_tg_ro_anchor.s.orig.orig_nt_create_process_ex = g_tguard.orig_nt_create_process_ex;
    g_tg_ro_anchor.s.orig.orig_nt_create_process = g_tguard.orig_nt_create_process;
    g_tg_ro_anchor.s.orig.orig_kb_create_file_w = g_tguard.orig_kb_create_file_w;
    g_tg_ro_anchor.s.orig.orig_k32_create_file_w = g_tguard.orig_k32_create_file_w;
    g_tg_ro_anchor.s.orig.orig_kb_create_process_internal_w = g_tguard.orig_kb_create_process_internal_w;
    g_tg_ro_anchor.s.orig.orig_kb_create_process_w = g_tguard.orig_kb_create_process_w;
    g_tg_ro_anchor.s.orig.orig_kb_create_process_a = g_tguard.orig_kb_create_process_a;
    g_tg_ro_anchor.s.orig.orig_k32_create_process_w = g_tguard.orig_k32_create_process_w;
    g_tg_ro_anchor.s.orig.orig_k32_create_process_a = g_tguard.orig_k32_create_process_a;
    g_tg_ro_anchor.s.orig.orig_k32_exit_process = g_tguard.orig_k32_exit_process;
    g_tg_ro_anchor.s.orig.orig_kb_exit_process = g_tguard.orig_kb_exit_process;
    g_tg_ro_anchor.s.orig.orig_rtl_exit_user_process = g_tguard.orig_rtl_exit_user_process;
    g_tg_ro_anchor.s.orig.orig_raise_fail_fast = g_tguard.orig_raise_fail_fast;
    g_tg_ro_anchor.s.orig.orig_ucrt_exit = g_tguard.orig_ucrt_exit;
    g_tg_ro_anchor.s.orig.orig_ucrt_exit_fn = g_tguard.orig_ucrt_exit_fn;
    g_tg_ro_anchor.s.orig.orig_ucrt_Exit_fn = g_tguard.orig_ucrt_Exit_fn;
    g_tg_ro_anchor.s.orig.orig_ucrt_quick_exit = g_tguard.orig_ucrt_quick_exit;
    g_tg_ro_anchor.s.orig.orig_ucrt_abort = g_tguard.orig_ucrt_abort;
    g_tg_ro_anchor.s.orig.orig_msvcrt_exit = g_tguard.orig_msvcrt_exit;
    g_tg_ro_anchor.s.orig.orig_msvcrt_exit_fn = g_tguard.orig_msvcrt_exit_fn;
    g_tg_ro_anchor.s.orig.orig_msvcrt_abort = g_tguard.orig_msvcrt_abort;
    g_tg_ro_anchor.s.orig.orig_jvm_suspend_thread = g_tguard.orig_jvm_suspend_thread;
    g_tg_ro_anchor.s.orig.orig_jvm_stop_thread = g_tguard.orig_jvm_stop_thread;
    g_tg_ro_anchor.s.orig.orig_jvm_halt = g_tguard.orig_jvm_halt;
    if (g_tguard.mod_self) g_tg_ro_anchor.s.mod_self = g_tguard.mod_self;
    if (g_tguard.self_base >= 0x10000ULL && g_tguard.self_size > 0) {
        g_tg_ro_anchor.s.self_base = g_tguard.self_base;
        g_tg_ro_anchor.s.self_size = g_tguard.self_size;
    }
    lt_ro_anchor_end_write();
}

static void lt_install_thread_guard(void) {
    if (InterlockedCompareExchange(&g_tguard.installed, 1, 0) != 0) {
        lt_protect_tid(GetCurrentThreadId());
        return;
    }
    lt_protect_tid(GetCurrentThreadId());

    lt_vm_init_ssns();

    if (g_tguard.tls_in_self_spawn == 0 || g_tguard.tls_in_self_spawn == TLS_OUT_OF_INDEXES) {
        g_tguard.tls_in_self_spawn = TlsAlloc();
    }
    g_tguard.mod_exe = GetModuleHandleW(NULL);
    GetModuleHandleExW(
            GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
            (LPCWSTR)(uintptr_t)&lt_install_thread_guard, &g_tguard.mod_self);
    g_tguard.mod_jvm = GetModuleHandleA("jvm.dll");
    g_tguard.mod_java = GetModuleHandleA("java.dll");
    g_tguard.mod_instrument = GetModuleHandleA("instrument.dll");
    g_tguard.mod_ntdll = GetModuleHandleA("ntdll.dll");
    g_tguard.mod_kernel32 = GetModuleHandleA("kernel32.dll");
    g_tguard.mod_kernelbase = GetModuleHandleA("kernelbase.dll");
    g_tguard.mod_ucrtbase = GetModuleHandleA("ucrtbase.dll");
    g_tguard.mod_msvcrt = GetModuleHandleA("msvcrt.dll");
    {
        DWORD sLen = GetSystemDirectoryW(g_tguard.win_sys_dir, 500);
        if (sLen > 0 && sLen < 500) {
            if (g_tguard.win_sys_dir[sLen - 1] != L'\\') g_tguard.win_sys_dir[sLen++] = L'\\';
            g_tguard.win_sys_dir[sLen] = L'\0';
            g_tguard.win_sys_dir_len = (size_t)sLen;
        }
        if (g_tguard.mod_java) {
            DWORD jLen = GetModuleFileNameW(g_tguard.mod_java, g_tguard.jdk_bin_dir, 500);
            if (jLen > 0 && jLen < 500) {
                while (jLen > 0 && g_tguard.jdk_bin_dir[jLen - 1] != L'\\' && g_tguard.jdk_bin_dir[jLen - 1] != L'/') {
                    jLen--;
                }
                g_tguard.jdk_bin_dir[jLen] = L'\0';
                g_tguard.jdk_bin_dir_len = (size_t)jLen;
            }
        }
    }

    if (g_tguard.mod_ntdll) {
        void *pSusp = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSuspendThread");
        void *pRes  = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtResumeThread");
        void *pSuspP = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSuspendProcess");
        void *pTermT = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtTerminateThread");
        void *pSetCtx = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSetContextThread");
        void *pTermP = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtTerminateProcess");
        void *pRtlExit = (void *)GetProcAddress(g_tguard.mod_ntdll, "RtlExitUserProcess");
        void *pProtVm = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtProtectVirtualMemory");
        void *pWriteVm = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtWriteVirtualMemory");
        void *pFreeVm = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtFreeVirtualMemory");
        void *pOpenSec = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtOpenSection");
        void *pUnmapSec = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtUnmapViewOfSection");
        void *pOpenProc = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtOpenProcess");
        void *pQueueApc = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtQueueApcThread");
        void *pQueueApcEx = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtQueueApcThreadEx");
        void *pTermJob = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtTerminateJobObject");
        void *pAddVeh = (void *)GetProcAddress(g_tguard.mod_ntdll, "RtlAddVectoredExceptionHandler");
        void *pRemVeh = (void *)GetProcAddress(g_tguard.mod_ntdll, "RtlRemoveVectoredExceptionHandler");
        void *pAddVch = (void *)GetProcAddress(g_tguard.mod_ntdll, "RtlAddVectoredContinueHandler");
        void *pSetInfoT = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSetInformationThread");
        void *pSetInfoP = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSetInformationProcess");
        void *pCont = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtContinue");
        void *pContEx = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtContinueEx");
        void *pOpenF = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtOpenFile");
        void *pCreateF = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtCreateFile");
        void *pCreateP = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtCreateUserProcess");
        void *pCreatePEx = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtCreateProcessEx");
        void *pCreatePLeg = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtCreateProcess");
        g_tguard.fn_nt_resume_thread = (pfn_NtResumeThread)pRes;

        if (lt_tguard_hook_one(pSusp, (void *)lt_hook_nt_suspend_thread, (void **)&g_tguard.orig_nt_suspend_thread)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pSuspP, (void *)lt_hook_nt_suspend_process, (void **)&g_tguard.orig_nt_suspend_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pTermT, (void *)lt_hook_nt_terminate_thread, (void **)&g_tguard.orig_nt_terminate_thread)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pSetCtx, (void *)lt_hook_nt_set_context_thread, (void **)&g_tguard.orig_nt_set_context_thread)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pTermP, (void *)lt_hook_nt_terminate_process, (void **)&g_tguard.orig_nt_terminate_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pRtlExit, (void *)lt_hook_rtl_exit_user_process, (void **)&g_tguard.orig_rtl_exit_user_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pProtVm, (void *)lt_hook_nt_protect_virtual_memory, (void **)&g_tguard.orig_nt_protect_vm)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pWriteVm, (void *)lt_hook_nt_write_virtual_memory, (void **)&g_tguard.orig_nt_write_vm)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pFreeVm, (void *)lt_hook_nt_free_virtual_memory, (void **)&g_tguard.orig_nt_free_vm)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pOpenSec, (void *)lt_hook_nt_open_section, (void **)&g_tguard.orig_nt_open_section)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pUnmapSec, (void *)lt_hook_nt_unmap_view_of_section, (void **)&g_tguard.orig_nt_unmap_view)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pOpenProc, (void *)lt_hook_nt_open_process, (void **)&g_tguard.orig_nt_open_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pQueueApc, (void *)lt_hook_nt_queue_apc_thread, (void **)&g_tguard.orig_nt_queue_apc)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pQueueApcEx, (void *)lt_hook_nt_queue_apc_thread_ex, (void **)&g_tguard.orig_nt_queue_apc_ex)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pTermJob, (void *)lt_hook_nt_terminate_job_object, (void **)&g_tguard.orig_nt_terminate_job)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pAddVeh, (void *)lt_hook_rtl_add_veh, (void **)&g_tguard.orig_rtl_add_veh)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pRemVeh, (void *)lt_hook_rtl_remove_veh, (void **)&g_tguard.orig_rtl_remove_veh)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pAddVch, (void *)lt_hook_rtl_add_vch, (void **)&g_tguard.orig_rtl_add_vch)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pSetInfoT, (void *)lt_hook_nt_set_information_thread, (void **)&g_tguard.orig_nt_set_info_thread)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pSetInfoP, (void *)lt_hook_nt_set_information_process, (void **)&g_tguard.orig_nt_set_info_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pCont, (void *)lt_hook_nt_continue, (void **)&g_tguard.orig_nt_continue)) g_tguard.hooked_ntdll++;
        if (pContEx && pContEx != pCont && lt_tguard_hook_one(pContEx, (void *)lt_hook_nt_continue_ex, (void **)&g_tguard.orig_nt_continue_ex)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pOpenF, (void *)lt_hook_nt_open_file, (void **)&g_tguard.orig_nt_open_file)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pCreateF, (void *)lt_hook_nt_create_file, (void **)&g_tguard.orig_nt_create_file)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pCreateP, (void *)lt_hook_nt_create_user_process, (void **)&g_tguard.orig_nt_create_user_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pCreatePEx, (void *)lt_hook_nt_create_process_ex, (void **)&g_tguard.orig_nt_create_process_ex)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pCreatePLeg, (void *)lt_hook_nt_create_process, (void **)&g_tguard.orig_nt_create_process)) g_tguard.hooked_ntdll++;
    }
    {
        void *pKbCfW = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "CreateFileW") : NULL;
        void *pK32CfW = g_tguard.mod_kernel32 ? (void *)GetProcAddress(g_tguard.mod_kernel32, "CreateFileW") : NULL;
        void *pKbIntW = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "CreateProcessInternalW") : NULL;
        void *pKbW = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "CreateProcessW") : NULL;
        void *pKbA = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "CreateProcessA") : NULL;
        void *pK32W = g_tguard.mod_kernel32 ? (void *)GetProcAddress(g_tguard.mod_kernel32, "CreateProcessW") : NULL;
        void *pK32A = g_tguard.mod_kernel32 ? (void *)GetProcAddress(g_tguard.mod_kernel32, "CreateProcessA") : NULL;
        void *pK32Exit = g_tguard.mod_kernel32 ? (void *)GetProcAddress(g_tguard.mod_kernel32, "ExitProcess") : NULL;
        void *pKbExit = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "ExitProcess") : NULL;
        void *pKbRff = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "RaiseFailFastException") : NULL;
        if (pK32CfW && pK32CfW != pKbCfW && lt_tguard_hook_one(pK32CfW, (void *)lt_hook_k32_create_file_w, (void **)&g_tguard.orig_k32_create_file_w)) {
            g_tguard.k32_cfw_hooked = 1;
            g_tguard.hooked_ntdll++;
        }
        if (pKbCfW && lt_tguard_hook_one(pKbCfW, (void *)lt_hook_kb_create_file_w, (void **)&g_tguard.orig_kb_create_file_w)) g_tguard.hooked_ntdll++;
        if (pKbIntW && lt_tguard_hook_one(pKbIntW, (void *)lt_hook_kb_create_process_internal_w, (void **)&g_tguard.orig_kb_create_process_internal_w)) g_tguard.hooked_ntdll++;
        if (pKbW && lt_tguard_hook_one(pKbW, (void *)lt_hook_kb_create_process_w, (void **)&g_tguard.orig_kb_create_process_w)) g_tguard.hooked_ntdll++;
        if (pKbA && lt_tguard_hook_one(pKbA, (void *)lt_hook_kb_create_process_a, (void **)&g_tguard.orig_kb_create_process_a)) g_tguard.hooked_ntdll++;
        if (pK32W && pK32W != pKbW && lt_tguard_hook_one(pK32W, (void *)lt_hook_k32_create_process_w, (void **)&g_tguard.orig_k32_create_process_w)) g_tguard.hooked_ntdll++;
        if (pK32A && pK32A != pKbA && lt_tguard_hook_one(pK32A, (void *)lt_hook_k32_create_process_a, (void **)&g_tguard.orig_k32_create_process_a)) g_tguard.hooked_ntdll++;
        if (pK32Exit && lt_tguard_hook_one(pK32Exit, (void *)lt_hook_k32_exit_process, (void **)&g_tguard.orig_k32_exit_process)) g_tguard.hooked_ntdll++;
        if (pKbExit && pKbExit != pK32Exit && lt_tguard_hook_one(pKbExit, (void *)lt_hook_kb_exit_process, (void **)&g_tguard.orig_kb_exit_process)) g_tguard.hooked_ntdll++;
        if (pKbRff && lt_tguard_hook_one(pKbRff, (void *)lt_hook_raise_fail_fast, (void **)&g_tguard.orig_raise_fail_fast)) g_tguard.hooked_ntdll++;
    }
    if (g_tguard.mod_ucrtbase) {
        void *pUE = (void *)GetProcAddress(g_tguard.mod_ucrtbase, "_exit");
        void *pUExit = (void *)GetProcAddress(g_tguard.mod_ucrtbase, "exit");
        void *pUExitC = (void *)GetProcAddress(g_tguard.mod_ucrtbase, "_Exit");
        void *pUQuick = (void *)GetProcAddress(g_tguard.mod_ucrtbase, "quick_exit");
        void *pUA = (void *)GetProcAddress(g_tguard.mod_ucrtbase, "abort");
        if (lt_tguard_hook_one(pUE, (void *)lt_hook_ucrt_exit, (void **)&g_tguard.orig_ucrt_exit)) g_tguard.hooked_ntdll++;
        if (pUExit && pUExit != pUE && lt_tguard_hook_one(pUExit, (void *)lt_hook_ucrt_exit_fn, (void **)&g_tguard.orig_ucrt_exit_fn)) g_tguard.hooked_ntdll++;
        if (pUExitC && pUExitC != pUE && pUExitC != pUExit && lt_tguard_hook_one(pUExitC, (void *)lt_hook_ucrt_Exit_fn, (void **)&g_tguard.orig_ucrt_Exit_fn)) g_tguard.hooked_ntdll++;
        if (pUQuick && pUQuick != pUE && pUQuick != pUExit && pUQuick != pUExitC && lt_tguard_hook_one(pUQuick, (void *)lt_hook_ucrt_quick_exit, (void **)&g_tguard.orig_ucrt_quick_exit)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pUA, (void *)lt_hook_ucrt_abort, (void **)&g_tguard.orig_ucrt_abort)) g_tguard.hooked_ntdll++;
    }
    if (g_tguard.mod_msvcrt) {
        void *pME = (void *)GetProcAddress(g_tguard.mod_msvcrt, "_exit");
        void *pMExit = (void *)GetProcAddress(g_tguard.mod_msvcrt, "exit");
        void *pMA = (void *)GetProcAddress(g_tguard.mod_msvcrt, "abort");
        if (lt_tguard_hook_one(pME, (void *)lt_hook_msvcrt_exit, (void **)&g_tguard.orig_msvcrt_exit)) g_tguard.hooked_ntdll++;
        if (pMExit && pMExit != pME && lt_tguard_hook_one(pMExit, (void *)lt_hook_msvcrt_exit_fn, (void **)&g_tguard.orig_msvcrt_exit_fn)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pMA, (void *)lt_hook_msvcrt_abort, (void **)&g_tguard.orig_msvcrt_abort)) g_tguard.hooked_ntdll++;
    }
    if (g_tguard.mod_jvm) {
        void *pJvmSusp = (void *)GetProcAddress(g_tguard.mod_jvm, "JVM_SuspendThread");
        void *pJvmStop = (void *)GetProcAddress(g_tguard.mod_jvm, "JVM_StopThread");
        void *pJvmHalt = (void *)GetProcAddress(g_tguard.mod_jvm, "JVM_Halt");
        if (lt_tguard_hook_one(pJvmSusp, (void *)lt_hook_jvm_suspend_thread, (void **)&g_tguard.orig_jvm_suspend_thread)) g_tguard.hooked_jvm++;
        if (lt_tguard_hook_one(pJvmStop, (void *)lt_hook_jvm_stop_thread, (void **)&g_tguard.orig_jvm_stop_thread)) g_tguard.hooked_jvm++;
        if (lt_tguard_hook_one(pJvmHalt, (void *)lt_hook_jvm_halt, (void **)&g_tguard.orig_jvm_halt)) g_tguard.hooked_jvm++;
    }
    lt_seal_all_orig_ptrs();
    lt_apply_process_mitigations();
    lt_start_real_input_monitor();
}

#endif
