@echo off
cd /d "%~dp0"
java -cp "dist\securebank-web.jar" securebank.Main --demo
if errorlevel 1 pause
