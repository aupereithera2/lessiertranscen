#ifndef LT_WIN32_OVERLAY_EXEC_H
#define LT_WIN32_OVERLAY_EXEC_H

#include <windows.h>
#include <tlhelp32.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>

#ifndef PW_RENDERFULLCONTENT
#define PW_RENDERFULLCONTENT 0x00000002
#endif

#ifndef WS_EX_NOACTIVATE
#define WS_EX_NOACTIVATE 0x08000000L
#endif

#ifndef CAPTUREBLT
#define CAPTUREBLT 0x40000000UL
#endif

static const wchar_t LT_OVERLAY_CLS_NAME[] = L"LT_ExecOverlay_Cls";
static volatile LONG g_lt_ov_cls_reg = 0;
static volatile LONG g_lt_ov_lock_init = 0;
static CRITICAL_SECTION g_lt_ov_lock;
static HWND g_lt_active_hwnds[32];
static int g_lt_active_count = 0;

static HWND g_lt_blocked_hwnds[32];
static volatile LONG g_lt_blocked_count = 0;
static volatile LONG g_lt_win32_hooks_init = 0;

static volatile PVOID g_lt_cap_hwnd = NULL;
static HWND g_lt_cap_mc_hwnd = NULL;
static DWORD g_lt_cap_pid = 0;
static int g_lt_cap_is_child = 0;

static void lt_ov_blank_hwnd(HWND hwnd);
static void lt_ov_release_hwnd(HWND h);
static DWORD WINAPI lt_ov_anim_thread(LPVOID param);
static int lt_ov_launch_from_ulw(HWND hWnd, POINT *pptDst, SIZE *psize, HDC hdcSrc, POINT *pptSrc);

typedef BOOL (WINAPI *lt_fn_ShowWindow)(HWND, int);
typedef BOOL (WINAPI *lt_fn_ShowWindowAsync)(HWND, int);
typedef BOOL (WINAPI *lt_fn_SetWindowPos)(HWND, HWND, int, int, int, int, UINT);
typedef BOOL (WINAPI *lt_fn_UpdateLayeredWindow)(HWND, HDC, POINT *, SIZE *, HDC, POINT *, COLORREF, BLENDFUNCTION *, DWORD);
typedef BOOL (WINAPI *lt_fn_UpdateLayeredWindowIndirect)(HWND, const UPDATELAYEREDWINDOWINFO *);

static lt_fn_ShowWindow g_orig_ShowWindow = NULL;
static lt_fn_ShowWindowAsync g_orig_ShowWindowAsync = NULL;
static lt_fn_SetWindowPos g_orig_SetWindowPos = NULL;
static lt_fn_UpdateLayeredWindow g_orig_UpdateLayeredWindow = NULL;
static lt_fn_UpdateLayeredWindowIndirect g_orig_UpdateLayeredWindowIndirect = NULL;

static int lt_ov_is_blocked_hwnd(HWND h) {
    LONG n = g_lt_blocked_count;
    if (n <= 0 || !h) return 0;
    if (n > 32) n = 32;
    for (LONG i = 0; i < n; i++) {
        if (g_lt_blocked_hwnds[i] == h) return 1;
    }
    return 0;
}

static BOOL WINAPI lt_hook_ShowWindow(HWND hWnd, int nCmdShow) {
    if (lt_ov_is_blocked_hwnd(hWnd) && nCmdShow != SW_HIDE) return TRUE;
    return g_orig_ShowWindow ? g_orig_ShowWindow(hWnd, nCmdShow) : FALSE;
}

static BOOL WINAPI lt_hook_ShowWindowAsync(HWND hWnd, int nCmdShow) {
    if (lt_ov_is_blocked_hwnd(hWnd) && nCmdShow != SW_HIDE) return TRUE;
    return g_orig_ShowWindowAsync ? g_orig_ShowWindowAsync(hWnd, nCmdShow) : FALSE;
}

static BOOL WINAPI lt_hook_SetWindowPos(HWND hWnd, HWND hAfter, int X, int Y, int cx, int cy, UINT uFlags) {
    if (lt_ov_is_blocked_hwnd(hWnd)) return TRUE;
    return g_orig_SetWindowPos ? g_orig_SetWindowPos(hWnd, hAfter, X, Y, cx, cy, uFlags) : FALSE;
}

static BOOL WINAPI lt_hook_UpdateLayeredWindow(HWND hWnd, HDC hdcDst, POINT *pptDst, SIZE *psize,
        HDC hdcSrc, POINT *pptSrc, COLORREF crKey, BLENDFUNCTION *pblend, DWORD dwFlags) {
    if (hWnd && g_lt_cap_hwnd == (PVOID)hWnd) {
        if (InterlockedCompareExchangePointer(&g_lt_cap_hwnd, NULL, (PVOID)hWnd) == (PVOID)hWnd) {
            lt_ov_launch_from_ulw(hWnd, pptDst, psize, hdcSrc, pptSrc);
            return TRUE;
        }
    }
    if (lt_ov_is_blocked_hwnd(hWnd)) return TRUE;
    return g_orig_UpdateLayeredWindow
        ? g_orig_UpdateLayeredWindow(hWnd, hdcDst, pptDst, psize, hdcSrc, pptSrc, crKey, pblend, dwFlags)
        : FALSE;
}

static BOOL WINAPI lt_hook_UpdateLayeredWindowIndirect(HWND hWnd, const UPDATELAYEREDWINDOWINFO *pULWInfo) {
    if (hWnd && pULWInfo && g_lt_cap_hwnd == (PVOID)hWnd) {
        if (InterlockedCompareExchangePointer(&g_lt_cap_hwnd, NULL, (PVOID)hWnd) == (PVOID)hWnd) {
            lt_ov_launch_from_ulw(hWnd, (POINT *)pULWInfo->pptDst, (SIZE *)pULWInfo->psize,
                pULWInfo->hdcSrc, (POINT *)pULWInfo->pptSrc);
            return TRUE;
        }
    }
    if (lt_ov_is_blocked_hwnd(hWnd)) return TRUE;
    return g_orig_UpdateLayeredWindowIndirect ? g_orig_UpdateLayeredWindowIndirect(hWnd, pULWInfo) : FALSE;
}

