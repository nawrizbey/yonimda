"""DEMO DATA for Urganch — not real businesses, prices, phone numbers or reviews.

Venues, menus, shows, courses and reviews are taken from the design mockups
(``design/*.dc.html``) so the app looks like the designs right after deploy. Coordinates
are invented: each venue sits at roughly the distance the designs show, measured from
the city centre (41.5500, 60.6310). Phone numbers are placeholders (+998 62 000 00 xx).
Replace or delete this data (``python -m app.seed --reset`` wipes EVERYTHING) before
real launch.

Usage::

    python -m app.seed                # create tables if needed, add demo data once
    python -m app.seed --reset        # DROP all tables, recreate, add demo data
    python -m app.seed --schema-only  # just create the extension + tables (used at startup)

Idempotent: does nothing when the city "urganch" already exists.
"""

from __future__ import annotations

import argparse
import asyncio
import math
import random
from datetime import datetime, time, timedelta, timezone
from zoneinfo import ZoneInfo

from sqlalchemy import func, insert, select, text, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import get_settings
from app.db import Base, SessionLocal, apply_schema_upgrades, engine
from app.models import (
    BusinessRequest,
    Category,
    City,
    Course,
    CourseSection,
    Enrollment,
    Favorite,
    Feedback,
    Lang,
    MenuItem,
    MenuSection,
    PriceUnit,
    RequestStatus,
    Review,
    ReviewStatus,
    SearchLog,
    Session,
    Show,
    ShowKind,
    StudentProfile,
    StudentStatus,
    User,
    UserRole,
    Venue,
    VenueEvent,
    VenueEventType,
    VenueKind,
)

CITY_SLUG = "urganch"
CENTER = (41.5500, 60.6310)


# ---------------------------------------------------------------------------- helpers


def _at(distance_m: float, bearing_deg: float) -> tuple[float, float]:
    """Point ``distance_m`` from the centre in direction ``bearing_deg`` (0 = north)."""
    lat0, lng0 = CENTER
    b = math.radians(bearing_deg)
    dlat = distance_m * math.cos(b) / 111_320
    dlng = distance_m * math.sin(b) / (111_320 * math.cos(math.radians(lat0)))
    return round(lat0 + dlat, 6), round(lng0 + dlng, 6)


def _i18n(uz: str, ru: str | None = None, en: str | None = None) -> dict[str, str]:
    d = {"uz": uz}
    if ru:
        d["ru"] = ru
    if en:
        d["en"] = en
    return d


def _every(a: str, b: str) -> list:
    return [[[a, b]] for _ in range(7)]


def _days(a: str, b: str, closed: tuple[int, ...] = ()) -> list:
    """Monday=0 ... Sunday=6 in ``closed``."""
    return [None if i in closed else [[a, b]] for i in range(7)]


_STREETS = {
    "Xonqa": ("ул. Хонка", "Xonqa St"),
    "Al-Xorazmiy": ("ул. Аль-Хорезми", "Al-Khwarizmi St"),
    "Amir Temur": ("ул. Амира Темура", "Amir Temur St"),
    "Ogahiy": ("ул. Огахий", "Ogahiy St"),
}


def _address(street: str, no: int) -> dict[str, str]:
    ru, en = _STREETS[street]
    return {"uz": f"{street} koʻchasi, {no}", "ru": f"{ru}, {no}", "en": f"{no} {en}"}


# ---------------------------------------------------------------------------- static data

CATEGORIES = [
    # slug, kind, uz, ru, en, icon
    ("restoran", VenueKind.food, "Restoran", "Ресторан", "Restaurant", "restaurant"),
    ("kafe", VenueKind.food, "Kafe", "Кафе", "Cafe", "local_cafe"),
    ("teatr", VenueKind.theatre, "Teatr", "Театр", "Theatre", "theater_comedy"),
    ("kinoteatr", VenueKind.cinema, "Kinoteatr", "Кинотеатр", "Cinema", "movie"),
    ("oquv-markazi", VenueKind.education, "Oʻquv markazi", "Учебный центр", "Education centre", "school"),
    ("kongilochar", VenueKind.general, "Koʻngilochar", "Развлечения", "Entertainment", "sports_esports"),
]

