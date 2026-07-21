# 📺 Android TV Icon Visibility Issue (TV.md)

This document details the icon/banner visibility issue of **ShareAudioMobile** when installed on Smart TVs running Android TV / Google TV, gathering the history of resolution attempts and technical failure hypotheses to assist developers in troubleshooting.

---

## 🔍 Issue Description

When the application APK (whether debug or minified release build) is installed on Android TV / Google TV devices, the application shortcut on the system home screen (Leanback Launcher) or in the app drawer displays as **completely invisible** (showing a black/empty tile) or the icon/banner simply **does not appear** in the launcher list of available applications.

---

## ✅ Applied Fix

The current fix replaces the XML vector banner with density-specific rasterized PNG assets, keeping mobile behavior intact:

- `ic_tv_banner.png` in `mipmap-mdpi`, `mipmap-hdpi`, `mipmap-xhdpi`, `mipmap-xxhdpi`, and `mipmap-xxxhdpi`, featuring 16:9 aspect ratio and `ShareAudioMobile` text inside the image.
- `ic_tv_icon.png` in the same densities, featuring 1:1 aspect ratio for launchers using icons instead of banners.
- `MainActivity` retains `LAUNCHER` for smartphones/tablets.
- `.TvLauncherActivity` was added as an `activity-alias` for `LEANBACK_LAUNCHER`, targeting the same `MainActivity`.

This approach adheres to Android TV requirements: 16:9 banner, density-specific raster image, text on the banner, and minimal square icon for the launcher.

---

## 🛠️ History of Attempted Solutions

Several attempts were made to align with Android TV API specifications in `AndroidManifest.xml` and app resources:

### 1. Declaration of Hardware Features in Manifest
We explicitly declared at the `<manifest>` level that touchscreen hardware and Leanback environment are optional, allowing the app to install as a hybrid app (mobile + TV):
```xml
<uses-feature android:name="android.hardware.touchscreen" android:required="false" />
<uses-feature android:name="android.software.leanback" android:required="false" />
```

### 2. Separation of Mobile and TV Entry Points
Initially, `LAUNCHER` (mobile) and `LEANBACK_LAUNCHER` (TV) categories were declared in `MainActivity`. To preserve the mobile launcher and isolate Android TV metadata, the TV entry was moved to an `activity-alias`:
```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:label="@string/app_name"
    android:theme="@style/Theme.MyApplication"
    android:banner="@mipmap/ic_tv_banner"
    android:configChanges="orientation|screenSize|keyboardHidden">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
</activity>

<activity-alias
    android:name=".TvLauncherActivity"
    android:targetActivity=".MainActivity"
    android:exported="true"
    android:label="@string/app_name"
    android:icon="@mipmap/ic_tv_icon"
    android:banner="@mipmap/ic_tv_banner">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
    </intent-filter>
</activity-alias>
```

### 3. Replacing Vector Banner with PNG
- The XML vector banner in `res/drawable/ic_tv_banner.xml` was technically valid as a drawable, but certain TV launchers fail when rendering vectors on home tiles.
- Real PNG assets were added under `res/mipmap-*`, featuring the app name on the banner and official dimensions (`320x180 px` at `xhdpi`).
- The manifest points `android:banner` to `@mipmap/ic_tv_banner` and TV alias `android:icon` to `@mipmap/ic_tv_icon`.

### 4. Compilation and Minification
- Tested installation with APKs generated in Debug and Release modes (the latter with R8/Proguard enabled for code shrinking and resource removal).

---

## 💡 Resolved or Standing Technical Hypotheses

Below are listed the primary suspects and their current status:

### 1. Incompatibility with Vector Banners (XML)
Traditional Leanback Launcher specifications require physical bitmap raster images (`.png` or static `.jpg`) instead of XML vectors for home screen banners. Some Android TV OS versions (or custom TV launchers from manufacturers like Xiaomi, TCL, etc.) fail silently when rendering an XML `<vector>` as a banner tile.
- **Status**: Resolved with physical PNGs in `res/mipmap-*`.

### 2. Main Activity Theme Restrictions
`MainActivity` in ShareAudioMobile is built with Jetpack Compose using default semantic theme `Theme.MyApplication`. Certain legacy Android TV launchers expect `LEANBACK_LAUNCHER` activities to inherit Leanback library themes (`Theme.Leanback` or similar) or require specific window metadata.
- **Status**: Mitigated by `activity-alias`; no separate TV screen or theme was created in this fix to avoid altering mobile behavior.

### 3. Android TV Launcher Caching Mechanisms
The Android TV launcher caches banners and icons aggressively. Even when uninstalling and reinstalling via ADB, tile cache can persist.
- **Status**: Can affect manual verification. If the old tile persists, clear launcher cache/data or reboot the TV after uninstalling previous versions.

---

## 📋 Current Integration State

The current manifest keeps mobile entry in `.MainActivity` with `MAIN` + `LAUNCHER` and declares `.TvLauncherActivity` as an `activity-alias` targeting the same activity with `MAIN` + `LEANBACK_LAUNCHER`. The alias receives `@mipmap/ic_tv_icon` and `@mipmap/ic_tv_banner`; application and main activity also declare `android:banner="@mipmap/ic_tv_banner"`.

The app does not require touchscreen, microphone, or Leanback: all three `uses-feature` declarations are optional. System audio capture requires Android 10 / API 29+, reflected in `minSdk = 29`. Compose interface offers landscape navigation via `NavigationRail`, visual focus for remote controls, and a single unified `MainActivity` for both phone and TV.

### Manual Validation Steps

1. Uninstall previous versions and install the ABI-matched release APK on the TV.
2. Confirm 16:9 banner and square icon appear in Leanback Launcher.
3. Open app via TV tile and verify remote focus across `Transmitter`, `Receiver`, and `Settings` tabs.
4. Start transmitter, grant audio/projection permissions, and confirm displayed URL.
5. Connect a browser or native receiver on the same LAN.
6. If tile is invisible, clear launcher cache/data or reboot TV before concluding installation failure.
