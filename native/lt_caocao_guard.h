#ifndef LT_CAOCAO_GUARD_H
#define LT_CAOCAO_GUARD_H

#include <windows.h>
#include <aclapi.h>
#include <stddef.h>
#include <stdint.h>
#include <string.h>

typedef LONG (NTAPI *lt_pfn_nt_query_info_proc)(HANDLE, ULONG, PVOID, ULONG, PULONG);
typedef LONG (NTAPI *lt_pfn_nt_query_sys_info)(ULONG, PVOID, ULONG, PULONG);
typedef LONG (NTAPI *lt_pfn_nt_duplicate_object)(HANDLE, HANDLE, HANDLE, PHANDLE, ACCESS_MASK, ULONG, ULONG);

typedef struct {
    PVOID     Object;
    ULONG_PTR UniqueProcessId;
    ULONG_PTR HandleValue;
    ULONG     GrantedAccess;
    USHORT    CreatorBackTraceIndex;
    USHORT    ObjectTypeIndex;
    ULONG     HandleAttributes;
    ULONG     Reserved;
} lt_handle_entry_ex_t;

typedef struct {
    ULONG_PTR NumberOfHandles;
    ULONG_PTR Reserved;
    lt_handle_entry_ex_t Handles[1];
} lt_handle_info_ex_t;

_Static_assert(sizeof(lt_handle_entry_ex_t) == 0x28, "SYSTEM_HANDLE_TABLE_ENTRY_INFO_EX size");

typedef struct {
    ULONG NextEntryOffset;
    ULONG NumberOfThreads;
    LARGE_INTEGER Reserved1[3];
    LARGE_INTEGER CreateTime;
    LARGE_INTEGER UserTime;
    LARGE_INTEGER KernelTime;
    USHORT ImageNameLength;
    USHORT ImageNameMaximumLength;
    PWSTR ImageNameBuffer;
} lt_spi_head_t;

_Static_assert(offsetof(lt_spi_head_t, ImageNameLength) == 0x38, "SPI ImageNameLength offset");
_Static_assert(offsetof(lt_spi_head_t, ImageNameBuffer) == 0x40, "SPI ImageNameBuffer offset");

static volatile LONG g_dacl_sealed = 0;
static volatile DWORD g_lt_exempt_dbg_pid = 0;
static volatile HANDLE g_lt_dbg_guard_handle = NULL;
static volatile uint64_t g_self_fastfail_magic = 0;
static volatile uint64_t g_self_fastfail_armed = 0;

/* Authoritative PAGE_READONLY anchor readers implemented in ntdll_thread_guard.h */
static DWORD lt_ro_get_dbg_guard_pid(void);
static HANDLE lt_ro_get_dbg_guard_handle(void);
static uint64_t lt_ro_get_fastfail_magic(void);
static int lt_ro_copy_prot_tids(DWORD *out, int max_out);

static int lt_is_own_dbg_guard_alive(void) {
    DWORD pid = lt_ro_get_dbg_guard_pid();
    HANDLE h = lt_ro_get_dbg_guard_handle();
    if (pid == 0) pid = g_lt_exempt_dbg_pid;
    if (h == NULL) h = g_lt_dbg_guard_handle;
    if (pid == 0 || h == NULL) return 0;
    return WaitForSingleObject(h, 0) == WAIT_TIMEOUT ? 1 : 0;
}
static HANDLE g_solo_mutex = NULL;
static volatile LONG g_solo_mutex_state = 0; /* 0=uninit, 1=ok, -1=conflict */
static ULONGLONG g_caocao_last_patrol_ms = 0;
static ULONGLONG g_last_handle_strip_ms = 0;
static volatile LONG g_handle_strip_busy = 0;
static ULONGLONG g_self_glfw_first_seen_ms = 0;
static ULONGLONG g_self_glfw_bad_since_ms = 0;

static void lt_caocao_log_exit(const char *reason, DWORD hitPid, const wchar_t *cls, const wchar_t *title, const RECT *rc, int vis, int iconic) {
    (void)reason; (void)hitPid; (void)cls; (void)title; (void)rc; (void)vis; (void)iconic;
}

