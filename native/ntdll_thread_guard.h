#ifndef LESSIER_NTDLL_THREAD_GUARD_H
#define LESSIER_NTDLL_THREAD_GUARD_H

#include <windows.h>
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include "MinHook.h"

#define LT_MAX_PROT_TIDS 64

typedef LONG (NTAPI *pfn_NtSuspendThread)(HANDLE, PULONG);
typedef LONG (NTAPI *pfn_NtResumeThread)(HANDLE, PULONG);
typedef LONG (NTAPI *pfn_NtSuspendProcess)(HANDLE);
typedef LONG (NTAPI *pfn_NtTerminateThread)(HANDLE, LONG);
typedef LONG (NTAPI *pfn_NtSetContextThread)(HANDLE, PCONTEXT);
typedef LONG (NTAPI *pfn_NtTerminateProcess)(HANDLE, LONG);
typedef LONG (NTAPI *pfn_NtCreateUserProcess)(
    PHANDLE, PHANDLE, ACCESS_MASK, ACCESS_MASK, PVOID, PVOID, ULONG, ULONG, PVOID, PVOID, PVOID);
typedef BOOL (WINAPI *pfn_CreateProcessW)(
    LPCWSTR, LPWSTR, LPSECURITY_ATTRIBUTES, LPSECURITY_ATTRIBUTES, BOOL, DWORD, LPVOID, LPCWSTR, LPSTARTUPINFOW, LPPROCESS_INFORMATION);
typedef BOOL (WINAPI *pfn_CreateProcessA)(
    LPCSTR, LPSTR, LPSECURITY_ATTRIBUTES, LPSECURITY_ATTRIBUTES, BOOL, DWORD, LPVOID, LPCSTR, LPSTARTUPINFOA, LPPROCESS_INFORMATION);
typedef void (JNICALL *pfn_JVM_SuspendThread)(JNIEnv *, jobject);
typedef void (JNICALL *pfn_JVM_StopThread)(JNIEnv *, jobject, jobject);

typedef struct {
    volatile LONG installed;
    volatile LONG prot_tids[LT_MAX_PROT_TIDS];
    volatile LONG64 blocked_ops;

    HMODULE mod_jvm;
    HMODULE mod_ntdll;
    HMODULE mod_kernel32;
    HMODULE mod_kernelbase;
    HMODULE mod_ucrtbase;
    HMODULE mod_msvcrt;

    pfn_NtSuspendThread orig_nt_suspend_thread;
    pfn_NtResumeThread fn_nt_resume_thread;
    pfn_NtSuspendProcess orig_nt_suspend_process;
    pfn_NtTerminateThread orig_nt_terminate_thread;
    pfn_NtSetContextThread orig_nt_set_context_thread;
    pfn_NtTerminateProcess orig_nt_terminate_process;
    pfn_NtCreateUserProcess orig_nt_create_user_process;
    pfn_CreateProcessW orig_kb_create_process_w;
    pfn_CreateProcessA orig_kb_create_process_a;
    pfn_CreateProcessW orig_k32_create_process_w;
    pfn_CreateProcessA orig_k32_create_process_a;

    pfn_JVM_SuspendThread orig_jvm_suspend_thread;
    pfn_JVM_StopThread orig_jvm_stop_thread;

    JavaVM *vm;
    jclass alice_cls;
    jmethodID enter_daemon_mid;
    jmethodID thread_get_name_mid;
    jclass gate_cls;
    jmethodID allow_thread_ctrl_mid;
    jmethodID allow_process_mid;

    int hooked_ntdll;
    int hooked_jvm;
} lt_thread_guard_t;

static lt_thread_guard_t g_tguard;

static void lt_protect_tid(DWORD tid) {
    int i;
    if (tid == 0) return;
    for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
        LONG cur = InterlockedCompareExchange(&g_tguard.prot_tids[i], 0, 0);
        if ((DWORD)cur == tid) return;
    }
    for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
        if (InterlockedCompareExchange(&g_tguard.prot_tids[i], (LONG)tid, 0) == 0) {
            return;
        }
    }
}

