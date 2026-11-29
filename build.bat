@echo off
rem GlassTavern: debug APK build on Windows.
rem   build.bat         - build the APK only (fast)
rem   build.bat test    - run unit tests first, then build the APK
rem Needs JDK 17 and the Android SDK. SDK path: local.properties, else ANDROID_HOME, ANDROID_SDK_ROOT or %LOCALAPPDATA%\Android\Sdk.
rem NOTE: no variables are set inside ( ) blocks on purpose: cmd expands %VAR% when it parses the whole block.
setlocal
cd /d "%~dp0"

if exist local.properties goto have_props
set "SDK=%ANDROID_HOME%"
if not defined SDK set "SDK=%ANDROID_SDK_ROOT%"
if not defined SDK set "SDK=%LOCALAPPDATA%\Android\Sdk"
if not exist "%SDK%\platforms" goto no_sdk
set "SDK=%SDK:\=/%"
>local.properties echo sdk.dir=%SDK%
echo Created local.properties: sdk.dir=%SDK%
:have_props

if /i not "%~1"=="test" goto build
echo === Unit tests ===
call gradlew.bat :app:testDebugUnitTest --console=plain
if errorlevel 1 echo [WARN] Tests failed, building the APK anyway.

:build
echo === Building debug APK ===
call gradlew.bat :app:assembleDebug --console=plain
if errorlevel 1 goto fail
if not exist dist mkdir dist
copy /y app\build\outputs\apk\debug\*.apk dist\ >nul
echo.
echo === DONE: APK is in %~dp0dist\ ===
pause
exit /b 0

:no_sdk
echo [ERROR] Android SDK not found (looked at: %SDK%).
echo Install Android Studio, or set ANDROID_HOME, or create local.properties with a line like:
echo   sdk.dir=C:/Users/YourName/AppData/Local/Android/Sdk
pause
exit /b 1

:fail
echo [ERROR] Build failed. See the Gradle output above.
pause
exit /b 1
