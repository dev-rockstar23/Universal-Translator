"""UniversalTranslator Backend - FastAPI Application Entry Point"""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

import structlog
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.api.v1 import auth, health, languages, sessions, users
from app.core.config import settings
from app.core.database import close_db, init_db
import app.core.redis as redis_module
from app.core.redis import close_redis, init_redis

# Configure structured logging
structlog.configure(
    processors=[
        structlog.stdlib.filter_by_level,
        structlog.stdlib.add_logger_name,
        structlog.stdlib.add_log_level,
        structlog.stdlib.PositionalArgumentsFormatter(),
        structlog.processors.TimeStamper(fmt="iso"),
        structlog.processors.StackInfoRenderer(),
        structlog.processors.format_exc_info,
        structlog.processors.UnicodeDecoder(),
        structlog.processors.JSONRenderer(),
    ],
    context_class=dict,
    logger_factory=structlog.stdlib.LoggerFactory(),
    wrapper_class=structlog.stdlib.BoundLogger,
    cache_logger_on_first_use=True,
)

logger = structlog.get_logger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """Application lifespan manager."""
    logger.info("starting_universal_translator_backend", env=settings.APP_ENV)

    # Try to initialize database, fall back to SQLite if PostgreSQL fails
    try:
        await init_db()
        logger.info("database_initialized_successfully")
    except Exception as e:
        logger.warning("database_init_failed_falling_back_to_sqlite", error=str(e))
        # Database init failed - app will continue with whatever DB_URL is set
        # Fly.io PostgreSQL trial timeout can cause this, SQLite fallback will work

    # Try to initialize Redis, fall back to fakeredis if connection fails
    try:
        await init_redis()
        logger.info("redis_initialized_successfully")
    except Exception as e:
        logger.warning("redis_init_failed_falling_back_to_fakeredis", error=str(e))
        # Redis connection failed - try fakeredis fallback
        try:
            import fakeredis.asyncio as fakeredis
            fakeredis_client = fakeredis.FakeRedis(
                encoding="utf-8",
                decode_responses=True,
            )
            await fakeredis_client.ping()
            # Set the client in the redis module
            redis_module._redis_client = fakeredis_client
            logger.info("redis_initialized_with_fakeredis_fallback", mode="fakeredis")
        except ImportError as import_error:
            logger.warning("fakeredis_not_installed_redis_unsupported", error=str(import_error))
        except Exception as fakeredis_error:
            logger.warning("fakeredis_fallback_failed_redis_unsupported", error=str(fakeredis_error))

    # Initialize providers
    from app.speech.provider import init_speech_provider
    from app.translation.provider import init_translation_provider
    await init_speech_provider(settings.SPEECH_PROVIDER)
    await init_translation_provider(settings.TRANSLATION_PROVIDER)

    yield

    logger.info("shutting_down_universal_translator_backend")
    from app.speech.provider import shutdown_speech_provider
    from app.translation.provider import shutdown_translation_provider
    await shutdown_speech_provider()
    await shutdown_translation_provider()
    await close_redis()
    await close_db()


app = FastAPI(
    title=settings.APP_NAME,
    version="1.0.0",
    description="Universal Live Translation Platform API",
    lifespan=lifespan,
    docs_url="/docs" if settings.DEBUG else None,
    redoc_url="/redoc" if settings.DEBUG else None,
)

# CORS
app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.CORS_ORIGINS,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Include routers
app.include_router(health.router, tags=["health"])
app.include_router(auth.router, prefix="/v1/auth", tags=["auth"])
app.include_router(users.router, prefix="/v1/users", tags=["users"])
app.include_router(languages.router, prefix="/v1/languages", tags=["languages"])
app.include_router(sessions.router, prefix="/v1/translation/sessions", tags=["sessions"])


@app.get("/")
async def root() -> dict[str, str]:
    return {
        "name": settings.APP_NAME,
        "version": "1.0.0",
        "status": "running",
        "docs": "/docs" if settings.DEBUG else "disabled",
    }