static void lt_ov_ensure_win32_hooks(void) {
    if (InterlockedCompareExchange(&g_lt_win32_hooks_init, 1, 0) != 0) {
        while (g_lt_win32_hooks_init != 2) Sleep(0);
        return;
    }
    MH_STATUS st = MH_Initialize();
    if (st == MH_OK || st == MH_ERROR_ALREADY_INITIALIZED) {
        HMODULE u32 = GetModuleHandleW(L"user32.dll");
        if (u32) {
            void *pShow = lt_pe_get_export(u32, "ShowWindow");
            void *pShowAsync = lt_pe_get_export(u32, "ShowWindowAsync");
            void *pSwp = lt_pe_get_export(u32, "SetWindowPos");
            void *pUlw = lt_pe_get_export(u32, "UpdateLayeredWindow");
            void *pUlwi = lt_pe_get_export(u32, "UpdateLayeredWindowIndirect");
            if (pShow && MH_CreateHook(pShow, (void *)lt_hook_ShowWindow, (void **)&g_orig_ShowWindow) == MH_OK) {
                MH_EnableHook(pShow);
            }
            if (pShowAsync && MH_CreateHook(pShowAsync, (void *)lt_hook_ShowWindowAsync, (void **)&g_orig_ShowWindowAsync) == MH_OK) {
                MH_EnableHook(pShowAsync);
            }
            if (pSwp && MH_CreateHook(pSwp, (void *)lt_hook_SetWindowPos, (void **)&g_orig_SetWindowPos) == MH_OK) {
                MH_EnableHook(pSwp);
            }
            if (pUlw && MH_CreateHook(pUlw, (void *)lt_hook_UpdateLayeredWindow, (void **)&g_orig_UpdateLayeredWindow) == MH_OK) {
                MH_EnableHook(pUlw);
            }
            if (pUlwi && MH_CreateHook(pUlwi, (void *)lt_hook_UpdateLayeredWindowIndirect, (void **)&g_orig_UpdateLayeredWindowIndirect) == MH_OK) {
                MH_EnableHook(pUlwi);
            }
        }
    }
    InterlockedExchange(&g_lt_win32_hooks_init, 2);
}

static void lt_ov_ensure_lock(void);

static void lt_ov_block_hwnd(HWND h) {
    if (!h) return;
    lt_ov_ensure_lock();
    EnterCriticalSection(&g_lt_ov_lock);
    LONG n = g_lt_blocked_count;
    int exists = 0;
    for (LONG i = 0; i < n && i < 32; i++) {
        if (g_lt_blocked_hwnds[i] == h) { exists = 1; break; }
    }
    if (!exists && n < 32) {
        g_lt_blocked_hwnds[n] = h;
        InterlockedExchange(&g_lt_blocked_count, n + 1);
    }
    LeaveCriticalSection(&g_lt_ov_lock);
}

static void lt_ov_unblock_hwnd(HWND h) {
    if (!h) return;
    lt_ov_ensure_lock();
    EnterCriticalSection(&g_lt_ov_lock);
    LONG n = g_lt_blocked_count;
    for (LONG i = 0; i < n && i < 32; i++) {
        if (g_lt_blocked_hwnds[i] == h) {
            g_lt_blocked_hwnds[i] = g_lt_blocked_hwnds[n - 1];
            g_lt_blocked_hwnds[n - 1] = NULL;
            InterlockedExchange(&g_lt_blocked_count, n - 1);
            break;
        }
    }
    LeaveCriticalSection(&g_lt_ov_lock);
}

static void lt_ov_ensure_lock(void) {
    if (InterlockedCompareExchange(&g_lt_ov_lock_init, 1, 0) == 0) {
        InitializeCriticalSection(&g_lt_ov_lock);
        InterlockedExchange(&g_lt_ov_lock_init, 2);
    } else {
        while (g_lt_ov_lock_init != 2) {
            Sleep(0);
        }
    }
}

static int lt_ov_try_claim_hwnd(HWND h) {
    lt_ov_ensure_lock();
    EnterCriticalSection(&g_lt_ov_lock);
    for (int i = 0; i < g_lt_active_count; i++) {
        if (g_lt_active_hwnds[i] == h) {
            LeaveCriticalSection(&g_lt_ov_lock);
            return 0;
        }
    }
    if (g_lt_active_count >= 32) {
        LeaveCriticalSection(&g_lt_ov_lock);
        return 0;
    }
    g_lt_active_hwnds[g_lt_active_count++] = h;
    LeaveCriticalSection(&g_lt_ov_lock);
    return 1;
}

static void lt_ov_release_hwnd(HWND h) {
    lt_ov_ensure_lock();
    EnterCriticalSection(&g_lt_ov_lock);
    for (int i = 0; i < g_lt_active_count; i++) {
        if (g_lt_active_hwnds[i] == h) {
            g_lt_active_hwnds[i] = g_lt_active_hwnds[--g_lt_active_count];
            break;
        }
    }
    LeaveCriticalSection(&g_lt_ov_lock);
}

static int lt_ov_is_safe_system_exe(const wchar_t *exeName) {
    static const wchar_t *const SAFE[] = {
        L"explorer.exe", L"dwm.exe", L"csrss.exe", L"winlogon.exe", L"svchost.exe",
        L"textinputhost.exe", L"shellexperiencehost.exe", L"startmenuexperiencehost.exe",
        L"searchhost.exe", L"searchapp.exe", L"applicationframehost.exe", L"lockapp.exe",
        L"ctfmon.exe", L"sihost.exe", L"taskmgr.exe", L"nvidia overlay.exe",
        L"nvsphelper64.exe", L"nvidia share.exe", L"gamebar.exe", L"gamebarpresencewriter.exe",
        L"discord.exe", L"obs64.exe", L"obs32.exe", L"bandicam.exe", L"wechat.exe",
        L"weixin.exe", L"qq.exe", L"tim.exe", L"chrome.exe", L"msedge.exe", L"firefox.exe",
        L"steam.exe", L"gameoverlayui.exe", L"rtss.exe", L"msiafterburner.exe",
        L"code.exe", L"devenv.exe", L"idea64.exe", L"clion64.exe"
    };
    if (!exeName || !exeName[0]) return 1;
    wchar_t lower[260];
    size_t i = 0;
    for (; exeName[i] && i < 259; i++) {
        wchar_t c = exeName[i];
        lower[i] = (c >= L'A' && c <= L'Z') ? (wchar_t)(c + 32) : c;
    }
    lower[i] = 0;
    for (size_t k = 0; k < sizeof(SAFE) / sizeof(SAFE[0]); k++) {
        if (wcscmp(lower, SAFE[k]) == 0) return 1;
    }
    if (wcsstr(lower, L"pcl") != NULL || wcsstr(lower, L"launcher") != NULL
            || wcsstr(lower, L"ime") != NULL || wcsstr(lower, L"sogou") != NULL
            || wcsstr(lower, L"baidu") != NULL || wcsstr(lower, L"microsoft") != NULL) {
        return 1;
    }
    return 0;
}

typedef struct {
    DWORD mcPid;
    DWORD childPids[64];
    int childCount;
} lt_pid_tree_t;

typedef struct {
    DWORD pid;
    DWORD ppid;
} lt_ov_proc_pair_t;

typedef struct {
    lt_ov_proc_pair_t *pairs;
    int count;
    int cap;
} lt_ov_proc_list_t;

static int lt_ov_collect_pairs_cb(DWORD pid, DWORD ppid, const wchar_t *image_name, size_t name_chars, void *ctx) {
    (void)image_name;
    (void)name_chars;
    lt_ov_proc_list_t *list = (lt_ov_proc_list_t *)ctx;
    if (list->count < list->cap) {
        list->pairs[list->count].pid = pid;
        list->pairs[list->count].ppid = ppid;
        list->count++;
    }
    return 1;
}

