# ShareAudioLite - Desktop/Mobile Sync & Protocol Specification

This document provides a low-level, binary-accurate technical specification of the **ShareAudioLite** network protocol and pipeline contracts. It ensures 100% binary compatibility when implementing or syncing transmitters and receivers across **Android (Mobile)** and **Desktop (Windows/Linux/macOS)** platforms.

---

## 🎵 1. Audio Stream Core Format

Before any transport, compression, or framing occurs, the raw audio captured from the system mixer or sent to the playback device must match these strict parameters on both ends:

- **Sample Rate**: `48000` Hz (48 kHz)
- **Channels**: `2` (Stereo)
- **Sample Format**: Signed 16-bit PCM (`s16le` / Short)
- **Byte Order**: Little-Endian (low byte first for PCM samples)
- **Interleaving**: Interleaved layout (`Left` sample first, then `Right` sample):
  $$\text{Payload} = [L_0, R_0, L_1, R_1, \dots, L_n, R_n]$$
- **Frame Size**: $1 \text{ frame} = 2 \text{ channels} \times 2 \text{ bytes/sample} = 4 \text{ bytes}$.

---

## 📡 2. Connection Handshake Protocols

ShareAudioLite transmitters support two concurrent ways of connecting: **Native TCP Socket (`SAL1`)** and **HTTP/1.1 (`/info` + `/stream`)**. 

### 2.1. Native TCP Socket Handshake: The `SAL1` Stream Header

Every pure TCP connection starts with a **16-byte native header** sent by the Transmitter (Server) to the Receiver (Client) immediately upon connection (or after the Option C timeout of 150ms).

#### Header Byte Map

| Byte Offset | Field Name | Data Type | Hex Value / Range | Description |
| :--- | :--- | :--- | :--- | :--- |
| `0 - 3` | **Magic** | `char[4]` | `0x53 0x41 0x4C 0x31` | The ASCII string `"SAL1"` |
| `4` | **Version** | `uint8_t` | `0x01` | Protocol Version (currently `1`) |
| `5` | **Audio Mode** | `uint8_t` | `0x01` - `0x03` | `1` = Balanced, `2` = Ultrafast, `3` = Quality |
| `6` | **Codec** | `uint8_t` | `0x01` - `0x02` | `1` = Raw PCM (s16le), `2` = Opus |
| `7` | **Channels** | `uint8_t` | `0x02` | Number of channels (must be `2` / Stereo) |
| `8` | **Bytes/Sample**| `uint8_t` | `0x02` | Byte size of one sample (must be `2` for s16) |
| `9 - 10` | **Packet Size** | `uint16_t` | Variable (**Big-Endian**)| Size in bytes for PCM modes. Set to `0` for Quality Mode. |
| `11` | **Reserved** | `uint8_t` | `0x00` | Padding reserved for future use |
| `12 - 15` | **Sample Rate** | `uint32_t` | `0x00 0x00 0xBB 0x80` | Sample Rate (**Big-Endian**): Fixed at `48000` |

#### Handshake Rules
1. **Transmitter**: Must send this exact 16-byte header block immediately upon identifying a native connection.
2. **Receiver**: Must read exactly 16 bytes. If the magic bytes do not equal `"SAL1"`, or if the parameters (channels, sample rate, bytes per sample) do not match, the socket must be closed immediately.

---

### 2.2. HTTP/1.1 Handshake (`/info` + `/stream`)

This fallback handshake is primarily used by Web Browsers (HTML5 clients) and HTTP-capable desktop/mobile receivers.

#### A. Endpoint `GET /info` (Metadata Exchange)
Returns the server status and codec.
- **Headers**:
  ```http
  HTTP/1.1 200 OK
  Content-Type: application/json
  Connection: close
  ```
- **Response Payload (JSON)**:
  ```json
  {
    "status": "streaming",
    "connectedClients": 1,
    "sampleRate": 48000,
    "channels": 2,
    "codec": "opus",
    "bitrate": 128000,
    "chunkSize": 4096
  }
  ```
  *(O valor de `"codec"` deve ser `"opus"` ou `"pcm"`)*.

