#ifndef LT_JVMTI_ABI_H
#define LT_JVMTI_ABI_H

#include <stdint.h>
#include <stddef.h>

#ifndef LT_CALL
#define LT_CALL __stdcall
#endif

typedef int32_t  lt_i32;
typedef int64_t  lt_i64;
typedef uint8_t  lt_u8;
typedef void    *lt_ref;

struct lt_vm_table_ {
    void *reserved0;
    void *reserved1;
    void *reserved2;
    lt_i32 (LT_CALL *DestroyVM)(const struct lt_vm_table_ **);
    lt_i32 (LT_CALL *AttachThread)(const struct lt_vm_table_ **, void **, void *);
    lt_i32 (LT_CALL *DetachThread)(const struct lt_vm_table_ **);
    lt_i32 (LT_CALL *GetEnv)(const struct lt_vm_table_ **, void **, lt_i32);
    lt_i32 (LT_CALL *AttachDaemon)(const struct lt_vm_table_ **, void **, void *);
};
typedef const struct lt_vm_table_ *lt_vm_t;

#define LT_VM_OK        0
#define LT_VM_EVERSION (-3)
#define LT_RT_VERSION_1_6 0x00010006

typedef union {
    lt_u8    z;
    int8_t   b;
    uint16_t c;
    int16_t  s;
    lt_i32   i;
    lt_i64   j;
    float    f;
    double   d;
    lt_ref   l;
} lt_val_t;

struct lt_rt_table_ {
    void *_pad_0_16[17]; /* 0..16 */
    void (LT_CALL *ExceptionClear)(void *); /* 17 */
    void *_pad_18; /* 18 */
    lt_i32 (LT_CALL *PushLocalFrame)(void *, lt_i32); /* 19 */
    lt_ref (LT_CALL *PopLocalFrame)(void *, lt_ref); /* 20 */
    lt_ref (LT_CALL *NewGlobalRef)(void *, lt_ref); /* 21 */
    void *_pad_22_118[97]; /* 22..118 */
    lt_u8 (LT_CALL *CallStaticBooleanMethodA)(void *, lt_ref, void *, const lt_val_t *); /* 119 */
    void *_pad_120_142[23]; /* 120..142 */
    void (LT_CALL *CallStaticVoidMethodA)(void *, lt_ref, void *, const lt_val_t *); /* 143 */
    void *(LT_CALL *GetStaticFieldID)(void *, lt_ref, const char *, const char *); /* 144 */
    lt_ref (LT_CALL *GetStaticObjectField)(void *, lt_ref, void *); /* 145 */
    void *_pad_146_172[27]; /* 146..172 */
    lt_ref (LT_CALL *GetObjectArrayElement)(void *, lt_ref, lt_i32); /* 173 */
    void (LT_CALL *SetObjectArrayElement)(void *, lt_ref, lt_i32, lt_ref); /* 174 */
    void *_pad_175_227[53]; /* 175..227 */
    lt_u8 (LT_CALL *ExceptionCheck)(void *); /* 228 */
    void *_pad_229_233[5]; /* 229..233 */
};

_Static_assert(sizeof(lt_val_t) == 8, "lt_val_t size");
_Static_assert(offsetof(struct lt_rt_table_, ExceptionClear) == 136, "rt off 136");
_Static_assert(offsetof(struct lt_rt_table_, PushLocalFrame) == 152, "rt off 152");
_Static_assert(offsetof(struct lt_rt_table_, PopLocalFrame) == 160, "rt off 160");
_Static_assert(offsetof(struct lt_rt_table_, NewGlobalRef) == 168, "rt off 168");
_Static_assert(offsetof(struct lt_rt_table_, CallStaticBooleanMethodA) == 952, "rt off 952");
_Static_assert(offsetof(struct lt_rt_table_, CallStaticVoidMethodA) == 1144, "rt off 1144");
_Static_assert(offsetof(struct lt_rt_table_, GetStaticFieldID) == 1152, "rt off 1152");
_Static_assert(offsetof(struct lt_rt_table_, GetStaticObjectField) == 1160, "rt off 1160");
_Static_assert(offsetof(struct lt_rt_table_, GetObjectArrayElement) == 1384, "rt off 1384");
_Static_assert(offsetof(struct lt_rt_table_, SetObjectArrayElement) == 1392, "rt off 1392");
_Static_assert(offsetof(struct lt_rt_table_, ExceptionCheck) == 1824, "rt off 1824");