static int lt_is_protected_tid(DWORD tid) {
    int i;
    if (tid == 0) return 0;
    for (i = 0; i < LT_MAX_PROT_TIDS; ++i) {
        LONG cur = InterlockedCompareExchange(&g_tguard.prot_tids[i], 0, 0);
        if (cur != 0 && (DWORD)cur == tid) return 1;
    }
    return 0;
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
        return 0; /* STATUS_SUCCESS */
    }
    return g_tguard.orig_nt_suspend_thread
        ? g_tguard.orig_nt_suspend_thread(ThreadHandle, PreviousSuspendCount)
        : 0;
}

static LONG NTAPI lt_hook_nt_suspend_process(HANDLE ProcessHandle) {
    if (ProcessHandle == (HANDLE)(LONG_PTR)-1
            || (ProcessHandle != NULL && GetProcessId(ProcessHandle) == GetCurrentProcessId())) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return 0; /* STATUS_SUCCESS */
    }
    return g_tguard.orig_nt_suspend_process
        ? g_tguard.orig_nt_suspend_process(ProcessHandle)
        : 0;
}

static LONG NTAPI lt_hook_nt_terminate_thread(HANDLE ThreadHandle, LONG ExitStatus) {
    if (ThreadHandle != NULL && ThreadHandle != (HANDLE)(LONG_PTR)-2) {
        DWORD tid = GetThreadId(ThreadHandle);
        if ((tid != 0 && tid != GetCurrentThreadId() && lt_is_protected_tid(tid))
                || (tid == 0 && !lt_addr_in_module(__builtin_return_address(0), g_tguard.mod_jvm))) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            return 0; /* STATUS_SUCCESS */
        }
    }
    return g_tguard.orig_nt_terminate_thread
        ? g_tguard.orig_nt_terminate_thread(ThreadHandle, ExitStatus)
        : 0;
}

static LONG NTAPI lt_hook_nt_set_context_thread(HANDLE ThreadHandle, PCONTEXT Context) {
    if (ThreadHandle != NULL && ThreadHandle != (HANDLE)(LONG_PTR)-2) {
        DWORD tid = GetThreadId(ThreadHandle);
        if ((tid != 0 && tid != GetCurrentThreadId() && lt_is_protected_tid(tid))
                || tid == 0) {
            void *caller = __builtin_return_address(0);
            if (!lt_addr_in_module(caller, g_tguard.mod_jvm)) {
                InterlockedIncrement64(&g_tguard.blocked_ops);
                return 0; /* STATUS_SUCCESS */
            }
        }
    }
    return g_tguard.orig_nt_set_context_thread
        ? g_tguard.orig_nt_set_context_thread(ThreadHandle, Context)
        : 0;
}

static LONG NTAPI lt_hook_nt_terminate_process(HANDLE ProcessHandle, LONG ExitStatus) {
    if (ProcessHandle != NULL
            && (ProcessHandle == (HANDLE)(LONG_PTR)-1 || GetProcessId(ProcessHandle) == GetCurrentProcessId())) {
        void *caller = __builtin_return_address(0);
        if (!lt_is_system_runtime_caller(caller)) {
            InterlockedIncrement64(&g_tguard.blocked_ops);
            return 0; /* STATUS_SUCCESS */
        }
    }
    return g_tguard.orig_nt_terminate_process
        ? g_tguard.orig_nt_terminate_process(ProcessHandle, ExitStatus)
        : 0;
}

