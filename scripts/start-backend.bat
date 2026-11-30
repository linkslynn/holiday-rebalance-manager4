@echo off
chcp 65001 >nul
title 调休管家 4.0 - 后端
cd /d "%~dp0..\backend"
echo [1/2] 编译打包（跳过测试）...
call mvn -q -DskipTests package
if errorlevel 1 (
  echo 编译失败，请检查 Maven / JDK 17
  pause
  exit /b 1
)
echo [2/2] 启动后端 http://localhost:8620
java -jar target\tiaoxiu-v4-backend.jar
pause
