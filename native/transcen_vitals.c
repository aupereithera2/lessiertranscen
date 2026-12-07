#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <bcrypt.h>
#include <wincrypt.h>
#include <jni.h>
#include <jvmti.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include "jvmti_runtime_guard.h"

typedef struct {
    jweak entity;
    jobject strong_ref;
    jweak world_ref;
    uint8_t *cipher;
    size_t cipher_len;
    int client;
    ULONGLONG next_allowed;
    int activated;
    int anchored;
    int dismissed;
} lt_cell_t;

static JavaVM *transcenVM = NULL;
static jvmtiEnv *transcenTI = NULL;
static jclass transcenPatcher = NULL;
static jmethodID transcenPatchMethod = NULL;
static jmethodID transcenFailureMethod = NULL;
static DWORD g_tls_patching = TLS_OUT_OF_INDEXES;
static DWORD g_tls_last_err = TLS_OUT_OF_INDEXES;
static CRITICAL_SECTION transcenCS;
static CRITICAL_SECTION transcenHiddenCS;
static volatile LONG transcenCSReady = 0;

#define LT_JVM_ACC_IS_HIDDEN_CLASS ((LONG)0x04000000L)
static ptrdiff_t g_klass_flags_off = -1;
static volatile LONG g_klass_flags_ready = 0;

typedef struct {
    volatile LONG *flag_word;
    int cleared;
} lt_hidden_slot_t;

static uint8_t transcenKey[32];
static int transcenReady = 0;
static BCRYPT_ALG_HANDLE transcenProvider = NULL;
static BCRYPT_KEY_HANDLE transcenCipherKey = NULL;
static uint8_t *transcenKeyObject = NULL;

static lt_cell_t *transcenCells = NULL;
static size_t transcenCellCount = 0;
static size_t transcenCellCap = 0;

static void lt_ensure_cs(void) {
    if (InterlockedCompareExchange(&transcenCSReady, 1, 0) == 0) {
        InitializeCriticalSection(&transcenCS);
        InitializeCriticalSection(&transcenHiddenCS);
        InterlockedExchange(&transcenCSReady, 2);
    } else {
        while (InterlockedCompareExchange(&transcenCSReady, 2, 2) != 2) Sleep(1);
    }
    if (g_tls_patching == TLS_OUT_OF_INDEXES) g_tls_patching = TlsAlloc();
    if (g_tls_last_err == TLS_OUT_OF_INDEXES) g_tls_last_err = TlsAlloc();
}

static ptrdiff_t lt_resolve_klass_flags_offset(void) {
    HMODULE hJvm;
    ptrdiff_t found = -1;
    if (InterlockedCompareExchange(&g_klass_flags_ready, 0, 0) != 0) {
        return g_klass_flags_off;
    }
    hJvm = GetModuleHandleA("jvm.dll");
    if (hJvm) {
        const void *pStructs = (const void *)GetProcAddress(hJvm, "gHotSpotVMStructs");
        const void *pStride  = (const void *)GetProcAddress(hJvm, "gHotSpotVMStructEntryArrayStride");
        const void *pTypeOff = (const void *)GetProcAddress(hJvm, "gHotSpotVMStructEntryTypeNameOffset");
        const void *pFldOff  = (const void *)GetProcAddress(hJvm, "gHotSpotVMStructEntryFieldNameOffset");
        const void *pOffOff  = (const void *)GetProcAddress(hJvm, "gHotSpotVMStructEntryOffsetOffset");
        if (pStructs && pStride && pTypeOff && pFldOff && pOffOff) {
            uintptr_t entry = *(const uintptr_t *)pStructs;
            uint64_t stride = *(const uint64_t *)pStride;
            uint64_t typeOff = *(const uint64_t *)pTypeOff;
            uint64_t fldOff  = *(const uint64_t *)pFldOff;
            uint64_t offOff  = *(const uint64_t *)pOffOff;
            if (entry && stride >= 16 && stride <= 256) {
                int i;
                for (i = 0; i < 65536; ++i) {
                    const char *fldName = *(const char *const *)(entry + (uintptr_t)fldOff);
                    const char *typeName;
                    if (!fldName) break;
                    typeName = *(const char *const *)(entry + (uintptr_t)typeOff);
                    if (typeName && strcmp(typeName, "Klass") == 0 && strcmp(fldName, "_access_flags") == 0) {
                        uint64_t val = *(const uint64_t *)(entry + (uintptr_t)offOff);
                        if (val > 0 && val < 4096) found = (ptrdiff_t)val;
                        break;
                    }
                    entry += (uintptr_t)stride;
                }
            }
        }
    }
    g_klass_flags_off = found;
    InterlockedExchange(&g_klass_flags_ready, 1);
    return found;
}

static int lt_klass_has_hidden_bit(uintptr_t klass_ptr) {
    ptrdiff_t off;
    volatile LONG *p;
    if (klass_ptr < 0x10000ULL) return 0;
    off = lt_resolve_klass_flags_offset();
    if (off <= 0) return 0;
    p = (volatile LONG *)(klass_ptr + (uintptr_t)off);
    return (InterlockedCompareExchange(p, 0, 0) & LT_JVM_ACC_IS_HIDDEN_CLASS) != 0;
}

static void lt_hidden_unlock(uintptr_t klass_ptr, lt_hidden_slot_t *slot) {
    ptrdiff_t off;
    volatile LONG *p;
    slot->flag_word = NULL;
    slot->cleared = 0;
    if (klass_ptr < 0x10000ULL) return;
    off = lt_resolve_klass_flags_offset();
    if (off <= 0) return;
    p = (volatile LONG *)(klass_ptr + (uintptr_t)off);
    for (;;) {
        LONG cur = InterlockedCompareExchange(p, 0, 0);
        LONG next;
        if ((cur & LT_JVM_ACC_IS_HIDDEN_CLASS) == 0) return;
        next = cur & ~LT_JVM_ACC_IS_HIDDEN_CLASS;
        if (InterlockedCompareExchange(p, next, cur) == cur) {
            slot->flag_word = p;
            slot->cleared = 1;
            return;
        }
    }
}

static void lt_hidden_relock(lt_hidden_slot_t *slot) {
    if (slot && slot->cleared && slot->flag_word) {
        InterlockedOr(slot->flag_word, LT_JVM_ACC_IS_HIDDEN_CLASS);
        slot->cleared = 0;
        slot->flag_word = NULL;
    }
}

static jvmtiError lt_get_last_err(void) {
    if (g_tls_last_err == TLS_OUT_OF_INDEXES) return JVMTI_ERROR_NONE;
    return (jvmtiError)(intptr_t)TlsGetValue(g_tls_last_err);
}

static void lt_set_last_err(jvmtiError err) {
    if (g_tls_last_err != TLS_OUT_OF_INDEXES) {
        TlsSetValue(g_tls_last_err, (LPVOID)(intptr_t)err);
    }
}

static const struct jvmtiInterface_1_ *transcenApi(void) {
    if (g_shield.true_vtable_ready) return &g_shield.true_vtable;
    return transcenTI ? *transcenTI : NULL;
}