typedef enum {
    JVMTI_VERSION_1   = 0x30010000,
    JVMTI_VERSION_1_2 = 0x30010200
} jvmtiVersion;

typedef enum {
    JVMTI_ERROR_NONE                 = 0,
    JVMTI_ERROR_INVALID_CLASS        = 21,
    JVMTI_ERROR_UNMODIFIABLE_CLASS   = 79,
    JVMTI_ERROR_OUT_OF_MEMORY        = 110,
    JVMTI_ERROR_ACCESS_DENIED        = 111,
    JVMTI_ERROR_WRONG_PHASE          = 112,
    JVMTI_ERROR_INTERNAL             = 113
} jvmtiError;

typedef enum {
    JVMTI_PHASE_ONLOAD     = 1,
    JVMTI_PHASE_PRIMORDIAL = 2,
    JVMTI_PHASE_LIVE       = 4,
    JVMTI_PHASE_START      = 6,
    JVMTI_PHASE_DEAD       = 8
} jvmtiPhase;

typedef enum {
    JVMTI_DISABLE = 0,
    JVMTI_ENABLE  = 1
} jvmtiEventMode;

typedef enum {
    JVMTI_EVENT_CLASS_FILE_LOAD_HOOK = 54
} jvmtiEvent;

typedef struct {
    unsigned int can_tag_objects : 1;
    unsigned int can_generate_field_modification_events : 1;
    unsigned int can_generate_field_access_events : 1;
    unsigned int can_get_bytecodes : 1;
    unsigned int can_get_synthetic_attribute : 1;
    unsigned int can_get_owned_monitor_info : 1;
    unsigned int can_get_current_contended_monitor : 1;
    unsigned int can_get_monitor_info : 1;
    unsigned int can_pop_frame : 1;
    unsigned int can_redefine_classes : 1;
    unsigned int can_signal_thread : 1;
    unsigned int can_get_source_file_name : 1;
    unsigned int can_get_line_numbers : 1;
    unsigned int can_get_source_debug_extension : 1;
    unsigned int can_access_local_variables : 1;
    unsigned int can_maintain_original_method_order : 1;
    unsigned int can_generate_single_step_events : 1;
    unsigned int can_generate_exception_events : 1;
    unsigned int can_generate_frame_pop_events : 1;
    unsigned int can_generate_breakpoint_events : 1;
    unsigned int can_suspend : 1;
    unsigned int can_redefine_any_class : 1;
    unsigned int can_get_current_thread_cpu_time : 1;
    unsigned int can_get_thread_cpu_time : 1;
    unsigned int can_generate_method_entry_events : 1;
    unsigned int can_generate_method_exit_events : 1;
    unsigned int can_generate_all_class_hook_events : 1;
    unsigned int can_generate_compiled_method_load_events : 1;
    unsigned int can_generate_monitor_events : 1;
    unsigned int can_generate_vm_object_alloc_events : 1;
    unsigned int can_generate_native_method_bind_events : 1;
    unsigned int can_generate_garbage_collection_events : 1;
    unsigned int can_generate_object_free_events : 1;
    unsigned int can_force_early_return : 1;
    unsigned int can_get_owned_monitor_stack_depth_info : 1;
    unsigned int can_get_constant_pool : 1;
    unsigned int can_set_native_method_prefix : 1;
    unsigned int can_retransform_classes : 1;
    unsigned int can_retransform_any_class : 1;
    unsigned int can_generate_resource_exhaustion_heap_events : 1;
    unsigned int can_generate_resource_exhaustion_threads_events : 1;
    unsigned int can_generate_early_vmstart : 1;
    unsigned int can_generate_early_class_hook_events : 1;
    unsigned int can_generate_sampled_object_alloc_events : 1;
    unsigned int : 4;
    unsigned int : 16;
    unsigned int : 16;
    unsigned int : 16;
    unsigned int : 16;
    unsigned int : 16;
} jvmtiCapabilities;

typedef struct {
    lt_ref               klass;
    lt_i32               class_byte_count;
    const unsigned char *class_bytes;
} jvmtiClassDefinition;

struct jvmtiInterface_1_;
typedef const struct jvmtiInterface_1_ *jvmtiEnv;

typedef void (LT_CALL *jvmtiEventClassFileLoadHook)(
    jvmtiEnv *jvmti_env,
    void *opaque_ctx,
    lt_ref class_being_redefined,
    lt_ref loader,
    const char *name,
    lt_ref protection_domain,
    lt_i32 class_data_len,
    const unsigned char *class_data,
    lt_i32 *new_class_data_len,
    unsigned char **new_class_data);

