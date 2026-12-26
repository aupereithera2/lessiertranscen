#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <tlhelp32.h>
#include <bcrypt.h>
#include <wincrypt.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include "lt_vm_sys.h"
#include "lt_native_trace.h"
#include "lt_caocao_guard.h"
#include "jvmti_killer.h"
#include "win32_overlay_exec.h"
#include "lt_dbg_guard_blob.h"

typedef struct {
    uint64_t entity_id;
    uint64_t world_id;
    uint8_t *cipher;
    size_t cipher_len;
    int client;
    ULONGLONG next_allowed;
    int activated;
    int anchored;
    int dismissed;
} lt_cell_t;

#define LT_JVM_ACC_IS_HIDDEN_CLASS ((LONG)0x04000000L)

typedef struct {
    volatile LONG *flag_word;
    int unlocked;
} lt_hidden_slot_t;

typedef struct {
    const uint8_t *bytes;
    int32_t        len;
    int32_t        suppress_cflh;
    uint64_t       klass_ptr;
} lt_redef_req_t;

typedef struct {
    const char    *name;
    const uint8_t *bytes;
    int32_t        len;
    int32_t        _pad;
} lt_boot_def_t;

static jvmtiEnv *transcenTI = NULL;
static lt_ref g_cflh_mirror_ref = NULL;
static void *g_cflh_mid = NULL;

static volatile LONG transcenEarlyOwnOnly = 1;
static DWORD g_tls_patching = TLS_OUT_OF_INDEXES;
static DWORD g_tls_unsealing = TLS_OUT_OF_INDEXES;
static DWORD g_tls_last_err = TLS_OUT_OF_INDEXES;
static CRITICAL_SECTION transcenCS;
static CRITICAL_SECTION transcenHiddenCS;
static volatile LONG transcenCSReady = 0;
static volatile ptrdiff_t g_klass_flags_off = -1;

static uint8_t transcenKey[32];
static int transcenReady = 0;
static BCRYPT_ALG_HANDLE transcenProvider = NULL;
static BCRYPT_KEY_HANDLE transcenCipherKey = NULL;
static uint8_t *transcenKeyObject = NULL;

static lt_cell_t *transcenCells = NULL;
static size_t transcenCellCount = 0;
static size_t transcenCellCap = 0;
static HMODULE g_self_module = NULL;

#define LT_VAULT_RO_MAGIC 0x4C545641554C5431ULL
#define LT_VAULT_RO_MAX_CELLS 64

typedef struct {
    uint64_t entity_id;
    uint64_t world_id;
    int      activated;
    int      anchored;
    int      dismissed;
    int      client;
} lt_vault_ro_cell_t;

typedef struct {
    uint64_t           magic;
    int                key_ready;
    uint8_t            key_protected[32];
    size_t             cell_count;
    lt_vault_ro_cell_t cells[LT_VAULT_RO_MAX_CELLS];
} lt_vault_ro_t;

static lt_vault_ro_t *volatile g_transcen_vault_ro = NULL;
static volatile LONG g_transcen_vault_busy = 0;

static lt_vault_ro_t *lt_vault_ro_begin_write_locked(int *out_first) {
    lt_vault_ro_t *v = g_transcen_vault_ro;
    DWORD oldp = 0;
    *out_first = 0;
    InterlockedExchange(&g_transcen_vault_busy, 1);
    if (!v) {
        v = (lt_vault_ro_t *)lt_vm_alloc(NULL, 4096, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
        if (!v) {
            InterlockedExchange(&g_transcen_vault_busy, 0);
            return NULL;
        }
        memset(v, 0, 4096);
        *out_first = 1;
        return v;
    }
    if (!lt_vm_protect(v, 4096, PAGE_READWRITE, &oldp)) {
        InterlockedExchange(&g_transcen_vault_busy, 0);
        return NULL;
    }
    return v;
}

static void lt_vault_ro_end_write_locked(lt_vault_ro_t *v, int first) {
    DWORD tmp = 0;
    if (!v) return;
    v->magic = LT_VAULT_RO_MAGIC;
    MemoryBarrier();
    lt_vm_protect(v, 4096, PAGE_READONLY, &tmp);
    g_transcen_vault_ro = v;
    InterlockedExchange(&g_transcen_vault_busy, 0);
    if (first) {
        lt_veh_register_ro_range((uintptr_t)v, 4096u, &g_transcen_vault_busy);
    }
}

static void lt_vault_ro_sync_key_locked(void) {
    int first = 0;
    lt_vault_ro_t *v = lt_vault_ro_begin_write_locked(&first);
    if (!v) return;
    memcpy(v->key_protected, transcenKey, 32);
    v->key_ready = transcenReady;
    lt_vault_ro_end_write_locked(v, first);
}

static void lt_vault_ro_sync_cells_locked(void) {
    int first = 0;
    size_t i, n;
    lt_vault_ro_t *v = lt_vault_ro_begin_write_locked(&first);
    if (!v) return;
    n = transcenCellCount;
    if (n > LT_VAULT_RO_MAX_CELLS) n = LT_VAULT_RO_MAX_CELLS;
    v->cell_count = n;
    for (i = 0; i < n; ++i) {
        v->cells[i].entity_id = transcenCells[i].entity_id;
        v->cells[i].world_id  = transcenCells[i].world_id;
        v->cells[i].activated = transcenCells[i].activated;
        v->cells[i].anchored  = transcenCells[i].anchored;
        v->cells[i].dismissed = transcenCells[i].dismissed;
        v->cells[i].client    = transcenCells[i].client;
    }
    lt_vault_ro_end_write_locked(v, first);
}

static const lt_vault_ro_cell_t *lt_vault_ro_find_locked(uint64_t entity_id) {
    const lt_vault_ro_t *v = g_transcen_vault_ro;
    size_t i, n;
    if (!v || !lt_mem_readable(v, sizeof(uint64_t) + sizeof(int) + 32 + sizeof(size_t)) || v->magic != LT_VAULT_RO_MAGIC) {
        return NULL;
    }
    n = v->cell_count;
    if (n > LT_VAULT_RO_MAX_CELLS) n = LT_VAULT_RO_MAX_CELLS;
    for (i = 0; i < n; ++i) {
        if (v->cells[i].entity_id == entity_id) {
            return &v->cells[i];
        }
    }
    return NULL;
}

static void lt_vault_ro_heal_cell_locked(lt_cell_t *cell) {
    const lt_vault_ro_cell_t *ro;
    if (!cell || cell->entity_id == 0) return;
    ro = lt_vault_ro_find_locked(cell->entity_id);
    if (!ro) return;
    if (cell->anchored != ro->anchored) cell->anchored = ro->anchored;
    if (cell->dismissed != ro->dismissed) cell->dismissed = ro->dismissed;
    if (cell->activated != ro->activated) cell->activated = ro->activated;
    if (cell->world_id != ro->world_id) cell->world_id = ro->world_id;
    if (cell->client != ro->client) cell->client = ro->client;
}

static void lt_ensure_cs(void) {
    if (InterlockedCompareExchange(&transcenCSReady, 1, 0) == 0) {
        InitializeCriticalSection(&transcenCS);
        InitializeCriticalSection(&transcenHiddenCS);
        InterlockedExchange(&transcenCSReady, 2);
    } else {
        while (InterlockedCompareExchange(&transcenCSReady, 2, 2) != 2) Sleep(1);
    }
    if (g_tls_patching == TLS_OUT_OF_INDEXES) g_tls_patching = TlsAlloc();
    if (g_tls_unsealing == TLS_OUT_OF_INDEXES) g_tls_unsealing = TlsAlloc();
    if (g_tls_last_err == TLS_OUT_OF_INDEXES) g_tls_last_err = TlsAlloc();
}

static void lt_set_last_err(jvmtiError err) {
    if (g_tls_last_err != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tls_last_err, (LPVOID)(intptr_t)err);
    }
}

static jvmtiError lt_get_last_err(void) {
    if (g_tls_last_err == TLS_OUT_OF_INDEXES) return JVMTI_ERROR_NONE;
    return (jvmtiError)(intptr_t)TlsGetValue(g_tls_last_err);
}

static int lt_klass_has_hidden_bit(uintptr_t klass_ptr) {
    ptrdiff_t off = g_klass_flags_off;
    volatile LONG *p;
    if (klass_ptr < 0x10000ULL || off <= 0) return 0;
    p = (volatile LONG *)(klass_ptr + (uintptr_t)off);
    if (!lt_mem_readable((const void *)p, sizeof(LONG))) return 0;
    return (InterlockedCompareExchange(p, 0, 0) & LT_JVM_ACC_IS_HIDDEN_CLASS) != 0;
}

static void lt_hidden_unlock(uintptr_t klass_ptr, lt_hidden_slot_t *slot) {
    ptrdiff_t off = g_klass_flags_off;
    volatile LONG *p;
    LONG cur, next;
    if (!slot) return;
    slot->flag_word = NULL;
    slot->unlocked = 0;
    if (klass_ptr < 0x10000ULL || off <= 0) return;
    p = (volatile LONG *)(klass_ptr + (uintptr_t)off);
    if (!lt_mem_writable((const void *)p, sizeof(LONG))) return;
    for (;;) {
        cur = InterlockedCompareExchange(p, 0, 0);
        if ((cur & LT_JVM_ACC_IS_HIDDEN_CLASS) == 0) return;
        next = cur & ~LT_JVM_ACC_IS_HIDDEN_CLASS;
        if (InterlockedCompareExchange(p, next, cur) == cur) {
            slot->flag_word = p;
            slot->unlocked = 1;
            return;
        }
    }
}

static void lt_hidden_relock(lt_hidden_slot_t *slot) {
    if (slot && slot->unlocked && slot->flag_word) {
        InterlockedOr(slot->flag_word, LT_JVM_ACC_IS_HIDDEN_CLASS);
        slot->unlocked = 0;
        slot->flag_word = NULL;
    }
}

static void *transcenResolveCleanJvmExport(const char *exportName, size_t verifyBytes) {
    HMODULE hJvm;
    void *liveFn;
    if (!exportName || !*exportName) return NULL;
    hJvm = GetModuleHandleW(L"jvm.dll");
    if (!hJvm) return NULL;
    liveFn = lt_pe_get_export(hJvm, exportName);
    if (liveFn && verifyBytes > 0 && g_shield.disk_jvm.mapped) {
        const uint8_t *clean = lt_clean_ptr(&g_shield.disk_jvm, (uintptr_t)liveFn, verifyBytes);
        if (clean && lt_mem_readable(liveFn, verifyBytes) && memcmp(liveFn, clean, verifyBytes) != 0) {
            DWORD oldProt = 0, tmp = 0;
            if (lt_vm_protect(liveFn, verifyBytes, PAGE_EXECUTE_READWRITE, &oldProt)) {
                DWORD restoreProt = ((oldProt & 0xFFu) == PAGE_EXECUTE_READWRITE
                        || (oldProt & 0xFFu) == PAGE_EXECUTE_WRITECOPY
                        || (oldProt & 0xFFu) == PAGE_READWRITE
                        || (oldProt & 0xFFu) == PAGE_WRITECOPY
                        || (oldProt & 0xFFu) == 0) ? PAGE_EXECUTE_READ : oldProt;
                memcpy(liveFn, clean, verifyBytes);
                lt_vm_protect(liveFn, verifyBytes, restoreProt, &tmp);
                FlushInstructionCache(GetCurrentProcess(), liveFn, verifyBytes);
            }
        }
    }
    return liveFn;
}

static const struct jvmtiInterface_1_ *transcenApi(void) {
    if (g_shield.private_vtable_ready) return &g_shield.private_vtable;
    if (g_shield.true_vtable_ready) return &g_shield.true_vtable;
    return transcenTI ? *transcenTI : NULL;
}

static int transcenEnsureCapabilities(void) {
    jvmtiCapabilities want_caps;
    if (!transcenTI) return 0;
    if (g_shield.saved_caps_valid &&
            lt_verify_caps_active(transcenTI, transcenApi(), &g_shield.saved_caps)) {
        return 1;
    }
    memset(&want_caps, 0, sizeof(want_caps));
    want_caps.can_retransform_classes = 1;
    want_caps.can_retransform_any_class = 1;
    want_caps.can_generate_all_class_hook_events = 1;
    want_caps.can_redefine_classes = 1;
    want_caps.can_redefine_any_class = 1;
    want_caps.can_tag_objects = 1;
    want_caps.can_get_bytecodes = 1;
    return lt_enforce_capabilities(transcenTI, &want_caps);
}

static int transcenRandom(uint8_t *out, ULONG size) {
    return BCryptGenRandom(NULL, out, size, BCRYPT_USE_SYSTEM_PREFERRED_RNG) >= 0;
}

static int transcenCrypt(const uint8_t *in_buf, size_t in_len, int encrypt,
                         uint8_t **out_buf, size_t *out_len, int *err_code) {
    BCRYPT_AUTHENTICATED_CIPHER_MODE_INFO auth;
    uint8_t nonce[12], tag[16];
    const uint8_t *source;
    ULONG size, used = 0;
    uint8_t *res;
    NTSTATUS status;

    if (!transcenReady) { *err_code = -2; return 0; }
    if (!transcenCipherKey) {
        ULONG objectSize = 0, copied = 0;
        uint8_t plainKey[32];
        if (BCryptOpenAlgorithmProvider(&transcenProvider, BCRYPT_AES_ALGORITHM, NULL, 0) < 0) { *err_code = -1; return 0; }
        if (BCryptSetProperty(transcenProvider, BCRYPT_CHAINING_MODE, (PUCHAR)BCRYPT_CHAIN_MODE_GCM,
                              sizeof(BCRYPT_CHAIN_MODE_GCM), 0) < 0) { *err_code = -1; return 0; }
        if (BCryptGetProperty(transcenProvider, BCRYPT_OBJECT_LENGTH, (PUCHAR)&objectSize,
                              sizeof(objectSize), &copied, 0) < 0) { *err_code = -1; return 0; }
        transcenKeyObject = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, objectSize);
        if (!transcenKeyObject) { *err_code = -1; return 0; }
        {
            const lt_vault_ro_t *vro = g_transcen_vault_ro;
            if (vro && lt_mem_readable(vro, sizeof(uint64_t) + sizeof(int) + 32)
                    && vro->magic == LT_VAULT_RO_MAGIC && vro->key_ready) {
                memcpy(plainKey, vro->key_protected, 32);
            } else {
                memcpy(plainKey, transcenKey, 32);
            }
        }
        if (!CryptUnprotectMemory(plainKey, 32, CRYPTPROTECTMEMORY_SAME_PROCESS)) {
            SecureZeroMemory(plainKey, sizeof(plainKey));
            *err_code = -3;
            return 0;
        }
        status = BCryptGenerateSymmetricKey(transcenProvider, &transcenCipherKey, transcenKeyObject,
                                            objectSize, plainKey, 32, 0);
        SecureZeroMemory(plainKey, sizeof(plainKey));
        if (status < 0) { *err_code = -1; return 0; }
    }

    BCRYPT_INIT_AUTH_MODE_INFO(auth);
    if (encrypt) {
        if (!transcenRandom(nonce, sizeof(nonce))) { *err_code = -1; return 0; }
        memset(tag, 0, sizeof(tag));
    } else {
        if (in_len < 28) { *err_code = -4; return 0; }
        memcpy(nonce, in_buf, 12);
        memcpy(tag, in_buf + 12, 16);
    }
    auth.pbNonce = nonce;
    auth.cbNonce = 12;
    auth.pbTag = tag;
    auth.cbTag = 16;

    source = encrypt ? in_buf : (in_buf + 28);
    size = encrypt ? (ULONG)in_len : (ULONG)(in_len - 28);
    *out_len = size + (encrypt ? 28 : 0);
    res = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, *out_len > 0 ? *out_len : 1);
    if (!res) { *err_code = -1; return 0; }

    status = encrypt
        ? BCryptEncrypt(transcenCipherKey, (PUCHAR)source, size, &auth, NULL, 0, res + 28, size, &used, 0)
        : BCryptDecrypt(transcenCipherKey, (PUCHAR)source, size, &auth, NULL, 0, res, size, &used, 0);
    if (status < 0) {
        HeapFree(GetProcessHeap(), 0, res);
        *err_code = -1;
        return 0;
    }
    if (encrypt) {
        memcpy(res, nonce, 12);
        memcpy(res + 12, tag, 16);
    }
    *out_buf = res;
    return 1;
}

static lt_cell_t *transcenFind(uint64_t entity_id) {
    size_t i;
    if (entity_id == 0) return NULL;
    for (i = 0; i < transcenCellCount; ++i) {
        if (transcenCells[i].entity_id == entity_id) {
            return &transcenCells[i];
        }
    }
    return NULL;
}

static int transcenReadCell(lt_cell_t *cell, int *out_hp, int *err_code) {
    uint8_t *plain = NULL;
    size_t plain_len = 0;
    int health = 0;
    if (!transcenCrypt(cell->cipher, cell->cipher_len, 0, &plain, &plain_len, err_code)) return 0;
    if (plain_len != 4) {
        SecureZeroMemory(plain, plain_len);
        HeapFree(GetProcessHeap(), 0, plain);
        *err_code = -5;
        return 0;
    }
    memcpy(&health, plain, 4);
    SecureZeroMemory(plain, plain_len);
    HeapFree(GetProcessHeap(), 0, plain);
    if (health < 0 || health > 300) { *err_code = -6; return 0; }
    *out_hp = health;
    return 1;
}

static int transcenWriteCell(lt_cell_t *cell, int health, int *err_code) {
    uint8_t val[4];
    uint8_t *enc = NULL;
    size_t enc_len = 0;
    memcpy(val, &health, 4);
    if (!transcenCrypt(val, 4, 1, &enc, &enc_len, err_code)) {
        SecureZeroMemory(val, sizeof(val));
        return 0;
    }
    SecureZeroMemory(val, sizeof(val));
    if (cell->cipher) HeapFree(GetProcessHeap(), 0, cell->cipher);
    cell->cipher = enc;
    cell->cipher_len = enc_len;
    return 1;
}

static int64_t n_boot(const wchar_t *wpath) {
    HANDLE hf;
    int err = -1;
    if (!wpath) return -1;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    if (transcenReady) {
        LeaveCriticalSection(&transcenCS);
        return 1;
    }

    hf = CreateFileW(wpath, GENERIC_READ, FILE_SHARE_READ, NULL, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
    if (hf != INVALID_HANDLE_VALUE) {
        LARGE_INTEGER fsz;
        uint8_t *buf = NULL;
        DWORD rd = 0;
        DATA_BLOB inb, outb;
        if (GetFileSizeEx(hf, &fsz) && fsz.QuadPart > 0 && fsz.QuadPart < 1024 * 1024) {
            buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, (size_t)fsz.QuadPart);
            if (buf && ReadFile(hf, buf, (DWORD)fsz.QuadPart, &rd, NULL) && rd == (DWORD)fsz.QuadPart) {
                inb.cbData = rd;
                inb.pbData = buf;
                memset(&outb, 0, sizeof(outb));
                if (CryptUnprotectData(&inb, NULL, NULL, NULL, NULL, CRYPTPROTECT_UI_FORBIDDEN, &outb) && outb.cbData == 32) {
                    memcpy(transcenKey, outb.pbData, 32);
                    SecureZeroMemory(outb.pbData, outb.cbData);
                    LocalFree(outb.pbData);
                    err = 0;
                } else {
                    if (outb.pbData) LocalFree(outb.pbData);
                    err = -7;
                }
            }
            if (buf) HeapFree(GetProcessHeap(), 0, buf);
        }
        CloseHandle(hf);
    } else {
        DATA_BLOB inb, outb;
        if (transcenRandom(transcenKey, 32)) {
            inb.cbData = 32;
            inb.pbData = transcenKey;
            memset(&outb, 0, sizeof(outb));
            if (CryptProtectData(&inb, L"lt", NULL, NULL, NULL, CRYPTPROTECT_UI_FORBIDDEN, &outb)) {
                HANDLE wf = CreateFileW(wpath, GENERIC_WRITE, 0, NULL, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
                if (wf != INVALID_HANDLE_VALUE) {
                    DWORD wr = 0;
                    if (WriteFile(wf, outb.pbData, outb.cbData, &wr, NULL) && wr == outb.cbData) {
                        err = 0;
                    } else {
                        err = -9;
                    }
                    CloseHandle(wf);
                } else {
                    err = -9;
                }
                LocalFree(outb.pbData);
            } else {
                err = -8;
            }
        }
    }

    if (err == 0 && !CryptProtectMemory(transcenKey, 32, CRYPTPROTECTMEMORY_SAME_PROCESS)) {
        err = -10;
    }
    if (err == 0) {
        transcenReady = 1;
        lt_vault_ro_sync_key_locked();
    }
    LeaveCriticalSection(&transcenCS);
    return err == 0 ? 1 : err;
}

static volatile LONG g_active_anchored_count = 0;

static void lt_sync_active_anchored_locked(void) {
    LONG cnt = 0;
    size_t i;
    for (i = 0; i < transcenCellCount; ++i) {
        lt_vault_ro_heal_cell_locked(&transcenCells[i]);
        if (transcenCells[i].anchored && !transcenCells[i].dismissed
                && transcenCells[i].world_id != 0 && transcenCells[i].entity_id != 0) {
            cnt++;
        }
    }
    InterlockedExchange(&g_active_anchored_count, cnt);
}

static int64_t n_create(uint64_t entity_id, int client) {
    int err = 0;
    if (entity_id == 0) return 0;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    if (transcenFind(entity_id)) {
        LeaveCriticalSection(&transcenCS);
        return 1;
    }
    if (transcenCellCount == transcenCellCap) {
        size_t nextCap = transcenCellCap ? transcenCellCap * 2 : 16;
        lt_cell_t *nextArr = transcenCells
            ? (lt_cell_t *)HeapReAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, transcenCells, nextCap * sizeof(lt_cell_t))
            : (lt_cell_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, nextCap * sizeof(lt_cell_t));
        if (!nextArr) {
            LeaveCriticalSection(&transcenCS);
            return -1;
        }
        transcenCells = nextArr;
        transcenCellCap = nextCap;
    }
    {
        lt_cell_t *cell = &transcenCells[transcenCellCount++];
        memset(cell, 0, sizeof(*cell));
        cell->entity_id = entity_id;
        cell->client = (client != 0);
        if (!transcenWriteCell(cell, 300, &err)) {
            transcenCellCount--;
            LeaveCriticalSection(&transcenCS);
            return err;
        }
        lt_vault_ro_sync_cells_locked();
    }
    LeaveCriticalSection(&transcenCS);
    return 1;
}

