@echo off
rem Double-click: start emulator + install and open the Pomodoro app.
rem Args: -Headless (no window), -NoInstall (start emulator only)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0test_on_emulator.ps1" %*
pause
