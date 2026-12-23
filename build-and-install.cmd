@echo off
rem Builds the app, then installs it on the phone connected by USB.
rem Everything Gradle prints is also saved in build.log.
setlocal
cd /d "%~dp0"
set "JAVA_HOME=%USERPROFILE%\Android\jdk-17"
set "ADB=%USERPROFILE%\Android\Sdk\platform-tools\adb.exe"
set "APK=app\build\outputs\apk\release\app-release.apk"

if not exist "%JAVA_HOME%\bin\java.exe" (
    echo Java was not found in %JAVA_HOME%
    goto end
)

rem Leftovers of an earlier build can hold gigabytes of memory.
call gradlew.bat --stop >nul 2>&1

echo Building. This can take 10 minutes or more.
powershell -NoProfile -Command "cmd /c '.\gradlew.bat --console=plain --no-parallel --max-workers=2 assembleRelease 2>&1' | Tee-Object -FilePath build.log; exit $LASTEXITCODE"
if errorlevel 1 (
    echo.
    echo BUILD FAILED. Nothing was installed. The reason is in build.log.
    goto end
)

echo.
echo Build finished. Looking for your phone...
"%ADB%" get-state >nul 2>&1
if errorlevel 1 (
    echo No phone is ready. Connect one phone by USB, turn on USB debugging, accept the
    echo question on its screen, and run this file again. The second build is quick.
    goto end
)
"%ADB%" install --user 0 -r "%APK%"
if errorlevel 1 (
    echo INSTALL FAILED. The reason is in the lines above.
) else (
    echo INSTALLED. Open PixMedia on your phone.
)

:end
call gradlew.bat --stop >nul 2>&1
echo.
pause