static void n_purgeEntity(uint64_t entity_id) {
    size_t i;
    if (entity_id == 0) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    for (i = 0; i < transcenCellCount; ++i) {
        if (transcenCells[i].entity_id == entity_id) {
            if (transcenCells[i].cipher) HeapFree(GetProcessHeap(), 0, transcenCells[i].cipher);
            transcenCells[i] = transcenCells[transcenCellCount - 1];
            transcenCellCount--;
            lt_vault_ro_sync_cells_locked();
            lt_sync_active_anchored_locked();
            break;
        }
    }
    LeaveCriticalSection(&transcenCS);
}

static int64_t n_read(uint64_t entity_id) {
    lt_cell_t *cell;
    int hp = 300;
    int err = 0;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell && !transcenReadCell(cell, &hp, &err)) {
        LeaveCriticalSection(&transcenCS);
        return err;
    }
    LeaveCriticalSection(&transcenCS);
    return hp;
}

static int64_t n_consume(uint64_t entity_id, uint32_t amount_bits) {
    lt_cell_t *cell;
    int value = 0;
    int err = 0;
    float amount = 0.0f;
    memcpy(&amount, &amount_bits, sizeof(amount));

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (!cell || cell->client || !(amount >= 1.0f) || GetTickCount64() < cell->next_allowed) {
        LeaveCriticalSection(&transcenCS);
        return 0;
    }
    if (!transcenReadCell(cell, &value, &err)) {
        LeaveCriticalSection(&transcenCS);
        return err;
    }
    if (value <= 0) {
        LeaveCriticalSection(&transcenCS);
        return 0;
    }
    if (!transcenWriteCell(cell, value - 1, &err)) {
        LeaveCriticalSection(&transcenCS);
        return err;
    }
    cell->next_allowed = GetTickCount64() + 250;
    LeaveCriticalSection(&transcenCS);
    return 1;
}

static int64_t n_mirror(uint64_t entity_id, int value) {
    lt_cell_t *cell;
    int err = 0;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell && cell->client) {
        int clamped = value < 0 ? 0 : (value > 300 ? 300 : value);
        if (!transcenWriteCell(cell, clamped, &err)) {
            LeaveCriticalSection(&transcenCS);
            return err;
        }
    }
    LeaveCriticalSection(&transcenCS);
    return 1;
}

static int64_t n_save(uint64_t entity_id, uint8_t *io_buf, size_t cap) {
    lt_cell_t *cell;
    int hp = 0, magic = 0x4c545631;
    int err = 0;
    int64_t most = 0, least = 0;
    uint8_t plain[24];
    uint8_t *cipher = NULL;
    size_t cipher_len = 0;
    if (!io_buf || cap < 52) return -1;
    memcpy(&most, io_buf, 8);
    memcpy(&least, io_buf + 8, 8);

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (!cell) {
        LeaveCriticalSection(&transcenCS);
        return 0;
    }
    if (!transcenReadCell(cell, &hp, &err)) {
        LeaveCriticalSection(&transcenCS);
        return err;
    }
    memcpy(plain, &most, 8);
    memcpy(plain + 8, &least, 8);
    memcpy(plain + 16, &hp, 4);
    memcpy(plain + 20, &magic, 4);
    if (!transcenCrypt(plain, 24, 1, &cipher, &cipher_len, &err)) {
        SecureZeroMemory(plain, sizeof(plain));
        LeaveCriticalSection(&transcenCS);
        return err;
    }
    SecureZeroMemory(plain, sizeof(plain));
    if (cipher_len > cap) {
        HeapFree(GetProcessHeap(), 0, cipher);
        LeaveCriticalSection(&transcenCS);
        return -1;
    }
    memcpy(io_buf, cipher, cipher_len);
    HeapFree(GetProcessHeap(), 0, cipher);
    LeaveCriticalSection(&transcenCS);
    return (int64_t)cipher_len;
}

static int64_t n_restore(uint64_t entity_id, const uint8_t *in_buf, size_t snap_len) {
    lt_cell_t *cell;
    uint8_t *plain = NULL;
    size_t plen = 0;
    int hp = 0, magic = 0, valid, err = 0;
    int64_t most = 0, least = 0;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (!cell) { LeaveCriticalSection(&transcenCS); return -12; }
    if (cell->client || cell->activated) { LeaveCriticalSection(&transcenCS); return -13; }
    if (!in_buf || snap_len == 0) { LeaveCriticalSection(&transcenCS); return -14; }

    memcpy(&most, in_buf, 8);
    memcpy(&least, in_buf + 8, 8);
    if (!transcenCrypt(in_buf + 16, snap_len, 0, &plain, &plen, &err)) {
        LeaveCriticalSection(&transcenCS);
        return err;
    }
    if (plen != 24) {
        SecureZeroMemory(plain, plen);
        HeapFree(GetProcessHeap(), 0, plain);
        LeaveCriticalSection(&transcenCS);
        return -15;
    }
    memcpy(&hp, plain + 16, 4);
    memcpy(&magic, plain + 20, 4);
    valid = (memcmp(plain, &most, 8) == 0) && (memcmp(plain + 8, &least, 8) == 0) &&
            (magic == 0x4c545631) && (hp >= 0 && hp <= 300);
    SecureZeroMemory(plain, plen);
    HeapFree(GetProcessHeap(), 0, plain);
    if (!valid) {
        LeaveCriticalSection(&transcenCS);
        return -16;
    }
    if (!transcenWriteCell(cell, hp, &err)) {
        LeaveCriticalSection(&transcenCS);
        return err;
    }
    LeaveCriticalSection(&transcenCS);
    return 1;
}

static int64_t n_activate(uint64_t entity_id) {
    lt_cell_t *cell;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (!cell) {
        LeaveCriticalSection(&transcenCS);
        return -11;
    }
    cell->activated = 1;
    lt_vault_ro_sync_cells_locked();
    LeaveCriticalSection(&transcenCS);
    return 1;
}

static int64_t n_activated(uint64_t entity_id) {
    lt_cell_t *cell;
    int act;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell) lt_vault_ro_heal_cell_locked(cell);
    act = (cell && cell->activated) ? 1 : 0;
    LeaveCriticalSection(&transcenCS);
    return act;
}

static void n_anchor(uint64_t entity_id, uint64_t world_id) {
    lt_cell_t *cell;
    if (entity_id == 0) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell) lt_vault_ro_heal_cell_locked(cell);
    if (cell && !cell->dismissed) {
        cell->anchored = 1;
        if (world_id != 0) cell->world_id = world_id;
        lt_vault_ro_sync_cells_locked();
        lt_sync_active_anchored_locked();
    }
    LeaveCriticalSection(&transcenCS);
}

static void n_dismiss(uint64_t entity_id) {
    lt_cell_t *cell;
    if (entity_id == 0) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell) {
        cell->dismissed = 1;
        cell->anchored = 0;
        cell->world_id = 0;
        lt_vault_ro_sync_cells_locked();
        lt_sync_active_anchored_locked();
    }
    LeaveCriticalSection(&transcenCS);
}

static void n_releaseEntity(uint64_t entity_id) {
    lt_cell_t *cell;
    if (entity_id == 0) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell) {
        cell->world_id = 0;
        lt_vault_ro_sync_cells_locked();
        lt_sync_active_anchored_locked();
    }
    LeaveCriticalSection(&transcenCS);
}

static void n_releaseWorld(uint64_t world_id) {
    size_t i;
    if (world_id == 0) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    for (i = 0; i < transcenCellCount; ++i) {
        if (transcenCells[i].world_id == world_id) {
            transcenCells[i].world_id = 0;
        }
    }
    lt_vault_ro_sync_cells_locked();
    lt_sync_active_anchored_locked();
    LeaveCriticalSection(&transcenCS);
}

static int64_t n_isAnchored(uint64_t entity_id) {
    lt_cell_t *cell;
    int res;
    if (entity_id == 0) return 0;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell) lt_vault_ro_heal_cell_locked(cell);
    res = (cell && cell->anchored && !cell->dismissed) ? 1 : 0;
    if (!cell) {
        const lt_vault_ro_cell_t *ro = lt_vault_ro_find_locked(entity_id);
        if (ro && ro->anchored && !ro->dismissed) res = 1;
    }
    LeaveCriticalSection(&transcenCS);
    return res;
}

static int64_t n_isDismissed(uint64_t entity_id) {
    lt_cell_t *cell;
    int res;
    if (entity_id == 0) return 0;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell) lt_vault_ro_heal_cell_locked(cell);
    res = (cell && cell->dismissed) ? 1 : 0;
    if (!cell) {
        const lt_vault_ro_cell_t *ro = lt_vault_ro_find_locked(entity_id);
        if (ro && ro->dismissed) res = 1;
    }
    LeaveCriticalSection(&transcenCS);
    return res;
}

static int64_t n_isProtected(uint64_t entity_id) {
    lt_cell_t *cell;
    int hp = 0, err = 0, ok = 0;
    if (entity_id == 0) return 0;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
    if (cell) lt_vault_ro_heal_cell_locked(cell);
    if (cell && cell->anchored && !cell->dismissed) {
        if (transcenReadCell(cell, &hp, &err) && hp > 0) {
            ok = 1;
        }
    }
    LeaveCriticalSection(&transcenCS);
    return ok;
}

static int64_t n_retained(uint64_t world_id, uint64_t *out_ids, size_t max_ids) {
    size_t i, count = 0;
    if (world_id == 0 || !out_ids || max_ids == 0) return 0;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    for (i = 0; i < transcenCellCount && count < max_ids; ++i) {
        lt_cell_t *c = &transcenCells[i];
        int hp = 0, err = 0;
        if (!c->anchored || c->dismissed || c->world_id != world_id) continue;
        if (!transcenReadCell(c, &hp, &err) || hp <= 0) continue;
        out_ids[count++] = c->entity_id;
    }
    LeaveCriticalSection(&transcenCS);
    return (int64_t)count;
}

/* ===== Pure Bare-C JVMTI ClassFileLoadHook & Class Operations (Zero Instrumentation / Zero JNI) ===== */

static void *lt_find_method_id_jvmti(jvmtiEnv *ti, const struct jvmtiInterface_1_ *api, lt_ref cls, const char *want_name, const char *want_sig) {
    lt_i32 m_cnt = 0, j;
    void **m_list = NULL;
    void *found = NULL;
    if (!ti || !api || !cls || !want_name || !api->GetClassMethods || !api->GetMethodName || !api->Deallocate) {
        return NULL;
    }
    if (api->GetClassMethods(ti, cls, &m_cnt, &m_list) != JVMTI_ERROR_NONE || !m_list) {
        return NULL;
    }
    for (j = 0; j < m_cnt && !found; ++j) {
        char *mname = NULL;
        char *msig = NULL;
        if (api->GetMethodName(ti, m_list[j], &mname, &msig, NULL) == JVMTI_ERROR_NONE) {
            if (mname && strcmp(mname, want_name) == 0 && (!want_sig || (msig && strcmp(msig, want_sig) == 0))) {
                found = m_list[j];
            }
            if (mname) api->Deallocate(ti, (unsigned char *)mname);
            if (msig) api->Deallocate(ti, (unsigned char *)msig);
        }
    }
    api->Deallocate(ti, (unsigned char *)m_list);
    return found;
}

static void lt_invoke_cflh_java(
        void *opaque_ctx, lt_ref type, lt_ref loader, const char *name,
        lt_i32 size, const unsigned char *bytes, lt_i32 *outSize, unsigned char **out) {
    const struct lt_rt_table_ *rt;
    int64_t out_box[2];
    lt_val_t args[6];
    if (!opaque_ctx || !g_cflh_mirror_ref || !g_cflh_mid) return;
    if (!lt_mem_readable(opaque_ctx, sizeof(void *))) return;
    rt = *(const struct lt_rt_table_ *const *)opaque_ctx;
    if (!rt || !rt->CallStaticVoidMethodA) return;
    out_box[0] = 0;
    out_box[1] = 0;
    args[0].l = loader;
    args[1].l = type;
    args[2].j = (int64_t)(uintptr_t)name;
    args[3].j = (int64_t)(uintptr_t)bytes;
    args[4].i = size;
    args[5].j = (int64_t)(uintptr_t)out_box;
    rt->CallStaticVoidMethodA(opaque_ctx, g_cflh_mirror_ref, g_cflh_mid, args);
    if (rt->ExceptionCheck && rt->ExceptionCheck(opaque_ctx)) {
        if (rt->ExceptionClear) rt->ExceptionClear(opaque_ctx);
        if (out_box[0] != 0) {
            HeapFree(GetProcessHeap(), 0, (void *)(uintptr_t)(uint64_t)out_box[0]);
            out_box[0] = 0;
            out_box[1] = 0;
        }
        return;
    }
    if (out_box[0] != 0 && out_box[1] > 0) {
        unsigned char *src = (unsigned char *)(uintptr_t)(uint64_t)out_box[0];
        lt_i32 len = (lt_i32)out_box[1];
        jvmtiEnv *ti = transcenTI ? transcenTI : g_shield.own_ti;
        const struct jvmtiInterface_1_ *api = transcenApi();
        unsigned char *jvmti_mem = NULL;
        if (ti && api && api->Allocate
                && api->Allocate(ti, (lt_i64)len, &jvmti_mem) == JVMTI_ERROR_NONE && jvmti_mem) {
            memcpy(jvmti_mem, src, (size_t)len);
            *out = jvmti_mem;
            *outSize = len;
        }
        HeapFree(GetProcessHeap(), 0, src);
    }
}

static void LT_CALL lt_cflh_hook(
        jvmtiEnv *ti, void *opaque_ctx, lt_ref type, lt_ref loader,
        const char *name, lt_ref pd, lt_i32 size, const unsigned char *bytes,
        lt_i32 *outSize, unsigned char **out) {
    LONG earlyOnly;
    int reentrant;
    int is_own_or_hook;
    void *saved_unseal = NULL;
    int cleared_unseal = 0;
    (void)pd;
    if (!g_cflh_mid || !g_cflh_mirror_ref || !name || !bytes || size < 16) return;
    is_own_or_hook = (strncmp(name, "net/minecraftforge/lessiertranscen/", 35) == 0
            || strcmp(name, "net/minecraftforge/resource/PathPackResources") == 0
            || strcmp(name, "net/minecraftforge/fml/loading/moddiscovery/Scanner") == 0
            || strcmp(name, "net/minecraft/server/packs/resources/FallbackResourceManager") == 0);
    if (is_own_or_hook) {
        lt_ntrace_kv_s("CFLH_ENTER", "cls", name, "sz", (int64_t)size, "redef", (int64_t)(type != NULL ? 1 : 0));
    }
    if (g_tls_unsealing != TLS_OUT_OF_INDEXES) {
        saved_unseal = TlsGetValue(g_tls_unsealing);
        if (saved_unseal != NULL) {
            if (type != NULL || !is_own_or_hook) {
                return;
            }
            TlsSetValue(g_tls_unsealing, NULL);
            cleared_unseal = 1;
        }
    }

    reentrant = (g_tls_patching != TLS_OUT_OF_INDEXES && TlsGetValue(g_tls_patching) != NULL);
    lt_fast_heal_own_ti(ti);
    if (is_own_or_hook) {
        if (strstr(name, "$$Lambda") || strstr(name, "$Lambda$")) {
            if (cleared_unseal) TlsSetValue(g_tls_unsealing, saved_unseal);
            return;
        }
        if ((reentrant || !type) && (strstr(name, "+0x") || strstr(name, "/0x"))) {
            if (cleared_unseal) TlsSetValue(g_tls_unsealing, saved_unseal);
            return;
        }
        lt_invoke_cflh_java(opaque_ctx, type, loader, name, size, bytes, outSize, out);
        lt_ntrace_kv_s("CFLH_EXIT", "cls", name, "outSz", (int64_t)(outSize ? *outSize : -1), "hasOut", (int64_t)(out && *out ? 1 : 0));
        if (cleared_unseal) {
            TlsSetValue(g_tls_unsealing, saved_unseal);
        }
        return;
    }
    if (reentrant) {
        return;
    }

    earlyOnly = InterlockedCompareExchange(&transcenEarlyOwnOnly, 0, 0);
    if (earlyOnly) {
        if (strstr(name, "$$Lambda") || strstr(name, "$Lambda$") || strstr(name, "+0x") || strstr(name, "/0x")) return;
        if (strncmp(name, "net/minecraftforge/lessiertranscen/", 35) != 0
                && strcmp(name, "net/minecraftforge/resource/PathPackResources") != 0
                && strcmp(name, "net/minecraftforge/fml/loading/moddiscovery/Scanner") != 0
                && strcmp(name, "net/minecraftforge/fml/loading/moddiscovery/ModFileParser") != 0
                && strcmp(name, "net/minecraftforge/fml/loading/moddiscovery/ModDiscoverer") != 0) {
            if (!loader) return;
            if (strncmp(name, "java/", 5) == 0 || strncmp(name, "jdk/", 4) == 0 || strncmp(name, "sun/", 4) == 0 ||
                strncmp(name, "com/sun/", 8) == 0 || strncmp(name, "javax/", 6) == 0 ||
                strncmp(name, "net/minecraft/", 14) == 0 || strncmp(name, "net/minecraftforge/", 19) == 0 ||
                strncmp(name, "com/mojang/", 11) == 0 || strncmp(name, "cpw/", 4) == 0 ||
                strncmp(name, "org/objectweb/", 14) == 0 || strncmp(name, "org/spongepowered/", 18) == 0 ||
                strncmp(name, "org/lwjgl/", 10) == 0 || strncmp(name, "org/apache/", 11) == 0 ||
                strncmp(name, "com/google/", 11) == 0 || strncmp(name, "io/netty/", 9) == 0 ||
                strncmp(name, "it/unimi/", 9) == 0 || strncmp(name, "org/slf4j/", 10) == 0 ||
                strncmp(name, "joptsimple/", 11) == 0 || strncmp(name, "oshi/", 5) == 0 ||
                strncmp(name, "com/ibm/", 8) == 0 || strncmp(name, "org/jline/", 10) == 0 ||
                strncmp(name, "net/minecrell/", 14) == 0 || strncmp(name, "org/antlr/", 10) == 0 ||
                strncmp(name, "com/electronwill/", 17) == 0 || strncmp(name, "net/jodah/", 10) == 0 ||
                strncmp(name, "com/typesafe/", 13) == 0 || strncmp(name, "software/bernie/geckolib/", 25) == 0 ||
                strncmp(name, "org/openjdk/nashorn/", 20) == 0 || strncmp(name, "org/joml/", 9) == 0 ||
                strncmp(name, "org/jgrapht/", 12) == 0) return;
        }
    } else {
        if (strncmp(name, "com/sun/jna/", 12) == 0) return;
        if (strstr(name, "$$Lambda") || strstr(name, "$Lambda$")) return;
        if (strncmp(name, "net/minecraftforge/lessiertranscen/", 35) == 0 && (strstr(name, "+0x") || strstr(name, "/0x"))) return;
        if (!type && (strstr(name, "+0x") || strstr(name, "/0x"))) return;
        if (strncmp(name, "software/bernie/geckolib/", 25) == 0) return;
        if (strncmp(name, "java/", 5) == 0 || strncmp(name, "jdk/", 4) == 0 || strncmp(name, "sun/", 4) == 0 ||
            strncmp(name, "com/sun/", 8) == 0 || strncmp(name, "org/objectweb/", 14) == 0 ||
            strncmp(name, "org/spongepowered/", 17) == 0 || strncmp(name, "cpw/", 4) == 0 ||
            (strncmp(name, "net/minecraftforge/", 19) == 0
                && strcmp(name, "net/minecraftforge/client/gui/overlay/ForgeGui") != 0
                && strcmp(name, "net/minecraftforge/resource/PathPackResources") != 0
                && strcmp(name, "net/minecraftforge/fml/loading/moddiscovery/Scanner") != 0
                && strcmp(name, "net/minecraftforge/eventbus/ListenerList") != 0
                && strncmp(name, "net/minecraftforge/server/command/", 34) != 0) ||
            (strncmp(name, "com/mojang/", 11) == 0
                && strcmp(name, "com/mojang/brigadier/tree/CommandNode") != 0)) return;
    }

    lt_fast_heal_own_ti(transcenTI);
    lt_invoke_cflh_java(opaque_ctx, type, loader, name, size, bytes, outSize, out);
}

