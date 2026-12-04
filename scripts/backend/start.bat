@echo off
REM =============================================================
REM Tiaoxiu 4.0 - start backend (port 8620)
REM Build with Maven (skip tests), then run the fat jar.
REM =============================================================

setlocal
title Tiaoxiu 4.0 - Backend

cd /d "%~dp0..\..\backend"

echo [1/2] Building (skip tests)...
call mvn -q -DskipTests package
if errorlevel 1 (
  echo Build FAILED - check JDK 17 / Maven
  pause
  exit /b 1
)

echo [2/2] Starting backend on http://localhost:8620
java -jar target\tiaoxiu-v4-backend.jar --server.port=8620

endlocal
pause