static int transcenEnsureCapabilities(void) {
    const struct jvmtiInterface_1_ *api = transcenApi();
    jvmtiCapabilities caps, potential;
    jvmtiError err;
    if (!transcenTI || !api) return 0;
    memset(&caps, 0, sizeof(caps));
    memset(&potential, 0, sizeof(potential));
    lt_push_self_scope();
    api->GetPotentialCapabilities(transcenTI, &potential);
    if (!potential.can_retransform_classes) {
        lt_pop_self_scope();
        return 0;
    }
    caps.can_retransform_classes = 1;
    caps.can_retransform_any_class = potential.can_retransform_any_class;
    caps.can_generate_all_class_hook_events = potential.can_generate_all_class_hook_events;
    caps.can_redefine_classes = potential.can_redefine_classes;
    caps.can_redefine_any_class = potential.can_redefine_any_class;
    err = api->AddCapabilities(transcenTI, &caps);
    lt_pop_self_scope();
    return err == JVMTI_ERROR_NONE;
}

static void transcenFail(JNIEnv *env, const char *msg) {
    jclass cls = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (cls) {
        (*env)->ThrowNew(env, cls, msg ? msg : "err");
        (*env)->DeleteLocalRef(env, cls);
    }
}

static int transcenRandom(uint8_t *out, ULONG size) {
    return BCryptGenRandom(NULL, out, size, BCRYPT_USE_SYSTEM_PREFERRED_RNG) >= 0;
}

static int transcenCrypt(const uint8_t *in_buf, size_t in_len, int encrypt,
                         uint8_t **out_buf, size_t *out_len, const char **err_msg) {
    BCRYPT_AUTHENTICATED_CIPHER_MODE_INFO auth;
    uint8_t nonce[12], tag[16];
    const uint8_t *source;
    ULONG size, used = 0;
    uint8_t *res;
    NTSTATUS status;

    if (!transcenReady) { *err_msg = "e1"; return 0; }
    if (!transcenCipherKey) {
        ULONG objectSize = 0, copied = 0;
        uint8_t plainKey[32];
        if (BCryptOpenAlgorithmProvider(&transcenProvider, BCRYPT_AES_ALGORITHM, NULL, 0) < 0) { *err_msg = "e0"; return 0; }
        if (BCryptSetProperty(transcenProvider, BCRYPT_CHAINING_MODE, (PUCHAR)BCRYPT_CHAIN_MODE_GCM,
                              sizeof(BCRYPT_CHAIN_MODE_GCM), 0) < 0) { *err_msg = "e0"; return 0; }
        if (BCryptGetProperty(transcenProvider, BCRYPT_OBJECT_LENGTH, (PUCHAR)&objectSize,
                              sizeof(objectSize), &copied, 0) < 0) { *err_msg = "e0"; return 0; }
        transcenKeyObject = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, objectSize);
        if (!transcenKeyObject) { *err_msg = "e0"; return 0; }
        memcpy(plainKey, transcenKey, 32);
        if (!CryptUnprotectMemory(plainKey, 32, CRYPTPROTECTMEMORY_SAME_PROCESS)) {
            SecureZeroMemory(plainKey, sizeof(plainKey));
            *err_msg = "e2";
            return 0;
        }
        status = BCryptGenerateSymmetricKey(transcenProvider, &transcenCipherKey, transcenKeyObject,
                                            objectSize, plainKey, 32, 0);
        SecureZeroMemory(plainKey, sizeof(plainKey));
        if (status < 0) { *err_msg = "e0"; return 0; }
    }

    BCRYPT_INIT_AUTH_MODE_INFO(auth);
    if (encrypt) {
        if (!transcenRandom(nonce, sizeof(nonce))) { *err_msg = "e0"; return 0; }
        memset(tag, 0, sizeof(tag));
    } else {
        if (in_len < 28) { *err_msg = "e3"; return 0; }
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
    if (!res) { *err_msg = "e0"; return 0; }

    status = encrypt
        ? BCryptEncrypt(transcenCipherKey, (PUCHAR)source, size, &auth, NULL, 0, res + 28, size, &used, 0)
        : BCryptDecrypt(transcenCipherKey, (PUCHAR)source, size, &auth, NULL, 0, res, size, &used, 0);
    if (status < 0) {
        HeapFree(GetProcessHeap(), 0, res);
        *err_msg = "e0";
        return 0;
    }
    if (encrypt) {
        memcpy(res, nonce, 12);
        memcpy(res + 12, tag, 16);
    }
    *out_buf = res;
    return 1;
}

static lt_cell_t *transcenFind(JNIEnv *env, jobject entity) {
    size_t i;
    for (i = 0; i < transcenCellCount; ++i) {
        if ((*env)->IsSameObject(env, transcenCells[i].entity, entity)) {
            return &transcenCells[i];
        }
    }
    return NULL;
}

static int transcenReadCell(lt_cell_t *cell, int *out_hp, const char **err_msg) {
    uint8_t *plain = NULL;
    size_t plain_len = 0;
    int health = 0;
    if (!transcenCrypt(cell->cipher, cell->cipher_len, 0, &plain, &plain_len, err_msg)) return 0;
    if (plain_len != 4) {
        SecureZeroMemory(plain, plain_len);
        HeapFree(GetProcessHeap(), 0, plain);
        *err_msg = "e4";
        return 0;
    }
    memcpy(&health, plain, 4);
    SecureZeroMemory(plain, plain_len);
    HeapFree(GetProcessHeap(), 0, plain);
    if (health < 0 || health > 300) { *err_msg = "e5"; return 0; }
    *out_hp = health;
    return 1;
}

static int transcenWriteCell(lt_cell_t *cell, int health, const char **err_msg) {
    uint8_t val[4];
    uint8_t *enc = NULL;
    size_t enc_len = 0;
    memcpy(val, &health, 4);
    if (!transcenCrypt(val, 4, 1, &enc, &enc_len, err_msg)) {
        SecureZeroMemory(val, sizeof(val));
        return 0;
    }
    SecureZeroMemory(val, sizeof(val));
    if (cell->cipher) HeapFree(GetProcessHeap(), 0, cell->cipher);
    cell->cipher = enc;
    cell->cipher_len = enc_len;
    return 1;
}

