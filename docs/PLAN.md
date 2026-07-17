# Project Pending Work

This file is the canonical pending-work register for ShareAudioMobile.

- [ ] Remove external dependencies from the embedded web receiver page: Tailwind CDN, Google Fonts, and Material Symbols. The receiver page should work fully over local LAN without internet access.
- [ ] Add integration and resilience tests for native streaming and receiver reconnection behavior.
- [ ] Validate Efficient Opus playback on a real Android mobile receiver with Desktop-to-Mobile and Mobile-to-Mobile streams before considering the receiver fix complete.

## Documentation audit follow-up

- [ ] Review and prioritize the implementation tasks in [`FIX.md`](FIX.md); this documentation pass did not modify application code.
- [ ] Keep the current GUI/CLI reference in [`README.md`](README.md), section 10, synchronized with `MainActivity.kt`, both foreground services and `build.bat`.
