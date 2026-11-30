"""Fake translation provider for development and testing."""

import asyncio
import random

import structlog

from app.translation.provider import TranslationProvider

logger = structlog.get_logger(__name__)


# Simple translation mappings for testing
TRANSLATIONS = {
    ("ja", "en"): {
        "こんにちは、元気ですか？": "Hello, how are you?",
        "今日は良い天気ですね。": "The weather is nice today.",
        "日本語を勉強しています。": "I am studying Japanese.",
        "このレストランは美味しいです。": "This restaurant is delicious.",
        "電車が遅れています。": "The train is delayed.",
        "明日は休日です。": "Tomorrow is a holiday.",
        "コーヒーを飲みましょう。": "Let's drink coffee.",
        "映画を見に行きます。": "I'm going to see a movie.",
        "新しい仕事を始めました。": "I started a new job.",
        "友達と会う約束があります。": "I have plans to meet a friend.",
    },
    ("ko", "en"): {
        "안녕하세요, 잘 지내세요?": "Hello, how are you?",
        "오늘 날씨가 좋네요.": "The weather is nice today.",
        "한국어를 공부하고 있어요.": "I am studying Korean.",
        "이 식당은 맛있어요.": "This restaurant is delicious.",
        "기차가 늦어요.": "The train is delayed.",
        "내일은 휴일이에요.": "Tomorrow is a holiday.",
        "커피를 마실까요?": "Shall we drink coffee?",
        "영화를 보러 가요.": "I'm going to see a movie.",
        "새 직장을 시작했어요.": "I started a new job.",
        "친구랑 만날 약속이 있어요.": "I have plans to meet a friend.",
    },
    ("zh", "en"): {
        "你好，最近怎么样？": "Hello, how are you?",
        "今天天气真好。": "The weather is nice today.",
        "我在学习中文。": "I am studying Chinese.",
        "这家餐厅很好吃。": "This restaurant is delicious.",
        "火车晚点了。": "The train is delayed.",
        "明天是假期。": "Tomorrow is a holiday.",
        "我们喝咖啡吧。": "Let's drink coffee.",
        "我要去看电影。": "I'm going to see a movie.",
        "我开始了新工作。": "I started a new job.",
        "我有约会见朋友。": "I have plans to meet a friend.",
    },
    ("en", "ja"): {
        "Hello, how are you?": "こんにちは、元気ですか？",
        "The weather is nice today.": "今日は良い天気ですね。",
        "I am studying Japanese.": "日本語を勉強しています。",
        "This restaurant is delicious.": "このレストランは美味しいです。",
        "The train is delayed.": "電車が遅れています。",
        "Tomorrow is a holiday.": "明日は休日です。",
        "Let's drink coffee.": "コーヒーを飲みましょう。",
        "I'm going to see a movie.": "映画を見に行きます。",
        "I started a new job.": "新しい仕事を始めました。",
        "I have plans to meet a friend.": "友達と会う約束があります。",
    },
    # Add more language pairs as needed
}


class FakeTranslationProvider(TranslationProvider):
    """Fake translation provider with predefined translations."""

    def __init__(self, delay_ms: int = 50, error_rate: float = 0.0):
        self.delay_ms = delay_ms
        self.error_rate = error_rate

    @property
    def provider_name(self) -> str:
        return "fake"

    async def translate(
        self,
        text: str,
        source_language: str,
        target_language: str,
    ) -> str:
        """Translate text using fake mappings."""
        # Simulate occasional errors
        if self.error_rate > 0 and random.random() < self.error_rate:
            raise Exception("Simulated translation provider error")

        # Simulate network delay
        if self.delay_ms > 0:
            await asyncio.sleep(self.delay_ms / 1000.0)

        # Look up translation
        key = (source_language, target_language)
        if key in TRANSLATIONS and text in TRANSLATIONS[key]:
            return TRANSLATIONS[key][text]

        # Fallback: return text with language marker
        return f"[{source_language}→{target_language}] {text}"