static int lt_is_protected_jthread(JNIEnv *env, jobject jthread) {
    jstring jname;
    const char *cname;
    int prot = 0;
    if (!env || !jthread) return 0;
    if (!g_tguard.thread_get_name_mid) {
        jclass tc = (*env)->FindClass(env, "java/lang/Thread");
        if (tc) {
            g_tguard.thread_get_name_mid = (*env)->GetMethodID(env, tc, "getName", "()Ljava/lang/String;");
            (*env)->DeleteLocalRef(env, tc);
        }
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    }
    if (!g_tguard.thread_get_name_mid) return 0;
    jname = (jstring)(*env)->CallObjectMethod(env, jthread, g_tguard.thread_get_name_mid);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        return 0;
    }
    if (!jname) return 0;
    cname = (*env)->GetStringUTFChars(env, jname, NULL);
    if (cname) {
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
        (*env)->ReleaseStringUTFChars(env, jname, cname);
    }
    (*env)->DeleteLocalRef(env, jname);
    return prot;
}

static void lt_bind_thread_gate(JNIEnv *env, jclass gateCls) {
    jmethodID mid;
    jmethodID procMid;
    if (!env || !gateCls) return;
    mid = (*env)->GetStaticMethodID(env, gateCls, "allowThreadControl", "()Z");
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        mid = NULL;
    }
    procMid = (*env)->GetStaticMethodID(env, gateCls, "allowProcess", "()Z");
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        procMid = NULL;
    }
    if (!mid && !procMid) return;
    if (g_tguard.gate_cls) {
        (*env)->DeleteGlobalRef(env, g_tguard.gate_cls);
    }
    g_tguard.gate_cls = (jclass)(*env)->NewGlobalRef(env, gateCls);
    g_tguard.allow_thread_ctrl_mid = mid;
    g_tguard.allow_process_mid = procMid;
}

static int lt_ascii_tolower(int c) {
    return (c >= 'A' && c <= 'Z') ? (c + ('a' - 'A')) : c;
}

static int lt_contains_ci_a(const char *hay, const char *needle) {
    size_t i, j;
    if (!hay || !needle || !*needle) return 0;
    for (i = 0; hay[i]; ++i) {
        for (j = 0; needle[j] && hay[i + j]; ++j) {
            if (lt_ascii_tolower((unsigned char)hay[i + j]) != lt_ascii_tolower((unsigned char)needle[j])) break;
        }
        if (!needle[j]) return 1;
    }
    return 0;
}

static int lt_contains_ci_w(const wchar_t *hay, const char *needle) {
    size_t i, j;
    if (!hay || !needle || !*needle) return 0;
    for (i = 0; hay[i]; ++i) {
        for (j = 0; needle[j] && hay[i + j]; ++j) {
            int hc = (hay[i + j] < 128) ? lt_ascii_tolower((int)hay[i + j]) : (int)hay[i + j];
            if (hc != lt_ascii_tolower((unsigned char)needle[j])) break;
        }
        if (!needle[j]) return 1;
    }
    return 0;
}

static int lt_is_blocked_cmd_w(LPCWSTR app, LPCWSTR cmd) {
    static const char *const kBad[] = {
        "java.exe", "javaw.exe", "javaagent", "pig2_agent",
        "cmd.exe", "powershell", "wscript", "cscript",
        "taskkill", "shutdown", "reg.exe", "sc.exe", "mshta"
    };
    size_t i;
    for (i = 0; i < sizeof(kBad) / sizeof(kBad[0]); ++i) {
        if (lt_contains_ci_w(app, kBad[i]) || lt_contains_ci_w(cmd, kBad[i])) return 1;
    }
    return 0;
}

static int lt_is_blocked_cmd_a(LPCSTR app, LPCSTR cmd) {
    static const char *const kBad[] = {
        "java.exe", "javaw.exe", "javaagent", "pig2_agent",
        "cmd.exe", "powershell", "wscript", "cscript",
        "taskkill", "shutdown", "reg.exe", "sc.exe", "mshta"
    };
    size_t i;
    for (i = 0; i < sizeof(kBad) / sizeof(kBad[0]); ++i) {
        if (lt_contains_ci_a(app, kBad[i]) || lt_contains_ci_a(cmd, kBad[i])) return 1;
    }
    return 0;
}

