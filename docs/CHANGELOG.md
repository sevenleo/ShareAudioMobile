# CHANGELOG - ShareAudioMobile

This file records the history of changes, improvements, optimizations, and bug fixes made to the **ShareAudioMobile** application ecosystem.

---

## [Unreleased]
### 📺 Android TV Launcher Assets
* **Raster TV banner and icon:**
  * Replaced the Android TV launcher banner reference with density-specific PNG assets (`ic_tv_banner.png`) that include the `ShareAudioMobile` name and follow the 16:9 TV banner sizes.
  * Added density-specific square TV launcher icons (`ic_tv_icon.png`) for launchers that display an app icon instead of the full banner.
  * Kept the mobile launcher entry on `MainActivity` unchanged and moved the TV launcher entry to `.TvLauncherActivity` as an `activity-alias` targeting the same `MainActivity`.

### 📚 Documentation Audit
* Consolidated the current GUI and CLI reference into section 10 of [`README.md`](README.md), including Android screen states, service actions, audio mode values, Web routes and build outputs.
* Added [`FIX.md`](FIX.md) with implementation tasks discovered while comparing the documentation to the current Kotlin, manifest and batch-script behavior. No application code was changed by this documentation pass.
* Clarified that the Web client still uses external Tailwind, Google Fonts and Material Symbols resources; removing those dependencies remains pending work.

## [v1.7.4] - 2026-07-09 (Android TV Launcher Fix)
### 📺 Android TV Integration
* **Intent-Filter Split:**
  - Split the `LAUNCHER` and `LEANBACK_LAUNCHER` categories into separate `<intent-filter>` blocks inside the `MainActivity` declaration in `AndroidManifest.xml`. This fixes cases on certain Android TV/Google TV launchers where combined filters cause the app icon to remain invisible or fail to render.
  - Added the `android:banner` attribute directly to the `<activity>` element of `MainActivity` in `AndroidManifest.xml` to guarantee correct indexing.

## [v1.7.3] - 2026-07-09 (Android TV Launcher Compatibility)
### 📺 Android TV Integration
* **Launcher Icon/Banner:**
  - Added a new custom vector-based TV banner (`ic_tv_banner.xml`) featuring a premium gradient background and centered blue-green gradient soundwave logo.
  - Declared `android:banner` inside the `<application>` element of `AndroidManifest.xml`.
  - Configured `AndroidManifest.xml` to include `android.intent.category.LEANBACK_LAUNCHER` in the main activity's intent-filter, enabling the app to show up correctly in Leanback/Google TV launchers.

## [v1.7.2] - 2026-07-09 (Web Client Layout Corrections)
### 🎨 UI & Layout Corrections
* **Web Client Page:**
  - Removed "Ready to Stream Audio?" hero header to make the interface more direct.
  - Removed "Balanced Latency PCM Active" and "Streaming audio over high-speed PCM..." dynamic text alert box, keeping the alert box hidden when there is no browser compatibility issue.
  - Removed the inner ring decoration element `<div class="absolute inset-3 bg-primary/20...">` from the podcast illustration.
  - Set the button text color to white in dark mode (`dark:text-white`) for both "Connect Audio" and "Disconnect Audio" states to improve contrast.
  - Renamed the grid field "Latency" to "Audio Mode" and removed millisecond latency displays, showing only the connection mode (`Fast`, `Balanced`, or `Efficient`).
  - Removed the mobile bottom navigation tabs `<nav>` since they were non-functional.
  - Replaced the footer privacy/help links and copyright text with a single discrete "About" link pointing to the Releases page.
  - Changed the body min-height to `100dvh` to ensure the entire page fits on all screen sizes without scrolling.

## [v1.7.1] - 2026-07-09 (Layout Corrections & About Section)
### 🎨 UI & Layout Corrections
* **Start Screen:**
  * Removed the footer containing "2024 shareaudiomobile open source" copyright text and the "Privacy" / "Help" links.
* **Receiver Screen:**
  * Removed the background playback tip row ("Unlike listening in a web browser...") from both landscape and portrait layouts.
