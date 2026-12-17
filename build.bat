@echo off
setlocal EnableExtensions EnableDelayedExpansion

set "ROOT_DIR=%~dp0"
cd /d "%ROOT_DIR%"
set "REQUIRED_GRADLE_VERSION=9.3.1"

set "SHOW_HELP=0"
if /I "%~1"=="help" set "SHOW_HELP=1" & goto :help
if /I "%~1"=="--help" set "SHOW_HELP=1" & goto :help
if /I "%~1"=="-h" set "SHOW_HELP=1" & goto :help

set "BUILD_TYPE=%~1"
if "%BUILD_TYPE%"=="" set "BUILD_TYPE=release"

set "LOCAL_GRADLE_HOME=%ROOT_DIR%.tools\gradle\gradle-%REQUIRED_GRADLE_VERSION%"
set "LOCAL_GRADLE_CMD=%LOCAL_GRADLE_HOME%\bin\gradle.bat"
set "GRADLE_CMD="

if defined JAVA_HOME (
  if not exist "%JAVA_HOME%\bin\java.exe" (
    echo [ERROR] JAVA_HOME is set but invalid: "%JAVA_HOME%"
    exit /b 1
  )
) else (
  where java >nul 2>nul
  if errorlevel 1 (
    echo [ERROR] Java was not found. Set JAVA_HOME to JDK 17+ or add java to PATH.
    exit /b 1
  )
)

if exist "%ROOT_DIR%gradlew.bat" (
  set "GRADLE_CMD=%ROOT_DIR%gradlew.bat"
) else (
  if not exist "%LOCAL_GRADLE_CMD%" (
    call :download_local_gradle
    if errorlevel 1 exit /b 1
  )
  set "GRADLE_CMD=%LOCAL_GRADLE_CMD%"
)

if /I "%BUILD_TYPE%"=="debug" goto :build_debug
if /I "%BUILD_TYPE%"=="release" goto :build_release

echo [ERROR] Invalid build type: "%BUILD_TYPE%"
echo.
goto :help

:download_local_gradle
set "TOOLS_DIR=%ROOT_DIR%.tools\gradle"
set "ZIP_PATH=%TOOLS_DIR%\gradle-%REQUIRED_GRADLE_VERSION%-bin.zip"
set "GRADLE_URL=https://services.gradle.org/distributions/gradle-%REQUIRED_GRADLE_VERSION%-bin.zip"

echo [INFO] gradlew.bat not found. Downloading Gradle %REQUIRED_GRADLE_VERSION% to "%TOOLS_DIR%"...
if not exist "%TOOLS_DIR%" mkdir "%TOOLS_DIR%" >nul 2>nul

powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest -Uri '%GRADLE_URL%' -OutFile '%ZIP_PATH%'"
if errorlevel 1 (
  echo [ERROR] Failed to download Gradle from: %GRADLE_URL%
  exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -Path '%ZIP_PATH%' -DestinationPath '%TOOLS_DIR%' -Force"
if errorlevel 1 (
  echo [ERROR] Failed to extract Gradle ZIP: "%ZIP_PATH%"
  exit /b 1
)

if exist "%ZIP_PATH%" del /q "%ZIP_PATH%" >nul 2>nul

if not exist "%LOCAL_GRADLE_CMD%" (
  echo [ERROR] Gradle executable not found after extraction: "%LOCAL_GRADLE_CMD%"
  exit /b 1
)

echo [OK] Local Gradle ready: "%LOCAL_GRADLE_CMD%"
exit /b 0

:build_debug
call "%GRADLE_CMD%" --no-daemon :app:publishDebugApks
exit /b %errorlevel%

:build_release
call "%GRADLE_CMD%" --no-daemon :app:publishReleaseApks
exit /b %errorlevel%

:help
echo Usage:
echo   build.bat [release^|debug]
echo.
echo Examples:
echo   build.bat            (defaults to release)
echo   build.bat release    (recommended: universal APK for all devices)
echo   build.bat debug      (debug variant, may not install on Android TV)
echo.
echo Notes:
echo   - release (default): generates a universal and ABI-split non-debuggable APK set.
echo     Output: CUSTOM_RELEASE_FOLDER in .env, or apks by default.
echo   - debug: generates a debuggable APK set (may be blocked on some Android TVs).
echo     Output: CUSTOM_RELEASE_FOLDER in .env, or apks by default.
echo   - Gradle retains intermediate outputs under app\build.
echo   - If KEYSTORE_PATH, STORE_PASSWORD and KEY_PASSWORD are set, release uses
echo     your production keystore. Otherwise it falls back to debug.keystore.
echo   - If gradlew.bat is missing, this script downloads Gradle %REQUIRED_GRADLE_VERSION% to .tools\gradle
if "%SHOW_HELP%"=="1" exit /b 0
exit /b 1