static int64_t lt_install_bare_cflh(lt_ref boot2_cls, uintptr_t boot2_klass, uintptr_t mirror_off, int early_only) {
    const struct jvmtiInterface_1_ *api;
    lt_ref mirror_ref;
    void *mid;
    jvmtiEventCallbacks cbs;
    jvmtiError e1, e2;

    lt_ntrace_kv_u("BARE_CFLH_ENTER", "early", (uint64_t)early_only, "klass", (uint64_t)boot2_klass, "moff", (uint64_t)mirror_off);
    lt_ensure_cs();
    lt_install_shield(NULL, &transcenTI);
    if (!transcenTI) { lt_ntrace_msg("BARE_CFLH_NO_TI"); return -1; }
    transcenEnsureCapabilities();
    api = transcenApi();
    if (!api || !api->SetEventCallbacks || !api->SetEventNotificationMode) return -2;

    if (!boot2_cls || boot2_klass < 0x10000ULL || mirror_off == 0) return -3;
    if (!lt_mem_readable((const void *)(boot2_klass + mirror_off), sizeof(void *))) return -4;
    mirror_ref = *(lt_ref *)(boot2_klass + mirror_off);
    if (!mirror_ref) return -5;

    lt_ntrace_msg("BARE_CFLH_FIND_MID");
    lt_push_self_scope();
    mid = lt_find_method_id_jvmti(transcenTI, api, boot2_cls, "onCflh", "(Ljava/lang/Object;Ljava/lang/Class;JJIJ)V");
    lt_pop_self_scope();
    lt_ntrace_kv_u("BARE_CFLH_MID", "mid", (uint64_t)(uintptr_t)mid, 0, 0, 0, 0);
    if (!mid) return -6;

    g_cflh_mid = mid;
    MemoryBarrier();
    g_cflh_mirror_ref = mirror_ref;
    InterlockedExchange(&transcenEarlyOwnOnly, early_only ? 1 : 0);

    if (g_shield.private_vtable_ready && lt_mem_writable(transcenTI, sizeof(void *))) {
        InterlockedExchangePointer((PVOID volatile *)transcenTI, (PVOID)&g_shield.private_vtable);
    }

    memset(&cbs, 0, sizeof(cbs));
    cbs.ClassFileLoadHook = lt_cflh_hook;
    g_shield.saved_cflh = lt_cflh_hook;
    lt_ntrace_msg("BARE_CFLH_SET_CB_BEGIN");
    lt_push_self_scope();
    e1 = api->SetEventCallbacks(transcenTI, &cbs, (lt_i32)sizeof(cbs));
    lt_ntrace_kv_u("BARE_CFLH_SET_CB_END", "e1", (uint64_t)e1, 0, 0, 0, 0);
    e2 = (e1 == JVMTI_ERROR_NONE)
        ? api->SetEventNotificationMode(transcenTI, JVMTI_ENABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, NULL)
        : e1;
    lt_ntrace_kv_u("BARE_CFLH_SET_NOTIFY_END", "e2", (uint64_t)e2, 0, 0, 0, 0);
    lt_pop_self_scope();
    if (e1 != JVMTI_ERROR_NONE || e2 != JVMTI_ERROR_NONE) {
        lt_set_last_err(e1 != JVMTI_ERROR_NONE ? e1 : e2);
        return -7;
    }

    if (g_shield.layout.valid && g_shield.layout.off_event_enable > 0 &&
            lt_mem_readable((const uint8_t *)transcenTI + g_shield.layout.off_event_enable, 8)) {
        g_shield.saved_event_enable = *(const uint64_t *)((const uint8_t *)transcenTI + g_shield.layout.off_event_enable);
        g_shield.saved_event_enable_valid = (g_shield.saved_event_enable != 0);
    }
    if (g_shield.vm) {
        lt_ntrace_msg("BARE_CFLH_BIND_TGUARD");
        lt_tguard_bind_jvmti(transcenTI, g_shield.private_vtable_ready ? &g_shield.raw_private_vtable : *transcenTI, g_shield.vm);
    }
    lt_arm_own_env_veh();
    lt_ntrace_msg("BARE_CFLH_DONE");
    return 1;
}

static int64_t lt_jvmti_is_modifiable(lt_ref type) {
    const struct jvmtiInterface_1_ *api;
    lt_u8 allowed = 0;
    jvmtiError err;
    if (!type || !transcenTI) return 0;
    api = transcenApi();
    if (!api || !api->IsModifiableClass) return 0;
    lt_fast_heal_own_ti(transcenTI);
    lt_push_self_scope();
    err = api->IsModifiableClass(transcenTI, type, &allowed);
    lt_pop_self_scope();
    return (err == JVMTI_ERROR_NONE && allowed) ? 1 : 0;
}

static int lt_is_retryable_jvmti_err(jvmtiError err) {
    return err == JVMTI_ERROR_ACCESS_DENIED
        || err == JVMTI_ERROR_WRONG_PHASE
        || err == JVMTI_ERROR_INTERNAL
        || err == (jvmtiError)99   /* JVMTI_ERROR_MUST_POSSESS_CAPABILITY */
        || err == (jvmtiError)116; /* JVMTI_ERROR_INVALID_ENVIRONMENT */
}

static int64_t lt_jvmti_redefine_one(lt_ref type, const lt_redef_req_t *req) {
    const struct jvmtiInterface_1_ *api;
    lt_u8 allowed = 0;
    jvmtiClassDefinition def;
    jvmtiError err;
    lt_hidden_slot_t slot;
    lt_cflh_suppress_t sup;
    int locked = 0, suppressed = 0, unseal_set = 0;
    void *prev_unseal = NULL;

    lt_ensure_cs();
    if (!type || !req || !req->bytes || req->len < 8) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    if (!transcenTI && !g_shield.direct_redef.ready) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    api = transcenApi();
    if (!g_shield.direct_redef.ready && (!api || !api->RedefineClasses || !api->IsModifiableClass)) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }

    lt_ntrace_kv_u("REDEF_ENTER", "type", (uint64_t)(uintptr_t)type, "len", (uint64_t)(req ? req->len : -1), "sup", (uint64_t)(req ? req->suppress_cflh : -1));
    lt_fast_heal_own_ti(transcenTI);
    lt_repair_own_env();
    if (req->suppress_cflh >= 2 && g_tls_unsealing != TLS_OUT_OF_INDEXES) {
        prev_unseal = TlsGetValue(g_tls_unsealing);
        TlsSetValue(g_tls_unsealing, (LPVOID)1);
        unseal_set = 1;
    }
    if (req->suppress_cflh > 0) {
        lt_suppress_foreign_cflh_begin(&sup);
        suppressed = 1;
    }

    slot.flag_word = NULL;
    slot.unlocked = 0;
    if (req->klass_ptr != 0 && lt_klass_has_hidden_bit((uintptr_t)req->klass_ptr)) {
        EnterCriticalSection(&transcenHiddenCS);
        locked = 1;
        lt_hidden_unlock((uintptr_t)req->klass_ptr, &slot);
    }

    lt_push_self_scope();
    if (!g_shield.direct_redef.ready && api && api->IsModifiableClass && transcenTI) {
        err = api->IsModifiableClass(transcenTI, type, &allowed);
        if (err == JVMTI_ERROR_NONE && !allowed) {
            err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
        }
    } else {
        err = JVMTI_ERROR_NONE;
    }
    if (err == JVMTI_ERROR_NONE) {
        def.klass = type;
        def.class_byte_count = (lt_i32)req->len;
        def.class_bytes = req->bytes;
        lt_ntrace_kv_u("REDEF_CALL", "direct", (uint64_t)g_shield.direct_redef.ready, "len", (uint64_t)req->len, "sup", (uint64_t)req->suppress_cflh);
        if (g_shield.direct_redef.ready) {
            err = lt_direct_redefine_classes(transcenTI, 1, &def, req->suppress_cflh > 0);
            lt_ntrace_kv_u("REDEF_DIRECT_RET", "err", (uint64_t)err, 0, 0, 0, 0);
            if (lt_is_retryable_jvmti_err(err) && api && api->RedefineClasses && transcenTI) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = api->RedefineClasses(transcenTI, 1, &def);
                lt_ntrace_kv_u("REDEF_RETRY_RET", "err", (uint64_t)err, 0, 0, 0, 0);
            }
        } else {
            err = api->RedefineClasses(transcenTI, 1, &def);
            lt_ntrace_kv_u("REDEF_API_RET", "err", (uint64_t)err, 0, 0, 0, 0);
            if (lt_is_retryable_jvmti_err(err)) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = api->RedefineClasses(transcenTI, 1, &def);
                lt_ntrace_kv_u("REDEF_RETRY_RET", "err", (uint64_t)err, 0, 0, 0, 0);
            }
        }
    }
    lt_ntrace_kv_u("REDEF_EXIT", "err", (uint64_t)err, 0, 0, 0, 0);
    lt_pop_self_scope();

    lt_hidden_relock(&slot);
    if (locked) LeaveCriticalSection(&transcenHiddenCS);
    if (suppressed) lt_suppress_foreign_cflh_end(&sup);
    if (unseal_set && g_tls_unsealing != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tls_unsealing, prev_unseal);
    }

    lt_set_last_err(err);
    return err == JVMTI_ERROR_NONE ? 1 : 0;
}

static int64_t lt_jvmti_retransform_one(lt_ref type, uint64_t klass_ptr) {
    const struct jvmtiInterface_1_ *api;
    lt_u8 allowed = 0;
    jvmtiError err;
    lt_hidden_slot_t slot;
    int locked = 0;

    lt_ensure_cs();
    if (!type) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    if (!transcenTI && !g_shield.direct_redef.fn_retrans_deep) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    api = transcenApi();
    if (!g_shield.direct_redef.fn_retrans_deep && (!api || !api->RetransformClasses || !api->IsModifiableClass)) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }

    lt_ntrace_kv_u("RETRANS_ENTER", "type", (uint64_t)(uintptr_t)type, "kp", (uint64_t)klass_ptr, 0, 0);
    lt_fast_heal_own_ti(transcenTI);
    lt_repair_own_env();

    slot.flag_word = NULL;
    slot.unlocked = 0;
    if (klass_ptr != 0 && lt_klass_has_hidden_bit((uintptr_t)klass_ptr)) {
        EnterCriticalSection(&transcenHiddenCS);
        locked = 1;
        lt_hidden_unlock((uintptr_t)klass_ptr, &slot);
    }

    lt_push_self_scope();
    if (!g_shield.direct_redef.fn_retrans_deep && api && api->IsModifiableClass && transcenTI) {
        err = api->IsModifiableClass(transcenTI, type, &allowed);
        if (err == JVMTI_ERROR_NONE && !allowed) {
            err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
        }
    } else {
        err = JVMTI_ERROR_NONE;
    }
    if (err == JVMTI_ERROR_NONE) {
        if (g_shield.direct_redef.fn_retrans_deep) {
            err = lt_direct_retransform_classes(transcenTI, 1, &type);
            if (lt_is_retryable_jvmti_err(err) && transcenTI) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = lt_direct_retransform_classes(transcenTI, 1, &type);
            }
        } else {
            err = api->RetransformClasses(transcenTI, 1, &type);
            if (lt_is_retryable_jvmti_err(err)) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = api->RetransformClasses(transcenTI, 1, &type);
            }
        }
    }
    lt_pop_self_scope();

    lt_hidden_relock(&slot);
    if (locked) LeaveCriticalSection(&transcenHiddenCS);

    lt_set_last_err(err);
    return err == JVMTI_ERROR_NONE ? 1 : 0;
}

static int64_t lt_jvmti_redefine_batch_array(
        void *opaque_env, lt_ref types_arr, const lt_redef_req_t *reqs, int32_t count, int32_t suppress_mode) {
    const struct jvmtiInterface_1_ *api;
    const struct lt_rt_table_ *rt;
    jvmtiClassDefinition *defs = NULL;
    lt_hidden_slot_t *slots = NULL;
    lt_cflh_suppress_t sup;
    jvmtiError err = JVMTI_ERROR_NONE;
    int32_t i, valid = 0;
    int has_hidden = 0, suppressed = 0, unseal_set = 0, pushed_frame = 0;
    void *prev_unseal = NULL;

    lt_ensure_cs();
    if (!opaque_env || !types_arr || !reqs || count <= 0 || count > 65536) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    if (!transcenTI && !g_shield.direct_redef.ready) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    api = transcenApi();
    if (!g_shield.direct_redef.ready && (!api || !api->RedefineClasses)) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    if (!lt_mem_readable(opaque_env, sizeof(void *))) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    rt = *(const struct lt_rt_table_ *const *)opaque_env;
    if (!rt || !rt->GetObjectArrayElement) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }

    defs = (jvmtiClassDefinition *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(jvmtiClassDefinition));
    slots = (lt_hidden_slot_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(lt_hidden_slot_t));
    if (!defs || !slots) {
        if (defs) HeapFree(GetProcessHeap(), 0, defs);
        if (slots) HeapFree(GetProcessHeap(), 0, slots);
        lt_set_last_err(JVMTI_ERROR_OUT_OF_MEMORY);
        return 0;
    }

    if (rt->PushLocalFrame && rt->PushLocalFrame(opaque_env, count + 8) == 0) {
        pushed_frame = 1;
    }
    for (i = 0; i < count; ++i) {
        lt_ref cls = rt->GetObjectArrayElement(opaque_env, types_arr, (lt_i32)i);
        if (rt->ExceptionCheck && rt->ExceptionCheck(opaque_env)) {
            if (rt->ExceptionClear) rt->ExceptionClear(opaque_env);
            err = JVMTI_ERROR_INVALID_CLASS;
            break;
        }
        if (cls && reqs[i].bytes && reqs[i].len >= 8) {
            defs[valid].klass = cls;
            defs[valid].class_byte_count = (lt_i32)reqs[i].len;
            defs[valid].class_bytes = reqs[i].bytes;
            valid++;
            if (reqs[i].klass_ptr != 0 && lt_klass_has_hidden_bit((uintptr_t)reqs[i].klass_ptr)) {
                has_hidden = 1;
            }
        }
    }

    lt_ntrace_kv_u("BATCH_REDEF_ENTER", "cnt", (uint64_t)count, "hidden", (uint64_t)has_hidden, "sup", (uint64_t)suppress_mode);
    lt_fast_heal_own_ti(transcenTI);
    lt_repair_own_env();

    if (err == JVMTI_ERROR_NONE && valid == count) {
        if (suppress_mode >= 2 && g_tls_unsealing != TLS_OUT_OF_INDEXES) {
            prev_unseal = TlsGetValue(g_tls_unsealing);
            TlsSetValue(g_tls_unsealing, (LPVOID)1);
            unseal_set = 1;
        }
        if (suppress_mode > 0) {
            lt_wrap_all_foreign_cflh();
            lt_suppress_foreign_cflh_begin(&sup);
            suppressed = 1;
        }
        if (has_hidden) {
            EnterCriticalSection(&transcenHiddenCS);
            for (i = 0; i < count; ++i) {
                if (reqs[i].klass_ptr != 0) lt_hidden_unlock((uintptr_t)reqs[i].klass_ptr, &slots[i]);
            }
        }
        lt_push_self_scope();
        if (g_shield.direct_redef.ready) {
            err = lt_direct_redefine_classes(transcenTI, (lt_i32)valid, defs, suppress_mode > 0);
            if (lt_is_retryable_jvmti_err(err) && api && api->RedefineClasses && transcenTI) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = api->RedefineClasses(transcenTI, (lt_i32)valid, defs);
            }
        } else {
            err = api->RedefineClasses(transcenTI, (lt_i32)valid, defs);
            if (lt_is_retryable_jvmti_err(err)) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = api->RedefineClasses(transcenTI, (lt_i32)valid, defs);
            }
        }
        lt_pop_self_scope();
        if (has_hidden) {
            for (i = 0; i < count; ++i) lt_hidden_relock(&slots[i]);
            LeaveCriticalSection(&transcenHiddenCS);
        }
        if (suppressed) lt_suppress_foreign_cflh_end(&sup);
        if (unseal_set && g_tls_unsealing != TLS_OUT_OF_INDEXES) {
            TlsSetValue(g_tls_unsealing, prev_unseal);
        }
    } else if (err == JVMTI_ERROR_NONE) {
        err = JVMTI_ERROR_INVALID_CLASS;
    }

    if (pushed_frame && rt->PopLocalFrame) {
        rt->PopLocalFrame(opaque_env, NULL);
    }
    HeapFree(GetProcessHeap(), 0, defs);
    HeapFree(GetProcessHeap(), 0, slots);
    lt_set_last_err(err);
    return err == JVMTI_ERROR_NONE ? 1 : 0;
}

static int64_t lt_jvmti_retransform_batch_array(
        void *opaque_env, lt_ref types_arr, const uint64_t *klass_ptrs, int32_t count, int32_t suppress_mode) {
    const struct jvmtiInterface_1_ *api;
    const struct lt_rt_table_ *rt;
    lt_ref *objs = NULL;
    lt_hidden_slot_t *slots = NULL;
    lt_cflh_suppress_t sup = {0};
    int suppressed = 0, pushed_frame = 0;
    jvmtiError err = JVMTI_ERROR_NONE;
    int32_t i, valid = 0;
    int has_hidden = 0;

    lt_ensure_cs();
    if (!opaque_env || !types_arr || count <= 0 || count > 65536) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    if (!transcenTI && !g_shield.direct_redef.fn_retrans_deep) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    api = transcenApi();
    if (!g_shield.direct_redef.fn_retrans_deep && (!api || !api->RetransformClasses || !api->IsModifiableClass)) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    if (!lt_mem_readable(opaque_env, sizeof(void *))) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    rt = *(const struct lt_rt_table_ *const *)opaque_env;
    if (!rt || !rt->GetObjectArrayElement) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }

    objs = (lt_ref *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(lt_ref));
    slots = (lt_hidden_slot_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(lt_hidden_slot_t));
    if (!objs || !slots) {
        if (objs) HeapFree(GetProcessHeap(), 0, objs);
        if (slots) HeapFree(GetProcessHeap(), 0, slots);
        lt_set_last_err(JVMTI_ERROR_OUT_OF_MEMORY);
        return 0;
    }

    if (rt->PushLocalFrame && rt->PushLocalFrame(opaque_env, count + 8) == 0) {
        pushed_frame = 1;
    }
    for (i = 0; i < count; ++i) {
        lt_ref cls = rt->GetObjectArrayElement(opaque_env, types_arr, (lt_i32)i);
        if (rt->ExceptionCheck && rt->ExceptionCheck(opaque_env)) {
            if (rt->ExceptionClear) rt->ExceptionClear(opaque_env);
            err = JVMTI_ERROR_INVALID_CLASS;
            break;
        }
        if (cls) {
            objs[valid++] = cls;
            if (klass_ptrs && klass_ptrs[i] != 0 && lt_klass_has_hidden_bit((uintptr_t)klass_ptrs[i])) {
                has_hidden = 1;
            }
        }
    }

    lt_ntrace_kv_u("BATCH_RETRANS_ENTER", "cnt", (uint64_t)count, "hidden", (uint64_t)has_hidden, 0, 0);
    lt_fast_heal_own_ti(transcenTI);
    lt_repair_own_env();

    if (err == JVMTI_ERROR_NONE && valid == count) {
        if (has_hidden) {
            EnterCriticalSection(&transcenHiddenCS);
            for (i = 0; i < count; ++i) {
                if (klass_ptrs && klass_ptrs[i] != 0) lt_hidden_unlock((uintptr_t)klass_ptrs[i], &slots[i]);
            }
        }
        lt_push_self_scope();
        if (!g_shield.direct_redef.fn_retrans_deep && api && api->IsModifiableClass && transcenTI) {
            for (i = 0; i < valid; ++i) {
                lt_u8 allowed = 0;
                err = api->IsModifiableClass(transcenTI, objs[i], &allowed);
                if (err == JVMTI_ERROR_NONE && !allowed) {
                    err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
                    break;
                } else if (err != JVMTI_ERROR_NONE) {
                    break;
                }
            }
        }
        if (err == JVMTI_ERROR_NONE) {
            if (suppress_mode > 0) {
                lt_wrap_all_foreign_cflh();
                lt_suppress_foreign_cflh_begin(&sup);
                suppressed = 1;
            }
            if (g_shield.direct_redef.fn_retrans_deep) {
                err = lt_direct_retransform_classes(transcenTI, (lt_i32)valid, objs);
                if (lt_is_retryable_jvmti_err(err)) {
                    lt_fast_heal_own_ti(transcenTI);
                    lt_repair_own_env();
                    transcenEnsureCapabilities();
                    err = lt_direct_retransform_classes(transcenTI, (lt_i32)valid, objs);
                }
            } else {
                err = api->RetransformClasses(transcenTI, (lt_i32)valid, objs);
                if (lt_is_retryable_jvmti_err(err)) {
                    lt_fast_heal_own_ti(transcenTI);
                    lt_repair_own_env();
                    transcenEnsureCapabilities();
                    err = api->RetransformClasses(transcenTI, (lt_i32)valid, objs);
                }
            }
            if (suppressed) {
                lt_suppress_foreign_cflh_end(&sup);
            }
        }
        lt_pop_self_scope();
        if (has_hidden) {
            for (i = 0; i < count; ++i) lt_hidden_relock(&slots[i]);
            LeaveCriticalSection(&transcenHiddenCS);
        }
    } else if (err == JVMTI_ERROR_NONE) {
        err = JVMTI_ERROR_INVALID_CLASS;
    }

    if (pushed_frame && rt->PopLocalFrame) {
        rt->PopLocalFrame(opaque_env, NULL);
    }
    HeapFree(GetProcessHeap(), 0, objs);
    HeapFree(GetProcessHeap(), 0, slots);
    lt_set_last_err(err);
    return err == JVMTI_ERROR_NONE ? 1 : 0;
}

