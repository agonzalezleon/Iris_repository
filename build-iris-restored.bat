@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"

if exist out rmdir /s /q out
mkdir out

if exist sources.txt del sources.txt

for /r "src\main\java" %%f in (*.java) do (
    set "JAVA_FILE=%%f"
    set "JAVA_FILE=!JAVA_FILE:\=/!"
    echo "!JAVA_FILE!">>sources.txt
)

javac --release 21 -encoding UTF-8 -d out @sources.txt
if errorlevel 1 goto fail

del sources.txt

echo Main-Class: com.iris.IrisApp>manifest.mf

jar cfm IRIS-Transaction-Message-Analyzer-E2-restored.jar manifest.mf -C out .

echo.
echo =========================
echo     Compilacion OK
echo =========================
echo.
pause
exit /b 0

:fail
echo.
echo =========================
echo   ERROR DE COMPILACION
echo =========================
echo.
pause
exit /b 1