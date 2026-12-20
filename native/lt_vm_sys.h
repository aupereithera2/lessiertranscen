#ifndef LT_VM_SYS_H
#define LT_VM_SYS_H

#include <windows.h>
#include <stdint.h>

LPVOID lt_vm_alloc(LPVOID addr, SIZE_T size, DWORD alloc_type, DWORD protect);
BOOL   lt_vm_protect(LPVOID addr, SIZE_T size, DWORD new_protect, PDWORD old_protect);
BOOL   lt_vm_free(LPVOID addr, SIZE_T size, DWORD free_type);

#endif