static __attribute__((always_inline, noreturn)) inline void lt_caocao_fastfail(void) {
    uint64_t magic = lt_ro_get_fastfail_magic();
    if (magic == 0) magic = g_self_fastfail_magic;
    uint64_t r11_auth = magic ^ 0x5A3C96F0A1B2C3D4ULL;
    g_self_fastfail_armed = magic ^ (uint64_t)GetCurrentThreadId() ^ 0x9E3779B97F4A7C15ULL;
    MemoryBarrier();
    lt_ntrace_msg("CAOCAO_FASTFAIL_TRIGGERED");
    __asm__ __volatile__(
        "movq %[auth], %%r11\n\t"
        "movl $7, %%ecx\n\t"
        "int $0x29"
        :
        : [auth] "r" (r11_auth)
        : "rcx", "r11", "memory");
    for (;;) {
        *(volatile uint32_t *)0 = 0xCA0CCA0Cu;
    }
}

static int lt_wbuf_eq_ci_ascii(const wchar_t *buf, size_t len, const char *ascii);

static int lt_is_critical_system_holder(HANDLE hProc) {
    wchar_t path[512];
    DWORD len = 510;
    const wchar_t *base;
    size_t blen;
    if (!hProc) return 0;
    if (!QueryFullProcessImageNameW(hProc, 0, path, &len) || len == 0) {
        return 0;
    }
    base = path;
    for (DWORD i = 0; i < len; ++i) {
        if (path[i] == L'\\' || path[i] == L'/') {
            base = path + i + 1;
        }
    }
    blen = (size_t)((path + len) - base);
    return lt_wbuf_eq_ci_ascii(base, blen, "csrss.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "lsass.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "smss.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "wininit.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "services.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "dwm.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "conhost.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "svchost.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "audiodg.exe")
            || lt_wbuf_eq_ci_ascii(base, blen, "MsMpEng.exe");
}

/* Actively revokes pre-existing Process AND protected-Thread handles to our process/threads
   held by external processes (such as launchers like PCL2 that received a PROCESS_ALL_ACCESS
   handle from CreateProcess before our 0-ACE DACL was applied) via a single
   NtQuerySystemInformation(64) snapshot + DUPLICATE_CLOSE_SOURCE. */
