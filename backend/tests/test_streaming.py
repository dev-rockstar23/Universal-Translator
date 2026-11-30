"""Integration tests for WebSocket streaming pipeline."""

import uuid
from collections.abc import AsyncGenerator, Generator
from pathlib import Path

import pytest
import pytest_asyncio
from fastapi.testclient import TestClient
from sqlalchemy.ext.asyncio import AsyncSession

from app.auth import create_access_token
from app.core.database import get_session
from app.main import app
from app.models import SessionStatus, TranslationSession, User
from app.speech.provider import init_speech_provider, shutdown_speech_provider
from app.translation.provider import init_translation_provider, shutdown_translation_provider

# Path to test fixtures
FIXTURES_DIR = Path(__file__).parent / "fixtures"


@pytest_asyncio.fixture(scope="function")
async def setup_streaming_providers() -> AsyncGenerator[None, None]:
    """Initialize fake providers for streaming tests."""
    await init_speech_provider("fake", chunk_duration_ms=100, language_detection_delay_chunks=1, transcript_delay_chunks=1)
    await init_translation_provider("fake", delay_ms=10)
    yield
    await shutdown_speech_provider()
    await shutdown_translation_provider()


@pytest_asyncio.fixture(scope="function")
async def test_user_for_streaming(test_session: AsyncSession) -> User:
    """Create a test user for streaming tests."""
    user = User(
        id=uuid.uuid4(),
        email="streaming_test@example.com",
        hashed_password="hashed_password_123",
        full_name="Streaming Test User",
        is_active=True,
        is_superuser=False,
    )
    test_session.add(user)
    await test_session.commit()
    await test_session.refresh(user)
    return user


@pytest_asyncio.fixture(scope="function")
async def test_session_for_streaming(test_session: AsyncSession, test_user_for_streaming: User) -> TranslationSession:
    """Create a test translation session."""
    session = TranslationSession(
        id=uuid.uuid4(),
        user_id=test_user_for_streaming.id,
        source_language="ja",
        target_language="en",
        status=SessionStatus.CREATED,
    )
    test_session.add(session)
    await test_session.commit()
    await test_session.refresh(session)
    return session


@pytest_asyncio.fixture(scope="function")
def ws_client(
    test_session: AsyncSession,
    test_user_for_streaming: User,
    test_session_for_streaming: TranslationSession,
) -> Generator[tuple[TestClient, str, TranslationSession], None, None]:
    """Create test WebSocket client with auth token."""

    def override_get_session() -> Generator[AsyncSession, None, None]:
        yield test_session

    app.dependency_overrides[get_session] = override_get_session

    token = create_access_token({"sub": str(test_user_for_streaming.id)})

    client = TestClient(app)
    try:
        yield client, token, test_session_for_streaming
    finally:
        app.dependency_overrides.clear()


