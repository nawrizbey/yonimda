"""Rule-based parser for budget queries ("tushlik 20 000 soʻmgacha", "обед до 20 тыс",
"coffee under 15k within 500 m"). Pure functions, no DB access.

``parse_budget(q)`` returns a ``BudgetQuery`` with meal tags, the max price, an optional
radius, flags (open now / student discount) and leftover free text.
"""

from __future__ import annotations

import re
from dataclasses import asdict, dataclass, field

DEFAULT_RADIUS_M = 1500

_APOSTROPHES = "ʻʼ’‘`´′'"

# Meal tags, in display order. Each pattern is matched at a word start.
TAG_PATTERNS: list[tuple[str, str]] = [
    ("lunch", r"tushlik\w*|обед\w*|lunch\w*"),
    ("breakfast", r"nonushta\w*|завтрак\w*|breakfast\w*"),
    ("dinner", r"kechki\s+ovqat\w*|ужин\w*|dinner\w*|supper\w*"),
    ("coffee", r"kofe\w*|qahva\w*|кофе\w*|coffee\w*"),
    ("tea", r"choy(?!xona)\w*|ча(?:й|я|ю|ем)(?!\w)|tea(?!\w)|teas(?!\w)"),
    ("dessert", r"shirinlik\w*|десерт\w*|dessert\w*|sweets?(?!\w)"),
    ("vegetarian", r"vegetarian\w*|вегетариан\w*|vegan\w*|веган\w*"),
    ("fast_food", r"fast\s*food\w*|fast\s*fud\w*|fastfud\w*|фаст\s*фуд\w*|фастфуд\w*"),
]

TAG_LABELS: dict[str, dict[str, str]] = {
    "lunch": {"uz": "tushlik", "ru": "обед", "en": "lunch"},
    "breakfast": {"uz": "nonushta", "ru": "завтрак", "en": "breakfast"},
    "dinner": {"uz": "kechki ovqat", "ru": "ужин", "en": "dinner"},
    "coffee": {"uz": "kofe", "ru": "кофе", "en": "coffee"},
    "tea": {"uz": "choy", "ru": "чай", "en": "tea"},
    "dessert": {"uz": "shirinlik", "ru": "десерт", "en": "dessert"},
    "vegetarian": {"uz": "vegetarian", "ru": "вегетарианское", "en": "vegetarian"},
    "fast_food": {"uz": "fast food", "ru": "фастфуд", "en": "fast food"},
}

_OPEN_NOW = r"hozir\s+ochiq\w*|ochiq\w*|открыт\w*|работает\s+сейчас|open\s+now|open(?!\w)"
_STUDENT = r"talaba\w*|chegirma\w*|студент\w*|скидк\w*|student\w*|discount\w*"

_DISTANCE = re.compile(
    r"(?<![\d.,])(\d+(?:[.,]\d+)?)\s*"
    r"(km|км|kilomet\w*|километ\w*|m|м|metr\w*|meter\w*|metre\w*|метр\w*)(?!\w)"
)
_PRICE = re.compile(
    r"(?<![\d.,])(\d{1,3}(?:[ .,]\d{3})+|\d+)(?![\d])"
    r"(?:\s*(k|к|ming\w*|минг\w*|тыс\w*|т\.|thousand\w*|mln|млн\w*|million\w*)(?!\w))?"
)
# Words that make a bare small number ("20 gacha", "до 20") a price in thousands.
_CURRENCY = r"so'?m\w*|soum\w*|sum\w*|сум\w*|uzs|сўм\w*"
_AFTER_PRICE = re.compile(rf"\s*(?:{_CURRENCY}|gacha\w*|dan(?!\w))")
_BEFORE_PRICE = re.compile(r"(?<!\w)(?:до|под|under|below|upto|up\s+to|max\w*|maks\w*)\s*$")

_STOPWORDS = re.compile(
    rf"(?<!\w)(?:{_CURRENCY}|gacha\w*|dan|bor|ichida|yaqin\w*|atrof\w*|arzon\w*|eng|bilan|uchun|ta|dona|"
    r"ovqat\w*|taom\w*|joy\w*|narx\w*|byudjet\w*|"
    r"до|за|в|на|и|с|рядом|около|дешев\w*|недорог\w*|еда|поесть|покушать|цен\w*|бюджет\w*|"
    r"under|below|up|to|within|near|nearby|cheap\w*|less|than|for|a|an|the|max\w*|maks\w*|about|around|"
    r"food|eat|meal\w*|price\w*|budget\w*|is|with|in)(?!\w)"
)


