# DESIGN.md - Architecture and Engineering of ShareAudioLite

This document outlines the software engineering choices, technical architecture, and design decisions implemented in **ShareAudioLite** to achieve high-fidelity audio capture and sub-10ms latency streaming across local networks.

---

## 🏛️ Architectural Overview

The system is decoupled into two independent systems operating asynchronously:

1. **Android Host App (Server):** Captures the system's loopback audio stream, packages blocks in real-time, and serves them concurrently over TCP sockets.
2. **Web Receiver Client (Player):** A lightweight HTML5 interface that connects to the host, consumes the high-frequency stream, decodes packets dynamically, and schedules playback with an active clock-drift (jitter) control algorithm.

```
[System Audio Output] 
       │ (Android Loopback API)
       ▼
[AudioRecord Capture] ────► [Optional: MediaCodec Opus Encoder]
       │                                  │
       ▼ (Raw PCM)                        ▼ (Opus Packets)
┌────────────────────────────────────────────────────────┐
│             ServerSocket (TCP Port 8080)               │
└────────────────────────────────────────────────────────┘
       │                              │
       ▼ (Local Wi-Fi)                ▼ (Local Wi-Fi)
[HTML5 AudioContext]           [AudioDecoder WebCodecs]
       │                              │
       └──────────────► 🛠️ ◄──────────┘
                  (Jitter Buffer)
                         │
                         ▼
                  [Loudspeakers]
```

---

## 📱 Android Host Components

### 1. `AudioStreamingService` (Background Engine)
Runs as an Android **Foreground Service** to prevent the operating system from terminating capture or closing active TCP connections during screen-locks or background low-memory cycles.
* **Lifecycle Management:** Managed using a structured Coroutine Scope (`CoroutineScope`) with a `SupervisorJob` to ensure thread-safety and robustness against individual client dropouts or codec resets.
* **Security & Permissions:** Requires Android system audio capture and Media Projection (`MediaProjection`) permissions, offering clear user-facing opt-in consent before the loopback recorder launches.

### 2. Native Loopback Audio Capture
Android safeguards user privacy by blocking straightforward loopback recording. ShareAudioLite leverages the native `AudioPlaybackCaptureConfiguration` API introduced in Android 10 (Q):
* Audio is captured selectively from output streams matching `USAGE_MEDIA`, `USAGE_GAME`, and `USAGE_UNKNOWN`.
* The recorder (`AudioRecord`) is initialized with **48,000 Hz, Stereo, 16-bit Linear PCM**, eliminating CPU-intensive resampling overheads since this represents the platform's default high-fidelity output.

### 3. Audio Encoding Pipelines
Depending on the latency mode selected, the pipeline dynamically adapts:

* **Quality Mode:**
  * PCM data is piped directly into a hardware-accelerated `MediaCodec` instance configured with the `"audio/opus"` MIME type.
  * The encoder produces constant bitrate (CBR) Opus compressed packets at 128kbps.
  * To bypass heavy container structures (like OGG or WebM), each packet is prefixed with a 2-byte header declaring the precise payload size, which is easily parsed by the web receiver.
* **Balanced and Ultrafast Modes:**
  * Raw PCM is piped directly to the socket.
  * Balanced Mode groups bytes into **2048-byte chunks (10.6ms)** for standard Wi-Fi stability.
  * Ultrafast Mode drops chunk sizes down to **1024 bytes (5.3ms)** for maximum speed.

---

## 🎧 Android Native Receiver Components

