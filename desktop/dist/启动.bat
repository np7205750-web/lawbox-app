@echo off
setlocal
cd /d "%~dp0"
where javaw >nul 2>nul
if errorlevel 1 goto nojava
start "" javaw -Xms64m -Xmx256m -jar "%~dp0lawbox-desktop.jar"
exit /b 0
:nojava
echo [LawBox] Java not found. Please install Java 8 or newer: https://adoptium.net/
echo After installing, double-click this file again.
pause
exit /b 1
