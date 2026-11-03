$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$compiler='D:\CLion 2026.2.2\bin\mingw\bin\g++.exe'
$javaRoot='D:\java17'
New-Item -ItemType Directory -Path (Join-Path $project 'build/native') -Force | Out-Null
& $compiler -std=c++17 -O2 -s -shared -static-libgcc -static-libstdc++ ("-I"+$javaRoot+"/include") ("-I"+$javaRoot+"/include/win32") (Join-Path $PSScriptRoot 'transcen_vitals.cpp') -o (Join-Path $project 'build/native/transcen-vitals.dll') -lbcrypt -lcrypt32
if($LASTEXITCODE -ne 0){throw 'Native compilation failed'}
& node (Join-Path $PSScriptRoot 'pack-native.cjs')
if($LASTEXITCODE -ne 0){throw 'Native packaging failed'}

