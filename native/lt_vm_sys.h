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
int    lt_vm_get_guarded_ssns(int32_t *out, int max_count);

#endif
