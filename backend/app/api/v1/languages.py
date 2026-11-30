"""Supported languages endpoints."""

from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.v1.users import User
from app.auth import get_current_user
from app.core.database import get_session

router = APIRouter()


# ISO 639-1 language codes with native names
SUPPORTED_LANGUAGES = [
    {"code": "auto", "name": "Auto Detect", "native_name": "Auto Detect"},
    {"code": "en", "name": "English", "native_name": "English"},
    {"code": "ja", "name": "Japanese", "native_name": "日本語"},
    {"code": "ko", "name": "Korean", "native_name": "한국어"},
    {"code": "zh", "name": "Chinese", "native_name": "中文"},
    {"code": "zh-CN", "name": "Chinese (Simplified)", "native_name": "简体中文"},
    {"code": "zh-TW", "name": "Chinese (Traditional)", "native_name": "繁體中文"},
    {"code": "es", "name": "Spanish", "native_name": "Español"},
    {"code": "fr", "name": "French", "native_name": "Français"},
    {"code": "de", "name": "German", "native_name": "Deutsch"},
    {"code": "it", "name": "Italian", "native_name": "Italiano"},
    {"code": "pt", "name": "Portuguese", "native_name": "Português"},
    {"code": "ru", "name": "Russian", "native_name": "Русский"},
    {"code": "ar", "name": "Arabic", "native_name": "العربية"},
    {"code": "hi", "name": "Hindi", "native_name": "हिन्दी"},
    {"code": "bn", "name": "Bengali", "native_name": "বাংলা"},
    {"code": "te", "name": "Telugu", "native_name": "తెలుగు"},
    {"code": "ta", "name": "Tamil", "native_name": "தமிழ்"},
    {"code": "mr", "name": "Marathi", "native_name": "मराठी"},
    {"code": "gu", "name": "Gujarati", "native_name": "ગુજરાતી"},
    {"code": "kn", "name": "Kannada", "native_name": "ಕನ್ನಡ"},
    {"code": "ml", "name": "Malayalam", "native_name": "മലയാളം"},
    {"code": "pa", "name": "Punjabi", "native_name": "ਪੰਜਾਬੀ"},
    {"code": "ur", "name": "Urdu", "native_name": "اردو"},
    {"code": "vi", "name": "Vietnamese", "native_name": "Tiếng Việt"},
    {"code": "th", "name": "Thai", "native_name": "ไทย"},
    {"code": "id", "name": "Indonesian", "native_name": "Bahasa Indonesia"},
    {"code": "ms", "name": "Malay", "native_name": "Bahasa Melayu"},
    {"code": "tl", "name": "Filipino", "native_name": "Filipino"},
    {"code": "tr", "name": "Turkish", "native_name": "Türkçe"},
    {"code": "pl", "name": "Polish", "native_name": "Polski"},
    {"code": "nl", "name": "Dutch", "native_name": "Nederlands"},
    {"code": "sv", "name": "Swedish", "native_name": "Svenska"},
    {"code": "da", "name": "Danish", "native_name": "Dansk"},
    {"code": "no", "name": "Norwegian", "native_name": "Norsk"},
    {"code": "fi", "name": "Finnish", "native_name": "Suomi"},
    {"code": "el", "name": "Greek", "native_name": "Ελληνικά"},
    {"code": "he", "name": "Hebrew", "native_name": "עברית"},
    {"code": "cs", "name": "Czech", "native_name": "Čeština"},
    {"code": "hu", "name": "Hungarian", "native_name": "Magyar"},
    {"code": "ro", "name": "Romanian", "native_name": "Română"},
    {"code": "bg", "name": "Bulgarian", "native_name": "Български"},
    {"code": "hr", "name": "Croatian", "native_name": "Hrvatski"},
    {"code": "sk", "name": "Slovak", "native_name": "Slovenčina"},
    {"code": "sl", "name": "Slovenian", "native_name": "Slovenščina"},
    {"code": "et", "name": "Estonian", "native_name": "Eesti"},
    {"code": "lv", "name": "Latvian", "native_name": "Latviešu"},
    {"code": "lt", "name": "Lithuanian", "native_name": "Lietuvių"},
    {"code": "uk", "name": "Ukrainian", "native_name": "Українська"},
    {"code": "be", "name": "Belarusian", "native_name": "Беларуская"},
    {"code": "kk", "name": "Kazakh", "native_name": "Қазақша"},
    {"code": "uz", "name": "Uzbek", "native_name": "O'zbek"},
    {"code": "fa", "name": "Persian", "native_name": "فارسی"},
    {"code": "sw", "name": "Swahili", "native_name": "Kiswahili"},
    {"code": "zu", "name": "Zulu", "native_name": "isiZulu"},
    {"code": "af", "name": "Afrikaans", "native_name": "Afrikaans"},
]


@router.get("")
async def list_languages(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_session),
) -> dict[str, list[dict[str, str]] | dict[str, str]]:
    """Get list of supported source and target languages."""
    # In future, filter by provider capabilities
    return {
        "source_languages": [lang for lang in SUPPORTED_LANGUAGES if lang["code"] != "auto"],
        "target_languages": [lang for lang in SUPPORTED_LANGUAGES if lang["code"] != "auto"],
        "auto_detect": [lang for lang in SUPPORTED_LANGUAGES if lang["code"] == "auto"][0],
    }


@router.get("/{language_code}")
async def get_language(
    language_code: str,
    current_user: User = Depends(get_current_user),
) -> dict[str, str]:
    """Get details for a specific language."""
    for lang in SUPPORTED_LANGUAGES:
        if lang["code"] == language_code:
            return lang
    from fastapi import HTTPException
    raise HTTPException(status_code=404, detail="Language not supported")