static int lt_gate_allows_process_creation(void) {
    JNIEnv *env = NULL;
    jboolean ok;
    if (!g_tguard.vm || !g_tguard.gate_cls || !g_tguard.allow_process_mid) return 1;
    if ((*g_tguard.vm)->GetEnv(g_tguard.vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK || !env) {
        return 0; /* Non-Java native thread trying to spawn process -> deny */
    }
    ok = (*env)->CallStaticBooleanMethod(env, g_tguard.gate_cls, g_tguard.allow_process_mid);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        return 0;
    }
    return ok ? 1 : 0;
}

static BOOL WINAPI lt_hook_kb_create_process_w(
        LPCWSTR app, LPWSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCWSTR cwd, LPSTARTUPINFOW si, LPPROCESS_INFORMATION pi) {
    if (lt_is_blocked_cmd_w(app, cmd) || !lt_gate_allows_process_creation()) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    return g_tguard.orig_kb_create_process_w
        ? g_tguard.orig_kb_create_process_w(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi)
        : FALSE;
}

static BOOL WINAPI lt_hook_kb_create_process_a(
        LPCSTR app, LPSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCSTR cwd, LPSTARTUPINFOA si, LPPROCESS_INFORMATION pi) {
    if (lt_is_blocked_cmd_a(app, cmd) || !lt_gate_allows_process_creation()) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    return g_tguard.orig_kb_create_process_a
        ? g_tguard.orig_kb_create_process_a(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi)
        : FALSE;
}

static BOOL WINAPI lt_hook_k32_create_process_w(
        LPCWSTR app, LPWSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCWSTR cwd, LPSTARTUPINFOW si, LPPROCESS_INFORMATION pi) {
    if (lt_is_blocked_cmd_w(app, cmd) || !lt_gate_allows_process_creation()) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    return g_tguard.orig_k32_create_process_w
        ? g_tguard.orig_k32_create_process_w(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi)
        : FALSE;
}

static BOOL WINAPI lt_hook_k32_create_process_a(
        LPCSTR app, LPSTR cmd, LPSECURITY_ATTRIBUTES pa, LPSECURITY_ATTRIBUTES ta,
        BOOL inherit, DWORD flags, LPVOID envBlock, LPCSTR cwd, LPSTARTUPINFOA si, LPPROCESS_INFORMATION pi) {
    if (lt_is_blocked_cmd_a(app, cmd) || !lt_gate_allows_process_creation()) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    return g_tguard.orig_k32_create_process_a
        ? g_tguard.orig_k32_create_process_a(app, cmd, pa, ta, inherit, flags, envBlock, cwd, si, pi)
        : FALSE;
}

static LONG NTAPI lt_hook_nt_create_user_process(
        PHANDLE ProcessHandle, PHANDLE ThreadHandle, ACCESS_MASK ProcessDesiredAccess, ACCESS_MASK ThreadDesiredAccess,
        PVOID ProcessObjectAttributes, PVOID ThreadObjectAttributes, ULONG ProcessFlags, ULONG ThreadFlags,
        PVOID ProcessParameters, PVOID CreateInfo, PVOID AttributeList) {
    void *caller = __builtin_return_address(0);
    if (!lt_is_system_runtime_caller(caller) || !lt_gate_allows_process_creation()) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return (LONG)0xC0000022L; /* STATUS_ACCESS_DENIED */
    }
    return g_tguard.orig_nt_create_user_process
        ? g_tguard.orig_nt_create_user_process(
            ProcessHandle, ThreadHandle, ProcessDesiredAccess, ThreadDesiredAccess,
            ProcessObjectAttributes, ThreadObjectAttributes, ProcessFlags, ThreadFlags,
            ProcessParameters, CreateInfo, AttributeList)
        : (LONG)0xC0000022L;
}

