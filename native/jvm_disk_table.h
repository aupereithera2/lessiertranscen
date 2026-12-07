#ifndef LESSIER_JVM_DISK_TABLE_H
#define LESSIER_JVM_DISK_TABLE_H

#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <jni.h>
#include <jvmti.h>
#include <stdint.h>
#include <string.h>
#include "hde64.h"

typedef struct {
    HMODULE module;
    uintptr_t base;
    uintptr_t end;
    uint32_t image_size;
    uint32_t data_rva;
    uint32_t data_size;
    uint8_t *mapped;
} lt_disk_jvm_t;

typedef struct {
    size_t offset;
    uintptr_t target;
    int is_jmp;
} lt_call_site_t;

typedef struct {
    void *ctor;
    void *doit;
    void *doit_prologue;
    void *vmthread_execute;
} lt_vm_redef_targets_t;

static int lt_mem_readable(const void *addr, size_t len) {
    MEMORY_BASIC_INFORMATION mbi;
    uintptr_t start, region_end;
    if (!addr || len == 0) return 0;
    if (!VirtualQuery(addr, &mbi, sizeof(mbi))) return 0;
    if (mbi.State != MEM_COMMIT) return 0;
    if (mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD)) return 0;
    start = (uintptr_t)addr;
    region_end = (uintptr_t)mbi.BaseAddress + mbi.RegionSize;
    return start + len >= start && start + len <= region_end;
}

static int lt_in_jvm(const lt_disk_jvm_t *img, uintptr_t addr) {
    return img && img->mapped && addr >= img->base && addr < img->end;
}

static int lt_in_jvm_ptr(const lt_disk_jvm_t *img, const void *p) {
    return lt_in_jvm(img, (uintptr_t)p);
}

static int lt_read_clean(const lt_disk_jvm_t *img, uintptr_t live_addr, void *dst, size_t len) {
    uintptr_t rva;
    if (!img || !img->mapped || live_addr < img->base) return 0;
    rva = live_addr - img->base;
    if (rva >= img->image_size || len > img->image_size - rva) return 0;
    memcpy(dst, img->mapped + rva, len);
    return 1;
}

static const uint8_t *lt_clean_ptr(const lt_disk_jvm_t *img, uintptr_t live_addr, size_t min_bytes) {
    uintptr_t rva;
    if (!img || !img->mapped || live_addr < img->base) return NULL;
    rva = live_addr - img->base;
    if (rva >= img->image_size || min_bytes > img->image_size - rva) return NULL;
    return img->mapped + rva;
}