# Each venue: key -> dict. "d"/"b" = distance from centre (m) / bearing (deg).
VENUES: list[dict] = [
    # ------------------------------------------------------------------ cafes
    dict(key="lola", cat="kafe", name=("Lola kafesi", "Кафе «Лола»", "Lola Cafe"), d=350, b=30,
         street="Xonqa", no=12, rating=4.7, count=128, hours=_every("09:00", "23:00"),
         discount=10, discount_note=("tushlik menyusiga", "на обеденное меню", "on the lunch menu"),
         discount_hours="11:00-16:00", price_from=35000, unit=PriceUnit.check, verified=True,
         landmark=("Markaziy bozor roʻparasida", "Напротив Центрального рынка", "Opposite the Central Bazaar"),
         transit=(("Markaziy bozor bekati", "Остановка «Центральный рынок»", "Central Bazaar stop"), 150, ["5", "12", "27"]),
         phone="+998 62 000 00 00",
         description=("Xorazm va milliy taomlar, tushlik menyusi. Oilaviy oʻtirish uchun qulay zal.",
                      "Хорезмская и национальная кухня, обеденное меню. Уютный зал для семейных встреч.",
                      "Khorezm and national dishes, lunch menu. Cosy hall for family gatherings.")),
    dict(key="sohil", cat="kafe", name=("Sohil kafesi", "Кафе «Сохил»", "Sohil Cafe"), d=600, b=50,
         street="Al-Xorazmiy", no=30, rating=4.5, count=86, hours=_every("09:00", "22:00"),
         discount=10, discount_note=("tushlik menyusiga", "на обеденное меню", "on the lunch menu"),
         price_from=30000, unit=PriceUnit.check,
         landmark=("Shovot kanali boʻyida", "На берегу канала Шават", "On the Shovot canal bank"),
         transit=(("Al-Xorazmiy bekati", "Остановка «Аль-Хорезми»", "Al-Khwarizmi stop"), 200, ["5", "9"])),
    dict(key="nur", cat="kafe", name=("Nur kafesi", "Кафе «Нур»", "Nur Cafe"), d=900, b=20,
         street="Xonqa", no=71, rating=4.8, count=203, hours=None, always_open=True,
         discount=10, discount_note=("tushlik menyusiga", "на обеденное меню", "on the lunch menu"),
         price_from=28000, unit=PriceUnit.check, tags=["late_night"], verified=True,
         landmark=("Xonqa koʻchasi va Ogahiy chorrahasi", "Перекрёсток Хонка и Огахий", "Xonqa / Ogahiy crossroads"),
         transit=(("Xonqa bekati", "Остановка «Хонка»", "Xonqa stop"), 120, ["12", "27"])),
    dict(key="bahor", cat="kafe", name=("Bahor kafesi", "Кафе «Бахор»", "Bahor Cafe"), d=1300, b=32,
         street="Amir Temur", no=15, rating=4.3, count=41, hours=_every("08:00", "23:00"),
         price_from=30000, unit=PriceUnit.check,
         landmark=("Amir Temur bogʻi yonida", "Рядом со сквером Амира Темура", "Next to Amir Temur square"),
         transit=(("Amir Temur bekati", "Остановка «Амир Темур»", "Amir Temur stop"), 250, ["3", "12"])),
    dict(key="tong", cat="kafe", name=("Tong kafesi", "Кафе «Тонг»", "Tong Cafe"), d=1800, b=120,
         street="Al-Xorazmiy", no=112, rating=4.6, count=97, hours=_every("08:00", "21:00"),
         price_from=25000, unit=PriceUnit.check,
         landmark=("UrDU yotoqxonasi roʻparasida", "Напротив общежития УрГУ", "Opposite the UrSU dormitory"),
         transit=(("Universitet bekati", "Остановка «Университет»", "University stop"), 100, ["5", "19"])),
    dict(key="shodlik", cat="kafe", name=("Shodlik kafesi", "Кафе «Шодлик»", "Shodlik Cafe"), d=2400, b=200,
         street="Xonqa", no=140, rating=4.4, count=58, hours=_every("09:00", "22:30"),
         price_from=30000, unit=PriceUnit.check,
         transit=(("Shodlik bekati", "Остановка «Шодлик»", "Shodlik stop"), 300, ["12"])),
    dict(key="oqshom", cat="kafe", name=("Oqshom kafesi", "Кафе «Окшом»", "Oqshom Cafe"), d=3100, b=300,
         street="Al-Xorazmiy", no=164, rating=4.2, count=33, hours=_every("10:00", "23:00"),
         price_from=32000, unit=PriceUnit.check),
    # ------------------------------------------------------------- restaurants
    dict(key="jayhun_osh", cat="restoran", name=("Jayhun oshxonasi", "Ошхона «Джейхун»", "Jayhun Canteen"), d=500, b=160,
         street="Xonqa", no=40, rating=4.5, count=64, hours=_every("08:00", "22:00"),
         discount=10, discount_note=("tushlik menyusiga", "на обеденное меню", "on the lunch menu"),
         price_from=35000, unit=PriceUnit.check,
         landmark=("Xonqa koʻchasi, pochta yonida", "Ул. Хонка, рядом с почтой", "Xonqa St, next to the post office"),
         transit=(("Pochta bekati", "Остановка «Почта»", "Post office stop"), 90, ["5", "27"])),
    dict(key="xorazm", cat="restoran", name=("Xorazm milliy taomlari", "Хорезмская национальная кухня", "Khorezm National Cuisine"),
         d=900, b=250, street="Al-Xorazmiy", no=18, rating=4.8, count=211, hours=_every("10:00", "23:00"),
         price_from=45000, unit=PriceUnit.check, verified=True,
         description=("Shivit oshi, tuxum barak va boshqa Xorazm taomlari.",
                      "Шивит оши, тухум барак и другие блюда хорезмской кухни.",
                      "Shivit oshi, tukhum barak and other Khorezm dishes.")),
    dict(key="sahro", cat="restoran", name=("Sahro restorani", "Ресторан «Сахро»", "Sahro Restaurant"), d=1200, b=290,
         street="Amir Temur", no=3, rating=4.6, count=74, hours=_every("11:00", "23:00"),
         price_from=60000, unit=PriceUnit.check),
    dict(key="gulshan", cat="restoran", name=("Gulshan restorani", "Ресторан «Гулшан»", "Gulshan Restaurant"), d=1700, b=70,
         street="Xonqa", no=96, rating=4.4, count=39, hours=_every("11:00", "23:30"),
         discount=15, discount_note=("tushlik", "на обед", "lunch"), discount_hours="12:00-15:00",
         price_from=70000, unit=PriceUnit.check),
    dict(key="ogahiy", cat="restoran", name=("Ogahiy choyxonasi", "Чайхана «Огахий»", "Ogahiy Teahouse"), d=2300, b=330,
         street="Ogahiy", no=21, rating=4.7, count=152, hours=_every("07:00", "21:00"),
         price_from=30000, unit=PriceUnit.check),
    # ------------------------------------------------------------------ cinemas
    dict(key="yulduz", cat="kinoteatr", name=("Yulduz kinoteatri", "Кинотеатр «Юлдуз»", "Yulduz Cinema"), d=850, b=80,
         street="Xonqa", no=58, rating=4.5, count=96, hours=_every("10:00", "23:30"),
         discount=20, discount_note=("chiptalarga", "на билеты", "on tickets"),
         price_from=20000, unit=PriceUnit.ticket, verified=True,
         landmark=("Xonqa koʻchasi, savdo markazi 2-qavat", "Ул. Хонка, ТЦ, 2-й этаж", "Xonqa St, mall, 2nd floor"),
         transit=(("Savdo markazi bekati", "Остановка «Торговый центр»", "Shopping centre stop"), 80, ["5", "12"])),
    dict(key="navruz", cat="kinoteatr", name=("Navroʻz kinoteatri", "Кинотеатр «Навруз»", "Navruz Cinema"), d=1500, b=210,
         street="Al-Xorazmiy", no=61, rating=4.3, count=57, hours=_every("10:00", "23:30"),
         price_from=30000, unit=PriceUnit.ticket),
    dict(key="jayhun_kino", cat="kinoteatr", name=("Jayhun kino", "Кино «Джейхун»", "Jayhun Cinema"), d=2900, b=140,
         street="Amir Temur", no=44, rating=4.6, count=120, hours=_every("10:00", "00:30"),
         price_from=35000, unit=PriceUnit.ticket),
    # ---------------------------------------------------------------- theatres
    dict(key="drama", cat="teatr", name=("Drama teatri", "Драматический театр", "Drama Theatre"), d=1100, b=100,
         street="Al-Xorazmiy", no=7, rating=4.9, count=310, hours=_every("10:00", "22:30"),
         discount=30, discount_note=("chiptalarga", "на билеты", "on tickets"),
         price_from=15000, unit=PriceUnit.ticket, verified=True,
         landmark=("Al-Xorazmiy maydoni", "Площадь Аль-Хорезми", "Al-Khwarizmi square"),
         transit=(("Teatr bekati", "Остановка «Театр»", "Theatre stop"), 60, ["3", "5", "12"])),
    dict(key="qogirchoq", cat="teatr", name=("Qoʻgʻirchoq teatri", "Театр кукол", "Puppet Theatre"), d=1600, b=10,
         street="Xonqa", no=25, rating=4.7, count=88, hours=_every("09:00", "18:00"),
         price_from=15000, unit=PriceUnit.ticket, tags=["kids"]),
    dict(key="madaniyat", cat="teatr", name=("Madaniyat saroyi", "Дворец культуры", "Palace of Culture"), d=2400, b=60,
         street="Amir Temur", no=1, rating=4.5, count=140, hours=_days("10:00", "22:00", closed=(0,)),
         discount=20, discount_note=("chiptalarga", "на билеты", "on tickets"),
         price_from=40000, unit=PriceUnit.ticket),
    # --------------------------------------------------------------- education
    dict(key="ziyo", cat="oquv-markazi", name=("Ziyo oʻquv markazi", "Учебный центр «Зиё»", "Ziyo Learning Centre"), d=1600, b=180,
         street="Xonqa", no=9, rating=4.8, count=52, hours=_days("09:00", "20:00", closed=(6,)),
         price_from=300000, unit=PriceUnit.month, tags=["first_lesson_free"], verified=True,
         landmark=("Xonqa koʻchasi, 9-maktab yonida", "Ул. Хонка, рядом со школой №9", "Xonqa St, next to school No. 9"),
         transit=(("9-maktab bekati", "Остановка «Школа №9»", "School No. 9 stop"), 110, ["12", "19"])),
    dict(key="kafedra", cat="oquv-markazi", name=("Kafedra oʻquv markazi", "Учебный центр «Кафедра»", "Kafedra Learning Centre"), d=1400, b=230,
         street="Xonqa", no=5, rating=4.6, count=71, hours=_days("08:00", "20:00", closed=(6,)),
         price_from=350000, unit=PriceUnit.month),
    dict(key="lingva", cat="oquv-markazi", name=("Lingva markazi", "Центр «Лингва»", "Lingva Centre"), d=2000, b=270,
         street="Al-Xorazmiy", no=33, rating=4.7, count=98, hours=_every("09:00", "21:00"),
         price_from=400000, unit=PriceUnit.month, tags=["first_lesson_free"]),
    dict(key="kelajak", cat="oquv-markazi", name=("Kelajak IT maktabi", "IT-школа «Келажак»", "Kelajak IT School"), d=2600, b=110,
         street="Amir Temur", no=27, rating=4.9, count=45, hours=_days("10:00", "19:00", closed=(6,)),
         price_from=500000, unit=PriceUnit.month),
    # ----------------------------------------------------------- entertainment
    dict(key="bog", cat="kongilochar", name=("Istirohat bogʻi", "Парк отдыха", "Recreation Park"), d=2800, b=350,
         street="Al-Xorazmiy", no=2, rating=4.4, count=187, hours=_every("07:00", "22:00"),
         is_free=True, tags=["kids"],
         transit=(("Bogʻ bekati", "Остановка «Парк»", "Park stop"), 50, ["3", "9"])),
    dict(key="cyber", cat="kongilochar", name=("Cyber Arena klubi", "Клуб «Cyber Arena»", "Cyber Arena Club"), d=700, b=15,
         street="Xonqa", no=71, rating=4.6, count=93, hours=None, always_open=True,
         discount=20, discount_note=("soatbay toʻlovga", "на почасовую оплату", "on hourly rate"),
         price_from=10000, unit=PriceUnit.hour, tags=["late_night"]),
    dict(key="futbol", cat="kongilochar", name=("Mini futbol maydoni", "Мини-футбольное поле", "Mini Football Pitch"), d=1300, b=240,
         street="Amir Temur", no=90, rating=4.5, count=41, hours=_every("08:00", "00:00"),
         price_from=150000, unit=PriceUnit.hour, tags=["late_night"]),
    dict(key="bouling", cat="kongilochar", name=("Strike bouling", "Боулинг «Strike»", "Strike Bowling"), d=2200, b=150,
         street="Xonqa", no=120, rating=4.3, count=66, hours=_every("12:00", "02:00"),
         discount=15, discount_note=("hafta ichida", "в будни", "on weekdays"),
         price_from=60000, unit=PriceUnit.hour, tags=["late_night"]),
]

