@echo off
setlocal
cd /d "%~dp0"
if exist "CoDaPack.exe" (
  start "" "%~dp0CoDaPack.exe" %*
  exit /b 0
)
echo Build the Windows installer with build-codapack.bat, then run the installed CoDaPack.exe.
exit /b 1
