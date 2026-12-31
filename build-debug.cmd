@echo off
setlocal
cd /d "%~dp0"
if exist "%USERPROFILE%\.jdks\silentcore-17\bin\java.exe" set "JAVA_HOME=%USERPROFILE%\.jdks\silentcore-17"
call gradlew.bat assembleDebug