static int lt_load_disk_jvm_image(lt_disk_jvm_t *out) {
    HMODULE jvm;
    wchar_t path[MAX_PATH * 4];
    DWORD n, total, chunk;
    HANDLE hf;
    LARGE_INTEGER fsz;
    uint8_t *file_buf, *mapped;
    const IMAGE_DOS_HEADER *dos;
    const IMAGE_NT_HEADERS64 *nt;
    const IMAGE_SECTION_HEADER *sec;
    uint32_t img_size, hdr_size, data_rva = 0, data_size = 0;
    uintptr_t live_base;
    intptr_t delta;
    IMAGE_DATA_DIRECTORY reloc_dir;
    WORD i;

    if (!out) return 0;
    if (out->mapped && out->base) return 1;

    jvm = GetModuleHandleW(L"jvm.dll");
    if (!jvm) return 0;
    n = GetModuleFileNameW(jvm, path, (DWORD)(sizeof(path) / sizeof(path[0])));
    if (n == 0 || n >= (DWORD)(sizeof(path) / sizeof(path[0]))) return 0;

    hf = CreateFileW(path, GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_DELETE | FILE_SHARE_WRITE,
                     NULL, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
    if (hf == INVALID_HANDLE_VALUE) return 0;
    if (!GetFileSizeEx(hf, &fsz) || fsz.QuadPart < 0x1000 || fsz.QuadPart > 128LL * 1024 * 1024) {
        CloseHandle(hf);
        return 0;
    }

    file_buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, (size_t)fsz.QuadPart);
    if (!file_buf) {
        CloseHandle(hf);
        return 0;
    }
    total = 0;
    while (total < (DWORD)fsz.QuadPart) {
        chunk = 0;
        if (!ReadFile(hf, file_buf + total, (DWORD)fsz.QuadPart - total, &chunk, NULL) || chunk == 0) break;
        total += chunk;
    }
    CloseHandle(hf);
    if (total != (DWORD)fsz.QuadPart) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }

    dos = (const IMAGE_DOS_HEADER *)file_buf;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew < 0 ||
        (size_t)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS64) > (size_t)fsz.QuadPart) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }
    nt = (const IMAGE_NT_HEADERS64 *)(file_buf + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE || nt->OptionalHeader.Magic != IMAGE_NT_OPTIONAL_HDR64_MAGIC) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }

    img_size = nt->OptionalHeader.SizeOfImage;
    hdr_size = nt->OptionalHeader.SizeOfHeaders;
    if (img_size < hdr_size || hdr_size > (uint32_t)fsz.QuadPart) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }

    mapped = (uint8_t *)HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, img_size);
    if (!mapped) {
        HeapFree(GetProcessHeap(), 0, file_buf);
        return 0;
    }
    memcpy(mapped, file_buf, hdr_size);

    sec = IMAGE_FIRST_SECTION(nt);
    for (i = 0; i < nt->FileHeader.NumberOfSections; ++i) {
        uint32_t va = sec[i].VirtualAddress;
        uint32_t file_off = sec[i].PointerToRawData;
        uint32_t file_sz = sec[i].SizeOfRawData;
        if (file_off < (uint32_t)fsz.QuadPart && va < img_size) {
            uint32_t rem_file = (uint32_t)fsz.QuadPart - file_off;
            uint32_t copy_len = file_sz < rem_file ? file_sz : rem_file;
            if (copy_len > img_size - va) copy_len = img_size - va;
            if (copy_len > 0) memcpy(mapped + va, file_buf + file_off, copy_len);
        }
        if (memcmp(sec[i].Name, ".data", 5) == 0 && sec[i].Name[5] == '\0') {
            data_rva = va;
            data_size = sec[i].Misc.VirtualSize > file_sz ? sec[i].Misc.VirtualSize : file_sz;
        }
    }

    live_base = (uintptr_t)jvm;
    delta = (intptr_t)(live_base - nt->OptionalHeader.ImageBase);
    reloc_dir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_BASERELOC];
    if (delta != 0 && reloc_dir.VirtualAddress != 0 && reloc_dir.Size >= sizeof(IMAGE_BASE_RELOCATION)) {
        uint32_t off = reloc_dir.VirtualAddress;
        uint32_t end_off = off + reloc_dir.Size;
        if (end_off > img_size) end_off = img_size;
        while (off + sizeof(IMAGE_BASE_RELOCATION) <= end_off) {
            const IMAGE_BASE_RELOCATION *blk = (const IMAGE_BASE_RELOCATION *)(mapped + off);
            size_t count, k;
            const uint16_t *entries;
            if (blk->SizeOfBlock < sizeof(IMAGE_BASE_RELOCATION) || off + blk->SizeOfBlock > end_off) break;
            count = (blk->SizeOfBlock - sizeof(IMAGE_BASE_RELOCATION)) / sizeof(uint16_t);
            entries = (const uint16_t *)(blk + 1);
            for (k = 0; k < count; ++k) {
                uint16_t type = entries[k] >> 12;
                uint16_t page_off = entries[k] & 0x0FFFu;
                uint32_t target_rva = blk->VirtualAddress + page_off;
                if (type == IMAGE_REL_BASED_DIR64 && target_rva + 8 <= img_size) {
                    uintptr_t val = 0;
                    memcpy(&val, mapped + target_rva, 8);
                    val = (uintptr_t)((intptr_t)val + delta);
                    memcpy(mapped + target_rva, &val, 8);
                } else if (type == IMAGE_REL_BASED_HIGHLOW && target_rva + 4 <= img_size) {
                    uint32_t val = 0;
                    memcpy(&val, mapped + target_rva, 4);
                    val = (uint32_t)((int64_t)val + delta);
                    memcpy(mapped + target_rva, &val, 4);
                }
            }
            off += blk->SizeOfBlock;
        }
    }

    HeapFree(GetProcessHeap(), 0, file_buf);
    out->module = jvm;
    out->base = live_base;
    out->end = live_base + img_size;
    out->image_size = img_size;
    out->data_rva = data_rva;
    out->data_size = data_size;
    out->mapped = mapped;
    return 1;
}

static int lt_validate_jvmti_table(const lt_disk_jvm_t *img, const struct jvmtiInterface_1_ *tbl) {
    const void *const *slots = (const void *const *)tbl;
    size_t nslots = sizeof(struct jvmtiInterface_1_) / sizeof(void *);
    int valid = 0;
    size_t i;
    if (tbl->reserved1 != NULL || tbl->reserved67 != NULL || tbl->reserved105 != NULL) return 0;
    if (!lt_in_jvm_ptr(img, (const void *)tbl->SetEventNotificationMode) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->AddCapabilities) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->GetLoadedClasses) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->RedefineClasses) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->RetransformClasses) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->DisposeEnvironment) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->SetEventCallbacks) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->GetBytecodes) ||
        !lt_in_jvm_ptr(img, (const void *)tbl->GetConstantPool)) {
        return 0;
    }
    for (i = 0; i < nslots; ++i) {
        if (slots[i] && lt_in_jvm_ptr(img, slots[i])) ++valid;
    }
    return valid >= 110;
}