static int64_t lt_jvmti_fill_loaded_classes(void *opaque_env, lt_ref out_arr, int32_t capacity) {
    const struct jvmtiInterface_1_ *api;
    const struct lt_rt_table_ *rt;
    lt_i32 count = 0, i;
    lt_ref *classes = NULL;
    jvmtiError err;

    if (!opaque_env || !transcenTI) return -1;
    api = transcenApi();
    if (!api || !api->GetLoadedClasses || !api->Deallocate) return -1;
    if (!lt_mem_readable(opaque_env, sizeof(void *))) return -1;
    rt = *(const struct lt_rt_table_ *const *)opaque_env;
    if (!rt || !rt->SetObjectArrayElement) return -1;

    lt_fast_heal_own_ti(transcenTI);
    lt_push_self_scope();
    err = api->GetLoadedClasses(transcenTI, &count, &classes);
    lt_pop_self_scope();
    if (err != JVMTI_ERROR_NONE || !classes) return -1;

    if (out_arr && count <= capacity) {
        for (i = 0; i < count; ++i) {
            rt->SetObjectArrayElement(opaque_env, out_arr, i, classes[i]);
        }
    }
    api->Deallocate(transcenTI, (unsigned char *)classes);
    return (int64_t)count;
}

static int64_t lt_jvmti_fill_all_threads(void *opaque_env, lt_ref out_arr, int32_t capacity) {
    const struct jvmtiInterface_1_ *api;
    const struct lt_rt_table_ *rt;
    lt_i32 count = 0, i;
    lt_ref *threads = NULL;
    jvmtiError err;

    if (!opaque_env || !transcenTI) return -1;
    api = transcenApi();
    if (!api || !api->GetAllThreads || !api->Deallocate) return -1;
    if (!lt_mem_readable(opaque_env, sizeof(void *))) return -1;
    rt = *(const struct lt_rt_table_ *const *)opaque_env;
    if (!rt || !rt->SetObjectArrayElement) return -1;

    lt_fast_heal_own_ti(transcenTI);
    lt_push_self_scope();
    err = api->GetAllThreads(transcenTI, &count, &threads);
    lt_pop_self_scope();
    if (err != JVMTI_ERROR_NONE || !threads) return -1;

    if (out_arr && count <= capacity) {
        for (i = 0; i < count; ++i) {
            rt->SetObjectArrayElement(opaque_env, out_arr, i, threads[i]);
        }
    }
    api->Deallocate(transcenTI, (unsigned char *)threads);
    return (int64_t)count;
}

static int64_t lt_bind_thread_gate_jvmti(lt_ref gate_cls, uintptr_t gate_klass, uintptr_t mirror_off) {
    const struct jvmtiInterface_1_ *api;
    lt_ref mirror_ref;
    void *proc_mid, *thr_mid;

    lt_ntrace_kv_u("BIND_GATE_ENTER", "klass", (uint64_t)gate_klass, "moff", (uint64_t)mirror_off, "ti", (uint64_t)(uintptr_t)transcenTI);
    if (!gate_cls || gate_klass < 0x10000ULL || mirror_off == 0 || !transcenTI) return 0;
    api = transcenApi();
    if (!api) return 0;
    if (!lt_mem_readable((const void *)(gate_klass + mirror_off), sizeof(void *))) return 0;
    mirror_ref = *(lt_ref *)(gate_klass + mirror_off);
    if (!mirror_ref) return 0;

    lt_push_self_scope();
    proc_mid = lt_find_method_id_jvmti(transcenTI, api, gate_cls, "allowProcess", "()Z");
    thr_mid = lt_find_method_id_jvmti(transcenTI, api, gate_cls, "allowThreadControl", "()Z");
    void *exit_mid = lt_find_method_id_jvmti(transcenTI, api, gate_cls, "allowExit", "(I)Z");
    lt_pop_self_scope();
    lt_ntrace_kv_u("BIND_GATE_MIDS", "proc", (uint64_t)(uintptr_t)proc_mid, "thr", (uint64_t)(uintptr_t)thr_mid, 0, 0);
    if (!proc_mid && !thr_mid && !exit_mid) return 0;

    if (g_shield.vm) {
        lt_ntrace_msg("BIND_GATE_TGUARD_JVMTI");
        lt_tguard_bind_jvmti(transcenTI, g_shield.private_vtable_ready ? &g_shield.raw_private_vtable : *transcenTI, g_shield.vm);
    }
    lt_ntrace_msg("BIND_GATE_BIND_CALL");
    lt_tguard_bind_gate(mirror_ref, proc_mid, thr_mid, exit_mid);
    lt_ntrace_msg("BIND_GATE_DONE");
    return 1;
}

/* ===== 6-Dim Super-Lock Native KDF Probes ===== */

static uint64_t lt_rotl64(uint64_t x, unsigned int r) {
    return (x << r) | (x >> (64u - r));
}

static void lt_put_be32(uint8_t *dst, uint32_t v) {
    dst[0] = (uint8_t)((v >> 24) & 0xFFu);
    dst[1] = (uint8_t)((v >> 16) & 0xFFu);
    dst[2] = (uint8_t)((v >> 8) & 0xFFu);
    dst[3] = (uint8_t)(v & 0xFFu);
}

static void lt_put_be64(uint8_t *dst, uint64_t v) {
    dst[0] = (uint8_t)((v >> 56) & 0xFFu);
    dst[1] = (uint8_t)((v >> 48) & 0xFFu);
    dst[2] = (uint8_t)((v >> 40) & 0xFFu);
    dst[3] = (uint8_t)((v >> 32) & 0xFFu);
    dst[4] = (uint8_t)((v >> 24) & 0xFFu);
    dst[5] = (uint8_t)((v >> 16) & 0xFFu);
    dst[6] = (uint8_t)((v >> 8) & 0xFFu);
    dst[7] = (uint8_t)(v & 0xFFu);
}

typedef struct {
    volatile LONG step;
    volatile DWORD main_tid;
    volatile DWORD worker_tid;
    volatile uint64_t in_slot;
    volatile uint64_t out_slot;
} lt_pingpong_t;

static DWORD WINAPI lt_kdf_pingpong_worker(LPVOID arg) {
    lt_pingpong_t *pp = (lt_pingpong_t *)arg;
    ULONGLONG deadline = GetTickCount64() + 500ULL;
    while (InterlockedCompareExchange(&pp->step, 1, 1) != 1) {
        if (GetTickCount64() >= deadline) {
            return 0;
        }
        SwitchToThread();
    }
    {
        uint64_t mt = (uint64_t)pp->main_tid;
        uint64_t wt = (uint64_t)GetCurrentThreadId();
        uint64_t seed = pp->in_slot ^ mt;
        int64_t diff = (int64_t)(wt ^ mt);
        uint64_t mask = (uint64_t)((diff | -diff) >> 63);
        uint64_t mixed = (lt_rotl64(seed * 0x9E3779B97F4A7C15ULL, 27u) ^ 0xBF58476D1CE4E5B9ULL) & mask;
        pp->worker_tid = (DWORD)wt;
        pp->out_slot = mixed ^ wt;
        MemoryBarrier();
        InterlockedExchange(&pp->step, 2);
    }
    return 0;
}

static uint64_t lt_run_native_thread_pingpong(void) {
    lt_pingpong_t pp;
    HANDLE th;
    memset(&pp, 0, sizeof(pp));
    pp.in_slot = 0xDEAD0001DEAD0001ULL;
    pp.out_slot = 0xDEAD0002DEAD0002ULL;
    th = lt_vm_create_thread(lt_kdf_pingpong_worker, &pp, 0, NULL);
    if (th) {
        DWORD mt = GetCurrentThreadId();
        ULONGLONG deadline = GetTickCount64() + 500ULL;
        pp.main_tid = mt;
        pp.in_slot = 0x5A93E1C47B28D60FULL ^ (uint64_t)mt;
        MemoryBarrier();
        InterlockedExchange(&pp.step, 1);
        while (InterlockedCompareExchange(&pp.step, 2, 2) != 2) {
            if (GetTickCount64() >= deadline) {
                break;
            }
            SwitchToThread();
        }
        WaitForSingleObject(th, 50);
        CloseHandle(th);
    }
    return pp.out_slot ^ (uint64_t)pp.worker_tid;
}

static int lt_wstr_contains_ci(const wchar_t *hay, size_t hayLen, const char *needle) {
    size_t nLen = strlen(needle);
    size_t i, j;
    if (!hay || nLen == 0 || hayLen < nLen) return 0;
    for (i = 0; i + nLen <= hayLen; ++i) {
        int match = 1;
        for (j = 0; j < nLen; ++j) {
            wchar_t wc = hay[i + j];
            char c = (wc >= L'A' && wc <= L'Z') ? (char)(wc + 32) : (wc < 128 ? (char)wc : 0);
            char nc = needle[j];
            if (nc >= 'A' && nc <= 'Z') nc = (char)(nc + 32);
            if (c != nc) {
                match = 0;
                break;
            }
        }
        if (match) return 1;
    }
    return 0;
}

static int lt_wenv_key_nonempty(const wchar_t *entry, size_t len, const char *key) {
    size_t kLen = strlen(key);
    size_t j;
    if (len <= kLen + 1) return 0;
    for (j = 0; j < kLen; ++j) {
        wchar_t wc = entry[j];
        char c = (wc >= L'A' && wc <= L'Z') ? (char)(wc + 32) : (wc < 128 ? (char)wc : 0);
        char kc = key[j];
        if (kc >= 'A' && kc <= 'Z') kc = (char)(kc + 32);
        if (c != kc) return 0;
    }
    if (entry[kLen] != L'=') return 0;
    for (j = kLen + 1; j < len; ++j) {
        if (entry[j] != L' ' && entry[j] != L'\t') return 1;
    }
    return 0;
}

static uint32_t lt_scan_peb_static_agents(const uint8_t *peb) {
    static const char *const kBadCmd[] = {
        "-agentlib", "-xrunjdwp", "-xdebug", "-xx:+printassembly"
    };
    static const char *const kBadEnv[] = {
        "JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "IBM_JAVA_OPTIONS"
    };
    uint32_t hits = 0;
    const uint8_t *params;
    if (!peb || !lt_mem_readable(peb, 0xC8)) return 1u;
    params = *(const uint8_t *const *)(peb + 0x20);
    if (!params || !lt_mem_readable(params, 0x88)) return 1u;
    {
        uint16_t cmdBytes = *(const uint16_t *)(params + 0x70);
        const wchar_t *cmdBuf = *(const wchar_t *const *)(params + 0x78);
        size_t cmdChars = (size_t)(cmdBytes / sizeof(wchar_t));
        if (cmdBuf && cmdChars > 0 && cmdChars < 65536 && lt_mem_readable(cmdBuf, cmdBytes)) {
            size_t k;
            for (k = 0; k < sizeof(kBadCmd) / sizeof(kBadCmd[0]); ++k) {
                if (lt_wstr_contains_ci(cmdBuf, cmdChars, kBadCmd[k])) {
                    hits++;
                }
            }
        }
    }
    {
        const wchar_t *envPtr = *(const wchar_t *const *)(params + 0x80);
        if (envPtr && lt_mem_readable(envPtr, 4)) {
            size_t totalChars = 0;
            while (totalChars < 262144 && lt_mem_readable(envPtr, 2) && *envPtr != L'\0') {
                size_t len = 0;
                while (len < 32768 && lt_mem_readable(envPtr + len, 2) && envPtr[len] != L'\0') {
                    len++;
                }
                {
                    size_t k;
                    for (k = 0; k < sizeof(kBadEnv) / sizeof(kBadEnv[0]); ++k) {
                        if (lt_wenv_key_nonempty(envPtr, len, kBadEnv[k])) {
                            hits++;
                        }
                    }
                }
                envPtr += len + 1;
                totalChars += len + 1;
            }
        }
    }
    return hits;
}

typedef LONG (NTAPI *pfn_NtQueryInformationProcess)(
        HANDLE, ULONG, PVOID, ULONG, PULONG);

static void lt_spawn_fastfail_debugger_guard(void);

static uint32_t lt_collect_antidebug_flags(const uint8_t *peb) {
    uint32_t flags = 0;
    if (!peb || !lt_mem_readable(peb, 0xC8)) {
        return 0xFFu;
    }
    if (peb[0x02] != 0) flags |= 1u;
    if ((*(const uint32_t *)(peb + 0xBC) & 0x70u) != 0) flags |= 2u;
    {
        ULONG_PTR dbgPort = 0;
        if (lt_vm_query_info_process(GetCurrentProcess(), 7, &dbgPort, sizeof(dbgPort), NULL) == 0
                && dbgPort != 0
                && !lt_is_own_dbg_guard_alive()) {
            flags |= 4u;
        }
    }
    {
        CONTEXT ctx;
        memset(&ctx, 0, sizeof(ctx));
        ctx.ContextFlags = CONTEXT_DEBUG_REGISTERS;
        if (GetThreadContext(GetCurrentThread(), &ctx)) {
            if ((ctx.Dr0 | ctx.Dr1 | ctx.Dr2 | ctx.Dr3) != 0) {
                flags |= 8u;
            }
        }
    }
    flags |= lt_collect_caocao_flags(peb);
    return flags;
}

static uint8_t g_cached_text_hash[32];
static volatile LONG g_cached_text_hash_ready = 0;

static void lt_hash_self_dll_text(uintptr_t selfBase, uint8_t outSha256[32]) {
    if (InterlockedCompareExchange(&g_cached_text_hash_ready, 0, 0) == 1) {
        memcpy(outSha256, g_cached_text_hash, 32);
        return;
    }
    memset(outSha256, 0xA5, 32);
    if (!selfBase || !lt_mem_readable((const void *)selfBase, sizeof(IMAGE_DOS_HEADER))) return;
    {
        const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)selfBase;
        const IMAGE_NT_HEADERS64 *nt;
        const IMAGE_SECTION_HEADER *sec;
        const IMAGE_SECTION_HEADER *textSec = NULL;
        WORD i;
        if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew < 0x40 || dos->e_lfanew > 0x1000) return;
        nt = (const IMAGE_NT_HEADERS64 *)(selfBase + (uintptr_t)dos->e_lfanew);
        if (!lt_mem_readable(nt, sizeof(IMAGE_NT_HEADERS64)) || nt->Signature != IMAGE_NT_SIGNATURE) return;
        sec = IMAGE_FIRST_SECTION(nt);
        for (i = 0; i < nt->FileHeader.NumberOfSections; ++i) {
            if (!lt_mem_readable(&sec[i], sizeof(IMAGE_SECTION_HEADER))) return;
            if (memcmp(sec[i].Name, ".text\0\0\0", 8) == 0) {
                textSec = &sec[i];
                break;
            }
        }
        if (!textSec) return;
        {
            uint32_t textRva = textSec->VirtualAddress;
            size_t hashLen = textSec->Misc.VirtualSize < textSec->SizeOfRawData
                    ? (size_t)textSec->Misc.VirtualSize : (size_t)textSec->SizeOfRawData;
            MEMORY_BASIC_INFORMATION mbi;
            uint8_t *copyBuf;
            int64_t delta;
            if (hashLen < 64 || hashLen > 16 * 1024 * 1024) return;
            if (!lt_vm_query((LPCVOID)(selfBase + textRva), &mbi, sizeof(mbi))) return;
            if (mbi.State != MEM_COMMIT) return;
            if (!(mbi.Protect & (PAGE_EXECUTE | PAGE_EXECUTE_READ | PAGE_EXECUTE_READWRITE | PAGE_EXECUTE_WRITECOPY))) return;
            copyBuf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, hashLen);
            if (!copyBuf) return;
            memcpy(copyBuf, (const void *)(selfBase + textRva), hashLen);
            delta = (int64_t)selfBase - (int64_t)nt->OptionalHeader.ImageBase;
            if (delta != 0) {
                IMAGE_DATA_DIRECTORY relDir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_BASERELOC];
                if (relDir.VirtualAddress != 0 && relDir.Size >= sizeof(IMAGE_BASE_RELOCATION)) {
                    uintptr_t off = selfBase + relDir.VirtualAddress;
                    uintptr_t end = off + relDir.Size;
                    while (off + sizeof(IMAGE_BASE_RELOCATION) <= end) {
                        const IMAGE_BASE_RELOCATION *blk = (const IMAGE_BASE_RELOCATION *)off;
                        if (!lt_mem_readable(blk, sizeof(IMAGE_BASE_RELOCATION))) break;
                        if (blk->SizeOfBlock < sizeof(IMAGE_BASE_RELOCATION) || off + blk->SizeOfBlock > end) break;
                        {
                            size_t count = (blk->SizeOfBlock - sizeof(IMAGE_BASE_RELOCATION)) / sizeof(uint16_t);
                            const uint16_t *entries = (const uint16_t *)(off + sizeof(IMAGE_BASE_RELOCATION));
                            size_t k;
                            for (k = 0; k < count; ++k) {
                                uint16_t e = entries[k];
                                uint16_t type = (uint16_t)(e >> 12);
                                uint32_t rva = blk->VirtualAddress + (uint32_t)(e & 0x0FFFu);
                                if (type == IMAGE_REL_BASED_DIR64 && rva >= textRva && (size_t)(rva - textRva) + 8 <= hashLen) {
                                    uint64_t curVal = 0;
                                    memcpy(&curVal, copyBuf + (rva - textRva), 8);
                                    curVal = (uint64_t)((int64_t)curVal - delta);
                                    memcpy(copyBuf + (rva - textRva), &curVal, 8);
                                } else if (type == IMAGE_REL_BASED_HIGHLOW && rva >= textRva && (size_t)(rva - textRva) + 4 <= hashLen) {
                                    uint32_t curVal = 0;
                                    memcpy(&curVal, copyBuf + (rva - textRva), 4);
                                    curVal = (uint32_t)((int32_t)curVal - (int32_t)delta);
                                    memcpy(copyBuf + (rva - textRva), &curVal, 4);
                                }
                            }
                        }
                        off += blk->SizeOfBlock;
                    }
                }
            }
            {
                BCRYPT_ALG_HANDLE hAlg = NULL;
                BCRYPT_HASH_HANDLE hHash = NULL;
                if (BCryptOpenAlgorithmProvider(&hAlg, BCRYPT_SHA256_ALGORITHM, NULL, 0) >= 0) {
                    if (BCryptCreateHash(hAlg, &hHash, NULL, 0, NULL, 0, 0) >= 0) {
                        if (BCryptHashData(hHash, copyBuf, (ULONG)hashLen, 0) >= 0) {
                            BCryptFinishHash(hHash, outSha256, 32, 0);
                        }
                        BCryptDestroyHash(hHash);
                    }
                    BCryptCloseAlgorithmProvider(hAlg, 0);
                }
            }
            SecureZeroMemory(copyBuf, hashLen);
            HeapFree(GetProcessHeap(), 0, copyBuf);
        }
    }
}

