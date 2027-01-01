Unicode True
Name "小白"
OutFile "xiaobai-windows-setup.exe"
InstallDir "$PROGRAMFILES\Xiaobai"
InstallDirRegKey HKLM "Software\Xiaobai" "InstallDir"
RequestExecutionLevel admin
SetCompressor /SOLID lzma
Icon "xiaobai.ico"
UninstallIcon "xiaobai.ico"

Page directory
Page instfiles
UninstPage instfiles

Section "小白" SecMain
  SetOutPath "$INSTDIR"
  File "xiaobai.exe"
  WriteUninstaller "$INSTDIR\uninstall.exe"
  CreateShortcut "$DESKTOP\小白.lnk" "$INSTDIR\xiaobai.exe"
  CreateDirectory "$SMPROGRAMS\小白"
  CreateShortcut "$SMPROGRAMS\小白\小白.lnk" "$INSTDIR\xiaobai.exe"
  CreateShortcut "$SMPROGRAMS\小白\卸载小白.lnk" "$INSTDIR\uninstall.exe"
  WriteRegStr HKLM "Software\Xiaobai" "InstallDir" "$INSTDIR"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Xiaobai" "DisplayName" "小白"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Xiaobai" "UninstallString" "$INSTDIR\uninstall.exe"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Xiaobai" "DisplayVersion" "0.7.55"
SectionEnd

Section "Uninstall"
  Delete "$INSTDIR\xiaobai.exe"
  Delete "$INSTDIR\uninstall.exe"
  RMDir "$INSTDIR"
  Delete "$DESKTOP\小白.lnk"
  Delete "$SMPROGRAMS\小白\小白.lnk"
  Delete "$SMPROGRAMS\小白\卸载小白.lnk"
  RMDir "$SMPROGRAMS\小白"
  DeleteRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Xiaobai"
  DeleteRegKey HKLM "Software\Xiaobai"
SectionEnd
