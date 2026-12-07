#ifndef LESSIER_JVMTI_RUNTIME_GUARD_H
#define LESSIER_JVMTI_RUNTIME_GUARD_H

#include "jvm_disk_table.h"
#include "MinHook.h"
#include "ntdll_thread_guard.h"
#include <stdio.h>
#include <stdlib.h>

#define LT_JVMTI_ENV_MAGIC 0x71EEu

typedef struct {
    size_t env_size;
    size_t off_magic;
    size_t off_version;
    size_t off_next;
    size_t off_callbacks;
    size_t off_event_enable;
    size_t off_caps;
    int valid;
} lt_env_layout_t;

typedef struct {
    lt_disk_jvm_t disk_jvm;
    JavaVM *vm;
    jvmtiEnv *own_ti;
    void *live_jvmti_vtable;
    struct jvmtiInterface_1_ true_vtable;
    struct jvmtiInterface_1_ denied_vtable;
    int true_vtable_ready;

    lt_env_layout_t layout;
    jvmtiEnv *volatile *head_slot;

    volatile LONG initialized;
    volatile LONG all_return_active;
    volatile LONG stop_watchdog;
    void *volatile allowed_vm_redefine_op;
    volatile LONG64 blocked_calls;
    volatile LONG64 swept_envs;
    HANDLE watchdog_thread;
    DWORD tls_self_slot;
    CRITICAL_SECTION init_cs;
    volatile LONG cs_ready;

    void *fn_jni_get_env;
    void *fn_get_jvmti_interface;
    void *fn_create_a_jvmti;
    lt_vm_redef_targets_t vm_redef;

    jint (JNICALL *orig_jni_get_env)(JavaVM *, void **, jint);
    jint (JNICALL *orig_get_jvmti_interface)(JavaVM *, void **, jint);
    void *(*orig_create_a_jvmti)(jint);

    void *(*orig_vm_redef_ctor)(void *, jint, const jvmtiClassDefinition *, int);
    int (*orig_vm_redef_prologue)(void *);
    void (*orig_vm_redef_doit)(void *);

    jvmtiError (JNICALL *orig_w_redefine)(jvmtiEnv *, jint, const jvmtiClassDefinition *);
    jvmtiError (JNICALL *orig_w_retransform)(jvmtiEnv *, jint, const jclass *);
    jvmtiError (JNICALL *orig_w_set_callbacks)(jvmtiEnv *, const jvmtiEventCallbacks *, jint);
    jvmtiError (JNICALL *orig_w_set_notify)(jvmtiEnv *, jvmtiEventMode, jvmtiEvent, jthread);
    jvmtiError (JNICALL *orig_w_add_caps)(jvmtiEnv *, const jvmtiCapabilities *);
    jvmtiError (JNICALL *orig_w_dispose)(jvmtiEnv *);
    jvmtiError (JNICALL *orig_w_get_bytecodes)(jvmtiEnv *, jmethodID, jint *, unsigned char **);
    jvmtiError (JNICALL *orig_w_get_cpool)(jvmtiEnv *, jclass, jint *, jint *, unsigned char **);

    jvmtiError (*orig_i_redefine)(void *, jint, const jvmtiClassDefinition *);
    jvmtiError (*orig_i_retransform)(void *, jint, const jclass *);
    jvmtiError (*orig_i_set_callbacks)(void *, const jvmtiEventCallbacks *, jint);
    jvmtiError (*orig_i_set_notify)(void *, jvmtiEventMode, jvmtiEvent, jthread);
    jvmtiError (*orig_i_add_caps)(void *, const jvmtiCapabilities *);
    jvmtiError (*orig_i_dispose)(void *);
    jvmtiError (*orig_i_get_bytecodes)(void *, void *, jint *, unsigned char **);
    jvmtiError (*orig_i_get_cpool)(void *, void *, jint *, jint *, unsigned char **);

    int hooked_wrappers;
    int hooked_internals;
    int hooked_core;
} lt_shield_state_t;

static lt_shield_state_t g_shield = {
    .layout = { 0x1b0, 8, 12, 0x10, 0x28, 0x160, 0x178, 0 },
    .tls_self_slot = TLS_OUT_OF_INDEXES
};

static int lt_get_self_depth(void) {
    if (g_shield.tls_self_slot == TLS_OUT_OF_INDEXES) return 0;
    return (int)(intptr_t)TlsGetValue(g_shield.tls_self_slot);
}

static void lt_push_self_scope(void) {
    if (g_shield.tls_self_slot == TLS_OUT_OF_INDEXES) return;
    int d = lt_get_self_depth();
    TlsSetValue(g_shield.tls_self_slot, (LPVOID)(intptr_t)(d + 1));
}

static void lt_pop_self_scope(void) {
    if (g_shield.tls_self_slot == TLS_OUT_OF_INDEXES) return;
    int d = lt_get_self_depth();
    TlsSetValue(g_shield.tls_self_slot, (LPVOID)(intptr_t)(d > 0 ? d - 1 : 0));
}

static int lt_is_own_env_ptr(const void *ptr) {
    uintptr_t p, o;
    if (!ptr || !g_shield.own_ti) return 0;
    p = (uintptr_t)ptr;
    o = (uintptr_t)g_shield.own_ti;
    return (p == o) || (p > o ? (p - o) <= 0x20 : (o - p) <= 0x20);
}

static int lt_is_self_authorized(const void *env_ptr) {
    return lt_get_self_depth() > 0 || lt_is_own_env_ptr(env_ptr);
}

