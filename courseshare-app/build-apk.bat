@echo off
chcp 65001 >nul
echo ========================================================
echo   课享 CourseShare · Android APK 快速构建脚本
echo ========================================================
set JAVA_HOME=C:\Users\26781\.jdks\openjdk-17.0.2
set ANDROID_HOME=C:\Users\26781\AppData\Local\Android\Sdk
cd /d "%~dp0"
call gradlew.bat assembleRelease
if %ERRORLEVEL% EQU 0 (
    copy /y "app\build\outputs\apk\release\app-release.apk" "CourseShare.apk" >nul
    echo.
    echo [OK] 构建成功！产物位置: %~dp0CourseShare.apk
) else (
    echo.
    echo [ERROR] 构建失败，请检查报错日志。
)
pause