static int lt_find_true_jvmti_vtable(const lt_disk_jvm_t *img,
                                     jvmtiEnv *sample_ti,
                                     struct jvmtiInterface_1_ *out_table,
                                     void **out_live_vtable_addr) {
    const IMAGE_DOS_HEADER *dos;
    const IMAGE_NT_HEADERS64 *nt;
    const IMAGE_SECTION_HEADER *sec;
    WORD s;

    if (!img || !img->mapped) return 0;
    if (sample_ti && lt_mem_readable(sample_ti, sizeof(void *))) {
        uintptr_t live_vt = (uintptr_t)(*sample_ti);
        if (lt_in_jvm(img, live_vt)) {
            struct jvmtiInterface_1_ cand;
            if (lt_read_clean(img, live_vt, &cand, sizeof(cand)) && lt_validate_jvmti_table(img, &cand)) {
                *out_table = cand;
                if (out_live_vtable_addr) *out_live_vtable_addr = (void *)live_vt;
                return 1;
            }
        }
    }

    dos = (const IMAGE_DOS_HEADER *)img->mapped;
    nt = (const IMAGE_NT_HEADERS64 *)(img->mapped + dos->e_lfanew);
    sec = IMAGE_FIRST_SECTION(nt);
    for (s = 0; s < nt->FileHeader.NumberOfSections; ++s) {
        uint32_t va, sz, off;
        if (memcmp(sec[s].Name, ".data", 5) != 0 && memcmp(sec[s].Name, ".rdata", 6) != 0) continue;
        va = sec[s].VirtualAddress;
        sz = sec[s].SizeOfRawData < (img->image_size - va) ? sec[s].SizeOfRawData : (img->image_size - va);
        if (sz < sizeof(struct jvmtiInterface_1_)) continue;
        for (off = 0; off + sizeof(struct jvmtiInterface_1_) <= sz; off += sizeof(void *)) {
            uintptr_t live_addr = img->base + va + off;
            struct jvmtiInterface_1_ cand;
            if (!lt_read_clean(img, live_addr, &cand, sizeof(cand))) break;
            if (lt_validate_jvmti_table(img, &cand)) {
                *out_table = cand;
                if (out_live_vtable_addr) *out_live_vtable_addr = (void *)live_addr;
                return 1;
            }
        }
    }
    return 0;
}

static void *lt_find_true_jni_get_env(const lt_disk_jvm_t *img, JavaVM *vm) {
    const IMAGE_DOS_HEADER *dos;
    const IMAGE_NT_HEADERS64 *nt;
    const IMAGE_SECTION_HEADER *sec;
    WORD s;

    if (!img || !img->mapped || !vm || !lt_mem_readable(vm, sizeof(void *))) return NULL;
    {
        uintptr_t vt_addr = (uintptr_t)(*vm);
        if (lt_in_jvm(img, vt_addr)) {
            struct JNIInvokeInterface_ clean_vt;
            if (lt_read_clean(img, vt_addr, &clean_vt, sizeof(clean_vt))) {
                void *fn = (void *)clean_vt.GetEnv;
                if (lt_in_jvm_ptr(img, fn)) return fn;
            }
        }
    }

    dos = (const IMAGE_DOS_HEADER *)img->mapped;
    nt = (const IMAGE_NT_HEADERS64 *)(img->mapped + dos->e_lfanew);
    sec = IMAGE_FIRST_SECTION(nt);
    for (s = 0; s < nt->FileHeader.NumberOfSections; ++s) {
        uint32_t va, sz, off;
        if (memcmp(sec[s].Name, ".data", 5) != 0 && memcmp(sec[s].Name, ".rdata", 6) != 0) continue;
        va = sec[s].VirtualAddress;
        sz = sec[s].SizeOfRawData < (img->image_size - va) ? sec[s].SizeOfRawData : (img->image_size - va);
        if (sz < sizeof(struct JNIInvokeInterface_)) continue;
        for (off = 0; off + sizeof(struct JNIInvokeInterface_) <= sz; off += sizeof(void *)) {
            struct JNIInvokeInterface_ cand;
            if (!lt_read_clean(img, img->base + va + off, &cand, sizeof(cand))) break;
            if (cand.reserved0 == NULL && cand.reserved1 == NULL && cand.reserved2 == NULL &&
                lt_in_jvm_ptr(img, (const void *)cand.DestroyJavaVM) &&
                lt_in_jvm_ptr(img, (const void *)cand.AttachCurrentThread) &&
                lt_in_jvm_ptr(img, (const void *)cand.DetachCurrentThread) &&
                lt_in_jvm_ptr(img, (const void *)cand.GetEnv) &&
                lt_in_jvm_ptr(img, (const void *)cand.AttachCurrentThreadAsDaemon)) {
                uintptr_t ge = (uintptr_t)cand.GetEnv;
                const uint8_t *code = lt_clean_ptr(img, ge, 220);
                size_t pos;
                if (!code) continue;
                for (pos = 0; pos < 200; ) {
                    hde64s hs;
                    unsigned int ilen = hde64_disasm(code + pos, &hs);
                    if (!ilen) break;
                    if (hs.opcode == 0xE9) {
                        uintptr_t tgt = ge + pos + ilen + (intptr_t)(int32_t)hs.imm.imm32;
                        if (lt_in_jvm(img, tgt) && tgt != ge) return (void *)ge;
                    }
                    pos += ilen;
                }
            }
        }
    }
    return (void *)(*vm)->GetEnv;
}