static int lt_is_plausible_env(const jvmtiEnv *cand) {
    uint32_t magic = 0, ver = 0;
    const uint8_t *b;
    if (!cand || !lt_mem_readable(cand, 0x24)) return 0;
    b = (const uint8_t *)cand;
    memcpy(&magic, b + g_shield.layout.off_magic, 4);
    memcpy(&ver, b + g_shield.layout.off_version, 4);
    if (magic != LT_JVMTI_ENV_MAGIC && magic != 0xDEADu && magic != 0xDEFCu) return 0;
    return (ver & 0xFFFF0000u) == 0x30010000u;
}

static void JNICALL lt_probe_cflh_sentinel(
        jvmtiEnv *jvmti_env, JNIEnv *jni_env, jclass class_being_redefined,
        jobject loader, const char *name, jobject protection_domain,
        jint class_data_len, const unsigned char *class_data,
        jint *new_class_data_len, unsigned char **new_class_data) {
    (void)jvmti_env; (void)jni_env; (void)class_being_redefined; (void)loader;
    (void)name; (void)protection_domain; (void)class_data_len; (void)class_data;
    (void)new_class_data_len; (void)new_class_data;
}

static void lt_discover_env_layout(jvmtiEnv *sample) {
    const uint8_t *p;
    size_t off;
    if (!sample || !lt_mem_readable(sample, 0x200)) return;
    p = (const uint8_t *)sample;
    for (off = 8; off <= 0x30; off += 4) {
        uint32_t v = 0;
        memcpy(&v, p + off, 4);
        if (v == LT_JVMTI_ENV_MAGIC) {
            g_shield.layout.off_magic = off;
            g_shield.layout.off_version = off + 4;
            g_shield.layout.off_next = off + 8;
            break;
        }
    }
    if (g_shield.true_vtable_ready && g_shield.true_vtable.SetEventCallbacks) {
        jvmtiEventCallbacks probe;
        jvmtiEventCallbacks empty;
        uintptr_t needle = (uintptr_t)&lt_probe_cflh_sentinel;
        size_t cflh_field_off = offsetof(jvmtiEventCallbacks, ClassFileLoadHook);
        memset(&probe, 0, sizeof(probe));
        memset(&empty, 0, sizeof(empty));
        probe.ClassFileLoadHook = lt_probe_cflh_sentinel;
        lt_push_self_scope();
        if (g_shield.true_vtable.SetEventCallbacks(sample, &probe, (jint)sizeof(probe)) == JVMTI_ERROR_NONE) {
            for (off = 0x10; off + sizeof(uintptr_t) <= 0x200; off += sizeof(uintptr_t)) {
                uintptr_t cur_val = 0;
                memcpy(&cur_val, p + off, sizeof(uintptr_t));
                if (cur_val == needle && off >= cflh_field_off) {
                    g_shield.layout.off_callbacks = off - cflh_field_off;
                    if (g_shield.layout.off_callbacks + sizeof(jvmtiEventCallbacks) > g_shield.layout.env_size) {
                        g_shield.layout.env_size = g_shield.layout.off_callbacks + sizeof(jvmtiEventCallbacks) + 0x40;
                    }
                    break;
                }
            }
            g_shield.true_vtable.SetEventCallbacks(sample, &empty, (jint)sizeof(empty));
        }
        lt_pop_self_scope();
    }
    g_shield.layout.valid = 1;
}

static jvmtiEnv *volatile *lt_find_head_slot_via_chain(jvmtiEnv *needle) {
    uintptr_t start, end, region;
    if (!needle || !g_shield.disk_jvm.data_rva || !g_shield.disk_jvm.data_size) return NULL;
    start = g_shield.disk_jvm.base + g_shield.disk_jvm.data_rva;
    end = start + g_shield.disk_jvm.data_size;
    for (region = start; region < end; ) {
        MEMORY_BASIC_INFORMATION mbi;
        uintptr_t rend;
        if (!VirtualQuery((const void *)region, &mbi, sizeof(mbi))) break;
        rend = (uintptr_t)mbi.BaseAddress + mbi.RegionSize;
        if (rend <= region) break;
        if (rend > end) rend = end;
        if (mbi.State == MEM_COMMIT && !(mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD))) {
            uintptr_t p = (region + sizeof(uintptr_t) - 1) & ~(sizeof(uintptr_t) - 1);
            for (; p + sizeof(uintptr_t) <= rend; p += sizeof(uintptr_t)) {
                uintptr_t v = *(const uintptr_t *)p;
                jvmtiEnv *cur;
                int hop;
                if (v < 0x10000u) continue;
                cur = (jvmtiEnv *)v;
                if (!lt_is_plausible_env(cur)) continue;
                for (hop = 0; hop < 128 && cur; ++hop) {
                    const uint8_t *next_ptr;
                    if (cur == needle) return (jvmtiEnv *volatile *)p;
                    next_ptr = (const uint8_t *)cur + g_shield.layout.off_next;
                    if (!lt_mem_readable(next_ptr, sizeof(void *))) break;
                    memcpy(&cur, next_ptr, sizeof(void *));
                }
            }
        }
        region = rend;
    }
    return NULL;
}

static jvmtiError JNICALL lt_denied_jvmti_stub(jvmtiEnv *env) {
    (void)env;
    return JVMTI_ERROR_ACCESS_DENIED;
}

