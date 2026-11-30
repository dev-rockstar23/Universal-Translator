"""Google Cloud Translation provider (STUB - not implemented)."""

from typing import Any

import structlog

from app.translation.provider import TranslationProvider

logger = structlog.get_logger(__name__)


class GoogleTranslationProvider(TranslationProvider):
    """Google Cloud Translation provider.

    TODO: Implement using google-cloud-translate library.
    Requires: GOOGLE_APPLICATION_CREDENTIALS or credentials JSON in settings.
    """

    def __init__(self, **kwargs: Any):
        self._provider_name = "google"
        logger.warning("google_translation_provider_stub", message="GoogleTranslationProvider is a stub - not implemented")

    @property
    def provider_name(self) -> str:
        return self._provider_name

    async def translate(
        self,
        text: str,
        source_language: str,
        target_language: str,
    ) -> str:
        """Translate using Google Cloud Translation API."""
        raise NotImplementedError("GoogleTranslationProvider is not implemented. Use FakeTranslationProvider for development.")
