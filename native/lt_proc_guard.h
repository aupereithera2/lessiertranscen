#ifndef LT_PROC_GUARD_H
#define LT_PROC_GUARD_H

#include <windows.h>
#include <stdint.h>
#include <stddef.h>
#include <string.h>

typedef struct {
    USHORT Length;
    USHORT MaximumLength;
    PWSTR  Buffer;
} lt_pg_unicode_string_t;

typedef struct {
    ULONG_PTR Attribute;
    SIZE_T    Size;
    union {
        ULONG_PTR Value;
        PVOID     ValuePtr;
    };
    PSIZE_T   ReturnLength;
} lt_ps_attribute_t;

typedef struct {
    SIZE_T            TotalLength;
    lt_ps_attribute_t Attributes[1];
} lt_ps_attribute_list_t;

typedef LONG (NTAPI *pfn_NtCreateProcessEx)(
        PHANDLE, ACCESS_MASK, PVOID, HANDLE, ULONG, HANDLE, HANDLE, HANDLE, BOOLEAN);
typedef LONG (NTAPI *pfn_NtCreateProcess)(
        PHANDLE, ACCESS_MASK, PVOID, HANDLE, BOOLEAN, HANDLE, HANDLE, HANDLE);
typedef BOOL (WINAPI *pfn_CreateProcessInternalW)(
        HANDLE, LPCWSTR, LPWSTR, LPSECURITY_ATTRIBUTES, LPSECURITY_ATTRIBUTES,
        BOOL, DWORD, LPVOID, LPCWSTR, LPSTARTUPINFOW, LPPROCESS_INFORMATION, PHANDLE);
typedef LONG (NTAPI *pfn_NtMapViewOfSection)(
        HANDLE, HANDLE, PVOID *, ULONG_PTR, SIZE_T, PLARGE_INTEGER, PSIZE_T, ULONG, ULONG, ULONG);
typedef LONG (NTAPI *pfn_NtUnmapViewOfSection)(HANDLE, PVOID);

#define LT_PS_ATTRIBUTE_IMAGE_NAME 0x20005ULL

static int lt_tguard_readable(const void *addr, size_t len);

static int lt_pg_tolower_w(wchar_t c) {
    return (c >= L'A' && c <= L'Z') ? (int)(c + (L'a' - L'A')) : (int)c;
}

static int lt_pg_tolower_a(unsigned char c) {
    return (c >= 'A' && c <= 'Z') ? (int)(c + ('a' - 'A')) : (int)c;
}

static int lt_pg_eq_ci_w_a(const wchar_t *w, size_t wlen, const char *a) {
    size_t i = 0;
    if (!w || !a) return 0;
    while (a[i] != '\0') {
        if (i >= wlen) return 0;
        if (lt_pg_tolower_w(w[i]) != lt_pg_tolower_a((unsigned char)a[i])) return 0;
        i++;
    }
    return i == wlen;
}

static int lt_pg_contains_ci_w_a(const wchar_t *hay, size_t hlen, const char *needle) {
    size_t nlen = 0, i, j;
    if (!hay || !needle || !needle[0]) return 0;
    while (needle[nlen]) nlen++;
    if (nlen > hlen) return 0;
    for (i = 0; i + nlen <= hlen; ++i) {
        int ok = 1;
        for (j = 0; j < nlen; ++j) {
            if (lt_pg_tolower_w(hay[i + j]) != lt_pg_tolower_a((unsigned char)needle[j])) {
                ok = 0;
                break;
            }
        }
        if (ok) return 1;
    }
    return 0;
}

static int lt_pg_contains_ci_mem_a(const uint8_t *buf, size_t len, const char *needle) {
    size_t nlen = 0, i, j;
    if (!buf || !needle || !needle[0]) return 0;
    while (needle[nlen]) nlen++;
    if (nlen > len) return 0;
    for (i = 0; i + nlen <= len; ++i) {
        int ok = 1;
        for (j = 0; j < nlen; ++j) {
            if (lt_pg_tolower_a(buf[i + j]) != lt_pg_tolower_a((unsigned char)needle[j])) {
                ok = 0;
                break;
            }
        }
        if (ok) return 1;
    }
    return 0;
}

