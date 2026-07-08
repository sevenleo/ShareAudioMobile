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
6. Once completed, a notification will appear in the bottom-right corner. Click **"locate"** to open the folder containing the ready-to-install APK file.

---

## ⌨️ Method 3: Command Line Compilation (Terminal)

If you prefer to compile using only the terminal without launching the resource-heavy Android Studio interface:

<<<<<<< HEAD
### Universal APK (recommended for all devices)
1. Open terminal in the project root.
2. Run:
=======
### Step-by-Step Instructions:
1. Open the terminal in the root folder of the project.
2. Make sure the `JAVA_HOME` environment variable is pointing to JDK 17+.
3. Run the compilation command:
>>>>>>> 1cd394227934543730cbdd8081d1fd213a20a4bc

#### On Linux / macOS:
```bash
./gradlew assembleDebug
```

#### On Windows (Command Prompt or PowerShell):
```powershell
<<<<<<< HEAD
.\build.bat
```

3. Install this file on your smartphone, tablet or Android TV:
```
apks/ShareAudioLite.apk
```

### What `build.bat` does automatically
* Defaults to **release** build (non-debuggable, compatible with all devices including Android TV).
* Uses `gradlew.bat` when available.
* If wrapper is missing, downloads compatible Gradle into `.tools\gradle\`.
* Builds the APK and copies the latest output to `apks\ShareAudioLite.apk`.
* If `KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD` environment variables are set, uses your production keystore. Otherwise falls back to `debug.keystore` for local release signing.

### Debug APK (for development only)
```powershell
.\build.bat debug
```
Output: `apks/ShareAudioLite-debug.apk`

> **Note:** Debug APKs contain `android:debuggable="true"` and may **not install** on some Android TV devices.

### APK output paths
* Recommended file to share/install:
```
apks/ShareAudioLite.apk
```
* Debug variant (development only):
```
apks/ShareAudioLite-debug.apk
=======
gradlew.bat assembleDebug
```

### Where to find the generated APK?
After the terminal outputs `BUILD SUCCESSFUL`, your APK file will be located in the following path relative to the project root:
```
app/build/outputs/apk/debug/app-debug.apk
>>>>>>> 1cd394227934543730cbdd8081d1fd213a20a4bc
```

---

## 🔒 Generating a Production Version (Signed Release)

<<<<<<< HEAD
To distribute the application with a production keystore, set environment variables before building:

```powershell
$env:KEYSTORE_PATH = "path\to\your\keystore.jks"
$env:STORE_PASSWORD = "your-store-password"
$env:KEY_PASSWORD = "your-key-password"
.\build.bat
```

If these variables are not set, `build.bat` automatically uses the project's `debug.keystore` for signing.

---

## Troubleshooting: "There was a problem parsing the package"

1. Always use the **release** APK (`apks\ShareAudioLite.apk`), not a debug build.
2. Re-run `.\build.bat` to regenerate a fresh APK.
3. Ensure device Android version is **10.0+** (project `minSdk = 29`).
4. If needed, uninstall old variants before retrying install:
   * `com.sevenleo.shareaudiolite`
   * `com.sevenleo.shareaudiolite.debug` (from older builds)
5. On Android TV, use a file manager app (e.g., X-plore) to open the APK.
=======
To distribute the application or install it permanently with code size optimizations, compile a **Release** version:

```bash
# Local terminal
./gradlew assembleRelease
```

The generated file will be at:
```
app/build/outputs/apk/release/app-release-unsigned.apk
```

*Note: To install a Release APK on a phone, it must be digitally signed with a security key using the `apksigner` utility from the Android SDK or by configuring the visual signing assistant in `Build -> Generate Signed Bundle / APK` in Android Studio.*
>>>>>>> 1cd394227934543730cbdd8081d1fd213a20a4bc
