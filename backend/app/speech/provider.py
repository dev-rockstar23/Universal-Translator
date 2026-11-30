"""Speech provider abstraction and registry."""

from abc import ABC, abstractmethod
from typing import Any

import structlog

logger = structlog.get_logger(__name__)

# Global provider instance
_speech_provider: "SpeechProvider | None" = None


class SpeechProvider(ABC):
    """Abstract base class for speech recognition providers."""

    @abstractmethod
    async def start_session(
        self,
        session_id: str,
        target_language: str,
        source_language: str | None,
        sample_rate: int,
    ) -> None:
        """Start a new speech recognition session."""
        pass

    @abstractmethod
    async def send_audio(self, audio_chunk: bytes, sequence: int, session_id: str | None = None) -> list[dict[str, Any]]:
        """Send audio chunk and return transcripts (may be empty list)."""
        pass

    @abstractmethod
    async def close_session(self, session_id: str) -> None:
        """Close the speech recognition session."""
        pass

    @property
    @abstractmethod
    def provider_name(self) -> str:
        """Return provider identifier (e.g., 'fake', 'google')."""
        pass


def get_speech_provider() -> SpeechProvider:
    """Get the configured speech provider instance."""
    global _speech_provider
    if _speech_provider is None:
        raise RuntimeError("Speech provider not initialized. Call init_speech_provider() first.")
    return _speech_provider


async def init_speech_provider(provider_name: str = "fake", **kwargs: Any) -> "SpeechProvider":
    """Initialize the speech provider."""
    global _speech_provider

    if provider_name == "fake":
        from app.speech.fake_provider import FakeSpeechProvider
        _speech_provider = FakeSpeechProvider(**kwargs)
    elif provider_name == "google":
        from app.speech.google_provider import GoogleSpeechProvider
        _speech_provider = GoogleSpeechProvider(**kwargs)
    else:
        raise ValueError(f"Unknown speech provider: {provider_name}")

    logger.info("speech_provider_initialized", provider=provider_name)
    assert _speech_provider is not None
    return _speech_provider


async def shutdown_speech_provider() -> None:
    """Shutdown the speech provider."""
    global _speech_provider
    if _speech_provider:
        logger.info("speech_provider_shutdown", provider=_speech_provider.provider_name)
        _speech_provider = None
