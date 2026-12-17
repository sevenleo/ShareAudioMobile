## 🎧 ShareAudio: Stream real-time audio across network!

| &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 📱 [ShareAudioMobile](https://github.com/sevenleo/ShareAudioMobile/) &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; | &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 💻 [ShareAudioPC](https://github.com/sevenleo/ShareAudioPC/) &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; |
| :---: | :---: |
| &nbsp;&nbsp;&nbsp;&nbsp; Android app for phone, tablet & TV &nbsp;&nbsp;&nbsp;&nbsp; | &nbsp;&nbsp;&nbsp;&nbsp; Desktop app with GUI & CLI tools &nbsp;&nbsp;&nbsp;&nbsp; |

---

# ShareAudioMobile
## (Developer Manual, Architecture, UI & Synchronization)

**ShareAudioMobile** is a high-performance Kotlin solution for Android designed to capture internal system audio (music, games, videos) and stream it in real time, with ultra-low latency, to any device (web browser or another native receiver application) connected to the same local Wi-Fi network.

This document unifies and consolidates the **Architecture Manual**, **UI/design decisions** previously incorporated in separate documentation, and the **Cross-Platform Synchronization Plan** with the Desktop client (C++20).

---

## Local Workspace

The mobile repository can be checked out into `ShareAudio/ShareAudioMobile/` alongside `ShareAudio/ShareAudioPC/`. Both projects retain independent Git repositories and can also be checked out separately. Run Mobile Git, Gradle, and build commands from the mobile repository root. See the [build guide](BUILD.md) for setup and validation.

## 🏛️ 1. Overall System Architecture

The ecosystem is based on a **Client-Server (Bidirectional)** model operating entirely locally, eliminating the need for external servers or internet connectivity.

The system is decoupled into three main asynchronously operating components:
1. **Android Host App (Server):** Captures the system loopback audio stream, packages blocks in real time, and serves them concurrently over TCP sockets.
2. **Web Receiver Client (Player):** A lightweight HTML5 interface consuming the high-frequency stream, dynamically decoding packets, and scheduling playback with an active clock drift control algorithm (jitter buffer).
3. **Android Native Receiver (Native Client):** A background service on Android (`AudioReceiverService`) that consumes raw TCP streams directly from the server, providing maximum resilience and stability.

### Audio & Network Dataflow Diagram:

```
[Internal System Audio]
          │ (Android Loopback API)
          ▼
[AudioRecord Capture] ────► [MediaCodec Opus Encoder (Efficient Mode)]
          │                                        │
          ▼ (Raw PCM)                              ▼ (Opus Packets)
 ┌────────────────────────────────────────────────────────┐
 │           ServerSocket (TCP Port 33777)                │
 └────────────────────────────────────────────────────────┘
          │ (Local Wi-Fi Network)         │ (Local Wi-Fi Network)
          ▼                               ▼
 ┌────────────────────────────────┐ ┌────────────────────────────────┐
 │     Web Receiver (HTML5)       │ │    Native Receiver (Android)   │
 │   - Web Audio API              │ │   - AudioReceiverService       │
 │   - WebCodecs AudioDecoder     │ │   - MediaCodec Decoder         │
 │   - Adaptive Jitter Buffer     │ │   - AudioTrack (Stream Mode)   │
 └────────────────────────────────┘ └────────────────────────────────┘
          │                               │
          ▼                               ▼
       Speakers                        Speakers
```

---

## ⚡ 2. Technical Specifications of Transmission Modes

The application offers **3 transmission modes** finely tuned to balance latency, bandwidth, and network resilience:

### 1. 🎨 Efficient Mode (Opus Codec)
* **Compression Technology:** Active encoding using the **Opus** codec via Android native `MediaCodec`.
* **Bitrate:** `128,000 bps` (128 kbps) Constant Bitrate (CBR).
* **Codec Complexity:** Configured at level `5` (optimal balance between quality, low latency, and minimal battery consumption).
* **Sample Rate & Channels:** 48,000 Hz, Stereo (2 channels), 16-bit Linear PCM.
* **Encoder Block Size:** `3840 bytes` of raw PCM (exactly 960 stereo samples, equivalent to 20ms of audio) accumulated continuously into the encoder.
* **Metadata Filter Rule (CRITICAL):** Signals carrying `BUFFER_FLAG_CODEC_CONFIG` containing headers such as `OpusHead`, `OpusTags`, or `CSD` are immediately filtered out at the source, ensuring only pure compressed audio frames are sent to receivers.
* **Network Structure:** Packet transmission over TCP composed of:
  $$\text{[2-Byte Big-Endian Header representing frame size]} + \text{[Compressed Opus Frame]}$$
* **Receiver Override Rule:** If the client encounters `"codec": "opus"` in JSON `/info`, it **must** ignore any chunk size values provided and force its decoding entirely to the Opus Efficient pipeline of 20ms framed packets.
* **Web Receiver Buffer:** ~15ms (total end-to-end latency of ~40ms).
* **Use Case:** High-fidelity music listening, movies, and streams where acoustic integrity and network stability are top priorities.

### 2. ⚖️ Balanced Mode (Direct PCM)
* **Technology:** Uncompressed digital audio transmission (signed 16-bit Linear PCM).
* **Sample Rate & Channels:** 48,000 Hz, Stereo (2 channels).
* **Capture Block Size (Chunk Size):** `2048 bytes` (~10.6ms of audio).
* **Network Structure:** Continuous headerless transmission of raw PCM byte stream directly across the TCP socket.
* **Web Receiver Buffer:** ~10ms (total end-to-end latency of ~20ms).
* **Use Case:** The ideal sweet spot. Provides noticeably lower latency without crackling or dropouts common in unstable streams.

### 3. ⚡ Fast Mode (Micro-Buffer Direct PCM)
* **Technology:** Raw Linear PCM without intermediate processing and micro-chunking of low-dimension buffers.
* **Sample Rate & Channels:** 48,000 Hz, Stereo (2 channels).
* **Capture Block Size (Chunk Size):** `1024 bytes` (~5.3ms of audio).
* **Network Structure:** Immediate transmission of 1024-byte PCM chunks as soon as they are read from hardware capture.
* **Web Receiver Buffer:** ~3ms (sub-10ms total end-to-end latency).
* **Use Case:** Competitive gaming and live audio monitoring. Requires an extremely stable Wi-Fi connection with strong signal (5 GHz recommended) to prevent pops caused by network jitter variations.

### Comparative Parameter Summary:

| Parameter / Mode | 🎨 Efficient Mode | ⚖️ Balanced Mode | ⚡ Fast Mode |
| :--- | :---: | :---: | :---: |
| **Codec Used** | Opus (Compressed) | PCM (Uncompressed) | PCM (Uncompressed) |
| **Sample Rate** | 48,000 Hz (Stereo) | 48,000 Hz (Stereo) | 48,000 Hz (Stereo) |
| **Bandwidth** | Low (~16 KB/s) | High (~192 KB/s) | High (~192 KB/s) |
| **Chunk Size** | Dynamic (Opus frames) | 2048 bytes (10.6ms) | 1024 bytes (5.3ms) |
| **Target Buffer (Web)** | ~15ms | ~10ms | ~3ms |
| **Max Tolerance** | 100ms | 45ms | 20ms |

---

## 🛠️ 3. Detailed Transmitter (Server) Operation

The transmitter is orchestrated by a persistent Android background service (`AudioStreamingService`), running as a **Foreground Service** of type `mediaProjection` to ensure the operating system does not kill the process under memory or power constraints.

### 1. System Audio Capture Pipeline
Audio is captured using the **AudioPlaybackCaptureConfiguration** API introduced in Android 10 (API 29+):
* The service requests access via `MediaProjectionManager`.
* Upon real-time user approval, it configures `AudioRecord` using a filter to capture standard media (`USAGE_MEDIA`), games (`USAGE_GAME`), and unknown channels (`USAGE_UNKNOWN`).
* Recording (`AudioRecord`) is initialized at 48,000 Hz, Stereo, 16-bit Linear PCM to avoid CPU resampling overhead.

### 2. Server Infrastructure & Socket Optimizations
The transmitter starts a native `ServerSocket` instance bound to default port **`33777`**:
* **`reuseAddress = true`**: Enabled to prevent port reuse conflicts during quick service restarts.
* **`tcpNoDelay = true`**: Disables Nagle's Algorithm. Ensures small audio packets (1024 bytes or Opus frames) are transmitted immediately by the network card, reducing latency to physical scale.
* **Extended Send Buffer**: Tuned to `65,536 bytes` (64KB) to avoid bottlenecks under heavy network throughput.

### 3. Hybrid Protocol Detection Algorithm (Option C)
To ensure bidirectional compatibility with HTTP clients (browsers) and silent native TCP sockets, the server executes the following triage algorithm when accepting connections:

```
                     New Client Connected via TCP
                                    │
                     Wait for data up to 150ms
                                    │
         ┌──────────────────────────┴──────────────────────────┐
         ▼ (Data received < 150ms)                             ▼ (Timeout / Silence)
     First 4 bytes == "GET "?                              Assume Native Client
          │                                                    │
     ┌────┴───────────────┐                                    │
     ▼ Yes                ▼ No                                 ▼
Treat as HTTP        Treat as Native                 Send "SAL1" Header (16B)
(Serve /, /info,     Send "SAL1" Header              Start Raw Audio Stream
 /stream)            Start Raw Stream
```

* **Peek Read (`PushbackInputStream`)**: The server performs a temporary read of the first 4 bytes without consuming them from the main stream buffer.
* If the initial bytes match `"GET "` (HTTP), the connection is handled as a standard Web request.
* If the **150ms** timeout expires or the data is non-HTTP, the server classifies the client as a **Native Receiver** (e.g., C++ Desktop client or another silent socket client), immediately sends the 16-byte `SAL1` binary header, and injects raw audio directly into the TCP channel. The current Android receiver begins with `GET /info` and thus negotiates HTTP with this transmitter; its SAL1 branch serves compatible native servers.

### 4. HTTP Server Responses & Headers
When a client connects via HTTP/1.1, the server returns specific response headers for each endpoint:

#### A. Stream Endpoint (`GET /stream`)
Delivers continuous binary streaming (PCM or framed Opus).
```http
HTTP/1.1 200 OK
Content-Type: application/octet-stream
Connection: keep-alive
Cache-Control: no-cache, no-store, must-revalidate
Pragma: no-cache
Access-Control-Allow-Origin: *
```

#### B. Metadata Endpoint (`GET /info`)
Provides server state and pipeline metrics in JSON format.
```http
HTTP/1.1 200 OK
Content-Type: application/json
Content-Length: <json_byte_length>
Access-Control-Allow-Origin: *
Connection: close
```
**Returned JSON Payload:**
```json
{
  "status": "streaming",
  "connectedClients": 1,
  "sampleRate": 48000,
  "channels": 2,
  "codec": "opus",
  "audioMode": "efficient",
  "bitrate": 128000,
  "chunkSize": 4096
}
```

#### C. Playback Web Page (`GET /`)
Serves the embedded HTML5 player page.
```http
HTTP/1.1 200 OK
Content-Type: text/html; charset=utf-8
Content-Length: <html_byte_length>
Access-Control-Allow-Origin: *
Connection: close
```

#### D. Invalid Routes (404 Not Found)
```http
HTTP/1.1 404 Not Found
Content-Length: 0
Connection: close
```

---

## 📐 4. Binary Protocol and `SAL1` Header (16 Bytes)

Whenever a native receiver (raw TCP) connects, the server transmits the following initial 16-byte header:

| Offset (Bytes) | Field | Data Type | Expected Value / Description |
| :--- | :--- | :--- | :--- |
| `0 - 3` | **Magic** | `char[4]` | `0x53 0x41 0x4C 0x31` (`"SAL1"`) |
| `4` | **Version** | `uint8_t` | `0x01` |
| `5` | **Audio Mode** | `uint8_t` | `1` = Balanced, `2` = Fast, `3` = Efficient |
| `6` | **Codec** | `uint8_t` | `1` = Linear PCM, `2` = Compressed Opus |
| `7` | **Channels** | `uint8_t` | `0x02` (Stereo) |
| `8` | **Bytes per Sample** | `uint8_t` | `0x02` (16-bit) |
| `9 - 10` | **Block Size** | `uint16_t` | **Big-Endian**. Byte size (`2048` Balanced, `1024` Fast, `4096` Efficient/Opus max packet size). |
| `11` | **Reserved** | `uint8_t` | `0x00` |
| `12 - 15` | **Sample Rate** | `uint32_t` | **Big-Endian**. Fixed at `48000` (`0x0000BB80`) |

Audio data follows immediately after the header. In Opus mode, each frame is prefixed by 2 Big-Endian bytes specifying frame size. In PCM mode, chunks are read continuously according to the block size defined in the header.

---

## 📡 5. Detailed Receiver (Client) Operation

The ShareAudioMobile application also functions as a high-performance native receiver on Android (`AudioReceiverService`) or via an HTML5 Web client.

### 1. Network Loopback Prevention (`isLocalIpAddress`)
To prevent users from connecting the receiver back to an active transmitter on the same local device (causing feedback squeal and CPU lockups), the app validates the entered IP address:
* The system scans local network interfaces (`java.net.NetworkInterface`) and rejects connections if target matches `localhost`, `127.0.0.1`, `::1`, or any active IP address of the device's own interfaces.

### 2. Native Client Connection & Handshake Flow
The native Android receiver (`AudioReceiverService`) follows four strict logical steps to establish the audio pipeline:

#### Step 1: Socket Probing
The client opens a temporary TCP socket to the server IP on port 33777. It sends a preliminary HTTP request `"GET /info HTTP/1.1\r\n\r\n"` with a short socket read timeout (`soTimeout`) of 3000ms.

#### Step 2: Response Parsing and Protocol Classification
The client reads the first 4 bytes returned from the socket:
* **If response starts with `HTTP` (`0x48 0x54 0x54 0x50`)**: The server runs standard HTTP Web mode. The client parses headers, reads the JSON body, and extracts `"codec"`. The final audio connection is established via HTTP `GET /stream`.
* **If response starts with `SAL1` (`0x53 0x41 0x4C 0x31`)**: The server is a direct C++/Android native socket. The client reads the 16-byte `SAL1` binary header and extracts codec from Offset 6 (`1` = PCM, `2` = Opus). The final connection is opened as a direct raw socket.

#### Step 3: Hardware and Audio Component Initialization
Based on protocol information, components are instantiated:
* **`AudioTrack`**: Initialized in streaming mode (`AudioTrack.MODE_STREAM`) configured for 48,000 Hz, Stereo, 16-bit Linear PCM decoding. Internal hardware buffer size is set to:
  $$\text{bufferSize} = \max(\text{AudioTrack.getMinBufferSize(...)} \times 2, 16384) \text{ bytes}$$
* **`MediaCodec` (Opus Decoder)**: If codec is Opus, receiver initializes native `"audio/opus"` decoder. Decoder CSD buffers are populated: **`csd-0`** with `OpusHead`, **`csd-1`** with nanosecond codec delay, and **`csd-2`** with 80ms seek-preroll. `csd-0` contains the 19-byte header:
  ```kotlin
  val csd0 = byteArrayOf(
      0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64, // "OpusHead"
      1,                                              // Version
      2,                                              // Channels (Stereo)
      0, 0,                                           // Pre-skip (0)
      0x80.toByte(), 0xbb.toByte(), 0, 0,             // Sample rate: 48000 Hz (0x0000BB80)
      0, 0,                                           // Output Gain (0)
      0                                               // Channel Mapping Family (0)
  )
  ```
  Each received Opus frame uses a monotonic 20ms timestamp (`0`, `20000`, `40000` microseconds...) before delivery to `MediaCodec`. The receiver drains the decoder until `INFO_TRY_AGAIN_LATER`, processes output format changes, and writes decoded PCM into `AudioTrack` with complete write loops.

#### Step 4: Continuous Stream Connection
* **In HTTP Mode**: Client opens an `HttpURLConnection` to `http://<IP>:33777/stream` with `Connection: keep-alive` active, acquiring `inputStream`.
* **In Native Socket Mode**: Client opens a raw TCP `Socket` to port 33777 with `tcpNoDelay = true` and `65536 bytes` receive buffer. It consumes and discards the first 16 bytes (`SAL1` header of new socket) and feeds the pipeline directly from `inputStream`.

---

### 3. Web Receiver (JavaScript & HTML5)
The Web player uses Web Audio API to render real-time audio with minimal latency:

#### A. Timing Algorithm & Adaptive Jitter Buffer
To prevent latency accumulation due to network jitter, the JavaScript player calculates real-time buffer scheduling:
* **`currentTime`**: Current audio hardware clock time (`audioContext.currentTime`).
* **`nextPlayTime`**: Scheduled future time for playing the next buffer.

**Synchronization Logic:**
1. If `nextPlayTime` is behind `currentTime`, buffer underrun (silence) occurred. Reset target:
   $$\text{nextPlayTime} = \text{currentTime} + \text{latencyTarget}$$
2. Buffer is scheduled using `source.start(nextPlayTime)`.
3. Next chunk timestamp increment:
   $$\text{nextPlayTime} = \text{nextPlayTime} + \text{buffer.duration}$$

**Catch-up Drop Logic:**
Before scheduling, Jitter Buffer checks whether latency exceeds safe tolerance for active mode:
$$\text{if } (\text{nextPlayTime} - \text{currentTime} > \text{dropThreshold})$$
If true, the audio buffer is **dropped immediately** (silently), bringing playback back to real time.

**Constant Values by Mode:**
* **🎨 Efficient Mode**: `latencyTarget = 15ms` (0.015s), `dropThreshold = 100ms` (0.100s).
* **⚖️ Balanced Mode**: `latencyTarget = 10ms` (0.010s), `dropThreshold = 45ms` (0.045s).
* **⚡ Fast Mode**: `latencyTarget = 3ms` (0.003s), `dropThreshold = 20ms` (0.020s).

#### B. WebCodecs Opus Decoding
In Efficient mode, the web page initializes browser native decoder (`AudioDecoder` from WebCodecs API) configured with the 19-byte initialization header (`opusHead` / `csd-0`). This offloads compressed Opus processing directly to OS hardware codecs without WebAssembly overhead.

#### C. Web Page Simplification & Layout Adjustments
The web receiver page was streamlined for focused single-screen view without scrolling:
- **Reduced Visual Elements**: Removed H1 hero banner and inner decorative ring from podcast illustration.
- **Removed Navigation Tabs**: Removed non-functional mobile view navigation tabs ("Receiver" and "Settings").
- **Footer Simplification**: Replaced copyright and privacy/help links with a single discrete "About" link pointing to project GitHub releases.
- **Viewport Height Alignment**: Configured stylesheet body min-height to `100dvh` to fit all viewports without scrolling.

---

## 🔒 6. Error Handling & Resilience

* **Continuous Reconnection Loop**: Upon Wi-Fi loss or server interruption, native receiver enters `Connecting` state, retrying every 2 seconds while keeping background notifications active.
* **Independent Lifecycle**:
  * Disconnecting or closing the receiver does **not** affect the transmitter.
  * Stopping the server causes the native client to wait in background reconnection loop until server reappears.
* **Orphaned Client Cleanup**: If a client drops network or closes browser abruptly, transmitter catches `IOException` during writes, cleans up stale connections, and continues streaming to remaining clients without interruption.

---

## 🎨 7. User Interface and Visual Design (Branding)

Both Android host app and Web client share modern design standards aligned with **Material Design 3 (M3)**:

### 1. Mobile App
* **Vector Soundwave Logo**: Adaptive vector icon representing a 7-bar equalizer (`ic_launcher_foreground.xml`).
* **App Visual Theme**: Logo features vertical linear gradient from neon-green (`#1DF09A`) to cyan-blue (`#00A3FF`). App interface supports slate-white light mode and obsidian/graphite dark mode with M3 semantic colors.
* **Layout Adjustments**:
  - **Start Screen**: Clean interface without obsolete copyright footers.
  - **Receiver Screen**: Optimized layout removing background playback warnings.
  - **Settings Screen**: Clean "About" section linking directly to GitHub releases.
* **Android TV Compatibility & Banner**:
  - Density-specific raster PNG assets (`ic_tv_banner.png`) provided in 16:9 aspect ratio with soundwave logo, `ShareAudioMobile` text, and dark gradient background (`#1A233D` to `#121826`).
  - Mobile launcher entry stays on `MainActivity` with `LAUNCHER`, while TV entry uses `activity-alias` (`.TvLauncherActivity`) with `LEANBACK_LAUNCHER`, `android:icon="@mipmap/ic_tv_icon"`, and `android:banner="@mipmap/ic_tv_banner"`.

### 2. Web Client Interface
* **Two-Column Responsive View**: Desktop view uses side-by-side layout presenting technical metrics alongside player controls without scrolling.
* **Theme Persistence**: Light and Dark theme selections persist in browser `localStorage`.
* **Recent Polishing**:
  - Removed "Balanced Latency PCM Active" success alert, keeping compatibility alerts hidden when operational.
  - Added high-contrast rule in dark mode (`dark:text-white`) for action buttons.
  - Display label updated from "Latency" to "Audio Mode", showing human-readable connection mode (`Fast`, `Balanced`, or `Efficient`).

---

## 📅 8. Cross-Platform Synchronization Plan (Desktop C++)

The Desktop codebase in **C++20** resides in a separate repository, but shares protocol contracts and `SAL1` header specifications. To ensure cross-platform parity between Android and Desktop (using asynchronous networking libraries such as **Asio**), development follows synchronized implementation phases:

### Implementation Schedule:

* **Phase A: Transmitter Layer (Server-Side)**
  * **Android**: 150ms detection window in Kotlin coroutine to differentiate HTTP requests starting with `"GET "` from native SAL1 socket connections.
  * **Desktop**: Socket detector in C++ server using async timers and basic HTTP routes to serve Web receiver.
* **Phase B: Receiver Layer (Client-Side)**
  * **Android**: If mobile receiver detects direct `SAL1` header, it bypasses HTTP parser and executes raw PCM/Opus decoding.
  * **Desktop**: Desktop client initiates TCP connection, parsing 16-byte `SAL1` binary header received from mobile server after 150ms.
* **Phase C: Opus Packet Validation**
  * Both sides filter `BUFFER_FLAG_CODEC_CONFIG` frames and adopt 20ms Opus frames with 2-byte Big-Endian length prefixes.
  * Android receiver uses centralized `OpusHead`, `csd-1`/`csd-2`, 20ms monotonic timestamps, and full `MediaCodec` drain loops before writing PCM to `AudioTrack`.

### Cross-Compatibility Test Matrix:

| Test Case | Transmitter (Server) | Receiver (Client) | Expected Behavior | Flow Type |
| :---: | :--- | :--- | :--- | :--- |
| **TC-01** | Android Mobile | Web Browser (Chrome/Safari) | Loads HTML5 web player over HTTP. Stable audio playback. | **HTTP** |
| **TC-02** | Android Mobile | Desktop Client (C++20) | 150ms detection timeout, sends `SAL1` header, starts raw TCP stream. | **Raw TCP / SAL1** |
| **TC-03** | Desktop Server (C++20) | Android Mobile Receiver | Mobile requests `/info`, C++ server responds via HTTP and streams audio. | **HTTP** |
| **TC-04** | Desktop Server (C++20) | Desktop Client (C++20) | Direct binary handshake and streaming established after 150ms timeout. | **Raw TCP / SAL1** |

---

## ✅ 9. Current Implementation Reference (GUI, CLI & Contracts)

This section summarizes present codebase implementation and contracts. Android app provides `Transmitter`, `Receiver`, and `Settings` screens via bottom navigation in portrait and `NavigationRail` in landscape.

### 9.1 Android GUI: Transmitter Flow

1. Main activity opens on `Transmitter` tab observing `AudioStreamingService` states: `Stopped`, `Starting`, `Streaming(ipAddress, url)`, or `Error(message)`.
2. Tapping `Start Streaming` requests `RECORD_AUDIO` and `POST_NOTIFICATIONS` (Android 13+). Upon permission grant, `MediaProjection` dialog opens.
3. Service starts capture after user approves projection. Capture is 48 kHz, stereo, 16-bit PCM for `MEDIA`, `GAME`, and `UNKNOWN`.
4. In `Streaming`, GUI displays local IP, base URL (`http://IP:33777`), connected client count, copy/share actions, and 320px QR Code. Tapping QR Code opens enlarged preview; `Back` dismisses it.
5. `Stop Streaming` sends `AudioStreamingService.ACTION_STOP`, shutting down clients, capture, codec, projection, and server, restoring state to `Stopped`.

### 9.2 Android GUI: Settings & Pipeline Restart

`Settings` features three selectable cards:

| Option | Persisted Value | Codec | Public `chunkSize` | Recommended Use |
| :--- | :--- | :--- | ---: | :--- |
| Efficient Mode | `efficient` | Opus | 4096 | Bandwidth saving and high-fidelity audio over stable LAN; 128 kbps. |
| Balanced Mode | `balanced` | 16-bit PCM | 2048 | Optimal balance between stability, bandwidth, and latency. |
| Fast Mode | `fast` | 16-bit PCM | 1024 | Lowest chunk size; requires robust Wi-Fi signal. |

Selected mode is stored in `SharedPreferences` file `app_settings` under key `AudioMode`. Missing/invalid values default to `efficient`. Changing modes while streaming sends `ACTION_RESTART_PIPELINE`, reusing saved `MediaProjection` permissions without prompt.

Light/Dark theme toggle persists key `DarkTheme`. `About` section opens project releases on GitHub.

### 9.3 Android GUI: Native Receiver

In `Receiver` screen, user inputs transmitter IP and taps `Connect & Listen`. Input validation rejects empty fields and prevents loopbacks to `localhost`, `127.0.0.1`, `::1`, or device local interfaces. Valid IPs save to `receiver_prefs` (`last_ip` and `recent_ips`).

Visual status reflects `AudioReceiverService`: `Stopped`, `Connecting`, `Connected(ipAddress, codec)`, and `Error(message)`. Upon connection, service handles foreground playback, negotiates `/info`, initializes `AudioTrack` and `MediaCodec` (for Opus), and auto-reconnects every 2 seconds on network drops. `Disconnect` sends `ACTION_STOP`.

### 9.4 Embedded Web Client

HTML receiver is generated by `AudioStreamingService.getReceiverHtml()` and served at `GET /`. Features theme toggle, status indicator, visualizer, `Connect Audio`/`Disconnect Audio` buttons, connection metrics, compatibility alert, and `About` link. Theme initializes from `localStorage.theme` or system preference.

Efficient mode uses `AudioDecoder`/WebCodecs with 2-byte Big-Endian framed Opus. Balanced and Fast process 4-byte aligned stereo 16-bit PCM. All modes run 48 kHz Web Audio with catch-up drop thresholds of 100ms, 45ms, and 20ms for Efficient, Balanced, and Fast.

The Web client references Tailwind CDN, Google Fonts, and Material Symbols; making styling fully offline remains a documented task in `PLAN.md`.

### 9.5 Build CLI (`build.bat`)

Run at project root:

```powershell
.\build.bat [release|debug]
.\build.bat --help
```

Defaults to `release`. Accepts `release` or `debug`. Script validates Java, uses root `gradlew.bat` or downloads local Gradle `9.3.1` to `.tools/gradle`, runs `:app:publishReleaseApks` or `:app:publishDebugApks`. These Gradle tasks copy final APKs to `CUSTOM_RELEASE_FOLDER` from the project-root `.env`, or `apks/` when unset. Relative paths are resolved from the project root; intermediate outputs remain under `app/build`.

Release builds output up to five ABI-split binaries: `ShareAudioMobile-universal.apk`, `ShareAudioMobile-arm64-v8a.apk`, `ShareAudioMobile-armeabi-v7a.apk`, `ShareAudioMobile-x86.apk`, and `ShareAudioMobile-x86_64.apk`. Debug builds output `-debug` binaries. The script moves APKs out of Gradle's output directory instead of retaining duplicate copies. Production signing reads `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD`, falling back to `debug.keystore` when unset.

### 9.6 Service Actions & Extras

| Component | Action | Extras | Effect |
| :--- | :--- | :--- | :--- |
| `AudioStreamingService` | `ACTION_START` | `EXTRA_RESULT_CODE`, `EXTRA_RESULT_DATA` | Starts foreground service, projection, capture, and server. |
| `AudioStreamingService` | `ACTION_STOP` | None | Stops full pipeline and disconnects clients. |
| `AudioStreamingService` | `ACTION_RESTART_PIPELINE` | None | Restarts pipeline using saved projection permissions. |
| `AudioReceiverService` | `ACTION_START` | `EXTRA_IP` | Initiates probe, negotiation, playback, and auto-reconnect. |
| `AudioReceiverService` | `ACTION_STOP` | None | Stops receiver service and frees audio/network resources. |

Internal app contracts only; public network interfaces operate on port `33777` via `/`, `/info`, `/stream`, or `SAL1`.

---

## 📘 10. Detailed GUI & Build CLI Reference

Detailed operational reference for GUI and CLI automation tools:

### 10.1 Android Interface Component Map

| Screen / Component | Primary Source | Responsibility |
| :--- | :--- | :--- |
| `MainActivity` | `app/src/main/java/.../MainActivity.kt` | Permissions, navigation, theme, service binding. |
| `TransmitterScreen` | `MainActivity.kt` | Start/stop capture, display status, IP, URL, clients, QR Code. |
| `ReceiverScreen` | `MainActivity.kt` | IP input, connect/disconnect, recent devices, LAN tips. |
| `SettingsScreen` | `MainActivity.kt` | Select Efficient, Balanced, or Fast mode; open About. |
| `BottomNavBar` | `MainActivity.kt` | Bottom navigation bar in portrait mode. |
| `NavigationRail` | `MainActivity.kt` | Side navigation rail in landscape and TV/remote control mode. |
| `AudioStreamingService` | `AudioStreamingService.kt` | Foreground capture and streaming server service. |
| `AudioReceiverService` | `AudioReceiverService.kt` | Foreground audio playback and receiver service. |

### 10.2 Navigation & Theme

Default tab is `Transmitter`. Modes switch between internal identifiers `transmitter`, `receiver`, and `settings`. Portrait view uses `Scaffold` combining `Header`, animated content, and `BottomNavBar`; landscape view uses `Row` combining `NavigationRail` and content.

Theme toggle stores boolean preference in `app_settings` under key `DarkTheme` (default `false`). UI recomposes immediately.

### 10.3 Transmitter Actions

#### Start
`Start Streaming` triggers execution sequence:
1. Requests `RECORD_AUDIO`.
2. Requests `POST_NOTIFICATIONS` (API 33+).
3. Requests `MediaProjection` permission.
4. On approval, starts `AudioStreamingService` in foreground with `ACTION_START`, `EXTRA_RESULT_CODE`, and `EXTRA_RESULT_DATA`.
5. Service binds `ServerSocket` to port `33777`, starts capture, and updates UI state to `Streaming`.

#### Streaming State
When `State.Streaming` is active:
- `IP ADDRESS`: IPv4 address selected by service.
- `STREAM URL`: Base URL `http://<ip>:33777`.
- `Clients Connected`: Active client count.
- Copy & Share actions for URL.
- Expandable 320px QR Code.

#### Stop
`Stop Streaming` sends `AudioStreamingService.ACTION_STOP`, closing `ServerSocket`, active clients, `AudioRecord`, `MediaCodec`, and `MediaProjection`. Foreground notification includes `Stop` action.

### 10.4 Settings Contract

Card selection saves `AudioMode` and triggers `ACTION_RESTART_PIPELINE` if streaming:

| Mode | `publicValue` | `codec` | `bitrate` | `chunkSize` | SAL1 Byte 5 | SAL1 Byte 6 |
| :--- | :--- | :--- | ---: | ---: | ---: | ---: |
| Efficient Mode | `efficient` | `opus` | 128000 | 4096 | 3 | 2 |
| Balanced Mode | `balanced` | `pcm` | 1536000 | 2048 | 1 | 1 |
| Fast Mode | `fast` | `pcm` | 1536000 | 1024 | 2 | 1 |

Nominal PCM bitrate: 48,000 samples/s × 2 channels × 2 bytes/sample × 8 bits = 1,536,000 bps. Efficient mode feeds Opus encoder with 3840-byte chunks (20ms stereo PCM) emitting 2-byte Big-Endian length-prefixed frames.

### 10.5 Receiver Parameters & Lifecycle

Field accepts target transmitter IP. Connect button validates against empty input and device loopbacks. Stored in `receiver_prefs`:

| Key | Contents |
| :--- | :--- |
| `last_ip` | Last saved IP, loaded on screen launch. |
| `recent_ips` | List of previously connected IPs. |

Receiver visual states:

| State | Display Text | Description |
| :--- | :--- | :--- |
| `Stopped` | Receiver Disconnected | No active background job. |
| `Connecting` | Connecting... | Socket probing or auto-reconnect attempt. |
| `Connected(ip, codec)` | Connected & Listening | Audio negotiated and playback active. |
| `Error(message)` | Connection Failed | Connection error displayed to user. |

### 10.6 Web Player Endpoints & Behavior

#### Endpoints

| Route | Method | Response |
| :--- | :--- | :--- |
| `/` or `/?...` | `GET` | Embedded player HTML page. |
| `/info` | `GET` | Server metadata & client count JSON; closes socket. |
| `/stream...` | `GET` | Continuous uncached binary stream; keeps socket open. |
| Any other | `GET` | `404 Not Found` with empty body. |

Web client features 7-bar equalizer visualizer, theme switcher, and WebCodecs Opus / raw PCM audio handlers.

### 10.7 Service Integration Extras

```text
AudioStreamingService.ACTION_START
  EXTRA_RESULT_CODE
  EXTRA_RESULT_DATA

AudioStreamingService.ACTION_STOP
AudioStreamingService.ACTION_RESTART_PIPELINE

AudioReceiverService.ACTION_START
  EXTRA_IP

AudioReceiverService.ACTION_STOP
```

Both services declared non-exported (`android:exported="false"`).

### 10.8 Build Automation

```powershell
.\build.bat                 # default release
.\build.bat release         # explicit release
.\build.bat debug           # debug build
.\build.bat --help         # display help
```

### 10.9 Validation & Verification Checklist

- [ ] Verify announced URL and QR Code URL reachability on LAN.
- [ ] Test all 3 audio modes on Chromium-compatible browser.
- [ ] Query `/info` before and during `/stream` to confirm `connectedClients`.
- [ ] Test native receiver under HTTP and native SAL1 socket servers.
- [ ] Verify auto-reconnection loop when server toggles off/on.
- [ ] Test `ACTION_RESTART_PIPELINE` mode switching with active clients.
- [ ] Validate release output binaries across targeted ABIs.
- [ ] Audit `docs/FIX.md` task entries.