static int lt_pg_contains_ci_mem_utf16le(const uint8_t *buf, size_t len, const char *needle) {
    size_t nlen = 0, i, j;
    if (!buf || !needle || !needle[0]) return 0;
    while (needle[nlen]) nlen++;
    if (nlen * 2u > len) return 0;
    for (i = 0; i + nlen * 2u <= len; ++i) {
        int ok = 1;
        for (j = 0; j < nlen; ++j) {
            if (buf[i + j * 2u + 1u] != 0u
                    || lt_pg_tolower_a(buf[i + j * 2u]) != lt_pg_tolower_a((unsigned char)needle[j])) {
                ok = 0;
                break;
            }
        }
        if (ok) return 1;
    }
    return 0;
}

static int lt_pg_eq_ci_a(const char *s, const char *target) {
    if (!s || !target) return 0;
    while (*s && *target) {
        if (lt_pg_tolower_a((unsigned char)*s) != lt_pg_tolower_a((unsigned char)*target)) return 0;
        s++;
        target++;
    }
    return *s == '\0' && *target == '\0';
}

static size_t lt_pg_strip_ext_and_trim(const wchar_t *base, size_t len) {
    while (len > 0 && (base[len - 1] == L' ' || base[len - 1] == L'\t' || base[len - 1] == L'.' || base[len - 1] == L'"')) {
        len--;
    }
    if (len > 4) {
        const wchar_t *tail = base + (len - 4);
        if (lt_pg_eq_ci_w_a(tail, 4, ".exe")
                || lt_pg_eq_ci_w_a(tail, 4, ".com")
                || lt_pg_eq_ci_w_a(tail, 4, ".bat")
                || lt_pg_eq_ci_w_a(tail, 4, ".cmd")
                || lt_pg_eq_ci_w_a(tail, 4, ".scr")
                || lt_pg_eq_ci_w_a(tail, 4, ".pif")) {
            len -= 4;
        }
    }
    while (len > 0 && (base[len - 1] == L' ' || base[len - 1] == L'.')) {
        len--;
    }
    return len;
}

static const wchar_t *lt_pg_basename_w(const wchar_t *path, size_t pathLen, size_t *outLen) {
    size_t start = 0;
    size_t end = pathLen;
    while (start < end && (path[start] == L' ' || path[start] == L'"')) start++;
    while (end > start && (path[end - 1] == L' ' || path[end - 1] == L'"')) end--;
    size_t lastSep = start;
    int hasSep = 0;
    for (size_t i = start; i < end; ++i) {
        if (path[i] == L'\\' || path[i] == L'/') {
            lastSep = i + 1;
            hasSep = 1;
        }
    }
    const wchar_t *b = path + (hasSep ? lastSep : start);
    size_t blen = end - (hasSep ? lastSep : start);
    if (outLen) *outLen = blen;
    return b;
}

static int lt_pg_is_java_basename_w(const wchar_t *base, size_t rawLen) {
    static const char *const kJavaTools[] = {
        "java", "javaw", "javaws", "jcmd", "jps", "jstack", "jmap", "jattach",
        "jinfo", "jshell", "jjs", "jdb", "javac", "javap", "jrunscript",
        "keytool", "appletviewer", "rmiregistry", "jar", "jarsigner", "jlink", "jpackage"
    };
    size_t len = lt_pg_strip_ext_and_trim(base, rawLen);
    if (len == 0) return 0;
    for (size_t i = 0; i < sizeof(kJavaTools) / sizeof(kJavaTools[0]); ++i) {
        if (lt_pg_eq_ci_w_a(base, len, kJavaTools[i])) return 1;
    }
    /* 8.3 short names like JAVA~1 / JAVAW~1 / JATTA~1 */
    if (len >= 6
            && lt_pg_tolower_w(base[0]) == 'j'
            && lt_pg_tolower_w(base[1]) == 'a'
            && lt_pg_tolower_w(base[2]) == 'v'
            && lt_pg_tolower_w(base[3]) == 'a') {
        for (size_t i = 4; i < len; ++i) {
            if (base[i] == L'~') return 1;
        }
    }
    return 0;
}

static int lt_pg_is_shell_basename_w(const wchar_t *base, size_t rawLen) {
    static const char *const kShells[] = {
        "cmd", "powershell", "pwsh", "wscript", "cscript", "mshta", "conhost", "wt", "bash", "sh"
    };
    size_t len = lt_pg_strip_ext_and_trim(base, rawLen);
    if (len == 0) return 0;
    for (size_t i = 0; i < sizeof(kShells) / sizeof(kShells[0]); ++i) {
        if (lt_pg_eq_ci_w_a(base, len, kShells[i])) return 1;
    }
    return 0;
}