static void lt_ov_collect_children(lt_pid_tree_t *tree, DWORD mcPid) {
    tree->mcPid = mcPid;
    tree->childCount = 0;
    lt_ov_proc_pair_t pairs[1024];
    lt_ov_proc_list_t list;
    list.pairs = pairs;
    list.count = 0;
    list.cap = 1024;
    if (!lt_vm_enum_processes(lt_ov_collect_pairs_cb, &list)) return;
    // Two passes catch children and grandchildren of MC process in a single syscall snapshot.
    for (int pass = 0; pass < 2; pass++) {
        for (int k = 0; k < list.count; k++) {
            DWORD pid = list.pairs[k].pid;
            DWORD ppid = list.pairs[k].ppid;
            if (pid == mcPid) continue;
            int parentMatch = (ppid == mcPid);
            if (!parentMatch && pass == 1) {
                for (int i = 0; i < tree->childCount; i++) {
                    if (tree->childPids[i] == ppid) {
                        parentMatch = 1;
                        break;
                    }
                }
            }
            if (parentMatch) {
                int dup = 0;
                for (int i = 0; i < tree->childCount; i++) {
                    if (tree->childPids[i] == pid) { dup = 1; break; }
                }
                if (!dup && tree->childCount < 64) {
                    tree->childPids[tree->childCount++] = pid;
                }
            }
        }
    }
}

static int lt_ov_is_child_pid(const lt_pid_tree_t *tree, DWORD pid) {
    for (int i = 0; i < tree->childCount; i++) {
        if (tree->childPids[i] == pid) return 1;
    }
    return 0;
}

typedef struct {
    DWORD targetPid;
    wchar_t *out;
    int cap;
    int found;
} lt_ov_find_name_t;

static int lt_ov_find_name_cb(DWORD pid, DWORD ppid, const wchar_t *image_name, size_t name_chars, void *ctx) {
    (void)ppid;
    lt_ov_find_name_t *st = (lt_ov_find_name_t *)ctx;
    if (pid == st->targetPid) {
        if (image_name && name_chars > 0) {
            size_t copy = name_chars < (size_t)(st->cap - 1) ? name_chars : (size_t)(st->cap - 1);
            memcpy(st->out, image_name, copy * sizeof(wchar_t));
            st->out[copy] = 0;
            st->found = 1;
        }
        return 0;
    }
    return 1;
}

static int lt_ov_pid_exe_name(DWORD pid, wchar_t *out, int cap) {
    out[0] = 0;
    lt_ov_find_name_t st;
    st.targetPid = pid;
    st.out = out;
    st.cap = cap;
    st.found = 0;
    lt_vm_enum_processes(lt_ov_find_name_cb, &st);
    return st.found;
}

typedef struct {
    DWORD pid;
    HWND bestHwnd;
    int64_t bestArea;
} lt_find_mc_t;

static BOOL CALLBACK lt_ov_find_mc_cb(HWND h, LPARAM lp) {
    lt_find_mc_t *ctx = (lt_find_mc_t *)(uintptr_t)lp;
    if (!IsWindowVisible(h) || IsIconic(h)) return TRUE;
    DWORD pid = 0;
    GetWindowThreadProcessId(h, &pid);
    if (pid != ctx->pid) return TRUE;
    wchar_t cls[64];
    if (GetClassNameW(h, cls, 64) > 0 && wcscmp(cls, LT_OVERLAY_CLS_NAME) == 0) return TRUE;
    RECT r;
    if (!GetWindowRect(h, &r)) return TRUE;
    int64_t area = (int64_t)(r.right - r.left) * (int64_t)(r.bottom - r.top);
    if (area > ctx->bestArea) {
        ctx->bestArea = area;
        ctx->bestHwnd = h;
    }
    return TRUE;
}

static HWND lt_ov_resolve_mc_hwnd(HWND hinted, DWORD mcPid) {
    if (hinted != NULL && IsWindow(hinted)) return hinted;
    lt_find_mc_t ctx;
    ctx.pid = mcPid;
    ctx.bestHwnd = NULL;
    ctx.bestArea = 0;
    EnumWindows(lt_ov_find_mc_cb, (LPARAM)(uintptr_t)&ctx);
    return ctx.bestHwnd;
}

typedef struct {
    HWND mcHwnd;
    HWND targetHwnd;
    DWORD targetPid;
    int isChildProc;
    RECT origRect;
    int srcW;
    int srcH;
    uint32_t *srcPremul;
} lt_overlay_job_t;

static HANDLE lt_ov_spawn_gui_thread(LPTHREAD_START_ROUTINE fn, LPVOID param) {
    // Win32 GUI overlay animation thread (CreateWindowExW / UpdateLayeredWindow / DwmFlush)
    // requires CSRSS thread registration via CreateThread; fall back to direct syscall only if blocked.
    HANDLE th = CreateThread(NULL, 0, fn, param, 0, NULL);
    if (!th) {
        th = lt_vm_create_thread(fn, param, 0, NULL);
    }
    return th;
}

