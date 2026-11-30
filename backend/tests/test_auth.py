"""Authentication endpoint tests."""

import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_register_user(client: AsyncClient) -> None:
    """Test user registration."""
    response = await client.post(
        "/v1/auth/register",
        json={
            "email": "newuser@example.com",
            "password": "secure_password123",
            "full_name": "New User",
        },
    )
    assert response.status_code == 201
    data = response.json()
    assert "access_token" in data
    assert "refresh_token" in data
    assert data["token_type"] == "bearer"


@pytest.mark.asyncio
async def test_register_duplicate_email(client: AsyncClient) -> None:
    """Test registration with duplicate email fails."""
    # Register first user
    await client.post(
        "/v1/auth/register",
        json={
            "email": "duplicate@example.com",
            "password": "password123",
            "full_name": "First User",
        },
    )

    # Try to register with same email
    response = await client.post(
        "/v1/auth/register",
        json={
            "email": "duplicate@example.com",
            "password": "different_password",
            "full_name": "Second User",
        },
    )
    assert response.status_code == 400
    data = response.json()
    assert "already registered" in data["detail"].lower()


@pytest.mark.asyncio
async def test_login_user(client: AsyncClient) -> None:
    """Test user login."""
    # Register user first
    await client.post(
        "/v1/auth/register",
        json={
            "email": "login@example.com",
            "password": "test_password123",
            "full_name": "Login User",
        },
    )

    # Login
    response = await client.post(
        "/v1/auth/login",
        json={
            "email": "login@example.com",
            "password": "test_password123",
        },
    )
    assert response.status_code == 200
    data = response.json()
    assert "access_token" in data
    assert "refresh_token" in data
    assert data["token_type"] == "bearer"


@pytest.mark.asyncio
async def test_login_wrong_password(client: AsyncClient) -> None:
    """Test login with wrong password fails."""
    # Register user first
    await client.post(
        "/v1/auth/register",
        json={
            "email": "wrongpass@example.com",
            "password": "correct_password",
            "full_name": "Wrong Pass User",
        },
    )

    # Login with wrong password
    response = await client.post(
        "/v1/auth/login",
        json={
            "email": "wrongpass@example.com",
            "password": "wrong_password",
        },
    )
    assert response.status_code == 401


@pytest.mark.asyncio
async def test_login_nonexistent_user(client: AsyncClient) -> None:
    """Test login with nonexistent user fails."""
    response = await client.post(
        "/v1/auth/login",
        json={
            "email": "nonexistent@example.com",
            "password": "anypassword",
        },
    )
    assert response.status_code == 401
