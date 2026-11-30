"""Fake speech provider for development and testing."""

import random
from typing import Any

import structlog

from app.speech.provider import SpeechProvider

logger = structlog.get_logger(__name__)


# Sample Japanese sentences for testing
JAPANESE_SAMPLES = [
    "こんにちは、元気ですか？",
    "今日は良い天気ですね。",
    "日本語を勉強しています。",
    "このレストランは美味しいです。",
    "電車が遅れています。",
    "明日は休日です。",
    "コーヒーを飲みましょう。",
    "映画を見に行きます。",
    "新しい仕事を始めました。",
    "友達と会う約束があります。",
]

ENGLISH_SAMPLES = [
    "Hello, how are you?",
    "The weather is nice today.",
    "I am studying Japanese.",
    "This restaurant is delicious.",
    "The train is delayed.",
    "Tomorrow is a holiday.",
    "Let's drink coffee.",
    "I'm going to see a movie.",
    "I started a new job.",
    "I have plans to meet a friend.",
]

KOREAN_SAMPLES = [
    "안녕하세요, 잘 지내세요?",
    "오늘 날씨가 좋네요.",
    "한국어를 공부하고 있어요.",
    "이 식당은 맛있어요.",
    "기차가 늦어요.",
    "내일은 휴일이에요.",
    "커피를 마실까요?",
    "영화를 보러 가요.",
    "새 직장을 시작했어요.",
    "친구랑 만날 약속이 있어요.",
]

CHINESE_SAMPLES = [
    "你好，最近怎么样？",
    "今天天气真好。",
    "我在学习中文。",
    "这家餐厅很好吃。",
    "火车晚点了。",
    "明天是假期。",
    "我们喝咖啡吧。",
    "我要去看电影。",
    "我开始了新工作。",
    "我有约会见朋友。",
]


LANGUAGE_SAMPLES = {
    "ja": JAPANESE_SAMPLES,
    "en": ENGLISH_SAMPLES,
    "ko": KOREAN_SAMPLES,
    "zh": CHINESE_SAMPLES,
    "zh-CN": CHINESE_SAMPLES,
    "zh-TW": CHINESE_SAMPLES,
}


class FakeSpeechProvider(SpeechProvider):
    """Fake speech provider that returns predetermined transcripts for testing."""

    def __init__(
        self,
        chunk_duration_ms: int = 500,
        language_detection_delay_chunks: int = 2,
        transcript_delay_chunks: int = 3,
        error_rate: float = 0.0,
    ):
        self.chunk_duration_ms = chunk_duration_ms
        self.language_detection_delay_chunks = language_detection_delay_chunks
        self.transcript_delay_chunks = transcript_delay_chunks
        self.error_rate = error_rate
        self._sessions: dict[str, dict] = {}
        self._sequence = 0

    @property
    def provider_name(self) -> str:
        return "fake"

    async def start_session(
        self,
        session_id: str,
        target_language: str,
        source_language: str | None,
        sample_rate: int,
    ) -> None:
        """Initialize a fake session."""
        logger.info("fake_speech_start_session", session_id=session_id, target_language=target_language)
        self._sessions[session_id] = {
            "target_language": target_language,
            "source_language": source_language or "auto",
            "sample_rate": sample_rate,
            "chunk_count": 0,
            "language_detected": False,
            "language": source_language or "ja",  # Default to Japanese for demo
            "transcript_index": 0,
        }

    async def send_audio(self, audio_chunk: bytes, sequence: int, session_id: str | None = None) -> list[dict[str, Any]]:
        """Process audio chunk and return fake transcripts."""
        # Simulate occasional errors
        if self.error_rate > 0 and random.random() < self.error_rate:
            raise Exception("Simulated speech provider error")

        # Find session by session_id if provided, otherwise use the only active session
        session = None
        if session_id and session_id in self._sessions:
            session = self._sessions[session_id]
        elif len(self._sessions) == 1:
            session = next(iter(self._sessions.values()))

        if not session:
            return []

        session["chunk_count"] += 1
        transcripts = []

        # Language detection after delay
        if not session["language_detected"] and session["chunk_count"] >= self.language_detection_delay_chunks:
            session["language_detected"] = True
            transcripts.append({
                "text": "",
                "language": session["language"],
                "language_confidence": 0.95,
                "start_ms": 0,
                "end_ms": self.chunk_duration_ms * session["chunk_count"],
                "confidence": 0.95,
                "is_final": False,
                "stability": 1.0,
                "sequence": sequence,
            })

        # Generate transcript after delay
        if session["chunk_count"] >= self.transcript_delay_chunks:
            samples = LANGUAGE_SAMPLES.get(session["language"], ENGLISH_SAMPLES)
            if session["transcript_index"] < len(samples):
                text = samples[session["transcript_index"]]
                session["transcript_index"] += 1

                start_ms = self.chunk_duration_ms * (session["chunk_count"] - self.transcript_delay_chunks)
                end_ms = start_ms + self.chunk_duration_ms

                transcripts.append({
                    "text": text,
                    "language": session["language"],
                    "start_ms": start_ms,
                    "end_ms": end_ms,
                    "confidence": random.uniform(0.85, 0.99),
                    "is_final": True,
                    "stability": 1.0,
                    "sequence": sequence,
                })

                # Simulate stable but not final sometimes
                if random.random() < 0.3:
                    transcripts[-1]["is_final"] = False
                    transcripts[-1]["stability"] = 0.9

        return transcripts

    async def close_session(self, session_id: str) -> None:
        """Close the session."""
        logger.info("fake_speech_close_session", session_id=session_id)
        if session_id in self._sessions:
            del self._sessions[session_id]