static size_t lt_scan_clean_calls(const lt_disk_jvm_t *img, void *fn, size_t max_bytes,
                                  lt_call_site_t *out, size_t max_out) {
    uintptr_t fn_addr;
    const uint8_t *p;
    size_t limit, pos, count = 0;

    if (!fn || !lt_in_jvm_ptr(img, fn) || !out || max_out == 0) return 0;
    fn_addr = (uintptr_t)fn;
    p = lt_clean_ptr(img, fn_addr, 16);
    if (!p) return 0;
    limit = (size_t)(img->end - fn_addr);
    if (limit > max_bytes) limit = max_bytes;

    for (pos = 0; pos < limit && count < max_out; ) {
        hde64s hs;
        unsigned int ilen;
        if (pos > 16 && p[pos] == 0xCC && pos + 1 < limit && p[pos + 1] == 0xCC) break;
        ilen = hde64_disasm(p + pos, &hs);
        if (!ilen || pos + ilen > limit) break;
        if (hs.opcode == 0xE8 || hs.opcode == 0xE9) {
            uintptr_t tgt = fn_addr + pos + ilen + (intptr_t)(int32_t)hs.imm.imm32;
            if (lt_in_jvm(img, tgt) && (tgt < fn_addr || tgt >= fn_addr + limit)) {
                out[count].offset = pos;
                out[count].target = tgt;
                out[count].is_jmp = (hs.opcode == 0xE9);
                count++;
            }
        }
        pos += ilen;
    }
    return count;
}

static int lt_contains_target(const lt_call_site_t *list, size_t n, uintptr_t t) {
    size_t i;
    for (i = 0; i < n; ++i) {
        if (list[i].target == t) return 1;
    }
    return 0;
}

static int lt_contains_uptr(const uintptr_t *arr, size_t n, uintptr_t t) {
    size_t i;
    for (i = 0; i < n; ++i) {
        if (arr[i] == t) return 1;
    }
    return 0;
}

static void *lt_find_get_jvmti_interface(const lt_disk_jvm_t *img, void *jni_get_env) {
    lt_call_site_t sites[32];
    size_t n = lt_scan_clean_calls(img, jni_get_env, 240, sites, 32);
    size_t i;
    for (i = 0; i < n; ++i) {
        if (sites[i].is_jmp) return (void *)sites[i].target;
    }
    return NULL;
}

static size_t lt_collect_shared_wrapper_helpers(const lt_disk_jvm_t *img,
                                                const struct jvmtiInterface_1_ *vt,
                                                uintptr_t *shared_out,
                                                size_t max_shared) {
    lt_call_site_t a[64], b[64], c[64];
    size_t na = lt_scan_clean_calls(img, (void *)vt->RedefineClasses, 512, a, 64);
    size_t nb = lt_scan_clean_calls(img, (void *)vt->RetransformClasses, 512, b, 64);
    size_t nc = lt_scan_clean_calls(img, (void *)vt->DisposeEnvironment, 512, c, 64);
    size_t n_shared = 0, i;

    for (i = 0; i < na && n_shared < max_shared; ++i) {
        if (lt_contains_target(b, nb, a[i].target) &&
            lt_contains_target(c, nc, a[i].target) &&
            !lt_contains_uptr(shared_out, n_shared, a[i].target)) {
            shared_out[n_shared++] = a[i].target;
        }
    }
    return n_shared;
}