static void JNICALL n_boot(JNIEnv *env, jclass cls, jstring file) {
    const jchar *wide;
    jsize wlen;
    wchar_t *wpath;
    HANDLE hf;
    const char *err = "e0";
    (void)cls;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    if (transcenReady) {
        LeaveCriticalSection(&transcenCS);
        return;
    }

    wide = (*env)->GetStringChars(env, file, NULL);
    wlen = (*env)->GetStringLength(env, file);
    wpath = (wchar_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, ((size_t)wlen + 1) * sizeof(wchar_t));
    if (!wide || !wpath) {
        if (wide) (*env)->ReleaseStringChars(env, file, wide);
        if (wpath) HeapFree(GetProcessHeap(), 0, wpath);
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, "e0");
        return;
    }
    memcpy(wpath, wide, (size_t)wlen * sizeof(wchar_t));
    (*env)->ReleaseStringChars(env, file, wide);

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
                    err = NULL;
                } else {
                    if (outb.pbData) LocalFree(outb.pbData);
                    err = "e6";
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
                        err = NULL;
                    } else {
                        err = "e8";
                    }
                    CloseHandle(wf);
                } else {
                    err = "e8";
                }
                LocalFree(outb.pbData);
            } else {
                err = "e7";
            }
        }
    }
    HeapFree(GetProcessHeap(), 0, wpath);

    if (!err && !CryptProtectMemory(transcenKey, 32, CRYPTPROTECTMEMORY_SAME_PROCESS)) {
        err = "e9";
    }
    if (!err) {
        transcenReady = 1;
    }
    LeaveCriticalSection(&transcenCS);
    if (err) transcenFail(env, err);
}

static void JNICALL n_create(JNIEnv *env, jclass cls, jobject entity, jboolean client) {
    size_t i = 0;
    const char *err = NULL;
    (void)cls;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    if (transcenFind(env, entity)) {
        LeaveCriticalSection(&transcenCS);
        return;
    }
    while (i < transcenCellCount) {
        if ((*env)->IsSameObject(env, transcenCells[i].entity, NULL)) {
            (*env)->DeleteWeakGlobalRef(env, transcenCells[i].entity);
            if (transcenCells[i].strong_ref) (*env)->DeleteGlobalRef(env, transcenCells[i].strong_ref);
            if (transcenCells[i].world_ref) (*env)->DeleteWeakGlobalRef(env, transcenCells[i].world_ref);
            if (transcenCells[i].cipher) HeapFree(GetProcessHeap(), 0, transcenCells[i].cipher);
            transcenCells[i] = transcenCells[transcenCellCount - 1];
            transcenCellCount--;
        } else {
            ++i;
        }
    }
    if (transcenCellCount == transcenCellCap) {
        size_t nextCap = transcenCellCap ? transcenCellCap * 2 : 16;
        lt_cell_t *nextArr = transcenCells
            ? (lt_cell_t *)HeapReAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, transcenCells, nextCap * sizeof(lt_cell_t))
            : (lt_cell_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, nextCap * sizeof(lt_cell_t));
        if (!nextArr) {
            LeaveCriticalSection(&transcenCS);
            transcenFail(env, "e0");
            return;
        }
        transcenCells = nextArr;
        transcenCellCap = nextCap;
    }
    {
        lt_cell_t *cell = &transcenCells[transcenCellCount++];
        memset(cell, 0, sizeof(*cell));
        cell->entity = (*env)->NewWeakGlobalRef(env, entity);
        cell->client = (client != 0);
        if (!transcenWriteCell(cell, 300, &err)) {
            (*env)->DeleteWeakGlobalRef(env, cell->entity);
            transcenCellCount--;
            LeaveCriticalSection(&transcenCS);
            transcenFail(env, err);
            return;
        }
    }
    LeaveCriticalSection(&transcenCS);
}

static jint JNICALL n_read(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    int hp = 300;
    const char *err = NULL;
    (void)cls;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (cell && !transcenReadCell(cell, &hp, &err)) {
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, err);
        return 0;
    }
    LeaveCriticalSection(&transcenCS);
    return hp;
}

static jboolean JNICALL n_consume(JNIEnv *env, jclass cls, jobject entity, jfloat amount) {
    lt_cell_t *cell;
    int value = 0;
    const char *err = NULL;
    (void)cls;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (!cell || cell->client || !(amount >= 1.0f) || GetTickCount64() < cell->next_allowed) {
        LeaveCriticalSection(&transcenCS);
        return JNI_FALSE;
    }
    if (!transcenReadCell(cell, &value, &err)) {
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, err);
        return JNI_FALSE;
    }
    if (value <= 0) {
        LeaveCriticalSection(&transcenCS);
        return JNI_FALSE;
    }
    if (!transcenWriteCell(cell, value - 1, &err)) {
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, err);
        return JNI_FALSE;
    }
    cell->next_allowed = GetTickCount64() + 250;
    LeaveCriticalSection(&transcenCS);
    return JNI_TRUE;
}

static void JNICALL n_mirror(JNIEnv *env, jclass cls, jobject entity, jint value) {
    lt_cell_t *cell;
    const char *err = NULL;
    (void)cls;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (cell && cell->client) {
        int clamped = value < 0 ? 0 : (value > 300 ? 300 : value);
        if (!transcenWriteCell(cell, clamped, &err)) {
            LeaveCriticalSection(&transcenCS);
            transcenFail(env, err);
            return;
        }
    }
    LeaveCriticalSection(&transcenCS);
}

static jbyteArray JNICALL n_save(JNIEnv *env, jclass cls, jobject entity, jlong most, jlong least) {
    lt_cell_t *cell;
    int hp = 0, magic = 0x4c545631;
    uint8_t plain[24];
    uint8_t *cipher = NULL;
    size_t cipher_len = 0;
    const char *err = NULL;
    jbyteArray out = NULL;
    (void)cls;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (!cell) {
        LeaveCriticalSection(&transcenCS);
        return NULL;
    }
    if (!transcenReadCell(cell, &hp, &err)) {
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, err);
        return NULL;
    }
    memcpy(plain, &most, 8);
    memcpy(plain + 8, &least, 8);
    memcpy(plain + 16, &hp, 4);
    memcpy(plain + 20, &magic, 4);
    if (!transcenCrypt(plain, 24, 1, &cipher, &cipher_len, &err)) {
        SecureZeroMemory(plain, sizeof(plain));
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, err);
        return NULL;
    }
    SecureZeroMemory(plain, sizeof(plain));
    out = (*env)->NewByteArray(env, (jsize)cipher_len);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, (jsize)cipher_len, (const jbyte *)cipher);
    HeapFree(GetProcessHeap(), 0, cipher);
    LeaveCriticalSection(&transcenCS);
    return out;
}