static int lt_gate_allows_thread_control(JNIEnv *env) {
    jboolean ok;
    if (!env || !g_tguard.gate_cls || !g_tguard.allow_thread_ctrl_mid) return 1;
    ok = (*env)->CallStaticBooleanMethod(env, g_tguard.gate_cls, g_tguard.allow_thread_ctrl_mid);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        return 1;
    }
    return ok ? 1 : 0;
}

static void JNICALL lt_hook_jvm_suspend_thread(JNIEnv *env, jobject jthread) {
    if (lt_is_protected_jthread(env, jthread) || !lt_gate_allows_thread_control(env)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return;
    }
    if (g_tguard.orig_jvm_suspend_thread) {
        g_tguard.orig_jvm_suspend_thread(env, jthread);
    }
}

static void JNICALL lt_hook_jvm_stop_thread(JNIEnv *env, jobject jthread, jobject throwable) {
    if (lt_is_protected_jthread(env, jthread) || !lt_gate_allows_thread_control(env)) {
        InterlockedIncrement64(&g_tguard.blocked_ops);
        return;
    }
    if (g_tguard.orig_jvm_stop_thread) {
        g_tguard.orig_jvm_stop_thread(env, jthread, throwable);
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
    if (MH_EnableHook(target) != MH_OK) return 0;
    if (orig_out) *orig_out = orig;
    return 1;
}

static void lt_install_thread_guard(JavaVM *vm) {
    if (InterlockedCompareExchange(&g_tguard.installed, 1, 0) != 0) {
        lt_protect_tid(GetCurrentThreadId());
        return;
    }
    g_tguard.vm = vm;
    lt_protect_tid(GetCurrentThreadId());

    g_tguard.mod_jvm = GetModuleHandleA("jvm.dll");
    g_tguard.mod_ntdll = GetModuleHandleA("ntdll.dll");
    g_tguard.mod_kernel32 = GetModuleHandleA("kernel32.dll");
    g_tguard.mod_kernelbase = GetModuleHandleA("kernelbase.dll");
    g_tguard.mod_ucrtbase = GetModuleHandleA("ucrtbase.dll");
    g_tguard.mod_msvcrt = GetModuleHandleA("msvcrt.dll");

    if (g_tguard.mod_ntdll) {
        void *pSusp = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSuspendThread");
        void *pRes  = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtResumeThread");
        void *pSuspP = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSuspendProcess");
        void *pTermT = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtTerminateThread");
        void *pSetCtx = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtSetContextThread");
        void *pTermP = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtTerminateProcess");
        void *pCreateP = (void *)GetProcAddress(g_tguard.mod_ntdll, "NtCreateUserProcess");
        g_tguard.fn_nt_resume_thread = (pfn_NtResumeThread)pRes;

        if (lt_tguard_hook_one(pSusp, (void *)lt_hook_nt_suspend_thread, (void **)&g_tguard.orig_nt_suspend_thread)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pSuspP, (void *)lt_hook_nt_suspend_process, (void **)&g_tguard.orig_nt_suspend_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pTermT, (void *)lt_hook_nt_terminate_thread, (void **)&g_tguard.orig_nt_terminate_thread)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pSetCtx, (void *)lt_hook_nt_set_context_thread, (void **)&g_tguard.orig_nt_set_context_thread)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pTermP, (void *)lt_hook_nt_terminate_process, (void **)&g_tguard.orig_nt_terminate_process)) g_tguard.hooked_ntdll++;
        if (lt_tguard_hook_one(pCreateP, (void *)lt_hook_nt_create_user_process, (void **)&g_tguard.orig_nt_create_user_process)) g_tguard.hooked_ntdll++;
    }
    {
        void *pKbW = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "CreateProcessW") : NULL;
        void *pKbA = g_tguard.mod_kernelbase ? (void *)GetProcAddress(g_tguard.mod_kernelbase, "CreateProcessA") : NULL;
        void *pK32W = g_tguard.mod_kernel32 ? (void *)GetProcAddress(g_tguard.mod_kernel32, "CreateProcessW") : NULL;
        void *pK32A = g_tguard.mod_kernel32 ? (void *)GetProcAddress(g_tguard.mod_kernel32, "CreateProcessA") : NULL;
        if (pKbW && lt_tguard_hook_one(pKbW, (void *)lt_hook_kb_create_process_w, (void **)&g_tguard.orig_kb_create_process_w)) g_tguard.hooked_ntdll++;
        if (pKbA && lt_tguard_hook_one(pKbA, (void *)lt_hook_kb_create_process_a, (void **)&g_tguard.orig_kb_create_process_a)) g_tguard.hooked_ntdll++;
        if (pK32W && pK32W != pKbW && lt_tguard_hook_one(pK32W, (void *)lt_hook_k32_create_process_w, (void **)&g_tguard.orig_k32_create_process_w)) g_tguard.hooked_ntdll++;
        if (pK32A && pK32A != pKbA && lt_tguard_hook_one(pK32A, (void *)lt_hook_k32_create_process_a, (void **)&g_tguard.orig_k32_create_process_a)) g_tguard.hooked_ntdll++;
    }
    if (g_tguard.mod_jvm) {
        void *pJvmSusp = (void *)GetProcAddress(g_tguard.mod_jvm, "JVM_SuspendThread");
        void *pJvmStop = (void *)GetProcAddress(g_tguard.mod_jvm, "JVM_StopThread");
        if (lt_tguard_hook_one(pJvmSusp, (void *)lt_hook_jvm_suspend_thread, (void **)&g_tguard.orig_jvm_suspend_thread)) g_tguard.hooked_jvm++;
        if (lt_tguard_hook_one(pJvmStop, (void *)lt_hook_jvm_stop_thread, (void **)&g_tguard.orig_jvm_stop_thread)) g_tguard.hooked_jvm++;
    }
}