# Menus: venue key -> [(section uz/ru/en, [(name, description, price, tags, eligible, price_age_days)])]
_FOOD = ("Taomlar", "Блюда", "Dishes")
_SALAD = ("Salatlar", "Салаты", "Salads")
_DRINK = ("Ichimliklar", "Напитки", "Drinks")
_SWEET = ("Shirinliklar", "Десерты", "Desserts")

MENUS: dict[str, list] = {
    "lola": [
        (_FOOD, [
            ("Lagʻmon", "Qoʻlda choʻzilgan, mol goʻshti bilan", 32000, ["lunch", "dinner"], True, 2),
            ("Osh", "Devzira guruchi, qoʻy goʻshti", 35000, ["lunch"], True, 2),
            ("Manti", "5 dona, qatiq bilan", 30000, ["lunch", "dinner"], True, 2),
            ("Shashlik", "1 six, qoʻy goʻshti", 18000, ["lunch", "dinner"], True, 2),
        ]),
        (_SALAD, [
            ("Achchiq-chuchuk", "Pomidor, piyoz, qalampir", 12000, ["salad"], True, 2),
            ("Olivye", "Klassik", 15000, ["salad"], True, 2),
        ]),
        (_DRINK, [
            ("Koʻk choy", "1 choynak", 5000, ["tea", "drink"], False, 2),
            ("Kofe", "Amerikano, 250 ml", 15000, ["coffee", "drink"], False, 2),
            ("Kompot", "Uy usulida, 1 litr", 12000, ["drink"], False, 2),
        ]),
        (_SWEET, [
            ("Chak-chak", "Asal bilan", 10000, ["dessert"], False, 2),
            ("Medovik", "1 boʻlak", 14000, ["dessert"], False, 2),
        ]),
    ],
    "sohil": [
        (_FOOD, [
            ("Shashlik", "1 six · non bilan", 15000, ["lunch", "dinner"], True, 0),
            ("Lagʻmon", "Mol goʻshti bilan", 27000, ["lunch", "dinner"], True, 0),
            ("Osh", "Choyxona oshi", 30000, ["lunch"], True, 0),
        ]),
        (_DRINK, [
            ("Koʻk choy", "1 choynak", 4000, ["tea", "drink"], False, 0),
            ("Kofe", "Kapuchino", 14000, ["coffee", "drink"], False, 0),
        ]),
    ],
    "nur": [
        (_FOOD, [
            ("Somsa 2 dona + koʻk choy", "Tandir somsa", 12000, ["lunch", "breakfast"], True, 0),
            ("Lagʻmon", "Qovurma lagʻmon", 28500, ["lunch", "dinner"], True, 0),
            ("Chuchvara", "Qaynatma, qatiq bilan", 26000, ["lunch", "dinner"], True, 0),
        ]),
        (_DRINK, [
            ("Koʻk choy", "1 choynak", 4000, ["tea", "drink"], False, 0),
            ("Kofe", "Latte", 16000, ["coffee", "drink"], False, 0),
        ]),
    ],
    "bahor": [
        (_FOOD, [
            ("Lagʻmon, yarim porsiya", "Talabalar uchun", 19000, ["lunch"], False, 7),
            ("Lagʻmon", "Toʻliq porsiya", 30000, ["lunch", "dinner"], False, 7),
            ("Somsa", "1 dona", 8000, ["breakfast"], False, 7),
        ]),
        (_DRINK, [
            ("Kofe", "Amerikano", 15000, ["coffee", "drink"], False, 7),
            ("Koʻk choy", "1 choynak", 5000, ["tea", "drink"], False, 7),
        ]),
    ],
    "tong": [
        (_FOOD, [
            ("Nonushta seti", "Tuxum, non, sariyogʻ, choy", 18000, ["breakfast"], True, 3),
            ("Lagʻmon", "Mol goʻshti bilan", 25000, ["lunch", "dinner"], True, 3),
        ]),
        (_DRINK, [("Kofe", "Amerikano", 12000, ["coffee", "drink"], False, 3)]),
    ],
    "shodlik": [
        (_FOOD, [
            ("Osh", "Toʻy oshi", 28000, ["lunch"], True, 5),
            ("Kabob", "Qiyma kabob, 2 six", 26000, ["lunch", "dinner"], True, 5),
        ]),
        (_DRINK, [("Koʻk choy", "1 choynak", 4000, ["tea", "drink"], False, 5)]),
    ],
    "oqshom": [
        (_FOOD, [
            ("Shashlik assorti", "4 six", 60000, ["dinner"], True, 4),
            ("Lagʻmon", "Qovurma", 30000, ["lunch", "dinner"], True, 4),
        ]),
        (_SWEET, [("Napoleon", "1 boʻlak", 15000, ["dessert"], False, 4)]),
    ],
    "jayhun_osh": [
        (_FOOD, [
            ("Shivit oshi", "Koʻk ugra, qatiq bilan", 32000, ["lunch"], True, 1),
            ("Tuxum barak", "10 dona", 28000, ["lunch", "dinner"], True, 1),
            ("Osh", "Xorazmcha", 35000, ["lunch"], True, 1),
        ]),
        (_DRINK, [("Koʻk choy", "1 choynak", 5000, ["tea", "drink"], False, 1)]),
    ],
    "xorazm": [
        (_FOOD, [
            ("Shivit oshi", "Koʻk ugra, qoʻy goʻshti", 38000, ["lunch"], True, 1),
            ("Tuxum barak", "12 dona, qatiq bilan", 30000, ["lunch", "dinner"], True, 1),
            ("Gʻovurma", "Qoʻy goʻshti, kartoshka", 45000, ["lunch", "dinner"], True, 1),
        ]),
        (_DRINK, [("Koʻk choy", "1 choynak", 6000, ["tea", "drink"], False, 1)]),
    ],
    "sahro": [
        (_FOOD, [
            ("Shashlik assorti", "6 six, sabzavotlar", 85000, ["dinner"], True, 6),
            ("Kabob", "Qoʻy goʻshti", 55000, ["lunch", "dinner"], True, 6),
            ("Baliq", "Qovurilgan sazan", 65000, ["dinner"], True, 6),
        ]),
        (_DRINK, [("Kofe", "Espresso", 18000, ["coffee", "drink"], False, 6)]),
    ],
    "gulshan": [
        (_FOOD, [
            ("Biznes-lanch", "Shoʻrva, ikkinchi taom, choy", 45000, ["lunch"], True, 2),
            ("Steyk", "Mol goʻshti", 90000, ["dinner"], True, 2),
        ]),
    ],
    "ogahiy": [
        (_FOOD, [
            ("Osh", "Choyxona oshi", 30000, ["lunch"], True, 1),
            ("Shivit oshi", "Uy usulida", 28000, ["lunch"], True, 1),
        ]),
        (_DRINK, [("Koʻk choy", "1 choynak", 4000, ["tea", "drink"], False, 1)]),
    ],
}