typedef NTSTATUS (WINAPI *pfn_LtNtQuerySystemInformation)(ULONG, PVOID, ULONG, PULONG);
typedef struct {
    BOOLEAN SecureBootEnabled;
    BOOLEAN SecureBootCapable;
} LT_SYSTEM_SECUREBOOT_INFO;

static uint32_t lt_check_secure_boot_disabled(void) {
    int ntOk = 0;
    int ntEnabled = 0;
    {
        LT_SYSTEM_SECUREBOOT_INFO info;
        ULONG retLen = 0;
        memset(&info, 0, sizeof(info));
        if (lt_vm_query_system_info(145u, &info, (ULONG)sizeof(info), &retLen) == 0) {
            ntOk = 1;
            ntEnabled = info.SecureBootEnabled ? 1 : 0;
        }
    }
    int regOk = 0;
    int regEnabled = 0;
    {
        HKEY hKey = NULL;
        if (RegOpenKeyExA(HKEY_LOCAL_MACHINE,
                "SYSTEM\\CurrentControlSet\\Control\\SecureBoot\\State",
                0, KEY_READ, &hKey) == ERROR_SUCCESS && hKey) {
            DWORD val = 0;
            DWORD type = 0;
            DWORD sz = sizeof(val);
            if (RegQueryValueExA(hKey, "UEFISecureBootEnabled", NULL, &type, (LPBYTE)&val, &sz) == ERROR_SUCCESS
                    && type == REG_DWORD) {
                regOk = 1;
                regEnabled = (val == 1u) ? 1 : 0;
            }
            RegCloseKey(hKey);
        }
    }
    if (ntOk) {
        if (!ntEnabled) return 0x00010000u;
        if (regOk && !regEnabled) return 0x00020000u;
        return 0u;
    }
    if (regOk && regEnabled) {
        return 0u;
    }
    return 0x00010000u;
}

static int64_t n_collectSuperLockData(uintptr_t mappedBaseArg, uint8_t *outBuf) {
    uint64_t jvmBase = 0, jvmSize = 0;
    uint64_t nativePong = 0;
    uint8_t textHash[32];
    uint32_t staticAgentHits = 0;
    uint32_t dbgFlags = 0;
    const uint8_t *peb = (const uint8_t *)__readgsqword(0x60);
    if (!outBuf) return 0;

    memset(outBuf, 0, 64);
    if (g_shield.disk_jvm.base && g_shield.disk_jvm.image_size) {
        jvmBase = (uint64_t)g_shield.disk_jvm.base;
        jvmSize = (uint64_t)g_shield.disk_jvm.image_size;
    } else {
        HMODULE hJvm = GetModuleHandleA("jvm.dll");
        if (hJvm && lt_mem_readable(hJvm, sizeof(IMAGE_DOS_HEADER))) {
            const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)hJvm;
            const IMAGE_NT_HEADERS64 *nt = (const IMAGE_NT_HEADERS64 *)((const uint8_t *)hJvm + dos->e_lfanew);
            if (lt_mem_readable(nt, sizeof(IMAGE_NT_HEADERS64)) && nt->Signature == IMAGE_NT_SIGNATURE) {
                jvmBase = (uint64_t)(uintptr_t)hJvm;
                jvmSize = (uint64_t)nt->OptionalHeader.SizeOfImage;
            }
        }
    }

    nativePong = lt_run_native_thread_pingpong();
    lt_hash_self_dll_text(g_self_module ? (uintptr_t)g_self_module : mappedBaseArg, textHash);
    staticAgentHits = lt_scan_peb_static_agents(peb);
    dbgFlags = lt_collect_antidebug_flags(peb) | lt_check_secure_boot_disabled();
    /* Attach our fastfail debugger guard AFTER all anti-debug probes complete
       and BEFORE sealing the 0-ACE Process DACL (zero weakening of SuperLockKey). */
    lt_spawn_fastfail_debugger_guard();
    if (!lt_seal_process_dacl()) {
        dbgFlags |= 0x40u;
    }

    lt_put_be64(outBuf + 0, jvmBase);
    lt_put_be64(outBuf + 8, jvmSize);
    lt_put_be64(outBuf + 16, nativePong);
    if (InterlockedCompareExchange(&g_cached_text_hash_ready, 0, 0) == 0) {
        int allA5 = 1;
        for (int i = 0; i < 32; i++) {
            if (textHash[i] != 0xA5) { allA5 = 0; break; }
        }
        if (!allA5) {
            memcpy(g_cached_text_hash, textHash, 32);
            InterlockedExchange(&g_cached_text_hash_ready, 1);
        }
    }
    memcpy(outBuf + 24, textHash, 32);
    lt_put_be32(outBuf + 56, staticAgentHits);
    lt_put_be32(outBuf + 60, dbgFlags);
    return 64;
}

typedef struct {
    const char    *name;
    const uint8_t *bytes;
    int32_t        bytes_len;
    int32_t        flags;
} lt_hidden_def_t;

typedef lt_ref (LT_CALL *pfn_JVM_LookupDefineClass)(
    void *opaque_env,
    lt_ref lookup_class,
    const char *name,
    const uint8_t *buf,
    int32_t len,
    lt_ref pd,
    uint8_t initialize,
    int32_t flags,
    lt_ref class_data);

typedef lt_ref (LT_CALL *pfn_JVM_DefineClassWithSource)(
    void *opaque_env,
    const char *name,
    lt_ref loader,
    const uint8_t *buf,
    int32_t len,
    lt_ref pd,
    const char *source);

typedef struct {
    const lt_redef_req_t *reqs;
    int32_t               count;
    int32_t               suppress_mode;
} lt_batch_redef_t;

typedef struct {
    const uint64_t *klass_ptrs;
    int32_t         count;
    int32_t         suppress_mode;
} lt_batch_retrans_t;

static volatile LONG64 g_next_tag = 0x4C54000000000001LL;

static const struct jvmtiInterface_1_ *lt_tag_api(jvmtiEnv **out_ti) {
    jvmtiEnv *ti = transcenTI ? transcenTI : g_shield.own_ti;
    const struct jvmtiInterface_1_ *api;
    if (!ti) {
        lt_install_shield(NULL, &transcenTI);
        transcenEnsureCapabilities();
        ti = transcenTI ? transcenTI : g_shield.own_ti;
    }
    if (!ti) return NULL;
    if (out_ti) *out_ti = ti;
    api = g_shield.private_vtable_ready ? &g_shield.raw_private_vtable : *ti;
    if ((!g_tguard.ti || !g_tguard.vm) && ti && api) {
        lt_tguard_bind_jvmti(ti, api, g_shield.vm);
    }
    return api;
}

static uint64_t lt_tag_of(lt_ref obj, int create_if_absent) {
    jvmtiEnv *ti = NULL;
    const struct jvmtiInterface_1_ *api;
    lt_i64 tag = 0;
    jvmtiError err;
    if (!obj) return 0;
    api = lt_tag_api(&ti);
    if (!api || !api->GetTag || !api->SetTag) return 0;
    err = api->GetTag(ti, obj, &tag);
    if (err != JVMTI_ERROR_NONE) {
        lt_fast_heal_own_ti(ti);
        transcenEnsureCapabilities();
        err = api->GetTag(ti, obj, &tag);
        if (err != JVMTI_ERROR_NONE) return 0;
    }
    if (tag != 0) return (uint64_t)tag;
    if (!create_if_absent) return 0;
    tag = (lt_i64)InterlockedIncrement64(&g_next_tag);
    if (tag == 0) tag = (lt_i64)InterlockedIncrement64(&g_next_tag);
    if (api->SetTag(ti, obj, tag) != JVMTI_ERROR_NONE) return 0;
    return (uint64_t)tag;
}

static int64_t LT_CALL lt_native_j(
        void *opaque_env, lt_ref opaque_cls, int32_t op, lt_ref a0, lt_ref a1, int64_t j0, int64_t j1) {
    uint64_t eid, wid;
    (void)opaque_cls;
    switch (op) {
        case 12:
            if (!a0) return 0;
            eid = lt_tag_of(a0, 1);
            if (!eid) return -21;
            return n_create(eid, j0 != 0);
        case 13:
            eid = lt_tag_of(a0, 0);
            if (!eid) return 0;
            return n_activate(eid);
        case 14:
            eid = lt_tag_of(a0, 0);
            return eid ? n_activated(eid) : 0;
        case 15:
            if (!a0) return 0;
            eid = lt_tag_of(a0, 1);
            if (!eid) return 0;
            wid = a1 ? lt_tag_of(a1, 1) : 0;
            n_anchor(eid, wid);
            return n_isAnchored(eid);
        case 16:
            eid = lt_tag_of(a0, 0);
            if (eid) n_dismiss(eid);
            return 1;
        case 17:
            eid = lt_tag_of(a0, 0);
            if (eid) n_releaseEntity(eid);
            return 1;
        case 18:
            wid = lt_tag_of(a0, 0);
            if (wid) n_releaseWorld(wid);
            return 1;
        case 19:
            eid = lt_tag_of(a0, 0);
            return eid ? n_isAnchored(eid) : 0;
        case 20:
            eid = lt_tag_of(a0, 0);
            return eid ? n_isDismissed(eid) : 0;
        case 21:
            eid = lt_tag_of(a0, 0);
            return eid ? n_isProtected(eid) : 0;
        case 22:
            eid = lt_tag_of(a0, 0);
            return eid ? n_read(eid) : 300;
        case 23:
            eid = lt_tag_of(a0, 0);
            return eid ? n_consume(eid, (uint32_t)(uint64_t)j0) : 0;
        case 24:
            eid = lt_tag_of(a0, 0);
            return eid ? n_mirror(eid, (int)j0) : 1;
        case 25:
            eid = lt_tag_of(a0, 0);
            if (!eid) return 0;
            return n_save(eid, (uint8_t *)(uintptr_t)(uint64_t)j0, (size_t)(uint64_t)j1);
        case 26:
            eid = lt_tag_of(a0, 0);
            if (!eid) return 0;
            return n_restore(eid, (const uint8_t *)(uintptr_t)(uint64_t)j0, (size_t)(uint64_t)j1);
        case 30:
            return lt_jvmti_is_modifiable(a0);
        case 31:
            return lt_jvmti_redefine_one(a0, (const lt_redef_req_t *)(uintptr_t)(uint64_t)j0);
        case 32:
            return lt_jvmti_retransform_one(a0, (uint64_t)j0);
        case 34: {
            const lt_batch_redef_t *req = (const lt_batch_redef_t *)(uintptr_t)(uint64_t)j0;
            if (!req) return 0;
            return lt_jvmti_redefine_batch_array(opaque_env, a0, req->reqs, req->count, req->suppress_mode);
        }
        case 35: {
            const lt_batch_retrans_t *req = (const lt_batch_retrans_t *)(uintptr_t)(uint64_t)j0;
            if (!req) return 0;
            return lt_jvmti_retransform_batch_array(opaque_env, a0, req->klass_ptrs, req->count, req->suppress_mode);
        }
        case 36:
            return lt_jvmti_fill_loaded_classes(opaque_env, a0, (int32_t)j0);
        case 42:
            return lt_jvmti_fill_all_threads(opaque_env, a0, (int32_t)j0);
        case 37:
            return (int64_t)lt_get_last_err();
        case 38: {
            /* Pure-C jvm.dll!JVM_DefineClassWithSource with clean-disk anti-hook verify */
            const lt_boot_def_t *def = (const lt_boot_def_t *)(uintptr_t)(uint64_t)j0;
            pfn_JVM_DefineClassWithSource fn;
            lt_ref defined;
            if (!opaque_env || !def || !def->name || !def->bytes || def->len < 8) return 0;
            lt_ntrace_kv_s("DEF_BOOT_ENTER", "name", def->name, "len", (int64_t)def->len, 0, 0);
            fn = (pfn_JVM_DefineClassWithSource)g_shield.cloned_define_class_with_source;
            if (!fn) {
                fn = (pfn_JVM_DefineClassWithSource)transcenResolveCleanJvmExport("JVM_DefineClassWithSource", 32);
            }
            if (!fn) { lt_ntrace_msg("DEF_BOOT_NO_FN"); return 0; }
            defined = fn(opaque_env, def->name, NULL, def->bytes, def->len, NULL, "jvm");
            if (lt_mem_readable(opaque_env, sizeof(void *))) {
                const struct lt_rt_table_ *rt = *(const struct lt_rt_table_ *const *)opaque_env;
                if (rt && rt->ExceptionCheck && rt->ExceptionCheck(opaque_env)) {
                    if (rt->ExceptionClear) rt->ExceptionClear(opaque_env);
                    lt_ntrace_kv_s("DEF_BOOT_EX", "name", def->name, 0, 0, 0, 0);
                    return 0;
                }
            }
            lt_ntrace_kv_s("DEF_BOOT_EXIT", "name", def->name, "ok", (int64_t)(defined != NULL ? 1 : 0), 0, 0);
            return defined != NULL ? 1 : 0;
        }
        case 39:
            return lt_install_bare_cflh(
                    a0,
                    (uintptr_t)(uint64_t)j0,
                    (uintptr_t)((uint64_t)j1 & 0xFFFFFFFFULL),
                    (int)(((uint64_t)j1 >> 32) & 0xFFFFFFFFULL));
        case 40:
            return lt_bind_thread_gate_jvmti(a0, (uintptr_t)(uint64_t)j0, (uintptr_t)(uint64_t)j1);
        case 41:
            lt_ensure_cs();
            lt_install_shield(g_shield.vm, &transcenTI);
            transcenEnsureCapabilities();
            if (transcenTI) {
                lt_tguard_bind_jvmti(transcenTI, g_shield.private_vtable_ready ? &g_shield.raw_private_vtable : *transcenTI, g_shield.vm);
            }
            return transcenTI ? 1 : 0;
        case 44: {
            HWND hwnd = (HWND)(uintptr_t)(uint64_t)j0;
            uintptr_t victim_fn = (uintptr_t)(uint64_t)j1;
            if (victim_fn != 0) {
                return lt_dll_unhook_restore_victim_fn(victim_fn, hwnd);
            }
            {
                LONG_PTR cur, orig;
                if (!hwnd || !IsWindow(hwnd)) return -1;
                cur = GetWindowLongPtrW(hwnd, GWLP_WNDPROC);
                orig = GetClassLongPtrW(hwnd, GCLP_WNDPROC);
                lt_ntrace_kv_u("WNDPROC_CHECK", "cur", (uint64_t)cur, "orig", (uint64_t)orig, "diff", (uint64_t)(cur != orig ? 1 : 0));
                if (orig != 0 && cur != orig) {
                    SetWindowLongPtrW(hwnd, GWLP_WNDPROC, orig);
                    return 1;
                }
                return 0;
            }
        }
        case 45: {
            HWND hwnd = (HWND)(uintptr_t)(uint64_t)j0;
            if (!hwnd || !IsWindow(hwnd)) return 0;
            if (j1 != 0) {
                PostMessageW(hwnd, WM_KEYDOWN, (WPARAM)'W', (LPARAM)0x00110001);
            } else {
                PostMessageW(hwnd, WM_KEYUP, (WPARAM)'W', (LPARAM)0xC0110001);
            }
            return 1;
        }
        default:
            return 0;
    }
}

static lt_ref LT_CALL lt_native_o(
        void *opaque_env, lt_ref opaque_cls, int32_t op, lt_ref a0, lt_ref a1, lt_ref a2, int64_t j0, int64_t j1) {
    (void)opaque_cls;
    (void)j1;
    if (op == 1) {
        /* Single-pass fallback: fills Object[] a1 (cap=j0) with all anchored entities for world a0. */
        jvmtiEnv *ti = NULL;
        const struct jvmtiInterface_1_ *api = lt_tag_api(&ti);
        const struct lt_rt_table_ *rt;
        uint64_t wid = lt_tag_of(a0, 0);
        lt_i64 tags[64];
        lt_i32 ntags = 0;
        lt_i32 found = 0;
        lt_ref *objs = NULL;
        size_t i;
        if (!opaque_env || !a1 || !wid || !api || !api->GetObjectsWithTags || j0 <= 0) return NULL;
        if (!lt_mem_readable(opaque_env, sizeof(void *))) return NULL;
        rt = *(const struct lt_rt_table_ *const *)opaque_env;
        if (!rt || !rt->SetObjectArrayElement) return NULL;
        lt_ensure_cs();
        EnterCriticalSection(&transcenCS);
        for (i = 0; i < transcenCellCount && ntags < 64; ++i) {
            lt_vault_ro_heal_cell_locked(&transcenCells[i]);
            if (transcenCells[i].anchored && !transcenCells[i].dismissed
                    && transcenCells[i].world_id == wid && transcenCells[i].entity_id != 0) {
                tags[ntags++] = (lt_i64)transcenCells[i].entity_id;
            }
        }
        LeaveCriticalSection(&transcenCS);
        if (ntags <= 0) return NULL;
        if (api->GetObjectsWithTags(ti, ntags, tags, &found, &objs, NULL) == JVMTI_ERROR_NONE && objs) {
            lt_i32 lim = found;
            if ((int64_t)lim > j0) lim = (lt_i32)j0;
            for (lt_i32 k = 0; k < lim; ++k) {
                rt->SetObjectArrayElement(opaque_env, a1, k, objs[k]);
            }
            if (api->Deallocate) {
                api->Deallocate(ti, (unsigned char *)objs);
            }
            return a1;
        }
        return NULL;
    }
    if (op == 2) {
        /* Pure-C jvm.dll!JVM_LookupDefineClass with clean-disk anti-hook verify */
        const lt_hidden_def_t *def = (const lt_hidden_def_t *)(uintptr_t)(uint64_t)j0;
        pfn_JVM_LookupDefineClass fn;
        lt_ref defined;
        if (!opaque_env || !a0 || !def || !def->name || !def->bytes || def->bytes_len < 8) {
            return NULL;
        }
        fn = (pfn_JVM_LookupDefineClass)g_shield.cloned_lookup_define_class;
        if (!fn) {
            fn = (pfn_JVM_LookupDefineClass)transcenResolveCleanJvmExport("JVM_LookupDefineClass", 32);
        }
        if (!fn) return NULL;
        defined = fn(opaque_env, a0, def->name, def->bytes, def->bytes_len, a1, 1, def->flags, a2);
        if (lt_mem_readable(opaque_env, sizeof(void *))) {
            const struct lt_rt_table_ *rt = *(const struct lt_rt_table_ *const *)opaque_env;
            if (rt && rt->ExceptionCheck && rt->ExceptionCheck(opaque_env)) {
                if (rt->ExceptionClear) rt->ExceptionClear(opaque_env);
                return NULL;
            }
        }
        return defined;
    }
    return NULL;
}

typedef struct {
    volatile LONG state;    /* +0:  0=idle, 1=submitted, 2=done */
    int32_t       kind;     /* +4:  1=native_j, 2=native_o */
    int32_t       op;       /* +8 */
    volatile LONG tid;      /* +12: worker OS thread id */
    int64_t       j0;       /* +16 */
    int64_t       j1;       /* +24 */
    int64_t       ret_j;    /* +32 */
    HANDLE        ev_work;  /* +40 */
    HANDLE        thread;   /* +48 */
    volatile LONG sleeping; /* +56: 1 when parked in WaitForSingleObject */
    int32_t       _pad2;    /* +60 */
} lt_bridge_chan_t;

typedef struct {
    volatile LONG    ready_mask; /* +0: bit0=ch0 ready, bit1=ch1 ready */
    volatile LONG    init_err;   /* +4 */
    lt_ref           mirror_ref; /* +8 */
    lt_ref           carrier;    /* +16 */
    int64_t          _res[5];    /* +24..63 */
    lt_bridge_chan_t ch[2];      /* +64, +128 */
} lt_bridge_blk_t;

_Static_assert(sizeof(lt_bridge_chan_t) == 64, "lt_bridge_chan_t size");
_Static_assert(offsetof(lt_bridge_blk_t, ch) == 64, "lt_bridge_blk_t ch off");
_Static_assert(offsetof(lt_bridge_chan_t, tid) == 12, "lt_bridge_chan_t tid off");
_Static_assert(offsetof(lt_bridge_chan_t, j0) == 16, "lt_bridge_chan_t j0 off");
_Static_assert(offsetof(lt_bridge_chan_t, ret_j) == 32, "lt_bridge_chan_t ret_j off");