static size_t lt_pg_rva_to_off(const uint8_t *buf, size_t len, uint32_t rva,
                               const IMAGE_SECTION_HEADER *secs, WORD nsecs, int isMapped) {
    if (isMapped) {
        return (size_t)rva < len ? (size_t)rva : (size_t)-1;
    }
    for (WORD i = 0; i < nsecs; ++i) {
        uint32_t va = secs[i].VirtualAddress;
        uint32_t vsz = secs[i].Misc.VirtualSize ? secs[i].Misc.VirtualSize : secs[i].SizeOfRawData;
        if (rva >= va && rva < va + vsz) {
            uint32_t delta = rva - va;
            if (delta < secs[i].SizeOfRawData) {
                size_t off = (size_t)secs[i].PointerToRawData + (size_t)delta;
                if (off < len) return off;
            }
            return (size_t)-1;
        }
    }
    return (size_t)rva < len ? (size_t)rva : (size_t)-1;
}

/* Parses PE Import Directory + bounded version/string markers to catch renamed/copied java.exe
   and custom C/C++ launchers that statically or dynamically link jli.dll / jvm.dll. */
static int lt_pg_pe_is_java_variant(const uint8_t *buf, size_t len, int isMapped) {
    if (!buf || len < sizeof(IMAGE_DOS_HEADER) + 0x80u) return 0;
    const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)buf;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return 0;
    if (dos->e_lfanew < 0 || (size_t)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS32) > len) return 0;

    const uint8_t *ntPtr = buf + (size_t)dos->e_lfanew;
    if (*(const DWORD *)ntPtr != IMAGE_NT_SIGNATURE) return 0;
    const IMAGE_FILE_HEADER *fh = (const IMAGE_FILE_HEADER *)(ntPtr + 4);
    WORD optMagic = *(const WORD *)(ntPtr + 4 + sizeof(IMAGE_FILE_HEADER));
    DWORD impRva = 0, impSize = 0;

    if (optMagic == IMAGE_NT_OPTIONAL_HDR64_MAGIC) {
        if ((size_t)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS64) > len) return 0;
        const IMAGE_NT_HEADERS64 *nt64 = (const IMAGE_NT_HEADERS64 *)ntPtr;
        impRva = nt64->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].VirtualAddress;
        impSize = nt64->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].Size;
    } else if (optMagic == IMAGE_NT_OPTIONAL_HDR32_MAGIC) {
        const IMAGE_NT_HEADERS32 *nt32 = (const IMAGE_NT_HEADERS32 *)ntPtr;
        impRva = nt32->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].VirtualAddress;
        impSize = nt32->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].Size;
    } else {
        return 0;
    }

    size_t secOff = (size_t)dos->e_lfanew + 4u + sizeof(IMAGE_FILE_HEADER) + (size_t)fh->SizeOfOptionalHeader;
    WORD nsecs = fh->NumberOfSections;
    if (nsecs > 96u || secOff + (size_t)nsecs * sizeof(IMAGE_SECTION_HEADER) > len) {
        nsecs = 0;
    }
    const IMAGE_SECTION_HEADER *secs = nsecs ? (const IMAGE_SECTION_HEADER *)(buf + secOff) : NULL;

    /* 1. Import Table check: EVERY OpenJDK/Oracle/Microsoft/Temurin/Zulu/GraalVM java.exe / javaw.exe
       / jcmd.exe / jps.exe statically imports jli.dll or jvm.dll! */
    if (impRva != 0 && impSize >= sizeof(IMAGE_IMPORT_DESCRIPTOR)) {
        size_t impOff = lt_pg_rva_to_off(buf, len, impRva, secs, nsecs, isMapped);
        if (impOff != (size_t)-1) {
            for (int i = 0; i < 256; ++i) {
                size_t descOff = impOff + (size_t)i * sizeof(IMAGE_IMPORT_DESCRIPTOR);
                if (descOff + sizeof(IMAGE_IMPORT_DESCRIPTOR) > len) break;
                const IMAGE_IMPORT_DESCRIPTOR *desc = (const IMAGE_IMPORT_DESCRIPTOR *)(buf + descOff);
                if (desc->Name == 0 && desc->FirstThunk == 0) break;
                if (desc->Name != 0) {
                    size_t nameOff = lt_pg_rva_to_off(buf, len, desc->Name, secs, nsecs, isMapped);
                    if (nameOff != (size_t)-1) {
                        char dllName[64];
                        size_t k = 0;
                        while (k + 1 < sizeof(dllName) && nameOff + k < len && buf[nameOff + k] != 0) {
                            dllName[k] = (char)buf[nameOff + k];
                            k++;
                        }
                        dllName[k] = '\0';
                        if (lt_pg_eq_ci_a(dllName, "jli.dll") || lt_pg_eq_ci_a(dllName, "jvm.dll")) {
                            return 1;
                        }
                    }
                }
            }
        }
    }

    /* 2. Version resource (UTF-16LE OriginalFilename/ProductName) & custom C++ JVM launcher stub check */
    size_t scanLen = len > (512u * 1024u) ? (512u * 1024u) : len;
    if (lt_pg_contains_ci_mem_utf16le(buf, scanLen, "OpenJDK Platform binary")
            || lt_pg_contains_ci_mem_utf16le(buf, scanLen, "Java(TM) Platform SE binary")
            || lt_pg_contains_ci_mem_utf16le(buf, scanLen, "java.exe")
            || lt_pg_contains_ci_mem_utf16le(buf, scanLen, "javaw.exe")
            || lt_pg_contains_ci_mem_utf16le(buf, scanLen, "javaws.exe")) {
        return 1;
    }
    int hasJvmDllRef = lt_pg_contains_ci_mem_a(buf, scanLen, "jli.dll")
            || lt_pg_contains_ci_mem_a(buf, scanLen, "jvm.dll")
            || lt_pg_contains_ci_mem_utf16le(buf, scanLen, "jli.dll")
            || lt_pg_contains_ci_mem_utf16le(buf, scanLen, "jvm.dll");
    if (hasJvmDllRef) {
        if (lt_pg_contains_ci_mem_a(buf, scanLen, "JLI_Launch")
                || lt_pg_contains_ci_mem_a(buf, scanLen, "JNI_CreateJavaVM")
                || lt_pg_contains_ci_mem_a(buf, scanLen, "JNI_GetCreatedJavaVMs")
                || lt_pg_contains_ci_mem_a(buf, scanLen, "com/sun/tools/attach")) {
            return 1;
        }
    }
    return 0;
}

