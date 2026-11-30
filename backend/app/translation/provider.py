"""Translation provider abstraction and registry."""

from abc import ABC, abstractmethod
from typing import Any

import structlog

logger = structlog.get_logger(__name__)

# Global provider instance
_translation_provider: "TranslationProvider | None" = None


class TranslationProvider(ABC):
    """Abstract base class for translation providers."""

    @abstractmethod
    async def translate(
        self,
        text: str,
        source_language: str,
        target_language: str,
    ) -> str:
        """Translate text from source to target language."""
        pass

    @property
    @abstractmethod
    def provider_name(self) -> str:
        """Return provider identifier (e.g., 'fake', 'google')."""
        pass


def get_translation_provider() -> TranslationProvider:
    """Get the configured translation provider instance."""
    global _translation_provider
    if _translation_provider is None:
        raise RuntimeError("Translation provider not initialized. Call init_translation_provider() first.")
    return _translation_provider


async def init_translation_provider(provider_name: str = "fake", **kwargs: Any) -> "TranslationProvider":
    """Initialize the translation provider."""
    global _translation_provider

    if provider_name == "fake":
        from app.translation.fake_provider import FakeTranslationProvider
        _translation_provider = FakeTranslationProvider(**kwargs)
    elif provider_name == "google":
        from app.translation.google_provider import GoogleTranslationProvider
        _translation_provider = GoogleTranslationProvider(**kwargs)
    else:
        raise ValueError(f"Unknown translation provider: {provider_name}")

    logger.info("translation_provider_initialized", provider=provider_name)
    assert _translation_provider is not None
    return _translation_provider


async def shutdown_translation_provider() -> None:
    """Shutdown the translation provider."""
    global _translation_provider
    if _translation_provider:
        logger.info("translation_provider_shutdown", provider=_translation_provider.provider_name)
        _translation_provider = None
