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

$objs=@()
$vmSysObj=Join-Path $outDir 'lt_vm_sys.o'
& $gcc -std=c11 -O2 -fvisibility=hidden -fno-ident -fomit-frame-pointer -ffunction-sections -fdata-sections -I $PSScriptRoot -c (Join-Path $PSScriptRoot 'lt_vm_sys.c') -o $vmSysObj
if($LASTEXITCODE -ne 0){throw 'lt_vm_sys.c compilation failed'}
$objs+=$vmSysObj

foreach($c in @('buffer.c','hook.c','trampoline.c','hde/hde64.c')){
    $srcFile=Join-Path $mhSrc $c
    $objFile=Join-Path $outDir (([IO.Path]::GetFileNameWithoutExtension($c)) + '.o')
    & $gcc -std=c11 -O2 -fvisibility=hidden -fno-ident -fomit-frame-pointer -ffunction-sections -fdata-sections -I $mhInc -I $mhHde -c $srcFile -o $objFile
    if($LASTEXITCODE -ne 0){throw "MinHook C compilation failed: $c"}
    $objs+=$objFile
}

$dllOut=Join-Path $outDir 'transcen-vitals.dll'
& $gcc -std=c11 -O2 -s -shared `
    -fvisibility=hidden -fno-ident -fomit-frame-pointer -ffunction-sections -fdata-sections `
    '-Wl,--gc-sections' '-Wl,--exclude-all-symbols' '-Wl,--no-insert-timestamp' `
    ("-I"+$mhInc) ("-I"+$mhHde) `
    (Join-Path $PSScriptRoot 'native.c') @objs `
    -o $dllOut -lbcrypt -lcrypt32 -luser32 -lgdi32 -lm
if($LASTEXITCODE -ne 0){throw 'Native C compilation failed'}

& $strip --strip-all --remove-section=.comment --remove-section=.note* $dllOut
if($LASTEXITCODE -ne 0){throw 'Native strip failed'}

& (Join-Path $javaRoot 'bin/javac.exe') -XDdisableVirtualizedPrivateInvoke -encoding UTF-8 -d $outDir (Join-Path $PSScriptRoot 'PackNative.java')
if($LASTEXITCODE -ne 0){throw 'PackNative compilation failed'}
& (Join-Path $javaRoot 'bin/java.exe') -cp $outDir PackNative $project
if($LASTEXITCODE -ne 0){throw 'Native packaging failed'}
