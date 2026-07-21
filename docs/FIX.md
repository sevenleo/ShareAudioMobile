# 🧰 Code Fix Task List (FIX.md)

This file was created during the requested documentation audit. The tasks below represent issues or risks observed in the implementation; no application code was modified in this audit pass. Each item includes the location, observed behavior, impact, and acceptance criteria for the implementation developer.

## High Priority

### [ ] FIX-001 — Make Web Client Independent of Internet Access

- **Location:** `app/src/main/java/com/sevenleo/shareaudiomobile/AudioStreamingService.kt`, `getReceiverHtml()` function, near lines 715–720.
- **Problem:** The HTML served over LAN loads Tailwind via `https://cdn.tailwindcss.com`, Inter via `fonts.googleapis.com`, and Material Symbols via Google Fonts. Audio streaming is fully local, but the page can lose styles, icons, or readability when the device has no internet connection.
- **Impact:** Contradicts the expectation of fully offline/local operation and the pending task in [`PLAN.md`](PLAN.md); also makes initial page load dependent on third-party CDNs.
- **Task:** Replace remote dependencies with bundled CSS/icons/fonts or lightweight native resources while preserving current UI layout and interactive states.
- **Acceptance Criteria:** Open `/` in a browser without external internet access; verify that layout, theme, icons, PCM/Opus connection, and status messages remain functional.

### [ ] FIX-002 — Do Not Block All Clients Due to a Slow Writer

- **Location:** `AudioStreamingService.kt`, `broadcastPacket()` and `broadcastPcmPacket()` functions.
- **Problem:** The `clientMutex` remains locked during `getOutputStream()`, `write()`, and `flush()` for each client. A slow or hung TCP client blocks transmission to all other receivers and can delay the main capture/encoder loop.
- **Impact:** Audio crackling, increased latency, and false server unresponsiveness across all receivers when only a single client experiences network degradation.
- **Task:** Decouple protected collection snapshotting/updates from socket network writes, or implement per-client queues with explicit drop policies and cleanup on error. The fix must maintain consistent client counts and close orphaned clients cleanly.
- **Acceptance Criteria:** Simulate a non-consuming client and confirm that other clients continue receiving audio within expected latency; verify that the slow client is disconnected without interrupting remaining clients.

## Medium Priority

### [ ] FIX-003 — Select and Announce the Correct LAN Network Interface

- **Location:** `AudioStreamingService.kt`, `getLocalIpAddress()` function.
- **Problem:** The function returns the first non-loopback IPv4 address found, ignoring interface priority across Wi-Fi, VPN interfaces, secondary Ethernet, hotspot, emulator, and other virtual interfaces. Only `10.0.2.*` is filtered out.
- **Impact:** The GUI, system notification, and QR code may announce an unreachable IP address even though the streaming server is active.
- **Task:** Implement deterministic network interface selection, preferring valid local Wi-Fi/LAN routes; handle multiple interface addresses and maintain explicit fallbacks when the platform does not expose expected interfaces.
- **Acceptance Criteria:** Test on devices with Wi-Fi + VPN active, hotspot mode, and multiple network adapters; the announced URL must be reachable by other devices on the selected LAN.

### [ ] FIX-004 — Make HTTP/SAL1 Detection Independent of `InputStream.available()`

- **Location:** `NetworkSyncManager.kt`, `detectClientProtocol()` function.
- **Problem:** The decision to read protocol prefix bytes relies on `available()`. This method does not reliably report arriving network bytes; across different socket implementations, it may return zero even when a blocking read would succeed.
- **Impact:** HTTP clients could be misclassified as native sockets or have their request prefixes truncated; native clients might wait for SAL1 without a clear read timeout policy.
- **Task:** Implement socket reads with proper read timeouts, or use a buffering/probing layer that preserves all read bytes while maintaining the 150 ms detection window and supporting partial headers.
- **Acceptance Criteria:** Test fragmented `GET ` requests (sent byte-by-byte), delayed requests, and silent native connections; protocol classification must be deterministic without losing prefix bytes.

### [ ] FIX-005 — Formalize Android Receiver SAL1 Negotiation Contract

