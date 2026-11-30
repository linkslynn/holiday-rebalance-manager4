@echo off
chcp 65001 >nul
title 调休管家 4.0 - 前端
cd /d "%~dp0..\frontend"
if not exist node_modules (
  echo 首次运行，安装依赖...
  call npm install
)
echo 启动前端 http://localhost:8621
call npm run dev
pause