static jboolean JNICALL n_restore(JNIEnv *env, jclass cls, jobject entity, jbyteArray snapshot, jlong most, jlong least) {
    lt_cell_t *cell;
    jsize slen;
    uint8_t *cbuf = NULL, *plain = NULL;
    size_t plen = 0;
    int hp = 0, magic = 0, valid;
    const char *err = NULL;
    (void)cls;

    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (!cell) { LeaveCriticalSection(&transcenCS); transcenFail(env, "r0"); return JNI_FALSE; }
    if (cell->client || cell->activated) { LeaveCriticalSection(&transcenCS); transcenFail(env, "r1"); return JNI_FALSE; }
    if (!snapshot) { LeaveCriticalSection(&transcenCS); transcenFail(env, "r2"); return JNI_FALSE; }

    slen = (*env)->GetArrayLength(env, snapshot);
    cbuf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, slen > 0 ? (size_t)slen : 1);
    if (!cbuf) { LeaveCriticalSection(&transcenCS); transcenFail(env, "e0"); return JNI_FALSE; }
    (*env)->GetByteArrayRegion(env, snapshot, 0, slen, (jbyte *)cbuf);
    if ((*env)->ExceptionCheck(env)) {
        HeapFree(GetProcessHeap(), 0, cbuf);
        LeaveCriticalSection(&transcenCS);
        return JNI_FALSE;
    }
    if (!transcenCrypt(cbuf, (size_t)slen, 0, &plain, &plen, &err)) {
        HeapFree(GetProcessHeap(), 0, cbuf);
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, err);
        return JNI_FALSE;
    }
    HeapFree(GetProcessHeap(), 0, cbuf);

    if (plen != 24) {
        SecureZeroMemory(plain, plen);
        HeapFree(GetProcessHeap(), 0, plain);
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, "r3");
        return JNI_FALSE;
    }
    memcpy(&hp, plain + 16, 4);
    memcpy(&magic, plain + 20, 4);
    valid = (memcmp(plain, &most, 8) == 0) && (memcmp(plain + 8, &least, 8) == 0) &&
            (magic == 0x4c545631) && (hp >= 0 && hp <= 300);
    SecureZeroMemory(plain, plen);
    HeapFree(GetProcessHeap(), 0, plain);
    if (!valid) {
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, "r4");
        return JNI_FALSE;
    }
    if (!transcenWriteCell(cell, hp, &err)) {
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, err);
        return JNI_FALSE;
    }
    LeaveCriticalSection(&transcenCS);
    return JNI_TRUE;
}

static void JNICALL transcenClassHook(jvmtiEnv *ti, JNIEnv *env, jclass type, jobject loader,
                                      const char *name, jobject pd, jint size,
                                      const unsigned char *bytes, jint *outSize, unsigned char **out) {
    jbyteArray data;
    (void)pd;
    if (!transcenPatcher || !name) return;
    if (g_tls_patching != TLS_OUT_OF_INDEXES && TlsGetValue(g_tls_patching)) return;
    if (strncmp(name, "com/sun/jna/", 12) == 0) return;
    if (strstr(name, "$$Lambda") || strstr(name, "$Lambda$")) return;
    if (strncmp(name, "net/minecraft/lessiertranscen/", 30) == 0 && (strstr(name, "+0x") || strstr(name, "/0x"))) return;
    if (!type && (strstr(name, "+0x") || strstr(name, "/0x"))) return;
    if (strncmp(name, "software/bernie/geckolib/", 25) == 0) return;
    if (strncmp(name, "java/", 5) == 0 || strncmp(name, "jdk/", 4) == 0 || strncmp(name, "sun/", 4) == 0 ||
        strncmp(name, "com/sun/", 8) == 0 || strncmp(name, "org/objectweb/", 14) == 0 ||
        strncmp(name, "org/spongepowered/", 17) == 0 || strncmp(name, "cpw/", 4) == 0 ||
        (strncmp(name, "net/minecraftforge/", 19) == 0 && strcmp(name, "net/minecraftforge/client/gui/overlay/ForgeGui") != 0 && strncmp(name, "net/minecraftforge/server/command/", 34) != 0) ||
        strncmp(name, "com/mojang/", 11) == 0) return;
    if (strncmp(name, "net/minecraft/lessiertranscen/nativecore/", 41) == 0 ||
        strncmp(name, "net/minecraft/lessiertranscen/boot/", 35) == 0) return;

    if (g_tls_patching != TLS_OUT_OF_INDEXES) TlsSetValue(g_tls_patching, (LPVOID)1);
    data = (*env)->NewByteArray(env, size);
    if (data) {
        jbyteArray result;
        (*env)->SetByteArrayRegion(env, data, 0, size, (const jbyte *)bytes);
        result = (jbyteArray)(*env)->CallStaticObjectMethod(env, transcenPatcher, transcenPatchMethod, loader, type, data);
        if ((*env)->ExceptionCheck(env)) {
            jthrowable failure = (*env)->ExceptionOccurred(env);
            jstring className;
            (*env)->ExceptionClear(env);
            className = (*env)->NewStringUTF(env, name);
            if (className && transcenFailureMethod) {
                (*env)->CallStaticVoidMethod(env, transcenPatcher, transcenFailureMethod, className, loader, type, failure);
            }
            (*env)->FatalError(env, "f0");
        } else if (result) {
            jsize length = (*env)->GetArrayLength(env, result);
            unsigned char *memory = NULL;
            const struct jvmtiInterface_1_ *api = transcenApi();
            jvmtiError aerr;
            lt_push_self_scope();
            aerr = api ? api->Allocate(ti, length, &memory) : (*ti)->Allocate(ti, length, &memory);
            lt_pop_self_scope();
            if (aerr != JVMTI_ERROR_NONE) (*env)->FatalError(env, "f1");
            (*env)->GetByteArrayRegion(env, result, 0, length, (jbyte *)memory);
            if ((*env)->ExceptionCheck(env)) (*env)->FatalError(env, "f2");
            *outSize = length;
            *out = memory;
            (*env)->DeleteLocalRef(env, result);
        }
        (*env)->DeleteLocalRef(env, data);
    } else {
        (*env)->FatalError(env, "f3");
    }
    if (g_tls_patching != TLS_OUT_OF_INDEXES) TlsSetValue(g_tls_patching, NULL);
}

static jboolean JNICALL n_install(JNIEnv *env, jclass cls, jclass patcher) {
    const struct jvmtiInterface_1_ *api;
    jvmtiEventCallbacks callbacks;
    jvmtiError e1, e2;
    (void)cls;
    lt_ensure_cs();
    if (!transcenTI) return JNI_FALSE;
    if (!transcenEnsureCapabilities()) return JNI_FALSE;
    api = transcenApi();
    if (!api) return JNI_FALSE;
    transcenPatcher = (jclass)(*env)->NewGlobalRef(env, patcher);
    transcenPatchMethod = (*env)->GetStaticMethodID(env, patcher, "transcenPatch",
                                                    "(Ljava/lang/ClassLoader;Ljava/lang/Class;[B)[B");
    if (!transcenPatchMethod) return JNI_FALSE;
    transcenFailureMethod = (*env)->GetStaticMethodID(env, patcher, "transcenTransformFailed",
                                                      "(Ljava/lang/String;Ljava/lang/ClassLoader;Ljava/lang/Class;Ljava/lang/Throwable;)V");
    if (!transcenFailureMethod) return JNI_FALSE;
    memset(&callbacks, 0, sizeof(callbacks));
    callbacks.ClassFileLoadHook = transcenClassHook;
    lt_push_self_scope();
    e1 = api->SetEventCallbacks(transcenTI, &callbacks, sizeof(callbacks));
    e2 = (e1 == JVMTI_ERROR_NONE)
        ? api->SetEventNotificationMode(transcenTI, JVMTI_ENABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, NULL)
        : e1;
    lt_pop_self_scope();
    return (e1 == JVMTI_ERROR_NONE && e2 == JVMTI_ERROR_NONE) ? JNI_TRUE : JNI_FALSE;
}