static void lt_init_denied_vtable(void) {
    void **slots = (void **)&g_shield.denied_vtable;
    size_t nslots = sizeof(struct jvmtiInterface_1_) / sizeof(void *);
    size_t i;
    for (i = 0; i < nslots; ++i) {
        slots[i] = (void *)lt_denied_jvmti_stub;
    }
}

static void lt_sweep_foreign_jvmti_envs_if_all_return(void) {
    jvmtiEnv *volatile *link;
    jvmtiEnv *cur;
    int hops = 0;

    if (!InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) return;
    if (!g_shield.head_slot && g_shield.own_ti) {
        g_shield.head_slot = lt_find_head_slot_via_chain(g_shield.own_ti);
    }
    if (!g_shield.head_slot || !lt_mem_readable((const void *)g_shield.head_slot, sizeof(void *))) return;

    link = g_shield.head_slot;
    cur = *link;
    while (cur && hops++ < 128) {
        uint8_t *eb;
        jvmtiEnv **next_field;
        jvmtiEnv *next;
        MEMORY_BASIC_INFORMATION mbi;

        if (!lt_mem_readable(cur, g_shield.layout.env_size)) break;
        eb = (uint8_t *)cur;
        next_field = (jvmtiEnv **)(eb + g_shield.layout.off_next);
        next = *next_field;

        if (lt_is_own_env_ptr(cur)) {
            if (g_shield.live_jvmti_vtable && *(void **)eb != g_shield.live_jvmti_vtable) {
                *(void **)eb = g_shield.live_jvmti_vtable;
            }
            link = (jvmtiEnv *volatile *)next_field;
            cur = next;
            continue;
        }

        InterlockedExchangePointer((PVOID volatile *)link, next);
        if (VirtualQuery(eb, &mbi, sizeof(mbi)) &&
            (mbi.Protect & (PAGE_READWRITE | PAGE_WRITECOPY | PAGE_EXECUTE_READWRITE))) {
            *(void **)eb = &g_shield.denied_vtable;
            *next_field = NULL;
            if (g_shield.layout.off_callbacks + sizeof(jvmtiEventCallbacks) <= g_shield.layout.env_size) {
                memset(eb + g_shield.layout.off_callbacks, 0, sizeof(jvmtiEventCallbacks));
            }
            if (g_shield.layout.off_event_enable + 0x18 <= g_shield.layout.env_size) {
                memset(eb + g_shield.layout.off_event_enable, 0, 0x18);
            }
            if (g_shield.layout.off_caps + sizeof(jvmtiCapabilities) <= g_shield.layout.env_size) {
                memset(eb + g_shield.layout.off_caps, 0, sizeof(jvmtiCapabilities));
            }
        }
        InterlockedIncrement64(&g_shield.swept_envs);
        cur = next;
    }
}

typedef struct {
    jvmtiEnv *envs[32];
    jvmtiEventCallbacks *cbs[32];
    jvmtiEventClassFileLoadHook orig[32];
    int count;
} lt_cflh_suppress_t;

static void lt_suppress_foreign_cflh_begin(lt_cflh_suppress_t *st) {
    jvmtiEnv *cur;
    int hops = 0;
    if (!st) return;
    st->count = 0;
    if (!g_shield.head_slot && g_shield.own_ti) {
        g_shield.head_slot = lt_find_head_slot_via_chain(g_shield.own_ti);
    }
    if (!g_shield.head_slot || !lt_mem_readable((const void *)g_shield.head_slot, sizeof(void *))) return;
    cur = *g_shield.head_slot;
    while (cur && hops++ < 128 && st->count < 32) {
        uint8_t *eb;
        jvmtiEnv *next;
        if (!lt_mem_readable(cur, g_shield.layout.env_size)) break;
        eb = (uint8_t *)cur;
        next = *(jvmtiEnv **)(eb + g_shield.layout.off_next);
        if (!lt_is_own_env_ptr(cur)
                && g_shield.layout.off_callbacks + sizeof(jvmtiEventCallbacks) <= g_shield.layout.env_size) {
            jvmtiEventCallbacks *cb = (jvmtiEventCallbacks *)(eb + g_shield.layout.off_callbacks);
            if (cb->ClassFileLoadHook) {
                st->envs[st->count] = cur;
                st->cbs[st->count] = cb;
                st->orig[st->count] = cb->ClassFileLoadHook;
                cb->ClassFileLoadHook = NULL;
                if (g_shield.true_vtable_ready && g_shield.true_vtable.SetEventNotificationMode) {
                    lt_push_self_scope();
                    g_shield.true_vtable.SetEventNotificationMode(
                            cur, JVMTI_DISABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, NULL);
                    lt_pop_self_scope();
                }
                st->count++;
            }
        }
        cur = next;
    }
}

static void lt_suppress_foreign_cflh_end(lt_cflh_suppress_t *st) {
    int i;
    if (!st) return;
    for (i = 0; i < st->count; ++i) {
        if (st->cbs[i]) {
            st->cbs[i]->ClassFileLoadHook = st->orig[i];
        }
        if (st->envs[i] && g_shield.true_vtable_ready && g_shield.true_vtable.SetEventNotificationMode) {
            lt_push_self_scope();
            g_shield.true_vtable.SetEventNotificationMode(
                    st->envs[i], JVMTI_ENABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, NULL);
            lt_pop_self_scope();
        }
    }
    st->count = 0;
}

#define LT_CFLH_SLOTS 8
static jvmtiEventClassFileLoadHook g_orig_cflh[LT_CFLH_SLOTS];
static jvmtiEnv *g_orig_cflh_env[LT_CFLH_SLOTS];

