"""Redis connection management."""

import redis.asyncio as redis
import structlog

from app.core.config import settings

logger = structlog.get_logger(__name__)

_redis_client: redis.Redis | None = None


def get_redis_client() -> redis.Redis | None:
    """Get the Redis client instance (may be None if not initialized)."""
    return _redis_client


def is_redis_available() -> bool:
    """Check if Redis client is available and connected."""
    return _redis_client is not None


async def init_redis(client_instance: redis.Redis | None = None) -> redis.Redis | None:
    """Initialize Redis connection.

    If a client instance is provided, it will be used.
    Otherwise, attempts to connect to Redis, falling back to fakeredis.
    Returns None if Redis is not available and fakeredis fallback fails.
    """
    global _redis_client

    # Use provided client instance if given
    if client_instance is not None:
        _redis_client = client_instance
        logger.info("redis_initialized_with_provided_client")
        return _redis_client

    logger.info("initializing_redis", url=settings.REDIS_URL)

    # Use fakeredis for development/testing when Redis is not available
    if settings.APP_ENV in ("development", "test"):
        try:
            import fakeredis.asyncio as fakeredis
            _redis_client = fakeredis.FakeRedis(
                encoding="utf-8",
                decode_responses=True,
            )
            await _redis_client.ping()
            logger.info("redis_initialized", mode="fakeredis")
            return _redis_client
        except ImportError:
            logger.warning("fakeredis not installed, falling back to real Redis")

    # Real Redis connection
    _redis_client = redis.from_url(
        settings.REDIS_URL,
        encoding="utf-8",
        decode_responses=True,
        max_connections=20,
    )
    # Test connection
    await _redis_client.ping()
    logger.info("redis_initialized", mode="redis")
    return _redis_client


async def close_redis() -> None:
    """Close Redis connection."""
    global _redis_client
    if _redis_client:
        logger.info("closing_redis")
        await _redis_client.close()
        _redis_client = None
        logger.info("redis_closed")


def get_redis() -> redis.Redis:
    """Get Redis client instance.

    Raises RuntimeError if Redis is not available or not initialized.
    Use get_redis_client() if you need to handle optional Redis availability.
    """
    if _redis_client is None:
        raise RuntimeError("Redis not initialized or unavailable. Check application logs.")
    return _redis_client