static jboolean JNICALL n_retransform0(JNIEnv *env, jclass cls, jclass type, jlong klassPtr) {
    const struct jvmtiInterface_1_ *api = transcenApi();
    jboolean allowed = JNI_FALSE;
    jvmtiError err;
    lt_hidden_slot_t slot;
    int locked = 0;
    (void)env; (void)cls;
    if (!transcenTI || !api || !type) { lt_set_last_err(JVMTI_ERROR_WRONG_PHASE); return JNI_FALSE; }
    lt_ensure_cs();
    slot.flag_word = NULL;
    slot.cleared = 0;
    if (klassPtr != 0 && lt_klass_has_hidden_bit((uintptr_t)(uint64_t)klassPtr)) {
        EnterCriticalSection(&transcenHiddenCS);
        locked = 1;
        lt_hidden_unlock((uintptr_t)(uint64_t)klassPtr, &slot);
    }
    lt_push_self_scope();
    err = api->IsModifiableClass(transcenTI, type, &allowed);
    if (err == JVMTI_ERROR_NONE && !allowed) err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
    if (err == JVMTI_ERROR_NONE) {
        err = api->RetransformClasses(transcenTI, 1, &type);
    }
    lt_pop_self_scope();
    lt_hidden_relock(&slot);
    if (locked) LeaveCriticalSection(&transcenHiddenCS);
    lt_set_last_err(err);
    return err == JVMTI_ERROR_NONE ? JNI_TRUE : JNI_FALSE;
}

static jstring JNICALL n_retransformFailure(JNIEnv *env, jclass cls) {
    char buf[32];
    (void)cls;
    _snprintf(buf, sizeof(buf), "%d", (int)lt_get_last_err());
    return (*env)->NewStringUTF(env, buf);
}

static jboolean JNICALL n_retransformBatch0(JNIEnv *env, jclass cls, jobjectArray input, jlongArray klassPtrs) {
    const struct jvmtiInterface_1_ *api = transcenApi();
    jsize count, i;
    jclass *arr;
    jlong *ptrs = NULL;
    lt_hidden_slot_t *slots = NULL;
    int hasHidden = 0;
    jvmtiError err = JVMTI_ERROR_NONE;
    (void)cls;
    if (!transcenTI || !api || !input) return JNI_FALSE;
    lt_ensure_cs();
    count = (*env)->GetArrayLength(env, input);
    arr = count > 0 ? (jclass *)HeapAlloc(GetProcessHeap(), 0, (size_t)count * sizeof(jclass)) : NULL;
    if (count > 0 && !arr) return JNI_FALSE;
    if (count > 0 && klassPtrs && (*env)->GetArrayLength(env, klassPtrs) >= count) {
        ptrs = (jlong *)HeapAlloc(GetProcessHeap(), 0, (size_t)count * sizeof(jlong));
        slots = (lt_hidden_slot_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, (size_t)count * sizeof(lt_hidden_slot_t));
        if (ptrs && slots) {
            (*env)->GetLongArrayRegion(env, klassPtrs, 0, count, ptrs);
            for (i = 0; i < count; ++i) {
                if (ptrs[i] != 0 && lt_klass_has_hidden_bit((uintptr_t)(uint64_t)ptrs[i])) { hasHidden = 1; break; }
            }
        }
    }

    if (hasHidden) {
        EnterCriticalSection(&transcenHiddenCS);
        for (i = 0; i < count; ++i) {
            if (ptrs[i] != 0) lt_hidden_unlock((uintptr_t)(uint64_t)ptrs[i], &slots[i]);
        }
    }

    lt_push_self_scope();
    for (i = 0; i < count; ++i) {
        jclass type = (jclass)(*env)->GetObjectArrayElement(env, input, i);
        jboolean allowed = JNI_FALSE;
        err = type ? api->IsModifiableClass(transcenTI, type, &allowed) : JVMTI_ERROR_INVALID_CLASS;
        if (err != JVMTI_ERROR_NONE || !allowed) {
            jsize k;
            if (err == JVMTI_ERROR_NONE) err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
            lt_set_last_err(err);
            if (type) (*env)->DeleteLocalRef(env, type);
            for (k = 0; k < i; ++k) (*env)->DeleteLocalRef(env, arr[k]);
            lt_pop_self_scope();
            if (hasHidden) {
                for (k = 0; k < count; ++k) lt_hidden_relock(&slots[k]);
                LeaveCriticalSection(&transcenHiddenCS);
            }
            if (ptrs) HeapFree(GetProcessHeap(), 0, ptrs);
            if (slots) HeapFree(GetProcessHeap(), 0, slots);
            HeapFree(GetProcessHeap(), 0, arr);
            return JNI_FALSE;
        }
        arr[i] = type;
    }
    err = count > 0 ? api->RetransformClasses(transcenTI, count, arr) : JVMTI_ERROR_NONE;
    lt_pop_self_scope();
    if (hasHidden) {
        for (i = 0; i < count; ++i) lt_hidden_relock(&slots[i]);
        LeaveCriticalSection(&transcenHiddenCS);
    }
    lt_set_last_err(err);
    for (i = 0; i < count; ++i) (*env)->DeleteLocalRef(env, arr[i]);
    if (ptrs) HeapFree(GetProcessHeap(), 0, ptrs);
    if (slots) HeapFree(GetProcessHeap(), 0, slots);
    if (arr) HeapFree(GetProcessHeap(), 0, arr);
    return err == JVMTI_ERROR_NONE ? JNI_TRUE : JNI_FALSE;
}

static jobjectArray JNICALL n_loadedClasses(JNIEnv *env, jclass cls) {
    const struct jvmtiInterface_1_ *api = transcenApi();
    jint count = 0, i;
    jclass *classes = NULL;
    jclass clsClass;
    jobjectArray result;
    (void)cls;
    if (!transcenTI || !api) return NULL;
    lt_push_self_scope();
    if (api->GetLoadedClasses(transcenTI, &count, &classes) != JVMTI_ERROR_NONE) {
        lt_pop_self_scope();
        return NULL;
    }
    clsClass = (*env)->FindClass(env, "java/lang/Class");
    result = (*env)->NewObjectArray(env, count, clsClass, NULL);
    for (i = 0; i < count; ++i) {
        if (result) (*env)->SetObjectArrayElement(env, result, i, classes[i]);
        (*env)->DeleteLocalRef(env, classes[i]);
    }
    api->Deallocate(transcenTI, (unsigned char *)classes);
    lt_pop_self_scope();
    if (clsClass) (*env)->DeleteLocalRef(env, clsClass);
    return result;
}

static void JNICALL n_activate(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    (void)cls;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (!cell) {
        LeaveCriticalSection(&transcenCS);
        transcenFail(env, "a0");
        return;
    }
    cell->activated = 1;
    LeaveCriticalSection(&transcenCS);
}

