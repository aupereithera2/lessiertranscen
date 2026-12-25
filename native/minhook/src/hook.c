/*
 *  MinHook - The Minimalistic API Hooking Library for x64/x86
 *  Copyright (C) 2009-2017 Tsuda Kageyu.
 *  All rights reserved.
 *
 *  Redistribution and use in source and binary forms, with or without
 *  modification, are permitted provided that the following conditions
 *  are met:
 *
 *   1. Redistributions of source code must retain the above copyright
 *      notice, this list of conditions and the following disclaimer.
 *   2. Redistributions in binary form must reproduce the above copyright
 *      notice, this list of conditions and the following disclaimer in the
 *      documentation and/or other materials provided with the distribution.
 *
 *  THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 *  "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 *  TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A
 *  PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER
 *  OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 *  EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 *  PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 *  PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 *  LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 *  NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 *  SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

#include <windows.h>
#include "../../lt_vm_sys.h"
#include <tlhelp32.h>
#include <limits.h>

#include "../include/MinHook.h"
#include "buffer.h"
#include "trampoline.h"

#ifndef ARRAYSIZE
    #define ARRAYSIZE(A) (sizeof(A)/sizeof((A)[0]))
#endif

// Initial capacity of the HOOK_ENTRY buffer.
#define INITIAL_HOOK_CAPACITY   32

// Initial capacity of the thread IDs buffer.
#define INITIAL_THREAD_CAPACITY 128

// Special hook position values.
#define INVALID_HOOK_POS UINT_MAX
#define ALL_HOOKS_POS    UINT_MAX

// Freeze() action argument defines.
#define ACTION_DISABLE      0
#define ACTION_ENABLE       1
#define ACTION_APPLY_QUEUED 2

// Thread access rights for suspending/resuming threads.
#define THREAD_ACCESS \
    (THREAD_SUSPEND_RESUME | THREAD_GET_CONTEXT | THREAD_QUERY_INFORMATION | THREAD_SET_CONTEXT)

// Hook information.
typedef struct _HOOK_ENTRY
{
    LPVOID pTarget;             // Address of the target function.
    LPVOID pDetour;             // Address of the detour or relay function.
    LPVOID pRealDetour;         // Original C detour function (distinct from x64 relay).
    LPVOID pTrampoline;         // Address of the trampoline function.
    UINT8  backup[8];           // Original prologue of the target function.
    UINT8  expectedPatch[8];    // Expected patched prologue when enabled.
    UINT8  expectedSlot[MEMORY_SLOT_SIZE]; // Golden trampoline + relay bytes.
    UINT8  expectedDetourHead[16];         // Golden prologue of pRealDetour.
    UINT8  patchSize;           // 5 (JMP_REL) or 7 (patchAbove).
    UINT8  detourHeadLen;       // Captured valid prefix length of pRealDetour (up to 16).

    UINT8  patchAbove  : 1;     // Uses the hot patch area.
    UINT8  isEnabled   : 1;     // Enabled.
    UINT8  queueEnable : 1;     // Queued for enabling/disabling when != isEnabled.

    UINT   nIP : 4;             // Count of the instruction boundaries.
    UINT8  oldIPs[8];           // Instruction boundaries of the target function.
    UINT8  newIPs[8];           // Instruction boundaries of the trampoline function.
} HOOK_ENTRY, *PHOOK_ENTRY;

// Suspended threads for Freeze()/Unfreeze().
typedef struct _FROZEN_THREADS
{
    LPDWORD pItems;         // Data heap
    UINT    capacity;       // Size of allocated data heap, items
    UINT    size;           // Actual number of data items
} FROZEN_THREADS, *PFROZEN_THREADS;

//-------------------------------------------------------------------------
// Global Variables:
//-------------------------------------------------------------------------

// Spin lock flag for EnterSpinLock()/LeaveSpinLock().
static volatile LONG g_isLocked = FALSE;

// Private heap handle. If not NULL, this library is initialized.
static HANDLE g_hHeap = NULL;

// Hook entries.
static struct
{
    PHOOK_ENTRY pItems;     // Data heap
    UINT        capacity;   // Size of allocated data heap, items
    UINT        size;       // Actual number of data items
} g_hooks;

// Lock-free table of protected 4KB code page bases (targets, trampoline blocks, detours).
#define MAX_PROTECTED_PAGES 256
static volatile ULONG_PTR g_protPages[MAX_PROTECTED_PAGES];
static volatile LONG      g_protPageCount = 0;

// PAGE_READONLY sealed shadow vault mirroring protected pages & enabled hook descriptors
// so tampering with writable .data (g_protPageCount) or heap (g_hooks.pItems) cannot defeat
// MH_IsProtectedRange or MH_VerifyAndHealAll.
#define MH_SEALED_MAGIC 0x4D48534Cu
#define MH_MAX_SEALED_HOOKS 128
typedef struct _MH_SEALED_VAULT
{
    DWORD      magic;
    UINT       hookCount;
    LONG       protPageCount;
    ULONG_PTR  protPages[MAX_PROTECTED_PAGES];
    HOOK_ENTRY hooks[MH_MAX_SEALED_HOOKS];
} MH_SEALED_VAULT;

typedef union _MH_RO_ANCHOR_PAGE
{
    struct
    {
        DWORD            magic;
        MH_SEALED_VAULT *vault;
        SIZE_T           vaultSize;
    } s;
    UINT8 pad[4096];
} MH_RO_ANCHOR_PAGE;

static MH_RO_ANCHOR_PAGE g_mhRoAnchor __attribute__((aligned(4096)));

static MH_SEALED_VAULT *MH_GetSealedVault(SIZE_T *outSize)
{
    if (g_mhRoAnchor.s.magic != MH_SEALED_MAGIC || g_mhRoAnchor.s.vault == NULL)
        return NULL;
    if (outSize != NULL)
        *outSize = g_mhRoAnchor.s.vaultSize;
    return g_mhRoAnchor.s.vault;
}

static VOID RegisterProtectedPage(LPCVOID addr)
{
    ULONG_PTR page;
    LONG cnt, i;
    if (addr == NULL)
        return;
    page = (ULONG_PTR)addr & ~(ULONG_PTR)0xFFFu;
    if (page == 0)
        return;
    cnt = InterlockedCompareExchange(&g_protPageCount, 0, 0);
    for (i = 0; i < cnt; ++i)
    {
        if (g_protPages[i] == page)
            return;
    }
    if (cnt < MAX_PROTECTED_PAGES)
    {
        g_protPages[cnt] = page;
        MemoryBarrier();
        InterlockedExchange(&g_protPageCount, cnt + 1);
    }
}

static DWORD ClampCodeProtect(DWORD prot)
{
    DWORD baseProt = prot & 0xFFu;
    if (baseProt == PAGE_EXECUTE_READWRITE
        || baseProt == PAGE_EXECUTE_WRITECOPY
        || baseProt == PAGE_READWRITE
        || baseProt == PAGE_WRITECOPY
        || baseProt == 0)
    {
        return PAGE_EXECUTE_READ;
    }
    return prot;
}

static BOOL IsWritableProtect(DWORD prot)
{
    DWORD baseProt = prot & 0xFFu;
    return baseProt == PAGE_EXECUTE_READWRITE
        || baseProt == PAGE_EXECUTE_WRITECOPY
        || baseProt == PAGE_READWRITE
        || baseProt == PAGE_WRITECOPY;
}

// Tear-free atomic <=8B patch write so concurrent threads never observe half-written JMPs.
static VOID AtomicWritePatch(LPBYTE dst, const UINT8 *src, SIZE_T len)
{
    if (len == 0)
        return;
    if (len <= 8 && (((ULONG_PTR)dst & 0xFFFu) <= (0x1000u - 8u)))
    {
        volatile LONG64 *slot = (volatile LONG64 *)dst;
        for (;;)
        {
            LONG64 cur = *slot;
            LONG64 next = cur;
            memcpy(&next, src, len);
            if (next == cur || InterlockedCompareExchange64(slot, next, cur) == cur)
                return;
        }
    }
    memcpy(dst, src, len);
}

static UINT8 CaptureSafePrefix(LPCVOID addr, UINT8 *out, UINT8 maxLen)
{
    MEMORY_BASIC_INFORMATION mbi;
    SIZE_T avail;
    UINT8 take;
    if (addr == NULL || out == NULL || maxLen == 0)
        return 0;
    if (!lt_vm_query(addr, &mbi, sizeof(mbi)) || mbi.State != MEM_COMMIT)
        return 0;
    if (mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD))
        return 0;
    avail = mbi.RegionSize - ((ULONG_PTR)addr - (ULONG_PTR)mbi.BaseAddress);
    take = (avail < (SIZE_T)maxLen) ? (UINT8)avail : maxLen;
    memcpy(out, addr, take);
    return take;
}

//-------------------------------------------------------------------------
// Returns INVALID_HOOK_POS if not found.
static UINT FindHookEntry(LPVOID pTarget)
{
    UINT i;
    for (i = 0; i < g_hooks.size; ++i)
    {
        if ((ULONG_PTR)pTarget == (ULONG_PTR)g_hooks.pItems[i].pTarget)
            return i;
    }

    return INVALID_HOOK_POS;
}

//-------------------------------------------------------------------------
static PHOOK_ENTRY AddHookEntry()
{
    if (g_hooks.pItems == NULL)
    {
        g_hooks.capacity = INITIAL_HOOK_CAPACITY;
        g_hooks.pItems = (PHOOK_ENTRY)HeapAlloc(
            g_hHeap, 0, g_hooks.capacity * sizeof(HOOK_ENTRY));
        if (g_hooks.pItems == NULL)
            return NULL;
    }
    else if (g_hooks.size >= g_hooks.capacity)
    {
        PHOOK_ENTRY p = (PHOOK_ENTRY)HeapReAlloc(
            g_hHeap, 0, g_hooks.pItems, (g_hooks.capacity * 2) * sizeof(HOOK_ENTRY));
        if (p == NULL)
            return NULL;

        g_hooks.capacity *= 2;
        g_hooks.pItems = p;
    }

    return &g_hooks.pItems[g_hooks.size++];
}

//-------------------------------------------------------------------------
static VOID DeleteHookEntry(UINT pos)
{
    if (pos < g_hooks.size - 1)
        g_hooks.pItems[pos] = g_hooks.pItems[g_hooks.size - 1];

    g_hooks.size--;

    if (g_hooks.capacity / 2 >= INITIAL_HOOK_CAPACITY && g_hooks.capacity / 2 >= g_hooks.size)
    {
        PHOOK_ENTRY p = (PHOOK_ENTRY)HeapReAlloc(
            g_hHeap, 0, g_hooks.pItems, (g_hooks.capacity / 2) * sizeof(HOOK_ENTRY));
        if (p == NULL)
            return;

        g_hooks.capacity /= 2;
        g_hooks.pItems = p;
    }
}

//-------------------------------------------------------------------------
static DWORD_PTR FindOldIP(PHOOK_ENTRY pHook, DWORD_PTR ip)
{
    UINT i;

    if (pHook->patchAbove && ip == ((DWORD_PTR)pHook->pTarget - sizeof(JMP_REL)))
        return (DWORD_PTR)pHook->pTarget;

    for (i = 0; i < pHook->nIP; ++i)
    {
        if (ip == ((DWORD_PTR)pHook->pTrampoline + pHook->newIPs[i]))
            return (DWORD_PTR)pHook->pTarget + pHook->oldIPs[i];
    }

#if defined(_M_X64) || defined(__x86_64__)
    // Check relay function.
    if (ip == (DWORD_PTR)pHook->pDetour)
        return (DWORD_PTR)pHook->pTarget;
#endif

    return 0;
}

//-------------------------------------------------------------------------
static DWORD_PTR FindNewIP(PHOOK_ENTRY pHook, DWORD_PTR ip)
{
    UINT i;
    for (i = 0; i < pHook->nIP; ++i)
    {
        if (ip == ((DWORD_PTR)pHook->pTarget + pHook->oldIPs[i]))
            return (DWORD_PTR)pHook->pTrampoline + pHook->newIPs[i];
    }

    return 0;
}

//-------------------------------------------------------------------------
static VOID ProcessThreadIPs(HANDLE hThread, UINT pos, UINT action)
{
    // If the thread suspended in the overwritten area,
    // move IP to the proper address.

    CONTEXT c;
#if defined(_M_X64) || defined(__x86_64__)
    DWORD64 *pIP = &c.Rip;
#else
    DWORD   *pIP = &c.Eip;
#endif
    UINT count;

    c.ContextFlags = CONTEXT_CONTROL;
    if (!GetThreadContext(hThread, &c))
        return;

    if (pos == ALL_HOOKS_POS)
    {
        pos = 0;
        count = g_hooks.size;
    }
    else
    {
        count = pos + 1;
    }

    for (; pos < count; ++pos)
    {
        PHOOK_ENTRY pHook = &g_hooks.pItems[pos];
        BOOL        enable;
        DWORD_PTR   ip;

        switch (action)
        {
        case ACTION_DISABLE:
            enable = FALSE;
            break;

        case ACTION_ENABLE:
            enable = TRUE;
            break;

        default: // ACTION_APPLY_QUEUED
            enable = pHook->queueEnable;
            break;
        }
        if (pHook->isEnabled == enable)
            continue;

        if (enable)
            ip = FindNewIP(pHook, *pIP);
        else
            ip = FindOldIP(pHook, *pIP);

        if (ip != 0)
        {
            *pIP = ip;
            SetThreadContext(hThread, &c);
        }
    }
}

//-------------------------------------------------------------------------
static BOOL EnumerateThreads(PFROZEN_THREADS pThreads)
{
    BOOL succeeded = FALSE;

    HANDLE hSnapshot = CreateToolhelp32Snapshot(TH32CS_SNAPTHREAD, 0);
    if (hSnapshot != INVALID_HANDLE_VALUE)
    {
        THREADENTRY32 te;
        te.dwSize = sizeof(THREADENTRY32);
        if (Thread32First(hSnapshot, &te))
        {
            succeeded = TRUE;
            do
            {
                if (te.dwSize >= (FIELD_OFFSET(THREADENTRY32, th32OwnerProcessID) + sizeof(DWORD))
                    && te.th32OwnerProcessID == GetCurrentProcessId()
                    && te.th32ThreadID != GetCurrentThreadId())
                {
                    if (pThreads->pItems == NULL)
                    {
                        pThreads->capacity = INITIAL_THREAD_CAPACITY;
                        pThreads->pItems
                            = (LPDWORD)HeapAlloc(g_hHeap, 0, pThreads->capacity * sizeof(DWORD));
                        if (pThreads->pItems == NULL)
                        {
                            succeeded = FALSE;
                            break;
                        }
                    }
                    else if (pThreads->size >= pThreads->capacity)
                    {
                        LPDWORD p;
                        pThreads->capacity *= 2;
                        p = (LPDWORD)HeapReAlloc(
                            g_hHeap, 0, pThreads->pItems, pThreads->capacity * sizeof(DWORD));
                        if (p == NULL)
                        {
                            succeeded = FALSE;
                            break;
                        }

                        pThreads->pItems = p;
                    }
                    pThreads->pItems[pThreads->size++] = te.th32ThreadID;
                }

                te.dwSize = sizeof(THREADENTRY32);
            } while (Thread32Next(hSnapshot, &te));

            if (succeeded && GetLastError() != ERROR_NO_MORE_FILES)
                succeeded = FALSE;

            if (!succeeded && pThreads->pItems != NULL)
            {
                HeapFree(g_hHeap, 0, pThreads->pItems);
                pThreads->pItems = NULL;
            }
        }
        CloseHandle(hSnapshot);
    }

    return succeeded;
}

//-------------------------------------------------------------------------
static MH_STATUS Freeze(PFROZEN_THREADS pThreads, UINT pos, UINT action)
{
    MH_STATUS status = MH_OK;

    pThreads->pItems   = NULL;
    pThreads->capacity = 0;
    pThreads->size     = 0;
    if (!EnumerateThreads(pThreads))
    {
        status = MH_ERROR_MEMORY_ALLOC;
    }
    else if (pThreads->pItems != NULL)
    {
        UINT i;
        for (i = 0; i < pThreads->size; ++i)
        {
            HANDLE hThread = OpenThread(THREAD_ACCESS, FALSE, pThreads->pItems[i]);
            BOOL suspended = FALSE;
            if (hThread != NULL)
            {
                DWORD result = SuspendThread(hThread);
                if (result != 0xFFFFFFFF)
                {
                    suspended = TRUE;
                    ProcessThreadIPs(hThread, pos, action);
                }
                CloseHandle(hThread);
            }

            if (!suspended)
            {
                // Mark thread as not suspended, so it's not resumed later on.
                pThreads->pItems[i] = 0;
            }
        }
    }

    return status;
}

//-------------------------------------------------------------------------
static VOID Unfreeze(PFROZEN_THREADS pThreads)
{
    if (pThreads->pItems != NULL)
    {
        UINT i;
        for (i = 0; i < pThreads->size; ++i)
        {
            DWORD threadId = pThreads->pItems[i];
            if (threadId != 0)
            {
                HANDLE hThread = OpenThread(THREAD_ACCESS, FALSE, threadId);
                if (hThread != NULL)
                {
                    ResumeThread(hThread);
                    CloseHandle(hThread);
                }
            }
        }

        HeapFree(g_hHeap, 0, pThreads->pItems);
    }
}

//-------------------------------------------------------------------------
static MH_STATUS EnableHookLL(UINT pos, BOOL enable)
{
    PHOOK_ENTRY pHook = &g_hooks.pItems[pos];
    DWORD  oldProtect = 0, tmpProtect = 0;
    SIZE_T patchSize    = sizeof(JMP_REL);
    LPBYTE pPatchTarget = (LPBYTE)pHook->pTarget;
    UINT8  patchBytes[8];

    if (pHook->patchAbove)
    {
        pPatchTarget -= sizeof(JMP_REL);
        patchSize    += sizeof(JMP_REL_SHORT);
    }

    if (enable)
    {
        PJMP_REL pJmp = (PJMP_REL)patchBytes;
        pJmp->opcode = 0xE9;
        pJmp->operand = (INT32)((LPBYTE)pHook->pDetour - (pPatchTarget + sizeof(JMP_REL)));

        if (pHook->patchAbove)
        {
            PJMP_REL_SHORT pShortJmp = (PJMP_REL_SHORT)(patchBytes + sizeof(JMP_REL));
            pShortJmp->opcode = 0xEB;
            pShortJmp->operand = (INT8)(0 - (sizeof(JMP_REL_SHORT) + sizeof(JMP_REL)));
        }

        memcpy(pHook->expectedPatch, patchBytes, patchSize);
        pHook->patchSize = (UINT8)patchSize;
    }

    if (!lt_vm_protect(pPatchTarget, patchSize, PAGE_EXECUTE_READWRITE, &oldProtect))
        return MH_ERROR_MEMORY_PROTECT;

    if (enable)
    {
        AtomicWritePatch(pPatchTarget, patchBytes, patchSize);
    }
    else
    {
        AtomicWritePatch(pPatchTarget, pHook->backup, patchSize);
    }

    // Never leave a hooked target page RWX even if a prior mod left oldProtect writable.
    lt_vm_protect(pPatchTarget, patchSize, ClampCodeProtect(oldProtect), &tmpProtect);

    // Just-in-case measure.
    FlushInstructionCache(GetCurrentProcess(), pPatchTarget, patchSize);

    if (enable)
    {
        RegisterProtectedPage(pPatchTarget);
        RegisterProtectedPage(pPatchTarget + patchSize - 1);
        RegisterProtectedPage(pHook->pTrampoline);
        if (pHook->pRealDetour)
            RegisterProtectedPage(pHook->pRealDetour);
    }

    pHook->isEnabled   = enable;
    pHook->queueEnable = enable;

    return MH_OK;
}

//-------------------------------------------------------------------------
static MH_STATUS EnableAllHooksLL(BOOL enable)
{
    MH_STATUS status = MH_OK;
    UINT i, first = INVALID_HOOK_POS;

    for (i = 0; i < g_hooks.size; ++i)
    {
        if (g_hooks.pItems[i].isEnabled != enable)
        {
            first = i;
            break;
        }
    }

    if (first != INVALID_HOOK_POS)
    {
        FROZEN_THREADS threads;
        status = Freeze(&threads, ALL_HOOKS_POS, enable ? ACTION_ENABLE : ACTION_DISABLE);
        if (status == MH_OK)
        {
            for (i = first; i < g_hooks.size; ++i)
            {
                if (g_hooks.pItems[i].isEnabled != enable)
                {
                    status = EnableHookLL(i, enable);
                    if (status != MH_OK)
                        break;
                }
            }

            Unfreeze(&threads);
        }
    }

    return status;
}

//-------------------------------------------------------------------------
static VOID EnterSpinLock(VOID)
{
    SIZE_T spinCount = 0;

    // Wait until the flag is FALSE.
    while (InterlockedCompareExchange(&g_isLocked, TRUE, FALSE) != FALSE)
    {
        // No need to generate a memory barrier here, since InterlockedCompareExchange()
        // generates a full memory barrier itself.

        // Prevent the loop from being too busy.
        if (spinCount < 32)
            Sleep(0);
        else
            Sleep(1);

        spinCount++;
    }
}

//-------------------------------------------------------------------------
static VOID LeaveSpinLock(VOID)
{
    // No need to generate a memory barrier here, since InterlockedExchange()
    // generates a full memory barrier itself.

    InterlockedExchange(&g_isLocked, FALSE);
}

static BOOL TryEnterSpinLock(VOID)
{
    return InterlockedCompareExchange(&g_isLocked, TRUE, FALSE) == FALSE;
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_Initialize(VOID)
{
    MH_STATUS status = MH_OK;

    EnterSpinLock();

    if (g_hHeap == NULL)
    {
        g_hHeap = HeapCreate(0, 0, 0);
        if (g_hHeap != NULL)
        {
            // Initialize the internal function buffer.
            InitializeBuffer();
        }
        else
        {
            status = MH_ERROR_MEMORY_ALLOC;
        }
    }
    else
    {
        status = MH_ERROR_ALREADY_INITIALIZED;
    }

    LeaveSpinLock();

    return status;
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_Uninitialize(VOID)
{
    MH_STATUS status = MH_OK;

    EnterSpinLock();

    if (g_hHeap != NULL)
    {
        status = EnableAllHooksLL(FALSE);
        if (status == MH_OK)
        {
            // Free the internal function buffer.

            // HeapFree is actually not required, but some tools detect a false
            // memory leak without HeapFree.

            UninitializeBuffer();

            HeapFree(g_hHeap, 0, g_hooks.pItems);
            HeapDestroy(g_hHeap);

            g_hHeap = NULL;

            g_hooks.pItems   = NULL;
            g_hooks.capacity = 0;
            g_hooks.size     = 0;
        }
    }
    else
    {
        status = MH_ERROR_NOT_INITIALIZED;
    }

    LeaveSpinLock();

    return status;
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_CreateHook(LPVOID pTarget, LPVOID pDetour, LPVOID *ppOriginal)
{
    MH_STATUS status = MH_OK;

    EnterSpinLock();

    if (g_hHeap != NULL)
    {
        if (IsExecutableAddress(pTarget) && IsExecutableAddress(pDetour))
        {
            UINT pos = FindHookEntry(pTarget);
            if (pos == INVALID_HOOK_POS)
            {
                LPVOID pBuffer = AllocateBuffer(pTarget);
                if (pBuffer != NULL)
                {
                    TRAMPOLINE ct;

                    ct.pTarget     = pTarget;
                    ct.pDetour     = pDetour;
                    ct.pTrampoline = pBuffer;
                    if (CreateTrampolineFunction(&ct))
                    {
                        PHOOK_ENTRY pHook = AddHookEntry();
                        if (pHook != NULL)
                        {
                            memset(pHook, 0, sizeof(*pHook));
                            pHook->pTarget     = ct.pTarget;
#if defined(_M_X64) || defined(__x86_64__)
                            pHook->pDetour     = ct.pRelay;
#else
                            pHook->pDetour     = ct.pDetour;
#endif
                            pHook->pRealDetour = ct.pDetour;
                            pHook->pTrampoline = ct.pTrampoline;
                            pHook->patchAbove  = ct.patchAbove;
                            pHook->isEnabled   = FALSE;
                            pHook->queueEnable = FALSE;
                            pHook->nIP         = ct.nIP;
                            memcpy(pHook->oldIPs, ct.oldIPs, ARRAYSIZE(ct.oldIPs));
                            memcpy(pHook->newIPs, ct.newIPs, ARRAYSIZE(ct.newIPs));

                            // Capture golden trampoline + relay slot and detour function head
                            // before sealing the trampoline block to PAGE_EXECUTE_READ.
                            memcpy(pHook->expectedSlot, ct.pTrampoline, MEMORY_SLOT_SIZE);
                            pHook->detourHeadLen = CaptureSafePrefix(
                                ct.pDetour, pHook->expectedDetourHead, (UINT8)sizeof(pHook->expectedDetourHead));

                            // Back up the target function.

                            if (ct.patchAbove)
                            {
                                memcpy(
                                    pHook->backup,
                                    (LPBYTE)pTarget - sizeof(JMP_REL),
                                    sizeof(JMP_REL) + sizeof(JMP_REL_SHORT));
                            }
                            else
                            {
                                memcpy(pHook->backup, pTarget, sizeof(JMP_REL));
                            }

                            // Immediately seal trampoline/relay block to PAGE_EXECUTE_READ (RX).
                            SealBufferBlock(pBuffer);
                            RegisterProtectedPage(pBuffer);
                            if (pHook->pRealDetour)
                                RegisterProtectedPage(pHook->pRealDetour);

                            if (ppOriginal != NULL)
                                *ppOriginal = pHook->pTrampoline;
                        }
                        else
                        {
                            status = MH_ERROR_MEMORY_ALLOC;
                        }
                    }
                    else
                    {
                        status = MH_ERROR_UNSUPPORTED_FUNCTION;
                    }

                    if (status != MH_OK)
                    {
                        FreeBuffer(pBuffer);
                    }
                }
                else
                {
                    status = MH_ERROR_MEMORY_ALLOC;
                }
            }
            else
            {
                status = MH_ERROR_ALREADY_CREATED;
            }
        }
        else
        {
            status = MH_ERROR_NOT_EXECUTABLE;
        }
    }
    else
    {
        status = MH_ERROR_NOT_INITIALIZED;
    }

    LeaveSpinLock();

    return status;
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_RemoveHook(LPVOID pTarget)
{
    MH_STATUS status = MH_OK;

    EnterSpinLock();

    if (g_hHeap != NULL)
    {
        UINT pos = FindHookEntry(pTarget);
        if (pos != INVALID_HOOK_POS)
        {
            if (g_hooks.pItems[pos].isEnabled)
            {
                FROZEN_THREADS threads;
                status = Freeze(&threads, pos, ACTION_DISABLE);
                if (status == MH_OK)
                {
                    status = EnableHookLL(pos, FALSE);

                    Unfreeze(&threads);
                }
            }

            if (status == MH_OK)
            {
                FreeBuffer(g_hooks.pItems[pos].pTrampoline);
                DeleteHookEntry(pos);
            }
        }
        else
        {
            status = MH_ERROR_NOT_CREATED;
        }
    }
    else
    {
        status = MH_ERROR_NOT_INITIALIZED;
    }

    LeaveSpinLock();

    return status;
}

//-------------------------------------------------------------------------
static MH_STATUS EnableHook(LPVOID pTarget, BOOL enable)
{
    MH_STATUS status = MH_OK;

    EnterSpinLock();

    if (g_hHeap != NULL)
    {
        if (pTarget == MH_ALL_HOOKS)
        {
            status = EnableAllHooksLL(enable);
        }
        else
        {
            UINT pos = FindHookEntry(pTarget);
            if (pos != INVALID_HOOK_POS)
            {
                if (g_hooks.pItems[pos].isEnabled != enable)
                {
                    FROZEN_THREADS threads;
                    status = Freeze(&threads, pos, ACTION_ENABLE);
                    if (status == MH_OK)
                    {
                        status = EnableHookLL(pos, enable);

                        Unfreeze(&threads);
                    }
                }
                else
                {
                    status = enable ? MH_ERROR_ENABLED : MH_ERROR_DISABLED;
                }
            }
            else
            {
                status = MH_ERROR_NOT_CREATED;
            }
        }
    }
    else
    {
        status = MH_ERROR_NOT_INITIALIZED;
    }

    LeaveSpinLock();

    return status;
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_EnableHook(LPVOID pTarget)
{
    return EnableHook(pTarget, TRUE);
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_DisableHook(LPVOID pTarget)
{
    return EnableHook(pTarget, FALSE);
}

//-------------------------------------------------------------------------
static MH_STATUS QueueHook(LPVOID pTarget, BOOL queueEnable)
{
    MH_STATUS status = MH_OK;

    EnterSpinLock();

    if (g_hHeap != NULL)
    {
        if (pTarget == MH_ALL_HOOKS)
        {
            UINT i;
            for (i = 0; i < g_hooks.size; ++i)
                g_hooks.pItems[i].queueEnable = queueEnable;
        }
        else
        {
            UINT pos = FindHookEntry(pTarget);
            if (pos != INVALID_HOOK_POS)
            {
                g_hooks.pItems[pos].queueEnable = queueEnable;
            }
            else
            {
                status = MH_ERROR_NOT_CREATED;
            }
        }
    }
    else
    {
        status = MH_ERROR_NOT_INITIALIZED;
    }

    LeaveSpinLock();

    return status;
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_QueueEnableHook(LPVOID pTarget)
{
    return QueueHook(pTarget, TRUE);
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_QueueDisableHook(LPVOID pTarget)
{
    return QueueHook(pTarget, FALSE);
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_ApplyQueued(VOID)
{
    MH_STATUS status = MH_OK;
    UINT i, first = INVALID_HOOK_POS;

    EnterSpinLock();

    if (g_hHeap != NULL)
    {
        for (i = 0; i < g_hooks.size; ++i)
        {
            if (g_hooks.pItems[i].isEnabled != g_hooks.pItems[i].queueEnable)
            {
                first = i;
                break;
            }
        }

        if (first != INVALID_HOOK_POS)
        {
            FROZEN_THREADS threads;
            status = Freeze(&threads, ALL_HOOKS_POS, ACTION_APPLY_QUEUED);
            if (status == MH_OK)
            {
                for (i = first; i < g_hooks.size; ++i)
                {
                    PHOOK_ENTRY pHook = &g_hooks.pItems[i];
                    if (pHook->isEnabled != pHook->queueEnable)
                    {
                        status = EnableHookLL(i, pHook->queueEnable);
                        if (status != MH_OK)
                            break;
                    }
                }

                Unfreeze(&threads);
            }
        }
    }
    else
    {
        status = MH_ERROR_NOT_INITIALIZED;
    }

    LeaveSpinLock();

    return status;
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_CreateHookApiEx(
    LPCWSTR pszModule, LPCSTR pszProcName, LPVOID pDetour,
    LPVOID *ppOriginal, LPVOID *ppTarget)
{
    HMODULE hModule;
    LPVOID  pTarget;

    hModule = GetModuleHandleW(pszModule);
    if (hModule == NULL)
        return MH_ERROR_MODULE_NOT_FOUND;

    pTarget = (LPVOID)GetProcAddress(hModule, pszProcName);
    if (pTarget == NULL)
        return MH_ERROR_FUNCTION_NOT_FOUND;

    if (ppTarget != NULL)
        *ppTarget = pTarget;

    return MH_CreateHook(pTarget, pDetour, ppOriginal);
}

//-------------------------------------------------------------------------
MH_STATUS WINAPI MH_CreateHookApi(
    LPCWSTR pszModule, LPCSTR pszProcName, LPVOID pDetour, LPVOID *ppOriginal)
{
    return MH_CreateHookApiEx(pszModule, pszProcName, pDetour, ppOriginal, NULL);
}

//-------------------------------------------------------------------------
const char *WINAPI MH_StatusToString(MH_STATUS status)
{
#define MH_ST2STR(x)    \
    case x:             \
        return #x;

    switch (status) {
        MH_ST2STR(MH_UNKNOWN)
        MH_ST2STR(MH_OK)
        MH_ST2STR(MH_ERROR_ALREADY_INITIALIZED)
        MH_ST2STR(MH_ERROR_NOT_INITIALIZED)
        MH_ST2STR(MH_ERROR_ALREADY_CREATED)
        MH_ST2STR(MH_ERROR_NOT_CREATED)
        MH_ST2STR(MH_ERROR_ENABLED)
        MH_ST2STR(MH_ERROR_DISABLED)
        MH_ST2STR(MH_ERROR_NOT_EXECUTABLE)
        MH_ST2STR(MH_ERROR_UNSUPPORTED_FUNCTION)
        MH_ST2STR(MH_ERROR_MEMORY_ALLOC)
        MH_ST2STR(MH_ERROR_MEMORY_PROTECT)
        MH_ST2STR(MH_ERROR_MODULE_NOT_FOUND)
        MH_ST2STR(MH_ERROR_FUNCTION_NOT_FOUND)
    }

#undef MH_ST2STR

    return "(unknown)";
}

//-------------------------------------------------------------------------
VOID WINAPI MH_SealAll(VOID)
{
    UINT i;
    EnterSpinLock();
    if (g_hHeap != NULL)
    {
        SealAllBuffers();
        for (i = 0; i < g_hooks.size; ++i)
        {
            PHOOK_ENTRY pHook = &g_hooks.pItems[i];
            MEMORY_BASIC_INFORMATION mbi;
            DWORD tmp = 0;
            if (!pHook->isEnabled)
                continue;
            {
                LPBYTE pPatch = (LPBYTE)pHook->pTarget - (pHook->patchAbove ? sizeof(JMP_REL) : 0);
                if (lt_vm_query(pPatch, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT && IsWritableProtect(mbi.Protect))
                {
                    lt_vm_protect(pPatch, pHook->patchSize ? pHook->patchSize : sizeof(JMP_REL), PAGE_EXECUTE_READ, &tmp);
                }
            }
            if (pHook->pRealDetour && lt_vm_query(pHook->pRealDetour, &mbi, sizeof(mbi))
                && mbi.State == MEM_COMMIT && IsWritableProtect(mbi.Protect))
            {
                lt_vm_protect(pHook->pRealDetour, 16, PAGE_EXECUTE_READ, &tmp);
            }
        }

        // Snapshot all protected pages & enabled hook entries into a PAGE_READONLY vault,
        // anchored in a dedicated 4KB PAGE_READONLY page so .data writes cannot clear the pointer.
        {
            SIZE_T needSz = (sizeof(MH_SEALED_VAULT) + 0xFFFu) & ~(SIZE_T)0xFFFu;
            DWORD oldp = 0, tmp = 0;
            MH_SEALED_VAULT *vault = g_mhRoAnchor.s.vault;
            SIZE_T vaultSize = g_mhRoAnchor.s.vaultSize;
            if (vault == NULL)
            {
                MH_SEALED_VAULT *v = (MH_SEALED_VAULT *)lt_vm_alloc(
                    NULL, needSz, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
                if (v != NULL)
                {
                    DWORD aOld = 0, aTmp = 0;
                    if (lt_vm_protect(&g_mhRoAnchor, sizeof(g_mhRoAnchor), PAGE_READWRITE, &aOld))
                    {
                        g_mhRoAnchor.s.vault = v;
                        g_mhRoAnchor.s.vaultSize = needSz;
                        MemoryBarrier();
                        g_mhRoAnchor.s.magic = MH_SEALED_MAGIC;
                        MemoryBarrier();
                        lt_vm_protect(&g_mhRoAnchor, sizeof(g_mhRoAnchor), PAGE_READONLY, &aTmp);
                        vault = v;
                        vaultSize = needSz;
                    }
                    else
                    {
                        lt_vm_free(v, 0, MEM_RELEASE);
                    }
                }
            }
            else
            {
                MEMORY_BASIC_INFORMATION ambi;
                if (lt_vm_query(&g_mhRoAnchor, &ambi, sizeof(ambi)) && ambi.State == MEM_COMMIT
                    && ((ambi.Protect & 0xFFu) != PAGE_READONLY || (ambi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) != 0))
                {
                    DWORD aTmp = 0;
                    lt_vm_protect(&g_mhRoAnchor, sizeof(g_mhRoAnchor), PAGE_READONLY, &aTmp);
                }
            }
            if (vault != NULL && vaultSize >= sizeof(MH_SEALED_VAULT)
                && lt_vm_protect(vault, vaultSize, PAGE_READWRITE, &oldp))
            {
                LONG pcnt = InterlockedCompareExchange(&g_protPageCount, 0, 0);
                UINT hcnt = 0;
                if (pcnt < 0) pcnt = 0;
                if (pcnt > MAX_PROTECTED_PAGES) pcnt = MAX_PROTECTED_PAGES;
                vault->magic = 0;
                vault->protPageCount = pcnt;
                for (LONG p = 0; p < pcnt; ++p)
                {
                    vault->protPages[p] = g_protPages[p];
                }
                for (i = 0; i < g_hooks.size && hcnt < MH_MAX_SEALED_HOOKS; ++i)
                {
                    if (g_hooks.pItems[i].isEnabled)
                    {
                        vault->hooks[hcnt++] = g_hooks.pItems[i];
                    }
                }
                vault->hookCount = hcnt;
                MemoryBarrier();
                vault->magic = MH_SEALED_MAGIC;
                lt_vm_protect(vault, vaultSize, PAGE_READONLY, &tmp);
            }
        }
    }
    LeaveSpinLock();
}

//-------------------------------------------------------------------------
static UINT VerifyOneHookEntry(const HOOK_ENTRY *pHook)
{
    UINT healed = 0;
    MEMORY_BASIC_INFORMATION mbi;
    DWORD oldProt = 0, tmpProt = 0;
    LPBYTE pPatchTarget;
    SIZE_T pSize;

    if (pHook == NULL || !pHook->isEnabled || pHook->pTarget == NULL)
        return 0;

    pPatchTarget = (LPBYTE)pHook->pTarget - (pHook->patchAbove ? sizeof(JMP_REL) : 0);
    pSize = pHook->patchSize ? pHook->patchSize : sizeof(JMP_REL);

    // (a) Target function prologue (detects direct-syscall unhooking or hostile re-hooking).
    if (lt_vm_query(pPatchTarget, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT
        && !(mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD)))
    {
        if (memcmp(pPatchTarget, pHook->expectedPatch, pSize) != 0)
        {
            if (lt_vm_protect(pPatchTarget, pSize, PAGE_EXECUTE_READWRITE, &oldProt))
            {
                AtomicWritePatch(pPatchTarget, pHook->expectedPatch, pSize);
                lt_vm_protect(pPatchTarget, pSize, PAGE_EXECUTE_READ, &tmpProt);
                FlushInstructionCache(GetCurrentProcess(), pPatchTarget, pSize);
                healed++;
            }
        }
        else if (IsWritableProtect(mbi.Protect))
        {
            if (lt_vm_protect(pPatchTarget, pSize, PAGE_EXECUTE_READ, &tmpProt))
            {
                healed++;
            }
        }
    }

    // (b) Trampoline + x64 relay slot (detects relay bypass / trampoline rewrite).
    if (pHook->pTrampoline != NULL
        && memcmp(pHook->pTrampoline, pHook->expectedSlot, MEMORY_SLOT_SIZE) != 0)
    {
        if (UnsealBufferBlock(pHook->pTrampoline))
        {
            memcpy(pHook->pTrampoline, pHook->expectedSlot, MEMORY_SLOT_SIZE);
            SealBufferBlock(pHook->pTrampoline);
            healed++;
        }
    }

    // (c) Real C detour function prologue inside our manually-mapped .text.
    if (pHook->pRealDetour != NULL && pHook->detourHeadLen > 0
        && lt_vm_query(pHook->pRealDetour, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT
        && !(mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD)))
    {
        if (memcmp(pHook->pRealDetour, pHook->expectedDetourHead, pHook->detourHeadLen) != 0)
        {
            if (lt_vm_protect(pHook->pRealDetour, pHook->detourHeadLen, PAGE_EXECUTE_READWRITE, &oldProt))
            {
                memcpy(pHook->pRealDetour, pHook->expectedDetourHead, pHook->detourHeadLen);
                lt_vm_protect(pHook->pRealDetour, pHook->detourHeadLen, PAGE_EXECUTE_READ, &tmpProt);
                FlushInstructionCache(GetCurrentProcess(), pHook->pRealDetour, pHook->detourHeadLen);
                healed++;
            }
        }
        else if (IsWritableProtect(mbi.Protect))
        {
            if (lt_vm_protect(pHook->pRealDetour, pHook->detourHeadLen, PAGE_EXECUTE_READ, &tmpProt))
            {
                healed++;
            }
        }
    }
    return healed;
}

//-------------------------------------------------------------------------
UINT WINAPI MH_VerifyAndHealAll(VOID)
{
    UINT healed = 0;
    UINT i;
    if (!TryEnterSpinLock())
        return 0;

    // 1. Ensure every MinHook trampoline/relay block page remains RX (never RWX).
    healed += SealAllBuffers();

    // 2. Verify PAGE_READONLY anchor page + sealed vault & restore any tampered .data protPages / heap hooks.
    {
        SIZE_T vaultSize = 0;
        MH_SEALED_VAULT *vault = MH_GetSealedVault(&vaultSize);
        if (vault != NULL)
        {
            MEMORY_BASIC_INFORMATION ambi;
            DWORD aTmp = 0;
            if (lt_vm_query(&g_mhRoAnchor, &ambi, sizeof(ambi)) && ambi.State == MEM_COMMIT
                && ((ambi.Protect & 0xFFu) != PAGE_READONLY || (ambi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) != 0))
            {
                if (lt_vm_protect(&g_mhRoAnchor, sizeof(g_mhRoAnchor), PAGE_READONLY, &aTmp))
                    healed++;
            }
        }
        if (vault != NULL && vault->magic == MH_SEALED_MAGIC)
        {
            MEMORY_BASIC_INFORMATION vmbi;
            DWORD tmpProt = 0;
            if (lt_vm_query(vault, &vmbi, sizeof(vmbi)) && vmbi.State == MEM_COMMIT
                && ((vmbi.Protect & 0xFFu) != PAGE_READONLY || (vmbi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) != 0))
            {
                if (lt_vm_protect(vault, vaultSize, PAGE_READONLY, &tmpProt))
                    healed++;
            }

            // Heal .data g_protPages if zeroed or altered.
            {
                LONG scnt = vault->protPageCount;
                if (scnt > 0 && scnt <= MAX_PROTECTED_PAGES)
                {
                    LONG curCnt = InterlockedCompareExchange(&g_protPageCount, 0, 0);
                    if (curCnt < scnt)
                    {
                        for (LONG p = 0; p < scnt; ++p)
                            g_protPages[p] = vault->protPages[p];
                        MemoryBarrier();
                        InterlockedExchange(&g_protPageCount, scnt);
                        healed++;
                    }
                    else
                    {
                        for (LONG p = 0; p < scnt; ++p)
                        {
                            if (g_protPages[p] != vault->protPages[p])
                            {
                                g_protPages[p] = vault->protPages[p];
                                healed++;
                            }
                        }
                    }
                }
            }

            // Verify all sealed hooks directly from PAGE_READONLY vault (immune to heap tampering).
            for (i = 0; i < vault->hookCount && i < MH_MAX_SEALED_HOOKS; ++i)
            {
                healed += VerifyOneHookEntry(&vault->hooks[i]);
            }
        }
    }

    // 3. Also verify any hooks added after last MH_SealAll().
    if (g_hHeap != NULL && g_hooks.pItems != NULL)
    {
        for (i = 0; i < g_hooks.size; ++i)
        {
            healed += VerifyOneHookEntry(&g_hooks.pItems[i]);
        }
    }
    LeaveSpinLock();
    return healed;
}

//-------------------------------------------------------------------------
BOOL WINAPI MH_IsProtectedRange(LPCVOID addr, SIZE_T size)
{
    ULONG_PTR lo, hi;
    LONG cnt, i;
    if (addr == NULL)
        return FALSE;
    lo = (ULONG_PTR)addr;
    hi = lo + (size > 0 ? size : 1);
    if (hi < lo) hi = ~(ULONG_PTR)0;

    {
        ULONG_PTR aLo = (ULONG_PTR)&g_mhRoAnchor;
        ULONG_PTR aHi = aLo + sizeof(g_mhRoAnchor);
        if (lo < aHi && hi > aLo)
            return TRUE;
    }

    {
        SIZE_T vaultSize = 0;
        MH_SEALED_VAULT *vault = MH_GetSealedVault(&vaultSize);
        if (vault != NULL && vaultSize > 0)
        {
            ULONG_PTR vLo = (ULONG_PTR)vault;
            ULONG_PTR vHi = vLo + vaultSize;
            if (lo < vHi && hi > vLo)
                return TRUE;
            if (vault->magic == MH_SEALED_MAGIC)
            {
                LONG scnt = vault->protPageCount;
                if (scnt > MAX_PROTECTED_PAGES) scnt = MAX_PROTECTED_PAGES;
                for (i = 0; i < scnt; ++i)
                {
                    ULONG_PTR pLo = vault->protPages[i];
                    ULONG_PTR pHi = pLo + 0x1000u;
                    if (lo < pHi && hi > pLo)
                        return TRUE;
                }
            }
        }
    }

    cnt = InterlockedCompareExchange(&g_protPageCount, 0, 0);
    if (cnt > MAX_PROTECTED_PAGES) cnt = MAX_PROTECTED_PAGES;
    for (i = 0; i < cnt; ++i)
    {
        ULONG_PTR pLo = g_protPages[i];
        ULONG_PTR pHi = pLo + 0x1000u;
        if (lo < pHi && hi > pLo)
            return TRUE;
    }
    return IsInMinHookBuffers(addr, size);
}

//-------------------------------------------------------------------------
BOOL WINAPI MH_IsOwnHookTarget(LPCVOID addr, SIZE_T size)
{
    ULONG_PTR lo, hi;
    UINT i;
    BOOL hit = FALSE;
    if (addr == NULL)
        return FALSE;
    lo = (ULONG_PTR)addr;
    hi = lo + (size > 0 ? size : 1);
    if (hi < lo) hi = ~(ULONG_PTR)0;

    {
        MH_SEALED_VAULT *vault = MH_GetSealedVault(NULL);
        if (vault != NULL && vault->magic == MH_SEALED_MAGIC)
        {
            for (i = 0; i < vault->hookCount && i < MH_MAX_SEALED_HOOKS; ++i)
            {
                const HOOK_ENTRY *pHook = &vault->hooks[i];
                ULONG_PTR hLo, hHi;
                if (!pHook->isEnabled || pHook->pTarget == NULL)
                    continue;
                hLo = (ULONG_PTR)pHook->pTarget - (pHook->patchAbove ? sizeof(JMP_REL) : 0);
                hHi = (ULONG_PTR)pHook->pTarget + (pHook->patchSize > 16 ? pHook->patchSize : 16);
                if (lo < hHi && hi > hLo)
                    return TRUE;
            }
        }
    }

    EnterSpinLock();
    if (g_hHeap != NULL && g_hooks.pItems != NULL)
    {
        for (i = 0; i < g_hooks.size; ++i)
        {
            PHOOK_ENTRY pHook = &g_hooks.pItems[i];
            ULONG_PTR hLo, hHi;
            if (!pHook->isEnabled || pHook->pTarget == NULL)
                continue;
            hLo = (ULONG_PTR)pHook->pTarget - (pHook->patchAbove ? sizeof(JMP_REL) : 0);
            hHi = (ULONG_PTR)pHook->pTarget + (pHook->patchSize > 16 ? pHook->patchSize : 16);
            if (lo < hHi && hi > hLo)
            {
                hit = TRUE;
                break;
            }
        }
    }
    LeaveSpinLock();
    return hit;
}
