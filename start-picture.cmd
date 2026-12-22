@echo off
setlocal
cd /d "%~dp0" || exit /b 1
title Picture - start
python -X utf8 -u scripts\local.py start %*
set "rc=%errorlevel%"
if not "%rc%"=="0" if "%~1"=="" pause
exit /b %rc%
