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

static const wchar_t LT_OVERLAY_CLS_NAME[] = L"LT_ExecOverlay_Cls";
static volatile LONG g_lt_ov_cls_reg = 0;
static volatile LONG g_lt_ov_lock_init = 0;
static CRITICAL_SECTION g_lt_ov_lock;
static HWND g_lt_active_hwnds[32];
static int g_lt_active_count = 0;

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

static void lt_ov_collect_children(lt_pid_tree_t *tree, DWORD mcPid) {
    tree->mcPid = mcPid;
    tree->childCount = 0;
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snap == INVALID_HANDLE_VALUE) return;
    PROCESSENTRY32W pe;
    pe.dwSize = sizeof(pe);
    // Two passes catch children and grandchildren of MC process.
    for (int pass = 0; pass < 2; pass++) {
        if (Process32FirstW(snap, &pe)) {
            do {
                if (pe.th32ProcessID == mcPid) continue;
                int parentMatch = (pe.th32ParentProcessID == mcPid);
                if (!parentMatch && pass == 1) {
                    for (int i = 0; i < tree->childCount; i++) {
                        if (tree->childPids[i] == pe.th32ParentProcessID) {
                            parentMatch = 1;
                            break;
                        }
                    }
                }
                if (parentMatch) {
                    int dup = 0;
                    for (int i = 0; i < tree->childCount; i++) {
                        if (tree->childPids[i] == pe.th32ProcessID) { dup = 1; break; }
                    }
                    if (!dup && tree->childCount < 64) {
                        tree->childPids[tree->childCount++] = pe.th32ProcessID;
                    }
                }
            } while (Process32NextW(snap, &pe));
        }
    }
    CloseHandle(snap);
}

static int lt_ov_is_child_pid(const lt_pid_tree_t *tree, DWORD pid) {
    for (int i = 0; i < tree->childCount; i++) {
        if (tree->childPids[i] == pid) return 1;
    }
    return 0;
}

static int lt_ov_pid_exe_name(DWORD pid, wchar_t *out, int cap) {
    out[0] = 0;
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snap == INVALID_HANDLE_VALUE) return 0;
    PROCESSENTRY32W pe;
    pe.dwSize = sizeof(pe);
    int found = 0;
    if (Process32FirstW(snap, &pe)) {
        do {
            if (pe.th32ProcessID == pid) {
                wcsncpy(out, pe.szExeFile, (size_t)(cap - 1));
                out[cap - 1] = 0;
                found = 1;
                break;
            }
        } while (Process32NextW(snap, &pe));
    }
    CloseHandle(snap);
    return found;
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
    HWND targetHwnd;
    DWORD targetPid;
    int isChildProc;
    RECT origRect;
    int srcW;
    int srcH;
    uint32_t *srcPremul;
} lt_overlay_job_t;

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
            // DirectComposition / DXGI transparent overlay refused PrintWindow: NEVER BitBlt the
            // opaque Minecraft background behind it (which would spin the whole game screen!).
            // Caller will still hide & close the overlay HWND so the in-game renderer shows cleanly.
            SelectObject(memDC, oldBmp);
            DeleteObject(bmp);
            DeleteDC(memDC);
            ReleaseDC(NULL, screenDC);
            return NULL;
        }
        BitBlt(memDC, 0, 0, rawW, rawH, screenDC, r.left, r.top, SRCCOPY);
        anyNonZero = 1;
        anyAlpha = 0;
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

                if (job->targetHwnd && IsWindow(job->targetHwnd) && IsWindowVisible(job->targetHwnd)) {
                    ShowWindowAsync(job->targetHwnd, SW_HIDE);
                }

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
        HANDLE hp = OpenProcess(PROCESS_TERMINATE, FALSE, job->targetPid);
        if (hp) {
            TerminateProcess(hp, 0);
            CloseHandle(hp);
        }
    }

    lt_ov_release_hwnd(job->targetHwnd);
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
    while (cur != NULL && steps < 128 && launched < 8) {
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
            int srcW = 0, srcH = 0;
            RECT cropRect = r;
            uint32_t *premul = lt_ov_capture_red_premul(cur, r, &cropRect, &srcW, &srcH);
            if (premul) {
                lt_overlay_job_t *job = (lt_overlay_job_t *)calloc(1, sizeof(lt_overlay_job_t));
                if (job) {
                    job->targetHwnd = cur;
                    job->targetPid = pid;
                    job->isChildProc = isChild;
                    job->origRect = cropRect;
                    job->srcW = srcW;
                    job->srcH = srcH;
                    job->srcPremul = premul;
                    ShowWindowAsync(cur, SW_HIDE);
                    HANDLE th = CreateThread(NULL, 0, lt_ov_anim_thread, job, 0, NULL);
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
                // DirectComposition/DXGI overlay couldn't be captured by PrintWindow: still suppress it
                // cleanly so it doesn't stay stuck upright on top of MC (and in-game fallback renderer shows).
                ShowWindowAsync(cur, SW_HIDE);
                SetWindowPos(cur, NULL, -32000, -32000, 0, 0,
                    SWP_NOZORDER | SWP_NOACTIVATE | SWP_HIDEWINDOW | SWP_ASYNCWINDOWPOS);
                PostMessageW(cur, WM_CLOSE, 0, 0);
                lt_ov_release_hwnd(cur);
                launched++;
            }
        }
        cur = next;
    }
    return launched;
}

#endif