### 1. `AudioReceiverService` (Background Playback Engine)
Runs as an Android **Foreground Service** with the `mediaPlayback` foreground type (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`).
* **Persistent Streaming:** Bypasses aggressive battery-saving algorithms and screen-lock background restrictions of standard browsers. Audio packets continue playing uninterrupted indefinitely over the local network.
* **Socket Consumer Engine:** Establishes a raw TCP stream connection to the host on port 8080.
* **Format Negotiation:** Parses incoming stream headers to dynamically adapt playback buffers and support the specified quality or latency pipeline configurations.

### 2. Network Loopback Avoidance (`isLocalIpAddress`)
* **Objective:** Prevent a device from connecting back to its own streaming transmitter, which results in feedback loops, excessive memory leak cycles, and system freeze risks.
* **Verification Logic:** Iterates over the device's local network interfaces (`java.net.NetworkInterface.getNetworkInterfaces()`) to match entered IPs (including localhost equivalents like `127.0.0.1`, `::1`) against the local physical and virtual network adapters.
* **Validation Flow:** Triggers before starting `AudioReceiverService`. If a self-connection is detected, a custom UX error toast blocks execution.

---

## 🌐 Web Receiver Client (HTML5 / JavaScript)

The web receiver uses native browser Web APIs to guarantee low CPU footprint and sub-10ms playback scheduling:

### 1. Web Audio API & Adaptive Jitter Buffer
The core of the low-latency player is a custom **Adaptive Jitter Buffer** implemented in raw JavaScript:
* The browser tracks playback time relative to the audio clock (`audioContext.currentTime`).
* Chunks are scheduled precisely into future timeline slots (`nextPlayTime`).
* **Congestion Handling:** If network latency causes the scheduled play time to drift beyond a strict boundary (defined dynamically per mode), the buffer instantly discards lagged frames. This forces the audio timeline to stay aligned with the host's real-time capture.

| Parameter | Quality Mode | Balanced Mode | Ultrafast Mode |
| :--- | :--- | :--- | :--- |
| **Network Codec** | Opus (Compressed) | Raw PCM (Uncompressed) | Raw PCM (Uncompressed) |
| **Network Bandwidth** | Low (~16 KB/s) | High (~192 KB/s) | High (~192 KB/s) |
| **Target Web Buffer** | 15ms | 10ms | 3ms |
| **Max Tolerance (Drop)** | 100ms | 45ms | 20ms |

### 2. WebCodecs (Opus Decoding)
In Quality Mode, rather than executing bulky WebAssembly decoders, the receiver utilizes the browser's native **WebCodecs API** (`AudioDecoder`). This decodes Opus frames on hardware-level processing pipelines, reducing receiver device CPU and battery usage to negligible amounts.

---

## 🎨 User Interface & Styling

Both interfaces have been thoroughly modernized and unified for consistency:

### 1. Mobile Host App
* **Visual Identity & Iconography (Official Soundwave Branding):**
  * **Launcher & Adaptive Icon:** Designed a native, lightweight XML vector drawable representing a symmetrically rounded 7-bar soundwave (`ic_launcher_foreground.xml`).
  * **Gradient Scheme:** The soundwave uses a vibrant, vertical, high-contrast linear gradient that flows smoothly from a neon-green top (`#1DF09A`) to a deep cyan-blue bottom (`#00A3FF`).
  * **Aesthetic Backdrop:** Paired with a background drawable (`ic_launcher_background.xml`) utilizing a sophisticated diagonal linear gradient that transitions from a modern slate-blue (`#1C253E`) to deep space-dark (`#0B101D`). This represents the dark theme of the app beautifully on the device's launcher.
  * **In-App Integration:** Displayed the exact multi-colored soundwave vector logo in the app's top app bar, matching the overall brand aesthetics perfectly.
* **Material Design 3 Integration:** Follows M3 principles, leveraging fully dynamic `ColorScheme` definitions for light and dark settings.
* **Refined Selected States:** Selections in the Latency & Quality mode selector utilize semantic containers (`primaryContainer` and `primary` borders) rather than hardcoded colors, ensuring clear, beautiful contrast across light and dark system backgrounds.
* **Comprehensive English Localization:** The entire UI, including latency settings, technical descriptions, and helper text, is localized in English.

### 2. Web Client Interface
* **Two-Column Desktop Viewport:** Optimized for wide screens by implementing a responsive side-by-side grid, grouping informational summaries and connections cleanly to eliminate vertical scrolling.
* **Pristine Color Scheme Pairing:** Standard light theme uses a white and light-blue scheme with deep blue accents and high-contrast labels, while the dark theme introduces a rich slate-blue dark canvas.
* **Responsive State Management:** Settings such as dark mode toggles are persisted in the browser's `localStorage` for seamless return sessions.
