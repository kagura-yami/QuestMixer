@echo off
setlocal
powershell.exe -NoLogo -NoProfile -File "%~dp0Control.ps1" -Mode Start
if errorlevel 1 (
    pause
    exit /b 1
)
timeout /t 5 >nul
