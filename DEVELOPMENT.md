# Development Guide

## Project Structure

- `core/auth/` — Jetpack Credential Manager Google Sign-In & sign-out lifecycle.
- `core/security/` — `configureAppCheck(context, intent)` wired in `MainActivity.onCreate()` before Compose UI.
- `core/database/` — Firestore models (`@Keep`, `@IgnoreExtraProperties`, `@DocumentId`), Room offline cache, `NovaRepository`, and structured JSON error logging.
- `core/settings/` — DataStore local device preferences (FPS, compression, audio DSP, tool toggles).
- `core/diagnostics/` — Live telemetry snapshot, latency rolling average, frame/audio counters, and exportable diagnostic report.
- `engine/ai/` — `NovaAiEngine` (`gemini-4-hydrogen` + `gemini-3.5-flash-lite` split-timeout failover, `gemini-helium` Search Grounding, multimodal inputs, chained function calling).
- `engine/live/` — `GeminiLiveSessionManager` (`gemini-4-live` bidirectional audio/video streaming, captions, barge-in interruption, tool calls).
- `engine/audio/` — `FullDuplexAudioEngine` (`AudioRecord` AEC/NS/AGC + `AudioTrack` 24kHz PCM + WAV recorder).
- `engine/vision/` — `CameraVisionEngine` (CameraX sampling, rotation, scaling, JPEG encoding).
- `engine/screen/` — `ScreenCaptureEngine` (`MediaProjection` + `VirtualDisplay` + `ImageReader` change detection).
- `engine/tools/` — `ToolRegistry` & `NativeToolExecutors` (25 Android API tools with timeout protection & audit logging).
- `services/` — `LiveSessionService` (`microphone|camera|mediaProjection`) & `FloatingOrbService`.
- `features/` — `auth`, `chat`, `live`, `history`, `tools`, `settings`, and adaptive `shell`.

## Testing Firestore Security Rules

```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

## Build Verification

```bash
./gradlew :app:compileDebugKotlin
```
