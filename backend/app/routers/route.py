"""Walking / driving directions via self-hosted OSRM, with localized step texts."""

from __future__ import annotations

import logging
from typing import Annotated, Literal

import httpx
from fastapi import APIRouter, HTTPException, Query, status
from pydantic import BaseModel

from app.config import get_settings
from app.deps import LangDep
from app.geo import format_distance

log = logging.getLogger("yonimda.route")

router = APIRouter(tags=["route"])

Mode = Literal["foot", "car"]
OSRM_PROFILE = {"foot": "foot", "car": "driving"}


def osrm_client() -> httpx.AsyncClient:
    """HTTP client for OSRM. Tests monkeypatch this to use ``httpx.MockTransport``."""
    return httpx.AsyncClient(timeout=10.0)


# ------------------------------------------------------------------ localization

_PHRASES: dict[str, dict[str, str]] = {
    "depart": {"uz": "Yoʻlga chiqing", "ru": "Начните движение", "en": "Head out"},
    "arrive": {"uz": "Manzilga yetib keldingiz", "ru": "Вы прибыли", "en": "You have arrived"},
    "straight": {"uz": "Toʻgʻriga yuring", "ru": "Двигайтесь прямо", "en": "Go straight"},
    "left": {"uz": "Chapga buriling", "ru": "Поверните налево", "en": "Turn left"},
    "right": {"uz": "Oʻngga buriling", "ru": "Поверните направо", "en": "Turn right"},
    "slight left": {"uz": "Biroz chapga buriling", "ru": "Плавно поверните налево", "en": "Bear left"},
    "slight right": {"uz": "Biroz oʻngga buriling", "ru": "Плавно поверните направо", "en": "Bear right"},
    "sharp left": {"uz": "Keskin chapga buriling", "ru": "Резко поверните налево", "en": "Turn sharp left"},
    "sharp right": {"uz": "Keskin oʻngga buriling", "ru": "Резко поверните направо", "en": "Turn sharp right"},
    "uturn": {"uz": "Orqaga qayriling", "ru": "Развернитесь", "en": "Make a U-turn"},
    "fork left": {"uz": "Ayrilishda chapga yuring", "ru": "На развилке держитесь левее", "en": "Keep left at the fork"},
    "fork right": {"uz": "Ayrilishda oʻngga yuring", "ru": "На развилке держитесь правее", "en": "Keep right at the fork"},
    "roundabout": {"uz": "Aylanma yoʻlga kiring", "ru": "Въезжайте на круг", "en": "Enter the roundabout"},
    "roundabout_exit_n": {
        "uz": "Aylanmadan {n}-chiqishga chiqing",
        "ru": "На круге съезд {n}",
        "en": "At the roundabout take exit {n}",
    },
    "exit roundabout": {"uz": "Aylanmadan chiqing", "ru": "Съезжайте с круга", "en": "Exit the roundabout"},
}

_MODE_NAME = {
    "foot": {"uz": "Piyoda", "ru": "Пешком", "en": "Walk"},
    "car": {"uz": "Mashina", "ru": "Машина", "en": "Car"},
    "bus": {"uz": "Avtobus", "ru": "Автобус", "en": "Bus"},
    "taxi": {"uz": "Taksi", "ru": "Такси", "en": "Taxi"},
}
_MODE_SUMMARY = {
    "foot": {"uz": "piyoda", "ru": "пешком", "en": "on foot"},
    "car": {"uz": "mashinada", "ru": "на машине", "en": "by car"},
}
_SOON = {"uz": "Tez orada", "ru": "Скоро", "en": "Coming soon"}

_DUR = {
    "uz": ("soat", "daqiqa", "daq"),
    "ru": ("ч", "мин", "мин"),
    "en": ("h", "min", "min"),
}


def _latlng(loc) -> list[float] | None:
    """OSRM gives [lng, lat]; the API uses [lat, lng] everywhere."""
    if isinstance(loc, (list, tuple)) and len(loc) == 2:
        return [float(loc[1]), float(loc[0])]
    return None


def _l(table: dict[str, str], lang: str) -> str:
    return table.get(lang) or table["uz"]


def format_duration(seconds: float, lang: str = "uz", short: bool = False) -> str:
    """300 -> "5 daqiqa"; 4200 -> "1 soat 10 daqiqa"; short: "5 daq"."""
    hour_w, min_w, min_short = _DUR.get(lang, _DUR["uz"])
    m = min_short if short else min_w
    minutes = max(1, round(seconds / 60))
    if minutes < 60:
        return f"{minutes} {m}"
    h, rest = divmod(minutes, 60)
    return f"{h} {hour_w} {rest} {m}" if rest else f"{h} {hour_w}"


def step_key(maneuver_type: str | None, modifier: str | None, exit_n: int | None = None) -> str:
    t = (maneuver_type or "").strip()
    mod = (modifier or "").strip() or "straight"
    if t == "depart":
        return "depart"
    if t == "arrive":
        return "arrive"
    if t in ("roundabout", "rotary"):
        return "roundabout_exit_n" if exit_n else "roundabout"
    if t in ("exit roundabout", "exit rotary"):
        return "exit roundabout"
    if t == "fork":
        if "left" in mod:
            return "fork left"
        if "right" in mod:
            return "fork right"
        return "straight"
    # turn, new name, continue, merge, on ramp, off ramp, end of road, use lane,
    # roundabout turn, notification: described by the direction.
    return mod if mod in _PHRASES else "straight"