SHOWS = {
    # key: (kind, title uz/ru/en, genre uz/ru/en, minutes, age)
    "sahro": (ShowKind.movie, ("Sahro yulduzlari", "Звёзды пустыни", "Desert Stars"), ("Drama", "Драма", "Drama"), 105, "12+"),
    "bekat": (ShowKind.movie, ("Oxirgi bekat", "Последняя остановка", "The Last Stop"), ("Komediya", "Комедия", "Comedy"), 90, "6+"),
    "sayyoh": (ShowKind.movie, ("Kichik sayyoh", "Маленький путешественник", "Little Traveller"), ("Multfilm", "Мультфильм", "Animation"), 80, "0+"),
    "tohir": (ShowKind.play, ("Tohir va Zuhra", "Тахир и Зухра", "Tohir and Zuhra"), ("Musiqali drama", "Музыкальная драма", "Musical drama"), 130, "12+"),
    "kelinlar": (ShowKind.play, ("Kelinlar qoʻzgʻoloni", "Бунт невесток", "The Brides' Revolt"), ("Komediya", "Комедия", "Comedy"), 110, "12+"),
    "baliqcha": (ShowKind.play, ("Oltin baliqcha", "Золотая рыбка", "The Golden Fish"), ("Ertak", "Сказка", "Fairy tale"), 60, "0+"),
}