static int lt_strip_external_self_handles(int force) {
    ULONGLONG now = GetTickCount64();
    HMODULE hNt;
    lt_pfn_nt_query_sys_info fnQsi;
    lt_pfn_nt_duplicate_object fnDup;
    HANDLE hSelfReal = NULL;
    HANDLE localThrHandles[24];
    int nLocalThr = 0;
    DWORD selfPid;
    ULONG bufSize = 2u * 1024u * 1024u;
    uint8_t *buf = NULL;
    LONG st = -1;
    int stripped = 0;

    if (!force && g_last_handle_strip_ms != 0 && (now - g_last_handle_strip_ms) < 2500ULL) {
        return 0;
    }
    if (InterlockedCompareExchange(&g_handle_strip_busy, 1, 0) != 0) {
        return 0;
    }

    hNt = GetModuleHandleA("ntdll.dll");
    fnQsi = hNt ? (lt_pfn_nt_query_sys_info)GetProcAddress(hNt, "NtQuerySystemInformation") : NULL;
    fnDup = hNt ? (lt_pfn_nt_duplicate_object)GetProcAddress(hNt, "NtDuplicateObject") : NULL;
    if (!fnQsi || !fnDup) {
        InterlockedExchange(&g_handle_strip_busy, 0);
        return 0;
    }

    selfPid = GetCurrentProcessId();
    if (!DuplicateHandle(GetCurrentProcess(), GetCurrentProcess(), GetCurrentProcess(),
            &hSelfReal, PROCESS_QUERY_LIMITED_INFORMATION, FALSE, 0) || !hSelfReal) {
        InterlockedExchange(&g_handle_strip_busy, 0);
        return 0;
    }

    {
        DWORD protTids[24];
        int nTids = lt_ro_copy_prot_tids(protTids, 24);
        for (int t = 0; t < nTids && nLocalThr < 24; ++t) {
            HANDLE ht = OpenThread(THREAD_QUERY_LIMITED_INFORMATION, FALSE, protTids[t]);
            if (ht) {
                localThrHandles[nLocalThr++] = ht;
            }
        }
        if (nLocalThr == 0) {
            HANDLE hCurT = NULL;
            if (DuplicateHandle(GetCurrentProcess(), GetCurrentThread(), GetCurrentProcess(),
                    &hCurT, THREAD_QUERY_LIMITED_INFORMATION, FALSE, 0) && hCurT) {
                localThrHandles[nLocalThr++] = hCurT;
            }
        }
    }

    for (int attempt = 0; attempt < 5; ++attempt) {
        ULONG retLen = 0;
        buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, bufSize);
        if (!buf) break;
        st = fnQsi(64 /* SystemExtendedHandleInformation */, buf, bufSize, &retLen);
        if (st == 0) break;
        HeapFree(GetProcessHeap(), 0, buf);
        buf = NULL;
        if (st == (LONG)0xC0000004L) {
            bufSize = (retLen > bufSize ? retLen : bufSize * 2u) + 512u * 1024u;
            if (bufSize > 64u * 1024u * 1024u) break;
        } else {
            break;
        }
    }

    if (buf && st == 0) {
        const lt_handle_info_ex_t *info = (const lt_handle_info_ex_t *)buf;
        ULONG_PTR count = info->NumberOfHandles;
        ULONG_PTR maxPossible = (bufSize > offsetof(lt_handle_info_ex_t, Handles))
                ? (ULONG_PTR)((bufSize - offsetof(lt_handle_info_ex_t, Handles)) / sizeof(lt_handle_entry_ex_t))
                : 0;
        if (count > maxPossible) count = maxPossible;

        PVOID selfObj = NULL;
        USHORT procType = 0;
        PVOID protThrObjs[24];
        int nProtThrObjs = 0;
        USHORT thrType = 0;

        for (ULONG_PTR i = 0; i < count; ++i) {
            const lt_handle_entry_ex_t *e = &info->Handles[i];
            if (e->UniqueProcessId != (ULONG_PTR)selfPid) continue;
            if (e->HandleValue == (ULONG_PTR)hSelfReal) {
                selfObj = e->Object;
                procType = e->ObjectTypeIndex;
            } else if (nProtThrObjs < nLocalThr) {
                for (int t = 0; t < nLocalThr; ++t) {
                    if (e->HandleValue == (ULONG_PTR)localThrHandles[t]) {
                        protThrObjs[nProtThrObjs++] = e->Object;
                        thrType = e->ObjectTypeIndex;
                        break;
                    }
                }
            }
            if (selfObj != NULL && nProtThrObjs >= nLocalThr) break;
        }

        if (selfObj != NULL || nProtThrObjs > 0) {
            DWORD exemptDbgPid = lt_ro_get_dbg_guard_pid();
            if (exemptDbgPid == 0) {
                exemptDbgPid = (DWORD)InterlockedCompareExchange((volatile LONG *)&g_lt_exempt_dbg_pid, 0, 0);
            }
            for (ULONG_PTR i = 0; i < count; ++i) {
                const lt_handle_entry_ex_t *e = &info->Handles[i];
                int match = 0;
                if (selfObj != NULL && e->ObjectTypeIndex == procType && e->Object == selfObj) {
                    match = 1;
                } else if (thrType != 0 && e->ObjectTypeIndex == thrType && nProtThrObjs > 0) {
                    for (int t = 0; t < nProtThrObjs; ++t) {
                        if (e->Object == protThrObjs[t]) { match = 1; break; }
                    }
                }
                if (!match) continue;
                if (e->UniqueProcessId <= 4 || e->UniqueProcessId == (ULONG_PTR)selfPid) {
                    continue;
                }
                DWORD holderPid = (DWORD)e->UniqueProcessId;
                if (exemptDbgPid != 0 && holderPid == exemptDbgPid) {
                    continue;
                }
                HANDLE hHolder = OpenProcess(PROCESS_DUP_HANDLE | PROCESS_QUERY_LIMITED_INFORMATION, FALSE, holderPid);
                if (!hHolder) {
                    hHolder = OpenProcess(PROCESS_DUP_HANDLE, FALSE, holderPid);
                }
                if (!hHolder) continue;
                if (!lt_is_critical_system_holder(hHolder)) {
                    if (fnDup(hHolder, (HANDLE)e->HandleValue, NULL, NULL, 0, 0, DUPLICATE_CLOSE_SOURCE) >= 0) {
                        stripped++;
                    }
                }
                CloseHandle(hHolder);
            }
        }
        HeapFree(GetProcessHeap(), 0, buf);
    }

    for (int t = 0; t < nLocalThr; ++t) {
        CloseHandle(localThrHandles[t]);
    }
    CloseHandle(hSelfReal);
    g_last_handle_strip_ms = GetTickCount64();
    InterlockedExchange(&g_handle_strip_busy, 0);
    return stripped;
}

