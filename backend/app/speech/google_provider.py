"""Google Cloud Speech-to-Text provider (STUB - not implemented)."""

from typing import Any

import structlog

from app.speech.provider import SpeechProvider

logger = structlog.get_logger(__name__)


class GoogleSpeechProvider(SpeechProvider):
    """Google Cloud Speech-to-Text provider.

    TODO: Implement using google-cloud-speech library.
    Requires: GOOGLE_APPLICATION_CREDENTIALS or credentials JSON in settings.
    """

    def __init__(self, **kwargs: Any):
        self._provider_name = "google"
        self._sessions: dict[str, Any] = {}
        logger.warning("google_speech_provider_stub", message="GoogleSpeechProvider is a stub - not implemented")

    @property
    def provider_name(self) -> str:
        return self._provider_name

    async def start_session(
        self,
        session_id: str,
        target_language: str,
        source_language: str | None,
        sample_rate: int,
    ) -> None:
        """Start a Google Speech streaming recognition session."""
        raise NotImplementedError("GoogleSpeechProvider is not implemented. Use FakeSpeechProvider for development.")

    async def send_audio(self, audio_chunk: bytes, sequence: int, session_id: str | None = None) -> list[dict[str, Any]]:
        """Send audio to Google Speech API."""
        raise NotImplementedError("GoogleSpeechProvider is not implemented. Use FakeSpeechProvider for development.")

    async def close_session(self, session_id: str) -> None:
        """Close Google Speech session."""
        raise NotImplementedError("GoogleSpeechProvider is not implemented. Use FakeSpeechProvider for development.")
