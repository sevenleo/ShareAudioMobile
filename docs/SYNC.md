# 📡 Connection and Synchronization Technical Guide (SYNC.md)

This document details the operation of connection, pairing, and disconnection between devices in **ShareAudioMobile**, as well as indicating how to locate and customize these parameters for future study or testing.

All network synchronization logic is centralized in **[`NetworkSyncManager.kt`](../app/src/main/java/com/sevenleo/shareaudiomobile/NetworkSyncManager.kt)**, while public `AudioMode` values (`balanced`, `fast`, `efficient`) are in **[`AudioMode.kt`](../app/src/main/java/com/sevenleo/shareaudiomobile/AudioMode.kt)**.

---

## 🛠️ 1. Parameter Locations in Code

To alter any synchronization or pairing parameter, modify the constants in **[`NetworkSyncManager.kt`](../app/src/main/java/com/sevenleo/shareaudiomobile/NetworkSyncManager.kt)**:

| Constant | Default Value | Description |
| :--- | :--- | :--- |
| `PORT` | `33777` | TCP port for streaming server and probe. |
| `PROBE_TIMEOUT_MS` | `3000` (3s) | Read timeout for initial probe (`/info`). |
| `CONNECTION_TIMEOUT_MS` | `5000` (5s) | Connection timeout for audio route (`/stream`). |
| `SERVER_DETECTION_DELAY_MS` | `150L` (150ms) | Silent client detection window on transmitter (Prevents NSO/Socket Tainting). |
| `STREAM_BUFFER_SIZE_OPUS` | `512` bytes | Network read buffer size for mobile Opus decoder. |
| `STREAM_BUFFER_SIZE_PCM` | `8192` bytes | Network read buffer size for PCM streams. |
| `SAL1_HEADER_SIZE` | `16` bytes | Byte size of custom `SAL1` binary header. |

---

## 📡 2. How Connection Works (Full Flow)

Protocol negotiation and pairing between devices occurs in 4 phases:

```
  RECEIVER (Mobile/Desktop)                     TRANSMITTER (Mobile/Desktop)
           │                                                │
           │ ─── 1. HTTP Probe: GET /info (Port 33777) ───> │
           │                                                │ (available() 150ms logic)
           │ <── 2. HTTP JSON Response (e.g., codec=pcm) ── │
           │                                                │
           │ ─── 3. Start Stream: GET /stream ────────────> │
           │                                                │ (Adds to active client list)
           │ <── 4. Continuous Transmission (PCM/Opus) ──── │
```

### Phase 1: Probe (Handshake)
The receiver initiates connection to port `33777` sending a simple header: `"GET /info HTTP/1.1\r\n\r\n"`.
- The Transmitter accepts the connection and waits up to **`SERVER_DETECTION_DELAY_MS`** (150ms) without socket timeout.
- Since data is received immediately (`"GET "`), the server classifies the client as HTTP.
- The transmitter responds with JSON metadata (`sampleRate`, `channels`, `codec`, `audioMode`, `bitrate`, `chunkSize`) and closes probe connection immediately.

### Phase 2: Local Audio Configuration
The receiver parses metadata from JSON:
- Instantiates and starts **`MediaCodec`** decoder if codec is `"opus"`, using `OpusHead` in `csd-0`, codec delay in `csd-1`, 80ms seek-preroll in `csd-2`, and 20ms monotonic frame timestamps.
- Instantiates hardware **`AudioTrack`** using helper method `NetworkSyncManager.createAudioTrack(...)`.
  - **Buffer Size:** `AudioTrack` buffer is allocated as `(minBufferSize * 2).coerceAtLeast(16384)`. This guarantees stability for physical Android audio drivers, preventing internal audio stack delays.

### Phase 3: Stream Connection
The receiver opens a second HTTP connection to `http://<IP>:33777/stream`:
- Transmitter accepts connection, writes HTTP response headers with cache control (`Cache-Control: no-cache, no-store...`), and registers socket in `activeClients`.
- Audio capture continuous streaming begins immediately to the receiver.

---

## 💾 3. Binary Header Details `SAL1`