static lt_bridge_blk_t g_bridge_blk;
static volatile LONG g_bridge_started = 0;

static DWORD WINAPI lt_bridge_worker(LPVOID arg) {
    int idx = (int)(uintptr_t)arg;
    lt_bridge_chan_t *ch = &g_bridge_blk.ch[idx];
    lt_vm_t *vm;
    void *jni_env = NULL;
    const struct lt_rt_table_ *rt = NULL;
    lt_i32 rc;

    InterlockedExchange(&ch->tid, (LONG)GetCurrentThreadId());
    lt_protect_tid(GetCurrentThreadId());
    SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_ABOVE_NORMAL);

    vm = g_shield.vm;
    if (!vm || !*vm) {
        InterlockedExchange(&g_bridge_blk.init_err, -1);
        return 0;
    }
    rc = -1;
    if ((*vm)->AttachDaemon) {
        rc = (*vm)->AttachDaemon(vm, &jni_env, NULL);
    }
    if ((rc != LT_VM_OK || !jni_env) && (*vm)->AttachThread) {
        rc = (*vm)->AttachThread(vm, &jni_env, NULL);
    }
    if (rc != LT_VM_OK || !jni_env || !lt_mem_readable(jni_env, sizeof(void *))) {
        InterlockedExchange(&g_bridge_blk.init_err, -2);
        return 0;
    }
    rt = *(const struct lt_rt_table_ *const *)jni_env;
    if (!rt || !rt->GetStaticFieldID || !rt->GetStaticObjectField || !rt->NewGlobalRef
            || !rt->GetObjectArrayElement || !rt->SetObjectArrayElement) {
        InterlockedExchange(&g_bridge_blk.init_err, -3);
        return 0;
    }

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    if (!g_bridge_blk.carrier && g_bridge_blk.mirror_ref) {
        void *fid = rt->GetStaticFieldID(jni_env, g_bridge_blk.mirror_ref, "DIRECT_SLOTS", "[Ljava/lang/Object;");
        if (fid) {
            lt_ref local_arr = rt->GetStaticObjectField(jni_env, g_bridge_blk.mirror_ref, fid);
            if (local_arr) {
                g_bridge_blk.carrier = rt->NewGlobalRef(jni_env, local_arr);
            }
        }
        if (rt->ExceptionCheck && rt->ExceptionCheck(jni_env)) {
            if (rt->ExceptionClear) rt->ExceptionClear(jni_env);
        }
    }
    LeaveCriticalSection(&transcenCS);

    if (!g_bridge_blk.carrier) {
        InterlockedExchange(&g_bridge_blk.init_err, -4);
        return 0;
    }

    InterlockedOr(&g_bridge_blk.ready_mask, (LONG)(1 << idx));

    for (;;) {
        if (InterlockedCompareExchange(&ch->state, 1, 1) != 1) {
            int spin = 0;
            while (spin < 4096 && InterlockedCompareExchange(&ch->state, 1, 1) != 1) {
                YieldProcessor();
                spin++;
            }
            if (InterlockedCompareExchange(&ch->state, 1, 1) != 1) {
                InterlockedExchange(&ch->sleeping, 1);
                MemoryBarrier();
                if (InterlockedCompareExchange(&ch->state, 1, 1) != 1) {
                    WaitForSingleObject(ch->ev_work, 25);
                }
                InterlockedExchange(&ch->sleeping, 0);
                if (InterlockedCompareExchange(&ch->state, 1, 1) != 1) {
                    continue;
                }
            }
        }
        {
            int base = idx * 4;
            lt_ref carrier = g_bridge_blk.carrier;
            lt_ref a0 = NULL, a1 = NULL, a2 = NULL;
            if (rt->PushLocalFrame) {
                rt->PushLocalFrame(jni_env, 32);
            }
            a0 = rt->GetObjectArrayElement(jni_env, carrier, base + 0);
            a1 = rt->GetObjectArrayElement(jni_env, carrier, base + 1);
            if (ch->kind == 2) {
                a2 = rt->GetObjectArrayElement(jni_env, carrier, base + 2);
                lt_ntrace_kv_u("BRIDGE_O_BEGIN", "idx", (uint64_t)idx, "op", (uint64_t)ch->op, "j0", (uint64_t)ch->j0);
                lt_ref res = lt_native_o(jni_env, g_bridge_blk.mirror_ref, ch->op, a0, a1, a2, ch->j0, ch->j1);
                rt->SetObjectArrayElement(jni_env, carrier, base + 3, res);
                ch->ret_j = (res != NULL) ? 1 : 0;
                lt_ntrace_kv_u("BRIDGE_O_END", "idx", (uint64_t)idx, "op", (uint64_t)ch->op, "ok", (uint64_t)ch->ret_j);
            } else {
                lt_ntrace_kv_u("BRIDGE_J_BEGIN", "idx", (uint64_t)idx, "op", (uint64_t)ch->op, "j0", (uint64_t)ch->j0);
                ch->ret_j = lt_native_j(jni_env, g_bridge_blk.mirror_ref, ch->op, a0, a1, ch->j0, ch->j1);
                lt_ntrace_kv_u("BRIDGE_J_END", "idx", (uint64_t)idx, "op", (uint64_t)ch->op, "rc", (uint64_t)ch->ret_j);
            }
            if (rt->ExceptionCheck && rt->ExceptionCheck(jni_env)) {
                if (rt->ExceptionClear) rt->ExceptionClear(jni_env);
            }
            if (rt->PopLocalFrame) {
                rt->PopLocalFrame(jni_env, NULL);
            }
            MemoryBarrier();
            InterlockedExchange(&ch->state, 2);
        }
    }
    return 0;
}

static int64_t lt_bridge_start(uintptr_t boot2_klass, uintptr_t mirror_off) {
    lt_ref mirror_ref;
    if (boot2_klass < 0x10000ULL || mirror_off == 0) return 0;
    if (!lt_mem_readable((const void *)(boot2_klass + mirror_off), sizeof(void *))) return 0;
    mirror_ref = *(lt_ref *)(boot2_klass + mirror_off);
    if (!mirror_ref) return 0;

    lt_ensure_cs();
    if (!g_shield.vm) {
        if (!g_shield.disk_jvm.mapped) {
            lt_load_disk_jvm_image(&g_shield.disk_jvm);
        }
        if (g_shield.disk_jvm.mapped) {
            g_shield.vm = lt_find_real_main_vm(&g_shield.disk_jvm);
        }
    }
    if (InterlockedCompareExchange(&g_bridge_started, 1, 0) == 0) {
        int started_ok = 1;
        memset(&g_bridge_blk, 0, sizeof(g_bridge_blk));
        g_bridge_blk.mirror_ref = mirror_ref;
        for (int i = 0; i < 2; ++i) {
            g_bridge_blk.ch[i].ev_work = CreateEventW(NULL, FALSE, FALSE, NULL);
            if (!g_bridge_blk.ch[i].ev_work) {
                started_ok = 0;
                break;
            }
            g_bridge_blk.ch[i].thread = lt_vm_create_thread(
                    lt_bridge_worker, (LPVOID)(uintptr_t)i, 0, NULL);
            if (!g_bridge_blk.ch[i].thread) {
                started_ok = 0;
                break;
            }
        }
        if (!started_ok) {
            InterlockedCompareExchange(&g_bridge_blk.init_err, -5, 0);
        }
    }
    return (int64_t)(uintptr_t)&g_bridge_blk;
}

static int64_t lt_bridge_signal(int64_t ch_idx) {
    if (ch_idx < 0 || ch_idx >= 2) return 0;
    if (!g_bridge_blk.ch[ch_idx].ev_work) return 0;
    SetEvent(g_bridge_blk.ch[ch_idx].ev_work);
    return 1;
}

static void lt_register_self_image_sections(uintptr_t base) {
    const IMAGE_DOS_HEADER *dos;
    const IMAGE_NT_HEADERS64 *nt;
    const IMAGE_SECTION_HEADER *sec;
    WORD i;
    if (base < 0x10000ULL || !lt_mem_readable((const void *)base, sizeof(IMAGE_DOS_HEADER))) return;
    dos = (const IMAGE_DOS_HEADER *)base;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew <= 0 || dos->e_lfanew > 0x1000) return;
    if (!lt_mem_readable((const void *)(base + (size_t)dos->e_lfanew), sizeof(IMAGE_NT_HEADERS64))) return;
    nt = (const IMAGE_NT_HEADERS64 *)(base + (size_t)dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return;
    g_tguard.self_base = base;
    g_tguard.self_size = (size_t)nt->OptionalHeader.SizeOfImage;
    lt_tguard_seal_self_bounds(base, (size_t)nt->OptionalHeader.SizeOfImage, g_self_module);
    sec = IMAGE_FIRST_SECTION(nt);
    for (i = 0; i < nt->FileHeader.NumberOfSections; ++i) {
        DWORD chars = sec[i].Characteristics;
        size_t sz = sec[i].Misc.VirtualSize > sec[i].SizeOfRawData
                ? (size_t)sec[i].Misc.VirtualSize : (size_t)sec[i].SizeOfRawData;
        if (sz == 0) continue;
        if ((chars & IMAGE_SCN_MEM_WRITE) == 0) {
            DWORD want = (chars & IMAGE_SCN_MEM_EXECUTE) ? PAGE_EXECUTE_READ : PAGE_READONLY;
            uintptr_t secBase = base + (uintptr_t)sec[i].VirtualAddress;
            lt_register_protected_range(secBase, sz, want);
            if (memcmp(sec[i].Name, ".text\0\0\0", 8) == 0) {
                size_t textLen = sec[i].Misc.VirtualSize < sec[i].SizeOfRawData
                        ? (size_t)sec[i].Misc.VirtualSize : (size_t)sec[i].SizeOfRawData;
                if (textLen >= 64) {
                    lt_capture_self_text_golden(secBase, textLen);
                }
            }
        }
    }
}

static void lt_append_dec_u32_w(wchar_t *dst, size_t cap, size_t *pos, DWORD v) {
    wchar_t tmp[16];
    size_t n = 0;
    if (v == 0) {
        tmp[n++] = L'0';
    } else {
        while (v > 0 && n < 16) {
            tmp[n++] = (wchar_t)(L'0' + (v % 10u));
            v /= 10u;
        }
    }
    while (n > 0 && *pos + 1 < cap) {
        dst[(*pos)++] = tmp[--n];
    }
    if (*pos < cap) dst[*pos] = L'\0';
}

static void lt_append_wstr_local(wchar_t *dst, size_t cap, size_t *pos, const wchar_t *s) {
    while (*s && *pos + 1 < cap) {
        dst[(*pos)++] = *s++;
    }
    if (*pos < cap) dst[*pos] = L'\0';
}

static void lt_cleanup_stale_dbg_guards(const wchar_t *tmpDir) {
    wchar_t pattern[640];
    size_t pos = 0;
    WIN32_FIND_DATAW fd;
    HANDLE hFind;
    lt_append_wstr_local(pattern, 640, &pos, tmpDir);
    lt_append_wstr_local(pattern, 640, &pos, L"ltdg_111_*.exe");
    hFind = FindFirstFileW(pattern, &fd);
    if (hFind == INVALID_HANDLE_VALUE) return;
    do {
        if ((fd.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY) == 0) {
            wchar_t full[640];
            size_t fp = 0;
            lt_append_wstr_local(full, 640, &fp, tmpDir);
            lt_append_wstr_local(full, 640, &fp, fd.cFileName);
            DeleteFileW(full);
        }
    } while (FindNextFileW(hFind, &fd));
    FindClose(hFind);
}

#define LT_DBG_IPC_MAGIC 0x4C54495043313131ULL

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

static void lt_append_dec_u64_w(wchar_t *dst, size_t cap, size_t *pos, uint64_t v) {
    wchar_t tmp[24];
    size_t n = 0;
    if (v == 0) {
        tmp[n++] = L'0';
    } else {
        while (v > 0 && n < 24) {
            tmp[n++] = (wchar_t)(L'0' + (v % 10ULL));
            v /= 10ULL;
        }
    }
    while (n > 0 && *pos + 1 < cap) {
        dst[(*pos)++] = tmp[--n];
    }
    if (*pos < cap) dst[*pos] = L'\0';
}

static volatile LONG g_dbg_guard_spawned = 0;

static void lt_spawn_fastfail_debugger_guard(void) {
    wchar_t tmpDir[512];
    wchar_t exePath[640];
    wchar_t evtName[128];
    wchar_t cmdLine[768];
    DWORD tlen;
    size_t pos;
    HANDLE hEvt = NULL;
    HANDLE hMap = NULL;
    SECURITY_ATTRIBUTES saInherit;
    STARTUPINFOEXW siex;
    PROCESS_INFORMATION pi;
    LPPROC_THREAD_ATTRIBUTE_LIST attrList = NULL;
    SIZE_T attrSize = 0;
    uint64_t fastfailMagic = 0;
    uintptr_t sealedProtTidsAddr = 0;

    if (g_dbg_guard_blob_len < 1024u) return;
    if (InterlockedCompareExchange(&g_dbg_guard_spawned, 1, 0) != 0) return;
    if (IsDebuggerPresent()) return;

    tlen = GetTempPathW(500, tmpDir);
    if (tlen == 0 || tlen >= 500) return;
    lt_cleanup_stale_dbg_guards(tmpDir);

    pos = 0;
    lt_append_wstr_local(exePath, 640, &pos, tmpDir);
    lt_append_wstr_local(exePath, 640, &pos, L"ltdg_111_");
    lt_append_dec_u32_w(exePath, 640, &pos, GetCurrentProcessId());
    lt_append_wstr_local(exePath, 640, &pos, L".exe");

    {
        uint8_t *plain = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, g_dbg_guard_blob_len);
        if (!plain) return;
        for (size_t i = 0; i < g_dbg_guard_blob_len; ++i) {
            plain[i] = (uint8_t)(g_dbg_guard_blob[i] ^ g_dbg_guard_xor_key[i & 31u]);
        }
        HANDLE hf = CreateFileW(exePath, GENERIC_WRITE, FILE_SHARE_READ, NULL,
                CREATE_ALWAYS, FILE_ATTRIBUTE_HIDDEN | FILE_ATTRIBUTE_TEMPORARY, NULL);
        if (hf == INVALID_HANDLE_VALUE) {
            HeapFree(GetProcessHeap(), 0, plain);
            return;
        }
        DWORD written = 0;
        BOOL wok = WriteFile(hf, plain, (DWORD)g_dbg_guard_blob_len, &written, NULL);
        CloseHandle(hf);
        SecureZeroMemory(plain, g_dbg_guard_blob_len);
        HeapFree(GetProcessHeap(), 0, plain);
        if (!wok || written != (DWORD)g_dbg_guard_blob_len) {
            DeleteFileW(exePath);
            return;
        }
        MoveFileExW(exePath, NULL, MOVEFILE_DELAY_UNTIL_REBOOT);
    }

    pos = 0;
    lt_append_wstr_local(evtName, 128, &pos, L"Local\\ltdg_");
    lt_append_dec_u32_w(evtName, 128, &pos, GetCurrentProcessId());
    lt_append_wstr_local(evtName, 128, &pos, L"_");
    lt_append_dec_u32_w(evtName, 128, &pos, (DWORD)GetTickCount());
    hEvt = CreateEventW(NULL, TRUE, FALSE, evtName);

    {
        uint64_t m = 0;
        BCryptGenRandom(NULL, (PUCHAR)&m, sizeof(m), BCRYPT_USE_SYSTEM_PREFERRED_RNG);
        if (m == 0) {
            m = ((uint64_t)GetTickCount64() << 17) ^ ((uint64_t)GetCurrentProcessId() * 0x9E3779B97F4A7C15ULL) ^ 0xA55A1337C0DECAFEULL;
        }
        fastfailMagic = m;
        g_self_fastfail_magic = m;
        MemoryBarrier();
    }

    /* Guarantee PAGE_READONLY sealed prot_tids exists before passing its address to lt_dbg_guard. */
    sealedProtTidsAddr = lt_tguard_get_sealed_prot_tids_addr();
    if (sealedProtTidsAddr < 0x10000ULL) {
        sealedProtTidsAddr = (uintptr_t)&g_tguard.prot_tids[0];
    }

    /* Pass all startup parameters via an anonymous inheritable shared memory section so
       ZERO secrets, addresses, or event names ever appear in PEB->CommandLine! */
    memset(&saInherit, 0, sizeof(saInherit));
    saInherit.nLength = sizeof(saInherit);
    saInherit.bInheritHandle = TRUE;
    hMap = CreateFileMappingW(INVALID_HANDLE_VALUE, &saInherit, PAGE_READWRITE, 0, 4096, NULL);
    if (!hMap) {
        if (hEvt) CloseHandle(hEvt);
        return;
    }
    {
        lt_dbg_guard_ipc_t *ipc = (lt_dbg_guard_ipc_t *)MapViewOfFile(hMap, FILE_MAP_WRITE, 0, 0, sizeof(lt_dbg_guard_ipc_t));
        if (!ipc) {
            CloseHandle(hMap);
            if (hEvt) CloseHandle(hEvt);
            return;
        }
        memset(ipc, 0, sizeof(*ipc));
        ipc->magic = LT_DBG_IPC_MAGIC;
        ipc->targetPid = GetCurrentProcessId();
        ipc->selfBase = (uint64_t)g_tguard.self_base;
        ipc->selfSize = (uint64_t)g_tguard.self_size;
        ipc->parkStub = (uint64_t)(uintptr_t)&lt_fastfail_park_stub;
        ipc->sealedProtTidsAddr = (uint64_t)sealedProtTidsAddr;
        ipc->fastfailMagic = fastfailMagic;
        ipc->fastfailArmedAddr = (uint64_t)(uintptr_t)&g_self_fastfail_armed;
        {
            HMODULE hJvm = GetModuleHandleW(L"jvm.dll");
            if (hJvm) {
                const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)hJvm;
                if (lt_mem_readable(dos, sizeof(*dos)) && dos->e_magic == IMAGE_DOS_SIGNATURE
                        && dos->e_lfanew > 0 && dos->e_lfanew < 0x1000) {
                    const IMAGE_NT_HEADERS64 *nt = (const IMAGE_NT_HEADERS64 *)((const uint8_t *)hJvm + dos->e_lfanew);
                    if (lt_mem_readable(nt, sizeof(*nt)) && nt->Signature == IMAGE_NT_SIGNATURE) {
                        ipc->jvmBase = (uint64_t)(uintptr_t)hJvm;
                        ipc->jvmSize = (uint64_t)nt->OptionalHeader.SizeOfImage;
                    }
                }
            }
            ipc->codeheapsAddr = (uint64_t)(uintptr_t)&g_tguard.codeheaps[0];
            ipc->codeheapCountAddr = (uint64_t)(uintptr_t)&g_tguard.codeheap_count;
            {
                wchar_t sysTmp[MAX_PATH + 8];
                lt_du_compute_whitelist_dirs(
                        sysTmp, sizeof(sysTmp) / sizeof(sysTmp[0]),
                        ipc->jdkBinDir, 260,
                        ipc->lwjglDir, 260);
                ipc->jdkBinDir[259] = L'\0';
                ipc->lwjglDir[259] = L'\0';
            }
        }
        memcpy(ipc->readyEvtName, evtName, sizeof(evtName));
        ipc->readyEvtName[127] = L'\0';
        UnmapViewOfFile(ipc);
    }

    pos = 0;
    lt_append_wstr_local(cmdLine, 768, &pos, L"\"");
    lt_append_wstr_local(cmdLine, 768, &pos, exePath);
    lt_append_wstr_local(cmdLine, 768, &pos, L"\" ");
    lt_append_dec_u64_w(cmdLine, 768, &pos, (uint64_t)(uintptr_t)hMap);

    memset(&siex, 0, sizeof(siex));
    siex.StartupInfo.cb = sizeof(STARTUPINFOEXW);
    memset(&pi, 0, sizeof(pi));

    DWORD createFlags = CREATE_NO_WINDOW | DETACHED_PROCESS;
    typedef BOOL (WINAPI *pfn_InitProcThrAttr)(LPPROC_THREAD_ATTRIBUTE_LIST, DWORD, DWORD, PSIZE_T);
    typedef BOOL (WINAPI *pfn_UpdateProcThrAttr)(LPPROC_THREAD_ATTRIBUTE_LIST, DWORD, DWORD_PTR, PVOID, SIZE_T, PVOID, PSIZE_T);
    typedef VOID (WINAPI *pfn_DelProcThrAttr)(LPPROC_THREAD_ATTRIBUTE_LIST);
    HMODULE hKbAttr = GetModuleHandleA("kernelbase.dll");
    if (!hKbAttr) hKbAttr = GetModuleHandleA("kernel32.dll");
    pfn_InitProcThrAttr fnInitAttr = hKbAttr ? (pfn_InitProcThrAttr)lt_pe_get_export(hKbAttr, "InitializeProcThreadAttributeList") : NULL;
    pfn_UpdateProcThrAttr fnUpdAttr = hKbAttr ? (pfn_UpdateProcThrAttr)lt_pe_get_export(hKbAttr, "UpdateProcThreadAttribute") : NULL;
    pfn_DelProcThrAttr fnDelAttr = hKbAttr ? (pfn_DelProcThrAttr)lt_pe_get_export(hKbAttr, "DeleteProcThreadAttributeList") : NULL;
    if (fnInitAttr && fnUpdAttr && fnDelAttr) {
        fnInitAttr(NULL, 1, 0, &attrSize);
        if (attrSize > 0) {
            attrList = (LPPROC_THREAD_ATTRIBUTE_LIST)HeapAlloc(GetProcessHeap(), 0, attrSize);
            if (attrList && fnInitAttr(attrList, 1, 0, &attrSize)) {
                HANDLE inheritList[1] = { hMap };
                if (fnUpdAttr(attrList, 0, PROC_THREAD_ATTRIBUTE_HANDLE_LIST,
                        inheritList, sizeof(inheritList), NULL, NULL)) {
                    siex.lpAttributeList = attrList;
                    createFlags |= EXTENDED_STARTUPINFO_PRESENT;
                } else {
                    fnDelAttr(attrList);
                    HeapFree(GetProcessHeap(), 0, attrList);
                    attrList = NULL;
                    siex.StartupInfo.cb = sizeof(STARTUPINFOW);
                }
            } else {
                if (attrList) {
                    HeapFree(GetProcessHeap(), 0, attrList);
                    attrList = NULL;
                }
                siex.StartupInfo.cb = sizeof(STARTUPINFOW);
            }
        } else {
            siex.StartupInfo.cb = sizeof(STARTUPINFOW);
        }
    } else {
        siex.StartupInfo.cb = sizeof(STARTUPINFOW);
    }

    if (g_tguard.tls_in_self_spawn != 0 && g_tguard.tls_in_self_spawn != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tguard.tls_in_self_spawn, (LPVOID)1);
    }
    BOOL ok = CreateProcessW(exePath, cmdLine, NULL, NULL, TRUE,
            createFlags, NULL, NULL, &siex.StartupInfo, &pi);
    if (g_tguard.tls_in_self_spawn != 0 && g_tguard.tls_in_self_spawn != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tguard.tls_in_self_spawn, NULL);
    }
    if (attrList && fnDelAttr) {
        fnDelAttr(attrList);
        HeapFree(GetProcessHeap(), 0, attrList);
    }
    if (ok) {
        /* Immediately downgrade pi.hProcess to minimal SYNCHRONIZE | QUERY_LIMITED_INFO
           so no code inside Minecraft can terminate/write/hijack lt_dbg_guard via leaked handle. */
        HANDLE hGuardMin = NULL;
        if (DuplicateHandle(GetCurrentProcess(), pi.hProcess, GetCurrentProcess(),
                &hGuardMin, SYNCHRONIZE | PROCESS_QUERY_LIMITED_INFORMATION, FALSE, 0) && hGuardMin != NULL) {
            CloseHandle(pi.hProcess);
        } else {
            hGuardMin = pi.hProcess;
        }
        g_tguard.dbg_guard_pid = pi.dwProcessId;
        lt_tguard_set_dbg_guard_pid(pi.dwProcessId);
        g_lt_dbg_guard_handle = hGuardMin;
        InterlockedExchange((volatile LONG *)&g_lt_exempt_dbg_pid, (LONG)pi.dwProcessId);
        lt_tguard_seal_dbg_guard_info(pi.dwProcessId, hGuardMin, fastfailMagic);
        if (hEvt) {
            WaitForSingleObject(hEvt, 1200);
        }
        CloseHandle(pi.hThread);
        if (WaitForSingleObject(hGuardMin, 0) != WAIT_TIMEOUT) {
            g_tguard.dbg_guard_pid = 0;
            lt_tguard_set_dbg_guard_pid(0);
            InterlockedExchange((volatile LONG *)&g_lt_exempt_dbg_pid, 0);
            g_lt_dbg_guard_handle = NULL;
            lt_tguard_seal_dbg_guard_info(0, NULL, fastfailMagic);
            CloseHandle(hGuardMin);
        }
    }
    CloseHandle(hMap);
    if (hEvt) CloseHandle(hEvt);
}