- **⚠️ CRITICAL OVERRIDE RULE FOR RECEIVERS**:
  If a receiver connects to `/info` and reads `"codec": "opus"`, **it must immediately override any chunk-size based defaults and set its decoding pipeline to Quality/Opus mode**. This is true even if `chunkSize` is reported as `4096` or any other typical PCM size. The `codec` parameter is the absolute source of truth.

#### B. Endpoint `GET /stream` (Continuous Stream Channel)
Serves the continuous binary audio payload.
- **Headers**:
  ```http
  HTTP/1.1 200 OK
  Content-Type: application/octet-stream
  Connection: keep-alive
  Cache-Control: no-cache, no-store, must-revalidate
  Pragma: no-cache
  Access-Control-Allow-Origin: *
  ```
  *Note*: **Do NOT use `Transfer-Encoding: chunked`**. The response must stream raw socket bytes directly to prevent clients from needing HTTP chunked-encoding parsers.

---

## ⚡ 3. Transmission Modes & Framing Specifications

The protocol operates in three distinct modes, representing different trade-offs of latency, bandwidth, and quality:

### 3.1. Balanced Mode (PCM Raw)
- **Audio Mode Header Value**: `0x01`
- **Codec Header Value / JSON `"codec"`**: `0x01` / `"pcm"`
- **Packet Size Header Value / JSON `"chunkSize"`**: `2048` (`0x08 0x00`)
- **Samples Per Packet**: $2048 \text{ bytes} \div 4 \text{ bytes/frame} = 512 \text{ frames}$ ($512 \text{ samples/channel}$)
- **Packet Duration**: $512 \div 48000 \text{ Hz} \approx 10.67\text{ ms}$
- **Transmission Model**: Continuous, uninterrupted stream of 2048-byte raw PCM blocks. There are no packet separators or delimiters. The receiver reads blocks of exactly 2048 bytes recursively.

### 3.2. Ultrafast Mode (PCM Raw, Ultra-Low Latency)
- **Audio Mode Header Value**: `0x02`
- **Codec Header Value / JSON `"codec"`**: `0x01` / `"pcm"`
- **Packet Size Header Value / JSON `"chunkSize"`**: `1024` (`0x04 0x00`)
- **Samples Per Packet**: $1024 \text{ bytes} \div 4 \text{ bytes/frame} = 256 \text{ frames}$ ($256 \text{ samples/channel}$)
- **Packet Duration**: $256 \div 48000 \text{ Hz} \approx 5.33\text{ ms}$
- **Transmission Model**: Continuous, uninterrupted stream of 1024-byte raw PCM blocks. The receiver reads blocks of exactly 1024 bytes recursively.

### 3.3. Quality Mode (Opus Compressed)
- **Audio Mode Header Value**: `0x03`
- **Codec Header Value / JSON `"codec"`**: `0x02` / `"opus"`
- **Packet Size Header Value / JSON `"chunkSize"`**: `0` (or `4096` in JSON)
- **Encoder Frame Size**: `960` samples/channel (20ms frame size).
- **PCM Bytes per Raw Frame**: $960 \text{ frames} \times 4 \text{ bytes/frame} = 3840 \text{ bytes}$.
- **Opus Bitrate**: `128000` bps (128 kbps), Constant Bitrate (CBR), VBR disabled.
- **🚫 CONFIG BUFFER DISCARD RULE (CRITICAL)**:
  Any buffer emitted by the encoder marked with the flag `BUFFER_FLAG_CODEC_CONFIG` (typically containing metadata like OpusHead, OpusTags, or CSD) **MUST be discarded immediately** and never sent over the network. The receiver expects *only* raw, decodable Opus audio packets. No Ogg headers, container wrappers, or metadata frames should be injected.
- **Framing Protocol**:
  Because Opus produces variable-length compressed payloads, each compressed packet is prefixed with a **2-byte Big-Endian unsigned integer** indicating the payload length.
  ```
  +--------------------------------+--------------------------------+
  |    Byte 0: Length High Byte    |     Byte 1: Length Low Byte    |
  +--------------------------------+--------------------------------+
  |                   Opus Payload Data (N Bytes)                   |
  |                              ...                               |
  +-----------------------------------------------------------------+
  ```