static void *lt_find_create_a_jvmti(const lt_disk_jvm_t *img,
                                    void *get_jvmti_if,
                                    const uintptr_t *shared_helpers,
                                    size_t n_shared) {
    lt_call_site_t sites[64];
    size_t n = lt_scan_clean_calls(img, get_jvmti_if, 320, sites, 64);
    void *candidate = NULL;
    size_t i;
    for (i = 0; i < n; ++i) {
        if (sites[i].is_jmp) continue;
        if (!lt_contains_uptr(shared_helpers, n_shared, sites[i].target)) {
            candidate = (void *)sites[i].target;
        }
    }
    return candidate;
}

static void *lt_find_internal_jvmti_method(const lt_disk_jvm_t *img,
                                           void *wrapper_fn,
                                           const uintptr_t *shared_helpers,
                                           size_t n_shared) {
    lt_call_site_t sites[64];
    size_t n = lt_scan_clean_calls(img, wrapper_fn, 560, sites, 64);
    uintptr_t exit_helper;
    size_t i;

    if (n < 4 || n_shared < 3) return NULL;
    exit_helper = shared_helpers[n_shared - 3];
    for (i = n; i-- > 1; ) {
        if (sites[i].target == exit_helper && !lt_contains_uptr(shared_helpers, n_shared, sites[i - 1].target)) {
            return (void *)sites[i - 1].target;
        }
    }
    for (i = n; i-- > 0; ) {
        if (!sites[i].is_jmp && !lt_contains_uptr(shared_helpers, n_shared, sites[i].target)) {
            return (void *)sites[i].target;
        }
    }
    return NULL;
}

static int lt_probe_vm_redef_ctor(const lt_disk_jvm_t *img, uintptr_t cand_ctor, uintptr_t cand_exec,
                                  lt_vm_redef_targets_t *out) {
    const uint8_t *p = lt_clean_ptr(img, cand_ctor, 160);
    size_t pos;
    if (!p) return 0;
    for (pos = 0; pos < 120; ) {
        hde64s hs;
        unsigned int ilen;
        if (pos > 8 && p[pos] == 0xCC && p[pos + 1] == 0xCC) break;
        ilen = hde64_disasm(p + pos, &hs);
        if (!ilen) break;
        if (hs.opcode == 0x8D && (hs.modrm & 0xC7) == 0x05) {
            uintptr_t vft_addr = cand_ctor + pos + ilen + (intptr_t)(int32_t)hs.disp.disp32;
            uintptr_t slots[9];
            if (lt_read_clean(img, vft_addr, slots, sizeof(slots))) {
                int code_ok = 0, k;
                const uint8_t *type_fn;
                for (k = 0; k < 9; ++k) if (lt_in_jvm(img, slots[k])) ++code_ok;
                type_fn = lt_clean_ptr(img, slots[3], 6);
                if (code_ok == 9 && type_fn && type_fn[0] == 0xB8 && type_fn[2] == 0x00 &&
                    type_fn[3] == 0x00 && type_fn[4] == 0x00 && type_fn[5] == 0xC3) {
                    out->ctor = (void *)cand_ctor;
                    out->doit = (void *)slots[0];
                    out->doit_prologue = (void *)slots[1];
                    out->vmthread_execute = (void *)cand_exec;
                    return 1;
                }
            }
        }
        pos += ilen;
    }
    return 0;
}

static int lt_find_vm_redefine_targets(const lt_disk_jvm_t *img,
                                       void *internal_redefine,
                                       void *internal_retransform,
                                       lt_vm_redef_targets_t *out) {
    lt_call_site_t rc[64], rt[96];
    size_t nrc, nrt, i, j;
    if (!internal_redefine || !internal_retransform || !out) return 0;
    nrc = lt_scan_clean_calls(img, internal_redefine, 640, rc, 64);
    nrt = lt_scan_clean_calls(img, internal_retransform, 1400, rt, 96);

    for (i = 0; i + 1 < nrc; ++i) {
        if (rc[i].is_jmp || rc[i + 1].is_jmp) continue;
        if (rc[i + 1].offset - rc[i].offset > 32) continue;
        for (j = 0; j + 1 < nrt; ++j) {
            if (rt[j].target == rc[i].target && rt[j + 1].target == rc[i + 1].target &&
                rt[j + 1].offset - rt[j].offset <= 32) {
                if (lt_probe_vm_redef_ctor(img, rc[i].target, rc[i + 1].target, out)) {
                    return 1;
                }
            }
        }
    }
    return 0;
}

#endif
