# ShareAudioLite - Real-Time Audio Streaming via Local Area Network

**ShareAudioLite** is an innovative Android application designed to capture and stream system audio (music, games, media players) in real-time to any browser on the same local network with the absolute minimum latency.

---

## 🚀 How It Works

The application initializes a high-performance HTTP and WebSocket server directly on the Android device. By accessing the provided address (or scanning the QR Code) on any other device connected to the same Wi-Fi network, the user can instantly listen to the phone's audio in a clean, synchronized manner.

---

## ⚡ Latency & Quality Modes

The app offers 3 fine-tuned audio modes, allowing you to adapt transmission to your network environment and usage preference:

### 1. 🎨 Quality Mode (Opus Codec)
* **Technology:** Smart compression via the industry-standard **Opus** audio codec (native MediaCodec at 128kbps, stereo, 48kHz).
* **Web Playback Buffer:** ~15ms (total end-to-end latency ~40ms).
* **Capture Chunk Size:** 4096 bytes (21.3ms).
* **Recommended Use:** Listening to music, watching videos, and high-fidelity streams where crystal-clear sound quality is priority. Network bandwidth consumption is extremely low, and it is virtually immune to normal Wi-Fi network fluctuations.

### 2. ⚖️ Balanced Mode (PCM Direct)
* **Technology:** Raw 16-bit PCM digital audio transmission (stereo, 48kHz) in medium-sized chunks.
* **Web Playback Buffer:** ~10ms (total end-to-end latency ~20ms).
* **Capture Chunk Size:** 2048 bytes (10.6ms).
* **Recommended Use:** The ideal sweet spot. Offers notably reduced latency without introducing the crackling or dropouts common to unstable connections. Perfect for daily use on notebooks or smart TVs.

### 3. ⚡ Ultrafast Mode (PCM Direct Micro-Buffer)
* **Technology:** Pure PCM audio transmission (16-bit, stereo, 48kHz) without intermediate processing and using aggressive adaptive micro-buffers.
* **Web Playback Buffer:** ~3ms (total end-to-end latency sub-10ms).
* **Capture Chunk Size:** 1024 bytes (5.3ms).
* **Recommended Use:** Absolute precision activities, such as competitive gaming and live audio monitoring. Due to the almost non-existent buffer, this mode requires a highly stable Wi-Fi connection with strong signal strength to avoid pops/crackles during playback.

---

## 🛠️ Technical Requirements & Features

* **Minimum Android Version:** Android 10 (API 29+) for native Audio Playback Capture API (`AudioPlaybackCaptureConfiguration`) support.
* **Supported Formats:** Non-DRM protected audio (Chrome streams, YouTube, games, Spotify, etc.). Audio protected by the originating app's restrictive policies may be silenced by the Android OS.
* **Security:** Capture requires explicit real-time user consent via the native Android screen recording/audio capture prompt.
* **User Interface:** Fully designed following **Material Design 3 (M3)** guidelines, featuring dynamic color support, clean layouts, and fluid visual transitions.
* **Native Android Receiver Mode:** Includes a dedicated "Receiver" tab that allows another Android device to act as a native client.
  * **Background Playback:** Implemented as an independent Android Foreground Service (`AudioReceiverService`) using a `mediaPlayback` type. This ensures audio continues streaming flawlessly even when the screen is locked or the app is minimized.
  * **Self-Connection Prevention:** Automatically detects if the user tries to connect to their own local IP address. Displays a secure warning toast and blocks the operation, preventing infinite feedback loops, CPU spikes, or audio-rendering crashes.
  * **Modern English Interface:** The connection status cards, diagnostic alerts, recent device histories, and troubleshooting guides are fully localized in English.
  * **Local Network Support:** Fully compatible with cleartext HTTP/WS local area network traffic (`usesCleartextTraffic` enabled) to support direct device-to-device communication without requiring complex external SSL certificate handshakes.
