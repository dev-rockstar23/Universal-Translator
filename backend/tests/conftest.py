"""Pytest configuration and fixtures."""

import uuid
from collections.abc import AsyncGenerator

import pytest_asyncio
from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import (
    AsyncEngine,
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)
from sqlalchemy.pool import StaticPool

from app.core.database import Base, get_session
from app.main import app
from app.models import User, UserPreferences
from app.speech.provider import init_speech_provider, shutdown_speech_provider
from app.translation.provider import init_translation_provider, shutdown_translation_provider

# Override database URL for testing
TEST_DATABASE_URL = "sqlite+aiosqlite:///:memory:"

# Use pytest-asyncio's default event_loop fixture (function scope)
pytest_asyncio.fixture(scope="session", autouse=True)
def event_loop() -> None:
    """Use pytest-asyncio's default event loop."""
    pass


@pytest_asyncio.fixture(scope="function")
async def test_engine() -> AsyncGenerator[AsyncEngine, None]:
    """Create test database engine."""
    engine = create_async_engine(
        TEST_DATABASE_URL,
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
    yield engine
    await engine.dispose()


@pytest_asyncio.fixture(scope="function")
async def test_session(test_engine: AsyncEngine) -> AsyncGenerator[AsyncSession, None]:
    """Create test database session."""
    async_session_maker = async_sessionmaker(
        test_engine, class_=AsyncSession, expire_on_commit=False
    )
    async with async_session_maker() as session:
        yield session


@pytest_asyncio.fixture(scope="function")
async def client(test_session: AsyncSession) -> AsyncGenerator[AsyncClient, None]:
    """Create test HTTP client with overridden dependencies."""

    async def override_get_session() -> AsyncGenerator[AsyncSession, None]:
        yield test_session

    app.dependency_overrides[get_session] = override_get_session

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as ac:
        yield ac

    app.dependency_overrides.clear()


@pytest_asyncio.fixture(scope="function", autouse=True)
async def setup_providers() -> AsyncGenerator[None, None]:
    """Initialize fake providers for tests."""
    await init_speech_provider("fake")
    await init_translation_provider("fake")
    yield
    await shutdown_speech_provider()
    await shutdown_translation_provider()


@pytest_asyncio.fixture(scope="function")
async def test_user(test_session: AsyncSession) -> User:
    """Create a test user."""
    user = User(
        id=uuid.uuid4(),
        email="test@example.com",
        hashed_password="hashed_password_123",
        full_name="Test User",
        is_active=True,
        is_superuser=False,
    )
    test_session.add(user)
    await test_session.commit()
    await test_session.refresh(user)
    return user


@pytest_asyncio.fixture(scope="function")
async def test_user_with_preferences(test_session: AsyncSession, test_user: User) -> User:
    """Create a test user with preferences."""
    prefs = UserPreferences(
        user_id=test_user.id,
        target_language="en",
        subtitle_font_size=16,
        subtitle_font_weight="normal",
        subtitle_text_color="#FFFFFF",
        subtitle_bg_color="#000000",
        subtitle_bg_opacity=0.7,
        subtitle_position="bottom",
        subtitle_max_lines=2,
        show_original_text=True,
        high_contrast_mode=False,
        auto_detect_source=True,
        history_enabled=True,
    )
    test_session.add(prefs)
    await test_session.commit()
    await test_session.refresh(test_user)
    return test_user
