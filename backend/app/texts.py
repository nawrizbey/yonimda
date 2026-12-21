"""Small shared display-text helpers: relative days ("2 kun oldin") and counted nouns
("24 ta joy", "3 кинотеатра", "3 cinemas")."""

from __future__ import annotations

from datetime import datetime

from app.hours import local_now

_REL: dict[str, dict[str, str]] = {
    "today": {"uz": "bugun", "ru": "сегодня", "en": "today"},
    "yesterday": {"uz": "kecha", "ru": "вчера", "en": "yesterday"},
    "days": {"uz": "{n} kun oldin", "ru": "{n} дн. назад", "en": "{n} days ago"},
    "weeks": {"uz": "{n} hafta oldin", "ru": "{n} нед. назад", "en": "{n} weeks ago"},
    "week_one": {"uz": "{n} hafta oldin", "ru": "{n} нед. назад", "en": "{n} week ago"},
    "months": {"uz": "{n} oy oldin", "ru": "{n} мес. назад", "en": "{n} months ago"},
    "month_one": {"uz": "{n} oy oldin", "ru": "{n} мес. назад", "en": "{n} month ago"},
    "years": {"uz": "{n} yil oldin", "ru": "{n} г. назад", "en": "{n} years ago"},
    "year_one": {"uz": "{n} yil oldin", "ru": "{n} г. назад", "en": "{n} year ago"},
}


def _rel(key: str, lang: str, n: int | None = None) -> str:
    table = _REL[key]
    s = table.get(lang) or table["uz"]
    return s.format(n=n) if n is not None else s


def relative_day_text(dt: datetime, lang: str, now: datetime | None = None) -> str:
    """Calendar-day distance in local time: "bugun", "kecha", "3 kun oldin",
    "1 hafta oldin", "2 oy oldin", "1 yil oldin" (ru/en equivalents). Future -> today."""
    now = now or local_now()
    if now.tzinfo is None:
        now = now.replace(tzinfo=local_now().tzinfo)
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=now.tzinfo)
    days = (now.date() - dt.astimezone(now.tzinfo).date()).days
    if days <= 0:
        return _rel("today", lang)
    if days == 1:
        return _rel("yesterday", lang)
    if days < 7:
        return _rel("days", lang, days)
    if days < 30:
        n = days // 7
        return _rel("week_one" if n == 1 else "weeks", lang, n)
    if days < 365:
        n = days // 30
        return _rel("month_one" if n == 1 else "months", lang, n)
    n = days // 365
    return _rel("year_one" if n == 1 else "years", lang, n)


# Counted nouns. uz: (word,) -> "{n} ta word" (or the given template); ru: 3 plural
# forms (1 / 2-4 / 5+); en: (singular, plural).
_NOUNS: dict[str, dict[str, tuple[str, ...]]] = {
    "place": {"uz": ("{n} ta joy",), "ru": ("место", "места", "мест"), "en": ("place", "places")},
    "cinema": {
        "uz": ("{n} ta kinoteatr",),
        "ru": ("кинотеатр", "кинотеатра", "кинотеатров"),
        "en": ("cinema", "cinemas"),
    },
    "theatre": {"uz": ("{n} ta teatr",), "ru": ("театр", "театра", "театров"), "en": ("theatre", "theatres")},
    "centre": {"uz": ("{n} ta markaz",), "ru": ("центр", "центра", "центров"), "en": ("centre", "centres")},
    "session": {"uz": ("{n} seans",), "ru": ("сеанс", "сеанса", "сеансов"), "en": ("show", "shows")},
    "play": {
        "uz": ("{n} ta spektakl",),
        "ru": ("спектакль", "спектакля", "спектаклей"),
        "en": ("performance", "performances"),
    },
    "offer": {"uz": ("{n} ta taklif",), "ru": ("предложение", "предложения", "предложений"), "en": ("offer", "offers")},
}


def ru_plural(n: int, forms: tuple[str, ...]) -> str:
    n = abs(n)
    if n % 10 == 1 and n % 100 != 11:
        return forms[0]
    if 2 <= n % 10 <= 4 and not 12 <= n % 100 <= 14:
        return forms[1]
    return forms[2]


def count_text(n: int, noun: str, lang: str) -> str:
    """(24, "place", "uz") -> "24 ta joy"; ru -> "24 места"; en -> "24 places"."""
    table = _NOUNS[noun]
    if lang == "ru":
        return f"{n} {ru_plural(n, table['ru'])}"
    if lang == "en":
        sing, plur = table["en"]
        return f"{n} {sing if n == 1 else plur}"
    return table["uz"][0].format(n=n)
