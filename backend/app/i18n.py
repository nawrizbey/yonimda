"""Language selection and localized-text helpers.

The client sends ``?lang=uz|ru|en`` or an ``Accept-Language`` header. Localized JSONB
fields are resolved to a plain string in that language, falling back to Uzbek.
"""

from typing import Annotated

from fastapi import Header, Query

LANGS = ("uz", "ru", "en")
DEFAULT_LANG = "uz"


def pick_lang(lang: str | None, accept_language: str | None) -> str:
    if lang and lang in LANGS:
        return lang
    if accept_language:
        for part in accept_language.split(","):
            code = part.split(";")[0].strip().lower()
            if code.startswith("en"):
                return "en"
            if code.startswith("ru"):
                return "ru"
            if code.startswith("uz"):
                return "uz"
    return DEFAULT_LANG


async def get_lang(
    lang: Annotated[str | None, Query(description="uz | ru | en")] = None,
    accept_language: Annotated[str | None, Header()] = None,
) -> str:
    return pick_lang(lang, accept_language)


def tr(value: dict | None, lang: str) -> str | None:
    """Resolve a localized JSONB value."""
    if not value:
        return None
    if isinstance(value, str):
        return value
    return value.get(lang) or value.get(DEFAULT_LANG) or next(iter(value.values()), None)


# Server-generated UI phrases (status lines, route steps, relative times).
_MESSAGES: dict[str, dict[str, str]] = {
    "open": {"uz": "Ochiq", "ru": "Открыто", "en": "Open"},
    "closed": {"uz": "Yopiq", "ru": "Закрыто", "en": "Closed"},
    "open_until": {"uz": "{t} gacha", "ru": "до {t}", "en": "until {t}"},
    "opens_at": {"uz": "{t} da ochiladi", "ru": "откроется в {t}", "en": "opens at {t}"},
    "opens_on": {"uz": "{d} {t} da ochiladi", "ru": "откроется {d} в {t}", "en": "opens {d} at {t}"},
    "around_clock": {"uz": "kecha-kunduz", "ru": "круглосуточно", "en": "24 hours"},
    "every_day": {"uz": "Har kuni", "ru": "Ежедневно", "en": "Every day"},
    "day_off": {"uz": "Dam olish kuni", "ru": "Выходной", "en": "Closed"},
}

WEEKDAYS_SHORT = {
    "uz": ["Du", "Se", "Chor", "Pa", "Ju", "Sha", "Ya"],
    "ru": ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"],
    "en": ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"],
}


def msg(key: str, lang: str, **kwargs: object) -> str:
    table = _MESSAGES[key]
    text = table.get(lang) or table[DEFAULT_LANG]
    return text.format(**kwargs) if kwargs else text
