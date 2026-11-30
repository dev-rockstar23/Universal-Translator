# UniversalTranslator - Implementation Plan

## Project Root
`C:\Users\Amey\UniversalTranslator`

## Monorepo Structure
```
UniversalTranslator/
├── apps/
│   ├── android/          # Kotlin + Jetpack Compose (MVP target)
│   └── ios/              # SwiftUI (scaffold only, no Mac)
├── backend/              # Python 3.10+, FastAPI, WebSocket
│   ├── app/
│   │   ├── api/v1/       # REST + WebSocket endpoints
│   │   ├── auth/         # JWT authentication
│   │   ├── core/         # Config, database, Redis
│   │   ├── models/       # SQLAlchemy models
│   │   ├── speech/       # SpeechProvider + implementations
│   │   ├── translation/  # TranslationProvider + implementations
│   │   └── subtitles/    # SubtitleEngine
│   ├── tests/            # pytest + integration tests
│   ├── alembic/          # Migrations
│   ├── pyproject.toml
│   └── requirements.txt
├── infrastructure/       # Docker, K8s, Terraform
├── docs/
│   ├── architecture/
│   ├── api/
│   └── development/
├── CLAUDE.md
├── PLAN.md
├── STATUS.md
└── README.md
```

## Phase 0: Baseline (✅ Complete)
- [x] Monorepo structure
- [x] Backend: FastAPI, SQLAlchemy 2.0 async, SQLite, fake providers
- [x] WebSocket endpoint skeleton at `/v1/translation/sessions/{id}/stream`
- [x] 7 tests passing (health, auth, session CRUD)
- [x] Ruff + mypy clean
- [x] Dockerfile, docker-compose.yml

## Phase 1: Backend Streaming Pipeline (Current)
**Gate**: All integration tests pass with sample WAV file

### Tasks
1. [x] WebSocket integration tests (7 tests in `tests/test_streaming.py`) — **ALL 7 PASSED**
   - [x] `test_websocket_connect_with_valid_token` — PASSED
   - [x] `test_websocket_reject_invalid_token` — PASSED
   - [x] `test_websocket_audio_flow` — PASSED
   - [x] `test_websocket_audio_stop` — PASSED
   - [x] `test_websocket_pause_resume` — PASSED
   - [x] `test_websocket_sequence_numbers` — PASSED
   - [x] `test_websocket_with_wav_file` — PASSED

2. [x] Fixed `test_websocket_sequence_numbers` — added `audio.stop` to trigger connection close

3. [x] Add sample WAV file test (real audio → subtitle flow)
   - Created `tests/fixtures/sample.wav` (16kHz mono PCM16, ~3s tone/silence pattern)
   - Test end-to-end: WebSocket → audio frames → transcripts → translations → subtitles — **PASSED**

4. [x] Implement reconnection/resume support
   - Client sends `session_id` + `last_sequence` on reconnect
   - Server replays missed subtitle events from buffer via `session.replay` event
   - `SubtitleEngine.get_subtitles_after_sequence()` implemented in `app/subtitles/engine.py`
   - `SubtitleEngine.get_latest_sequence()` returns current sequence for `session.ready`

5. [x] Add backpressure handling
   - Track client processing lag via audio buffer size
   - Send `backpressure` warning if buffer exceeds `MAX_AUDIO_BUFFER_BYTES` (64000)
   - Drop oldest frames to prevent memory growth (keeps last chunk)

6. [x] Add rate limiting per session/IP
   - Max concurrent sessions per user: `MAX_CONCURRENT_SESSIONS_PER_USER` (3) — enforced on WebSocket connect
   - Max audio frames per second: `MAX_AUDIO_FRAMES_PER_SECOND` (50) with sliding window — enforced per frame

7. [x] Update STATUS.md with results — DONE

## Phase 2: Android Capture Pipeline
**Gate**: Non-silent frames reach backend on device

### Tasks
1. Gradle build files (root + app)
2. AndroidManifest.xml with permissions (RECORD_AUDIO, FOREGROUND_SERVICE, MEDIA_PROJECTION)
3. MainActivity + Jetpack Compose setup
4. Permission handling flow (runtime + MediaProjection)
5. Foreground service for audio capture
6. MediaProjection + AudioRecord pipeline (16kHz mono PCM16)
7. WebSocket client (OkHttp/Ktor) with binary frame + sequence support
8. Reconnection logic with exponential backoff
9. `gradle assembleDebug` produces working APK

## Phase 3: Android Overlay + UX
**Gate**: Milestone 1 works on real Android 10+ device

### Tasks
1. Floating overlay (WindowManager + TYPE_APPLICATION_OVERLAY)
2. Subtitle rendering (Compose in overlay)
3. Language indicator, connection status
4. Settings: target language, font size, position
5. Battery optimization handling
6. Test on physical device (Android 10+)

## Phase 4: Accounts, History, Privacy
**Gate**: Auth + history working end-to-end

### Tasks
1. User registration/login (email/password + OAuth)
2. JWT refresh tokens
3. Session history API (pagination, filtering)
4. Transcript/translation history per session
5. Data export (GDPR)
6. Delete account + data purge
7. Privacy policy page

## Phase 5: iOS (SwiftUI)
**Gate**: Xcode project compiles (IPA build requires Mac)

### Tasks
1. Scaffold Xcode project structure
2. SwiftUI app skeleton
3. AVAudioEngine capture (ReplayKit for system audio)
4. WebSocket client (URLSessionWebSocketTask)
5. Subtitle overlay (SwiftUI)
6. **Note**: Cannot verify on this machine — Mac required

## Phase 6: Hardening + Release
**Gate**: Signed builds + monitoring

### Tasks
1. OpenTelemetry instrumentation (traces, metrics, logs)
2. Prometheus/Grafana dashboards
3. Sentry error tracking
4. Load testing (locust/k6)
5. Android signed AAB (Play Store)
6. iOS signed IPA (TestFlight) — requires Mac
7. Release automation (GitHub Actions)

---

## Phase 1: COMPLETE ✅
All 14 tests pass, linting and type checking clean. Gate passed: integration tests pass with sample WAV file.

## Current Focus: Phase 2 - Android Capture Pipeline
- Gradle build files (root + app)
- AndroidManifest.xml with permissions
- MainActivity + Jetpack Compose setup
- Permission handling (MICROPHONE, FOREGROUND_SERVICE_MEDIA_PROJECTION)
- Foreground service with MediaProjection
- AudioRecord pipeline → WebSocket client
- Floating overlay (WindowManager)