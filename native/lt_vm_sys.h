#ifndef LT_VM_SYS_H
#define LT_VM_SYS_H

#include <windows.h>
#include <stdint.h>

void   lt_vm_init_ssns(void);
LPVOID lt_vm_alloc(LPVOID addr, SIZE_T size, DWORD alloc_type, DWORD protect);
BOOL   lt_vm_protect(LPVOID addr, SIZE_T size, DWORD new_protect, PDWORD old_protect);
LONG   lt_vm_protect_nt(HANDLE proc, PVOID *base, PSIZE_T region, ULONG new_protect, PULONG old_protect);
BOOL   lt_vm_free(LPVOID addr, SIZE_T size, DWORD free_type);
SIZE_T lt_vm_query(LPCVOID addr, PMEMORY_BASIC_INFORMATION mbi, SIZE_T mbi_size);
HANDLE lt_vm_create_thread(LPTHREAD_START_ROUTINE start, LPVOID param, DWORD flags, LPDWORD out_tid);
HANDLE lt_vm_open_process(DWORD access, DWORD pid);
LONG   lt_vm_terminate_process(HANDLE proc, LONG status);
HANDLE lt_vm_open_thread(DWORD access, DWORD tid);
LONG   lt_vm_suspend_thread(HANDLE thread, PULONG prev_count);
LONG   lt_vm_resume_thread(HANDLE thread, PULONG prev_count);
LONG   lt_vm_duplicate_object(HANDLE src_proc, HANDLE src_h, HANDLE dst_proc, PHANDLE dst_h,
                              ACCESS_MASK access, ULONG handle_attr, ULONG options);
LONG   lt_vm_query_system_info(ULONG info_class, PVOID buf, ULONG len, PULONG ret_len);
LONG   lt_vm_query_info_process(HANDLE proc, ULONG info_class, PVOID buf, ULONG len, PULONG ret_len);
LONG   lt_vm_query_info_thread(HANDLE thread, ULONG info_class, PVOID buf, ULONG len, PULONG ret_len);
int    lt_vm_get_guarded_ssns(int32_t *out, int max_count);
void  *lt_pe_get_export(HMODULE mod, const char *name);
int    lt_vm_enum_self_threads(DWORD *out_tids, int max_count);
typedef int (*lt_vm_proc_cb_t)(DWORD pid, DWORD ppid, const wchar_t *image_name, size_t name_chars, void *ctx);
int    lt_vm_enum_processes(lt_vm_proc_cb_t cb, void *ctx);

#endif
