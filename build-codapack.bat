@echo off
setlocal
cd /d "%~dp0"
pwsh -NoProfile -File tools\windowsuild-installer.ps1 %*
exit /b %errorlevel%