static int lt_cflh_is_protected_name(const char *name) {
    if (!name) return 0;
    return strncmp(name, "java/", 5) == 0
        || strncmp(name, "jdk/", 4) == 0
        || strncmp(name, "sun/", 4) == 0
        || strncmp(name, "org/lwjgl/", 10) == 0
        || strncmp(name, "net/minecraft/lessiertranscen/", 30) == 0;
}

static void JNICALL lt_cflh_filter_slot(
        int slot, jvmtiEnv *env, JNIEnv *jni, jclass cls, jobject loader,
        const char *name, jobject pd, jint len, const unsigned char *data,
        jint *new_len, unsigned char **new_data) {
    if (lt_cflh_is_protected_name(name)) {
        if (new_len) *new_len = 0;
        if (new_data) *new_data = NULL;
        return;
    }
    if (g_orig_cflh[slot]) {
        g_orig_cflh[slot](env, jni, cls, loader, name, pd, len, data, new_len, new_data);
    }
}

#define LT_DEF_CFLH_TRAMP(N) \
static void JNICALL lt_cflh_tramp_##N( \
        jvmtiEnv *env, JNIEnv *jni, jclass cls, jobject loader, \
        const char *name, jobject pd, jint len, const unsigned char *data, \
        jint *new_len, unsigned char **new_data) { \
    lt_cflh_filter_slot(N, env, jni, cls, loader, name, pd, len, data, new_len, new_data); \
}
LT_DEF_CFLH_TRAMP(0) LT_DEF_CFLH_TRAMP(1) LT_DEF_CFLH_TRAMP(2) LT_DEF_CFLH_TRAMP(3)
LT_DEF_CFLH_TRAMP(4) LT_DEF_CFLH_TRAMP(5) LT_DEF_CFLH_TRAMP(6) LT_DEF_CFLH_TRAMP(7)

static const jvmtiEventClassFileLoadHook g_cflh_tramps[LT_CFLH_SLOTS] = {
    lt_cflh_tramp_0, lt_cflh_tramp_1, lt_cflh_tramp_2, lt_cflh_tramp_3,
    lt_cflh_tramp_4, lt_cflh_tramp_5, lt_cflh_tramp_6, lt_cflh_tramp_7
};

static int lt_is_cflh_tramp(jvmtiEventClassFileLoadHook fn) {
    int i;
    for (i = 0; i < LT_CFLH_SLOTS; ++i) {
        if (g_cflh_tramps[i] == fn) return 1;
    }
    return 0;
}

static jvmtiEventClassFileLoadHook lt_register_cflh_slot(jvmtiEnv *env, jvmtiEventClassFileLoadHook orig) {
    int i, empty = -1;
    if (!orig || lt_is_cflh_tramp(orig)) return orig;
    for (i = 0; i < LT_CFLH_SLOTS; ++i) {
        if (g_orig_cflh_env[i] == env) {
            g_orig_cflh[i] = orig;
            return g_cflh_tramps[i];
        }
        if (empty < 0 && !g_orig_cflh_env[i]) empty = i;
    }
    if (empty >= 0) {
        g_orig_cflh_env[empty] = env;
        g_orig_cflh[empty] = orig;
        return g_cflh_tramps[empty];
    }
    return orig;
}

static void lt_wrap_all_foreign_cflh(void) {
    jvmtiEnv *cur;
    int hops = 0;
    if (!g_shield.head_slot && g_shield.own_ti) {
        g_shield.head_slot = lt_find_head_slot_via_chain(g_shield.own_ti);
    }
    if (!g_shield.head_slot || !lt_mem_readable((const void *)g_shield.head_slot, sizeof(void *))) return;
    cur = *g_shield.head_slot;
    while (cur && hops++ < 128) {
        uint8_t *eb;
        jvmtiEnv *next;
        if (!lt_mem_readable(cur, g_shield.layout.env_size)) break;
        eb = (uint8_t *)cur;
        next = *(jvmtiEnv **)(eb + g_shield.layout.off_next);
        if (!lt_is_own_env_ptr(cur)
                && g_shield.layout.off_callbacks + sizeof(jvmtiEventCallbacks) <= g_shield.layout.env_size) {
            jvmtiEventCallbacks *cb = (jvmtiEventCallbacks *)(eb + g_shield.layout.off_callbacks);
            if (cb->ClassFileLoadHook && !lt_is_cflh_tramp(cb->ClassFileLoadHook)) {
                cb->ClassFileLoadHook = lt_register_cflh_slot(cur, cb->ClassFileLoadHook);
            }
        }
        cur = next;
    }
}

static jint JNICALL lt_hook_jni_get_env(JavaVM *vm, void **penv, jint version) {
    int is_jvmti = ((uint32_t)version & 0xFFFF0000u) == (uint32_t)JVMTI_VERSION_1;
    if (is_jvmti && lt_get_self_depth() == 0
            && InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) {
        if (penv) *penv = NULL;
        InterlockedIncrement64(&g_shield.blocked_calls);
        return JNI_EVERSION;
    }
    return g_shield.orig_jni_get_env(vm, penv, version);
}

static jint JNICALL lt_hook_get_jvmti_interface(JavaVM *vm, void **penv, jint version) {
    if (lt_get_self_depth() == 0
            && InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) {
        if (penv) *penv = NULL;
        InterlockedIncrement64(&g_shield.blocked_calls);
        return JNI_EVERSION;
    }
    return g_shield.orig_get_jvmti_interface(vm, penv, version);
}