static jboolean JNICALL n_activated(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    int act;
    (void)cls;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    act = (cell && cell->activated) ? 1 : 0;
    LeaveCriticalSection(&transcenCS);
    return act ? JNI_TRUE : JNI_FALSE;
}

static void JNICALL n_anchor(JNIEnv *env, jclass cls, jobject entity, jobject world) {
    lt_cell_t *cell;
    (void)cls;
    if (!entity) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (cell && !cell->dismissed) {
        cell->anchored = 1;
        if (!cell->strong_ref) {
            cell->strong_ref = (*env)->NewGlobalRef(env, entity);
        }
        if (world) {
            if (cell->world_ref) (*env)->DeleteWeakGlobalRef(env, cell->world_ref);
            cell->world_ref = (*env)->NewWeakGlobalRef(env, world);
        }
    }
    LeaveCriticalSection(&transcenCS);
}

static void JNICALL n_dismiss(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    (void)cls;
    if (!entity) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (cell) {
        cell->dismissed = 1;
        cell->anchored = 0;
        if (cell->strong_ref) {
            (*env)->DeleteGlobalRef(env, cell->strong_ref);
            cell->strong_ref = NULL;
        }
        if (cell->world_ref) {
            (*env)->DeleteWeakGlobalRef(env, cell->world_ref);
            cell->world_ref = NULL;
        }
    }
    LeaveCriticalSection(&transcenCS);
}

static void JNICALL n_releaseEntity(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    (void)cls;
    if (!entity) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (cell) {
        if (cell->strong_ref) {
            (*env)->DeleteGlobalRef(env, cell->strong_ref);
            cell->strong_ref = NULL;
        }
        if (cell->world_ref) {
            (*env)->DeleteWeakGlobalRef(env, cell->world_ref);
            cell->world_ref = NULL;
        }
    }
    LeaveCriticalSection(&transcenCS);
}

static void JNICALL n_releaseWorld(JNIEnv *env, jclass cls, jobject world) {
    size_t i;
    (void)cls;
    if (!world) return;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    for (i = 0; i < transcenCellCount; ++i) {
        if (transcenCells[i].world_ref && (*env)->IsSameObject(env, transcenCells[i].world_ref, world)) {
            if (transcenCells[i].strong_ref) {
                (*env)->DeleteGlobalRef(env, transcenCells[i].strong_ref);
                transcenCells[i].strong_ref = NULL;
            }
            (*env)->DeleteWeakGlobalRef(env, transcenCells[i].world_ref);
            transcenCells[i].world_ref = NULL;
        }
    }
    LeaveCriticalSection(&transcenCS);
}

static jboolean JNICALL n_isAnchored(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    int res;
    (void)cls;
    if (!entity) return JNI_FALSE;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    res = (cell && cell->anchored && !cell->dismissed) ? 1 : 0;
    LeaveCriticalSection(&transcenCS);
    return res ? JNI_TRUE : JNI_FALSE;
}

static jboolean JNICALL n_isDismissed(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    int res;
    (void)cls;
    if (!entity) return JNI_FALSE;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    res = (cell && cell->dismissed) ? 1 : 0;
    LeaveCriticalSection(&transcenCS);
    return res ? JNI_TRUE : JNI_FALSE;
}

static jboolean JNICALL n_isProtected(JNIEnv *env, jclass cls, jobject entity) {
    lt_cell_t *cell;
    int hp = 0;
    const char *err = NULL;
    int ok = 0;
    (void)cls;
    if (!entity) return JNI_FALSE;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    cell = transcenFind(env, entity);
    if (cell && cell->anchored && !cell->dismissed) {
        if (transcenReadCell(cell, &hp, &err) && hp > 0) {
            ok = 1;
        }
    }
    LeaveCriticalSection(&transcenCS);
    return ok ? JNI_TRUE : JNI_FALSE;
}

static jobjectArray JNICALL n_retained(JNIEnv *env, jclass cls, jobject world) {
    jobject *matched = NULL;
    size_t i, count = 0;
    jclass objCls;
    jobjectArray out = NULL;
    (void)cls;
    if (!world) return NULL;
    lt_ensure_cs();
    EnterCriticalSection(&transcenCS);
    if (transcenCellCount > 0) {
        matched = (jobject *)HeapAlloc(GetProcessHeap(), 0, transcenCellCount * sizeof(jobject));
        if (matched) {
            for (i = 0; i < transcenCellCount; ++i) {
                lt_cell_t *c = &transcenCells[i];
                int hp = 0;
                const char *err = NULL;
                if (!c->strong_ref || !c->anchored || c->dismissed || !c->world_ref) continue;
                if (!(*env)->IsSameObject(env, c->world_ref, world)) continue;
                if (!transcenReadCell(c, &hp, &err) || hp <= 0) continue;
                matched[count++] = (*env)->NewLocalRef(env, c->strong_ref);
            }
        }
    }
    LeaveCriticalSection(&transcenCS);
    if (count > 0 && matched) {
        objCls = (*env)->FindClass(env, "java/lang/Object");
        if (objCls) {
            out = (*env)->NewObjectArray(env, (jsize)count, objCls, NULL);
            if (out) {
                for (i = 0; i < count; ++i) {
                    if (matched[i]) (*env)->SetObjectArrayElement(env, out, (jsize)i, matched[i]);
                }
            }
            (*env)->DeleteLocalRef(env, objCls);
        }
    }
    if (matched) {
        for (i = 0; i < count; ++i) {
            if (matched[i]) (*env)->DeleteLocalRef(env, matched[i]);
        }
        HeapFree(GetProcessHeap(), 0, matched);
    }
    return out;
}

static jboolean JNICALL n_isModifiable(JNIEnv *env, jclass cls, jclass type) {
    const struct jvmtiInterface_1_ *api = transcenApi();
    jboolean allowed = JNI_FALSE;
    jvmtiError err;
    (void)env; (void)cls;
    if (!transcenTI || !api || !type) return JNI_FALSE;
    lt_push_self_scope();
    err = api->IsModifiableClass(transcenTI, type, &allowed);
    lt_pop_self_scope();
    return (err == JVMTI_ERROR_NONE && allowed) ? JNI_TRUE : JNI_FALSE;
}

