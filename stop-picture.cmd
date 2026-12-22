@echo off
setlocal
cd /d "%~dp0" || exit /b 1
title Picture - stop
python -X utf8 -u scripts\local.py stop %*
set "rc=%errorlevel%"
if not "%rc%"=="0" if "%~1"=="" pause
exit /b %rc%
