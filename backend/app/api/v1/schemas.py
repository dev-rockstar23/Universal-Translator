"""Pydantic schemas for API v1."""

import uuid
from datetime import datetime

from pydantic import BaseModel, ConfigDict, EmailStr


# User schemas
class UserBase(BaseModel):
    email: EmailStr
    full_name: str | None = None


class UserCreate(UserBase):
    password: str


class UserUpdate(BaseModel):
    full_name: str | None = None
    is_active: bool | None = None


class UserResponse(BaseModel):
    id: uuid.UUID
    email: EmailStr
    full_name: str | None = None
    is_active: bool
    is_superuser: bool
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


# Auth schemas
class Token(BaseModel):
    access_token: str
    refresh_token: str
    token_type: str = "bearer"


class TokenData(BaseModel):
    user_id: str | None = None


class RefreshTokenRequest(BaseModel):
    refresh_token: str


# Preferences schemas
class UserPreferencesUpdate(BaseModel):
    target_language: str | None = None
    subtitle_font_size: int | None = None
    subtitle_font_weight: str | None = None
    subtitle_text_color: str | None = None
    subtitle_bg_color: str | None = None
    subtitle_bg_opacity: float | None = None
    subtitle_position: str | None = None
    subtitle_max_lines: int | None = None
    show_original_text: bool | None = None
    high_contrast_mode: bool | None = None
    auto_detect_source: bool | None = None
    history_enabled: bool | None = None


class UserPreferencesResponse(BaseModel):
    target_language: str
    subtitle_font_size: int
    subtitle_font_weight: str
    subtitle_text_color: str
    subtitle_bg_color: str
    subtitle_bg_opacity: float
    subtitle_position: str
    subtitle_max_lines: int
    show_original_text: bool
    high_contrast_mode: bool
    auto_detect_source: bool
    history_enabled: bool

    model_config = ConfigDict(from_attributes=True)