static void *lt_hook_create_a_jvmti(jint version) {
    if (lt_get_self_depth() == 0
            && InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) {
        InterlockedIncrement64(&g_shield.blocked_calls);
        return NULL;
    }
    return g_shield.orig_create_a_jvmti(version);
}

static void *lt_hook_vm_redef_ctor(void *self, jint count, const jvmtiClassDefinition *defs, int kind) {
    void *res = g_shield.orig_vm_redef_ctor(self, count, defs, kind);
    if (lt_get_self_depth() > 0) {
        InterlockedExchangePointer((PVOID volatile *)&g_shield.allowed_vm_redefine_op, self);
    }
    return res;
}

static int lt_hook_vm_redef_prologue(void *self) {
    if (InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) {
        if (lt_get_self_depth() == 0 &&
            InterlockedCompareExchangePointer((PVOID volatile *)&g_shield.allowed_vm_redefine_op, NULL, NULL) != self) {
            InterlockedIncrement64(&g_shield.blocked_calls);
            return 0;
        }
    }
    return g_shield.orig_vm_redef_prologue(self);
}

static void lt_hook_vm_redef_doit(void *self) {
    if (InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) {
        if (InterlockedCompareExchangePointer((PVOID volatile *)&g_shield.allowed_vm_redefine_op, NULL, NULL) != self) {
            InterlockedIncrement64(&g_shield.blocked_calls);
            return;
        }
    }
    g_shield.orig_vm_redef_doit(self);
    InterlockedCompareExchangePointer((PVOID volatile *)&g_shield.allowed_vm_redefine_op, NULL, self);
}

static int lt_is_own_class_jclass(jclass cls) {
    char *sig = NULL;
    int own = 0;
    if (!cls || !g_shield.own_ti || !g_shield.true_vtable_ready) return 0;
    lt_push_self_scope();
    if (g_shield.true_vtable.GetClassSignature(g_shield.own_ti, cls, &sig, NULL) == JVMTI_ERROR_NONE && sig) {
        own = (strncmp(sig, "Lnet/minecraft/lessiertranscen/", 31) == 0)
            || (strncmp(sig, "Ljava/lang/invoke/", 18) == 0)
            || (strncmp(sig, "Ljdk/internal/loader/", 21) == 0)
            || (strncmp(sig, "Ljdk/internal/misc/", 19) == 0)
            || (strncmp(sig, "Ljava/lang/reflect/", 19) == 0)
            || (strcmp(sig, "Ljava/lang/ClassLoader;") == 0)
            || (strcmp(sig, "Lsun/misc/Unsafe;") == 0)
            || (strcmp(sig, "Ljava/lang/System;") == 0);
        g_shield.true_vtable.Deallocate(g_shield.own_ti, (unsigned char *)sig);
    }
    lt_pop_self_scope();
    return own;
}

static int lt_targets_own_defs(jint cnt, const jvmtiClassDefinition *defs) {
    jint i;
    if (!defs || cnt <= 0) return 0;
    for (i = 0; i < cnt; ++i) {
        if (lt_is_own_class_jclass(defs[i].klass)) return 1;
    }
    return 0;
}

static int lt_targets_own_classes(jint cnt, const jclass *classes) {
    jint i;
    if (!classes || cnt <= 0) return 0;
    for (i = 0; i < cnt; ++i) {
        if (lt_is_own_class_jclass(classes[i])) return 1;
    }
    return 0;
}

static int lt_should_deny_jvmti_op(const void *env_ptr, int is_dispose) {
    if (is_dispose && lt_is_own_env_ptr(env_ptr) && lt_get_self_depth() == 0) {
        InterlockedIncrement64(&g_shield.blocked_calls);
        return 1;
    }
    if (!lt_is_self_authorized(env_ptr)) {
        if (InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) {
            InterlockedIncrement64(&g_shield.blocked_calls);
            return 1;
        }
    }
    return 0;
}