static size_t lt_pg_normalize_win32_path(const wchar_t *in, size_t inLen, wchar_t *out, size_t outCap) {
    size_t s = 0, e = inLen, n = 0;
    if (!in || inLen == 0 || !out || outCap < 4) return 0;
    while (s < e && (in[s] == L' ' || in[s] == L'\t' || in[s] == L'"')) s++;
    while (e > s && (in[e - 1] == L' ' || in[e - 1] == L'\t' || in[e - 1] == L'"')) e--;
    if (e - s >= 4 && in[s] == L'\\' && in[s + 1] == L'?' && in[s + 2] == L'?' && in[s + 3] == L'\\') {
        s += 4;
    } else if (e - s >= 4 && in[s] == L'\\' && in[s + 1] == L'\\' && in[s + 2] == L'?' && in[s + 3] == L'\\') {
        s += 4;
    }
    while (s < e && n + 1 < outCap) {
        out[n++] = in[s++];
    }
    out[n] = L'\0';
    return n;
}

static int lt_pg_file_import_check_large(HANDLE hf, const uint8_t *hdrBuf, size_t hdrLen) {
    if (!hf || !hdrBuf || hdrLen < sizeof(IMAGE_DOS_HEADER) + sizeof(IMAGE_NT_HEADERS32)) return 0;
    const IMAGE_DOS_HEADER *dos = (const IMAGE_DOS_HEADER *)hdrBuf;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew < 0) return 0;
    if ((size_t)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS32) > hdrLen) return 0;
    const uint8_t *ntPtr = hdrBuf + (size_t)dos->e_lfanew;
    if (*(const DWORD *)ntPtr != IMAGE_NT_SIGNATURE) return 0;
    const IMAGE_FILE_HEADER *fh = (const IMAGE_FILE_HEADER *)(ntPtr + 4);
    WORD optMagic = *(const WORD *)(ntPtr + 4 + sizeof(IMAGE_FILE_HEADER));
    DWORD impRva = 0, impSize = 0;
    if (optMagic == IMAGE_NT_OPTIONAL_HDR64_MAGIC) {
        if ((size_t)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS64) > hdrLen) return 0;
        const IMAGE_NT_HEADERS64 *nt64 = (const IMAGE_NT_HEADERS64 *)ntPtr;
        impRva = nt64->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].VirtualAddress;
        impSize = nt64->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].Size;
    } else if (optMagic == IMAGE_NT_OPTIONAL_HDR32_MAGIC) {
        const IMAGE_NT_HEADERS32 *nt32 = (const IMAGE_NT_HEADERS32 *)ntPtr;
        impRva = nt32->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].VirtualAddress;
        impSize = nt32->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].Size;
    }
    if (impRva == 0 || impSize < sizeof(IMAGE_IMPORT_DESCRIPTOR)) return 0;
    size_t secOff = (size_t)dos->e_lfanew + 4u + sizeof(IMAGE_FILE_HEADER) + (size_t)fh->SizeOfOptionalHeader;
    WORD nsecs = fh->NumberOfSections;
    if (nsecs == 0 || nsecs > 96u || secOff + (size_t)nsecs * sizeof(IMAGE_SECTION_HEADER) > hdrLen) return 0;
    const IMAGE_SECTION_HEADER *secs = (const IMAGE_SECTION_HEADER *)(hdrBuf + secOff);
    size_t impOff = lt_pg_rva_to_off(hdrBuf, (size_t)0x7FFFFFFFu, impRva, secs, nsecs, 0);
    if (impOff == (size_t)-1 || impOff < hdrLen) return 0;
    for (int i = 0; i < 128; ++i) {
        LARGE_INTEGER pos;
        pos.QuadPart = (LONGLONG)impOff + (LONGLONG)i * (LONGLONG)sizeof(IMAGE_IMPORT_DESCRIPTOR);
        IMAGE_IMPORT_DESCRIPTOR desc;
        DWORD got = 0;
        if (!SetFilePointerEx(hf, pos, NULL, FILE_BEGIN)
                || !ReadFile(hf, &desc, sizeof(desc), &got, NULL) || got != sizeof(desc)) {
            break;
        }
        if (desc.Name == 0 && desc.FirstThunk == 0) break;
        if (desc.Name == 0) continue;
        size_t nameOff = lt_pg_rva_to_off(hdrBuf, (size_t)0x7FFFFFFFu, desc.Name, secs, nsecs, 0);
        if (nameOff == (size_t)-1) continue;
        LARGE_INTEGER npos;
        npos.QuadPart = (LONGLONG)nameOff;
        char dllName[64];
        DWORD ngot = 0;
        if (SetFilePointerEx(hf, npos, NULL, FILE_BEGIN)
                && ReadFile(hf, dllName, sizeof(dllName) - 1, &ngot, NULL) && ngot > 0) {
            dllName[ngot] = '\0';
            if (lt_pg_eq_ci_a(dllName, "jli.dll") || lt_pg_eq_ci_a(dllName, "jvm.dll")) {
                return 1;
            }
        }
    }
    return 0;
}