typedef struct {
    char  *name;
    lt_i32 priority;
    lt_u8  is_daemon;
    lt_u8  _pad[3];
    lt_ref thread_group;
    lt_ref context_class_loader;
} jvmtiThreadInfo;

typedef struct {
    void *s0[4];
    jvmtiEventClassFileLoadHook ClassFileLoadHook;
    void *s1[32];
} jvmtiEventCallbacks;

struct jvmtiInterface_1_ {
    void *reserved1; /* 0 */
    jvmtiError (LT_CALL *SetEventNotificationMode)(jvmtiEnv *, jvmtiEventMode, jvmtiEvent, lt_ref); /* 1 */
    void *_pad_2; /* 2 */
    jvmtiError (LT_CALL *GetAllThreads)(jvmtiEnv *, lt_i32 *, lt_ref **); /* 3 */
    void *_pad_4_7[4]; /* 4..7 */
    jvmtiError (LT_CALL *GetThreadInfo)(jvmtiEnv *, lt_ref, jvmtiThreadInfo *); /* 8 */
    void *_pad_9_43[35]; /* 9..43 */
    jvmtiError (LT_CALL *IsModifiableClass)(jvmtiEnv *, lt_ref, lt_u8 *); /* 44 */
    jvmtiError (LT_CALL *Allocate)(jvmtiEnv *, lt_i64, unsigned char **); /* 45 */
    jvmtiError (LT_CALL *Deallocate)(jvmtiEnv *, unsigned char *); /* 46 */
    jvmtiError (LT_CALL *GetClassSignature)(jvmtiEnv *, lt_ref, char **, char **); /* 47 */
    void *_pad_48_50[3]; /* 48..50 */
    jvmtiError (LT_CALL *GetClassMethods)(jvmtiEnv *, lt_ref, lt_i32 *, void ***); /* 51 */
    void *_pad_52_62[11]; /* 52..62 */
    jvmtiError (LT_CALL *GetMethodName)(jvmtiEnv *, void *, char **, char **, char **); /* 63 */
    void *_pad_64_65[2]; /* 64..65 */
    void *reserved67; /* 66 */
    void *_pad_67_73[7]; /* 67..73 */
    jvmtiError (LT_CALL *GetBytecodes)(jvmtiEnv *, void *, lt_i32 *, unsigned char **); /* 74 */
    void *_pad_75_76[2]; /* 75..76 */
    jvmtiError (LT_CALL *GetLoadedClasses)(jvmtiEnv *, lt_i32 *, lt_ref **); /* 77 */
    void *_pad_78_85[8]; /* 78..85 */
    jvmtiError (LT_CALL *RedefineClasses)(jvmtiEnv *, lt_i32, const jvmtiClassDefinition *); /* 86 */
    jvmtiError (LT_CALL *GetVersionNumber)(jvmtiEnv *, lt_i32 *); /* 87 */
    jvmtiError (LT_CALL *GetCapabilities)(jvmtiEnv *, jvmtiCapabilities *); /* 88 */
    void *_pad_89_100[12]; /* 89..100 */
    jvmtiError (LT_CALL *GetThreadLocalStorage)(jvmtiEnv *, lt_ref, void **); /* 101 */
    jvmtiError (LT_CALL *SetThreadLocalStorage)(jvmtiEnv *, lt_ref, const void *); /* 102 */
    void *_pad_103[1]; /* 103 */
    void *reserved105; /* 104 */
    jvmtiError (LT_CALL *GetTag)(jvmtiEnv *, lt_ref, lt_i64 *); /* 105 */
    jvmtiError (LT_CALL *SetTag)(jvmtiEnv *, lt_ref, lt_i64); /* 106 */
    void *_pad_107_112[6]; /* 107..112 */
    jvmtiError (LT_CALL *GetObjectsWithTags)(jvmtiEnv *, lt_i32, const lt_i64 *, lt_i32 *, lt_ref **, lt_i64 **); /* 113 */
    void *_pad_114_120[7]; /* 114..120 */
    jvmtiError (LT_CALL *SetEventCallbacks)(jvmtiEnv *, const jvmtiEventCallbacks *, lt_i32); /* 121 */
    void *_pad_122_125[4]; /* 122..125 */
    jvmtiError (LT_CALL *DisposeEnvironment)(jvmtiEnv *); /* 126 */
    void *_pad_127_131[5]; /* 127..131 */
    jvmtiError (LT_CALL *GetPhase)(jvmtiEnv *, jvmtiPhase *); /* 132 */
    void *_pad_133_138[6]; /* 133..138 */
    jvmtiError (LT_CALL *GetPotentialCapabilities)(jvmtiEnv *, jvmtiCapabilities *); /* 139 */
    void *_pad_140[1]; /* 140 */
    jvmtiError (LT_CALL *AddCapabilities)(jvmtiEnv *, const jvmtiCapabilities *); /* 141 */
    jvmtiError (LT_CALL *RelinquishCapabilities)(jvmtiEnv *, const jvmtiCapabilities *); /* 142 */
    void *_pad_143_144[2]; /* 143..144 */
    jvmtiError (LT_CALL *GetConstantPool)(jvmtiEnv *, lt_ref, lt_i32 *, lt_i32 *, unsigned char **); /* 145 */
    jvmtiError (LT_CALL *GetEnvironmentLocalStorage)(jvmtiEnv *, void **); /* 146 */
    jvmtiError (LT_CALL *SetEnvironmentLocalStorage)(jvmtiEnv *, const void *); /* 147 */
    void *_pad_148_150[3]; /* 148..150 */
    jvmtiError (LT_CALL *RetransformClasses)(jvmtiEnv *, lt_i32, const lt_ref *); /* 151 */
    void *_pad_152_155[4]; /* 152..155 */
};

