@echo off
REM =============================================================
REM Tiaoxiu 4.0 - stop frontend (dev server, port 8621)
REM Kills the Vite process listening on 8621, plus its node parent.
REM =============================================================

setlocal enabledelayedexpansion
title Tiaoxiu 4.0 - Stop Frontend

set "PORT=8621"
set "FOUND=0"
set "DONE="

for /f "tokens=5" %%P in ('netstat -ano ^| findstr /R /C:":%PORT% .*LISTENING"') do (
  if not "%%P"=="0" if not "!DONE!"=="%%P" (
    set "FOUND=1"
    echo Stopping PID %%P on port %PORT% ...
    set "DONE=%%P"
    taskkill /PID %%P /T /F >nul 2>nul
  )
)

if "%FOUND%"=="0" (
  echo No process is listening on port %PORT%. Nothing to stop.
) else (
  echo Frontend stopped.
)

ping -n 3 127.0.0.1 >nul
endlocal