For silent native clients (including Desktop in native C++ in a separate repository connected without HTTP requests), pairing uses direct binary header:
1. Transmitter accepts connection and, after 150ms of client silence, sends 16-byte `SAL1` binary header:
   * **Bytes 0-3:** Magic Bytes `"SAL1"`
   * **Byte 4:** Protocol Version (`1`)
   * **Byte 5:** Mode (`1 = balanced`, `2 = fast`, `3 = efficient`)
   * **Byte 6:** Codec (`1 = PCM`, `2 = Opus`)
   * **Byte 7:** Channels (`2` stereo)
   * **Byte 8:** Bytes per sample (`2` for 16-bit)
   * **Bytes 9-10:** Packet size (Big-Endian uint16: `2048` Balanced, `1024` Fast, `4096` Efficient/Opus)
   * **Byte 11:** Reserved (`0`)
   * **Bytes 12-15:** Sample rate (Big-Endian uint32, fixed at `48000`)
2. Receiver validates header with `NetworkSyncManager.validateSal1Header` and begins consuming native stream.

---

## 🚫 4. Disconnection & Cleanup Flow

In both HTTP and raw TCP socket connections, disconnection is detected by the receiver when stream stops or socket returns EOF (`-1` bytes read).

1. **Receiver (`AudioReceiverService.kt`):**
   - Stops network reads.
   - For Opus, drains `MediaCodec` until `INFO_TRY_AGAIN_LATER`, processes output format changes, and writes PCM to `AudioTrack` with full write loops.
   - Triggers physical cleanup (`cleanupAudio`): stops and releases `AudioTrack` and `MediaCodec` memory.
   - Updates UI state to `Connecting` and retries connection every 2 seconds.
2. **Transmitter (`AudioStreamingService.kt`):**
   - If socket write failure or drop occurs for an active client, transmitter catches I/O exception, removes client from `activeClients`, updates count, and safely closes client socket.

---

## ✅ 5. Effectively Implemented Contract

Current Android receiver always initiates probe sending `GET /info HTTP/1.1\r\n\r\n`. Thus, when communicating with the Android transmitter in this repository, normal negotiation is HTTP; the receiver's SAL1 branch exists for servers accepting silent connections and returning binary headers. On second connection, HTTP receiver calls `GET /stream`; on SAL1 connection, opens fresh socket, consumes 16 bytes, and reads audio stream.

### `/info` Fields

When transmitter is active, JSON response contains:

| Field | Type | Current Values |
| :--- | :--- | :--- |
| `status` | string | `streaming` |
| `connectedClients` | integer | Current count of registered clients |
| `sampleRate` | integer | `48000` |
| `channels` | integer | `2` |
| `codec` | string | `pcm` or `opus` |
| `audioMode` | string | `balanced`, `fast`, or `efficient` |
| `bitrate` | integer | `1536000` for PCM or `128000` for Opus |
| `chunkSize` | integer | `2048`, `1024`, or `4096` |

`chunkSize` is a mode description parameter. For Opus, stream is not divided by value like PCM: each packet is preceded by actual frame length in two Big-Endian bytes. For PCM, receiver must treat TCP as continuous stream and not assume each `read()` call corresponds to a complete chunk.

### Read Contract

- HTTP `/stream`: Consume binary body after headers; ignore `Content-Length` as stream is continuous.
- PCM: Group bytes to multiples of 4 (16-bit stereo sample = 4 bytes).
- Opus: Accumulate 2 length bytes and full frame payload; partial `read()` calls are normal.
- SAL1: Validate `SAL1`, version, codec, channels, bytes/sample, and sample rate before playback.
- All connections: Treat EOF and read/write errors as disconnection, release resources, and trigger client reconnect loop.

### Note on Buffers

`STREAM_BUFFER_SIZE_OPUS = 512` and `STREAM_BUFFER_SIZE_PCM = 8192` are receiver network read buffers, not audio frame sizes or `AudioTrack` buffer sizes. `AudioTrack` is created with `(getMinBufferSize * 2).coerceAtLeast(16384)`.