- **Receiver Decoding Steps**:
  1. Read exactly 2 bytes from the stream.
  2. Parse the bytes as a 16-bit Big-Endian integer representing $N$:
     $$N = (\text{byte}[0] \ll 8) \mid \text{byte}[1]$$
  3. Read exactly $N$ bytes representing the compressed Opus frame.
  4. Feed the $N$-byte frame directly into the Opus decoder (`libopus_decode` or `MediaCodec`), yielding exactly $3840$ bytes of raw PCM (960 stereo samples).

---

## 🔄 4. Multi-Platform Interoperability Flows

The server on port `8080` operates with **Option C (Automatic Connection Detection)**.

```
                     New Client Connected via TCP
                                   │
                      Wait for data up to 150ms
                                   │
          ┌─────────────────────────┴─────────────────────────┐
          ▼ (Data received < 150ms)                           ▼ (Timeout / No Data)
     First 4 bytes == "GET "?                            Assume Native Receiver
          │                                                   │
     ┌────┴───────────────┐                                   │
     ▼ Yes                ▼ No                                ▼
 Serve HTTP               Serve Native            Send 16-byte "SAL1" Header
 (/, /info, /stream)      Send SAL1 Header        Stream Raw Audio Payloads
                          Stream Raw Audio
```

### 4.1. Scenario 1: Mobile-to-Mobile (Direct App-to-App)
1. **Transmitter (Mobile 1)**: Starts the streaming service in the foreground and opens port `8080`.
2. **Receiver (Mobile 2)**: Connects to `<MOBILE_1_IP>:8080`.
3. **Handshake Flow**: 
   - Mobile 2 starts by making a fast HTTP query to `/info` to inspect the `"codec"` and status.
   - Mobile 2 then starts a connection to `/stream` to download the live stream.
   - If Mobile 2 receives a `SAL1` header instead (fallback), it automatically parses the binary header and configures its decoder accordingly.
4. **Playback**: Decodes and plays back audio with minimal latency.

### 4.2. Scenario 2: Mobile-to-Desktop (Mobile as Server, Desktop as Client)
1. **Mobile Server**: Broadcasts on port `8080`.
2. **Desktop Client**: Can choose to connect via:
   - **Silent Pure TCP**:
     - Connects and sends nothing.
     - Mobile server hits the 150ms Option C timeout, recognizes it as native, and sends:
       `53 41 4C 31 01 03 02 02 02 10 00 00 00 00 BB 80` (for Quality Mode)
     - Desktop reads the 16 bytes, verifies `"SAL1"`, configures its output device to 48kHz Stereo 16-bit, sets up `libopus`, and plays the stream.
   - **HTTP (`/info` + `/stream`)**:
     - Desktop queries `/info`, obtains JSON, inspects `codec == "opus"` (overriding `chunkSize == 4096`).
     - Desktop opens `/stream`, reads HTTP headers, and parses the stream payload frame-by-frame.

### 4.3. Scenario 3: Desktop-to-Mobile (Desktop as Server, Mobile as Client)
1. **Desktop Server**: Captures system loopback (e.g. WASAPI on Windows, PipeWire on Linux) at 48kHz Stereo 16-bit and opens port `8080`.
2. **Mobile Client**: Enters Desktop's IP on the app and connects.
3. **Handshake**:
   - Mobile client queries `/info` and connects to `/stream`.
   - Desktop Server responds with standard JSON and keep-alive stream headers, or sends `SAL1` if Mobile connects directly.
4. **Data Delivery**: Mobile receives the packets, decodes them, and plays them via the Android `AudioTrack` API.

---

## 🎛️ 5. Jitter Buffer & Underflow Tuning

To accommodate Wi-Fi jitter on local networks, both Mobile and Desktop receivers must use a thread-safe jitter buffer:
- **Balanced Mode**: Buffer size of 8 blocks ($\approx 85\text{ ms}$ latency).
- **Ultrafast Mode**: Buffer size of 8 blocks ($\approx 42\text{ ms}$ latency).
- **Quality Mode**: Buffer size of 4 decoded frames ($\approx 80\text{ ms}$ latency).
- **Underflow**: If the buffer runs empty, write **silent frames** (all zeros) to the sound card to avoid hardware click artifacts.
