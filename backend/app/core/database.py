"""Database connection and session management."""

from collections.abc import AsyncIterator

import structlog
from sqlalchemy.ext.asyncio import (
    AsyncEngine,
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)

from app.core.config import settings

# Import models so Base.metadata knows about them
from app.models import (  # noqa: F401
    SessionStatus,
    Subscription,
    SubscriptionStatus,
    SubscriptionTier,
    TranscriptSegment,
    TranslatedSegment,
    TranslationSession,
    UsageRecord,
    User,
    UserDevice,
    UserPreferences,
)
from app.models.base import Base  # noqa: F401

logger = structlog.get_logger(__name__)

# Create async engine
engine: AsyncEngine = create_async_engine(
    settings.DATABASE_URL,
    echo=settings.DEBUG,
    pool_pre_ping=True,
    pool_size=10,
    max_overflow=20,
)

# Session factory
async_session_maker = async_sessionmaker(
    engine,
    class_=AsyncSession,
    expire_on_commit=False,
    autoflush=False,
)


async def init_db() -> None:
    """Initialize database connection and create tables."""
    logger.info("initializing_database", url=settings.DATABASE_URL.split("@")[-1] if "@" in settings.DATABASE_URL else settings.DATABASE_URL)
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
    logger.info("database_initialized")


async def close_db() -> None:
    """Close database connections."""
    logger.info("closing_database")
    await engine.dispose()
    logger.info("database_closed")


async def get_session() -> AsyncIterator[AsyncSession]:
    """Get database session for dependency injection."""
    async with async_session_maker() as session:
        try:
            yield session
            await session.commit()
        except Exception:
            await session.rollback()
            raise
        finally:
            await session.close()


async def get_session_sync() -> AsyncSession:
    """Get database session for direct use (without context manager)."""
    return async_session_maker()
