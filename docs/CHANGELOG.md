# CHANGELOG - ShareAudioLite

This file records the history of changes, improvements, optimizations, and bug fixes made to the **ShareAudioLite** application ecosystem.

---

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
  * Updated the default package name (Application ID) to `com.sevenleo.shareaudiolite` across build configurations.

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
  * Established the `/docs` path housing `README.md`, `CHANGELOG.md`, and `DESIGN.md`.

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
  * Integrated a lightweight server (port 8080) serving a standalone HTML5/JS receiver with realtime audio synthesis and visualization features.
* **Interactive QR Code:**
  * Added instant QR Code generation for seamless browser pairing across the local Wi-Fi.
