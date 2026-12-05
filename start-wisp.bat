@echo off
setlocal
cd /d "%~dp0"
node scripts\start-wisp.js
exit /b %errorlevel%