* **Settings Screen:**
  * Removed the "System Diagnostics" section entirely.
  * Added an "About" section in its place containing a direct link to the project releases on GitHub (https://github.com/sevenleo/ShareAudioMobile/releases).

### ⚠️ Protocol & Configuration Compatibility
* **AudioMode public values:**
  * Renamed the public audio mode domain to `AudioMode`.
  * The only valid public values are now `balanced`, `fast`, and `efficient`.
  * Legacy public values `quality` and `ultrafast` are invalid and reset to `efficient` if encountered in Android app settings.
* **Desktop synchronization:**
  * Kept SAL1 binary mode bytes unchanged (`1`, `2`, `3`) while renaming their public meanings to `balanced`, `fast`, and `efficient` for Android/Desktop parity.
* **Default communication port:**
  * Changed the fixed LAN communication port to `33777` to reduce conflicts with common local development and media-server ports.
  * The same TCP port remains shared by the embedded web receiver, `/info`, `/stream`, and native SAL1 connections.

### 🐛 Receiver Fixes
* **Mobile Efficient Opus playback:**
  * Hardened the Android native receiver Opus path with centralized `OpusHead` construction, `csd-1`/`csd-2` decoder metadata, monotonic 20ms frame timestamps, full `MediaCodec` drain handling, and complete `AudioTrack` writes.
  * Preserved the existing protocol: `codec="opus"`, `AudioMode.EFFICIENT`, 2-byte Big-Endian Opus frame prefixes, port `33777`, and unchanged SAL1 binary values.

---

## [v1.7.0] - 2026-07-08 (Size Optimization & ABI Splits)
### 🚀 APK Size Reduction
* **R8 Minification & Resource Shrinking:**
  * Enabled `isMinifyEnabled = true` and `isShrinkResources = true` in release builds to strip unused code and resources, dramatically reducing the APK size.
  * Set `isCrunchPngs = true` to optimize drawable assets.
* **ABI Splitting:**
  * Configured ABI splits in Gradle to output architecture-specific APKs (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`) to minimize install size on single-architecture devices (like Android TV/smartphones) lacking storage space.
  * Generated an optimized universal fallback APK.
* **Updated Build Automation:**
  * Enhanced `build.bat` to detect, rename, and copy all generated split APKs (`ShareAudioMobile-universal.apk`, `ShareAudioMobile-arm64-v8a.apk`, etc.) into the `apks/` directory.
* **Project Identity Alignment:**
  * Updated the public project name to **ShareAudioMobile** and aligned the Android package, namespace and application ID to `com.sevenleo.shareaudiomobile`.

---

## [v1.6.0] - 2026-07-08 (Universal Release Build & Android TV Compatibility)
### 🚀 Build System Overhaul
* **Release-First Build Strategy:**
  * `.\build.bat` now defaults to `assembleRelease` instead of `assembleDebug`, producing a clean, non-debuggable APK (`apks/ShareAudioMobile.apk`) that is universally compatible with smartphones, tablets and Android TVs.
  * Eliminated the dual-APK output (`app-debug.apk` + `app-debug-tv.apk`). A single `ShareAudioMobile.apk` is now generated with v1+v2+v3 signatures.
  * Release signing now falls back to the project's `debug.keystore` when production keystore environment variables are not set, enabling seamless local release builds.
* **Removed Debug Package Identity:**
  * Removed `applicationIdSuffix = ".debug"` and `versionNameSuffix = "-debug"` from the debug build type. The package name is now always `com.sevenleo.shareaudiomobile` regardless of build variant.

### 🐛 Android TV Compatibility Fixes
* **Eliminated `android:debuggable="true"` Flag:**
  * Switched to release builds to prevent the Android Gradle Plugin from injecting the `debuggable` attribute, which many Android TV firmwares (including LEAP-S1 / Android TV OS 14) reject during sideloaded APK installation with the error "Ocorreu um problema ao analisar o pacote".
* **Corrected `minSdk` from 23 to 29:**
  * The app requires `AudioPlaybackCaptureConfiguration` (Android 10 / API 29). The previous `minSdk = 23` was misleading and could cause install-time validation failures on strict parsers.
* **Legacy JNI Packaging:**
  * Added `packaging { jniLibs { useLegacyPackaging = true } }` to force extraction of native `.so` libraries at install time for broader TV compatibility.
* **Disabled `testOnly` Injection:**
  * Added `android.injected.testOnly=false` in `gradle.properties` to prevent Gradle from marking debug APKs as test-only.

---

## [v1.5.2] - 2026-07-08 (Resolve Sideloading Parse Error on Android TV)
### 🐛 Bug Fixes & Sideloading Compatibility
* **Disabled testOnly Flag:**
  * Added `android.injected.testOnly=false` to [gradle.properties](../gradle.properties) to prevent the Android Gradle Plugin from injecting `android:testOnly="true"` in the debug APK. This allows the APK to be sideloaded directly on the Android TV using standard on-device Package Installers without requiring `adb install -t`.
* **Enabled Native Library Extraction:**
  * Added `android:extractNativeLibs="true"` to the application tag in [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) to guarantee native libraries are extracted at install time, avoiding runtime/installation loading issues on TV devices.

## [v1.5.1] - 2026-07-08 (Fix Android TV OS 14 Installation Parse Error)
### 🐛 Bug Fixes & Compatibility
* **Android TV OS 14 Support:**
  * Downgraded `compileSdk` from `36` (Android 16 preview) to `34` (Android 14 stable) in [build.gradle.kts](../app/build.gradle.kts).
  * Downgraded `coreKtx` to `1.13.1` and `activityCompose` to `1.9.3` in [libs.versions.toml](../gradle/libs.versions.toml) to support `compileSdk = 34`.
  * This resolves XML/resource parsing failures ("Ocorreu um problema ao analisar o pacote") on Android TV OS 14 devices caused by compiling against developer preview SDK resources.

## [v1.5.0] - 2026-07-07 (Resilient Reconnection Loop & Branding Update)
### 🔄 Seamless Native Reconnection System
* **Persistent Connection Recovery:**
  * Redesigned the native receiver streaming loop in `AudioReceiverService` to run inside a continuous lifecycle-aware coroutine scope.
  * If the network connection is lost or interrupted, the service enters an auto-reconnection state, retrying every 2 seconds instead of shutting down.
  * Closing or restarting the transmitter server no longer shuts down or errors out the client; the client remains in background "Connecting" state and seamlessly catches the stream once the server is back online.
  * Conversely, restarting or reconnecting the client does not affect the transmitter's streaming lifecycle.
* **Dynamic Status Synchronization:**
  * Synchronized the foreground notification and in-app UI cards to accurately reflect when a connection is lost and a reconnection attempt is underway.

### 🏷️ Package Identity & Brand Customization
* **Application ID Customization:**
  * Updated the default package name (Application ID) to `com.sevenleo.shareaudiomobile` across build configurations.

---

## [v1.4.0] - 2026-07-06 (Native Receiver Integration & Safety Controls)
### 🚀 Added Native Receiver System
* **Native Android Client App:**
  * Created a dedicated "Receiver" tab inside the Android app to act as a native playback client.
  * Eliminates browser limitations on mobile client devices (such as tab pausing when backgrounded or battery savers throttling WebSocket playback).
* **Background Playback Service (`AudioReceiverService`):**
  * Built an independent foreground service with type `mediaPlayback` to manage real-time client audio streaming.
  * Seamlessly processes network packets, decodes, and plays back audio in the background even when the client device's screen is completely off.
* **Network Cleartext Compatibility:**
  * Enabled `usesCleartextTraffic` in the Android manifest, enabling uninterrupted local communication (unencrypted raw stream) over Wi-Fi without SSL configuration hurdles.

### 🛡️ Safety & Reliability Controls
* **Self-Connection Loop Prevention:**
  * Implemented a network verification utility (`isLocalIpAddress()`) that blocks users from attempting to connect the local receiver back into the local transmitter on the same device.
  * Solves high-CPU lockups, feedback squealing, and infinite loop recursion bugs.
* **Dynamic Recents History:**
  * Remembers previously entered connection IPs, allowing one-tap reconnects for convenience.

### 🌎 Language and UX Localization
* **English Native Experience:**
  * Fully translated the mobile Receiver screen elements into natural, modern English.
  * Updated connection cards, statuses, WiFi advice, troubleshooting prompts, and action buttons.

---

## [v1.3.0] - 2026-07-06 (Official Soundwave Branding & Logo Integration)
### 🎨 Custom Visual Branding
* **Vector Adaptive Icon:**
  * Created custom vector layers representing the official project identity: a 7-bar soundwave styled with a smooth neon-green to cyan-blue linear gradient (`ic_launcher_foreground.xml`).
  * Paired the logo with a premium dark slate-blue gradient background (`ic_launcher_background.xml`), reflecting the modern dark theme of the app on the user's home screen.
  * Cleaned up legacy raster/webp icons to ensure the vector adaptive launcher icon is loaded consistently on all screen densities and devices.
* **In-App Brand Logo:**
  * Replaced the generic top bar icon with the custom-designed, multi-colored vector soundwave logo, bringing consistent premium visual branding inside the active user interface.

---

## [v1.2.1] - 2026-07-06 (Latest Visual & UX Polish)
### 🎨 Web & App Design Polish
* **True M3 Theme Alignment:**
  * Fixed a light mode bug where background components used dark-grey colors. The web client light mode is now pristine white/light-blue with blue accents, perfectly complementing the elegant slate-blue dark theme.
  * Corrected all text and semantic color mappings so texts remain perfectly readable across light/dark transitions (e.g., maintaining high contrast for labels and error components).
* **Two-Column Desktop Layout:**
  * Restructured the web client for desktop screens to automatically arrange branding and interaction cards side-by-side (two-column grid). This eliminates vertical scrolling on larger displays while gracefully cascading into a focused vertical stack on mobile devices.
* **Full English Translation:**
  * Fully localized all web client messages, Opus compatibility warnings, and troubleshooting guide details into clean, natural English.
  * Localized the mobile App Settings/Mode selection panel copy into English, ensuring 100% language consistency.
* **Refined Native UI Interaction States:**
  * Reworked the Jetpack Compose cards in the mobile app settings. Removed confusing custom static color definitions to strictly utilize dynamic M3 semantic color variables (`primaryContainer`, `primary`, `surface`, etc.), delivering clear, glowing visual feedback on the active selection state.

---

## [v1.2.0] - 2026-07-05 (Transmission Modes Update)
### 🚀 Added
* **Dynamic Mode Selection Panel (3 Options):**
  * Replaced the classic "Ultrafast" toggle switch with an intuitive, detailed card panel offering three choices: **Quality**, **Balanced**, and **Ultrafast**.
* **Balanced Mode (PCM Direct):**
  * Created a middle-ground streaming mode that balances connection stability and low latency using 2048-byte buffer chunks and a 10ms dynamic WebAudio playback target.
* **Reintroduced Quality Mode (Opus Codec):**
  * Re-integrated the native Android `MediaCodec` pipeline for Opus audio compression at 128kbps, maximizing sound quality while reducing network bandwidth.
* **Official Documentation:**
  * Established the `/docs` path. The former design notes are now incorporated into `README.md` instead of being kept as a separate design document.

### ⚡ Optimizations
* **Adaptive Jitter Buffer Engine:**
  * Upgraded the HTML5 web client to automatically adjust packet dropping margins and buffer scheduling based on the transmission mode received from the Android host.
* **Seamless Pipeline Recycles:**
  * Switching streaming modes via the mobile settings panel now triggers an instant background recycling of the recording pipeline without requiring service reboots or manual actions.

---

## [v1.1.0] - Direct PCM Release
### 🚀 Added
* **Native PCM Support:**
  * Implemented direct raw 48,000Hz PCM streaming over HTTP, bypassing compression steps to achieve near-zero hardware encoding latency.
* **Buffer Shrinkage:**
  * Aggressively reduced internal Android microphone/system recording capture buffers.

### 🐛 Fixed
* **Multi-Client Concurrency:**
  * Corrected multi-thread sync issues when handling several concurrent browser receiver connections.

---

## [v1.0.0] - Initial Version
### 🚀 Added
* **System Loopback Audio Capture:**
  * Integrated native Android 10+ internal audio capture (`AudioPlaybackCaptureConfiguration`).
* **Embedded HTTP Server:**
  * Integrated a lightweight server for the standalone HTML5/JS receiver with realtime audio synthesis and visualization features. The current default LAN communication port is `33777`.
* **Interactive QR Code:**
  * Added instant QR Code generation for seamless browser pairing across the local Wi-Fi.
