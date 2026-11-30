# UniversalTranslator

A cross-platform live translation system: capture eligible device audio, auto-detect the spoken language, transcribe in real time, translate to the user's chosen language, and render synchronized subtitles.

## Architecture

```
UniversalTranslator/
├── apps/
│   ├── android/          # Kotlin + Jetpack Compose (primary: floating overlay)
│   └── ios/              # SwiftUI (microphone, ReplayKit, in-app)
├── backend/              # Python 3.12 + FastAPI + WebSocket
│   ├── app/              # API, auth, sessions, audio, speech, translation
│   ├── providers/        # SpeechProvider, TranslationProvider abstractions
│   └── tests/
├── infrastructure/       # Docker, deployment, monitoring
└── docs/                 # Architecture, API, database, development guides
```

## Current Status

See [STATUS.md](STATUS.md) for honest build state.

## Quick Start (Windows)

### Backend
```powershell
cd backend
py -3 -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
Copy-Item .env.example .env
# Edit .env with your settings
uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```
Test: http://127.0.0.1:8000/health

### Android
Open `apps/android` in Android Studio. Allow Gradle sync, then:
```powershell
cd apps/android
gradle assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`

### iOS
Requires macOS + Xcode. Open `apps/ios/UniversalTranslator.xcodeproj` (to be generated).

## Environment

- **Dev**: Windows 11, Android Studio, Python 3.12+
- **iOS Build**: macOS + Xcode (not available on this machine)
- **Cloud**: Google Cloud Speech-to-Text + Translation (optional; fake providers for dev)

## Product Name

Working name: `UniversalTranslator`  
Public brand candidate: `LINGUORA`

## Phases

| Phase | Focus | Gate |
|-------|-------|------|
| 0 | Baseline: repo builds, CI green | Green CI |
| 1 | Backend streaming pipeline | pytest + integration test |
| 2 | Android capture pipeline | Audio frames reach backend |
| 3 | Android subtitle overlay + UX | Milestone 1 works on device |
| 4 | Accounts, history, privacy | Auth + history working |
| 5 | iOS (SwiftUI) | Xcode project compiles |
| 6 | Hardening + release | Signed builds + monitoring |

## License

MIT (or your choice)