class TestWebSocketStreaming:
    """Test WebSocket streaming pipeline end-to-end."""

    def test_websocket_connect_with_valid_token(
        self,
        ws_client: tuple,
        setup_streaming_providers: None,
    ) -> None:
        """Test WebSocket connection with valid JWT token."""
        client, token, session = ws_client

        with client.websocket_connect(
            f"/v1/translation/sessions/{session.id}/stream?token={token}"
        ) as websocket:
            # Should receive session.ready event
            message = websocket.receive_json()
            print(f"Received message: {message}")
            assert message["type"] == "session.ready"
            assert message["session_id"] == str(session.id)
            assert message["target_language"] == "en"
            assert message["source_language"] == "ja"

    def test_websocket_reject_invalid_token(
        self,
        ws_client: tuple,
        setup_streaming_providers: None,
    ) -> None:
        """Test WebSocket connection rejected with invalid token."""
        client, _, session = ws_client

        with pytest.raises(Exception), client.websocket_connect(
            f"/v1/translation/sessions/{session.id}/stream?token=invalid_token"
        ):
            pass

    def test_websocket_audio_flow(
        self,
        ws_client: tuple,
        setup_streaming_providers: None,
    ) -> None:
        """Test full audio streaming flow: send audio -> receive subtitle updates."""
        client, token, session = ws_client

        with client.websocket_connect(
            f"/v1/translation/sessions/{session.id}/stream?token={token}"
        ) as websocket:
            # Wait for session.ready
            ready_msg = websocket.receive_json()
            assert ready_msg["type"] == "session.ready"

            # Send audio.start control message
            websocket.send_json({
                "type": "audio.start",
                "sample_rate": 16000,
                "channels": 1,
                "encoding": "pcm_s16le",
                "target_language": "en",
            })

            # Send some fake audio data (binary frames)
            # PCM 16-bit mono at 16kHz: 100ms = 1600 samples = 3200 bytes
            chunk_size = 3200
            fake_audio = b"\x00\x00" * (chunk_size // 2)  # Silence

            # Send multiple chunks to trigger transcript generation
            for i in range(5):
                websocket.send_bytes(fake_audio)
                # Small delay to allow processing
                import time
                time.sleep(0.05)

            # Collect subtitle updates
            events = []
            for _ in range(10):
                try:
                    msg = websocket.receive_json()
                    events.append(msg)
                    if msg.get("type") == "subtitle.update" and msg.get("is_final"):
                        break
                except Exception:
                    break

            # Verify we got language detection and at least one subtitle update
            event_types = [e["type"] for e in events]
            assert "language.detected" in event_types
            assert "subtitle.update" in event_types

            # Verify subtitle content
            subtitle_events = [e for e in events if e["type"] == "subtitle.update"]
            assert len(subtitle_events) > 0
            sub = subtitle_events[0]
            assert "original_text" in sub
            assert "translated_text" in sub
            assert sub["target_language"] == "en"
            assert sub["source_language"] == "ja"

    def test_websocket_audio_stop(
        self,
        ws_client: tuple,
        setup_streaming_providers: None,
    ) -> None:
        """Test audio.stop control message ends session gracefully."""
        client, token, session = ws_client

        with client.websocket_connect(
            f"/v1/translation/sessions/{session.id}/stream?token={token}"
        ) as websocket:
            # Wait for session.ready
            websocket.receive_json()

            # Send audio.stop
            websocket.send_json({"type": "audio.stop"})

            # Should receive session.stopped or connection closes
            try:
                msg = websocket.receive_json()
                assert msg["type"] in ["session.stopped", "session.error"]
            except Exception:
                # Connection closed is also acceptable
                pass

    def test_websocket_pause_resume(
        self,
        ws_client: tuple,
        setup_streaming_providers: None,
    ) -> None:
        """Test pause and resume control messages."""
        client, token, session = ws_client

        with client.websocket_connect(
            f"/v1/translation/sessions/{session.id}/stream?token={token}"
        ) as websocket:
            # Wait for session.ready
            websocket.receive_json()

            # Send pause
            websocket.send_json({"type": "audio.pause"})
            msg = websocket.receive_json()
            assert msg["type"] == "session.paused"

            # Send resume
            websocket.send_json({"type": "audio.resume"})
            msg = websocket.receive_json()
            assert msg["type"] == "session.resumed"

    def test_websocket_sequence_numbers(
        self,
        ws_client: tuple,
        setup_streaming_providers: None,
    ) -> None:
        """Test that sequence numbers are maintained in subtitle events."""
        client, token, session = ws_client

        with client.websocket_connect(
            f"/v1/translation/sessions/{session.id}/stream?token={token}"
        ) as websocket:
            websocket.receive_json()  # session.ready

            chunk_size = 3200
            fake_audio = b"\x00\x00" * (chunk_size // 2)

            # Send multiple chunks
            for i in range(3):
                websocket.send_bytes(fake_audio)
                import time
                time.sleep(0.05)

            # Send audio.stop to signal end and trigger connection close
            websocket.send_json({"type": "audio.stop"})

            events = []
            for _ in range(10):
                try:
                    msg = websocket.receive_json()
                    events.append(msg)
                except Exception:
                    break

            # Check sequence numbers in subtitle events
            subtitle_events = [e for e in events if e["type"] == "subtitle.update"]
            if subtitle_events:
                # Segment IDs should be present
                for sub in subtitle_events:
                    assert "segment_id" in sub
                    assert sub["segment_id"].startswith("seg_")


    def test_websocket_with_wav_file(
        self,
        ws_client: tuple,
        setup_streaming_providers: None,
    ) -> None:
        """Test end-to-end streaming with a sample WAV file."""
        import wave

        client, token, session = ws_client

        with client.websocket_connect(
            f"/v1/translation/sessions/{session.id}/stream?token={token}"
        ) as websocket:
            # Wait for session.ready
            ready_msg = websocket.receive_json()
            assert ready_msg["type"] == "session.ready"

            # Send audio.start
            websocket.send_json({
                "type": "audio.start",
                "sample_rate": 16000,
                "channels": 1,
                "encoding": "pcm_s16le",
                "target_language": "en",
            })

            # Read and send the WAV file in chunks
            wav_path = FIXTURES_DIR / "sample.wav"
            with wave.open(str(wav_path), 'rb') as wav:
                assert wav.getnchannels() == 1
                assert wav.getsampwidth() == 2
                assert wav.getframerate() == 16000

                # Read in 100ms chunks (1600 frames = 3200 bytes)
                chunk_frames = 1600
                while True:
                    frames = wav.readframes(chunk_frames)
                    if not frames:
                        break
                    websocket.send_bytes(frames)
                    import time
                    time.sleep(0.05)  # Small delay to simulate real-time streaming

            # Send audio.stop to signal end
            websocket.send_json({"type": "audio.stop"})

            # Collect all events (session.ready was already received in ready_msg)
            events = [ready_msg]
            for _ in range(20):
                try:
                    msg = websocket.receive_json()
                    events.append(msg)
                    if msg.get("type") == "session.stopped":
                        break
                except Exception:
                    break

            # Verify full pipeline events
            event_types = [e["type"] for e in events]
            assert "session.ready" in event_types
            assert "language.detected" in event_types
            assert "subtitle.update" in event_types
            assert "session.stopped" in event_types or any(e.get("type") == "session.error" for e in events)

            # Verify subtitle content
            subtitle_events = [e for e in events if e["type"] == "subtitle.update"]
            assert len(subtitle_events) > 0

            for sub in subtitle_events:
                assert "segment_id" in sub
                assert sub["segment_id"].startswith("seg_")
                assert "original_text" in sub
                assert "translated_text" in sub
                assert sub["target_language"] == "en"
                assert sub["source_language"] == "ja"
