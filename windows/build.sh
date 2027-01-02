#!/bin/bash
# 小白 Windows 版构建（Win7/Win11，32 位原生 Win32，不做 XP）
set -e
cd "$(dirname "$0")"
LIBS="-lwinhttp -lcomdlg32 -lcomctl32 -lshell32 -lole32 -lgdiplus -lgdi32 -luser32 -lkernel32 -ladvapi32 -lws2_32 -lbcrypt"
if command -v zig >/dev/null 2>&1; then
  # 方式一：zig 交叉编译
  zig rc app.rc app.res
  zig c++ -target x86-windows-gnu -O2 -municode -o xiaobai.exe main.cpp app.res \
    $LIBS -Wl,--subsystem,windows -Wl,--major-subsystem-version,6 -Wl,--minor-subsystem-version,1
else
  # 方式二：mingw-w64 i686（静态链接运行时，只依赖系统 DLL）
  i686-w64-mingw32-windres app.rc -O coff -o app.res
  i686-w64-mingw32-g++ -O2 -municode -static -static-libgcc -static-libstdc++ \
    -o xiaobai.exe main.cpp app.res $LIBS \
    -Wl,--subsystem,windows -Wl,--major-subsystem-version,6 -Wl,--minor-subsystem-version,1
fi
# 安装包（NSIS）
makensis installer.nsi
echo "built xiaobai.exe + xiaobai-windows-setup.exe"