# (venue, show, times, price, day offsets or None = every day of the next 7, hall)
SCHEDULE = [
    ("yulduz", "sahro", ["11:30", "14:00", "16:40", "19:30"], 25000, None, "1-zal"),
    ("yulduz", "bekat", ["12:10", "15:00", "18:00", "21:00"], 25000, None, "2-zal"),
    ("yulduz", "sayyoh", ["10:00", "13:00", "16:00"], 20000, None, "2-zal"),
    ("navruz", "sahro", ["13:20", "17:40"], 30000, None, "Katta zal"),
    ("navruz", "bekat", ["15:30", "20:10"], 30000, None, "Katta zal"),
    ("navruz", "sayyoh", ["11:00"], 30000, None, "Kichik zal"),
    ("jayhun_kino", "sahro", ["14:30", "21:00"], 35000, None, "VIP zal"),
    ("jayhun_kino", "bekat", ["12:00", "18:30"], 35000, None, "1-zal"),
    ("jayhun_kino", "sayyoh", ["10:30"], 35000, None, "1-zal"),
    ("drama", "tohir", ["18:00", "20:00"], 30000, None, "Katta sahna"),
    ("drama", "kelinlar", ["16:00"], 25000, None, "Katta sahna"),
    ("drama", "baliqcha", ["11:00", "13:00"], 15000, None, "Kichik sahna"),
    ("qogirchoq", "baliqcha", ["11:00"], 15000, None, None),
    ("madaniyat", "kelinlar", ["19:00"], 40000, [1, 3, 5], "Katta zal"),
    ("madaniyat", "tohir", ["19:00"], 40000, [2, 6], "Katta zal"),
]

# venue -> [(section, title, days, start, months, group, price)]
_LANG_S = ("Tillar", "Языки", "Languages")
_MATH_S = ("Aniq fanlar", "Точные науки", "Sciences")
_IT_S = ("IT", "IT", "IT")
COURSES = {
    "ziyo": [
        (_LANG_S, "Ingliz tili · IELTS", [1, 3, 5], "15:00", 6, 12, 450000),
        (_MATH_S, "Matematika · abituriyentlar", [2, 4, 6], "16:30", 9, 15, 350000),
        (_IT_S, "Dasturlash · Python", [6, 7], "10:00", 4, 10, 500000),
        (_LANG_S, "Rus tili · boshlangʻich", [1, 3, 5], "17:00", 3, 12, 300000),
    ],
    "kafedra": [
        (_MATH_S, "Matematika · abituriyentlar", [1, 3, 5], "14:00", 9, 15, 350000),
        (_MATH_S, "Fizika", [2, 4], "15:30", 6, 12, 380000),
        (_LANG_S, "Ingliz tili · General", [2, 4, 6], "17:00", 6, 12, 400000),
    ],
    "lingva": [
        (_LANG_S, "Ingliz tili · IELTS", [1, 3, 5], "16:00", 6, 10, 400000),
        (_LANG_S, "Nemis tili · A1", [2, 4, 6], "15:00", 5, 10, 450000),
        (_LANG_S, "Koreys tili · TOPIK", [1, 3, 5], "18:00", 6, 12, 420000),
    ],
    "kelajak": [
        (_IT_S, "Dasturlash · Python", [1, 3, 5], "15:00", 6, 10, 500000),
        (_IT_S, "Web dasturlash · Frontend", [2, 4, 6], "15:00", 7, 10, 550000),
        (_IT_S, "Grafik dizayn", [6, 7], "11:00", 4, 12, 500000),
    ],
}