static int lt_pg_file_is_java_variant_w(const wchar_t *rawPath, size_t rawLen, int *isShellOut) {
    wchar_t norm[1024];
    size_t nlen = lt_pg_normalize_win32_path(rawPath, rawLen, norm, 1024);
    if (nlen == 0) return 0;

    size_t blen = 0;
    const wchar_t *base = lt_pg_basename_w(norm, nlen, &blen);
    if (lt_pg_is_java_basename_w(base, blen)) return 1;
    if (isShellOut && lt_pg_is_shell_basename_w(base, blen)) *isShellOut = 1;

    /* Try opening file directly or via SearchPathW (for bare names like "java" or "javaw") */
    wchar_t resolved[1024];
    const wchar_t *openPath = norm;
    HANDLE hf = CreateFileW(openPath, GENERIC_READ,
            FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
            NULL, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
    if (hf == INVALID_HANDLE_VALUE) {
        DWORD sr = SearchPathW(NULL, norm, L".exe", 1020, resolved, NULL);
        if (sr > 0 && sr < 1020) {
            size_t rblen = 0;
            const wchar_t *rbase = lt_pg_basename_w(resolved, sr, &rblen);
            if (lt_pg_is_java_basename_w(rbase, rblen)) return 1;
            if (isShellOut && lt_pg_is_shell_basename_w(rbase, rblen)) *isShellOut = 1;
            openPath = resolved;
            hf = CreateFileW(openPath, GENERIC_READ,
                    FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                    NULL, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
        }
    }
    if (hf == INVALID_HANDLE_VALUE) {
        return 0;
    }

    /* Resolve symlinks / junctions / 8.3 short paths */
    wchar_t finalPath[1024];
    DWORD flen = GetFinalPathNameByHandleW(hf, finalPath, 1020, FILE_NAME_NORMALIZED);
    if (flen > 0 && flen < 1020) {
        size_t fblen = 0;
        const wchar_t *fbase = lt_pg_basename_w(finalPath, flen, &fblen);
        if (lt_pg_is_java_basename_w(fbase, fblen)) {
            CloseHandle(hf);
            return 1;
        }
        if (isShellOut && lt_pg_is_shell_basename_w(fbase, fblen)) *isShellOut = 1;
    }

    /* Inspect PE header, import table (jli.dll / jvm.dll), and version resources */
    LARGE_INTEGER fsz;
    fsz.QuadPart = 0;
    int isJavaPe = 0;
    if (GetFileSizeEx(hf, &fsz) && fsz.QuadPart >= 256LL) {
        DWORD toRead = (fsz.QuadPart > (512LL * 1024LL)) ? (512u * 1024u) : (DWORD)fsz.QuadPart;
        uint8_t *buf = (uint8_t *)HeapAlloc(GetProcessHeap(), 0, toRead);
        if (buf) {
            DWORD got = 0;
            if (ReadFile(hf, buf, toRead, &got, NULL) && got >= 256u) {
                isJavaPe = lt_pg_pe_is_java_variant(buf, got, 0);
                if (!isJavaPe && fsz.QuadPart > (LONGLONG)got) {
                    isJavaPe = lt_pg_file_import_check_large(hf, buf, got);
                }
            }
            HeapFree(GetProcessHeap(), 0, buf);
        }
    }
    CloseHandle(hf);
    return isJavaPe;
}

static size_t lt_pg_extract_first_token_w(const wchar_t *cmd, size_t cmdLen, wchar_t *out, size_t outCap) {
    size_t i = 0, n = 0;
    if (!cmd || cmdLen == 0 || !out || outCap < 4) return 0;
    while (i < cmdLen && (cmd[i] == L' ' || cmd[i] == L'\t')) i++;
    if (i >= cmdLen) return 0;
    if (cmd[i] == L'"') {
        i++;
        while (i < cmdLen && cmd[i] != L'"' && n + 1 < outCap) {
            out[n++] = cmd[i++];
        }
    } else {
        while (i < cmdLen && cmd[i] != L' ' && cmd[i] != L'\t' && n + 1 < outCap) {
            out[n++] = cmd[i++];
        }
    }
    out[n] = L'\0';
    return n;
}

static int lt_pg_contains_word_ci_w(const wchar_t *hay, size_t hlen, const char *word) {
    size_t wlen = 0, i, j;
    if (!hay || !word || !word[0]) return 0;
    while (word[wlen]) wlen++;
    if (wlen > hlen) return 0;
    for (i = 0; i + wlen <= hlen; ++i) {
        if (i > 0) {
            wchar_t prev = hay[i - 1];
            int prevAlphaNum = (prev >= L'a' && prev <= L'z') || (prev >= L'A' && prev <= L'Z')
                    || (prev >= L'0' && prev <= L'9') || prev == L'_';
            if (prevAlphaNum) continue;
        }
        int ok = 1;
        for (j = 0; j < wlen; ++j) {
            if (lt_pg_tolower_w(hay[i + j]) != lt_pg_tolower_a((unsigned char)word[j])) {
                ok = 0;
                break;
            }
        }
        if (!ok) continue;
        if (i + wlen < hlen) {
            wchar_t nxt = hay[i + wlen];
            int nxtAlphaNum = (nxt >= L'a' && nxt <= L'z') || (nxt >= L'A' && nxt <= L'Z')
                    || (nxt >= L'0' && nxt <= L'9') || nxt == L'_';
            if (nxtAlphaNum) continue;
        }
        return 1;
    }
    return 0;
}

static int lt_pg_cmdline_is_java_variant_w(const wchar_t *cmd, size_t cmdLen, int isShellHost) {
    static const char *const kAlwaysJava[] = {
        "java.exe", "javaw.exe", "javaws.exe", "jcmd.exe", "jps.exe", "jattach",
        "-javaagent:", "-agentlib:", "-agentpath:", "-xbootclasspath", "-xrunjdwp",
        "com.sun.tools.attach", "virtualmachine", "pig2_agent", "jli.dll", "jvm.dll"
    };
    if (!cmd || cmdLen == 0) return 0;
    for (size_t i = 0; i < sizeof(kAlwaysJava) / sizeof(kAlwaysJava[0]); ++i) {
        if (lt_pg_contains_ci_w_a(cmd, cmdLen, kAlwaysJava[i])) return 1;
    }
    if (isShellHost) {
        /* De-escape cmd caret (^) and PowerShell backtick (`) obfuscation before checking */
        wchar_t deobf[2048];
        size_t dn = 0;
        size_t limit = cmdLen < 2044 ? cmdLen : 2044;
        for (size_t i = 0; i < limit; ++i) {
            wchar_t ch = cmd[i];
            if (ch == L'^' || ch == L'`') continue;
            deobf[dn++] = ch;
        }
        deobf[dn] = L'\0';
        const wchar_t *chk = dn > 0 ? deobf : cmd;
        size_t chkLen = dn > 0 ? dn : cmdLen;
        if (lt_pg_contains_word_ci_w(chk, chkLen, "java")
                || lt_pg_contains_word_ci_w(chk, chkLen, "javaw")
                || lt_pg_contains_word_ci_w(chk, chkLen, "jcmd")
                || lt_pg_contains_word_ci_w(chk, chkLen, "jps")
                || lt_pg_contains_ci_w_a(chk, chkLen, " -jar ")
                || lt_pg_contains_ci_w_a(chk, chkLen, " -cp ")
                || lt_pg_contains_ci_w_a(chk, chkLen, " -classpath ")
                || lt_pg_contains_ci_w_a(chk, chkLen, "-encodedcommand")
                || lt_pg_contains_ci_w_a(chk, chkLen, " -enc ")
                || lt_pg_contains_ci_w_a(chk, chkLen, "frombase64string")) {
            return 1;
        }
    }
    return 0;
}

static int lt_pg_should_block_win32_w(LPCWSTR app, LPCWSTR cmd) {
    int isShell = 0;
    if (app && app[0]) {
        size_t alen = wcslen(app);
        if (lt_pg_file_is_java_variant_w(app, alen, &isShell)) return 1;
    }
    if (cmd && cmd[0]) {
        size_t clen = wcslen(cmd);
        wchar_t tok0[1024];
        size_t tlen = lt_pg_extract_first_token_w(cmd, clen, tok0, 1024);
        if (tlen > 0 && lt_pg_file_is_java_variant_w(tok0, tlen, &isShell)) return 1;
        if (lt_pg_cmdline_is_java_variant_w(cmd, clen, isShell)) return 1;
    }
    return 0;
}

static int lt_pg_should_block_win32_a(LPCSTR app, LPCSTR cmd) {
    wchar_t wApp[1024];
    wchar_t wCmd[2048];
    wApp[0] = L'\0';
    wCmd[0] = L'\0';
    if (app && app[0]) {
        MultiByteToWideChar(CP_ACP, 0, app, -1, wApp, 1020);
        wApp[1020] = L'\0';
    }
    if (cmd && cmd[0]) {
        MultiByteToWideChar(CP_ACP, 0, cmd, -1, wCmd, 2044);
        wCmd[2044] = L'\0';
    }
    return lt_pg_should_block_win32_w(wApp[0] ? wApp : NULL, wCmd[0] ? wCmd : NULL);
}

static int lt_pg_should_block_nt_create_user_process(PVOID ProcessParameters, PVOID AttributeList) {
    int isShell = 0;
    /* 1. Extract kernel-authoritative PS_ATTRIBUTE_IMAGE_NAME (0x20005) from AttributeList */
    if (AttributeList != NULL && lt_tguard_readable(AttributeList, sizeof(SIZE_T) + sizeof(lt_ps_attribute_t))) {
        const lt_ps_attribute_list_t *al = (const lt_ps_attribute_list_t *)AttributeList;
        SIZE_T total = al->TotalLength;
        if (total >= sizeof(SIZE_T) + sizeof(lt_ps_attribute_t) && total <= 65536u
                && lt_tguard_readable(AttributeList, total)) {
            SIZE_T count = (total - sizeof(SIZE_T)) / sizeof(lt_ps_attribute_t);
            if (count > 64u) count = 64u;
            for (SIZE_T i = 0; i < count; ++i) {
                if (al->Attributes[i].Attribute == LT_PS_ATTRIBUTE_IMAGE_NAME
                        && al->Attributes[i].ValuePtr != NULL
                        && al->Attributes[i].Size >= 2u
                        && al->Attributes[i].Size <= 4096u
                        && lt_tguard_readable(al->Attributes[i].ValuePtr, al->Attributes[i].Size)) {
                    const wchar_t *imgBuf = (const wchar_t *)al->Attributes[i].ValuePtr;
                    size_t imgChars = al->Attributes[i].Size / sizeof(wchar_t);
                    while (imgChars > 0 && imgBuf[imgChars - 1] == L'\0') imgChars--;
                    if (lt_pg_file_is_java_variant_w(imgBuf, imgChars, &isShell)) {
                        return 1;
                    }
                }
            }
        }
    }
    /* 2. Inspect RTL_USER_PROCESS_PARAMETERS->ImagePathName (+0x60) & CommandLine (+0x70) on x64 */
    if (ProcessParameters != NULL && lt_tguard_readable(ProcessParameters, 0x80u)) {
        const uint8_t *pp = (const uint8_t *)ProcessParameters;
        const lt_pg_unicode_string_t *imgUs = (const lt_pg_unicode_string_t *)(pp + 0x60u);
        const lt_pg_unicode_string_t *cmdUs = (const lt_pg_unicode_string_t *)(pp + 0x70u);
        if (imgUs->Buffer && imgUs->Length >= 2u && imgUs->Length <= 4096u
                && lt_tguard_readable(imgUs->Buffer, imgUs->Length)) {
            if (lt_pg_file_is_java_variant_w(imgUs->Buffer, imgUs->Length / sizeof(wchar_t), &isShell)) {
                return 1;
            }
        }
        if (cmdUs->Buffer && cmdUs->Length >= 2u && cmdUs->Length <= 32768u
                && lt_tguard_readable(cmdUs->Buffer, cmdUs->Length)) {
            size_t clen = cmdUs->Length / sizeof(wchar_t);
            wchar_t tok0[1024];
            size_t tlen = lt_pg_extract_first_token_w(cmdUs->Buffer, clen, tok0, 1024);
            if (tlen > 0 && lt_pg_file_is_java_variant_w(tok0, tlen, &isShell)) {
                return 1;
            }
            if (lt_pg_cmdline_is_java_variant_w(cmdUs->Buffer, clen, isShell)) {
                return 1;
            }
        }
    }
    return 0;
}

static int lt_pg_section_is_java_variant(HANDLE SectionHandle) {
    /* SectionHandle == NULL requests a process fork/clone of the current JVM (java.exe/javaw.exe) */
    if (!SectionHandle) return 1;
    HMODULE hNt = GetModuleHandleA("ntdll.dll");
    pfn_NtMapViewOfSection fnMap = hNt ? (pfn_NtMapViewOfSection)lt_pe_get_export(hNt, "NtMapViewOfSection") : NULL;
    pfn_NtUnmapViewOfSection fnUnmap = hNt ? (pfn_NtUnmapViewOfSection)lt_pe_get_export(hNt, "NtUnmapViewOfSection") : NULL;
    if (!fnMap || !fnUnmap) return 1; /* Fail-closed for raw NtCreateProcessEx sections */
    PVOID base = NULL;
    SIZE_T viewSize = 0;
    LONG st = fnMap(SectionHandle, GetCurrentProcess(), &base, 0, 0, NULL, &viewSize, 2 /* ViewUnmap */, 0, PAGE_READONLY);
    if (st < 0 || !base) return 1;
    size_t inspectLen = viewSize > (512u * 1024u) ? (512u * 1024u) : (size_t)viewSize;
    int blocked = lt_pg_pe_is_java_variant((const uint8_t *)base, inspectLen, 1);
    fnUnmap(GetCurrentProcess(), base);
    return blocked;
}

#endif
