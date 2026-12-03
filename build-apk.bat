@echo off
setlocal enabledelayedexpansion

echo ============================================
echo   UseNet Android APK Builder
echo ============================================

set "ROOT_DIR=%~dp0"
set "APP_DIR=%ROOT_DIR%android-app"
set "OUT_DIR=%ROOT_DIR%output"

:: 1. Force JDK 21/17 if available (overrides system Java 8 JAVA_HOME)
set "FOUND_JDK="
for /d %%D in ("%USERPROFILE%\.jdks\jbr-21*" "%USERPROFILE%\.jdks\corretto-21*" "%USERPROFILE%\.jdks\temurin-21*" "%USERPROFILE%\.jdks\jbr-17*") do (
    if exist "%%D\bin\java.exe" set "FOUND_JDK=%%D"
)
if not "%FOUND_JDK%"=="" (
    set "JAVA_HOME=%FOUND_JDK%"
) else if "%JAVA_HOME%"=="" (
    if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" (
        set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
    ) else if exist "%LOCALAPPDATA%\Programs\Android Studio\jbr\bin\java.exe" (
        set "JAVA_HOME=%LOCALAPPDATA%\Programs\Android Studio\jbr"
    )
)

if not "%JAVA_HOME%"=="" (
    set "PATH=%JAVA_HOME%\bin;%PATH%"
    echo [INFO] JAVA_HOME: %JAVA_HOME%
) else (
    where java >nul 2>&1
    if errorlevel 1 (
        echo [ERROR] Java / JDK 17+ not found!
        echo Please install Android Studio or JDK 17/21 and set JAVA_HOME.
        pause
        exit /b 1
    )
)

:: 2. Auto-detect ANDROID_HOME
if "%ANDROID_HOME%"=="" (
    if exist "%LOCALAPPDATA%\Android\Sdk" (
        set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
    )
)
if not "%ANDROID_HOME%"=="" (
    echo [INFO] ANDROID_HOME: %ANDROID_HOME%
) else (
    echo [WARN] ANDROID_HOME not set. Gradle will use local.properties if present.
)

:: 3. Choose build type: default release, or pass "debug" as argument
set "BUILD_TYPE=release"
if /I "%~1"=="debug" set "BUILD_TYPE=debug"

cd /d "%APP_DIR%"

if exist "gradlew.bat" (
    set "GRADLE_CMD=gradlew.bat"
) else (
    where gradle >nul 2>&1
    if errorlevel 1 (
        echo [ERROR] Neither gradlew.bat nor gradle found.
        echo Open "%APP_DIR%" once in Android Studio to generate gradlew.bat, or install Gradle.
        pause
        exit /b 1
    )
    set "GRADLE_CMD=gradle"
)

if /I "%BUILD_TYPE%"=="debug" (
    echo [INFO] Building Debug APK...
    call "%GRADLE_CMD%" assembleDebug
    set "BUILD_ERR=!ERRORLEVEL!"
    set "APK_SRC=%APP_DIR%\app\build\outputs\apk\debug\app-debug.apk"
    set "APK_DST=%OUT_DIR%\UseNet-debug.apk"
) else (
    echo [INFO] Building Release APK - R8 minified...
    call "%GRADLE_CMD%" assembleRelease
    set "BUILD_ERR=!ERRORLEVEL!"
    set "APK_SRC=%APP_DIR%\app\build\outputs\apk\release\app-release.apk"
    set "APK_DST=%OUT_DIR%\UseNet-release.apk"
)

if not "!BUILD_ERR!"=="0" (
    echo.
    echo [ERROR] Build failed with exit code !BUILD_ERR!
    pause
    exit /b !BUILD_ERR!
)

if not exist "%OUT_DIR%" mkdir "%OUT_DIR%"
copy /Y "%APK_SRC%" "%APK_DST%" >nul

echo.
echo ============================================
echo   BUILD SUCCESS!
echo   APK: %APK_DST%
echo ============================================
pause
