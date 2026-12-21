"""Opening-hours logic. See ``app.models`` for the ``hours`` JSON format."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime
from zoneinfo import ZoneInfo

from app.config import get_settings
from app.i18n import WEEKDAYS_SHORT, msg


def local_now() -> datetime:
    return datetime.now(ZoneInfo(get_settings().timezone))


def _minutes(hhmm: str) -> int:
    h, m = hhmm.split(":")
    return int(h) * 60 + int(m)


def _fmt(minutes: int) -> str:
    minutes %= 24 * 60
    return f"{minutes // 60:02d}:{minutes % 60:02d}"


def _intervals(hours: list | None) -> list[tuple[int, int]]:
    """Week intervals in minutes from Monday 00:00 (may exceed one week at the end)."""
    out: list[tuple[int, int]] = []
    if not hours:
        return out
    for day, entry in enumerate(hours[:7]):
        if not entry:
            continue
        for start_s, end_s in entry:
            start, end = _minutes(start_s), _minutes(end_s)
            if end <= start:
                end += 24 * 60
            base = day * 24 * 60
            out.append((base + start, base + end))
    return sorted(out)


@dataclass
class OpenStatus:
    is_open: bool
    text: str  # "23:00 gacha" / "11:00 da ochiladi" / "kecha-kunduz"
    label: str  # "Ochiq" / "Yopiq"


def open_status(hours: list | None, always_open: bool, lang: str, now: datetime | None = None) -> OpenStatus | None:
    """Return None when hours are unknown."""
    if always_open:
        return OpenStatus(True, msg("around_clock", lang), msg("open", lang))
    ivs = _intervals(hours)
    if not ivs:
        return None
    now = now or local_now()
    week = 7 * 24 * 60
    t = now.weekday() * 24 * 60 + now.hour * 60 + now.minute
    # Check intervals of this week and the tail of last week's Sunday.
    for start, end in ivs:
        for shift in (0, -week):
            s, e = start + shift, end + shift
            if s <= t < e:
                return OpenStatus(True, msg("open_until", lang, t=_fmt(e)), msg("open", lang))
    # Next opening.
    best = None
    for start, _ in ivs:
        s = start if start > t else start + week
        if best is None or s < best:
            best = s
    assert best is not None
    delta_days = best // (24 * 60) - t // (24 * 60)
    if delta_days == 0:
        text = msg("opens_at", lang, t=_fmt(best))
    else:
        day_idx = (best // (24 * 60)) % 7
        if delta_days == 1:
            text = msg("opens_at", lang, t=_fmt(best))
        else:
            text = msg("opens_on", lang, d=WEEKDAYS_SHORT.get(lang, WEEKDAYS_SHORT["uz"])[day_idx], t=_fmt(best))
    return OpenStatus(False, text, msg("closed", lang))


def hours_summary(hours: list | None, always_open: bool, lang: str) -> list[str]:
    """Human-readable lines for the venue page, e.g. ["Har kuni · 09:00–23:00"]."""
    if always_open:
        return [msg("around_clock", lang)]
    if not hours:
        return []
    days = WEEKDAYS_SHORT.get(lang, WEEKDAYS_SHORT["uz"])

    def span(entry: list | None) -> str:
        if not entry:
            return msg("day_off", lang)
        return ", ".join(f"{a}–{b}" for a, b in entry)

    spans = [span(e) for e in (list(hours) + [None] * 7)[:7]]
    if len(set(spans)) == 1:
        return [f"{msg('every_day', lang)} · {spans[0]}"]
    lines: list[str] = []
    i = 0
    while i < 7:
        j = i
        while j + 1 < 7 and spans[j + 1] == spans[i]:
            j += 1
        label = days[i] if i == j else f"{days[i]}–{days[j]}"
        lines.append(f"{label} · {spans[i]}")
        i = j + 1
    return lines