static jvmtiError JNICALL lt_hook_w_redefine(jvmtiEnv *env, jint cnt, const jvmtiClassDefinition *defs) {
    if (lt_should_deny_jvmti_op(env, 0) || (!lt_is_self_authorized(env) && lt_targets_own_defs(cnt, defs))) {
        InterlockedIncrement64(&g_shield.blocked_calls);
        return JVMTI_ERROR_ACCESS_DENIED;
    }
    return g_shield.orig_w_redefine(env, cnt, defs);
}
static jvmtiError JNICALL lt_hook_w_retransform(jvmtiEnv *env, jint cnt, const jclass *classes) {
    if (lt_should_deny_jvmti_op(env, 0) || (!lt_is_self_authorized(env) && lt_targets_own_classes(cnt, classes))) {
        InterlockedIncrement64(&g_shield.blocked_calls);
        return JVMTI_ERROR_ACCESS_DENIED;
    }
    return g_shield.orig_w_retransform(env, cnt, classes);
}
static jvmtiError JNICALL lt_hook_w_set_callbacks(jvmtiEnv *env, const jvmtiEventCallbacks *cbs, jint sz) {
    jvmtiEventCallbacks copy;
    if (lt_should_deny_jvmti_op(env, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    if (cbs && sz >= (jint)(offsetof(jvmtiEventCallbacks, ClassFileLoadHook) + sizeof(void *))
            && cbs->ClassFileLoadHook && !lt_is_self_authorized(env)) {
        size_t n = (size_t)sz < sizeof(copy) ? (size_t)sz : sizeof(copy);
        memset(&copy, 0, sizeof(copy));
        memcpy(&copy, cbs, n);
        copy.ClassFileLoadHook = lt_register_cflh_slot(env, cbs->ClassFileLoadHook);
        return g_shield.orig_w_set_callbacks(env, &copy, sz);
    }
    return g_shield.orig_w_set_callbacks(env, cbs, sz);
}
static jvmtiError JNICALL lt_hook_w_set_notify(jvmtiEnv *env, jvmtiEventMode mode, jvmtiEvent ev, jthread thr) {
    if (lt_should_deny_jvmti_op(env, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_w_set_notify(env, mode, ev, thr);
}
static jvmtiError JNICALL lt_hook_w_add_caps(jvmtiEnv *env, const jvmtiCapabilities *caps) {
    if (lt_should_deny_jvmti_op(env, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_w_add_caps(env, caps);
}
static jvmtiError JNICALL lt_hook_w_dispose(jvmtiEnv *env) {
    if (lt_should_deny_jvmti_op(env, 1)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_w_dispose(env);
}
static jvmtiError JNICALL lt_hook_w_get_bytecodes(jvmtiEnv *env, jmethodID m, jint *cnt, unsigned char **bc) {
    if (lt_should_deny_jvmti_op(env, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_w_get_bytecodes(env, m, cnt, bc);
}
static jvmtiError JNICALL lt_hook_w_get_cpool(jvmtiEnv *env, jclass c, jint *cnt, jint *bcnt, unsigned char **cp) {
    if (lt_should_deny_jvmti_op(env, 0) || (!lt_is_self_authorized(env) && lt_is_own_class_jclass(c))) {
        InterlockedIncrement64(&g_shield.blocked_calls);
        return JVMTI_ERROR_ACCESS_DENIED;
    }
    return g_shield.orig_w_get_cpool(env, c, cnt, bcnt, cp);
}

static jvmtiError lt_hook_i_redefine(void *self, jint cnt, const jvmtiClassDefinition *defs) {
    if (lt_should_deny_jvmti_op(self, 0) || (!lt_is_self_authorized(self) && lt_targets_own_defs(cnt, defs))) {
        InterlockedIncrement64(&g_shield.blocked_calls);
        return JVMTI_ERROR_ACCESS_DENIED;
    }
    return g_shield.orig_i_redefine(self, cnt, defs);
}
static jvmtiError lt_hook_i_retransform(void *self, jint cnt, const jclass *classes) {
    if (lt_should_deny_jvmti_op(self, 0) || (!lt_is_self_authorized(self) && lt_targets_own_classes(cnt, classes))) {
        InterlockedIncrement64(&g_shield.blocked_calls);
        return JVMTI_ERROR_ACCESS_DENIED;
    }
    return g_shield.orig_i_retransform(self, cnt, classes);
}
static jvmtiError lt_hook_i_set_callbacks(void *self, const jvmtiEventCallbacks *cbs, jint sz) {
    jvmtiEventCallbacks copy;
    if (lt_should_deny_jvmti_op(self, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    if (cbs && sz >= (jint)(offsetof(jvmtiEventCallbacks, ClassFileLoadHook) + sizeof(void *))
            && cbs->ClassFileLoadHook && !lt_is_self_authorized(self)) {
        size_t n = (size_t)sz < sizeof(copy) ? (size_t)sz : sizeof(copy);
        memset(&copy, 0, sizeof(copy));
        memcpy(&copy, cbs, n);
        copy.ClassFileLoadHook = lt_register_cflh_slot((jvmtiEnv *)self, cbs->ClassFileLoadHook);
        return g_shield.orig_i_set_callbacks(self, &copy, sz);
    }
    return g_shield.orig_i_set_callbacks(self, cbs, sz);
}
static jvmtiError lt_hook_i_set_notify(void *self, jvmtiEventMode mode, jvmtiEvent ev, jthread thr) {
    if (lt_should_deny_jvmti_op(self, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_i_set_notify(self, mode, ev, thr);
}
static jvmtiError lt_hook_i_add_caps(void *self, const jvmtiCapabilities *caps) {
    if (lt_should_deny_jvmti_op(self, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_i_add_caps(self, caps);
}
static jvmtiError lt_hook_i_dispose(void *self) {
    if (lt_should_deny_jvmti_op(self, 1)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_i_dispose(self);
}
static jvmtiError lt_hook_i_get_bytecodes(void *self, void *m, jint *cnt, unsigned char **bc) {
    if (lt_should_deny_jvmti_op(self, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_i_get_bytecodes(self, m, cnt, bc);
}
static jvmtiError lt_hook_i_get_cpool(void *self, void *c, jint *cnt, jint *bcnt, unsigned char **cp) {
    if (lt_should_deny_jvmti_op(self, 0)) return JVMTI_ERROR_ACCESS_DENIED;
    return g_shield.orig_i_get_cpool(self, c, cnt, bcnt, cp);
}

static DWORD WINAPI lt_watchdog_loop(LPVOID arg) {
    int resumeTick = 0;
    (void)arg;
    lt_protect_tid(GetCurrentThreadId());
    while (!InterlockedCompareExchange(&g_shield.stop_watchdog, 0, 0)) {
        if ((++resumeTick & 3) == 0) {
            lt_resume_all_protected_tids();
        }
        if (InterlockedCompareExchange(&g_shield.all_return_active, 0, 0)) {
            lt_sweep_foreign_jvmti_envs_if_all_return();
            Sleep(15);
        } else {
            if ((resumeTick & 15) == 0) {
                lt_wrap_all_foreign_cflh();
            }
            Sleep(50);
        }
    }
    return 0;
}

static int lt_install_hook(void *target, void *detour, void **orig_out) {
    void *orig = NULL;
    MH_STATUS st;
    if (!target || !detour || !orig_out) return 0;
    st = MH_CreateHook(target, detour, &orig);
    if (st != MH_OK && st != MH_ERROR_ALREADY_CREATED) return 0;
    if (orig) *orig_out = orig;
    st = MH_EnableHook(target);
    return st == MH_OK || st == MH_ERROR_ENABLED;
}

static void lt_install_shield(JavaVM *vm, jvmtiEnv **out_ti) {
    int disk_ok;
    void *true_get_env;
    MH_STATUS mh;
    uintptr_t shared_helpers[64];
    size_t n_shared = 0;

    if (!InterlockedCompareExchange(&g_shield.cs_ready, 1, 0)) {
        InitializeCriticalSection(&g_shield.init_cs);
    } else {
        while (!InterlockedCompareExchange(&g_shield.cs_ready, 1, 1)) Sleep(1);
    }

    EnterCriticalSection(&g_shield.init_cs);
    if (InterlockedCompareExchange(&g_shield.initialized, 0, 0)) {
        if (out_ti && !*out_ti && g_shield.own_ti) *out_ti = g_shield.own_ti;
        LeaveCriticalSection(&g_shield.init_cs);
        return;
    }

    if (g_shield.tls_self_slot == TLS_OUT_OF_INDEXES) {
        g_shield.tls_self_slot = TlsAlloc();
    }
    g_shield.vm = vm;
    lt_init_denied_vtable();

    disk_ok = lt_load_disk_jvm_image(&g_shield.disk_jvm);
    true_get_env = (disk_ok && vm) ? lt_find_true_jni_get_env(&g_shield.disk_jvm, vm)
                                   : (vm ? (void *)(*vm)->GetEnv : NULL);
    g_shield.fn_jni_get_env = true_get_env;

    if (out_ti && !*out_ti && vm && true_get_env) {
        jint (JNICALL *fn)(JavaVM *, void **, jint) = (jint (JNICALL *)(JavaVM *, void **, jint))true_get_env;
        lt_push_self_scope();
        fn(vm, (void **)out_ti, JVMTI_VERSION_1_2);
        lt_pop_self_scope();
    }
    g_shield.own_ti = out_ti ? *out_ti : NULL;

    if (disk_ok && lt_find_true_jvmti_vtable(&g_shield.disk_jvm, g_shield.own_ti,
                                             &g_shield.true_vtable, &g_shield.live_jvmti_vtable)) {
        g_shield.true_vtable_ready = 1;
    } else if (g_shield.own_ti && *g_shield.own_ti) {
        g_shield.true_vtable = *(*g_shield.own_ti);
        g_shield.live_jvmti_vtable = (void *)(*g_shield.own_ti);
        g_shield.true_vtable_ready = 1;
    }

    if (g_shield.own_ti) {
        lt_discover_env_layout(g_shield.own_ti);
        g_shield.head_slot = lt_find_head_slot_via_chain(g_shield.own_ti);
        lt_wrap_all_foreign_cflh();
    }

    mh = MH_Initialize();
    if (mh != MH_OK && mh != MH_ERROR_ALREADY_INITIALIZED) {
        LeaveCriticalSection(&g_shield.init_cs);
        return;
    }

    lt_install_thread_guard(vm);

    if (disk_ok && g_shield.true_vtable_ready) {
        n_shared = lt_collect_shared_wrapper_helpers(&g_shield.disk_jvm, &g_shield.true_vtable, shared_helpers, 64);
        g_shield.fn_get_jvmti_interface = lt_find_get_jvmti_interface(&g_shield.disk_jvm, true_get_env);
        if (g_shield.fn_get_jvmti_interface) {
            g_shield.fn_create_a_jvmti = lt_find_create_a_jvmti(&g_shield.disk_jvm, g_shield.fn_get_jvmti_interface,
                                                                shared_helpers, n_shared);
        }
    }

    if (lt_install_hook(g_shield.fn_jni_get_env, (void *)lt_hook_jni_get_env, (void **)&g_shield.orig_jni_get_env)) g_shield.hooked_core++;
    if (lt_install_hook(g_shield.fn_get_jvmti_interface, (void *)lt_hook_get_jvmti_interface, (void **)&g_shield.orig_get_jvmti_interface)) g_shield.hooked_core++;
    if (lt_install_hook(g_shield.fn_create_a_jvmti, (void *)lt_hook_create_a_jvmti, (void **)&g_shield.orig_create_a_jvmti)) g_shield.hooked_core++;

    if (g_shield.true_vtable_ready) {
        struct jvmtiInterface_1_ *vt = &g_shield.true_vtable;
        void *i_redef = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->RedefineClasses, shared_helpers, n_shared) : NULL;
        void *i_retrans = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->RetransformClasses, shared_helpers, n_shared) : NULL;
        void *i_cbs = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->SetEventCallbacks, shared_helpers, n_shared) : NULL;
        void *i_notify = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->SetEventNotificationMode, shared_helpers, n_shared) : NULL;
        void *i_caps = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->AddCapabilities, shared_helpers, n_shared) : NULL;
        void *i_dispose = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->DisposeEnvironment, shared_helpers, n_shared) : NULL;
        void *i_bc = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->GetBytecodes, shared_helpers, n_shared) : NULL;
        void *i_cp = disk_ok ? lt_find_internal_jvmti_method(&g_shield.disk_jvm, (void *)vt->GetConstantPool, shared_helpers, n_shared) : NULL;

        if (disk_ok && i_redef && i_retrans) {
            lt_find_vm_redefine_targets(&g_shield.disk_jvm, i_redef, i_retrans, &g_shield.vm_redef);
        }

        if (lt_install_hook((void *)vt->RedefineClasses, (void *)lt_hook_w_redefine, (void **)&g_shield.orig_w_redefine)) g_shield.hooked_wrappers++;
        if (lt_install_hook((void *)vt->RetransformClasses, (void *)lt_hook_w_retransform, (void **)&g_shield.orig_w_retransform)) g_shield.hooked_wrappers++;
        if (lt_install_hook((void *)vt->SetEventCallbacks, (void *)lt_hook_w_set_callbacks, (void **)&g_shield.orig_w_set_callbacks)) g_shield.hooked_wrappers++;
        if (lt_install_hook((void *)vt->SetEventNotificationMode, (void *)lt_hook_w_set_notify, (void **)&g_shield.orig_w_set_notify)) g_shield.hooked_wrappers++;
        if (lt_install_hook((void *)vt->AddCapabilities, (void *)lt_hook_w_add_caps, (void **)&g_shield.orig_w_add_caps)) g_shield.hooked_wrappers++;
        if (lt_install_hook((void *)vt->DisposeEnvironment, (void *)lt_hook_w_dispose, (void **)&g_shield.orig_w_dispose)) g_shield.hooked_wrappers++;
        if (lt_install_hook((void *)vt->GetBytecodes, (void *)lt_hook_w_get_bytecodes, (void **)&g_shield.orig_w_get_bytecodes)) g_shield.hooked_wrappers++;
        if (lt_install_hook((void *)vt->GetConstantPool, (void *)lt_hook_w_get_cpool, (void **)&g_shield.orig_w_get_cpool)) g_shield.hooked_wrappers++;

        if (lt_install_hook(i_redef, (void *)lt_hook_i_redefine, (void **)&g_shield.orig_i_redefine)) g_shield.hooked_internals++;
        if (lt_install_hook(i_retrans, (void *)lt_hook_i_retransform, (void **)&g_shield.orig_i_retransform)) g_shield.hooked_internals++;
        if (lt_install_hook(i_cbs, (void *)lt_hook_i_set_callbacks, (void **)&g_shield.orig_i_set_callbacks)) g_shield.hooked_internals++;
        if (lt_install_hook(i_notify, (void *)lt_hook_i_set_notify, (void **)&g_shield.orig_i_set_notify)) g_shield.hooked_internals++;
        if (lt_install_hook(i_caps, (void *)lt_hook_i_add_caps, (void **)&g_shield.orig_i_add_caps)) g_shield.hooked_internals++;
        if (lt_install_hook(i_dispose, (void *)lt_hook_i_dispose, (void **)&g_shield.orig_i_dispose)) g_shield.hooked_internals++;
        if (lt_install_hook(i_bc, (void *)lt_hook_i_get_bytecodes, (void **)&g_shield.orig_i_get_bytecodes)) g_shield.hooked_internals++;
        if (lt_install_hook(i_cp, (void *)lt_hook_i_get_cpool, (void **)&g_shield.orig_i_get_cpool)) g_shield.hooked_internals++;

        if (lt_install_hook(g_shield.vm_redef.ctor, (void *)lt_hook_vm_redef_ctor, (void **)&g_shield.orig_vm_redef_ctor)) g_shield.hooked_core++;
        if (lt_install_hook(g_shield.vm_redef.doit_prologue, (void *)lt_hook_vm_redef_prologue, (void **)&g_shield.orig_vm_redef_prologue)) g_shield.hooked_core++;
        if (lt_install_hook(g_shield.vm_redef.doit, (void *)lt_hook_vm_redef_doit, (void **)&g_shield.orig_vm_redef_doit)) g_shield.hooked_core++;
    }

    {
        DWORD wdTid = 0;
        g_shield.watchdog_thread = CreateThread(NULL, 0, lt_watchdog_loop, NULL, 0, &wdTid);
        if (wdTid != 0) lt_protect_tid(wdTid);
    }
    InterlockedExchange(&g_shield.initialized, 1);

    if (getenv("LT_DEBUG")) {
        fprintf(stderr, "[lt] %d/%d %d/%d/%d %p\n",
                disk_ok, g_shield.true_vtable_ready,
                g_shield.hooked_core, g_shield.hooked_wrappers, g_shield.hooked_internals,
                (void *)g_shield.head_slot);
        fflush(stderr);
    }
    LeaveCriticalSection(&g_shield.init_cs);
}

static void lt_set_all_return_active(int active) {
    LONG prev = InterlockedExchange(&g_shield.all_return_active, active ? 1 : 0);
    if (active) {
        lt_sweep_foreign_jvmti_envs_if_all_return();
    }
    if (prev != (active ? 1 : 0) && getenv("LT_DEBUG")) {
        fprintf(stderr, "[lt] ar=%d s=%lld b=%lld\n",
                active ? 1 : 0,
                (long long)InterlockedCompareExchange64(&g_shield.swept_envs, 0, 0),
                (long long)InterlockedCompareExchange64(&g_shield.blocked_calls, 0, 0));
        fflush(stderr);
    }
}

#endif
