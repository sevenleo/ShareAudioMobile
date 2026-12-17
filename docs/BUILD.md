# How to Build the Project (BUILD.md)

This guide explains how to build the **ShareAudioMobile** source code locally on Windows using the **`build.bat`** automation script.

The process is configured to generate **highly optimized APKs (size reduced from ~52.7 MB to ~5.3 MB)** through code minification (R8) and architecture splits (ABI Splits).

---

## Workspace Location

In a shared ShareAudio checkout, open the `ShareAudioMobile/` repository root before running these commands. The repository can also be built independently. After relocating an existing checkout, regenerate its Gradle and Kotlin project caches and generated build directories. Preserve the local SDK configuration, signing files, and existing APKs before rebuilding.

## 🛠️ Prerequisites

1. **Java JDK 17** or higher installed and configured on your system.
   * *Tip: If you have Android Studio installed, JDK is already available.*
2. **`JAVA_HOME` Environment Variable** configured pointing to your JDK (optional, but recommended).
3. **Internet Connection** (only during the first build to download dependencies and Gradle).

---

## ⌨️ How to Build

Open the terminal (PowerShell or Command Prompt) at the root of the project and execute the commands below:

### 1. Optimized Release Build (Recommended)
This option generates minified final APKs split by architecture to consume the minimum possible space on the device.

```powershell
.\build.bat
```
*(or `.\build.bat release`)*

### 2. Debug Build (Development)
Use this option only to quickly test and debug on an emulator or via USB cable. It does not apply size optimizations.

```powershell
.\build.bat debug
```

---

## 📦 What does `build.bat` do automatically?

1. **Environment Verification**: Verifies whether Java is available and Gradle is configured. If the wrapper (`gradlew.bat`) is missing, it automatically downloads the correct Gradle version into the `.tools/` folder.
2. **Minification & Shrinking (R8)**: Removes all unused code and resources from imported libraries (such as the heavy Material Design icons package), drastically reducing the final APK size.
3. **Architecture Splitting (ABI Splits)**: Generates individual APKs for each CPU architecture, preventing unused binaries for other architectures from taking up space on the device.
4. **Local Signing**: Automatically signs Release packages with the project's `debug.keystore` if production keys are not defined.
5. **APK Publication**: Copies the generated APKs to the configured final directory; Gradle intermediates remain in `app/build`.

---

## 📂 Generated Files

The script and Gradle publication tasks read `CUSTOM_RELEASE_FOLDER` from the project-root `.env`. An absolute path is used directly; a relative path is resolved from the project root. If the file or value is absent or empty, the destination is `apks/`. Use `gradle :app:publishDebugApks` or `gradle :app:publishReleaseApks` for direct publication. `assembleDebug` and `assembleRelease` only produce intermediate outputs. Existing unrelated files are preserved. Example `.env`: `CUSTOM_RELEASE_FOLDER=D:\Releases\Mobile`. Final APKs include:

| File | Description / Architecture | Average Size |
| :--- | :--- | :---: |
| **`ShareAudioMobile-universal.apk`** | Compatible with all devices (Universal fallback). | **~5.33 MB** |
| **`ShareAudioMobile-arm64-v8a.apk`** | Optimized for modern 64-bit ARM processors (smartphones and TVs). | **~5.31 MB** |
| **`ShareAudioMobile-armeabi-v7a.apk`** | Optimized for 32-bit ARM processors (older TVs). | **~5.31 MB** |
| **`ShareAudioMobile-x86.apk`** | Optimized for 32-bit Intel emulators and devices. | **~5.31 MB** |
| **`ShareAudioMobile-x86_64.apk`** | Optimized for 64-bit Intel emulators and devices. | **~5.31 MB** |

> [!TIP]
> To save maximum space on your Android TV, install the specific version matching your processor architecture (usually `arm64-v8a` or `armeabi-v7a`).

---

## 🔒 Configuring Production Signing (Optional)

If you prefer to sign the Release version with your own production keystore instead of the default debug key, set the following environment variables in the terminal before running the script:

```powershell
$env:KEYSTORE_PATH = "C:\path\to\your\key.jks"
$env:STORE_PASSWORD = "keystore-password"
$env:KEY_PASSWORD = "key-password"
.\build.bat
```

---

## 📘 Current Operational Reference for `build.bat`

The script accepts only `release` and `debug` as positional arguments. Omitting arguments defaults to `release`; `help`, `--help`, and `-h` display help information. Any other type is invalid and will not launch Gradle.

The Gradle version required by the script is exactly `9.3.1`. If `gradlew.bat` exists at the root, it takes priority. Otherwise, the script downloads and extracts Gradle to `.tools\gradle\gradle-9.3.1` and uses the local executable. The first run may require an Internet connection; subsequent builds can use the local dependency cache.

The Android module declares `minSdk = 29`, `compileSdk = 34`, `versionCode = 9`, and `versionName = 1.8.0`. The release build applies R8, removes unused resources, and creates ABI splits for `armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64`, as well as universal. Publication copies each generated APK and normalizes its filename to `ShareAudioMobile-*` in the selected final directory.

### CLI Troubleshooting Diagnostics

- `Java was not found`: Install JDK 17+ or set `JAVA_HOME` pointing to an installation containing `bin\java.exe`.
- `JAVA_HOME is set but invalid`: Fix the environment variable; the script does not ignore an invalid `JAVA_HOME`.
- Gradle download failure: Check Internet connection, proxy settings, and write permissions in `.tools\gradle`.
- `Invalid build type`: Use `release`, `debug`, or `--help`.
- `No ... APK files found`: Examine the preceding Gradle error output and check `app\build\outputs\apk\<variant>`; after a successful publication, use the APKs in the selected destination.
- Release signed with `debug.keystore`: Configure the three production environment variables prior to compilation if distributing the APK.
