@echo off
setlocal
chcp 65001 >nul
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0publish_release.ps1" %*
set "RC=%ERRORLEVEL%"
endlocal & exit /b %RC%
