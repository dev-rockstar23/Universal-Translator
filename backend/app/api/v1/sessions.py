"""Translation session management and WebSocket streaming."""

import json
import uuid
from datetime import datetime, timezone
from typing import Any

from fastapi import APIRouter, Depends, HTTPException, Query, WebSocket, WebSocketDisconnect
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.auth import get_current_user
from app.core.config import settings
from app.core.database import get_session, get_session_sync
from app.models.session import (
    SessionStatus,
    TranscriptSegment,
    TranslatedSegment,
    TranslationSession,
)
from app.models.user import User

router = APIRouter()


# Pydantic models
class SessionCreate(BaseModel):
    target_language: str = Field(default="en", min_length=2, max_length=10)
    source_language: str | None = Field(default=None, min_length=2, max_length=10)  # None = auto-detect


class SessionResponse(BaseModel):
    id: uuid.UUID
    user_id: uuid.UUID
    source_language: str | None
    target_language: str
    status: str
    started_at: datetime | None
    ended_at: datetime | None
    audio_seconds: float
    characters_translated: int

    model_config = ConfigDict(from_attributes=True)


class SessionHistoryResponse(BaseModel):
    sessions: list[SessionResponse]
    total: int
    page: int
    page_size: int


@router.post("", response_model=SessionResponse, status_code=201)
async def create_session(
    session_data: SessionCreate,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_session),
) -> TranslationSession:
    """Create a new translation session."""
    session = TranslationSession(
        user_id=current_user.id,
        source_language=session_data.source_language,
        target_language=session_data.target_language,
        status=SessionStatus.CREATED,
    )
    db.add(session)
    await db.commit()
    await db.refresh(session)
    return session


@router.get("", response_model=SessionHistoryResponse)
async def list_sessions(
    page: int = Query(1, ge=1),
    page_size: int = Query(20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_session),
) -> SessionHistoryResponse:
    """List user's translation sessions with pagination."""
    # Count total
    count_result = await db.execute(
        select(func.count(TranslationSession.id)).where(TranslationSession.user_id == current_user.id)
    )
    total = count_result.scalar() or 0

    # Get sessions
    offset = (page - 1) * page_size
    result = await db.execute(
        select(TranslationSession)
        .where(TranslationSession.user_id == current_user.id)
        .order_by(TranslationSession.started_at.desc())
        .offset(offset)
        .limit(page_size)
    )
    sessions = result.scalars().all()

    return SessionHistoryResponse(
        sessions=[SessionResponse.model_validate(s) for s in sessions],
        total=total,
        page=page,
        page_size=page_size,
    )


@router.get("/{session_id}", response_model=SessionResponse)
async def get_session_detail(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_session),
) -> TranslationSession:
    """Get session details."""
    result = await db.execute(
        select(TranslationSession)
        .where(TranslationSession.id == session_id, TranslationSession.user_id == current_user.id)
    )
    session = result.scalar_one_or_none()
    if not session:
        raise HTTPException(status_code=404, detail="Session not found")
    return session


@router.post("/{session_id}/stop", response_model=SessionResponse)
async def stop_session(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_session),
) -> TranslationSession:
    """Stop an active translation session."""
    result = await db.execute(
        select(TranslationSession)
        .where(TranslationSession.id == session_id, TranslationSession.user_id == current_user.id)
    )
    session = result.scalar_one_or_none()
    if not session:
        raise HTTPException(status_code=404, detail="Session not found")

    if session.status not in [SessionStatus.CREATED, SessionStatus.ACTIVE, SessionStatus.PAUSED]:
        raise HTTPException(status_code=400, detail=f"Cannot stop session in status: {session.status}")

    session.status = SessionStatus.STOPPED
    session.ended_at = datetime.now(timezone.utc)
    await db.commit()
    await db.refresh(session)
    return session


@router.get("/{session_id}/history")
async def get_session_history(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_session),
) -> dict[str, Any]:
    """Get transcript and translation history for a session."""
    # Verify session ownership
    result = await db.execute(
        select(TranslationSession)
        .where(TranslationSession.id == session_id, TranslationSession.user_id == current_user.id)
    )
    session = result.scalar_one_or_none()
    if not session:
        raise HTTPException(status_code=404, detail="Session not found")

    # Get transcript segments with translations
    transcript_result = await db.execute(
        select(TranscriptSegment)
        .where(TranscriptSegment.session_id == session_id)
        .order_by(TranscriptSegment.start_ms)
    )
    transcripts = transcript_result.scalars().all()

    # Get translations for each transcript
    history = []
    for t in transcripts:
        trans_result = await db.execute(
            select(TranslatedSegment).where(TranslatedSegment.transcript_id == t.id)
        )
        translations = trans_result.scalars().all()
        history.append({
            "segment_id": str(t.id),
            "source_text": t.text,
            "source_language": t.language,
            "start_ms": t.start_ms,
            "end_ms": t.end_ms,
            "confidence": t.confidence,
            "is_final": t.is_final,
            "translations": [
                {
                    "target_language": tr.target_language,
                    "translated_text": tr.translated_text,
                }
                for tr in translations
            ],
        })

    return {"session_id": str(session_id), "history": history}