static void lt_seal_thread_dacl(HANDLE hThread) {
    ACL emptyAcl;
    if (!hThread) return;
    memset(&emptyAcl, 0, sizeof(emptyAcl));
    if (InitializeAcl(&emptyAcl, sizeof(emptyAcl), ACL_REVISION)) {
        SetSecurityInfo(
                hThread,
                SE_KERNEL_OBJECT,
                DACL_SECURITY_INFORMATION | PROTECTED_DACL_SECURITY_INFORMATION,
                NULL, NULL, &emptyAcl, NULL);
    }
}

static void lt_seal_thread_dacl_by_tid(DWORD tid) {
    if (tid == 0) return;
    if (tid == GetCurrentThreadId()) {
        lt_seal_thread_dacl(GetCurrentThread());
        return;
    }
    HANDLE h = OpenThread(WRITE_DAC, FALSE, tid);
    if (h) {
        lt_seal_thread_dacl(h);
        CloseHandle(h);
    }
}

/* Unconditional empty 0-ACE protected Process DACL (pure whitelist = empty set)
   paired with active remote handle revocation so pre-existing launcher handles
   are closed immediately and cannot be re-opened. */
static int lt_seal_process_dacl_force(int strip_now) {
    ACL emptyAcl;
    DWORD err;
    memset(&emptyAcl, 0, sizeof(emptyAcl));
    if (!InitializeAcl(&emptyAcl, sizeof(emptyAcl), ACL_REVISION)) {
        return 0;
    }
    err = SetSecurityInfo(
            GetCurrentProcess(),
            SE_KERNEL_OBJECT,
            DACL_SECURITY_INFORMATION | PROTECTED_DACL_SECURITY_INFORMATION,
            NULL,
            NULL,
            &emptyAcl,
            NULL);
    if (err == ERROR_SUCCESS) {
        InterlockedExchange(&g_dacl_sealed, 1);
        if (strip_now) {
            lt_strip_external_self_handles(1);
        }
        return 1;
    }
    return 0;
}

static int lt_seal_process_dacl(void) {
    if (InterlockedCompareExchange(&g_dacl_sealed, 0, 0) == 1) {
        return 1;
    }
    return lt_seal_process_dacl_force(1);
}

static void lt_verify_and_reseal_dacl(void) {
    PACL pDacl = NULL;
    PSECURITY_DESCRIPTOR pSd = NULL;
    int needReseal = 0;
    if (GetSecurityInfo(
            GetCurrentProcess(),
            SE_KERNEL_OBJECT,
            DACL_SECURITY_INFORMATION,
            NULL, NULL, &pDacl, NULL, &pSd) == ERROR_SUCCESS) {
        if (pDacl == NULL || pDacl->AceCount != 0) {
            needReseal = 1;
        }
        if (pSd) LocalFree(pSd);
    } else {
        needReseal = 1;
    }
    if (needReseal) {
        lt_seal_process_dacl_force(1);
    }
}

static int lt_wbuf_eq_ci_ascii(const wchar_t *buf, size_t len, const char *ascii) {
    size_t i = 0;
    if (!buf || !ascii) return 0;
    while (ascii[i] != '\0') {
        wchar_t wc;
        char c;
        if (i >= len) return 0;
        wc = buf[i];
        c = ascii[i];
        if (wc >= L'A' && wc <= L'Z') wc = (wchar_t)(wc - L'A' + L'a');
        if (c >= 'A' && c <= 'Z') c = (char)(c - 'A' + 'a');
        if ((wchar_t)(unsigned char)c != wc) return 0;
        i++;
    }
    return i == len;
}

