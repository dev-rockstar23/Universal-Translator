"""Configuration management using Pydantic Settings."""

from functools import lru_cache

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Application settings loaded from environment variables."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        case_sensitive=False,
        extra="ignore",
    )

    # Application
    APP_NAME: str = "UniversalTranslator"
    APP_ENV: str = "development"
    DEBUG: bool = True
    LOG_LEVEL: str = "INFO"

    # Server
    HOST: str = "0.0.0.0"
    PORT: int = 8000

    # Database
    DATABASE_URL: str = "sqlite+aiosqlite:///./dev.db"

    # Redis
    REDIS_URL: str = "redis://localhost:6379/0"

    # Authentication
    SECRET_KEY: str = Field(default="dev-secret-key-change-in-production-min-32-chars", min_length=32)
    ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 30
    REFRESH_TOKEN_EXPIRE_DAYS: int = 7

    # Google Cloud (optional)
    GOOGLE_APPLICATION_CREDENTIALS: str | None = None
    GCP_PROJECT_ID: str | None = None
    GOOGLE_SPEECH_REGION: str = "us-central1"
    GOOGLE_TRANSLATE_REGION: str = "us-central1"

    # Provider Selection
    SPEECH_PROVIDER: str = "fake"  # fake | google
    TRANSLATION_PROVIDER: str = "fake"  # fake | google

    # Audio Processing
    AUDIO_SAMPLE_RATE: int = 16000
    AUDIO_CHANNELS: int = 1
    AUDIO_ENCODING: str = "pcm_s16le"
    CHUNK_DURATION_MS: int = 200
    MAX_FRAME_SIZE_BYTES: int = 64000

    # Session Limits
    MAX_SESSION_DURATION_MINUTES: int = 60
    IDLE_TIMEOUT_SECONDS: int = 300
    MAX_CONCURRENT_SESSIONS_PER_USER: int = 3

    # Backpressure & Rate Limiting
    MAX_AUDIO_FRAMES_PER_SECOND: int = 50
    MAX_AUDIO_BUFFER_BYTES: int = 64000  # ~2 seconds at 16kHz mono PCM16

    # Rate Limiting
    RATE_LIMIT_REQUESTS_PER_MINUTE: int = 60
    RATE_LIMIT_AUDIO_SECONDS_PER_MINUTE: int = 300

    # CORS
    CORS_ORIGINS: list[str] = Field(
        default_factory=lambda: [
            "http://localhost:3000",
            "http://localhost:8080",
            "capacitor://localhost",
            "http://localhost",
        ]
    )

    # Monitoring
    OTEL_EXPORTER_OTLP_ENDPOINT: str = "http://localhost:4317"
    OTEL_SERVICE_NAME: str = "universal-translator-backend"


@lru_cache
def get_settings() -> Settings:
    """Get cached settings instance."""
    return Settings()


settings = get_settings()