# (venue, author, rating, text, days ago)
TEXT_REVIEWS = [
    ("lola", "Aziza M.", 5, "Taomlari mazali, xizmat tez. Kirish eshigi bozor tomonda, koʻk yozuvi uzoqdan koʻrinadi.", 3),
    ("lola", "Timur K.", 4, "Oilaviy oʻtirishga qulay. Kechqurun joy band boʻladi, oldindan qoʻngʻiroq qilgan maʼqul.", 14),
    ("lola", "Dilnoza R.", 5, "Lagʻmoni zoʻr! Avtobus bekati yonida, topish oson.", 30),
    ("yulduz", "Sardor B.", 5, "Talaba chegirmasi bilan chipta arzon, zal toza.", 5),
    ("drama", "Malika O.", 5, "«Tohir va Zuhra» ajoyib qoʻyilgan, albatta koʻring.", 9),
    ("ziyo", "Bekzod A.", 5, "Birinchi dars bepul ekan, ustozlar kuchli.", 12),
]

_AUTHORS = [
    "Jasur T.", "Nilufar S.", "Otabek R.", "Shahnoza K.", "Sanjar M.", "Madina Y.", "Ulugʻbek D.",
    "Gulnoza A.", "Rustam E.", "Zarina B.", "Farrux N.", "Kamola I.", "Doniyor Q.", "Sevara H.",
]

# Unmet demand (Biznes.dc.html): (demand_key, query, parsed, count)
DEMAND = [
    ("Tushlik 15 000 soʻmgacha", "tushlik 15 000 soʻmgacha", {"tags": ["lunch"], "max_price": 15000, "radius_m": 1500}, 42),
    ("23:00 dan keyin ochiq kafe", "23:00 dan keyin ochiq kafe", {"open_after": "23:00", "category": "kafe"}, 31),
    ("Vegetarian taom", "vegetarian taom", {"tags": ["vegetarian"], "radius_m": 1500}, 12),
    ("Nonushta 10 000 soʻmgacha", "nonushta 10 000 gacha", {"tags": ["breakfast"], "max_price": 10000, "radius_m": 1500}, 6),
]
SEARCHES_OK = [
    ("Tushlik 20 000 soʻmgacha", "tushlik 20 000 soʻmgacha", {"tags": ["lunch"], "max_price": 20000, "radius_m": 1500}, 4, 25),
    ("Kofe 15 000 soʻmgacha", "kofe 15 000 gacha", {"tags": ["coffee"], "max_price": 15000, "radius_m": 1500}, 3, 14),
    (None, "lagʻmon", None, 6, 9),
]

# Lola kafesi business stats (Biznes.dc.html, "Shu hafta"): this week, previous week.
LOLA_EVENTS = {
    VenueEventType.qr_visit: (64, 54),
    VenueEventType.view: (1240, 1138),
    VenueEventType.direction: (186, 166),
    VenueEventType.call: (23, 22),
}


# ---------------------------------------------------------------------------- ratings


async def recompute_ratings(session: AsyncSession, venue_ids: list[int] | None = None) -> None:
    """Set ``rating_avg``/``rating_count`` from published reviews (all venues by default)."""
    stmt = (
        select(Review.venue_id, func.avg(Review.rating), func.count(Review.id))
        .where(Review.status == ReviewStatus.published)
        .group_by(Review.venue_id)
    )
    if venue_ids is not None:
        stmt = stmt.where(Review.venue_id.in_(venue_ids))
    stats = {vid: (float(avg), int(cnt)) for vid, avg, cnt in (await session.execute(stmt)).all()}
    ids = venue_ids if venue_ids is not None else list((await session.execute(select(Venue.id))).scalars())
    for vid in ids:
        avg, cnt = stats.get(vid, (0.0, 0))
        await session.execute(
            update(Venue).where(Venue.id == vid).values(rating_avg=round(avg, 2), rating_count=cnt)
        )


def _background_ratings(rng: random.Random, n: int, target_sum: int) -> list[int]:
    """``n`` ratings 1..5 summing to ``target_sum`` (clamped), mostly 4-5."""
    target_sum = max(n, min(5 * n, target_sum))
    ratings = [5] * n
    deficit = 5 * n - target_sum
    while deficit > 0:
        i = rng.randrange(n)
        if ratings[i] > 1:
            ratings[i] -= 1
            deficit -= 1
    return ratings


# ---------------------------------------------------------------------------- seed