static jlong lt_register_daemon_host(JNIEnv *env, jclass hostCls) {
    jmethodID mid;
    if (!env || !hostCls) return 0;
    mid = (*env)->GetStaticMethodID(env, hostCls, "enterNativeDaemon", "(J)V");
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        return 0;
    }
    if (!mid) return 0;
    if (g_tguard.alice_cls) {
        (*env)->DeleteGlobalRef(env, g_tguard.alice_cls);
    }
    g_tguard.alice_cls = (jclass)(*env)->NewGlobalRef(env, hostCls);
    g_tguard.enter_daemon_mid = mid;
    return g_tguard.alice_cls ? 1 : 0;
}

static DWORD WINAPI lt_java_daemon_trampoline(LPVOID param) {
    jlong taskId = (jlong)(uintptr_t)param;
    JavaVM *vm = g_tguard.vm;
    JNIEnv *env = NULL;
    JavaVMAttachArgs args;
    lt_protect_tid(GetCurrentThreadId());
    if (!vm || !g_tguard.alice_cls || !g_tguard.enter_daemon_mid) return 0;
    args.version = JNI_VERSION_1_8;
    args.name = "lt-native-daemon";
    args.group = NULL;
    if ((*vm)->AttachCurrentThreadAsDaemon(vm, (void **)&env, &args) != JNI_OK || !env) {
        return 0;
    }
    (*env)->CallStaticVoidMethod(env, g_tguard.alice_cls, g_tguard.enter_daemon_mid, taskId);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
    }
    (*vm)->DetachCurrentThread(vm);
    return 0;
}

static jlong lt_spawn_java_daemon(jlong taskId) {
    DWORD tid = 0;
    HANDLE h;
    if (!g_tguard.vm || !g_tguard.alice_cls || !g_tguard.enter_daemon_mid) return 0;
    h = CreateThread(NULL, 0, lt_java_daemon_trampoline, (LPVOID)(uintptr_t)taskId, 0, &tid);
    if (!h) return 0;
    if (tid != 0) lt_protect_tid(tid);
    CloseHandle(h);
    return (jlong)tid;
}

#endif