- **Location:** `AudioReceiverService.kt`, initial probe in `startReceiver()`.
- **Problem:** The Android native receiver always sends `GET /info`. When talking to the current Android transmitter, it negotiates HTTP; the code path parsing `SAL1` is only executed if another server responds with SAL1 after probing or when interacting with compatible custom servers.
- **Impact:** Documentation might suggest a protocol symmetry that the code does not enforce, leaving Mobile-to-Mobile native socket compatibility without an explicit selection path.
- **Task:** Define and implement a unified contract: maintain HTTP probing while documenting SAL1 as an external fallback, or introduce a native probe/negotiation strategy that cleanly requests SAL1 without ambiguity. Preserve Desktop compatibility.
- **Acceptance Criteria:** Verify Android→Android, Android→Desktop, and Desktop→Android pairing via automated or manual tests, clearly identifying HTTP or SAL1 negotiation in each scenario.

### [ ] FIX-006 — Validate HTTP Routes by Exact Path Matching

- **Location:** `AudioStreamingService.kt`, `handleClientConnection()`.
- **Problem:** Using `path.startsWith("/stream")` matches invalid paths like `/stream-invalid` as valid stream routes. Furthermore, `/info` does not accept query strings, whereas `/` explicitly accepts `/?...`.
- **Impact:** Clients or security scanners requesting invalid paths could receive stream responses, complicating diagnostics and expanding unspecified behavior surface.
- **Task:** Normalize request paths and query parameters, strictly matching `/stream` and `/info` according to contract, and returning 404 HTTP status for undocumented variations.
- **Acceptance Criteria:** `/stream` works as expected; `/stream-invalid`, `/stream/extra`, and other uncontracted routes return 404; query string handling is documented and verified by tests.

## Low Priority / Validation

### [ ] FIX-007 — Add Contract Tests for Protocols and Lifecycle States

- **Location:** Test files in `app/src/test` and `app/src/androidTest`.
- **Problem:** Existing unit tests cover preferences and basic examples, but lack coverage for `/info` responses, Opus framing, SAL1 binary headers, TCP packet fragmentation, multi-client scaling, reconnection, and mode switching.
- **Impact:** Regressions between documentation, server implementation, and client parsers could recur without automated test failures.
- **Task:** Build a lightweight contract test suite covering SAL1 header construction/validation, standard values across all 3 audio modes, partial frame parsing, HTTP endpoint responses, lifecycle states (`Stopped/Starting/Streaming/Error`), and reconnection behavior.
- **Acceptance Criteria:** Tests fail if magic bytes, endianness, `/info` fields, frame sizes, or reconnection interval parameters are mutated.

### [ ] FIX-008 — Verify Hardware Opus Encoder/Decoder Support Per Device

- **Location:** `AudioStreamingService.kt` (encoder setup); `AudioReceiverService.kt` & `OpusCodecConfig.kt` (decoder setup).
- **Problem:** The pipeline relies on device `MediaCodec` support for Opus CSD and headerless frames. While errors are logged, hardware playback compatibility is not verified across all Android chipsets.
- **Impact:** Efficient mode may start but fail to output PCM audio on certain devices, leading to silent playback or delayed errors for users.
- **Task:** Validate on physical Android hardware, log codec capabilities, and display actionable UI error messages when Opus cannot be initialized, keeping Balanced/Fast as fallback options.
- **Acceptance Criteria:** Test Mobile-to-Mobile and Desktop-to-Mobile playback, verifying audible sound output, decoded frames, and clear user warnings on unsupported hardware.

### [ ] FIX-009 — Audit Web Player Buffer Queue and Memory Allocation

- **Location:** HTML/JavaScript in `getReceiverHtml()`, `readStream()`, and `playAudioBuffer()` functions.
- **Problem:** `readStream()` concatenates `Uint8Array` on every read chunk and schedules `AudioBufferSourceNode` instances without explicit upper bounds on node counts or latency growth.
- **Impact:** Under high throughput networks, buffer copy overhead may grow and excessive scheduled nodes could increase memory footprint and latency before `dropThreshold` discards data.
- **Task:** Profile runtime performance; if necessary, implement a bounded queue/buffer accumulator with memory limits aligned to the 3 streaming modes. Avoid algorithm changes without empirical regression data.
- **Acceptance Criteria:** Long-duration playback tests across all 3 modes maintain bounded memory and latency, with jitter recovery functioning without memory leaks.
