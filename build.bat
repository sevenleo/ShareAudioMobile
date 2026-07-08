@echo off
setlocal EnableExtensions

set "ROOT_DIR=%~dp0"
cd /d "%ROOT_DIR%"
set "REQUIRED_GRADLE_VERSION=9.3.1"

set "SHOW_HELP=0"
if /I "%~1"=="help" set "SHOW_HELP=1" & goto :help
if /I "%~1"=="--help" set "SHOW_HELP=1" & goto :help
if /I "%~1"=="-h" set "SHOW_HELP=1" & goto :help

set "BUILD_TYPE=%~1"
if "%BUILD_TYPE%"=="" set "BUILD_TYPE=release"
set "APKS_DIR=%ROOT_DIR%apks"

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
echo [INFO] Building DEBUG APKs...
call "%GRADLE_CMD%" --no-daemon :app:assembleDebug
if errorlevel 1 (
  echo [ERROR] Debug build failed.
  exit /b 1
)
set "DEBUG_OUT_DIR=%ROOT_DIR%app\build\outputs\apk\debug"
if not exist "%DEBUG_OUT_DIR%" (
  echo [ERROR] Debug output directory not found: "%DEBUG_OUT_DIR%"
  exit /b 1
)

if exist "%APKS_DIR%" (
  del /f /q "%APKS_DIR%\ShareAudioMobile-debug*.apk" >nul 2>nul
  del /f /q "%APKS_DIR%\ShareAudioMobile-*-debug.apk" >nul 2>nul
) else (
  mkdir "%APKS_DIR%" >nul 2>nul
)

set "COPIED_ANY=0"
for %%f in ("%DEBUG_OUT_DIR%\*.apk") do (
  call :process_debug_apk "%%f"
)
if "%COPIED_ANY%"=="0" (
  echo [ERROR] No debug APK files found to copy under "%DEBUG_OUT_DIR%"
  exit /b 1
)
echo [OK] Debug APKs copied to: "%APKS_DIR%"
exit /b 0

:process_debug_apk
set "SRC_PATH=%~1"
set "FILE_NAME=%~nx1"
set "TARGET_NAME="

if "%FILE_NAME%"=="app-universal-debug.apk" set "TARGET_NAME=ShareAudioMobile-universal-debug.apk"
if "%FILE_NAME%"=="app-arm64-v8a-debug.apk" set "TARGET_NAME=ShareAudioMobile-arm64-v8a-debug.apk"
if "%FILE_NAME%"=="app-armeabi-v7a-debug.apk" set "TARGET_NAME=ShareAudioMobile-armeabi-v7a-debug.apk"
if "%FILE_NAME%"=="app-x86-debug.apk" set "TARGET_NAME=ShareAudioMobile-x86-debug.apk"
if "%FILE_NAME%"=="app-x86_64-debug.apk" set "TARGET_NAME=ShareAudioMobile-x86_64-debug.apk"
if "%FILE_NAME%"=="app-debug.apk" set "TARGET_NAME=ShareAudioMobile-debug.apk"

if "%TARGET_NAME%"=="" (
  set "TARGET_NAME=%FILE_NAME:app-=ShareAudioMobile-%"
)

copy /y "%SRC_PATH%" "%APKS_DIR%\%TARGET_NAME%" >nul
if not errorlevel 1 (
  echo [OK] Copied %FILE_NAME% to %TARGET_NAME%
  set "COPIED_ANY=1"
)
exit /b 0

:build_release
echo [INFO] Building RELEASE APKs (universal and split architectures)...
call "%GRADLE_CMD%" --no-daemon :app:assembleRelease
if errorlevel 1 (
  echo [ERROR] Release build failed.
  exit /b 1
)
set "RELEASE_OUT_DIR=%ROOT_DIR%app\build\outputs\apk\release"
if not exist "%RELEASE_OUT_DIR%" (
  echo [ERROR] Release output directory not found: "%RELEASE_OUT_DIR%"
  exit /b 1
)

if exist "%APKS_DIR%" (
  del /f /q "%APKS_DIR%\ShareAudioMobile.apk" >nul 2>nul
  del /f /q "%APKS_DIR%\ShareAudioMobile-*.apk" >nul 2>nul
) else (
  mkdir "%APKS_DIR%" >nul 2>nul
)

set "COPIED_ANY=0"
for %%f in ("%RELEASE_OUT_DIR%\*.apk") do (
  call :process_release_apk "%%f"
)
if "%COPIED_ANY%"=="0" (
  echo [ERROR] No release APK files found to copy under "%RELEASE_OUT_DIR%"
  exit /b 1
)
echo [OK] Optimized release APKs copied to: "%APKS_DIR%"
exit /b 0

:process_release_apk
set "SRC_PATH=%~1"
set "FILE_NAME=%~nx1"
set "TARGET_NAME="

if "%FILE_NAME%"=="app-universal-release.apk" set "TARGET_NAME=ShareAudioMobile-universal.apk"
if "%FILE_NAME%"=="app-arm64-v8a-release.apk" set "TARGET_NAME=ShareAudioMobile-arm64-v8a.apk"
if "%FILE_NAME%"=="app-armeabi-v7a-release.apk" set "TARGET_NAME=ShareAudioMobile-armeabi-v7a.apk"
if "%FILE_NAME%"=="app-x86-release.apk" set "TARGET_NAME=ShareAudioMobile-x86.apk"
if "%FILE_NAME%"=="app-x86_64-release.apk" set "TARGET_NAME=ShareAudioMobile-x86_64.apk"
if "%FILE_NAME%"=="app-release.apk" set "TARGET_NAME=ShareAudioMobile.apk"

if "%TARGET_NAME%"=="" (
  set "TARGET_NAME=%FILE_NAME:app-=ShareAudioMobile-%"
  set "TARGET_NAME=%TARGET_NAME:-release=%"
)

copy /y "%SRC_PATH%" "%APKS_DIR%\%TARGET_NAME%" >nul
if not errorlevel 1 (
  echo [OK] Copied %FILE_NAME% to %TARGET_NAME%
  set "COPIED_ANY=1"
)
exit /b 0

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
echo   - release (default): generates a universal, non-debuggable APK compatible
echo     with smartphones, tablets and Android TVs.
echo     Output: apks\ShareAudioMobile.apk
echo   - debug: generates a debuggable APK (may be blocked on some Android TVs).
echo     Output: apks\ShareAudioMobile-debug.apk
echo   - If KEYSTORE_PATH, STORE_PASSWORD and KEY_PASSWORD are set, release uses
echo     your production keystore. Otherwise it falls back to debug.keystore.
echo   - If gradlew.bat is missing, this script downloads Gradle %REQUIRED_GRADLE_VERSION% to .tools\gradle
if "%SHOW_HELP%"=="1" exit /b 0
exit /b 1