static int lt_ov_launch_from_ulw(HWND hWnd, POINT *pptDst, SIZE *psize, HDC hdcSrc, POINT *pptSrc) {
    HWND mcHwnd = g_lt_cap_mc_hwnd;
    DWORD pid = g_lt_cap_pid;
    int isChild = g_lt_cap_is_child;

    RECT wr;
    if (!GetWindowRect(hWnd, &wr)) {
        wr.left = 0; wr.top = 0; wr.right = 0; wr.bottom = 0;
    }
    int rawW = (psize && psize->cx >= 4) ? (int)psize->cx : (int)(wr.right - wr.left);
    int rawH = (psize && psize->cy >= 4) ? (int)psize->cy : (int)(wr.bottom - wr.top);
    int dstLeft = pptDst ? (int)pptDst->x : (int)wr.left;
    int dstTop = pptDst ? (int)pptDst->y : (int)wr.top;
    int srcX0 = pptSrc ? (int)pptSrc->x : 0;
    int srcY0 = pptSrc ? (int)pptSrc->y : 0;

    uint32_t *out = NULL;
    int dstW = 0, dstH = 0;
    RECT cropRect = { dstLeft, dstTop, dstLeft + rawW, dstTop + rawH };

    if (hdcSrc && rawW >= 4 && rawH >= 4 && rawW <= 4096 && rawH <= 4096) {
        HDC screenDC = GetDC(NULL);
        HDC memDC = screenDC ? CreateCompatibleDC(screenDC) : NULL;
        BITMAPINFO bmi;
        memset(&bmi, 0, sizeof(bmi));
        bmi.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
        bmi.bmiHeader.biWidth = rawW;
        bmi.bmiHeader.biHeight = -rawH;
        bmi.bmiHeader.biPlanes = 1;
        bmi.bmiHeader.biBitCount = 32;
        bmi.bmiHeader.biCompression = BI_RGB;
        void *bits = NULL;
        HBITMAP bmp = memDC ? CreateDIBSection(screenDC, &bmi, DIB_RGB_COLORS, &bits, NULL, 0) : NULL;
        if (bmp && bits) {
            HGDIOBJ oldBmp = SelectObject(memDC, bmp);
            memset(bits, 0, (size_t)rawW * (size_t)rawH * 4u);
            BitBlt(memDC, 0, 0, rawW, rawH, hdcSrc, srcX0, srcY0, SRCCOPY);
            const uint32_t *px = (const uint32_t *)bits;
            int minX = rawW, minY = rawH, maxX = -1, maxY = -1;
            for (int y = 0; y < rawH; y++) {
                const uint32_t *row = px + (size_t)y * (size_t)rawW;
                for (int x = 0; x < rawW; x++) {
                    uint8_t a = (uint8_t)(row[x] >> 24);
                    if (a > 8) {
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                    }
                }
            }
            if (maxX >= minX && maxY >= minY) {
                cropRect.left = dstLeft + minX;
                cropRect.top = dstTop + minY;
                cropRect.right = dstLeft + maxX + 1;
                cropRect.bottom = dstTop + maxY + 1;
                int cropW = maxX - minX + 1;
                int cropH = maxY - minY + 1;
                int scale = (cropW > 1280 || cropH > 1280) ? 2 : 1;
                dstW = cropW / scale;
                dstH = cropH / scale;
                if (dstW < 4) dstW = 4;
                if (dstH < 4) dstH = 4;
                out = (uint32_t *)malloc((size_t)dstW * (size_t)dstH * 4u);
                if (out) {
                    for (int y = 0; y < dstH; y++) {
                        int sy = minY + y * scale;
                        if (sy >= rawH) sy = rawH - 1;
                        const uint32_t *row = px + (size_t)sy * (size_t)rawW;
                        uint32_t *drow = out + (size_t)y * (size_t)dstW;
                        for (int x = 0; x < dstW; x++) {
                            int sx = minX + x * scale;
                            if (sx >= rawW) sx = rawW - 1;
                            uint32_t v = row[sx];
                            uint8_t a = (uint8_t)(v >> 24);
                            if (a == 0) {
                                drow[x] = 0;
                                continue;
                            }
                            // Source hdcSrc for UpdateLayeredWindow is already premultiplied BGRA.
                            int pr = (int)((v >> 16) & 0xFF);
                            int pg = (int)((v >> 8) & 0xFF);
                            int pb = (int)(v & 0xFF);
                            int rTint = (pr * 55 + (int)a * 45) / 100;
                            if (rTint > (int)a) rTint = (int)a;
                            int gTint = (pg * 35) / 100;
                            int bTint = (pb * 35) / 100;
                            drow[x] = ((uint32_t)a << 24) | ((uint32_t)rTint << 16) | ((uint32_t)gTint << 8) | (uint32_t)bTint;
                        }
                    }
                }
            }
            SelectObject(memDC, oldBmp);
            DeleteObject(bmp);
        }
        if (memDC) DeleteDC(memDC);
        if (screenDC) ReleaseDC(NULL, screenDC);
    }

    lt_ov_blank_hwnd(hWnd);
    lt_overlay_job_t *job = (lt_overlay_job_t *)calloc(1, sizeof(lt_overlay_job_t));
    if (job) {
        job->mcHwnd = mcHwnd;
        job->targetHwnd = hWnd;
        job->targetPid = pid;
        job->isChildProc = isChild;
        job->origRect = cropRect;
        job->srcW = dstW;
        job->srcH = dstH;
        job->srcPremul = out;
        HANDLE th = lt_ov_spawn_gui_thread(lt_ov_anim_thread, job);
        if (th) {
            CloseHandle(th);
            return out != NULL ? 1 : 0;
        }
        free(job);
    }
    if (out) free(out);
    lt_ov_release_hwnd(hWnd);
    return 0;
}

typedef struct {
    HWND mcHwnd;
    HWND targetHwnd;
    DWORD targetPid;
    int isChildProc;
} lt_cap_timeout_t;

static DWORD WINAPI lt_ov_cap_timeout_thread(LPVOID param) {
    lt_cap_timeout_t *t = (lt_cap_timeout_t *)param;
    if (!t) return 0;
    Sleep(120);
    if (InterlockedCompareExchangePointer(&g_lt_cap_hwnd, NULL, (PVOID)t->targetHwnd) == (PVOID)t->targetHwnd) {
        // Window did not call UpdateLayeredWindow within 120ms: fall back to blank suppressor.
        lt_ov_blank_hwnd(t->targetHwnd);
        lt_overlay_job_t *job = (lt_overlay_job_t *)calloc(1, sizeof(lt_overlay_job_t));
        if (job) {
            job->mcHwnd = t->mcHwnd;
            job->targetHwnd = t->targetHwnd;
            job->targetPid = t->targetPid;
            job->isChildProc = t->isChildProc;
            HANDLE th = lt_ov_spawn_gui_thread(lt_ov_anim_thread, job);
            if (th) {
                CloseHandle(th);
            } else {
                lt_ov_release_hwnd(t->targetHwnd);
                free(job);
            }
        } else {
            lt_ov_release_hwnd(t->targetHwnd);
        }
    }
    free(t);
    return 0;
}

static void lt_ov_blank_hwnd(HWND hwnd) {
    if (!hwnd || !IsWindow(hwnd)) return;
    lt_ov_block_hwnd(hwnd);
    if (g_orig_ShowWindowAsync) {
        g_orig_ShowWindowAsync(hwnd, SW_HIDE);
    } else {
        ShowWindowAsync(hwnd, SW_HIDE);
    }
    if (g_orig_SetWindowPos) {
        g_orig_SetWindowPos(hwnd, NULL, -32000, -32000, 0, 0,
            SWP_NOZORDER | SWP_NOACTIVATE | SWP_HIDEWINDOW | SWP_ASYNCWINDOWPOS);
    } else {
        SetWindowPos(hwnd, NULL, -32000, -32000, 0, 0,
            SWP_NOZORDER | SWP_NOACTIVATE | SWP_HIDEWINDOW | SWP_ASYNCWINDOWPOS);
    }
}

static void lt_ov_suppress_same_pid_overlays(HWND mcHwnd, DWORD targetPid) {
    if (!mcHwnd || !IsWindow(mcHwnd) || targetPid == 0) return;
    HWND cur = GetWindow(mcHwnd, GW_HWNDPREV);
    int steps = 0;
    while (cur != NULL && steps < 256) {
        steps++;
        HWND next = GetWindow(cur, GW_HWNDPREV);
        if (cur != mcHwnd && IsWindowVisible(cur) && !IsIconic(cur)) {
            wchar_t cls[64];
            if (GetClassNameW(cur, cls, 64) <= 0 || wcscmp(cls, LT_OVERLAY_CLS_NAME) != 0) {
                DWORD pid = 0;
                GetWindowThreadProcessId(cur, &pid);
                if (pid == targetPid || GetWindow(cur, GW_OWNER) == mcHwnd) {
                    lt_ov_blank_hwnd(cur);
                }
            }
        }
        cur = next;
    }
}

typedef HRESULT (WINAPI *lt_dwm_flush_fn)(void);
static lt_dwm_flush_fn g_lt_dwm_flush = NULL;
static volatile LONG g_lt_dwm_init = 0;

