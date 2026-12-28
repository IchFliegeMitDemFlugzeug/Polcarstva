@echo off
setlocal
cd /d "%~dp0"
if not exist "paper.jar" goto :missing
where java >nul 2>nul
if errorlevel 1 goto :missing
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0setup.ps1"
if errorlevel 1 goto :error
if not defined POLCARSTVA_RAM set "POLCARSTVA_RAM=6G"
java -Xms2G -Xmx%POLCARSTVA_RAM% -XX:+UseG1GC -jar paper.jar --world polcarstva-v3 --nogui
if errorlevel 1 goto :error
exit /b 0
:missing
echo Please check Java 25 and paper.jar.
:error
echo Startup failed. Your previous save has not been replaced.
pause
exit /b 1