_Static_assert(sizeof(jvmtiCapabilities) == 16, "jvmtiCapabilities size");
_Static_assert(sizeof(jvmtiClassDefinition) == 24, "jvmtiClassDefinition size");
_Static_assert(sizeof(jvmtiThreadInfo) == 32, "jvmtiThreadInfo size");
_Static_assert(sizeof(jvmtiEventCallbacks) == 296, "jvmtiEventCallbacks size");
_Static_assert(offsetof(jvmtiEventCallbacks, ClassFileLoadHook) == 32, "cflh offset");
_Static_assert(sizeof(struct jvmtiInterface_1_) == 1248, "jvmtiInterface_1_ size");
_Static_assert(offsetof(struct jvmtiInterface_1_, SetEventNotificationMode) == 8, "off 8");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetAllThreads) == 24, "off 24");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetThreadInfo) == 64, "off 64");
_Static_assert(offsetof(struct jvmtiInterface_1_, IsModifiableClass) == 352, "off 352");
_Static_assert(offsetof(struct jvmtiInterface_1_, Allocate) == 360, "off 360");
_Static_assert(offsetof(struct jvmtiInterface_1_, Deallocate) == 368, "off 368");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetClassSignature) == 376, "off 376");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetClassMethods) == 408, "off 408");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetMethodName) == 504, "off 504");
_Static_assert(offsetof(struct jvmtiInterface_1_, reserved67) == 528, "off 528");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetBytecodes) == 592, "off 592");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetLoadedClasses) == 616, "off 616");
_Static_assert(offsetof(struct jvmtiInterface_1_, RedefineClasses) == 688, "off 688");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetVersionNumber) == 696, "off 696");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetCapabilities) == 704, "off 704");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetThreadLocalStorage) == 808, "off 808");
_Static_assert(offsetof(struct jvmtiInterface_1_, SetThreadLocalStorage) == 816, "off 816");
_Static_assert(offsetof(struct jvmtiInterface_1_, reserved105) == 832, "off 832");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetTag) == 840, "off 840");
_Static_assert(offsetof(struct jvmtiInterface_1_, SetTag) == 848, "off 848");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetObjectsWithTags) == 904, "off 904");
_Static_assert(offsetof(struct jvmtiInterface_1_, SetEventCallbacks) == 968, "off 968");
_Static_assert(offsetof(struct jvmtiInterface_1_, DisposeEnvironment) == 1008, "off 1008");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetPhase) == 1056, "off 1056");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetPotentialCapabilities) == 1112, "off 1112");
_Static_assert(offsetof(struct jvmtiInterface_1_, AddCapabilities) == 1128, "off 1128");
_Static_assert(offsetof(struct jvmtiInterface_1_, RelinquishCapabilities) == 1136, "off 1136");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetConstantPool) == 1160, "off 1160");
_Static_assert(offsetof(struct jvmtiInterface_1_, GetEnvironmentLocalStorage) == 1168, "off 1168");
_Static_assert(offsetof(struct jvmtiInterface_1_, SetEnvironmentLocalStorage) == 1176, "off 1176");
_Static_assert(offsetof(struct jvmtiInterface_1_, RetransformClasses) == 1208, "off 1208");

#endif