static void lt_ov_dwm_flush(void) {
    if (InterlockedCompareExchange(&g_lt_dwm_init, 1, 0) == 0) {
        HMODULE hDwm = GetModuleHandleW(L"dwmapi.dll");
        if (!hDwm) hDwm = LoadLibraryW(L"dwmapi.dll");
        if (hDwm) {
            g_lt_dwm_flush = (lt_dwm_flush_fn)lt_pe_get_export(hDwm, "DwmFlush");
        }
        InterlockedExchange(&g_lt_dwm_init, 2);
    } else {
        while (g_lt_dwm_init != 2) Sleep(0);
    }
    if (g_lt_dwm_flush) {
        g_lt_dwm_flush();
        g_lt_dwm_flush();
    } else {
        Sleep(22);
    }
}

static uint32_t *lt_ov_capture_red_premul(HWND hwnd, RECT r, RECT *outCropRect, int *outW, int *outH) {
    int rawW = r.right - r.left;
    int rawH = r.bottom - r.top;
    if (rawW < 4 || rawH < 4 || rawW > 4096 || rawH > 4096) return NULL;
    if (outCropRect) *outCropRect = r;

    HDC screenDC = GetDC(NULL);
    if (!screenDC) return NULL;
    HDC memDC = CreateCompatibleDC(screenDC);
    if (!memDC) {
        ReleaseDC(NULL, screenDC);
        return NULL;
    }

    BITMAPINFO bmi;
    memset(&bmi, 0, sizeof(bmi));
    bmi.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
    bmi.bmiHeader.biWidth = rawW;
    bmi.bmiHeader.biHeight = -rawH;
    bmi.bmiHeader.biPlanes = 1;
    bmi.bmiHeader.biBitCount = 32;
    bmi.bmiHeader.biCompression = BI_RGB;

    void *bits = NULL;
    HBITMAP bmp = CreateDIBSection(screenDC, &bmi, DIB_RGB_COLORS, &bits, NULL, 0);
    if (!bmp || !bits) {
        DeleteDC(memDC);
        ReleaseDC(NULL, screenDC);
        return NULL;
    }
    HGDIOBJ oldBmp = SelectObject(memDC, bmp);
    memset(bits, 0, (size_t)rawW * (size_t)rawH * 4u);

    LONG_PTR exStyle = GetWindowLongPtrW(hwnd, GWL_EXSTYLE);
    int isTransparentOverlay = ((exStyle & WS_EX_LAYERED) != 0) && ((exStyle & WS_EX_TRANSPARENT) != 0);

    BOOL ok = PrintWindow(hwnd, memDC, PW_RENDERFULLCONTENT);
    uint32_t *px = (uint32_t *)bits;
    int count = rawW * rawH;
    int anyNonZero = 0;
    int anyAlpha = 0;
    if (ok) {
        for (int i = 0; i < count; i += 3) {
            uint32_t v = px[i];
            if (v != 0) {
                anyNonZero = 1;
                if ((v >> 24) != 0) { anyAlpha = 1; break; }
            }
        }
    }
    if (!anyNonZero) {
        PrintWindow(hwnd, memDC, 0);
        for (int i = 0; i < count; i += 3) {
            uint32_t v = px[i];
            if (v != 0) {
                anyNonZero = 1;
                if ((v >> 24) != 0) { anyAlpha = 1; break; }
            }
        }
    }
    if (!anyNonZero) {
        if (isTransparentOverlay) {
            // DirectComposition / DXGI / UpdateLayeredWindow transparent overlay refused PrintWindow:
            // capture a before/after DWM screen diff with CAPTUREBLT (required for WS_EX_LAYERED!)
            // around hiding the overlay HWND so ONLY the overlay's drawn pixels are extracted.
            BitBlt(memDC, 0, 0, rawW, rawH, screenDC, r.left, r.top, SRCCOPY | CAPTUREBLT);
            lt_ov_blank_hwnd(hwnd);
            lt_ov_dwm_flush();

            HDC afterDC = CreateCompatibleDC(screenDC);
            void *afterBits = NULL;
            HBITMAP afterBmp = afterDC ? CreateDIBSection(screenDC, &bmi, DIB_RGB_COLORS, &afterBits, NULL, 0) : NULL;
            int diffCount = 0;
            if (afterDC && afterBmp && afterBits) {
                HGDIOBJ oldAfter = SelectObject(afterDC, afterBmp);
                BitBlt(afterDC, 0, 0, rawW, rawH, screenDC, r.left, r.top, SRCCOPY | CAPTUREBLT);
                const uint32_t *apx = (const uint32_t *)afterBits;
                for (int i = 0; i < count; i++) {
                    uint32_t bv = px[i];
                    uint32_t av = apx[i];
                    int db = (int)(bv & 0xFF) - (int)(av & 0xFF);
                    if (db < 0) db = -db;
                    int dg = (int)((bv >> 8) & 0xFF) - (int)((av >> 8) & 0xFF);
                    if (dg < 0) dg = -dg;
                    int dr = (int)((bv >> 16) & 0xFF) - (int)((av >> 16) & 0xFF);
                    if (dr < 0) dr = -dr;
                    int diff = dr + dg + db;
                    if (diff > 18) {
                        int a = diff >= 51 ? 255 : (diff * 5);
                        px[i] = ((uint32_t)a << 24) | (bv & 0x00FFFFFFu);
                        diffCount++;
                    } else {
                        px[i] = 0;
                    }
                }
                SelectObject(afterDC, oldAfter);
            }
            if (afterBmp) DeleteObject(afterBmp);
            if (afterDC) DeleteDC(afterDC);

            // Reject empty diff or pathological full-screen flash (>85% changed) to avoid spinning MC itself.
            if (diffCount < 16 || (int64_t)diffCount * 100 > (int64_t)count * 85) {
                SelectObject(memDC, oldBmp);
                DeleteObject(bmp);
                DeleteDC(memDC);
                ReleaseDC(NULL, screenDC);
                return NULL;
            }
            anyNonZero = 1;
            anyAlpha = 1;
        } else {
            BitBlt(memDC, 0, 0, rawW, rawH, screenDC, r.left, r.top, SRCCOPY | CAPTUREBLT);
            anyNonZero = 1;
            anyAlpha = 0;
        }
    }

    // Check layered colorkey / constant alpha if GDI left alpha=0
    COLORREF colorKey = 0;
    BYTE constAlpha = 255;
    DWORD layerFlags = 0;
    int hasColorKey = 0;
    if (!anyAlpha && (exStyle & WS_EX_LAYERED)) {
        if (GetLayeredWindowAttributes(hwnd, &colorKey, &constAlpha, &layerFlags)) {
            if (layerFlags & LWA_COLORKEY) hasColorKey = 1;
            if (!(layerFlags & LWA_ALPHA)) constAlpha = 255;
        }
    }

    // Compute tight non-transparent bounding box for transparent overlays so a small character
    // inside a full-window overlay pivots around its own feet instead of swinging across the screen.
    int cropX0 = 0, cropY0 = 0, cropX1 = rawW - 1, cropY1 = rawH - 1;
    uint8_t ckR = GetRValue(colorKey);
    uint8_t ckG = GetGValue(colorKey);
    uint8_t ckB = GetBValue(colorKey);
    if (anyAlpha || hasColorKey) {
        int minX = rawW, minY = rawH, maxX = -1, maxY = -1;
        for (int y = 0; y < rawH; y++) {
            const uint32_t *row = px + (size_t)y * (size_t)rawW;
            for (int x = 0; x < rawW; x++) {
                uint32_t v = row[x];
                uint8_t a = anyAlpha ? (uint8_t)(v >> 24) : constAlpha;
                if (!anyAlpha && hasColorKey) {
                    uint8_t b = (uint8_t)(v & 0xFF);
                    uint8_t g = (uint8_t)((v >> 8) & 0xFF);
                    uint8_t red = (uint8_t)((v >> 16) & 0xFF);
                    if (red == ckR && g == ckG && b == ckB) a = 0;
                }
                if (a > 8) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            SelectObject(memDC, oldBmp);
            DeleteObject(bmp);
            DeleteDC(memDC);
            ReleaseDC(NULL, screenDC);
            return NULL;
        }
        cropX0 = minX;
        cropY0 = minY;
        cropX1 = maxX;
        cropY1 = maxY;
        if (outCropRect) {
            outCropRect->left = r.left + cropX0;
            outCropRect->top = r.top + cropY0;
            outCropRect->right = r.left + cropX1 + 1;
            outCropRect->bottom = r.top + cropY1 + 1;
        }
    }

    int cropW = cropX1 - cropX0 + 1;
    int cropH = cropY1 - cropY0 + 1;
    int scale = (cropW > 1280 || cropH > 1280) ? 2 : 1;
    int dstW = cropW / scale;
    int dstH = cropH / scale;
    if (dstW < 4) dstW = 4;
    if (dstH < 4) dstH = 4;

    uint32_t *out = (uint32_t *)malloc((size_t)dstW * (size_t)dstH * 4u);
    if (out) {
        for (int y = 0; y < dstH; y++) {
            int sy = cropY0 + y * scale;
            if (sy >= rawH) sy = rawH - 1;
            const uint32_t *row = px + (size_t)sy * (size_t)rawW;
            uint32_t *drow = out + (size_t)y * (size_t)dstW;
            for (int x = 0; x < dstW; x++) {
                int sx = cropX0 + x * scale;
                if (sx >= rawW) sx = rawW - 1;
                uint32_t v = row[sx];
                uint8_t b = (uint8_t)(v & 0xFF);
                uint8_t g = (uint8_t)((v >> 8) & 0xFF);
                uint8_t red = (uint8_t)((v >> 16) & 0xFF);
                uint8_t a = anyAlpha ? (uint8_t)(v >> 24) : constAlpha;
                if (!anyAlpha && hasColorKey && red == ckR && g == ckG && b == ckB) {
                    a = 0;
                }
                if (a == 0) {
                    drow[x] = 0;
                    continue;
                }
                // Apply vivid Minecraft hurt red tint and premultiply by alpha for UpdateLayeredWindow.
                int rTint = (red * 55 + 255 * 45) / 100;
                if (rTint > 255) rTint = 255;
                int gTint = (g * 35) / 100;
                int bTint = (b * 35) / 100;
                uint8_t pr = (uint8_t)((rTint * a + 127) / 255);
                uint8_t pg = (uint8_t)((gTint * a + 127) / 255);
                uint8_t pb = (uint8_t)((bTint * a + 127) / 255);
                drow[x] = ((uint32_t)a << 24) | ((uint32_t)pr << 16) | ((uint32_t)pg << 8) | (uint32_t)pb;
            }
        }
        *outW = dstW;
        *outH = dstH;
    }

    SelectObject(memDC, oldBmp);
    DeleteObject(bmp);
    DeleteDC(memDC);
    ReleaseDC(NULL, screenDC);
    return out;
}

static DWORD WINAPI lt_ov_anim_thread(LPVOID param) {
    lt_overlay_job_t *job = (lt_overlay_job_t *)param;
    if (!job) return 0;

    // If no pixels were captured (e.g. offscreen diff was empty), hold the target overlay
    // blanked (0x0 region + SW_HIDE) for the full 1.1s in-game death tumble without closing it
    // prematurely (so the foreign mod's watchdog won't spawn a replacement window mid-tumble).
    if (!job->srcPremul) {
        LARGE_INTEGER freq, startTick, nowTick;
        QueryPerformanceFrequency(&freq);
        QueryPerformanceCounter(&startTick);
        for (;;) {
            lt_ov_blank_hwnd(job->targetHwnd);
            lt_ov_suppress_same_pid_overlays(job->mcHwnd, job->targetPid);
            QueryPerformanceCounter(&nowTick);
            float elapsedMs = (float)(nowTick.QuadPart - startTick.QuadPart) * 1000.0f / (float)freq.QuadPart;
            if (elapsedMs >= 1100.0f) break;
            Sleep(16);
        }
        if (job->targetHwnd && IsWindow(job->targetHwnd)) {
            lt_ov_blank_hwnd(job->targetHwnd);
            SetWindowPos(job->targetHwnd, NULL, -32000, -32000, 0, 0,
                SWP_NOZORDER | SWP_NOACTIVATE | SWP_HIDEWINDOW | SWP_ASYNCWINDOWPOS);
            PostMessageW(job->targetHwnd, WM_CLOSE, 0, 0);
            PostMessageW(job->targetHwnd, WM_QUIT, 0, 0);
        }
        if (job->isChildProc && job->targetPid != 0 && job->targetPid != GetCurrentProcessId()) {
            HANDLE hp = lt_vm_open_process(PROCESS_TERMINATE, job->targetPid);
            if (hp) {
                lt_vm_terminate_process(hp, 0);
                CloseHandle(hp);
            }
        }
        lt_ov_release_hwnd(job->targetHwnd);
        Sleep(50);
        lt_ov_unblock_hwnd(job->targetHwnd);
        free(job);
        return 0;
    }

    HINSTANCE hInst = GetModuleHandleW(NULL);
    if (InterlockedCompareExchange(&g_lt_ov_cls_reg, 1, 0) == 0) {
        WNDCLASSEXW wc;
        memset(&wc, 0, sizeof(wc));
        wc.cbSize = sizeof(wc);
        wc.lpfnWndProc = DefWindowProcW;
        wc.hInstance = hInst;
        wc.lpszClassName = LT_OVERLAY_CLS_NAME;
        RegisterClassExW(&wc);
        InterlockedExchange(&g_lt_ov_cls_reg, 2);
    } else {
        while (g_lt_ov_cls_reg != 2) Sleep(0);
    }

    int origW = job->origRect.right - job->origRect.left;
    int origH = job->origRect.bottom - job->origRect.top;
    int srcW = job->srcW;
    int srcH = job->srcH;
    float scaleX = (float)srcW / (float)(origW > 0 ? origW : 1);
    float scaleY = (float)srcH / (float)(origH > 0 ? origH : 1);

    // Canvas sized to hold clockwise 0..90 deg rotation around bottom-center pivot without clipping.
    int halfW = origW / 2;
    int maxRight = (origH > halfW ? origH : halfW) + 8;
    int maxLeft = halfW + 8;
    int maxUp = origH + 8;
    int maxDown = halfW + 8;
    int canvasW = maxLeft + maxRight;
    int canvasH = maxUp + maxDown;
    if (canvasW > 2560) canvasW = 2560;
    if (canvasH > 2048) canvasH = 2048;

    int pivotCanvasX = maxLeft;
    int pivotCanvasY = maxUp;
    int screenPivotX = job->origRect.left + halfW;
    int screenPivotY = job->origRect.bottom;
    int canvasLeft = screenPivotX - pivotCanvasX;
    int canvasTop = screenPivotY - pivotCanvasY;

    HWND animHwnd = CreateWindowExW(
        WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOPMOST | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW,
        LT_OVERLAY_CLS_NAME,
        L"",
        WS_POPUP,
        canvasLeft, canvasTop, canvasW, canvasH,
        NULL, NULL, hInst, NULL
    );

    if (animHwnd) {
        HDC screenDC = GetDC(NULL);
        HDC animDC = CreateCompatibleDC(screenDC);
        BITMAPINFO bmi;
        memset(&bmi, 0, sizeof(bmi));
        bmi.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
        bmi.bmiHeader.biWidth = canvasW;
        bmi.bmiHeader.biHeight = -canvasH;
        bmi.bmiHeader.biPlanes = 1;
        bmi.bmiHeader.biBitCount = 32;
        bmi.bmiHeader.biCompression = BI_RGB;
        void *dstBits = NULL;
        HBITMAP animBmp = CreateDIBSection(screenDC, &bmi, DIB_RGB_COLORS, &dstBits, NULL, 0);
        if (animBmp && dstBits) {
            HGDIOBJ oldBmp = SelectObject(animDC, animBmp);
            ShowWindow(animHwnd, SW_SHOWNOACTIVATE);

            LARGE_INTEGER freq, startTick, nowTick;
            QueryPerformanceFrequency(&freq);
            QueryPerformanceCounter(&startTick);

            BLENDFUNCTION bf;
            bf.BlendOp = AC_SRC_OVER;
            bf.BlendFlags = 0;
            bf.SourceConstantAlpha = 255;
            bf.AlphaFormat = AC_SRC_ALPHA;
            POINT ptDst = { canvasLeft, canvasTop };
            POINT ptSrc = { 0, 0 };
            SIZE sz = { canvasW, canvasH };

            const float durationMs = 1000.0f;
            for (;;) {
                QueryPerformanceCounter(&nowTick);
                float elapsedMs = (float)(nowTick.QuadPart - startTick.QuadPart) * 1000.0f / (float)freq.QuadPart;
                float norm = elapsedMs / durationMs;
                if (norm > 1.0f) norm = 1.0f;

                // Match Minecraft LivingEntityRenderer death tumble easing (hits 90 deg at 0.625s, holds until 1.0s).
                float p = norm / 0.625f;
                if (p > 1.0f) p = 1.0f;
                float angle = sqrtf(p) * (3.14159265f * 0.5f);
                float c = cosf(angle);
                float s = sinf(angle);

                // Fade slightly in the last 150ms for crisp disappearance.
                bf.SourceConstantAlpha = (norm > 0.85f)
                    ? (BYTE)(255.0f * (1.0f - (norm - 0.85f) / 0.15f))
                    : 255;

                // Inverse rotation: dst (x,y) relative to pivot -> src (rx, ry) -> src pixel (sx, sy)
                // Clockwise screen rotation by +angle:
                //   dst_dx =  c * rx - s * ry
                //   dst_dy =  s * rx + c * ry
                // Inverse:
                //   rx =  c * dst_dx + s * dst_dy
                //   ry = -s * dst_dx + c * dst_dy
                // Source local coords: sx = (rx + halfW) * scaleX, sy = (ry + origH) * scaleY
                uint32_t *dstPx = (uint32_t *)dstBits;
                memset(dstPx, 0, (size_t)canvasW * (size_t)canvasH * 4u);

                float stepXx = c * scaleX;
                float stepYx = -s * scaleY;
                float baseX0 = (float)(-pivotCanvasX);
                float baseSrcHalfW = (float)halfW * scaleX;
                float baseSrcH = (float)origH * scaleY;

                int32_t fpStepXx = (int32_t)(stepXx * 65536.0f);
                int32_t fpStepYx = (int32_t)(stepYx * 65536.0f);

                for (int dy = 0; dy < canvasH; dy++) {
                    float fdy = (float)(dy - pivotCanvasY);
                    float startSx = (c * baseX0 + s * fdy) * scaleX + baseSrcHalfW;
                    float startSy = (-s * baseX0 + c * fdy) * scaleY + baseSrcH;
                    int32_t fpSx = (int32_t)(startSx * 65536.0f);
                    int32_t fpSy = (int32_t)(startSy * 65536.0f);
                    uint32_t *drow = dstPx + (size_t)dy * (size_t)canvasW;
                    for (int dx = 0; dx < canvasW; dx++) {
                        int sx = fpSx >> 16;
                        int sy = fpSy >> 16;
                        if ((unsigned)sx < (unsigned)srcW && (unsigned)sy < (unsigned)srcH) {
                            drow[dx] = job->srcPremul[(size_t)sy * (size_t)srcW + (size_t)sx];
                        }
                        fpSx += fpStepXx;
                        fpSy += fpStepYx;
                    }
                }

                if (job->targetHwnd && IsWindow(job->targetHwnd)) {
                    lt_ov_blank_hwnd(job->targetHwnd);
                }
                lt_ov_suppress_same_pid_overlays(job->mcHwnd, job->targetPid);

                UpdateLayeredWindow(animHwnd, screenDC, &ptDst, &sz, animDC, &ptSrc, 0, &bf, ULW_ALPHA);

                MSG msg;
                while (PeekMessageW(&msg, animHwnd, 0, 0, PM_REMOVE)) {
                    TranslateMessage(&msg);
                    DispatchMessageW(&msg);
                }

                if (elapsedMs >= durationMs) break;
                Sleep(14);
            }

            SelectObject(animDC, oldBmp);
            DeleteObject(animBmp);
        }
        DeleteDC(animDC);
        ReleaseDC(NULL, screenDC);
        DestroyWindow(animHwnd);
    }

    // Finalize: close & destroy target overlay window cleanly.
    if (job->targetHwnd && IsWindow(job->targetHwnd)) {
        ShowWindowAsync(job->targetHwnd, SW_HIDE);
        SetWindowPos(job->targetHwnd, NULL, -32000, -32000, 0, 0,
            SWP_NOZORDER | SWP_NOACTIVATE | SWP_HIDEWINDOW | SWP_ASYNCWINDOWPOS);
        PostMessageW(job->targetHwnd, WM_CLOSE, 0, 0);
        PostMessageW(job->targetHwnd, WM_QUIT, 0, 0);
    }
    if (job->isChildProc && job->targetPid != 0 && job->targetPid != GetCurrentProcessId()) {
        HANDLE hp = lt_vm_open_process(PROCESS_TERMINATE, job->targetPid);
        if (hp) {
            lt_vm_terminate_process(hp, 0);
            CloseHandle(hp);
        }
    }

    lt_ov_release_hwnd(job->targetHwnd);
    Sleep(50);
    lt_ov_unblock_hwnd(job->targetHwnd);
    free(job->srcPremul);
    free(job);
    return 0;
}

/**
 * Scans visible windows strictly ABOVE the Minecraft HWND in Win32 Z-order that overlap it,
 * captures their content, hides them, plays a 1s red-tinted 90-degree death tumble in a layered
 * stand-in window, and closes/terminates them.
 *
 * flags & 1 == 0 (default safe): same PID (!= mcHwnd), owned by mcHwnd, or child/grandchild PID of MC.
 * flags & 1 != 0 (reinforced): also matches borderless layered click-through overlays closely covering
 * MC from non-whitelisted processes.
 */
static int64_t lt_execute_overlay_windows(HWND hintedMcHwnd, int flags) {
    lt_ov_ensure_win32_hooks();
    DWORD mcPid = GetCurrentProcessId();
    HWND mcHwnd = lt_ov_resolve_mc_hwnd(hintedMcHwnd, mcPid);
    if (!mcHwnd || !IsWindow(mcHwnd)) return 0;

    RECT mcRect;
    if (!GetWindowRect(mcHwnd, &mcRect)) return 0;
    int64_t mcArea = (int64_t)(mcRect.right - mcRect.left) * (int64_t)(mcRect.bottom - mcRect.top);
    if (mcArea <= 0) return 0;

    lt_pid_tree_t pidTree;
    lt_ov_collect_children(&pidTree, mcPid);
    int aggressive = (flags & 1) != 0;
    int64_t launched = 0;

    HWND cur = GetWindow(mcHwnd, GW_HWNDPREV);
    int steps = 0;
    while (cur != NULL && steps < 512 && launched < 8) {
        steps++;
        HWND next = GetWindow(cur, GW_HWNDPREV);
        if (cur == mcHwnd || !IsWindowVisible(cur) || IsIconic(cur)) {
            cur = next;
            continue;
        }
        wchar_t cls[64];
        if (GetClassNameW(cur, cls, 64) > 0 && wcscmp(cls, LT_OVERLAY_CLS_NAME) == 0) {
            cur = next;
            continue;
        }
        RECT r;
        if (!GetWindowRect(cur, &r)) {
            cur = next;
            continue;
        }
        int w = r.right - r.left;
        int h = r.bottom - r.top;
        if (w < 8 || h < 8) {
            cur = next;
            continue;
        }
        RECT inter;
        if (!IntersectRect(&inter, &r, &mcRect)) {
            cur = next;
            continue;
        }
        DWORD pid = 0;
        GetWindowThreadProcessId(cur, &pid);
        int isSamePid = (pid == mcPid);
        int isOwned = (GetWindow(cur, GW_OWNER) == mcHwnd);
        int isChild = lt_ov_is_child_pid(&pidTree, pid);
        int match = isSamePid || isOwned || isChild;

        if (!match && aggressive && pid != 0) {
            LONG_PTR style = GetWindowLongPtrW(cur, GWL_STYLE);
            LONG_PTR exStyle = GetWindowLongPtrW(cur, GWL_EXSTYLE);
            int isOverlayStyle = ((exStyle & WS_EX_LAYERED) != 0)
                    && ((exStyle & WS_EX_TRANSPARENT) != 0)
                    && ((style & WS_CAPTION) == 0);
            if (isOverlayStyle) {
                int64_t interArea = (int64_t)(inter.right - inter.left) * (int64_t)(inter.bottom - inter.top);
                if (interArea * 100 >= mcArea * 65) {
                    wchar_t exe[260];
                    if (lt_ov_pid_exe_name(pid, exe, 260) && !lt_ov_is_safe_system_exe(exe)) {
                        match = 1;
                    }
                }
            }
        }

        if (match && lt_ov_try_claim_hwnd(cur)) {
            LONG_PTR curEx = GetWindowLongPtrW(cur, GWL_EXSTYLE);
            int curLayeredOverlay = ((curEx & WS_EX_LAYERED) != 0) && ((curEx & WS_EX_TRANSPARENT) != 0);
            if (curLayeredOverlay && g_orig_UpdateLayeredWindow != NULL && g_lt_cap_hwnd == NULL) {
                // Directly capture the exact per-pixel RGBA hdcSrc on the overlay's very next
                // UpdateLayeredWindow call (<=16ms, zero MC background, zero PrintWindow/BitBlt race).
                g_lt_cap_mc_hwnd = mcHwnd;
                g_lt_cap_pid = pid;
                g_lt_cap_is_child = isChild;
                InterlockedExchangePointer(&g_lt_cap_hwnd, (PVOID)cur);
                lt_cap_timeout_t *tout = (lt_cap_timeout_t *)calloc(1, sizeof(lt_cap_timeout_t));
                if (tout) {
                    tout->mcHwnd = mcHwnd;
                    tout->targetHwnd = cur;
                    tout->targetPid = pid;
                    tout->isChildProc = isChild;
                    HANDLE th = lt_ov_spawn_gui_thread(lt_ov_cap_timeout_thread, tout);
                    if (th) CloseHandle(th);
                    else free(tout);
                }
                launched++;
                cur = next;
                continue;
            }
            int srcW = 0, srcH = 0;
            RECT cropRect = r;
            uint32_t *premul = lt_ov_capture_red_premul(cur, r, &cropRect, &srcW, &srcH);
            if (premul) {
                lt_overlay_job_t *job = (lt_overlay_job_t *)calloc(1, sizeof(lt_overlay_job_t));
                if (job) {
                    job->mcHwnd = mcHwnd;
                    job->targetHwnd = cur;
                    job->targetPid = pid;
                    job->isChildProc = isChild;
                    job->origRect = cropRect;
                    job->srcW = srcW;
                    job->srcH = srcH;
                    job->srcPremul = premul;
                    lt_ov_blank_hwnd(cur);
                    HANDLE th = lt_ov_spawn_gui_thread(lt_ov_anim_thread, job);
                    if (th) {
                        CloseHandle(th);
                        launched++;
                    } else {
                        lt_ov_release_hwnd(cur);
                        free(premul);
                        free(job);
                    }
                } else {
                    lt_ov_release_hwnd(cur);
                    free(premul);
                }
            } else {
                // DirectComposition/DXGI overlay had no capturable diff pixels: keep it 0x0-clipped
                // for the full 1.1s in-game tumble so it cannot reappear upright alongside the
                // falling in-game model, then close it cleanly at the end.
                lt_ov_blank_hwnd(cur);
                lt_overlay_job_t *job = (lt_overlay_job_t *)calloc(1, sizeof(lt_overlay_job_t));
                if (job) {
                    job->mcHwnd = mcHwnd;
                    job->targetHwnd = cur;
                    job->targetPid = pid;
                    job->isChildProc = isChild;
                    HANDLE th = lt_ov_spawn_gui_thread(lt_ov_anim_thread, job);
                    if (th) {
                        CloseHandle(th);
                    } else {
                        lt_ov_release_hwnd(cur);
                        free(job);
                    }
                } else {
                    lt_ov_release_hwnd(cur);
                }
            }
        }
        cur = next;
    }
    return launched;
}

#endif