static int lt_wbuf_contains_ci_ascii(const wchar_t *buf, size_t len, const char *needle) {
    size_t nlen = 0, i, j;
    if (!buf || !needle || !needle[0]) return 0;
    while (needle[nlen]) nlen++;
    if (nlen > len) return 0;
    for (i = 0; i + nlen <= len; ++i) {
        int ok = 1;
        for (j = 0; j < nlen; ++j) {
            wchar_t wc = buf[i + j];
            char nc = needle[j];
            if (wc >= L'A' && wc <= L'Z') wc = (wchar_t)(wc - L'A' + L'a');
            if (nc >= 'A' && nc <= 'Z') nc = (char)(nc - 'A' + 'a');
            if (wc != (wchar_t)(unsigned char)nc) { ok = 0; break; }
        }
        if (ok) return 1;
    }
    return 0;
}

typedef struct {
    DWORD selfPid;
    int otherMcWindowFound;
    DWORD otherPid;
    wchar_t otherCls[64];
    wchar_t otherTitle[128];
    HWND selfGlfwHwnd;
    int selfGlfwHasGood;
    DWORD otherJavaPids[64];
    int otherJavaCount;
} lt_win_scan_t;

static int lt_pid_in_list(const DWORD *pids, int count, DWORD pid) {
    for (int i = 0; i < count; ++i) {
        if (pids[i] == pid) return 1;
    }
    return 0;
}

static void lt_collect_other_java_pids(DWORD selfPid, DWORD *outPids, int maxOut, int *outCount) {
    HMODULE hNt = GetModuleHandleA("ntdll.dll");
    lt_pfn_nt_query_sys_info fnQsi = hNt
            ? (lt_pfn_nt_query_sys_info)GetProcAddress(hNt, "NtQuerySystemInformation") : NULL;
    ULONG bufSize = 256u * 1024u;
    uint8_t *buf = NULL;
    LONG st = -1;
    int cnt = 0;
    if (outCount) *outCount = 0;
    if (!fnQsi) return;

    for (int attempt = 0; attempt < 4; ++attempt) {
        ULONG retLen = 0;
        buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, bufSize);
        if (!buf) return;
        st = fnQsi(5 /* SystemProcessInformation */, buf, bufSize, &retLen);
        if (st == 0) break;
        HeapFree(GetProcessHeap(), 0, buf);
        buf = NULL;
        if (st == (LONG)0xC0000004L) {
            bufSize = (retLen > bufSize ? retLen : bufSize * 2u) + 65536u;
            if (bufSize > 16u * 1024u * 1024u) return;
        } else {
            return;
        }
    }
    if (!buf || st != 0) return;

    {
        size_t off = 0;
        while (off + 0x58u <= bufSize) {
            const lt_spi_head_t *e = (const lt_spi_head_t *)(buf + off);
            ULONG_PTR pid = *(const ULONG_PTR *)(buf + off + 0x50u);
            if (e->ImageNameBuffer && e->ImageNameLength >= 8) {
                size_t wlen = (size_t)(e->ImageNameLength / sizeof(wchar_t));
                if (lt_wbuf_eq_ci_ascii(e->ImageNameBuffer, wlen, "java.exe")
                        || lt_wbuf_eq_ci_ascii(e->ImageNameBuffer, wlen, "javaw.exe")) {
                    if (outPids && pid != (ULONG_PTR)selfPid && cnt < maxOut) {
                        outPids[cnt++] = (DWORD)pid;
                    }
                }
            }
            if (e->NextEntryOffset == 0 || off + e->NextEntryOffset <= off) break;
            off += e->NextEntryOffset;
        }
    }
    HeapFree(GetProcessHeap(), 0, buf);
    if (outCount) *outCount = cnt;
}