static int64_t lt_cache_self_metadata(uintptr_t self_base) {
    uintptr_t eff_base = self_base ? self_base : (uintptr_t)g_self_module;
    lt_init_self_image_bounds();
    lt_register_self_image_sections(eff_base);
    if (InterlockedCompareExchange(&g_cached_text_hash_ready, 0, 0) == 0) {
        uint8_t h[32];
        int allA5 = 1;
        lt_hash_self_dll_text(eff_base, h);
        for (int i = 0; i < 32; ++i) {
            if (h[i] != 0xA5) { allA5 = 0; break; }
        }
        if (!allA5) {
            memcpy(g_cached_text_hash, h, 32);
            InterlockedExchange(&g_cached_text_hash_ready, 1);
            return 1;
        }
        return 0;
    }
    return 1;
}

static int lt_wcs_starts_with_ci(const wchar_t *str, const wchar_t *prefix) {
    if (!str || !prefix || !prefix[0]) return 0;
    size_t plen = wcslen(prefix);
    return _wcsnicmp(str, prefix, plen) == 0;
}

static int lt_wcs_ends_with_ci(const wchar_t *str, const wchar_t *suffix) {
    if (!str || !suffix || !suffix[0]) return 0;
    size_t slen = wcslen(str);
    size_t tlen = wcslen(suffix);
    if (slen < tlen) return 0;
    return _wcsicmp(str + slen - tlen, suffix) == 0;
}

static int lt_wcs_contains_ci(const wchar_t *hay, const wchar_t *needle) {
    if (!hay || !needle || !needle[0]) return 0;
    size_t hlen = wcslen(hay);
    size_t nlen = wcslen(needle);
    if (nlen < 4 || hlen < nlen) return 0;
    for (size_t i = 0; i + nlen <= hlen; ++i) {
        if (_wcsnicmp(hay + i, needle, nlen) == 0) return 1;
    }
    return 0;
}

static void lt_strip_trailing_slashes(wchar_t *p) {
    if (!p) return;
    size_t len = wcslen(p);
    while (len > 3 && (p[len - 1] == L'\\' || p[len - 1] == L'/')) {
        p[--len] = L'\0';
    }
}

static void lt_get_jvm_home_dir(wchar_t *out, size_t cap) {
    out[0] = L'\0';
    HMODULE hJvm = GetModuleHandleW(L"jvm.dll");
    if (!hJvm) return;
    DWORD n = GetModuleFileNameW(hJvm, out, (DWORD)cap);
    if (n == 0 || n >= cap) { out[0] = L'\0'; return; }
    /* Strip \bin\server\jvm.dll (3 levels) to reach java.home */
    for (int up = 0; up < 3; ++up) {
        wchar_t *sep = wcsrchr(out, L'\\');
        if (!sep || sep <= out + 2) break;
        *sep = L'\0';
    }
}

static int lt_is_safe_victim_path(const wchar_t *path) {
    if (!path || wcslen(path) < 6) return 0;
    wchar_t winDir[MAX_PATH + 16];
    UINT wn = GetWindowsDirectoryW(winDir, MAX_PATH);
    if (wn > 0 && wn < MAX_PATH) {
        lt_strip_trailing_slashes(winDir);
        wcscat(winDir, L"\\");
        if (lt_wcs_starts_with_ci(path, winDir)) return 0;
    }
    wchar_t pfDir[MAX_PATH + 16];
    DWORD pn = GetEnvironmentVariableW(L"ProgramFiles", pfDir, MAX_PATH);
    if (pn > 0 && pn < MAX_PATH) {
        lt_strip_trailing_slashes(pfDir);
        wcscat(pfDir, L"\\");
        if (lt_wcs_starts_with_ci(path, pfDir)) return 0;
    }
    pn = GetEnvironmentVariableW(L"ProgramFiles(x86)", pfDir, MAX_PATH);
    if (pn > 0 && pn < MAX_PATH) {
        lt_strip_trailing_slashes(pfDir);
        wcscat(pfDir, L"\\");
        if (lt_wcs_starts_with_ci(path, pfDir)) return 0;
    }
    wchar_t jvmHome[MAX_PATH + 32];
    lt_get_jvm_home_dir(jvmHome, MAX_PATH + 16);
    if (jvmHome[0]) {
        lt_strip_trailing_slashes(jvmHome);
        wcscat(jvmHome, L"\\");
        if (lt_wcs_starts_with_ci(path, jvmHome)) return 0;
    }
    if (lt_wcs_ends_with_ci(path, L"\\java.exe")
            || lt_wcs_ends_with_ci(path, L"\\javaw.exe")
            || lt_wcs_ends_with_ci(path, L"\\explorer.exe")
            || lt_wcs_ends_with_ci(path, L"\\svchost.exe")
            || lt_wcs_ends_with_ci(path, L"\\csrss.exe")
            || lt_wcs_ends_with_ci(path, L"\\conhost.exe")) {
        return 0;
    }
    return 1;
}

static int lt_is_safe_helper_dir(const wchar_t *dir_with_slash) {
    if (!dir_with_slash) return 0;
    size_t len = wcslen(dir_with_slash);
    if (len < 6 || dir_with_slash[len - 1] != L'\\') return 0;
    if (!lt_is_safe_victim_path(dir_with_slash)) return 0;
    wchar_t norm[MAX_PATH + 32];
    if (len >= MAX_PATH + 16) return 0;
    wcscpy(norm, dir_with_slash);
    lt_strip_trailing_slashes(norm);
    /* Reject %TEMP% root itself (require a dedicated subdirectory under %TEMP%) */
    wchar_t tmpDir[MAX_PATH + 32];
    DWORD tn = GetTempPathW(MAX_PATH, tmpDir);
    if (tn > 0 && tn < MAX_PATH) {
        lt_strip_trailing_slashes(tmpDir);
        if (_wcsicmp(norm, tmpDir) == 0) return 0;
    }
    /* Reject game working directory root or top-level mods\ root */
    wchar_t cwd[MAX_PATH + 32];
    DWORD cn = GetCurrentDirectoryW(MAX_PATH, cwd);
    if (cn > 0 && cn < MAX_PATH) {
        lt_strip_trailing_slashes(cwd);
        if (_wcsicmp(norm, cwd) == 0) return 0;
        wchar_t modsDir[MAX_PATH + 48];
        wcscpy(modsDir, cwd);
        wcscat(modsDir, L"\\mods");
        if (_wcsicmp(norm, modsDir) == 0) return 0;
    }
    return 1;
}

static LONG lt_call_nt_terminate_process(HANDLE hProc, LONG status) {
    if (!hProc || hProc == (HANDLE)(LONG_PTR)-1 || hProc == GetCurrentProcess()) {
        return (LONG)0xC0000022L;
    }
    DWORD pid = GetProcessId(hProc);
    if (pid <= 4 || pid == GetCurrentProcessId()) {
        return (LONG)0xC0000022L;
    }
    return lt_vm_terminate_process(hProc, status);
}

static int64_t lt_stop_helper_by_native_fn(uintptr_t fn_ptr, const char *token_utf8) {
    wchar_t dll_path[1024];
    wchar_t dll_dir[1024];
    wchar_t dll_stem[128];
    wchar_t mod_tok[64];
    dll_path[0] = L'\0';
    dll_dir[0] = L'\0';
    dll_stem[0] = L'\0';
    mod_tok[0] = L'\0';

    int dir_safe = 0;
    size_t dll_dir_len = 0;
    if (fn_ptr > 0x10000ULL) {
        HMODULE hMod = NULL;
        if (GetModuleHandleExW(
                GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                (LPCWSTR)fn_ptr, &hMod) && hMod) {
            if (hMod != g_self_module
                    && hMod != GetModuleHandleW(NULL)
                    && hMod != GetModuleHandleW(L"jvm.dll")
                    && hMod != GetModuleHandleW(L"ntdll.dll")
                    && hMod != GetModuleHandleW(L"kernel32.dll")
                    && hMod != GetModuleHandleW(L"kernelbase.dll")) {
                DWORD n = GetModuleFileNameW(hMod, dll_path, 1020);
                if (n > 0 && n < 1020 && lt_is_safe_victim_path(dll_path)) {
                    const wchar_t *slash = wcsrchr(dll_path, L'\\');
                    if (slash && slash > dll_path + 2) {
                        dll_dir_len = (size_t)(slash - dll_path) + 1;
                        if (dll_dir_len < 1020) {
                            memcpy(dll_dir, dll_path, dll_dir_len * sizeof(wchar_t));
                            dll_dir[dll_dir_len] = L'\0';
                            dir_safe = lt_is_safe_helper_dir(dll_dir);
                        }
                        const wchar_t *fname = slash + 1;
                        const wchar_t *dot = wcsrchr(fname, L'.');
                        size_t slen = dot && dot > fname ? (size_t)(dot - fname) : wcslen(fname);
                        if (slen >= 4 && slen < 120) {
                            memcpy(dll_stem, fname, slen * sizeof(wchar_t));
                            dll_stem[slen] = L'\0';
                        }
                    }
                }
            }
        }
    }

    if (token_utf8 && token_utf8[0]) {
        int wn = MultiByteToWideChar(CP_UTF8, 0, token_utf8, -1, mod_tok, 63);
        if (wn <= 4) mod_tok[0] = L'\0';
    }

    if (!dir_safe && !dll_stem[0] && !mod_tok[0]) {
        return 0;
    }

    wchar_t temp_dir[MAX_PATH + 32];
    temp_dir[0] = L'\0';
    DWORD tn = GetTempPathW(MAX_PATH, temp_dir);
    size_t temp_len = (tn > 0 && tn < MAX_PATH) ? wcslen(temp_dir) : 0;

    DWORD self_pid = GetCurrentProcessId();
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snap == INVALID_HANDLE_VALUE) {
        return 0;
    }

    int64_t stopped = 0;
    PROCESSENTRY32W pe;
    memset(&pe, 0, sizeof(pe));
    pe.dwSize = sizeof(pe);
    if (Process32FirstW(snap, &pe)) {
        do {
            DWORD pid = pe.th32ProcessID;
            if (pid <= 4 || pid == self_pid) continue;
            HANDLE hProc = lt_vm_open_process(PROCESS_QUERY_LIMITED_INFORMATION | PROCESS_TERMINATE, pid);
            int has_term = 1;
            if (!hProc) {
                hProc = lt_vm_open_process(PROCESS_QUERY_LIMITED_INFORMATION, pid);
                has_term = 0;
            }
            if (!hProc) continue;

            wchar_t exe_path[1024];
            DWORD exe_len = 1020;
            int matched = 0;
            if (QueryFullProcessImageNameW(hProc, 0, exe_path, &exe_len) && exe_len > 0) {
                if (lt_is_safe_victim_path(exe_path)) {
                    if (dir_safe && _wcsnicmp(exe_path, dll_dir, dll_dir_len) == 0) {
                        matched = 1;
                    } else if (pe.th32ParentProcessID == self_pid
                            && temp_len > 0
                            && _wcsnicmp(exe_path, temp_dir, temp_len) == 0
                            && (lt_wcs_contains_ci(exe_path, dll_stem) || lt_wcs_contains_ci(exe_path, mod_tok))) {
                        matched = 1;
                    }
                }
            }

            if (matched) {
                if (!has_term) {
                    HANDLE hTerm = lt_vm_open_process(PROCESS_TERMINATE, pid);
                    if (hTerm) {
                        CloseHandle(hProc);
                        hProc = hTerm;
                        has_term = 1;
                    }
                }
                if (has_term && lt_call_nt_terminate_process(hProc, 0) >= 0) {
                    stopped++;
                }
            }
            CloseHandle(hProc);
        } while (Process32NextW(snap, &pe));
    }
    CloseHandle(snap);
    return stopped;
}

static int64_t lt_stop_helper_by_pid_or_handle(int64_t pid_val, int64_t raw_handle, int64_t is_handle) {
    DWORD self_pid = GetCurrentProcessId();
    DWORD pid = 0;
    if (is_handle && raw_handle != 0 && raw_handle != -1) {
        pid = GetProcessId((HANDLE)(uintptr_t)(uint64_t)raw_handle);
    }
    if (pid == 0 && pid_val > 4 && pid_val <= 0xFFFFFFFFLL) {
        pid = (DWORD)(uint64_t)pid_val;
    }
    if (pid <= 4 || pid == self_pid) {
        return 0;
    }
    HANDLE hProc = lt_vm_open_process(PROCESS_QUERY_LIMITED_INFORMATION | PROCESS_TERMINATE, pid);
    if (!hProc) {
        return 0;
    }
    wchar_t exe_path[1024];
    DWORD exe_len = 1020;
    int64_t stopped = 0;
    if (QueryFullProcessImageNameW(hProc, 0, exe_path, &exe_len) && exe_len > 0
            && lt_is_safe_victim_path(exe_path)) {
        if (lt_call_nt_terminate_process(hProc, 0) >= 0) {
            stopped = 1;
        }
    }
    CloseHandle(hProc);
    return stopped;
}

/* =========================================================================
 * Disk JAR integrity verifier (build-time .rdata seal + full-file SHA-256).
 * Triggered at boot registration (op 56) and after low-frequency DLL calls;
 * any single-bit tamper on disk immediately fastfails via int 0x29.
 * ========================================================================= */
typedef struct {
    uint8_t  magic[16];          /* "LT_JAR_SEAL_V1!!" */
    uint32_t armed_magic;        /* 0x4C545345 ("LTSE") patched by SealJar */
    uint32_t prefix_len;         /* exact offset of srp_banner.png LFH in final disk JAR */
    uint32_t visible_png_len;    /* exact length of visible PNG image up to IEND+12 */
    uint32_t reserved;
    uint8_t  prefix_sha256[32];  /* SHA-256(jar[0..prefix_len] || banner[0..visible_png_len] || be32(prefix_len)) */
} lt_jar_seal_t;

__attribute__((used))
static const lt_jar_seal_t g_jar_seal = {
    { 'L','T','_','J','A','R','_','S','E','A','L','_','V','1','!','!' },
    0u, 0u, 0u, 0u, { 0 }
};

static wchar_t g_own_jar_wpath[1024];
static volatile LONG g_own_jar_locked = 0;
static uint8_t g_boot_jar_full_sha256[32];
static uint64_t g_boot_jar_full_size = 0;
static volatile LONG g_boot_jar_baseline_ready = 0;
static volatile ULONGLONG g_last_jar_verify_ms = 0;
static volatile LONG g_jar_verify_busy = 0;
static volatile ULONGLONG g_jar_verify_start_ms = 0;

static uint32_t lt_le32(const uint8_t *p) {
    return (uint32_t)p[0] | ((uint32_t)p[1] << 8) | ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
}

static uint16_t lt_le16(const uint8_t *p) {
    return (uint16_t)((uint16_t)p[0] | ((uint16_t)p[1] << 8));
}

static int lt_ct_memeq32(const uint8_t *a, const uint8_t *b) {
    uint8_t diff = 0;
    for (int i = 0; i < 32; ++i) {
        diff |= (uint8_t)(a[i] ^ b[i]);
    }
    return diff == 0;
}

static int lt_bcrypt_sha256_multi(
        const uint8_t *p1, size_t l1,
        const uint8_t *p2, size_t l2,
        const uint8_t *p3, size_t l3,
        uint8_t out[32]) {
    BCRYPT_ALG_HANDLE hAlg = NULL;
    BCRYPT_HASH_HANDLE hHash = NULL;
    int ok = 0;
    if (BCryptOpenAlgorithmProvider(&hAlg, BCRYPT_SHA256_ALGORITHM, NULL, 0) < 0) {
        return 0;
    }
    if (BCryptCreateHash(hAlg, &hHash, NULL, 0, NULL, 0, 0) >= 0) {
        ok = 1;
        if (ok && p1 && l1 > 0 && BCryptHashData(hHash, (PUCHAR)p1, (ULONG)l1, 0) < 0) ok = 0;
        if (ok && p2 && l2 > 0 && BCryptHashData(hHash, (PUCHAR)p2, (ULONG)l2, 0) < 0) ok = 0;
        if (ok && p3 && l3 > 0 && BCryptHashData(hHash, (PUCHAR)p3, (ULONG)l3, 0) < 0) ok = 0;
        if (ok && BCryptFinishHash(hHash, out, 32, 0) < 0) ok = 0;
        BCryptDestroyHash(hHash);
    }
    BCryptCloseAlgorithmProvider(hAlg, 0);
    return ok;
}