async def seed(session: AsyncSession, *, now: datetime | None = None) -> bool:
    """Insert the demo data. Returns False (and does nothing) if it is already there."""
    exists = (await session.execute(select(City.id).where(City.slug == CITY_SLUG))).scalar_one_or_none()
    if exists is not None:
        return False

    tz = ZoneInfo(get_settings().timezone)
    now = (now or datetime.now(timezone.utc)).astimezone(tz)
    today = now.date()
    rng = random.Random(20261220)

    def ago(**kw) -> datetime:
        return now - timedelta(**kw)

    def today_at(hhmm: str) -> datetime:
        h, m = map(int, hhmm.split(":"))
        return min(now, datetime.combine(today, time(h, m), tzinfo=tz))

    # -- city, categories
    city = City(slug=CITY_SLUG, name=_i18n("Urganch", "Ургенч", "Urgench"), lat=CENTER[0], lng=CENTER[1], sort=0)
    session.add(city)
    cats: dict[str, Category] = {}
    for i, (slug, kind, uz, ru, en, icon) in enumerate(CATEGORIES):
        cats[slug] = Category(slug=slug, kind=kind, name=_i18n(uz, ru, en), icon=icon, sort=i + 1)
        session.add(cats[slug])
    await session.flush()

    # -- users
    admin = User(phone="+998900000000", name="Admin", role=UserRole.admin, city_id=city.id, lang=Lang.uz)
    owner = User(phone="+998900000001", name="Lola kafesi egasi", role=UserRole.owner, city_id=city.id, lang=Lang.uz)
    student = User(phone="+998900000002", name="Dilnoza R.", role=UserRole.user, city_id=city.id, lang=Lang.uz)
    session.add_all([admin, owner, student])
    await session.flush()
    session.add(
        StudentProfile(user_id=student.id, full_name="Dilnoza R.", university="UrDU", course_year=1,
                       status=StudentStatus.verified, verified_at=ago(days=20))
    )

    # -- venues
    venues: dict[str, Venue] = {}
    for n, spec in enumerate(VENUES):
        lat, lng = _at(spec["d"], spec["b"])
        transit = spec.get("transit")
        v = Venue(
            city_id=city.id,
            category_id=cats[spec["cat"]].id,
            name=_i18n(*spec["name"]),
            description=_i18n(*spec["description"]) if spec.get("description") else None,
            landmark=_i18n(*spec["landmark"]) if spec.get("landmark") else None,
            address=_address(spec["street"], spec["no"]),
            lat=lat,
            lng=lng,
            phone=spec.get("phone") or f"+998 62 000 00 {n:02d}",
            hours=spec.get("hours"),
            always_open=spec.get("always_open", False),
            transit_stop=_i18n(*transit[0]) if transit else None,
            transit_stop_distance_m=transit[1] if transit else None,
            transit_routes=list(transit[2]) if transit else [],
            student_discount_percent=spec.get("discount"),
            discount_note=_i18n(*spec["discount_note"]) if spec.get("discount_note") else None,
            discount_hours=spec.get("discount_hours"),
            price_from=spec.get("price_from"),
            price_unit=spec.get("unit"),
            is_free=spec.get("is_free", False),
            tags=list(spec.get("tags", [])),
            is_verified=spec.get("verified", False),
            rating_avg=0.0,
            rating_count=0,
            listing_updated_at=ago(days=rng.randint(1, 10)),
            is_active=True,
        )
        venues[spec["key"]] = v
        session.add(v)
    lola = venues["lola"]
    lola.owner_id = owner.id
    lola.subscription_plan = "start"
    lola.subscription_until = now + timedelta(days=12, hours=1)
    lola.listing_updated_at = ago(days=2)
    venues["sohil"].listing_updated_at = today_at("09:00")
    venues["nur"].listing_updated_at = today_at("09:00")
    venues["bahor"].listing_updated_at = ago(days=7)
    venues["yulduz"].listing_updated_at = today_at("09:00")
    venues["drama"].listing_updated_at = today_at("10:00")
    venues["ziyo"].listing_updated_at = ago(days=7)
    await session.flush()

    # -- menus
    for key, sections in MENUS.items():
        for s_i, (sec_name, items) in enumerate(sections):
            sec = MenuSection(venue_id=venues[key].id, name=_i18n(*sec_name), sort=s_i)
            sec.items = [
                MenuItem(
                    name=_i18n(name),
                    description=_i18n(desc) if desc else None,
                    price=price,
                    tags=list(tags),
                    discount_eligible=eligible,
                    price_updated_at=ago(days=age) if age else today_at("09:00"),
                    is_available=True,
                    sort=i,
                )
                for i, (name, desc, price, tags, eligible, age) in enumerate(items)
            ]
            session.add(sec)

    # -- shows + sessions (next 7 days, starting today, local time)
    shows: dict[str, Show] = {}
    for key, (kind, title, genre, minutes, age) in SHOWS.items():
        shows[key] = Show(kind=kind, title=_i18n(*title), genre=_i18n(*genre), duration_min=minutes, age_rating=age)
        session.add(shows[key])
    await session.flush()
    for vkey, skey, times, price, offsets, hall in SCHEDULE:
        for off in offsets if offsets is not None else range(7):
            day = today + timedelta(days=off)
            for hhmm in times:
                h, m = map(int, hhmm.split(":"))
                session.add(
                    Session(
                        venue_id=venues[vkey].id,
                        show_id=shows[skey].id,
                        starts_at=datetime.combine(day, time(h, m), tzinfo=tz),
                        price=price,
                        hall=hall,
                    )
                )

    # -- courses
    for vkey, courses in COURSES.items():
        sections: dict[str, CourseSection] = {}
        for sec_name, *_ in courses:
            if sec_name[0] not in sections:
                sections[sec_name[0]] = CourseSection(venue_id=venues[vkey].id, name=_i18n(*sec_name), sort=len(sections))
                session.add(sections[sec_name[0]])
        await session.flush()
        for i, (sec_name, title, days, start, months, group, price) in enumerate(courses):
            h, m = map(int, start.split(":"))
            session.add(
                Course(
                    venue_id=venues[vkey].id,
                    section_id=sections[sec_name[0]].id,
                    title=_i18n(title),
                    days=list(days),
                    start_time=time(h, m),
                    duration_months=months,
                    max_group=group,
                    price_monthly=price,
                    is_active=True,
                    sort=i,
                )
            )
    await session.flush()

    # -- reviews: written ones from the designs + rating-only ones to match the design counts
    review_rows: list[dict] = []
    for vkey, author, rating, text_, days in TEXT_REVIEWS:
        review_rows.append(dict(venue_id=venues[vkey].id, user_id=None, author_name=author, rating=rating,
                                text=text_, status=ReviewStatus.published, created_at=ago(days=days, hours=3)))
    for spec in VENUES:
        written = [r for r in TEXT_REVIEWS if r[0] == spec["key"]]
        n = spec["count"] - len(written)
        if n <= 0:
            continue
        target = round(spec["rating"] * spec["count"]) - sum(r[2] for r in written)
        for rating in _background_ratings(rng, n, target):
            review_rows.append(dict(
                venue_id=venues[spec["key"]].id, user_id=None, author_name=rng.choice(_AUTHORS), rating=rating,
                text=None, status=ReviewStatus.published,
                created_at=ago(days=rng.randint(35, 420), minutes=rng.randint(0, 1440)),
            ))
    await session.execute(insert(Review), review_rows)
    await session.flush()
    await recompute_ratings(session)

    # -- favorites of the demo student (Saqlangan.dc.html)
    for key in ("lola", "yulduz", "sahro", "ziyo", "drama", "bog"):
        session.add(Favorite(user_id=student.id, venue_id=venues[key].id))

    # -- analytics events
    week = 7 * 24 * 3600
    event_rows: list[dict] = []
    for etype, (cur, prev) in LOLA_EVENTS.items():
        for _ in range(cur):
            event_rows.append(dict(venue_id=lola.id, type=etype, created_at=now - timedelta(seconds=rng.randint(60, week - 60))))
        for _ in range(prev):
            event_rows.append(dict(venue_id=lola.id, type=etype,
                                   created_at=now - timedelta(seconds=rng.randint(week + 60, 2 * week - 60))))
    for key, v in venues.items():
        if key == "lola":
            continue
        for etype, hi in ((VenueEventType.view, 120), (VenueEventType.direction, 25), (VenueEventType.call, 6)):
            for _ in range(rng.randint(hi // 4, hi)):
                event_rows.append(dict(venue_id=v.id, type=etype,
                                       created_at=now - timedelta(seconds=rng.randint(60, 2 * week))))
    await session.execute(insert(VenueEvent), event_rows)

    # -- search logs (unmet demand around Lola kafesi + some successful searches)
    log_rows: list[dict] = []

    def jitter(lat: float, lng: float, meters: float = 400) -> tuple[float, float]:
        return (lat + rng.uniform(-meters, meters) / 111_320,
                lng + rng.uniform(-meters, meters) / (111_320 * math.cos(math.radians(lat))))

    for key_, query, parsed, count in DEMAND:
        for _ in range(count):
            la, ln = jitter(lola.lat, lola.lng)
            log_rows.append(dict(city_id=city.id, query=query, parsed=parsed, demand_key=key_, results_count=0,
                                 lat=la, lng=ln, created_at=now - timedelta(seconds=rng.randint(60, week - 3600))))
    for key_, query, parsed, results, count in SEARCHES_OK:
        for _ in range(count):
            la, ln = jitter(*CENTER, meters=1500)
            log_rows.append(dict(city_id=city.id, query=query, parsed=parsed, demand_key=key_, results_count=results,
                                 lat=la, lng=ln, created_at=now - timedelta(seconds=rng.randint(60, 2 * week))))
    await session.execute(insert(SearchLog), log_rows)

    # -- a few admin inbox items
    ziyo_ielts = (
        await session.execute(
            select(Course.id).where(Course.venue_id == venues["ziyo"].id).order_by(Course.sort).limit(1)
        )
    ).scalar_one()
    session.add(Enrollment(course_id=ziyo_ielts, user_id=student.id, name="Dilnoza R.", phone="+998900000002",
                           note="Kechki guruh boʻlsa yaxshi", status=RequestStatus.new))
    session.add(BusinessRequest(user_id=None, venue_name="Anor kafesi", category_id=cats["kafe"].id,
                                address="Xonqa koʻchasi, 88 (demo)", landmark="Bozor yonida",
                                contact_name="Demo egasi", phone="+998900000003",
                                note="Demo soʻrov", status=RequestStatus.new))
    session.add(Feedback(user_id=student.id, contact="+998900000002", message="Demo: ilova juda qulay, rahmat!"))

    await session.commit()
    return True


# ---------------------------------------------------------------------------- CLI


async def init_schema(reset: bool = False) -> None:
    async with engine.begin() as conn:
        await conn.execute(text("CREATE EXTENSION IF NOT EXISTS postgis"))
        if reset:
            await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)
        await apply_schema_upgrades(conn)


async def _main(reset: bool, schema_only: bool) -> None:
    from app import models  # noqa: F401  (register tables)

    try:
        await init_schema(reset)
        if schema_only:
            print("schema ready")
            return
        async with SessionLocal() as s:
            created = await seed(s)
        print("demo data added" if created else f"city {CITY_SLUG!r} already exists — nothing to do")
    finally:
        await engine.dispose()


def main() -> None:
    p = argparse.ArgumentParser(description="Yonimda demo data (Urganch)")
    p.add_argument("--reset", action="store_true", help="DROP all tables and recreate them first (deletes everything!)")
    p.add_argument("--schema-only", action="store_true", help="only create the postgis extension and tables")
    args = p.parse_args()
    asyncio.run(_main(args.reset, args.schema_only))


if __name__ == "__main__":
    main()