# WebSocket endpoint
@router.websocket("/{session_id}/stream")
async def websocket_stream(
    websocket: WebSocket,
    session_id: uuid.UUID,
    token: str = Query(...),
    last_sequence: int | None = Query(default=None, alias="last_sequence"),
    db: AsyncSession = Depends(get_session),
) -> None:
    """WebSocket endpoint for real-time audio streaming and subtitle events.

    Supports reconnection with `last_sequence` parameter to replay missed events.
    """
    import structlog

    from app.auth import get_current_user_ws
    from app.speech.provider import get_speech_provider
    from app.subtitles.engine import SubtitleEngine
    from app.translation.provider import get_translation_provider
    logger = structlog.get_logger(__name__)

    logger.info("websocket_token_received", token=token[:50] if token else "None", token_type=type(token).__name__)

    logger.info("websocket_got_session", session_id=str(session_id), last_sequence=last_sequence)
    # Authenticate via token
    try:
        user = await get_current_user_ws(token, db=db)
        logger.info("websocket_authenticated", user_id=str(user.id))
    except Exception as e:
        logger.error("websocket_auth_failed", error=str(e))
        await websocket.close(code=4001, reason="Authentication failed")
        return

    # Verify session ownership using the injected db session (respects test dependency override)
    result = await db.execute(
        select(TranslationSession)
        .where(TranslationSession.id == session_id, TranslationSession.user_id == user.id)
    )
    session = result.scalar_one_or_none()
    if not session:
        await websocket.close(code=4004, reason="Session not found")
        return

    if session.status not in [SessionStatus.CREATED, SessionStatus.ACTIVE]:
        await websocket.close(code=4002, reason=f"Session not active: {session.status}")
        return

    # Check concurrent sessions limit (rate limiting per user)
    active_sessions_result = await db.execute(
        select(func.count(TranslationSession.id))
        .where(TranslationSession.user_id == user.id)
        .where(TranslationSession.status.in_([SessionStatus.CREATED, SessionStatus.ACTIVE, SessionStatus.PAUSED]))
    )
    active_count = active_sessions_result.scalar() or 0
    if active_count > settings.MAX_CONCURRENT_SESSIONS_PER_USER:
        await websocket.close(code=4003, reason=f"Max concurrent sessions ({settings.MAX_CONCURRENT_SESSIONS_PER_USER}) reached")
        return

    # Update session status
    session.status = SessionStatus.ACTIVE
    session.started_at = session.started_at or datetime.now(timezone.utc)
    await db.commit()

    # Accept connection
    await websocket.accept()

    # Initialize providers
    speech_provider = get_speech_provider()
    translation_provider = get_translation_provider()
    subtitle_engine = SubtitleEngine(session_id, websocket, session.target_language)

    # Rate limiting: track frames per second
    frame_timestamps: list[datetime] = []
    MAX_FRAMES_PER_SECOND = settings.MAX_AUDIO_FRAMES_PER_SECOND

    try:
        # Start speech recognition session
        await speech_provider.start_session(
            session_id=str(session_id),
            target_language=session.target_language,
            source_language=session.source_language,
            sample_rate=settings.AUDIO_SAMPLE_RATE,
        )

        # Handle reconnection: replay missed events
        if last_sequence is not None and last_sequence > 0:
            missed_events = subtitle_engine.get_subtitles_after_sequence(last_sequence)
            if missed_events:
                await websocket.send_json({
                    "type": "session.replay",
                    "session_id": str(session_id),
                    "last_sequence": last_sequence,
                    "events": missed_events,
                })
                logger.info("websocket_replay_sent", session_id=str(session_id), count=len(missed_events), last_sequence=last_sequence)

        # Send ready event
        await websocket.send_json({
            "type": "session.ready",
            "session_id": str(session_id),
            "target_language": session.target_language,
            "source_language": session.source_language or "auto",
            "current_sequence": subtitle_engine.get_latest_sequence(),
        })

        # Start subtitle engine
        await subtitle_engine.start()

        # Main loop
        audio_buffer = bytearray()
        sequence = 0
        last_activity = datetime.now(timezone.utc)

        while True:
            # Check idle timeout
            if (datetime.now(timezone.utc) - last_activity).total_seconds() > settings.IDLE_TIMEOUT_SECONDS:
                await websocket.send_json({"type": "session.error", "code": "IDLE_TIMEOUT", "message": "Session idle timeout"})
                break

            try:
                # Receive message (text or binary)
                message = await websocket.receive()

                if "bytes" in message:
                    # Binary audio frame - rate limiting
                    now = datetime.now(timezone.utc)
                    frame_timestamps.append(now)
                    # Keep only last second of timestamps
                    frame_timestamps = [ts for ts in frame_timestamps if (now - ts).total_seconds() < 1.0]

                    if len(frame_timestamps) > MAX_FRAMES_PER_SECOND:
                        await websocket.send_json({
                            "type": "session.error",
                            "code": "RATE_LIMIT_EXCEEDED",
                            "message": f"Max {MAX_FRAMES_PER_SECOND} audio frames per second allowed"
                        })
                        continue

                    # Binary audio frame
                    audio_data = message["bytes"]
                    if len(audio_data) > settings.MAX_FRAME_SIZE_BYTES:
                        await websocket.send_json({"type": "session.error", "code": "FRAME_TOO_LARGE", "message": f"Frame exceeds {settings.MAX_FRAME_SIZE_BYTES} bytes"})
                        continue

                    audio_buffer.extend(audio_data)
                    sequence += 1
                    last_activity = datetime.now(timezone.utc)

                    # Backpressure: check if client is lagging (buffer growing)
                    if len(audio_buffer) > settings.MAX_AUDIO_BUFFER_BYTES:
                        await websocket.send_json({
                            "type": "backpressure",
                            "code": "BUFFER_FULL",
                            "message": "Audio buffer full, dropping frames",
                            "buffered_ms": int(len(audio_buffer) / (settings.AUDIO_SAMPLE_RATE * settings.AUDIO_CHANNELS * 2) * 1000),
                        })
                        # Drop oldest frames to make room
                        chunk_size = settings.AUDIO_SAMPLE_RATE * settings.AUDIO_CHANNELS * 2 * settings.CHUNK_DURATION_MS // 1000
                        audio_buffer = audio_buffer[-chunk_size:]

                    # Process when we have enough data (chunk duration)
                    chunk_size = settings.AUDIO_SAMPLE_RATE * settings.AUDIO_CHANNELS * 2 * settings.CHUNK_DURATION_MS // 1000  # 16-bit = 2 bytes
                    if len(audio_buffer) >= chunk_size:
                        chunk = bytes(audio_buffer[:chunk_size])
                        audio_buffer = audio_buffer[chunk_size:]

                        # Send to speech provider
                        transcripts = await speech_provider.send_audio(chunk, sequence, str(session_id))

                        # Process transcripts
                        for transcript in transcripts:
                            if transcript.get("is_final") or transcript.get("stability", 0) > 0.8:
                                # Translate stable segments
                                translated = await translation_provider.translate(
                                    transcript["text"],
                                    transcript.get("language", session.source_language or "auto"),
                                    session.target_language,
                                )

                                # Emit subtitle event
                                await subtitle_engine.emit(
                                    segment_id=f"seg_{sequence}",
                                    original=transcript["text"],
                                    translated=translated,
                                    target_language=session.target_language,
                                    source_language=transcript.get("language", "unknown"),
                                    start_ms=transcript.get("start_ms", 0),
                                    end_ms=transcript.get("end_ms", 0),
                                    confidence=transcript.get("confidence", 0),
                                    is_final=transcript.get("is_final", False),
                                )

                            # Emit language detection if available
                            if "language" in transcript and not subtitle_engine.language_locked:
                                await websocket.send_json({
                                    "type": "language.detected",
                                    "language": transcript["language"],
                                    "confidence": transcript.get("language_confidence", 0),
                                })
                                subtitle_engine.lock_language(transcript["language"])

                elif "text" in message:
                    # Text control message
                    data = json.loads(message["text"])
                    msg_type = data.get("type")

                    if msg_type == "audio.start":
                        # Already handled by session creation
                        pass
                    elif msg_type == "audio.stop":
                        await websocket.send_json({"type": "session.stopped"})
                        break
                    elif msg_type == "audio.pause":
                        db = await get_session_sync()
                        try:
                            result = await db.execute(
                                select(TranslationSession).where(TranslationSession.id == session_id)
                            )
                            session_db = result.scalar_one_or_none()
                            if session_db:
                                session_db.status = SessionStatus.PAUSED
                                await db.commit()
                        finally:
                            await db.close()
                        await websocket.send_json({"type": "session.paused"})
                    elif msg_type == "audio.resume":
                        db = await get_session_sync()
                        try:
                            result = await db.execute(
                                select(TranslationSession).where(TranslationSession.id == session_id)
                            )
                            session_db = result.scalar_one_or_none()
                            if session_db:
                                session_db.status = SessionStatus.ACTIVE
                                await db.commit()
                        finally:
                            await db.close()
                        await websocket.send_json({"type": "session.resumed"})

            except WebSocketDisconnect:
                break
            except Exception as e:
                import structlog
                logger = structlog.get_logger(__name__)
                logger.error("websocket_error", session_id=str(session_id), error=str(e))
                await websocket.send_json({"type": "session.error", "code": "INTERNAL_ERROR", "message": str(e)})
                break

    finally:
        # Cleanup
        await speech_provider.close_session(str(session_id))
        await subtitle_engine.stop()

        db = await get_session_sync()
        try:
            result = await db.execute(
                select(TranslationSession).where(TranslationSession.id == session_id)
            )
            session = result.scalar_one_or_none()
            if session and session.status == SessionStatus.ACTIVE:
                session.status = SessionStatus.STOPPED
                session.ended_at = datetime.now(timezone.utc)
                await db.commit()
        finally:
            await db.close()

        await websocket.close()
