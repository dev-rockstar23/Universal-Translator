"""Subtitle engine for managing and emitting subtitle events."""

import asyncio
import uuid

import structlog
from fastapi import WebSocket

logger = structlog.get_logger(__name__)


class SubtitleEngine:
    """Manages subtitle state and emits events to WebSocket clients."""

    def __init__(
        self,
        session_id: uuid.UUID,
        websocket: WebSocket,
        target_language: str,
        max_buffer_size: int = 50,
    ):
        self.session_id = session_id
        self.websocket = websocket
        self.target_language = target_language
        self.max_buffer_size = max_buffer_size

        # State
        self._running = False
        self._language_locked = False
        self._current_language: str | None = None
        self._subtitle_buffer: list[dict] = []
        self._segment_counter = 0

    @property
    def language_locked(self) -> bool:
        return self._language_locked

    @property
    def current_language(self) -> str | None:
        return self._current_language

    def lock_language(self, language: str) -> None:
        """Lock the detected source language."""
        if not self._language_locked:
            self._current_language = language
            self._language_locked = True
            logger.info("subtitle_language_locked", session_id=str(self.session_id), language=language)

    async def start(self) -> None:
        """Start the subtitle engine."""
        self._running = True
        logger.info("subtitle_engine_started", session_id=str(self.session_id))

    async def stop(self) -> None:
        """Stop the subtitle engine."""
        self._running = False
        logger.info("subtitle_engine_stopped", session_id=str(self.session_id))

    async def emit(
        self,
        segment_id: str,
        original: str,
        translated: str,
        target_language: str,
        source_language: str,
        start_ms: int,
        end_ms: int,
        confidence: float,
        is_final: bool,
    ) -> int:
        """Emit a subtitle update event to the client. Returns the sequence number."""
        if not self._running:
            return 0

        self._segment_counter += 1
        sequence = self._segment_counter

        # Build subtitle event
        event = {
            "type": "subtitle.update",
            "session_id": str(self.session_id),
            "sequence": sequence,
            "segment_id": segment_id,
            "original_text": original,
            "translated_text": translated,
            "target_language": target_language,
            "source_language": source_language,
            "start_ms": start_ms,
            "end_ms": end_ms,
            "confidence": confidence,
            "is_final": is_final,
            "timestamp": int(asyncio.get_event_loop().time() * 1000),
        }

        # Add to buffer
        self._subtitle_buffer.append(event)
        if len(self._subtitle_buffer) > self.max_buffer_size:
            self._subtitle_buffer.pop(0)

        # Send to client
        try:
            await self.websocket.send_json(event)
        except Exception as e:
            logger.error("subtitle_emit_failed", session_id=str(self.session_id), error=str(e))
            raise

        return sequence

    def get_recent_subtitles(self, count: int = 10) -> list[dict]:
        """Get recent subtitle events for reconnection."""
        return self._subtitle_buffer[-count:]

    def get_subtitles_after_sequence(self, last_sequence: int) -> list[dict]:
        """Get subtitle events after a given sequence number for reconnection."""
        return [e for e in self._subtitle_buffer if e.get("sequence", 0) > last_sequence]

    def get_latest_sequence(self) -> int:
        """Get the latest sequence number."""
        return self._segment_counter
