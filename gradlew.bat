@echo off
setlocal
set "DIR=%~dp0"
set "VER=8.9"
set "BASE=%USERPROFILE%\.gradle\gt-dist"
set "GRADLE=%BASE%\gradle-%VER%\bin\gradle.bat"
if exist "%GRADLE%" goto run
if not exist "%BASE%" mkdir "%BASE%"
echo Downloading Gradle %VER% ...
powershell -NoProfile -ExecutionPolicy Bypass -Command "[Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12; Invoke-WebRequest https://services.gradle.org/distributions/gradle-%VER%-bin.zip -OutFile \"%BASE%\gradle.zip\"; Expand-Archive -Force \"%BASE%\gradle.zip\" \"%BASE%\""
if errorlevel 1 exit /b 1
:run
call "%GRADLE%" -p "%DIR%." %*
exit /b %ERRORLEVEL%