static jboolean n_redefine_impl(JNIEnv *env, jclass type, jbyteArray bytes, jlong klassPtr) {
    const struct jvmtiInterface_1_ *api = transcenApi();
    jboolean allowed = JNI_FALSE;
    jsize len;
    uint8_t *data = NULL;
    jvmtiClassDefinition def;
    jvmtiError err;
    lt_hidden_slot_t slot;
    int locked = 0;
    if (!transcenTI || !api || !type || !bytes) { lt_set_last_err(JVMTI_ERROR_WRONG_PHASE); return JNI_FALSE; }
    lt_ensure_cs();
    slot.flag_word = NULL;
    slot.cleared = 0;
    len = (*env)->GetArrayLength(env, bytes);
    data = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, len > 0 ? (size_t)len : 1);
    if (!data) { lt_set_last_err(JVMTI_ERROR_OUT_OF_MEMORY); return JNI_FALSE; }
    (*env)->GetByteArrayRegion(env, bytes, 0, len, (jbyte *)data);
    if (klassPtr != 0 && lt_klass_has_hidden_bit((uintptr_t)(uint64_t)klassPtr)) {
        EnterCriticalSection(&transcenHiddenCS);
        locked = 1;
        lt_hidden_unlock((uintptr_t)(uint64_t)klassPtr, &slot);
    }
    lt_push_self_scope();
    err = api->IsModifiableClass(transcenTI, type, &allowed);
    if (err == JVMTI_ERROR_NONE && !allowed) err = JVMTI_ERROR_UNMODIFIABLE_CLASS;
    if (err == JVMTI_ERROR_NONE) {
        def.klass = type;
        def.class_byte_count = len;
        def.class_bytes = data;
        err = api->RedefineClasses(transcenTI, 1, &def);
    }
    lt_pop_self_scope();
    lt_hidden_relock(&slot);
    if (locked) LeaveCriticalSection(&transcenHiddenCS);
    HeapFree(GetProcessHeap(), 0, data);
    lt_set_last_err(err);
    return err == JVMTI_ERROR_NONE ? JNI_TRUE : JNI_FALSE;
}

static jboolean JNICALL n_redefine0(JNIEnv *env, jclass cls, jclass type, jbyteArray bytes, jlong klassPtr) {
    (void)cls;
    return n_redefine_impl(env, type, bytes, klassPtr);
}

static jboolean JNICALL n_redefine_boot(JNIEnv *env, jclass cls, jclass type, jbyteArray bytes) {
    lt_cflh_suppress_t sup;
    jboolean ok;
    (void)cls;
    lt_suppress_foreign_cflh_begin(&sup);
    ok = n_redefine_impl(env, type, bytes, 0);
    lt_suppress_foreign_cflh_end(&sup);
    return ok;
}

static void JNICALL n_setAllReturnActive(JNIEnv *env, jclass cls, jboolean active) {
    (void)env; (void)cls;
    lt_set_all_return_active(active != 0);
}

typedef jclass (JNICALL *pfn_JVM_LookupDefineClass)(
    JNIEnv *env, jclass lookup, const char *name,
    const jbyte *buf, jsize len, jobject pd,
    jboolean init, jint flags, jobject classData);

static pfn_JVM_LookupDefineClass transcenLookupDefineClass = NULL;

static void *transcenResolveCleanJvmExport(const char *exportName, size_t verifyBytes) {
    void *liveFn = NULL;
    if (!exportName) return NULL;
    if (lt_load_disk_jvm_image(&g_shield.disk_jvm)) {
        const uint8_t *mapped = g_shield.disk_jvm.mapped;
        const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)mapped;
        const IMAGE_NT_HEADERS64 *nt = (const IMAGE_NT_HEADERS64 *)(mapped + dos->e_lfanew);
        IMAGE_DATA_DIRECTORY expDir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
        if (expDir.VirtualAddress != 0 && expDir.VirtualAddress + sizeof(IMAGE_EXPORT_DIRECTORY) <= g_shield.disk_jvm.image_size) {
            const IMAGE_EXPORT_DIRECTORY *exp = (const IMAGE_EXPORT_DIRECTORY *)(mapped + expDir.VirtualAddress);
            const uint32_t *names = (const uint32_t *)(mapped + exp->AddressOfNames);
            const uint16_t *ords = (const uint16_t *)(mapped + exp->AddressOfNameOrdinals);
            const uint32_t *funcs = (const uint32_t *)(mapped + exp->AddressOfFunctions);
            DWORD i;
            for (i = 0; i < exp->NumberOfNames; ++i) {
                if (names[i] < g_shield.disk_jvm.image_size) {
                    const char *cur = (const char *)(mapped + names[i]);
                    if (strcmp(cur, exportName) == 0) {
                        uint16_t ord = ords[i];
                        if (ord < exp->NumberOfFunctions) {
                            uint32_t rva = funcs[ord];
                            if (rva != 0 && rva < g_shield.disk_jvm.image_size) {
                                liveFn = (void *)(g_shield.disk_jvm.base + rva);
                            }
                        }
                        break;
                    }
                }
            }
        }
    }
    if (!liveFn) {
        HMODULE hJvm = GetModuleHandleA("jvm.dll");
        if (hJvm) {
            liveFn = (void *)GetProcAddress(hJvm, exportName);
        }
    }
    if (liveFn && verifyBytes > 0 && g_shield.disk_jvm.mapped) {
        const uint8_t *clean = lt_clean_ptr(&g_shield.disk_jvm, (uintptr_t)liveFn, verifyBytes);
        if (clean && lt_mem_readable(liveFn, verifyBytes) && memcmp(liveFn, clean, verifyBytes) != 0) {
            DWORD oldProt = 0, tmp = 0;
            if (VirtualProtect(liveFn, verifyBytes, PAGE_EXECUTE_READWRITE, &oldProt)) {
                memcpy(liveFn, clean, verifyBytes);
                VirtualProtect(liveFn, verifyBytes, oldProt, &tmp);
                FlushInstructionCache(GetCurrentProcess(), liveFn, verifyBytes);
            }
        }
    }
    return liveFn;
}

static jclass JNICALL n_defineHiddenClass(
        JNIEnv *env, jclass cls, jclass lookupHost, jstring internalName,
        jbyteArray bytes, jobject pd, jint flags) {
    const char *cname;
    jsize len;
    jbyte *buf;
    jclass defined;
    (void)cls;
    if (!lookupHost || !internalName || !bytes) return NULL;
    transcenLookupDefineClass = (pfn_JVM_LookupDefineClass)transcenResolveCleanJvmExport("JVM_LookupDefineClass", 32);
    if (!transcenLookupDefineClass) return NULL;
    len = (*env)->GetArrayLength(env, bytes);
    if (len < 8) return NULL;
    cname = (*env)->GetStringUTFChars(env, internalName, NULL);
    if (!cname) return NULL;
    buf = (jbyte *)HeapAlloc(GetProcessHeap(), 0, (size_t)len);
    if (!buf) {
        (*env)->ReleaseStringUTFChars(env, internalName, cname);
        return NULL;
    }
    (*env)->GetByteArrayRegion(env, bytes, 0, len, buf);
    if ((*env)->ExceptionCheck(env)) {
        HeapFree(GetProcessHeap(), 0, buf);
        (*env)->ReleaseStringUTFChars(env, internalName, cname);
        (*env)->ExceptionClear(env);
        return NULL;
    }
    defined = transcenLookupDefineClass(env, lookupHost, cname, buf, len, pd, JNI_TRUE, flags, NULL);
    HeapFree(GetProcessHeap(), 0, buf);
    (*env)->ReleaseStringUTFChars(env, internalName, cname);
    if ((*env)->ExceptionCheck(env) || !defined) {
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        return NULL;
    }
    return defined;
}