static BOOL CALLBACK lt_caocao_enum_win_cb(HWND hwnd, LPARAM lp) {
    lt_win_scan_t *st = (lt_win_scan_t *)lp;
    DWORD pid = 0;
    wchar_t cls[64];
    wchar_t title[128];
    int clen, tlen;
    int isGlfw;
    GetWindowThreadProcessId(hwnd, &pid);
    if (pid == 0) return TRUE;
    cls[0] = L'\0';
    clen = GetClassNameW(hwnd, cls, 64);
    isGlfw = (clen > 0) && (lt_wbuf_eq_ci_ascii(cls, (size_t)clen, "GLFW30")
            || lt_wbuf_eq_ci_ascii(cls, (size_t)clen, "LWJGL"));
    if (pid == st->selfPid) {
        if (isGlfw) {
            int vis = IsWindowVisible(hwnd) ? 1 : 0;
            int iconic = IsIconic(hwnd) ? 1 : 0;
            RECT rc;
            int good = 0;
            if (iconic) {
                good = 1;
            } else if (vis && GetWindowRect(hwnd, &rc)) {
                int w = rc.right - rc.left;
                int h = rc.bottom - rc.top;
                if (w >= 120 && h >= 120 && rc.right > 0 && rc.bottom > 0) {
                    good = 1;
                }
            }
            if (good) {
                st->selfGlfwHwnd = hwnd;
                st->selfGlfwHasGood = 1;
            } else if (!st->selfGlfwHasGood && st->selfGlfwHwnd == NULL) {
                st->selfGlfwHwnd = hwnd;
            }
        }
        return TRUE;
    }
    if (isGlfw) {
        st->otherMcWindowFound = 1;
        st->otherPid = pid;
        memcpy(st->otherCls, cls, sizeof(cls));
        st->otherTitle[0] = L'\0';
        GetWindowTextW(hwnd, st->otherTitle, 128);
        return FALSE;
    }
    if (lt_pid_in_list(st->otherJavaPids, st->otherJavaCount, pid)) {
        title[0] = L'\0';
        tlen = GetWindowTextW(hwnd, title, 128);
        if (tlen > 0 && lt_wbuf_contains_ci_ascii(title, (size_t)tlen, "minecraft")) {
            st->otherMcWindowFound = 1;
            st->otherPid = pid;
            memcpy(st->otherCls, cls, sizeof(cls));
            memcpy(st->otherTitle, title, sizeof(title));
            return FALSE;
        }
    }
    return TRUE;
}

static int lt_scan_mc_windows_ex(lt_win_scan_t *outSt) {
    lt_win_scan_t st;
    memset(&st, 0, sizeof(st));
    st.selfPid = GetCurrentProcessId();
    lt_collect_other_java_pids(st.selfPid, st.otherJavaPids, 64, &st.otherJavaCount);
    EnumWindows(lt_caocao_enum_win_cb, (LPARAM)&st);
    if (outSt) *outSt = st;
    return st.otherMcWindowFound;
}

static int lt_scan_mc_windows_and_parent(HWND *outSelfGlfw, int *outUnused) {
    lt_win_scan_t st;
    int found = lt_scan_mc_windows_ex(&st);
    (void)outUnused;
    if (outSelfGlfw) *outSelfGlfw = st.selfGlfwHwnd;
    return found;
}

static int lt_acquire_solo_mutex(void) {
    LONG cur = InterlockedCompareExchange(&g_solo_mutex_state, 0, 0);
    if (cur != 0) return cur == 1;
    {
        HANDLE h = CreateMutexW(NULL, FALSE, L"Local\\LT_SOLO_MC_GUARD_V1");
        if (!h) {
            InterlockedExchange(&g_solo_mutex_state, -1);
            return 0;
        }
        if (GetLastError() == ERROR_ALREADY_EXISTS) {
            CloseHandle(h);
            InterlockedExchange(&g_solo_mutex_state, -1);
            return 0;
        }
        g_solo_mutex = h;
        InterlockedExchange(&g_solo_mutex_state, 1);
        return 1;
    }
}

static uint32_t lt_collect_caocao_flags(const uint8_t *peb) {
    uint32_t flags = 0;
    HMODULE hNt = GetModuleHandleA("ntdll.dll");
    lt_pfn_nt_query_info_proc fnQip = hNt
            ? (lt_pfn_nt_query_info_proc)GetProcAddress(hNt, "NtQueryInformationProcess") : NULL;
    if (fnQip) {
        HANDLE dbgObj = NULL;
        ULONG noDebugInherit = 1;
        int ownDbg = lt_is_own_dbg_guard_alive();
        if (!ownDbg && fnQip(GetCurrentProcess(), 0x1E /* ProcessDebugObjectHandle */, &dbgObj, sizeof(dbgObj), NULL) == 0
                && dbgObj != NULL) {
            flags |= 0x10u;
        }
        if (!ownDbg && fnQip(GetCurrentProcess(), 0x1F /* ProcessDebugFlags */, &noDebugInherit, sizeof(noDebugInherit), NULL) == 0
                && noDebugInherit == 0) {
            flags |= 0x20u;
        }
    }
    (void)peb;
    if (!lt_acquire_solo_mutex()) {
        flags |= 0x80u;
    }
    if (lt_scan_mc_windows_and_parent(NULL, NULL)) {
        flags |= 0x100u;
    }
    return flags;
}

