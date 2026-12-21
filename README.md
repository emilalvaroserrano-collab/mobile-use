# Nova Live

Nova Live is a native Android multimodal AI assistant built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Firebase AI Logic**. It unifies chat, real-time bidirectional voice (`gemini-4-live`), Google Search grounding (`gemini-helium`), low-latency chat (`gemini-3.5-flash-lite`), flagship multimodal reasoning (`gemini-4-hydrogen`), CameraX vision, MediaProjection screen sharing, persistent cloud sync (Firestore + Room cache), and 25 native Android tools.

## Key Capabilities

- **Modern Chat Workspace**: Streaming markdown replies, syntax-highlighted copyable code blocks, image gallery picker (zero-permission Photo Picker), camera capture, SAF document attachments, voice message recording, and clickable Search grounding source citations.
- **Real-Time Live Voice (`gemini-4-live`)**: Full-duplex audio streaming (`AudioRecord` with hardware AEC/NS/AGC + 24 kHz `AudioTrack` playback), reactive animated orb canvas, live captions, barge-in interruption, and session foreground service.
- **Camera Vision & Screen Sharing**: Live front/rear CameraX preview with configurable FPS/JPEG compression, plus native `MediaProjection` screen capture with change detection.
- **Modular Function Calling (25 Tools)**: Device status, battery, network, location, installed apps, app launcher, URL opener, grounded web search, notes, reminders, calendar intent, persistent memory, history search, clipboard, share sheet, flashlight, volume, and brightness control.
- **Cloud Sync & Auth**: Google Sign-In via Jetpack Credential Manager, multi-tenant zero-trust Firestore rules, and Room offline cache.
- **Floating Orb Overlay**: Optional draggable `WindowManager` bubble to jump back into Nova Live from any app.

## Security & Configuration

- Gemini requests authenticate automatically through **Firebase AI Logic + App Check** — no client-side `GEMINI_API_KEY` is required or embedded.
- Firestore uses the provisioned named database ID (`R.string.firestore_database_id`) with strict per-user isolation under `/users/{userId}/...`.
- Google Sign-In uses `R.string.default_web_client_id` generated from `app/google-services.json`.
