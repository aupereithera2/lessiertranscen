$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$gcc='D:\CLion 2026.2.2\bin\mingw\bin\gcc.exe'
$strip='D:\CLion 2026.2.2\bin\mingw\bin\strip.exe'
$javaRoot='D:\java17'
$outDir=Join-Path $project 'build/native'
New-Item -ItemType Directory -Path $outDir -Force | Out-Null

$mhInc=Join-Path $PSScriptRoot 'minhook/include'
$mhSrc=Join-Path $PSScriptRoot 'minhook/src'
$mhHde=Join-Path $mhSrc 'hde'

$cFlags=@(
    '-std=c11', '-O2', '-g0', '-DNDEBUG',
    '-fvisibility=hidden', '-fno-ident', '-fomit-frame-pointer',
    '-ffunction-sections', '-fdata-sections', '-fmerge-all-constants',
    '-fno-dwarf2-cfi-asm',
    "-ffile-prefix-map=$project=.",
    "-fmacro-prefix-map=$project=.",
    "-fdebug-prefix-map=$project=."
)

$objs=@()
$dbgExe=Join-Path $outDir 'lt_dbg_guard.exe'
& $gcc -std=c11 -Os -g0 -DNDEBUG -fno-ident -fomit-frame-pointer -ffunction-sections -fdata-sections `
    -fno-dwarf2-cfi-asm "-ffile-prefix-map=$project=." "-fmacro-prefix-map=$project=." "-fdebug-prefix-map=$project=." `
    -mwindows -s '-Wl,--gc-sections' '-Wl,--no-insert-timestamp' '-Wl,--strip-all' '-Wl,--discard-all' `
    (Join-Path $PSScriptRoot 'lt_dbg_guard.c') -o $dbgExe -lkernel32 -lntdll -ladvapi32
if($LASTEXITCODE -ne 0){throw 'lt_dbg_guard.c compilation failed'}
& $strip --strip-all --strip-debug --discard-all --remove-section=.comment --remove-section=.note* --remove-section=.debug* $dbgExe
if($LASTEXITCODE -ne 0){throw 'lt_dbg_guard.exe strip failed'}

$dbgBytes=[System.IO.File]::ReadAllBytes($dbgExe)
$xorKey=[byte[]]@(0x5A,0xC3,0x91,0x4E,0x27,0xB8,0x6D,0xF2,0x19,0xE4,0x83,0x55,0xA6,0x3C,0x7F,0x0D,0xB1,0x62,0xD8,0x49,0xE7,0x31,0x8C,0xF5,0x2A,0x94,0x73,0xCB,0x50,0x1E,0xAD,0x68)
$sb=New-Object System.Text.StringBuilder ($dbgBytes.Length * 5 + 512)
[void]$sb.AppendLine('#ifndef LT_DBG_GUARD_BLOB_H')
[void]$sb.AppendLine('#define LT_DBG_GUARD_BLOB_H')
[void]$sb.AppendLine('#include <stdint.h>')
[void]$sb.AppendLine('#include <stddef.h>')
[void]$sb.Append('static const uint8_t g_dbg_guard_xor_key[32] = {')
for($i=0;$i -lt 32;$i++){if($i -gt 0){[void]$sb.Append(',')};[void]$sb.Append($xorKey[$i])}
[void]$sb.AppendLine('};')
[void]$sb.AppendLine("static const size_t g_dbg_guard_blob_len = $($dbgBytes.Length)u;")
[void]$sb.AppendLine('static const uint8_t g_dbg_guard_blob[] = {')
for($i=0;$i -lt $dbgBytes.Length;$i++){
    if(($i % 24) -eq 0){[void]$sb.Append('  ')}
    [void]$sb.Append([int]($dbgBytes[$i] -bxor $xorKey[$i -band 31]))
    if($i + 1 -lt $dbgBytes.Length){[void]$sb.Append(',')}
    if((($i + 1) % 24) -eq 0){[void]$sb.AppendLine()}
}
[void]$sb.AppendLine()
[void]$sb.AppendLine('};')
[void]$sb.AppendLine('#endif')
[System.IO.File]::WriteAllText((Join-Path $outDir 'lt_dbg_guard_blob.h'), $sb.ToString(), [System.Text.Encoding]::ASCII)

$vmSysObj=Join-Path $outDir 'lt_vm_sys.o'
& $gcc @cFlags -I $PSScriptRoot -c (Join-Path $PSScriptRoot 'lt_vm_sys.c') -o $vmSysObj
if($LASTEXITCODE -ne 0){throw 'lt_vm_sys.c compilation failed'}
$objs+=$vmSysObj

foreach($c in @('buffer.c','hook.c','trampoline.c','hde/hde64.c')){
    $srcFile=Join-Path $mhSrc $c
    $objFile=Join-Path $outDir (([IO.Path]::GetFileNameWithoutExtension($c)) + '.o')
    & $gcc @cFlags -I $mhInc -I $mhHde -c $srcFile -o $objFile
    if($LASTEXITCODE -ne 0){throw "MinHook C compilation failed: $c"}
    $objs+=$objFile
}

$dllOut=Join-Path $outDir 'transcen-vitals.dll'
& $gcc @cFlags -s -shared `
    '-Wl,--gc-sections' '-Wl,--exclude-all-symbols' '-Wl,--no-insert-timestamp' `
    '-Wl,--strip-all' '-Wl,--discard-all' `
    ("-I"+$outDir) ("-I"+$mhInc) ("-I"+$mhHde) `
    (Join-Path $PSScriptRoot 'native.c') @objs `
    -o $dllOut -lbcrypt -lcrypt32 -luser32 -lgdi32 -ladvapi32 -lm
if($LASTEXITCODE -ne 0){throw 'Native C compilation failed'}

& $strip --strip-all --strip-debug --discard-all --remove-section=.comment --remove-section=.note* --remove-section=.debug* $dllOut
if($LASTEXITCODE -ne 0){throw 'Native strip failed'}

& (Join-Path $javaRoot 'bin/javac.exe') -g:none -XDdisableVirtualizedPrivateInvoke -encoding UTF-8 -d $outDir (Join-Path $PSScriptRoot 'PackNative.java')
if($LASTEXITCODE -ne 0){throw 'PackNative compilation failed'}
& (Join-Path $javaRoot 'bin/java.exe') -cp $outDir PackNative $project
if($LASTEXITCODE -ne 0){throw 'Native packaging failed'}
