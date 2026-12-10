@echo off
title Care Clock
cd /d "%~dp0"
set "PY="
where py >nul 2>nul && set "PY=py"
if not defined PY where python >nul 2>nul && set "PY=python"

if not defined PY (
  echo Python was not found - opening the app file directly.
  start "" "%~dp0index.html"
  exit /b
)

echo Starting Care Clock at http://127.0.0.1:4173
start "Care Clock server" /min cmd /c "%PY% -m http.server 4173 --bind 127.0.0.1"
timeout /t 2 >nul
start "" "http://127.0.0.1:4173"
echo.
echo Care Clock is open in your browser. Keep this window or the minimized
echo "Care Clock server" window open while you use the app.
echo Close that server window when you are done.
timeout /t 6 >nul