/* Periodic runtime patrol called from watchdog (~1s cooldown):
   self-destructs immediately if a second MC window spawns, a debugger attaches,
   or our own GLFW window is stealth-hidden/offscreen while not minimized. */
static void lt_caocao_runtime_patrol(void) {
    ULONGLONG now = GetTickCount64();
    lt_win_scan_t winSt;
    HWND selfGlfw = NULL;
    const uint8_t *peb;
    if (g_caocao_last_patrol_ms != 0 && (now - g_caocao_last_patrol_ms) < 1000ULL) {
        return;
    }
    g_caocao_last_patrol_ms = now;

    if (InterlockedCompareExchange(&g_dacl_sealed, 0, 0) == 0) {
        lt_seal_process_dacl();
    } else {
        lt_verify_and_reseal_dacl();
        lt_strip_external_self_handles(0);
    }

    peb = (const uint8_t *)__readgsqword(0x60);
    if (peb && peb[0x02] != 0) {
        lt_ntrace_msg("CAOCAO_REASON_PEB_DBG");
        lt_caocao_log_exit("PEB_DBG", 0, NULL, NULL, NULL, 0, 0);
        lt_caocao_fastfail();
    }
    {
        HMODULE hNt = GetModuleHandleA("ntdll.dll");
        lt_pfn_nt_query_info_proc fnQip = hNt
                ? (lt_pfn_nt_query_info_proc)GetProcAddress(hNt, "NtQueryInformationProcess") : NULL;
        if (fnQip) {
            ULONG_PTR dbgPort = 0;
            if (fnQip(GetCurrentProcess(), 7, &dbgPort, sizeof(dbgPort), NULL) == 0
                    && dbgPort != 0
                    && !lt_is_own_dbg_guard_alive()) {
                lt_ntrace_kv_u("CAOCAO_REASON_DBG_PORT", "port", (uint64_t)dbgPort, 0, 0, 0, 0);
                lt_caocao_log_exit("DBG_PORT", 0, NULL, NULL, NULL, 0, 0);
                lt_caocao_fastfail();
            }
        }
    }

    if (lt_scan_mc_windows_ex(&winSt)) {
        lt_ntrace_msg("CAOCAO_REASON_OTHER_MC_WIN");
        lt_caocao_log_exit("OTHER_MC_WIN", winSt.otherPid, winSt.otherCls, winSt.otherTitle, NULL, 0, 0);
        lt_caocao_fastfail();
    }
    selfGlfw = winSt.selfGlfwHwnd;

    if (selfGlfw != NULL) {
        if (g_self_glfw_first_seen_ms == 0) {
            g_self_glfw_first_seen_ms = now;
        } else if ((now - g_self_glfw_first_seen_ms) > 15000ULL) {
            if (winSt.selfGlfwHasGood || IsIconic(selfGlfw)) {
                g_self_glfw_bad_since_ms = 0;
            } else {
                RECT rc;
                int vis = IsWindowVisible(selfGlfw) ? 1 : 0;
                int iconic = IsIconic(selfGlfw) ? 1 : 0;
                int stealth = !vis;
                memset(&rc, 0, sizeof(rc));
                if (GetWindowRect(selfGlfw, &rc) && !stealth) {
                    int w = rc.right - rc.left;
                    int h = rc.bottom - rc.top;
                    if (w < 120 || h < 120 || rc.right <= 0 || rc.bottom <= 0) {
                        stealth = 1;
                    }
                }
                if (stealth) {
                    if (g_self_glfw_bad_since_ms == 0) {
                        g_self_glfw_bad_since_ms = now;
                    } else if ((now - g_self_glfw_bad_since_ms) >= 5000ULL) {
                        wchar_t cls[64];
                        wchar_t title[128];
                        cls[0] = L'\0';
                        title[0] = L'\0';
                        GetClassNameW(selfGlfw, cls, 64);
                        GetWindowTextW(selfGlfw, title, 128);
                        lt_caocao_log_exit("SELF_GLFW_STEALTH", winSt.selfPid, cls, title, &rc, vis, iconic);
                        lt_caocao_fastfail();
                    }
                } else {
                    g_self_glfw_bad_since_ms = 0;
                }
            }
        }
    }
}

#endif