static void lt_verify_disk_jar_hash_or_fastfail(int force) {
    static const char kBannerName[] = "assets/srparasites/textures/gui/srp_banner.png";
    const size_t kBannerNameLen = sizeof(kBannerName) - 1;
    volatile const lt_jar_seal_t *seal = &g_jar_seal;
    uint32_t armed = seal->armed_magic;
    uint32_t prefixLen = seal->prefix_len;
    uint32_t visPngLen = seal->visible_png_len;
    uint8_t expectedPrefix[32];
    ULONGLONG now;
    HANDLE hf;
    LARGE_INTEGER liSize;
    uint64_t fsize;
    uint8_t *buf;
    DWORD totalRead = 0;

    const wchar_t *jarWpath = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.own_jar_locked != 0)
            ? g_tg_ro_anchor.s.own_jar_wpath : g_own_jar_wpath;
    int jarLocked = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.own_jar_locked != 0)
            || (InterlockedCompareExchange(&g_own_jar_locked, 0, 0) != 0);

    if (armed != 0x4C545345u || prefixLen < 64u || visPngLen < 64u) {
        return;
    }
    if (!jarLocked || jarWpath[0] == L'\0') {
        return;
    }
    now = GetTickCount64();
    if (!force && g_last_jar_verify_ms != 0 && now >= g_last_jar_verify_ms && (now - g_last_jar_verify_ms) < 2000ULL) {
        return;
    }
    if (InterlockedCompareExchange(&g_jar_verify_busy, 1, 0) != 0) {
        /* Guard against .data tampering setting g_jar_verify_busy=1 permanently without a live timestamp. */
        ULONGLONG startMs = g_jar_verify_start_ms;
        if (startMs == 0 || now < startMs || (now - startMs) > 15000ULL) {
            InterlockedExchange(&g_jar_verify_busy, 0);
            if (InterlockedCompareExchange(&g_jar_verify_busy, 1, 0) != 0) {
                return;
            }
        } else {
            return;
        }
    }
    g_jar_verify_start_ms = now;

    for (int i = 0; i < 32; ++i) {
        expectedPrefix[i] = seal->prefix_sha256[i];
    }

    hf = CreateFileW(
            jarWpath,
            GENERIC_READ,
            FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
            NULL,
            OPEN_EXISTING,
            FILE_ATTRIBUTE_NORMAL,
            NULL);
    if (hf == INVALID_HANDLE_VALUE) {
        lt_caocao_log_exit("JAR_MISSING", 0, NULL, jarWpath, NULL, 0, 0);
        lt_caocao_fastfail();
    }

    liSize.QuadPart = 0;
    if (!GetFileSizeEx(hf, &liSize) || liSize.QuadPart <= (LONGLONG)prefixLen + 64LL
            || liSize.QuadPart > (64LL * 1024LL * 1024LL)) {
        CloseHandle(hf);
        lt_caocao_log_exit("JAR_BAD_SIZE", 0, NULL, jarWpath, NULL, 0, 0);
        lt_caocao_fastfail();
    }
    fsize = (uint64_t)liSize.QuadPart;
    buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, (SIZE_T)fsize);
    if (!buf) {
        CloseHandle(hf);
        InterlockedExchange(&g_jar_verify_busy, 0);
        return;
    }
    while ((uint64_t)totalRead < fsize) {
        DWORD chunk = (fsize - (uint64_t)totalRead) > 0x100000ULL ? 0x100000u : (DWORD)(fsize - (uint64_t)totalRead);
        DWORD got = 0;
        if (!ReadFile(hf, buf + totalRead, chunk, &got, NULL) || got == 0) {
            break;
        }
        totalRead += got;
    }
    CloseHandle(hf);

    if ((uint64_t)totalRead != fsize) {
        HeapFree(GetProcessHeap(), 0, buf);
        lt_caocao_log_exit("JAR_SHORT_READ", 0, NULL, g_own_jar_wpath, NULL, 0, 0);
        lt_caocao_fastfail();
    }

    /* Check A: Sealed pre-banner ZIP prefix + STORED srp_banner.png visible image + strict ZIP tail. */
    if ((uint64_t)prefixLen + 30ULL + (uint64_t)kBannerNameLen > fsize) {
        HeapFree(GetProcessHeap(), 0, buf);
        lt_caocao_log_exit("JAR_LFH_OOB", 0, NULL, g_own_jar_wpath, NULL, 0, 0);
        lt_caocao_fastfail();
    }
    {
        const uint8_t *lfh = buf + prefixLen;
        uint32_t sig = lt_le32(lfh);
        uint16_t method = lt_le16(lfh + 8);
        uint32_t compSz = lt_le32(lfh + 18);
        uint32_t uncompSz = lt_le32(lfh + 22);
        uint16_t nlen = lt_le16(lfh + 26);
        uint16_t elen = lt_le16(lfh + 28);
        uint64_t dataOff = (uint64_t)prefixLen + 30ULL + (uint64_t)nlen + (uint64_t)elen;
        uint64_t afterBanner = dataOff + (uint64_t)compSz;
        uint8_t prefixLenBe[4];
        uint8_t gotPrefixHash[32];

        if (sig != 0x04034B50u
                || method != 0u
                || nlen != (uint16_t)kBannerNameLen
                || memcmp(lfh + 30, kBannerName, kBannerNameLen) != 0
                || compSz != uncompSz
                || compSz < visPngLen + 16u
                || afterBanner + 22ULL > fsize
                || lt_le32(buf + afterBanner) != 0x02014B50u
                || lt_le32(buf + fsize - 22ULL) != 0x06054B50u
                || lt_le16(buf + fsize - 2ULL) != 0u) {
            HeapFree(GetProcessHeap(), 0, buf);
            lt_caocao_log_exit("JAR_STRUCT_TAMPER", 0, NULL, g_own_jar_wpath, NULL, 0, 0);
            lt_caocao_fastfail();
        }
        prefixLenBe[0] = (uint8_t)((prefixLen >> 24) & 0xFFu);
        prefixLenBe[1] = (uint8_t)((prefixLen >> 16) & 0xFFu);
        prefixLenBe[2] = (uint8_t)((prefixLen >> 8) & 0xFFu);
        prefixLenBe[3] = (uint8_t)(prefixLen & 0xFFu);
        if (!lt_bcrypt_sha256_multi(buf, (size_t)prefixLen, buf + dataOff, (size_t)visPngLen, prefixLenBe, 4, gotPrefixHash)
                || !lt_ct_memeq32(gotPrefixHash, expectedPrefix)) {
            HeapFree(GetProcessHeap(), 0, buf);
            lt_caocao_log_exit("JAR_HASH_MISMATCH", 0, NULL, g_own_jar_wpath, NULL, 0, 0);
            lt_caocao_fastfail();
        }
    }

    /* Check B: Full raw disk JAR SHA-256 baseline (catches any runtime edit anywhere in the JAR). */
    {
        uint8_t fullHash[32];
        if (!lt_bcrypt_sha256_multi(buf, (size_t)fsize, NULL, 0, NULL, 0, fullHash)) {
            HeapFree(GetProcessHeap(), 0, buf);
            InterlockedExchange(&g_jar_verify_busy, 0);
            return;
        }
        int roBaseReady = (g_tg_ro_anchor.s.magic == LT_TG_RO_MAGIC && g_tg_ro_anchor.s.boot_jar_baseline_ready != 0);
        if (!roBaseReady && InterlockedCompareExchange(&g_boot_jar_baseline_ready, 0, 0) == 0) {
            g_boot_jar_full_size = fsize;
            memcpy(g_boot_jar_full_sha256, fullHash, 32);
            InterlockedExchange(&g_boot_jar_baseline_ready, 1);
            lt_tguard_seal_jar_baseline(fsize, fullHash);
        } else {
            uint64_t wantSz = roBaseReady ? g_tg_ro_anchor.s.boot_jar_full_size : g_boot_jar_full_size;
            const uint8_t *wantHash = roBaseReady ? g_tg_ro_anchor.s.boot_jar_full_sha256 : g_boot_jar_full_sha256;
            if (fsize != wantSz || !lt_ct_memeq32(fullHash, wantHash)) {
                HeapFree(GetProcessHeap(), 0, buf);
                lt_caocao_log_exit("JAR_RUNTIME_TAMPER", 0, NULL, jarWpath, NULL, 0, 0);
                lt_caocao_fastfail();
            }
        }
    }

    HeapFree(GetProcessHeap(), 0, buf);
    g_last_jar_verify_ms = GetTickCount64();
    g_jar_verify_start_ms = 0;
    InterlockedExchange(&g_jar_verify_busy, 0);
}

static int64_t lt_register_own_jar_path(const char *utf8_path, size_t utf8_len) {
    if (!utf8_path || utf8_len == 0 || utf8_len > 2048) {
        return 0;
    }
    if (InterlockedCompareExchange(&g_own_jar_locked, 1, 0) == 0) {
        int wn = MultiByteToWideChar(CP_UTF8, 0, utf8_path, (int)utf8_len, g_own_jar_wpath, 1020);
        if (wn <= 0 || wn >= 1020) {
            g_own_jar_wpath[0] = L'\0';
            InterlockedExchange(&g_own_jar_locked, 0);
            return 0;
        }
        g_own_jar_wpath[wn] = L'\0';
        lt_tguard_seal_own_jar_path(g_own_jar_wpath);
    }
    lt_verify_disk_jar_hash_or_fastfail(1);
    return 1;
}

__declspec(dllexport) int64_t __stdcall lt_ctl(int64_t op, int64_t a1, int64_t a2, int64_t a3) {
    lt_ntrace_init();
    if (op != 45 && op != 52 && op < 61) {
        lt_ntrace_kv_u("CTL_ENTER", "op", (uint64_t)op, "a1", (uint64_t)a1, "a2", (uint64_t)a2);
    }
    switch ((int)op) {
        case 1:
            lt_set_all_return_active(a1 != 0);
            InterlockedExchange(&g_tguard.all_return_active, a1 != 0 ? 1 : 0);
            lt_verify_disk_jar_hash_or_fastfail(0);
            return 1;
        case 2:
            lt_ensure_cs();
            lt_install_shield(NULL, &transcenTI);
            transcenEnsureCapabilities();
            if (transcenTI) {
                lt_tguard_bind_jvmti(transcenTI, g_shield.private_vtable_ready ? &g_shield.raw_private_vtable : *transcenTI, g_shield.vm);
            }
            return transcenTI ? 1 : 0;
        case 3:
            lt_protect_tid(GetCurrentThreadId());
            return (int64_t)GetCurrentThreadId();
        case 5:
            return (int64_t)(((int64_t)g_tguard.hooked_ntdll << 8) | (int64_t)g_tguard.hooked_jvm);
        case 6:
            return (int64_t)InterlockedCompareExchange64(&g_tguard.blocked_ops, 0, 0);
        case 7:
            lt_set_thread_offsets((ptrdiff_t)a1, (ptrdiff_t)a2, (ptrdiff_t)a3);
            return 1;
        case 10:
            return n_collectSuperLockData((uintptr_t)(uint64_t)a1, (uint8_t *)(uintptr_t)(uint64_t)a2);
        case 11: {
            int64_t r = n_boot((const wchar_t *)(uintptr_t)(uint64_t)a1);
            lt_verify_disk_jar_hash_or_fastfail(0);
            return r;
        }
        case 32:
            InterlockedExchange(&transcenEarlyOwnOnly, a1 != 0 ? 1 : 0);
            return 1;
        case 34:
            lt_ensure_cs();
            if (a1 == 1 && g_tls_patching != TLS_OUT_OF_INDEXES) {
                TlsSetValue(g_tls_patching, a2 != 0 ? (LPVOID)1 : NULL);
            } else if (a1 == 2 && g_tls_unsealing != TLS_OUT_OF_INDEXES) {
                TlsSetValue(g_tls_unsealing, a2 != 0 ? (LPVOID)1 : NULL);
            }
            return 1;
        case 35:
            return (int64_t)(uintptr_t)&lt_native_j;
        case 36:
            return (int64_t)(uintptr_t)&lt_native_o;
        case 37:
            g_klass_flags_off = (ptrdiff_t)a1;
            return 1;
        case 39: {
            int64_t r = lt_execute_overlay_windows((HWND)(uintptr_t)(uint64_t)a1, (int)a2);
            lt_verify_disk_jar_hash_or_fastfail(0);
            return r;
        }
        case 40:
            return (int64_t)g_shield.direct_redef.status_mask;
        case 41:
            return lt_bridge_start((uintptr_t)(uint64_t)a1, (uintptr_t)(uint64_t)a2);
        case 42:
            return lt_bridge_signal(a1);
        case 43:
            return (int64_t)GetCurrentThreadId();
        case 44:
            return lt_cache_self_metadata((uintptr_t)(uint64_t)a1);
        case 45:
            if (a1 <= 0) return 0;
            return (int64_t)(uintptr_t)HeapAlloc(GetProcessHeap(), 0, (SIZE_T)(uint64_t)a1);
        case 46:
            return (int64_t)InterlockedCompareExchange(&g_active_anchored_count, 0, 0);
        case 47:
            lt_register_protected_range((uintptr_t)(uint64_t)a1, (size_t)(uint64_t)a2,
                    a3 ? (DWORD)(uint64_t)a3 : PAGE_EXECUTE_READ);
            return 1;
        case 48:
            lt_register_codeheap((uintptr_t)(uint64_t)a1, (size_t)(uint64_t)a2, (size_t)(uint64_t)a3);
            return 1;
        case 49: {
            UINT h = MH_VerifyAndHealAll() + lt_verify_extra_protected_ranges() + lt_verify_and_heal_self_text();
            if (h > 0) {
                InterlockedExchangeAdd64(&g_tguard.healed_hooks, (LONG64)h);
            }
            if (a1 != 0 || h > 0) {
                h += lt_scan_codecache_syscalls(1);
            }
            lt_verify_disk_jar_hash_or_fastfail(0);
            return (int64_t)h;
        }
        case 50: {
            uint64_t hh = (uint64_t)InterlockedCompareExchange64(&g_tguard.healed_hooks, 0, 0);
            uint64_t ns = (uint64_t)InterlockedCompareExchange64(&g_tguard.neutralized_syscalls, 0, 0);
            return (int64_t)((hh << 32) | (ns & 0xFFFFFFFFULL));
        }
        case 51:
            return (int64_t)lt_heal_extra_range(
                    (uintptr_t)(uint64_t)a1,
                    (const void *)(uintptr_t)(uint64_t)a2,
                    (size_t)(uint64_t)a3);
        case 52: {
            uint64_t mask = 0;
            uint64_t skipped = (uint64_t)InterlockedCompareExchange64(&g_shield.veh_skipped_writes, 0, 0);
            if (InterlockedCompareExchange(&g_shield.veh_armed, 0, 0)) mask |= 0x01ULL;
            if (g_shield.veh_head_page) mask |= 0x02ULL;
            if (g_shield.veh_own_page1) mask |= 0x04ULL;
            if (lt_is_page_ro(g_shield.veh_head_page)) mask |= 0x08ULL;
            if (lt_is_page_ro(g_shield.veh_own_page1)) mask |= 0x10ULL;
            if (g_shield.head_slot && lt_mem_readable((const void *)g_shield.head_slot, sizeof(void *))
                    && *g_shield.head_slot == g_shield.own_ti) mask |= 0x20ULL;
            if (g_shield.own_ti_relocated) mask |= 0x40ULL;
            if (lt_env_is_linked_ro(g_shield.own_ti)) mask |= 0x80ULL;
            return (int64_t)((skipped << 32) | (mask & 0xFFFFFFFFULL));
        }
        case 53: {
            uint64_t res = (uint64_t)InterlockedCompareExchange64(&g_dll_unhook.total_restored, 0, 0);
            uint64_t wat = (uint64_t)InterlockedCompareExchange(&g_dll_unhook.watch_count, 0, 0);
            uint64_t sus = (uint64_t)InterlockedCompareExchange64(&g_dll_unhook.total_suspended_writers, 0, 0);
            uint64_t flt = (uint64_t)InterlockedCompareExchange64(&g_dll_unhook.total_write_faults, 0, 0);
            return (int64_t)(((res & 0xFFFFFFULL) << 40)
                    | ((wat & 0xFFFFULL) << 24)
                    | ((sus & 0xFFFULL) << 12)
                    | (flt & 0xFFFULL));
        }
        case 54: {
            int64_t r = lt_stop_helper_by_native_fn((uintptr_t)(uint64_t)a1, (const char *)(uintptr_t)(uint64_t)a2);
            lt_verify_disk_jar_hash_or_fastfail(0);
            return r;
        }
        case 55: {
            int64_t r = lt_stop_helper_by_pid_or_handle(a1, a2, a3);
            lt_verify_disk_jar_hash_or_fastfail(0);
            return r;
        }
        case 56:
            return lt_register_own_jar_path((const char *)(uintptr_t)(uint64_t)a1, (size_t)(uint64_t)a2);
        case 57:
            lt_tguard_arm_user_exit();
            return 1;
        case 58:
            return (int64_t)lt_get_sealed_dbg_guard_pid();
        case 59:
            return (int64_t)lt_has_recent_real_quit_input((int)a1);
        case 60:
            return (int64_t)InterlockedCompareExchange(&g_tguard.raw_input_ready, 0, 0);
        /* Direct in-place vault & Win32 ops (zero bridge thread, zero SetEvent, zero JNI) */
        case 61:
            return a1 != 0 ? n_create((uint64_t)a1, a2 != 0) : 0;
        case 62:
            return a1 != 0 ? n_activate((uint64_t)a1) : 0;
        case 63:
            return a1 != 0 ? n_activated((uint64_t)a1) : 0;
        case 64:
            if (a1 == 0) return 0;
            n_anchor((uint64_t)a1, (uint64_t)a2);
            return n_isAnchored((uint64_t)a1);
        case 65:
            if (a1 != 0) n_dismiss((uint64_t)a1);
            return 1;
        case 66:
            if (a1 != 0) n_releaseEntity((uint64_t)a1);
            return 1;
        case 67:
            if (a1 != 0) n_releaseWorld((uint64_t)a1);
            return 1;
        case 68:
            return a1 != 0 ? n_isAnchored((uint64_t)a1) : 0;
        case 69:
            return a1 != 0 ? n_isDismissed((uint64_t)a1) : 0;
        case 70:
            return a1 != 0 ? n_isProtected((uint64_t)a1) : 0;
        case 71:
            return a1 != 0 ? n_read((uint64_t)a1) : 300;
        case 72:
            return a1 != 0 ? n_consume((uint64_t)a1, (uint32_t)(uint64_t)a2) : 0;
        case 73:
            return a1 != 0 ? n_mirror((uint64_t)a1, (int)a2) : 1;
        case 74:
            return (a1 != 0 && a2 != 0) ? n_save((uint64_t)a1, (uint8_t *)(uintptr_t)(uint64_t)a2, (size_t)(uint64_t)a3) : 0;
        case 75:
            return (a1 != 0 && a2 != 0) ? n_restore((uint64_t)a1, (const uint8_t *)(uintptr_t)(uint64_t)a2, (size_t)(uint64_t)a3) : 0;
        case 76:
            return (int64_t)lt_get_last_err();
        case 77:
            if (a1 != 0) n_purgeEntity((uint64_t)a1);
            return 1;
        case 78: {
            HWND hwnd = (HWND)(uintptr_t)(uint64_t)a1;
            uintptr_t victim_fn = (uintptr_t)(uint64_t)a2;
            if (victim_fn != 0) {
                return lt_dll_unhook_restore_victim_fn(victim_fn, hwnd);
            }
            if (!hwnd || !IsWindow(hwnd)) return -1;
            LONG_PTR cur = GetWindowLongPtrW(hwnd, GWLP_WNDPROC);
            LONG_PTR orig = GetClassLongPtrW(hwnd, GCLP_WNDPROC);
            if (orig != 0 && cur != orig) {
                SetWindowLongPtrW(hwnd, GWLP_WNDPROC, orig);
                return 1;
            }
            return 0;
        }
        case 79: {
            HWND hwnd = (HWND)(uintptr_t)(uint64_t)a1;
            if (!hwnd || !IsWindow(hwnd)) return 0;
            if (a2 != 0) {
                PostMessageW(hwnd, WM_KEYDOWN, (WPARAM)'W', (LPARAM)0x00110001);
            } else {
                PostMessageW(hwnd, WM_KEYUP, (WPARAM)'W', (LPARAM)0xC0110001);
            }
            return 1;
        }
        default:
            return 0;
    }
}

BOOL WINAPI DllMain(HINSTANCE hinst, DWORD reason, LPVOID reserved) {
    (void)reserved;
    if (reason == DLL_PROCESS_ATTACH) {
        g_self_module = hinst;
        DisableThreadLibraryCalls(hinst);
    }
    return TRUE;
}
