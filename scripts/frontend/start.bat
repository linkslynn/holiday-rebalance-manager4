@echo off
REM =============================================================
REM Tiaoxiu 4.0 - start frontend (dev server, port 8621)
REM Installs dependencies on first run.
REM =============================================================

setlocal
title Tiaoxiu 4.0 - Frontend

cd /d "%~dp0..\..\frontend"

if not exist node_modules (
  echo First run - installing dependencies...
  call npm install
  if errorlevel 1 (
    echo npm install FAILED
    pause
    exit /b 1
  )
)

echo Starting frontend on http://localhost:8621
call npm run dev

endlocal
pause