@dataclass
class BudgetQuery:
    tags: list[str] = field(default_factory=list)
    max_price: int | None = None
    radius_m: int | None = None  # only when the query names a distance
    open_now: bool = False
    student_discount: bool = False
    text: str | None = None  # leftover words ("shashlik") when no meal tag matched

    @property
    def has_price(self) -> bool:
        return self.max_price is not None

    def to_dict(self) -> dict:
        return asdict(self)


def normalize(q: str) -> str:
    q = (q or "").lower().replace("\u00a0", " ").replace("\u202f", " ")
    for ch in _APOSTROPHES:
        q = q.replace(ch, "'")
    return " ".join(q.split())


def _blank(s: str, start: int, end: int) -> str:
    return s[:start] + " " * (end - start) + s[end:]


def _number(raw: str) -> int:
    return int(re.sub(r"[ .,]", "", raw))


def parse_budget(q: str) -> BudgetQuery:
    s = normalize(q)
    out = BudgetQuery()

    # Distance first, so "1,5 km" / "500 m" are not read as prices.
    for m in list(_DISTANCE.finditer(s)):
        value = float(m.group(1).replace(",", "."))
        unit = m.group(2)
        metres = value * 1000 if unit.startswith(("k", "к")) else value
        if metres > 0:
            out.radius_m = int(round(metres))
        s = _blank(s, m.start(), m.end())

    prices: list[int] = []
    for m in list(_PRICE.finditer(s)):
        n = _number(m.group(1))
        mult = m.group(2)
        if mult:
            if mult.startswith(("mln", "млн", "million")):
                n *= 1_000_000
            else:
                n *= 1000
        elif n < 1000:
            if not (_AFTER_PRICE.match(s, m.end()) or _BEFORE_PRICE.search(s[: m.start()])):
                continue
            n *= 1000
        if n > 0:
            prices.append(n)
        s = _blank(s, m.start(), m.end())
    if prices:
        out.max_price = max(prices)

    for tag, pattern in TAG_PATTERNS:
        rx = re.compile(rf"(?<!\w)(?:{pattern})")
        if rx.search(s):
            out.tags.append(tag)
            s = rx.sub(" ", s)

    rx = re.compile(rf"(?<!\w)(?:{_OPEN_NOW})")
    if rx.search(s):
        out.open_now = True
        s = rx.sub(" ", s)
    rx = re.compile(rf"(?<!\w)(?:{_STUDENT})")
    if rx.search(s):
        out.student_discount = True
        s = rx.sub(" ", s)

    if not out.tags:
        s = _STOPWORDS.sub(" ", s)
        words = [w for w in re.findall(r"[^\W\d_][\w'-]*", s) if len(w) >= 3 and w.strip("'-")]
        if words:
            out.text = " ".join(words)[:64]
    return out


def tag_label(tag: str, lang: str) -> str:
    t = TAG_LABELS.get(tag)
    if not t:
        return tag.replace("_", " ")
    return t.get(lang) or t["uz"]


def what_text(bq: BudgetQuery, lang: str) -> str | None:
    """"tushlik" / "kofe, shirinlik" / leftover text / None."""
    if bq.tags:
        return ", ".join(tag_label(t, lang) for t in bq.tags)
    return bq.text


def _fmt(n: int) -> str:
    return f"{n:,}".replace(",", " ")


def max_price_text(max_price: int | None, lang: str) -> str | None:
    """20000 -> "≤ 20 000 soʻm"."""
    if max_price is None:
        return None
    cur = {"uz": "soʻm", "ru": "сум", "en": "UZS"}.get(lang, "soʻm")
    return f"≤ {_fmt(max_price)} {cur}"


def radius_text(radius_m: int, lang: str) -> str:
    """1500 -> "1,5 km gacha"; 500 -> "500 m gacha"."""
    if radius_m < 1000:
        d = f"{radius_m} m"
    else:
        km = f"{radius_m / 1000:.1f}".removesuffix(".0")
        d = f"{km if lang == 'en' else km.replace('.', ',')} km"
    if lang == "ru":
        return f"до {d}"
    if lang == "en":
        return f"within {d}"
    return f"{d} gacha"


def demand_key(bq: BudgetQuery) -> str:
    """Language-independent (Uzbek) label used to group demand, e.g.
    "Tushlik 20 000 soʻmgacha"."""
    what = what_text(bq, "uz")
    if what is None:
        what = "talaba chegirmasi" if bq.student_discount else "hozir ochiq" if bq.open_now else "taom"
    elif bq.student_discount:
        what += " (talaba chegirmasi)"
    key = what[:1].upper() + what[1:]
    if bq.max_price is not None:
        key += f" {_fmt(bq.max_price)} soʻmgacha"
    return key[:128]
