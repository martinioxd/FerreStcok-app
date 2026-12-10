@echo off
setlocal

set "JAVA_HOME=C:\Users\marti\.jdks\jbr-17.0.14"
if not exist "%JAVA_HOME%\bin\java.exe" (
    echo No se encontro el JDK 17 en:
    echo %JAVA_HOME%
    echo.
    pause
    exit /b 1
)

set "PATH=%JAVA_HOME%\bin;%PATH%"
pushd "%~dp0"
call gradlew.bat :app:assembleDebug
if errorlevel 1 goto build_failed

echo.
echo APK listo:
echo %~dp0app\build\outputs\apk\debug\app-debug.apk
echo.
pause
popd
exit /b 0

:build_failed
echo.
echo La compilacion fallo. Revisa el mensaje anterior.
echo.
pause
popd
exit /b 1
