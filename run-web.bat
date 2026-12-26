@echo off
cd /d "%~dp0"
echo SecureBank Web - open http://127.0.0.1:8080 after startup.
echo Keep this window open while using the application.
java -jar "dist\securebank-web.jar" --demo
if errorlevel 1 pause
