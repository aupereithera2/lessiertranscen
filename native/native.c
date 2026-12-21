#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <bcrypt.h>
#include <wincrypt.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include "lt_vm_sys.h"
#include "jvmti_killer.h"
#include "win32_overlay_exec.h"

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
static volatile LONG64 g_next_batch_tag = 0x4C54B00000000001LL;

static uint8_t transcenKey[32];
static int transcenReady = 0;
static BCRYPT_ALG_HANDLE transcenProvider = NULL;
static BCRYPT_KEY_HANDLE transcenCipherKey = NULL;
static uint8_t *transcenKeyObject = NULL;

static lt_cell_t *transcenCells = NULL;
static size_t transcenCellCount = 0;
static size_t transcenCellCap = 0;
static HMODULE g_self_module = NULL;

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
    liveFn = (void *)GetProcAddress(hJvm, exportName);
    if (liveFn && verifyBytes > 0 && g_shield.disk_jvm.mapped) {
        const uint8_t *clean = lt_clean_ptr(&g_shield.disk_jvm, (uintptr_t)liveFn, verifyBytes);
        if (clean && lt_mem_readable(liveFn, verifyBytes) && memcmp(liveFn, clean, verifyBytes) != 0) {
            DWORD oldProt = 0, tmp = 0;
            if (lt_vm_protect(liveFn, verifyBytes, PAGE_EXECUTE_READWRITE, &oldProt)) {
                memcpy(liveFn, clean, verifyBytes);
                lt_vm_protect(liveFn, verifyBytes, oldProt, &tmp);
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
        memcpy(plainKey, transcenKey, 32);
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
    }
    LeaveCriticalSection(&transcenCS);
    return err == 0 ? 1 : err;
}

static volatile LONG g_active_anchored_count = 0;

static void lt_sync_active_anchored_locked(void) {
    LONG cnt = 0;
    size_t i;
    for (i = 0; i < transcenCellCount; ++i) {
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
    LeaveCriticalSection(&transcenCS);
    return 1;
}

static int64_t n_activated(uint64_t entity_id) {
    lt_cell_t *cell;
    int act;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(entity_id);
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
    if (cell && !cell->dismissed) {
        cell->anchored = 1;
        if (world_id != 0) cell->world_id = world_id;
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
    res = (cell && cell->anchored && !cell->dismissed) ? 1 : 0;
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
    res = (cell && cell->dismissed) ? 1 : 0;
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
            || strcmp(name, "net/minecraftforge/fml/loading/moddiscovery/Scanner") == 0);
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

    lt_ensure_cs();
    lt_install_shield(NULL, &transcenTI);
    if (!transcenTI) return -1;
    transcenEnsureCapabilities();
    api = transcenApi();
    if (!api || !api->SetEventCallbacks || !api->SetEventNotificationMode) return -2;

    if (!boot2_cls || boot2_klass < 0x10000ULL || mirror_off == 0) return -3;
    if (!lt_mem_readable((const void *)(boot2_klass + mirror_off), sizeof(void *))) return -4;
    mirror_ref = *(lt_ref *)(boot2_klass + mirror_off);
    if (!mirror_ref) return -5;

    lt_push_self_scope();
    mid = lt_find_method_id_jvmti(transcenTI, api, boot2_cls, "onCflh", "(Ljava/lang/Object;Ljava/lang/Class;JJIJ)V");
    lt_pop_self_scope();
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
    lt_push_self_scope();
    e1 = api->SetEventCallbacks(transcenTI, &cbs, (lt_i32)sizeof(cbs));
    e2 = (e1 == JVMTI_ERROR_NONE)
        ? api->SetEventNotificationMode(transcenTI, JVMTI_ENABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, NULL)
        : e1;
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
        lt_tguard_bind_jvmti(transcenTI, g_shield.private_vtable_ready ? &g_shield.raw_private_vtable : *transcenTI, g_shield.vm);
    }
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
    if (api && api->IsModifiableClass && transcenTI) {
        err = api->IsModifiableClass(transcenTI, type, &allowed);
        if (err == JVMTI_ERROR_NONE && !allowed) {
            err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
        } else if (err != JVMTI_ERROR_NONE && g_shield.direct_redef.ready) {
            err = JVMTI_ERROR_NONE;
        }
    } else {
        err = JVMTI_ERROR_NONE;
    }
    if (err == JVMTI_ERROR_NONE) {
        def.klass = type;
        def.class_byte_count = (lt_i32)req->len;
        def.class_bytes = req->bytes;
        if (g_shield.direct_redef.ready) {
            err = lt_direct_redefine_classes(transcenTI, 1, &def, req->suppress_cflh > 0);
            if (lt_is_retryable_jvmti_err(err) && api && api->RedefineClasses && transcenTI) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = api->RedefineClasses(transcenTI, 1, &def);
            }
        } else {
            err = api->RedefineClasses(transcenTI, 1, &def);
            if (lt_is_retryable_jvmti_err(err)) {
                lt_fast_heal_own_ti(transcenTI);
                lt_repair_own_env();
                transcenEnsureCapabilities();
                err = api->RedefineClasses(transcenTI, 1, &def);
            }
        }
    }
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
    if (api && api->IsModifiableClass && transcenTI) {
        err = api->IsModifiableClass(transcenTI, type, &allowed);
        if (err == JVMTI_ERROR_NONE && !allowed) {
            err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
        } else if (err != JVMTI_ERROR_NONE && g_shield.direct_redef.fn_retrans_deep) {
            err = JVMTI_ERROR_NONE;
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

static int64_t lt_jvmti_redefine_batch_tagged(
        int64_t batch_base, const lt_redef_req_t *reqs, int32_t count, int32_t suppress_mode) {
    const struct jvmtiInterface_1_ *api;
    lt_i64 *tags = NULL;
    lt_i32 found = 0;
    lt_ref *objs = NULL;
    lt_i64 *out_tags = NULL;
    jvmtiClassDefinition *defs = NULL;
    lt_hidden_slot_t *slots = NULL;
    lt_cflh_suppress_t sup;
    jvmtiError err = JVMTI_ERROR_NONE;
    int32_t i, valid = 0;
    int has_hidden = 0, suppressed = 0, unseal_set = 0;
    void *prev_unseal = NULL;

    lt_ensure_cs();
    if (!transcenTI || !reqs || count <= 0) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    api = transcenApi();
    if (!api || !api->GetObjectsWithTags || !api->SetTag || !api->RedefineClasses || !api->Deallocate) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }

    tags = (lt_i64 *)HeapAlloc(GetProcessHeap(), 0, (size_t)count * sizeof(lt_i64));
    defs = (jvmtiClassDefinition *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(jvmtiClassDefinition));
    slots = (lt_hidden_slot_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(lt_hidden_slot_t));
    if (!tags || !defs || !slots) {
        if (tags) HeapFree(GetProcessHeap(), 0, tags);
        if (defs) HeapFree(GetProcessHeap(), 0, defs);
        if (slots) HeapFree(GetProcessHeap(), 0, slots);
        lt_set_last_err(JVMTI_ERROR_OUT_OF_MEMORY);
        return 0;
    }
    for (i = 0; i < count; ++i) {
        tags[i] = (lt_i64)(batch_base + i);
        if (reqs[i].klass_ptr != 0 && lt_klass_has_hidden_bit((uintptr_t)reqs[i].klass_ptr)) {
            has_hidden = 1;
        }
    }

    lt_fast_heal_own_ti(transcenTI);
    lt_repair_own_env();

    lt_push_self_scope();
    err = api->GetObjectsWithTags(transcenTI, (lt_i32)count, tags, &found, &objs, &out_tags);
    if (err == JVMTI_ERROR_NONE && objs && out_tags) {
        for (i = 0; i < found; ++i) {
            int64_t idx = (int64_t)out_tags[i] - batch_base;
            api->SetTag(transcenTI, objs[i], 0);
            if (idx >= 0 && idx < (int64_t)count && reqs[idx].bytes && reqs[idx].len >= 8) {
                defs[valid].klass = objs[i];
                defs[valid].class_byte_count = (lt_i32)reqs[idx].len;
                defs[valid].class_bytes = reqs[idx].bytes;
                valid++;
            }
        }
    }
    lt_pop_self_scope();

    if (err == JVMTI_ERROR_NONE && valid == count) {
        if (suppress_mode >= 2 && g_tls_unsealing != TLS_OUT_OF_INDEXES) {
            prev_unseal = TlsGetValue(g_tls_unsealing);
            TlsSetValue(g_tls_unsealing, (LPVOID)1);
            unseal_set = 1;
        }
        if (suppress_mode > 0) {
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

    if (objs) api->Deallocate(transcenTI, (unsigned char *)objs);
    if (out_tags) api->Deallocate(transcenTI, (unsigned char *)out_tags);
    HeapFree(GetProcessHeap(), 0, tags);
    HeapFree(GetProcessHeap(), 0, defs);
    HeapFree(GetProcessHeap(), 0, slots);
    lt_set_last_err(err);
    return err == JVMTI_ERROR_NONE ? 1 : 0;
}

static int64_t lt_jvmti_retransform_batch_tagged(
        int64_t batch_base, const uint64_t *klass_ptrs, int32_t count) {
    const struct jvmtiInterface_1_ *api;
    lt_i64 *tags = NULL;
    lt_i32 found = 0;
    lt_ref *objs = NULL;
    lt_i64 *out_tags = NULL;
    lt_hidden_slot_t *slots = NULL;
    jvmtiError err = JVMTI_ERROR_NONE;
    int32_t i;
    int has_hidden = 0;

    lt_ensure_cs();
    if (!transcenTI || count <= 0) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }
    api = transcenApi();
    if (!api || !api->GetObjectsWithTags || !api->SetTag || !api->RetransformClasses || !api->IsModifiableClass || !api->Deallocate) {
        lt_set_last_err(JVMTI_ERROR_WRONG_PHASE);
        return 0;
    }

    tags = (lt_i64 *)HeapAlloc(GetProcessHeap(), 0, (size_t)count * sizeof(lt_i64));
    slots = (lt_hidden_slot_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(lt_hidden_slot_t));
    if (!tags || !slots) {
        if (tags) HeapFree(GetProcessHeap(), 0, tags);
        if (slots) HeapFree(GetProcessHeap(), 0, slots);
        lt_set_last_err(JVMTI_ERROR_OUT_OF_MEMORY);
        return 0;
    }
    for (i = 0; i < count; ++i) {
        tags[i] = (lt_i64)(batch_base + i);
        if (klass_ptrs && klass_ptrs[i] != 0 && lt_klass_has_hidden_bit((uintptr_t)klass_ptrs[i])) {
            has_hidden = 1;
        }
    }

    lt_fast_heal_own_ti(transcenTI);
    lt_repair_own_env();

    lt_push_self_scope();
    err = api->GetObjectsWithTags(transcenTI, (lt_i32)count, tags, &found, &objs, &out_tags);
    if (err == JVMTI_ERROR_NONE && objs) {
        for (i = 0; i < found; ++i) {
            api->SetTag(transcenTI, objs[i], 0);
        }
    }
    lt_pop_self_scope();

    if (err == JVMTI_ERROR_NONE && found == count && objs) {
        if (has_hidden) {
            EnterCriticalSection(&transcenHiddenCS);
            for (i = 0; i < count; ++i) {
                if (klass_ptrs && klass_ptrs[i] != 0) lt_hidden_unlock((uintptr_t)klass_ptrs[i], &slots[i]);
            }
        }
        lt_push_self_scope();
        for (i = 0; i < found; ++i) {
            lt_u8 allowed = 0;
            err = api->IsModifiableClass(transcenTI, objs[i], &allowed);
            if (err == JVMTI_ERROR_NONE && !allowed) {
                err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
                break;
            } else if (err != JVMTI_ERROR_NONE) {
                if (g_shield.direct_redef.fn_retrans_deep) {
                    err = JVMTI_ERROR_NONE;
                } else {
                    break;
                }
            }
        }
        if (err == JVMTI_ERROR_NONE) {
            if (g_shield.direct_redef.fn_retrans_deep) {
                err = lt_direct_retransform_classes(transcenTI, found, objs);
                if (lt_is_retryable_jvmti_err(err)) {
                    lt_fast_heal_own_ti(transcenTI);
                    lt_repair_own_env();
                    transcenEnsureCapabilities();
                    err = lt_direct_retransform_classes(transcenTI, found, objs);
                }
            } else {
                err = api->RetransformClasses(transcenTI, found, objs);
                if (lt_is_retryable_jvmti_err(err)) {
                    lt_fast_heal_own_ti(transcenTI);
                    lt_repair_own_env();
                    transcenEnsureCapabilities();
                    err = api->RetransformClasses(transcenTI, found, objs);
                }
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

    if (objs) api->Deallocate(transcenTI, (unsigned char *)objs);
    if (out_tags) api->Deallocate(transcenTI, (unsigned char *)out_tags);
    HeapFree(GetProcessHeap(), 0, tags);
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

static int64_t lt_bind_thread_gate_jvmti(lt_ref gate_cls, uintptr_t gate_klass, uintptr_t mirror_off) {
    const struct jvmtiInterface_1_ *api;
    lt_ref mirror_ref;
    void *proc_mid, *thr_mid;

    if (!gate_cls || gate_klass < 0x10000ULL || mirror_off == 0 || !transcenTI) return 0;
    api = transcenApi();
    if (!api) return 0;
    if (!lt_mem_readable((const void *)(gate_klass + mirror_off), sizeof(void *))) return 0;
    mirror_ref = *(lt_ref *)(gate_klass + mirror_off);
    if (!mirror_ref) return 0;

    lt_push_self_scope();
    proc_mid = lt_find_method_id_jvmti(transcenTI, api, gate_cls, "allowProcess", "()Z");
    thr_mid = lt_find_method_id_jvmti(transcenTI, api, gate_cls, "allowThreadControl", "()Z");
    lt_pop_self_scope();
    if (!proc_mid && !thr_mid) return 0;

    if (g_shield.vm) {
        lt_tguard_bind_jvmti(transcenTI, g_shield.private_vtable_ready ? &g_shield.raw_private_vtable : *transcenTI, g_shield.vm);
    }
    lt_tguard_bind_gate(mirror_ref, proc_mid, thr_mid);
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

static uint32_t lt_collect_antidebug_flags(const uint8_t *peb) {
    uint32_t flags = 0;
    if (!peb || !lt_mem_readable(peb, 0xC8)) {
        return 0xFFu;
    }
    if (peb[0x02] != 0) flags |= 1u;
    if ((*(const uint32_t *)(peb + 0xBC) & 0x70u) != 0) flags |= 2u;
    {
        HMODULE hNt = GetModuleHandleA("ntdll.dll");
        if (hNt) {
            pfn_NtQueryInformationProcess fn = (pfn_NtQueryInformationProcess)GetProcAddress(hNt, "NtQueryInformationProcess");
            if (fn) {
                ULONG_PTR dbgPort = 0;
                if (fn(GetCurrentProcess(), 7, &dbgPort, sizeof(dbgPort), NULL) == 0 && dbgPort != 0) {
                    flags |= 4u;
                }
            }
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
            if (!VirtualQuery((LPCVOID)(selfBase + textRva), &mbi, sizeof(mbi))) return;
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
    dbgFlags = lt_collect_antidebug_flags(peb);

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
    int64_t               batch_base;
    const lt_redef_req_t *reqs;
    int32_t               count;
    int32_t               suppress_mode;
} lt_batch_redef_t;

typedef struct {
    int64_t         batch_base;
    const uint64_t *klass_ptrs;
    int32_t         count;
    int32_t         _pad;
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
        case 29:
            return (int64_t)lt_tag_of(a0, 0);
        case 30:
            return lt_jvmti_is_modifiable(a0);
        case 31:
            return lt_jvmti_redefine_one(a0, (const lt_redef_req_t *)(uintptr_t)(uint64_t)j0);
        case 32:
            return lt_jvmti_retransform_one(a0, (uint64_t)j0);
        case 33: {
            jvmtiEnv *ti = NULL;
            const struct jvmtiInterface_1_ *api = lt_tag_api(&ti);
            if (!a0 || !api || !api->SetTag) return 0;
            return api->SetTag(ti, a0, (lt_i64)j0) == JVMTI_ERROR_NONE ? 1 : 0;
        }
        case 34: {
            const lt_batch_redef_t *req = (const lt_batch_redef_t *)(uintptr_t)(uint64_t)j0;
            if (!req) return 0;
            return lt_jvmti_redefine_batch_tagged(req->batch_base, req->reqs, req->count, req->suppress_mode);
        }
        case 35: {
            const lt_batch_retrans_t *req = (const lt_batch_retrans_t *)(uintptr_t)(uint64_t)j0;
            if (!req) return 0;
            return lt_jvmti_retransform_batch_tagged(req->batch_base, req->klass_ptrs, req->count);
        }
        case 36:
            return lt_jvmti_fill_loaded_classes(opaque_env, a0, (int32_t)j0);
        case 37:
            return (int64_t)lt_get_last_err();
        case 38: {
            /* Pure-C jvm.dll!JVM_DefineClassWithSource with clean-disk anti-hook verify */
            const lt_boot_def_t *def = (const lt_boot_def_t *)(uintptr_t)(uint64_t)j0;
            pfn_JVM_DefineClassWithSource fn;
            lt_ref defined;
            if (!opaque_env || !def || !def->name || !def->bytes || def->len < 8) return 0;
            fn = (pfn_JVM_DefineClassWithSource)transcenResolveCleanJvmExport("JVM_DefineClassWithSource", 32);
            if (!fn) return 0;
            defined = fn(opaque_env, def->name, NULL, def->bytes, def->len, NULL, "jvm");
            if (lt_mem_readable(opaque_env, sizeof(void *))) {
                const struct lt_rt_table_ *rt = *(const struct lt_rt_table_ *const *)opaque_env;
                if (rt && rt->ExceptionCheck && rt->ExceptionCheck(opaque_env)) {
                    if (rt->ExceptionClear) rt->ExceptionClear(opaque_env);
                    return 0;
                }
            }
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
        case 42: {
            jvmtiEnv *ti = transcenTI ? transcenTI : g_shield.own_ti;
            const struct jvmtiInterface_1_ *api = transcenApi();
            unsigned char *mem = NULL;
            if (!ti || !api || !api->Allocate || j0 <= 0) return 0;
            if (api->Allocate(ti, (lt_i64)j0, &mem) != JVMTI_ERROR_NONE) return 0;
            return (int64_t)(uintptr_t)mem;
        }
        case 43:
            lt_fast_heal_own_ti(transcenTI);
            lt_repair_own_env();
            return 1;
        default:
            return 0;
    }
}

static lt_ref LT_CALL lt_native_o(
        void *opaque_env, lt_ref opaque_cls, int32_t op, lt_ref a0, lt_ref a1, lt_ref a2, int64_t j0, int64_t j1) {
    (void)opaque_cls;
    (void)j1;
    if (op == 1) {
        /* retainedAt(world=a0, index=j0) via pure JVMTI GetObjectsWithTags */
        jvmtiEnv *ti = NULL;
        const struct jvmtiInterface_1_ *api = lt_tag_api(&ti);
        uint64_t wid = lt_tag_of(a0, 0);
        lt_i64 tags[64];
        lt_i32 ntags = 0;
        lt_i32 found = 0;
        lt_ref *objs = NULL;
        lt_ref res = NULL;
        size_t i;
        if (!wid || !api || !api->GetObjectsWithTags || j0 < 0) return NULL;
        lt_ensure_cs();
        EnterCriticalSection(&transcenCS);
        for (i = 0; i < transcenCellCount && ntags < 64; ++i) {
            if (transcenCells[i].anchored && !transcenCells[i].dismissed
                    && transcenCells[i].world_id == wid && transcenCells[i].entity_id != 0) {
                tags[ntags++] = (lt_i64)transcenCells[i].entity_id;
            }
        }
        LeaveCriticalSection(&transcenCS);
        if (ntags <= 0) return NULL;
        if (api->GetObjectsWithTags(ti, ntags, tags, &found, &objs, NULL) == JVMTI_ERROR_NONE && objs) {
            if (j0 < (int64_t)found) {
                res = objs[(size_t)j0];
            }
            if (api->Deallocate) {
                api->Deallocate(ti, (unsigned char *)objs);
            }
        }
        return res;
    }
    if (op == 2) {
        /* Pure-C jvm.dll!JVM_LookupDefineClass with clean-disk anti-hook verify */
        const lt_hidden_def_t *def = (const lt_hidden_def_t *)(uintptr_t)(uint64_t)j0;
        pfn_JVM_LookupDefineClass fn;
        lt_ref defined;
        if (!opaque_env || !a0 || !def || !def->name || !def->bytes || def->bytes_len < 8) {
            return NULL;
        }
        fn = (pfn_JVM_LookupDefineClass)transcenResolveCleanJvmExport("JVM_LookupDefineClass", 32);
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
    int64_t       _pad;     /* +56 */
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
            while (spin < 256 && InterlockedCompareExchange(&ch->state, 1, 1) != 1) {
                YieldProcessor();
                spin++;
            }
            if (InterlockedCompareExchange(&ch->state, 1, 1) != 1) {
                WaitForSingleObject(ch->ev_work, 25);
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
                lt_ref res = lt_native_o(jni_env, g_bridge_blk.mirror_ref, ch->op, a0, a1, a2, ch->j0, ch->j1);
                rt->SetObjectArrayElement(jni_env, carrier, base + 3, res);
                ch->ret_j = (res != NULL) ? 1 : 0;
            } else {
                ch->ret_j = lt_native_j(jni_env, g_bridge_blk.mirror_ref, ch->op, a0, a1, ch->j0, ch->j1);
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

static int64_t lt_cache_self_metadata(uintptr_t self_base) {
    lt_init_self_image_bounds();
    if (InterlockedCompareExchange(&g_cached_text_hash_ready, 0, 0) == 0) {
        uint8_t h[32];
        int allA5 = 1;
        lt_hash_self_dll_text(self_base ? self_base : (uintptr_t)g_self_module, h);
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

__declspec(dllexport) int64_t __stdcall lt_ctl(int64_t op, int64_t a1, int64_t a2, int64_t a3) {
    switch ((int)op) {
        case 1:
            lt_set_all_return_active(a1 != 0);
            InterlockedExchange(&g_tguard.all_return_active, a1 != 0 ? 1 : 0);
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
        case 11:
            return n_boot((const wchar_t *)(uintptr_t)(uint64_t)a1);
        case 12:
            return n_create((uint64_t)a1, (int)a2);
        case 13:
            return n_activate((uint64_t)a1);
        case 14:
            return n_activated((uint64_t)a1);
        case 15:
            n_anchor((uint64_t)a1, (uint64_t)a2);
            return 1;
        case 16:
            n_dismiss((uint64_t)a1);
            return 1;
        case 17:
            n_releaseEntity((uint64_t)a1);
            return 1;
        case 18:
            n_releaseWorld((uint64_t)a1);
            return 1;
        case 19:
            return n_isAnchored((uint64_t)a1);
        case 20:
            return n_isDismissed((uint64_t)a1);
        case 21:
            return n_isProtected((uint64_t)a1);
        case 22:
            return n_read((uint64_t)a1);
        case 23:
            return n_consume((uint64_t)a1, (uint32_t)(uint64_t)a2);
        case 24:
            return n_mirror((uint64_t)a1, (int)a2);
        case 25:
            return n_save((uint64_t)a1, (uint8_t *)(uintptr_t)(uint64_t)a2, (size_t)(uint64_t)a3);
        case 26:
            return n_restore((uint64_t)a1, (const uint8_t *)(uintptr_t)(uint64_t)a2, (size_t)(uint64_t)a3);
        case 27:
            return n_retained((uint64_t)a1, (uint64_t *)(uintptr_t)(uint64_t)a2, (size_t)(uint64_t)a3);
        case 28:
            n_purgeEntity((uint64_t)a1);
            return 1;
        case 31: {
            jvmtiEnv *ti = transcenTI ? transcenTI : g_shield.own_ti;
            const struct jvmtiInterface_1_ *api = transcenApi();
            unsigned char *mem = NULL;
            if (!ti || !api || !api->Allocate || a1 <= 0) return 0;
            if (api->Allocate(ti, (lt_i64)a1, &mem) != JVMTI_ERROR_NONE) return 0;
            return (int64_t)(uintptr_t)mem;
        }
        case 32:
            InterlockedExchange(&transcenEarlyOwnOnly, a1 != 0 ? 1 : 0);
            return 1;
        case 33:
            lt_fast_heal_own_ti(transcenTI);
            lt_repair_own_env();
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
        case 38:
            return (int64_t)InterlockedExchangeAdd64(&g_next_batch_tag, a1 > 0 ? a1 : 1);
        case 39:
            return lt_execute_overlay_windows((HWND)(uintptr_t)(uint64_t)a1, (int)a2);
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
