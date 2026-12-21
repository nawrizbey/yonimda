"""Display strings for the venue tabs (menu, sessions, courses, reviews)."""

from __future__ import annotations

from datetime import date, datetime

from app.geo import format_price
from app.hours import local_now
from app.i18n import WEEKDAYS_SHORT
from app.texts import relative_day_text

MINUS = "\u2212"  # "−30%"

_T: dict[str, dict[str, str]] = {
    "today": {"uz": "Bugun", "ru": "Сегодня", "en": "Today"},
    "tomorrow": {"uz": "Ertaga", "ru": "Завтра", "en": "Tomorrow"},
    "today_lower": {"uz": "bugun", "ru": "сегодня", "en": "today"},
    "hours_minutes": {"uz": "{h} soat {m} daq", "ru": "{h} ч {m} мин", "en": "{h} h {m} min"},
    "hours": {"uz": "{h} soat", "ru": "{h} ч", "en": "{h} h"},
    "minutes": {"uz": "{m} daq", "ru": "{m} мин", "en": "{m} min"},
    "months": {"uz": "{n} oy", "ru": "{n} мес.", "en": "{n} months"},
    "month_one": {"uz": "{n} oy", "ru": "{n} мес.", "en": "{n} month"},
    "group": {"uz": "{n} kishigacha guruh", "ru": "группа до {n} человек", "en": "groups of up to {n}"},
    "currency": {"uz": "soʻm", "ru": "сум", "en": "UZS"},
    "per_month": {"uz": "soʻm/oy", "ru": "сум/мес", "en": "UZS/month"},
    "menu_updated": {"uz": "Menyu yangilandi: {t}", "ru": "Меню обновлено: {t}", "en": "Menu updated: {t}"},
    "sessions_updated": {
        "uz": "Seanslar yangilandi: {t}",
        "ru": "Сеансы обновлены: {t}",
        "en": "Showtimes updated: {t}",
    },
    "afisha_updated": {
        "uz": "Afisha va narxlar yangilandi: {t}",
        "ru": "Афиша и цены обновлены: {t}",
        "en": "Playbill and prices updated: {t}",
    },
    "prices_updated": {"uz": "Narxlar yangilandi: {t}", "ru": "Цены обновлены: {t}", "en": "Prices updated: {t}"},
    "anonymous": {"uz": "Foydalanuvchi", "ru": "Foydalanuvchi", "en": "Foydalanuvchi"},
}


def t(key: str, lang: str, **kw: object) -> str:
    table = _T[key]
    s = table.get(lang) or table["uz"]
    return s.format(**kw) if kw else s


def _weekdays(lang: str) -> list[str]:
    return WEEKDAYS_SHORT.get(lang) or WEEKDAYS_SHORT["uz"]


def duration_text(minutes: int | None, lang: str) -> str | None:
    """105 -> "1 soat 45 daq", 60 -> "1 soat", 45 -> "45 daq"."""
    if not minutes or minutes <= 0:
        return None
    h, m = divmod(int(minutes), 60)
    if h and m:
        return t("hours_minutes", lang, h=h, m=m)
    if h:
        return t("hours", lang, h=h)
    return t("minutes", lang, m=m)


def months_text(n: int | None, lang: str) -> str | None:
    """6 -> "6 oy"."""
    if not n or n <= 0:
        return None
    return t("month_one" if n == 1 else "months", lang, n=n)


def group_text(n: int | None, lang: str) -> str | None:
    """12 -> "12 kishigacha guruh"."""
    if not n or n <= 0:
        return None
    return t("group", lang, n=n)


def days_text(days: list[int] | None, lang: str) -> str | None:
    """ISO weekdays [1, 3, 5] -> "Du, Chor, Ju"."""
    names = _weekdays(lang)
    valid = sorted({int(d) for d in (days or []) if 1 <= int(d) <= 7})
    if not valid:
        return None
    return ", ".join(names[d - 1] for d in valid)


def date_label(d: date, lang: str, today: date) -> str:
    """"Bugun" / "Ertaga" / "Sha 14"."""
    delta = (d - today).days
    if delta == 0:
        return t("today", lang)
    if delta == 1:
        return t("tomorrow", lang)
    return f"{_weekdays(lang)[d.weekday()]} {d.day}"


def money_text(amount: int | None) -> str | None:
    """32000 -> "32 000" (currency is given separately, see ``t("currency")``)."""
    return format_price(amount)


def discounted_text(percent: int | None, discounted_price: int | None) -> str | None:
    """(30, 21000) -> "−30% · 21 000"."""
    if not percent or discounted_price is None:
        return None
    return f"{MINUS}{percent}% · {format_price(discounted_price)}"


def short_name(name: str | None, lang: str = "uz") -> str:
    """"Aziza Matyoqubova" -> "Aziza M."; "Aziza" -> "Aziza"; empty -> "Foydalanuvchi"."""
    parts = (name or "").split()
    if not parts:
        return t("anonymous", lang)
    first = parts[0][:64]
    if len(parts) == 1:
        return first
    return f"{first} {parts[1][0].upper()}."


def initial(name: str | None) -> str:
    name = (name or "").strip()
    return name[0].upper() if name else "?"


def updated_when(dt: datetime | None, lang: str, now: datetime | None = None) -> str | None:
    """"bugun, 09:00" for today, otherwise the shared relative text ("2 kun oldin")."""
    if dt is None:
        return None
    now = now or local_now()
    local = dt.astimezone(now.tzinfo)
    if local.date() == now.date():
        return f"{t('today_lower', lang)}, {local:%H:%M}"
    return relative_day_text(dt, lang, now)


def updated_line(key: str, dt: datetime | None, lang: str, now: datetime | None = None) -> str | None:
    """("menu_updated", dt) -> "Menyu yangilandi: 2 kun oldin"."""
    when = updated_when(dt, lang, now)
    return t(key, lang, t=when) if when else None
