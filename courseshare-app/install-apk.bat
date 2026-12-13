@echo off
chcp 65001 >nul
echo ========================================================
echo   课享 CourseShare · 安装 APK 到连接的安卓手机或模拟器
echo ========================================================
set ADB=C:\Users\26781\AppData\Local\Android\Sdk\platform-tools\adb.exe
cd /d "%~dp0"
if not exist "CourseShare.apk" (
    echo [ERROR] 未找到 CourseShare.apk，正在执行构建...
    call build-apk.bat
)
echo 正在检查已连接设备...
"%ADB%" devices
echo.
echo 正在安装 CourseShare.apk 到设备...
"%ADB%" install -r "CourseShare.apk"
if %ERRORLEVEL% EQU 0 (
    echo.
    echo [OK] 安装成功！正在启动课享 App...
    "%ADB%" shell am start -n com.courseshare.app/.MainActivity
) else (
    echo.
    echo [提示] 如果安装失败，请确保手机已开启【开发者选项】和【USB安装应用】权限。
)
pause