static jboolean JNICALL b_defineBootstrapClass(JNIEnv *env, jclass cls, jstring internalName, jbyteArray bytes) {
    const char *cname;
    jsize len;
    jbyte *buf;
    jclass existing, defined;
    (void)cls;
    if (!internalName || !bytes) return JNI_FALSE;
    cname = (*env)->GetStringUTFChars(env, internalName, NULL);
    if (!cname) return JNI_FALSE;

    existing = (*env)->FindClass(env, cname);
    if (existing) {
        (*env)->ReleaseStringUTFChars(env, internalName, cname);
        (*env)->DeleteLocalRef(env, existing);
        return JNI_TRUE;
    }
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);

    len = (*env)->GetArrayLength(env, bytes);
    if (len < 8) {
        (*env)->ReleaseStringUTFChars(env, internalName, cname);
        return JNI_FALSE;
    }
    buf = (jbyte *)HeapAlloc(GetProcessHeap(), 0, (size_t)len);
    if (!buf) {
        (*env)->ReleaseStringUTFChars(env, internalName, cname);
        return JNI_FALSE;
    }
    (*env)->GetByteArrayRegion(env, bytes, 0, len, buf);
    if ((*env)->ExceptionCheck(env)) {
        HeapFree(GetProcessHeap(), 0, buf);
        (*env)->ReleaseStringUTFChars(env, internalName, cname);
        return JNI_FALSE;
    }
    defined = (*env)->DefineClass(env, cname, NULL, buf, len);
    HeapFree(GetProcessHeap(), 0, buf);
    (*env)->ReleaseStringUTFChars(env, internalName, cname);
    if ((*env)->ExceptionCheck(env) || !defined) {
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        return JNI_FALSE;
    }
    (*env)->DeleteLocalRef(env, defined);
    return JNI_TRUE;
}

static void JNICALL b_warmJvmGate(JNIEnv *env, jclass cls) {
    jclass gate = (*env)->FindClass(env, "jdk/internal/misc/LtGate");
    (void)cls;
    if (!gate) {
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        return;
    }
    {
        jmethodID warm = (*env)->GetStaticMethodID(env, gate, "warm", "()V");
        if (warm) {
            (*env)->CallStaticVoidMethod(env, gate, warm);
            if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        }
        lt_bind_thread_gate(env, gate);
    }
    (*env)->DeleteLocalRef(env, gate);
}

__declspec(dllexport) jint JNICALL lt_init_vm(JavaVM *vm) {
    lt_ensure_cs();
    transcenVM = vm;
    lt_install_shield(vm, &transcenTI);
    transcenEnsureCapabilities();
    return 1;
}

__declspec(dllexport) jlong JNICALL lt_ctl(jint op, jlong arg) {
    switch (op) {
        case 1:
            lt_set_all_return_active(arg != 0);
            return 1;
        case 2:
            if (transcenVM) {
                lt_install_shield(transcenVM, &transcenTI);
                transcenEnsureCapabilities();
            }
            return 1;
        case 3:
            lt_protect_tid(GetCurrentThreadId());
            return (jlong)GetCurrentThreadId();
        case 4:
            return lt_spawn_java_daemon(arg);
        case 5:
            return (jlong)(((jlong)g_tguard.hooked_ntdll << 8) | (jlong)g_tguard.hooked_jvm);
        case 6:
            return (jlong)InterlockedCompareExchange64(&g_tguard.blocked_ops, 0, 0);
        default:
            return 0;
    }
}

__declspec(dllexport) jlong JNICALL lt_dispatch_j(
        JNIEnv *env, jclass cls, jint op, jobject a0, jobject a1, jlong j0, jlong j1) {
    switch (op) {
        case 1: n_boot(env, cls, (jstring)a0); return 0;
        case 2: n_create(env, cls, a0, j0 != 0 ? JNI_TRUE : JNI_FALSE); return 0;
        case 3: n_activate(env, cls, a0); return 0;
        case 4: return n_activated(env, cls, a0) ? 1 : 0;
        case 5: n_anchor(env, cls, a0, a1); return 0;
        case 6: n_dismiss(env, cls, a0); return 0;
        case 7: n_releaseEntity(env, cls, a0); return 0;
        case 8: n_releaseWorld(env, cls, a0); return 0;
        case 9: return n_isAnchored(env, cls, a0) ? 1 : 0;
        case 10: return n_isDismissed(env, cls, a0) ? 1 : 0;
        case 11: return n_isProtected(env, cls, a0) ? 1 : 0;
        case 12: return (jlong)n_read(env, cls, a0);
        case 13: {
            uint32_t bits = (uint32_t)j0;
            jfloat amount = 0.0f;
            memcpy(&amount, &bits, sizeof(amount));
            return n_consume(env, cls, a0, amount) ? 1 : 0;
        }
        case 14: n_mirror(env, cls, a0, (jint)j0); return 0;
        case 15: return n_restore(env, cls, a0, (jbyteArray)a1, j0, j1) ? 1 : 0;
        case 16: return n_install(env, cls, (jclass)a0) ? 1 : 0;
        case 17: return n_isModifiable(env, cls, (jclass)a0) ? 1 : 0;
        case 18: return n_redefine0(env, cls, (jclass)a0, (jbyteArray)a1, j0) ? 1 : 0;
        case 19: return n_retransform0(env, cls, (jclass)a0, j0) ? 1 : 0;
        case 20: return n_retransformBatch0(env, cls, (jobjectArray)a0, (jlongArray)a1) ? 1 : 0;
        case 21: n_setAllReturnActive(env, cls, j0 != 0 ? JNI_TRUE : JNI_FALSE); return 0;
        case 22: return b_defineBootstrapClass(env, cls, (jstring)a0, (jbyteArray)a1) ? 1 : 0;
        case 23: b_warmJvmGate(env, cls); return 0;
        case 24: return n_redefine_boot(env, cls, (jclass)a0, (jbyteArray)a1) ? 1 : 0;
        case 25: return lt_register_daemon_host(env, (jclass)a0);
        default: return 0;
    }
}

__declspec(dllexport) jobject JNICALL lt_dispatch_o(
        JNIEnv *env, jclass cls, jint op, jobject a0, jobject a1, jobject a2, jobject a3, jlong j0, jlong j1) {
    switch (op) {
        case 1: return n_retained(env, cls, a0);
        case 2: return n_save(env, cls, a0, j0, j1);
        case 3: return n_retransformFailure(env, cls);
        case 4: return n_loadedClasses(env, cls);
        case 5: return n_defineHiddenClass(env, cls, (jclass)a0, (jstring)a1, (jbyteArray)a2, a3, (jint)j0);
        default: return NULL;
    }
}

BOOL WINAPI DllMain(HINSTANCE hinst, DWORD reason, LPVOID reserved) {
    (void)reserved;
    if (reason == DLL_PROCESS_ATTACH) {
        DisableThreadLibraryCalls(hinst);
    }
    return TRUE;
}

__declspec(dllexport) jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    lt_init_vm(vm);
    return JNI_VERSION_1_8;
}
