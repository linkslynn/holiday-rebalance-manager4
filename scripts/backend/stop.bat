@echo off
REM =============================================================
REM Tiaoxiu 4.0 - stop backend (port 8620)
REM Finds the process listening on 8620 and terminates it.
REM =============================================================

setlocal enabledelayedexpansion
title Tiaoxiu 4.0 - Stop Backend

set "PORT=8620"
set "FOUND=0"
set "DONE="

for /f "tokens=5" %%P in ('netstat -ano ^| findstr /R /C:":%PORT% .*LISTENING"') do (
  if not "%%P"=="0" if not "!DONE!"=="%%P" (
    set "FOUND=1"
    echo Stopping PID %%P on port %PORT% ...
    set "DONE=%%P"
    taskkill /PID %%P /F >nul 2>nul
  )
)

if "%FOUND%"=="0" (
  echo No process is listening on port %PORT%. Nothing to stop.
) else (
  echo Backend stopped.
)

ping -n 3 127.0.0.1 >nul
endlocal