def step_instruction(maneuver_type: str | None, modifier: str | None, lang: str, exit_n: int | None = None) -> str:
    key = step_key(maneuver_type, modifier, exit_n)
    text = _l(_PHRASES[key], lang)
    return text.format(n=exit_n) if "{n}" in text else text


# ------------------------------------------------------------------ schemas


class StepOut(BaseModel):
    instruction: str  # "Chapga buriling"
    distance_m: int
    distance_text: str | None
    duration_s: int
    maneuver: str  # OSRM maneuver type: depart, turn, arrive, ...
    modifier: str | None  # left, right, straight, ...
    street: str | None  # OSRM way name, if any
    location: list[float] | None = None  # maneuver point as [lat, lng] (same order as geometry)


class RouteOut(BaseModel):
    mode: str
    distance_m: int
    distance_text: str | None  # "350 m"
    duration_s: int
    duration_text: str  # "5 daqiqa"
    duration_short: str  # "5 daq" (mode chips)
    summary_text: str  # "350 m · piyoda"
    geometry: list[list[float]]  # [[lat, lng], ...]
    steps: list[StepOut]


class ModeOut(BaseModel):
    mode: str
    name: str
    available: bool
    label: str | None = None


# ------------------------------------------------------------------ endpoints


@router.get("/route/modes", response_model=list[ModeOut])
async def route_modes(lang: LangDep) -> list[ModeOut]:
    return [
        ModeOut(mode="foot", name=_l(_MODE_NAME["foot"], lang), available=True),
        ModeOut(mode="car", name=_l(_MODE_NAME["car"], lang), available=True),
        ModeOut(mode="bus", name=_l(_MODE_NAME["bus"], lang), available=False, label=_l(_SOON, lang)),
        ModeOut(mode="taxi", name=_l(_MODE_NAME["taxi"], lang), available=False, label=_l(_SOON, lang)),
    ]


@router.get("/route", response_model=RouteOut)
async def route(
    lang: LangDep,
    from_lat: Annotated[float, Query(ge=-90, le=90)],
    from_lng: Annotated[float, Query(ge=-180, le=180)],
    to_lat: Annotated[float, Query(ge=-90, le=90)],
    to_lng: Annotated[float, Query(ge=-180, le=180)],
    mode: Mode = "foot",
) -> RouteOut:
    s = get_settings()
    base = (s.osrm_foot_url if mode == "foot" else s.osrm_car_url).rstrip("/")
    url = f"{base}/route/v1/{OSRM_PROFILE[mode]}/{from_lng:.6f},{from_lat:.6f};{to_lng:.6f},{to_lat:.6f}"
    params = {"overview": "full", "geometries": "geojson", "steps": "true"}
    try:
        async with osrm_client() as client:
            r = await client.get(url, params=params)
        data = r.json()
    except (httpx.HTTPError, ValueError) as e:
        log.warning("OSRM request failed: %r", e)
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "route_unavailable") from None

    code = data.get("code") if isinstance(data, dict) else None
    if code in ("NoRoute", "NoSegment"):
        raise HTTPException(status.HTTP_404_NOT_FOUND, "no_route")
    if r.status_code != 200 or code != "Ok" or not data.get("routes"):
        log.warning("OSRM error: HTTP %s %s", r.status_code, str(data)[:200])
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "route_unavailable")

    rt = data["routes"][0]
    coords = (rt.get("geometry") or {}).get("coordinates") or []
    geometry = [[float(c[1]), float(c[0])] for c in coords]

    steps: list[StepOut] = []
    for leg in rt.get("legs") or []:
        for st in leg.get("steps") or []:
            man = st.get("maneuver") or {}
            mtype = man.get("type") or ""
            modifier = man.get("modifier")
            exit_n = man.get("exit") if isinstance(man.get("exit"), int) else None
            dist = float(st.get("distance") or 0)
            steps.append(
                StepOut(
                    instruction=step_instruction(mtype, modifier, lang, exit_n),
                    distance_m=int(round(dist)),
                    distance_text=format_distance(dist, lang) if mtype != "arrive" else None,
                    duration_s=int(round(float(st.get("duration") or 0))),
                    maneuver=mtype,
                    modifier=modifier,
                    street=(st.get("name") or None),
                    location=_latlng(man.get("location")),
                )
            )

    distance = float(rt.get("distance") or 0)
    duration = float(rt.get("duration") or 0)
    distance_text = format_distance(distance, lang)
    return RouteOut(
        mode=mode,
        distance_m=int(round(distance)),
        distance_text=distance_text,
        duration_s=int(round(duration)),
        duration_text=format_duration(duration, lang),
        duration_short=format_duration(duration, lang, short=True),
        summary_text=f"{distance_text} · {_l(_MODE_SUMMARY[mode], lang)}",
        geometry=geometry,
        steps=steps,
    )
