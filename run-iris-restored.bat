@echo off
cd /d "%~dp0"
java -jar IRIS-Transaction-Message-Analyzer-E2-restored.jar
if errorlevel 1 pause
