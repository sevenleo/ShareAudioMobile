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
  del /f /q "%APKS_DIR%\ShareAudioMobile*.apk" >nul 2>nul
) else (
  mkdir "%APKS_DIR%" >nul 2>nul
)
if exist "%APKS_DIR%\ShareAudioMobile*.apk" (
  echo [ERROR] Could not clear previous APKs under "%APKS_DIR%"
  exit /b 1
)

set "MOVED_ANY=0"
set "MOVE_FAILED=0"
for %%f in ("%DEBUG_OUT_DIR%\*.apk") do (
  if exist "%%~f" (
    set "SRC_PATH=%%~f"
    set "FILE_NAME=%%~nxf"
    set "TARGET_NAME=!FILE_NAME:app-=ShareAudioMobile-!"
    move /y "!SRC_PATH!" "%APKS_DIR%\!TARGET_NAME!" >nul
    if errorlevel 1 (
      echo [ERROR] Could not move !FILE_NAME! to !TARGET_NAME!
      set "MOVE_FAILED=1"
    ) else (
      echo [OK] Moved !FILE_NAME! to !TARGET_NAME!
      set "MOVED_ANY=1"
    )
  )
)
if "%MOVED_ANY%"=="0" (
  echo [ERROR] No debug APK files found under "%DEBUG_OUT_DIR%"
  exit /b 1
)
if "%MOVE_FAILED%"=="1" (
  echo [ERROR] One or more debug APKs could not be moved to "%APKS_DIR%"
  exit /b 1
)
if exist "%DEBUG_OUT_DIR%\*.apk" (
  echo [ERROR] Debug APKs remain in "%DEBUG_OUT_DIR%"
  exit /b 1
)
if exist "%DEBUG_OUT_DIR%\output-metadata.json" del /f /q "%DEBUG_OUT_DIR%\output-metadata.json" >nul 2>nul
echo [OK] Debug APKs moved to: "%APKS_DIR%"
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
if exist "%APKS_DIR%\ShareAudioMobile*.apk" (
  echo [ERROR] Could not clear previous APKs under "%APKS_DIR%"
  exit /b 1
)

set "MOVED_ANY=0"
set "MOVE_FAILED=0"
for %%f in ("%RELEASE_OUT_DIR%\*.apk") do (
  if exist "%%~f" (
    set "SRC_PATH=%%~f"
    set "FILE_NAME=%%~nxf"
    set "TARGET_NAME=!FILE_NAME:app-=ShareAudioMobile-!"
    set "TARGET_NAME=!TARGET_NAME:-release=!"
    move /y "!SRC_PATH!" "%APKS_DIR%\!TARGET_NAME!" >nul
    if errorlevel 1 (
      echo [ERROR] Could not move !FILE_NAME! to !TARGET_NAME!
      set "MOVE_FAILED=1"
    ) else (
      echo [OK] Moved !FILE_NAME! to !TARGET_NAME!
      set "MOVED_ANY=1"
    )
  )
)
if "%MOVED_ANY%"=="0" (
  echo [ERROR] No release APK files found under "%RELEASE_OUT_DIR%"
  exit /b 1
)
if "%MOVE_FAILED%"=="1" (
  echo [ERROR] One or more release APKs could not be moved to "%APKS_DIR%"
  exit /b 1
)
if exist "%RELEASE_OUT_DIR%\*.apk" (
  echo [ERROR] Release APKs remain in "%RELEASE_OUT_DIR%"
  exit /b 1
)
if exist "%RELEASE_OUT_DIR%\output-metadata.json" del /f /q "%RELEASE_OUT_DIR%\output-metadata.json" >nul 2>nul
echo [OK] Optimized release APKs moved to: "%APKS_DIR%"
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
echo   - release (default): generates a universal and ABI-split non-debuggable APK set.
echo     Output: apks\ShareAudioMobile-*.apk
echo   - debug: generates a debuggable APK set (may be blocked on some Android TVs).
echo     Output: apks\ShareAudioMobile-*-debug.apk
echo   - APKs are moved into apks, leaving no second set under app\build.
echo   - If KEYSTORE_PATH, STORE_PASSWORD and KEY_PASSWORD are set, release uses
echo     your production keystore. Otherwise it falls back to debug.keystore.
echo   - If gradlew.bat is missing, this script downloads Gradle %REQUIRED_GRADLE_VERSION% to .tools\gradle
if "%SHOW_HELP%"=="1" exit /b 0
exit /b 1
