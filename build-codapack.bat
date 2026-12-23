@echo off
setlocal
cd /d "%~dp0"
pwsh -NoProfile -File tools/windows/build-installer.ps1 %*
exit /b %errorlevel%
