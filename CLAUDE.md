# CLAUDE.md - UniversalTranslator Project Instructions

## Project Context
Building a Universal Live Translation Platform: capture audio → detect language → transcribe → translate → display subtitles.
- Working name: UniversalTranslator
- Public brand candidate: LINGUORA
- Target: Android (full floating overlay) + iOS (adapted) + shared FastAPI backend

## Development Rules

### Honesty Rules (Non-Negotiable)
1. **Never claim something works unless you ran it and saw it work.** Distinguish: compiles | unit-tested | run on emulator | run on real device.
2. **Never mock a feature and present it as real.** Stubs must be labeled `TODO/STUB` in code and listed in STATUS.md.
3. **Never promise universal audio capture.** Android: only eligible apps with user consent; DRM/protected content may be silent. iOS: no general system-wide capture or floating overlay. Surface this clearly in UI.
4. **Latency targets (1-3s) are goals to measure, not guarantees.** Log real numbers.
5. **If unsure about API behavior, check official docs or state uncertainty.** Do not guess version numbers or method names.

### Architecture Boundaries
- **Capture separate from translation.** Clients only capture/format/stream audio and render subtitle events. All ASR/LID/translation logic lives in backend behind provider interfaces.
- **Monorepo**: apps/android, apps/ios, backend, infrastructure, docs.
- **Backend**: Python 3.12, FastAPI, WebSocket, PostgreSQL + SQLAlchemy + Alembic, Redis, JWT, Docker, pytest, ruff, mypy.
- **Providers**: SpeechProvider (start_session, send_audio, receive_transcripts, close_session) and TranslationProvider (translate). Google Cloud first; Fake providers for tests/offline.
- **Audio format**: PCM 16-bit LE, mono, 16 kHz, 100-250ms binary frames with sequence numbers.
- **Language ID**: Use provider auto-detect + confidence-based locking (1-3s window). Document limits.
- **Translate stable segments only.** Keep sentence context and timestamps. No per-fragment translation requests.
- **No cloud credentials in APK/IPA.** Backend-only secrets via env/secret manager.

### WebSocket Protocol
```
WS /v1/translation/sessions/{id}/stream (JWT-authorized)
Client -> Server: {"type":"audio.start","sample_rate":16000,"channels":1,"encoding":"pcm_s16le","target_language":"en"} + binary frames + {"type":"audio.stop"}
Server -> Client: session.ready, language.detected, subtitle.update, usage.updated, session.paused/resumed/error/stopped
```
Requirements: sequence numbers, backpressure, reconnect/resume, no duplicate events, idle cleanup, rate limiting.

## Phases & Gates

| Phase | Focus | Gate (must pass before next) |
|-------|-------|------------------------------|
| 0 | Baseline: builds, CI green | Green CI locally; list fixes |
| 1 | Backend streaming pipeline | pytest + integration test with sample WAV |
| 2 | Android capture pipeline | Non-silent frames reach backend on device |
| 3 | Android overlay + UX | Milestone 1 works on real Android 10+ device |
| 4 | Accounts, history, privacy | Auth + history working |
| 5 | iOS (SwiftUI) | Xcode project compiles (IPA build requires Mac) |
| 6 | Hardening + release | Signed builds + monitoring |

## Engineering Standards
- Small focused commits, one concern per change. Plan before >5 file changes.
- Tests alongside code: pytest (unit + WS integration), JUnit/Compose (Android), XCTest (iOS).
- Type hints everywhere (Python); ruff + mypy clean. Kotlin: ktlint/detekt if configured.
- Config via .env.example (kept current). No secrets in git.
- Structured logging with session_id correlation. Never log audio/transcript at INFO.
- Keep docs current: architecture, api, database, development, README.
- Update STATUS.md at end of every task: changed, verified, remaining, known limitations.

## Environment
- Dev: Windows 11, PowerShell, Android Studio. Python 3.12+.
- Mac/Xcode: **NOT AVAILABLE** on this machine.
- Google Cloud: **NOT SET UP** - build against Fake providers first.
- Budget: Balanced. Prefer modular backend over microservices. Warn before paid services.

## How to Respond Each Turn
1. State what you're doing and why (2-4 lines).
2. Do it.
3. Run verification and paste real output summary.
4. Update STATUS.md.
5. List open risks/questions. Ask only when blocked; otherwise choose sensible default and note it.

## Key Files to Maintain
- STATUS.md - honest build state checklist
- PLAN.md - phased plan with gates
- docs/architecture/ - technical decisions
- docs/development/ - setup guides
- backend/.env.example - config template
- apps/android/.env.example (if needed)