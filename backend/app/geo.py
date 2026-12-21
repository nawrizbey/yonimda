"""Distance helpers. Distances use PostGIS ``ST_DistanceSphere`` on the plain
``lat``/``lng`` columns (no geometry column needed), plus a Python fallback."""

from __future__ import annotations

import math

from sqlalchemy import ColumnElement, func

from app.models import Venue


def distance_expr(lat: float, lng: float) -> ColumnElement[float]:
    """SQL expression: metres from (lat, lng) to the venue."""
    return func.ST_DistanceSphere(func.ST_MakePoint(Venue.lng, Venue.lat), func.ST_MakePoint(lng, lat))


def haversine_m(lat1: float, lng1: float, lat2: float, lng2: float) -> float:
    r = 6371008.8
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lng2 - lng1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


def format_distance(m: float | None, lang: str = "uz") -> str | None:
    """350 -> "350 m", 1450 -> "1,5 km" (comma decimal for uz/ru, dot for en)."""
    if m is None:
        return None
    if m < 1000:
        return f"{int(round(m / 10.0) * 10)} m"
    km = f"{m / 1000:.1f}"
    if lang != "en":
        km = km.replace(".", ",")
    return f"{km} km"


def walk_minutes(m: float) -> int:
    """Rough walking time at 4.5 km/h, at least 1 minute."""
    return max(1, round(m / 75))


def format_price(amount: int | None) -> str | None:
    """32000 -> "32 000" (narrow no-break space is avoided for simple clients)."""
    if amount is None:
        return None
    return f"{amount:,}".replace(",", " ")


def discounted(price: int, percent: int | None) -> int | None:
    """Price after a student discount, rounded to 100 so'm."""
    if not percent:
        return None
    return int(round(price * (100 - percent) / 100 / 100.0) * 100)
