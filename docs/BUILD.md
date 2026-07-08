# How to Build the Project into an APK (BUILD.md)

This practical and straightforward guide explains the best ways to compile the **ShareAudioLite** source code into an installable application package (**APK**) for your Android device.

---

## 🛠️ Method 1: Generating the APK in Google AI Studio (Cloud)

If you are editing the project via the browser in **Google AI Studio**, you can build the APK directly through the platform without installing anything on your local computer:

1. Locate the top-right menu (usually under the settings gear or project configuration options).
2. Click on the **"Generate APK / AAB"** option (or similar).
3. The cloud build server will compile the application and provide a button for direct **Download** of the `.apk` file.
4. Transfer the file to your mobile device and install it (enable installation from unknown sources if prompted).

---

## 💻 Method 2: Local Compilation with Android Studio (Recommended)

This is the best method for those wishing to develop locally, run on custom emulators, or make deep modifications to the codebase.

### Prerequisites
* **Android Studio** (Ladybug version or newer installed).
* **JDK 17** or newer configured.

### Step-by-Step Instructions:
1. Download the source code as a ZIP file (click the export button at the top of AI Studio) or clone the Git repository.
2. Extract the content and open **Android Studio**.
3. Select **"Open"** and choose the root folder of the project containing the `settings.gradle.kts` file.
4. Wait for the initial Gradle sync to complete (this may take a few minutes on the first run to download dependencies).
5. In the top menu of Android Studio, click:
   * `Build` -> `Build Bundle(s) / APK(s)` -> `Build APK(s)`.
6. Once completed, a notification will appear in the bottom-right corner. Click **"locate"** to open the folder containing the ready-to-install **`app-debug.apk`** file.

---

## ⌨️ Method 3: Command Line Compilation (Correct way for this repository)

For this project, the recommended CLI flow is to use **`build.bat`** on Windows.

### Debug APK (recommended for installation tests)
1. Open terminal in the project root.
2. Run:

```powershell
.\build.bat debug
```

3. Install this file:
```
apks/app-debug.apk
```

### What `build.bat` does automatically
* Uses `gradlew.bat` when available.
* If wrapper is missing, downloads compatible Gradle into `.tools\gradle\`.
* Builds the APK and copies the latest output to `apks\` (overwriting old file).

### APK output paths
* Main Gradle output:
```
app/build/outputs/apk/debug/app-debug.apk
```
* Recommended file to share/install:
```
apks/app-debug.apk
```

---

## 🔒 Generating a Production Version (Signed Release)

To distribute the application, compile a **Release** version:

```powershell
# Windows
.\build.bat release
```

Generated files:
* `app/build/outputs/apk/release/app-release.apk`
* `apks/app-release.apk`

*Note: In this project, release build requires `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables (or a default `my-upload-key.jks` at project root).*

---

## Troubleshooting: "There was a problem parsing the package"

1. Always install the newly generated file from `apks\app-debug.apk` (or `apks\app-release.apk`).
2. Re-run `.\build.bat debug` to refresh the APK copy.
3. Ensure your phone is Android 6.0+ (project `minSdk = 23`).
