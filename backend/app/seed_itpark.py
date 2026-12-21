"""DEMO DATA around Urgench IT Park (Pahlavon Mahmud koʻchasi 6) for live demos.

Venue names and coordinates are real places from OpenStreetMap (© OpenStreetMap
contributors, ODbL). Everything else — descriptions, menus, prices, courses, shows,
sessions, reviews, statistics — is INVENTED demo content that shows how the app looks
once business owners fill in their listings. Phone numbers are placeholders
(+998 62 000 0x xx for venues, +998 90 000 xx xx for demo users) and must never be
dialled or replaced with guesses. Delete this data before the real launch.

Usage::

    python -m app.seed_itpark      # wipe old demo venues of "urganch" + insert the IT Park demo

What it does:

* deletes the invented venues of ``app.seed`` (Lola kafesi, ...) and its own previous
  venues (tagged ``"demo"``) with everything hanging off them (photos, menus, sessions,
  courses, enrollments, favorites, reviews, events, demo search logs);
* keeps the city, categories, users and student profiles (creates the city/categories
  when the database is empty);
* inserts ~38 venues near IT Park with menus, courses, shows, reviews and photos
  (copied from ``backend/demo_media`` into ``{MEDIA_DIR}/demo``), a business owner
  (+998 90 000 00 01) with three venues and 60 days of statistics, and a verified
  student (+998 90 000 00 02).

Re-running it replaces the previous run's data.
"""

from __future__ import annotations

import asyncio
import math
import random
import shutil
from datetime import datetime, time, timedelta, timezone
from pathlib import Path
from zoneinfo import ZoneInfo

from sqlalchemy import delete, exists, insert, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app import seed as base_seed
from app.budget import demand_key, parse_budget
from app.config import get_settings
from app.db import SessionLocal, engine
from app.models import (
    Category,
    City,
    Course,
    CourseSection,
    Enrollment,
    Favorite,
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
    VenuePhoto,
)
from app.seed import CATEGORIES, CENTER, CITY_SLUG, _i18n, recompute_ratings

ITPARK = (41.5584192, 60.6218376)
DEMO_TAG = "demo"
DEMO_MEDIA_DIR = Path(__file__).resolve().parent.parent / "demo_media"

OWNER_PHONE = "+998900000001"
STUDENT_PHONE = "+998900000002"


# ---------------------------------------------------------------------------- helpers


def _haversine(a: tuple[float, float], b: tuple[float, float]) -> float:
    lat1, lng1, lat2, lng2 = map(math.radians, (*a, *b))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lng2 - lng1) / 2) ** 2
    return 2 * 6_371_000 * math.asin(math.sqrt(h))


def _every(a: str, b: str) -> list:
    return [[[a, b]] for _ in range(7)]


def _days(a: str, b: str, closed: tuple[int, ...] = ()) -> list:
    """Monday=0 ... Sunday=6 in ``closed``."""
    return [None if i in closed else [[a, b]] for i in range(7)]


def _t(x: tuple | None) -> dict | None:
    return _i18n(*x) if x else None


_STREETS = {
    "Pahlavon Mahmud": ("ул. Пахлавана Махмуда", "Pahlavon Mahmud St"),
    "Al-Xorazmiy": ("ул. Аль-Хорезми", "Al-Khwarizmi St"),
    "Abdugʻozi Bahodirxon": ("ул. Абулгази Бахадурхана", "Abulghazi Bahadurkhan St"),
    "Gurlan": ("ул. Гурленская", "Gurlan St"),
    "Xonqa": ("ул. Ханкинская", "Xonqa St"),
    "Avesto": ("ул. Авесто", "Avesto St"),
    "Oʻzbekiston": ("ул. Узбекистанская", "Uzbekiston St"),
    "Tinchlik": ("ул. Тинчлик", "Tinchlik St"),
    "Ulugʻbek": ("ул. Улугбека", "Ulugbek St"),
    "Mustaqillik": ("ул. Мустакиллик", "Mustaqillik St"),
    "Hamid Olimjon": ("ул. Хамида Алимджана", "Hamid Olimjon St"),
}


def _address(street: str, no: str | int) -> dict[str, str]:
    ru, en = _STREETS[street]
    return {"uz": f"{street} koʻchasi, {no}", "ru": f"{ru}, {no}", "en": f"{no} {en}"}


class _Media:
    """Copies demo photos into ``{media_dir}/demo`` and returns their stored URLs."""

    def __init__(self, src: Path, media_dir: Path) -> None:
        self.src = src
        self.dest = media_dir / "demo"
        self.cache: dict[str, str | None] = {}

    def _one(self, name: str) -> str | None:
        if name in self.cache:
            return self.cache[name]
        url = None
        f = self.src / f"{name}.jpg"
        if f.is_file():
            try:
                self.dest.mkdir(parents=True, exist_ok=True)
                target = self.dest / f.name
                if not target.is_file() or target.stat().st_size != f.stat().st_size:
                    shutil.copyfile(f, target)
                url = f"demo/{f.name}"
            except OSError:
                url = None
        self.cache[name] = url
        return url

    def get(self, spec: str | tuple[str, ...] | None) -> str | None:
        """``spec`` is a file name (without .jpg) or a tuple of alternatives, best first."""
        if not spec:
            return None
        for name in (spec,) if isinstance(spec, str) else spec:
            url = self._one(name)
            if url:
                return url
        return None


# ---------------------------------------------------------------------------- dishes

# key: (uz, ru, en, description (uz, ru, en), tags, photo)
# Tags drive the budget search. Somsa/bread are "snack" on purpose (not lunch/breakfast)
# so the unmet-demand searches below ("tushlik 15 000", "nonushta 10 000") stay unmet.
L, D, LD = ["lunch"], ["dinner"], ["lunch", "dinner"]
DISHES: dict[str, tuple] = {
    # national / Khorezm
    "osh": ("Osh", "Плов", "Plov", ("Devzira guruch, qoʻy goʻshti, bedana tuxumi", "Рис девзира, баранина, перепелиное яйцо", "Devzira rice, lamb, quail egg"), L, "osh"),
    "osh_toy": ("Toʻy oshi", "Свадебный плов", "Wedding plov", ("Ertalabki toʻy oshi, qazi bilan", "Утренний свадебный плов с казы", "Morning wedding plov with qazi"), L, "osh"),
    "osh_katta": ("Choyxona oshi (katta porsiya)", "Плов чайханский (большая порция)", "Teahouse plov (large)", ("Ikki kishilik, goʻshti koʻp", "На двоих, много мяса", "For two, extra meat"), L, "osh"),
    "osh_yarim": ("Osh (yarim porsiya)", "Плов (полпорции)", "Plov (half portion)", ("Talabalar uchun", "Для студентов", "Student size"), L, "osh"),
    "osh_qazi": ("Qazili osh", "Плов с казы", "Plov with qazi", ("Ot goʻshtidan qazi qoʻshilgan", "С конской колбасой казы", "With horse-meat qazi"), L, "osh"),
    "lagmon": ("Lagʻmon", "Лагман", "Lagman", ("Qoʻlda choʻzilgan ugra, mol goʻshti", "Тянутая лапша, говядина", "Hand-pulled noodles, beef"), LD, "lagmon"),
    "lagmon_qovurma": ("Qovurma lagʻmon", "Жареный лагман", "Fried lagman", ("Qovurilgan ugra, sabzavotlar", "Жареная лапша с овощами", "Fried noodles with vegetables"), LD, "lagmon"),
    "shivit": ("Shivit oshi", "Шивит оши", "Shivit oshi", ("Shivitli koʻk ugra, qatiq va qovurma bilan", "Зелёная лапша с укропом, с катыком и жаркое", "Green dill noodles with yoghurt and stew"), L, "shivit_oshi"),
    "tuxum_barak": ("Tuxum barak", "Тухум барак", "Tukhum barak", ("Tuxumli chuchvara, 12 dona, qatiq bilan", "Пельмени с яйцом, 12 шт., с катыком", "Egg dumplings, 12 pcs, with yoghurt"), LD, "tuxum_barak"),
    "gulli_xonim": ("Gulli xonim", "Гулли хоним", "Gulli khonim", ("Bugʻda pishgan xamir, goʻsht va oshqovoq", "Паровые рулеты с мясом и тыквой", "Steamed rolls with meat and pumpkin"), LD, None),
    "govurma": ("Gʻovurma", "Говурма", "Govurma", ("Qoʻy goʻshti, kartoshka, Xorazmcha", "Баранина с картофелем по-хорезмски", "Khorezm lamb and potato stew"), LD, None),
    "xorazm_somsa": ("Xorazm somsasi", "Хорезмская самса", "Khorezm samsa", ("Tandirda, qoʻy goʻshti va dumba", "Из тандыра, баранина и курдюк", "Tandoor-baked, lamb"), ["snack"], "somsa"),
    "somsa": ("Somsa", "Самса", "Samsa", ("Tandir somsa, 1 dona", "Самса из тандыра, 1 шт.", "Tandoor samsa, 1 pc"), ["snack"], "somsa"),
    "manti": ("Manti", "Манты", "Manti", ("5 dona, qatiq bilan", "5 шт., с катыком", "5 pcs, with yoghurt"), LD, "manti"),
    "chuchvara": ("Chuchvara", "Чучвара", "Chuchvara", ("Qaynatma, qatiq bilan", "Отварная, с катыком", "Boiled, with yoghurt"), LD, "chuchvara"),
    "norin": ("Norin", "Нарын", "Norin", ("Ot goʻshti, qoʻlda kesilgan xamir", "Конина, тонко нарезанное тесто", "Horse meat, hand-cut noodles"), L, "norin"),
    "shorva": ("Shoʻrva", "Шурпа", "Shurpa", ("Qoʻy goʻshti, sabzavotlar", "Баранина, овощи", "Lamb, vegetables"), LD, None),
    "mastava": ("Mastava", "Мастава", "Mastava", ("Guruchli shoʻrva, qatiq bilan", "Рисовый суп с катыком", "Rice soup with yoghurt"), L, None),
    "moshxorda": ("Moshxoʻrda", "Машхурда", "Mashkhurda", ("Moshli shoʻrva", "Суп с машем", "Mung bean soup"), L, None),
    "qozon_kabob": ("Qozon kabob", "Казан-кебаб", "Kazan kebab", ("Qoʻy goʻshti va kartoshka, 2 kishilik", "Баранина с картофелем, на двоих", "Lamb and potatoes, for two"), D, None),
    "grechka": ("Grechka goʻsht bilan", "Гречка с мясом", "Buckwheat with meat", ("Mol goʻshti sousi bilan", "С подливой из говядины", "With beef gravy"), L, None),
    "kotlet": ("Kotlet pyure bilan", "Котлета с пюре", "Cutlet with mash", ("2 dona kotlet, kartoshka pyuresi", "2 котлеты, картофельное пюре", "2 cutlets, mashed potatoes"), L, None),
    "pirojki": ("Pirojki", "Пирожки", "Pirozhki", ("Kartoshkali, 1 dona", "С картошкой, 1 шт.", "Potato, 1 pc"), ["snack"], None),
    "patir": ("Patir non", "Патир", "Patir bread", ("Tandirdan issiq", "Горячий из тандыра", "Hot from the tandoor"), ["snack"], "patir_non"),
    "qazi": ("Qazi (100 g)", "Казы (100 г)", "Qazi (100 g)", ("Uy usulida tayyorlangan", "Домашнего приготовления", "Home-made"), ["snack"], None),
    # grill
    "shashlik": ("Shashlik", "Шашлык", "Shashlik", ("Qoʻy goʻshti, 1 six", "Баранина, 1 шампур", "Lamb, 1 skewer"), LD, "shashlik"),
    "shashlik_tovuq": ("Tovuq shashlik", "Шашлык из курицы", "Chicken shashlik", ("1 six, marinadlangan", "1 шампур, маринованный", "1 skewer, marinated"), D, "shashlik"),
    "shashlik_jigar": ("Jigar shashlik", "Шашлык из печени", "Liver shashlik", ("1 six, dumba bilan", "1 шампур, с курдюком", "1 skewer, with fat"), D, "shashlik"),
    "shashlik_assorti": ("Shashlik assorti", "Шашлык ассорти", "Mixed shashlik", ("6 six, sabzavotlar bilan", "6 шампуров с овощами", "6 skewers with vegetables"), D, "shashlik"),
    "kabob": ("Qiyma kabob", "Люля-кебаб", "Lula kebab", ("2 six, piyoz va non bilan", "2 шампура, с луком и лепёшкой", "2 skewers, with onion and bread"), LD, "kabob"),
    "mtsvadi": ("Mtsvadi", "Мцвади", "Mtsvadi", ("Gruzincha shashlik, toʻngʻiz goʻshtisiz, mol goʻshti", "Шашлык по-грузински из говядины", "Georgian beef skewer"), LD, "shashlik"),
    "baliq": ("Qovurilgan baliq", "Жареная рыба", "Fried fish", ("Amudaryo sazani, 500 g", "Сазан из Амударьи, 500 г", "Amu Darya carp, 500 g"), LD, "fried_fish"),
    "tovuq": ("Qovurilgan tovuq", "Жареная курица", "Fried chicken", ("4 boʻlak, sous bilan", "4 куска, с соусом", "4 pieces, with sauce"), ["lunch", "dinner", "fast_food"], "fried_chicken"),
    "qanotcha": ("Tovuq qanotchalari", "Куриные крылышки", "Chicken wings", ("8 dona, BBQ sous", "8 шт., соус BBQ", "8 pcs, BBQ sauce"), ["dinner", "fast_food"], "fried_chicken"),
    "tabaka": ("Tovuq tabaka", "Цыплёнок табака", "Chicken tabaka", ("Butun joʻja, sarimsoq sousi", "Целый цыплёнок, чесночный соус", "Whole chicken, garlic sauce"), D, "fried_chicken"),
    # salads
    "achchiq": ("Achchiq-chuchuk", "Ачичук", "Achichuk salad", ("Pomidor, piyoz, qalampir", "Помидоры, лук, перец", "Tomato, onion, pepper"), ["salad"], "achchiq_chuchuk"),
    "sezar": ("Sezar salati", "Салат «Цезарь»", "Caesar salad", ("Tovuq, aysberg, parmezan", "Курица, айсберг, пармезан", "Chicken, iceberg, parmesan"), ["salad"], "salad"),
    "olivye": ("Olivye", "Оливье", "Olivier salad", ("Klassik", "Классический", "Classic"), ["salad"], "salad"),
    "svejiy": ("Sabzavotli salat", "Овощной салат", "Vegetable salad", ("Bodring, pomidor, koʻkatlar", "Огурцы, помидоры, зелень", "Cucumber, tomato, herbs"), ["salad"], "salad"),
    "gruzin_salat": ("Yongʻoqli gruzin salati", "Грузинский салат с орехами", "Georgian walnut salad", ("Pomidor, bodring, yongʻoq sousi", "Помидоры, огурцы, ореховый соус", "Tomato, cucumber, walnut dressing"), ["salad"], "salad"),
    "turp": ("Turp salati", "Салат из редьки", "Radish salad", ("Qatiq bilan", "С катыком", "With yoghurt"), ["salad"], None),
    "grill_sabzavot": ("Grill sabzavotlar", "Овощи гриль", "Grilled vegetables", ("Qalampir, baqlajon, qovoqcha", "Перец, баклажан, кабачок", "Pepper, aubergine, courgette"), ["salad"], "salad"),
    # fast food
    "lavash": ("Lavash", "Лаваш", "Lavash", ("Tovuq goʻshti, pomidor, chips", "Курица, помидоры, чипсы", "Chicken, tomato, crisps"), ["lunch", "fast_food"], "lavash"),
    "lavash_pishloq": ("Pishloqli lavash", "Лаваш с сыром", "Cheese lavash", ("Tovuq, ikki xil pishloq", "Курица, два вида сыра", "Chicken, two cheeses"), ["lunch", "fast_food"], "lavash"),
    "lavash_mol": ("Mol goʻshtli lavash", "Лаваш с говядиной", "Beef lavash", ("Mol goʻshti, achchiq sous", "Говядина, острый соус", "Beef, hot sauce"), ["lunch", "fast_food"], "lavash"),
    "lavash_mini": ("Mini lavash", "Мини-лаваш", "Mini lavash", ("Tovuq goʻshti, kichik", "Курица, маленький", "Chicken, small"), ["lunch", "fast_food"], "lavash"),
    "donar": ("Donar", "Донар", "Doner", ("Tovuq goʻshti, non ichida", "Курица в лепёшке", "Chicken in flatbread"), ["lunch", "fast_food"], "lavash"),
    "gamburger": ("Gamburger", "Гамбургер", "Hamburger", ("Mol goʻshti kotleti, salat, sous", "Говяжья котлета, салат, соус", "Beef patty, lettuce, sauce"), ["lunch", "fast_food"], "burger"),
    "chizburger": ("Chizburger", "Чизбургер", "Cheeseburger", ("Mol goʻshti, chedder pishlogʻi", "Говядина, чеддер", "Beef, cheddar"), ["lunch", "fast_food"], "burger"),
    "texas_burger": ("Texas dabl burger", "Техас дабл бургер", "Texas double burger", ("Ikki kotlet, bekon, BBQ sous", "Две котлеты, бекон из говядины, BBQ", "Two patties, beef bacon, BBQ"), ["lunch", "dinner", "fast_food"], "burger"),
    "tovuq_burger": ("Tovuqli burger", "Чикенбургер", "Chicken burger", ("Qarsildoq tovuq, salat", "Хрустящая курица, салат", "Crispy chicken, lettuce"), ["lunch", "fast_food"], "burger"),
    "hotdog": ("Hot-dog", "Хот-дог", "Hot dog", ("Sosiska, bulka, sous", "Сосиска, булочка, соус", "Sausage, bun, sauce"), ["fast_food"], "hotdog"),
    "fri": ("Kartoshka fri", "Картофель фри", "French fries", ("Oʻrta porsiya", "Средняя порция", "Medium"), ["fast_food", "snack"], None),
    "piyoz_halqa": ("Piyoz halqalari", "Луковые кольца", "Onion rings", ("8 dona", "8 шт.", "8 pcs"), ["fast_food", "snack"], None),
    # pizza
    "pitsa_margarita": ("Pitsa Margarita", "Пицца Маргарита", "Margherita pizza", ("30 sm, mozzarella, pomidor", "30 см, моцарелла, томаты", "30 cm, mozzarella, tomato"), LD, "pizza"),
    "pitsa_pepperoni": ("Pitsa Pepperoni", "Пицца Пепперони", "Pepperoni pizza", ("30 sm, mol goʻshtidan pepperoni", "30 см, пепперони из говядины", "30 cm, beef pepperoni"), LD, "pizza"),
    "pitsa_4": ("Pitsa Toʻrt pishloq", "Пицца Четыре сыра", "Four cheese pizza", ("30 sm", "30 см", "30 cm"), LD, "pizza"),
    "pitsa_assorti": ("Pitsa Assorti", "Пицца Ассорти", "Assorted pizza", ("35 sm, goʻsht va qoʻziqorin", "35 см, мясо и грибы", "35 cm, meat and mushrooms"), LD, "pizza"),
    "pitsa_bbq": ("Pitsa Tovuq BBQ", "Пицца Курица BBQ", "BBQ chicken pizza", ("30 sm", "30 см", "30 cm"), LD, "pizza"),
    "pitsa_kichik": ("Pitsa (kichik, 25 sm)", "Пицца (маленькая, 25 см)", "Pizza (small, 25 cm)", ("Margarita yoki pepperoni", "Маргарита или пепперони", "Margherita or pepperoni"), LD, "pizza"),
    # sushi
    "roll_kaliforniya": ("Kaliforniya roll", "Калифорния ролл", "California roll", ("8 dona, krab, avokado", "8 шт., краб, авокадо", "8 pcs, crab, avocado"), LD, "sushi"),
    "roll_filadelfiya": ("Filadelfiya roll", "Филадельфия ролл", "Philadelphia roll", ("8 dona, losos, pishloq", "8 шт., лосось, сыр", "8 pcs, salmon, cheese"), LD, "sushi"),
    "roll_tempura": ("Tempura roll", "Темпура ролл", "Tempura roll", ("8 dona, issiq", "8 шт., тёплый", "8 pcs, warm"), LD, "sushi"),
    "maki_kappa": ("Kappa maki", "Каппа маки", "Kappa maki", ("Bodringli, 6 dona", "С огурцом, 6 шт.", "Cucumber, 6 pcs"), LD, "sushi"),
    "maki_sake": ("Sake maki", "Сяке маки", "Sake maki", ("Lososli, 6 dona", "С лососем, 6 шт.", "Salmon, 6 pcs"), LD, "sushi"),
    "set_mini": ("Sushi set «Mini»", "Сет «Мини»", "Mini set", ("16 dona, 1–2 kishiga", "16 шт., на 1–2 человек", "16 pcs, for 1–2"), D, "sushi"),
    "set_talaba": ("Sushi set «Talaba»", "Сет «Студент»", "Student set", ("20 dona", "20 шт.", "20 pcs"), D, "sushi"),
    "set_mir": ("Sushi set «Mir»", "Сет «Мир»", "Mir set", ("32 dona, kompaniya uchun", "32 шт., для компании", "32 pcs, for a group"), D, "sushi"),
    "ramen": ("Ramen", "Рамен", "Ramen", ("Tovuq shoʻrvasi, tuxum, ugra", "Куриный бульон, яйцо, лапша", "Chicken broth, egg, noodles"), LD, None),
    "udon": ("Tovuqli udon", "Удон с курицей", "Chicken udon", ("Qovurilgan ugra, teriyaki", "Жареная лапша, терияки", "Fried noodles, teriyaki"), LD, None),
    # georgian
    "xachapuri_adj": ("Xachapuri po-adjarski", "Хачапури по-аджарски", "Adjarian khachapuri", ("Pishloq, tuxum, sariyogʻ", "Сыр, яйцо, сливочное масло", "Cheese, egg, butter"), LD, "khachapuri"),
    "xachapuri_imer": ("Xachapuri po-imeretinski", "Хачапури по-имеретински", "Imeretian khachapuri", ("Dumaloq, pishloqli", "Круглый, с сыром", "Round, cheese-filled"), LD, "khachapuri"),
    "xinkali": ("Xinkali", "Хинкали", "Khinkali", ("5 dona, mol goʻshti", "5 шт., говядина", "5 pcs, beef"), LD, "manti"),
    "chaxoxbili": ("Chaxoxbili", "Чахохбили", "Chakhokhbili", ("Tovuq, pomidor, koʻkatlar", "Курица, томаты, зелень", "Chicken, tomato, herbs"), LD, None),
    "lobio": ("Lobio", "Лобио", "Lobio", ("Loviya, yongʻoq, ziravorlar", "Фасоль, орехи, специи", "Beans, walnuts, spices"), LD, None),
    # steaks
    "steak_ribay": ("Ribay steyk", "Стейк рибай", "Ribeye steak", ("300 g, mol goʻshti", "300 г, говядина", "300 g beef"), D, "steak"),
    "steak_striploin": ("Striploin steyk", "Стейк стриплойн", "Striploin steak", ("250 g, mol goʻshti", "250 г, говядина", "250 g beef"), D, "steak"),
    "steak_tovuq": ("Tovuq steyk", "Куриный стейк", "Chicken steak", ("Grill, sabzavotlar bilan", "Гриль, с овощами", "Grilled, with vegetables"), LD, "steak"),
    # breakfast / bakery / desserts
    "nonushta": ("Nonushta seti", "Завтрак", "Breakfast set", ("Tuxum, pishloq, quymoq, choy", "Яйца, сыр, оладьи, чай", "Eggs, cheese, pancakes, tea"), ["breakfast"], None),
    "blinchik": ("Blinchiklar", "Блинчики", "Crêpes", ("Asal yoki smetana bilan", "С мёдом или сметаной", "With honey or sour cream"), ["breakfast", "dessert"], None),
    "quymoq": ("Quymoq", "Оладьи", "Fritters", ("Uy usulida, murabbo bilan", "Домашние, с вареньем", "Home-made, with jam"), ["breakfast"], None),
    "omlet": ("Omlet", "Омлет", "Omelette", ("Pomidor va pishloq bilan", "С помидорами и сыром", "With tomato and cheese"), ["breakfast"], None),
    "sendvich": ("Sendvich", "Сэндвич", "Sandwich", ("Tovuq, pishloq, salat", "Курица, сыр, салат", "Chicken, cheese, lettuce"), ["breakfast", "lunch"], None),
    "kruassan": ("Kruassan", "Круассан", "Croissant", ("Sariyogʻli, yangi pishgan", "Сливочный, свежий", "Butter, freshly baked"), ["breakfast", "dessert"], None),
    "bulochka": ("Dolchinli bulochka", "Булочка с корицей", "Cinnamon roll", ("Yangi pishgan", "Свежая", "Fresh"), ["dessert"], None),
    "ponchik": ("Ponchik", "Пончик", "Doughnut", ("Shokoladli", "Шоколадный", "Chocolate"), ["dessert"], "ponchik"),
    "medovik": ("Medovik", "Медовик", "Honey cake", ("1 boʻlak", "1 кусок", "1 slice"), ["dessert"], "cake"),
    "chizkeyk": ("Chizkeyk", "Чизкейк", "Cheesecake", ("Nyu-York, 1 boʻlak", "Нью-Йорк, 1 кусок", "New York, 1 slice"), ["dessert"], "cake"),
    "napoleon": ("Napoleon", "Наполеон", "Napoleon cake", ("1 boʻlak", "1 кусок", "1 slice"), ["dessert"], "cake"),
    "shokolad_tort": ("Shokoladli tort", "Шоколадный торт", "Chocolate cake", ("1 boʻlak", "1 кусок", "1 slice"), ["dessert"], "cake"),
    "tiramisu": ("Tiramisu", "Тирамису", "Tiramisu", ("Klassik", "Классический", "Classic"), ["dessert"], "cake"),
    "brauni": ("Brauni", "Брауни", "Brownie", ("Muzqaymoq bilan", "С мороженым", "With ice cream"), ["dessert"], "cake"),
    "muzqaymoq": ("Muzqaymoq", "Мороженое", "Ice cream", ("3 shar, tanlovga", "3 шарика на выбор", "3 scoops of your choice"), ["dessert"], "ice_cream"),
    "milksheyk": ("Milksheyk", "Милкшейк", "Milkshake", ("Qulupnay, banan yoki shokolad", "Клубника, банан или шоколад", "Strawberry, banana or chocolate"), ["dessert", "drink"], "ice_cream"),
    # drinks
    "kok_choy": ("Koʻk choy", "Зелёный чай", "Green tea", ("1 choynak", "1 чайник", "1 pot"), ["tea", "drink"], "green_tea"),
    "qora_choy": ("Qora choy", "Чёрный чай", "Black tea", ("1 choynak, limon bilan", "1 чайник, с лимоном", "1 pot, with lemon"), ["tea", "drink"], "green_tea"),
    "sencha": ("Yapon choyi Sencha", "Японский чай сенча", "Sencha tea", ("1 choynak", "1 чайник", "1 pot"), ["tea", "drink"], "green_tea"),
    "kompot": ("Kompot", "Компот", "Kompot", ("Uy usulida, 1 litr", "Домашний, 1 л", "Home-made, 1 l"), ["drink"], None),
    "ayron": ("Ayron", "Айран", "Ayran", ("0,4 l", "0,4 л", "0.4 l"), ["drink"], None),
    "kola": ("Coca-Cola 0,5 l", "Coca-Cola 0,5 л", "Coca-Cola 0.5 l", None, ["drink"], None),
    "kola_1l": ("Coca-Cola 1 l", "Coca-Cola 1 л", "Coca-Cola 1 l", None, ["drink"], None),
    "limonad": ("Limonad", "Лимонад", "Lemonade", ("Uy usulida, 0,5 l", "Домашний, 0,5 л", "Home-made, 0.5 l"), ["drink"], "lemonade"),
    "tarxun": ("Tarxun limonadi", "Тархун", "Tarragon lemonade", ("0,5 l", "0,5 л", "0.5 l"), ["drink"], "lemonade"),
    "mojito": ("Mojito (alkogolsiz)", "Мохито (безалкогольный)", "Virgin mojito", ("0,4 l", "0,4 л", "0.4 l"), ["drink"], "lemonade"),
    "espresso": ("Espresso", "Эспрессо", "Espresso", ("30 ml", "30 мл", "30 ml"), ["coffee", "drink"], "coffee"),
    "amerikano": ("Amerikano", "Американо", "Americano", ("250 ml", "250 мл", "250 ml"), ["coffee", "drink"], "coffee"),
    "kapuchino": ("Kapuchino", "Капучино", "Cappuccino", ("300 ml", "300 мл", "300 ml"), ["coffee", "drink"], "cappuccino"),
    "latte": ("Latte", "Латте", "Latte", ("350 ml", "350 мл", "350 ml"), ["coffee", "drink"], "cappuccino"),
    "raf": ("Raf kofe", "Раф", "Raf coffee", ("Vanilli, 300 ml", "Ванильный, 300 мл", "Vanilla, 300 ml"), ["coffee", "drink"], "cappuccino"),
    "muzli_latte": ("Muzli latte", "Айс-латте", "Iced latte", ("400 ml", "400 мл", "400 ml"), ["coffee", "drink"], "cappuccino"),
    "karamel_latte": ("Karamel latte", "Карамельный латте", "Caramel latte", ("350 ml", "350 мл", "350 ml"), ["coffee", "drink"], "cappuccino"),
    "matcha": ("Matcha latte", "Матча латте", "Matcha latte", ("350 ml", "350 мл", "350 ml"), ["tea", "drink"], None),
    "kakao": ("Kakao", "Какао", "Hot chocolate", ("300 ml, zefir bilan", "300 мл, с маршмеллоу", "300 ml, with marshmallows"), ["drink"], None),
}

# ---------------------------------------------------------------------------- sections

S_NAT = ("Milliy taomlar", "Национальные блюда", "National dishes")
S_XOR = ("Xorazm taomlari", "Хорезмские блюда", "Khorezm dishes")
S_GRILL = ("Shashlik va kabob", "Шашлык и кебаб", "Grill")
S_FAST = ("Fast food", "Фастфуд", "Fast food")
S_LAVASH = ("Lavash", "Лаваш", "Lavash")
S_BURGER = ("Burgerlar", "Бургеры", "Burgers")
S_SNACK = ("Gazaklar", "Закуски", "Snacks")
S_SALAD = ("Salatlar", "Салаты", "Salads")
S_DRINK = ("Ichimliklar", "Напитки", "Drinks")
S_COFFEE = ("Kofe", "Кофе", "Coffee")
S_SWEET = ("Shirinliklar", "Десерты", "Desserts")
S_BAKERY = ("Pishiriqlar", "Выпечка", "Bakery")
S_BREAKFAST = ("Nonushta", "Завтраки", "Breakfast")
S_PIZZA = ("Pitsa", "Пицца", "Pizza")
S_ROLLS = ("Rollar", "Роллы", "Rolls")
S_SETS = ("Setlar", "Сеты", "Sets")
S_HOTJP = ("Issiq taomlar", "Горячие блюда", "Hot dishes")
S_GEO = ("Gruzin taomlari", "Грузинская кухня", "Georgian dishes")
S_STEAK = ("Steyklar", "Стейки", "Steaks")
S_SIDES = ("Garnir va salatlar", "Гарниры и салаты", "Sides & salads")
S_FIRST = ("Birinchi taomlar", "Первые блюда", "Soups")
S_SECOND = ("Ikkinchi taomlar", "Вторые блюда", "Main courses")
S_OSH = ("Osh", "Плов", "Plov")
S_EXTRA = ("Qoʻshimcha", "Дополнительно", "Extras")
S_CHICKEN = ("Tovuq va gazaklar", "Курица и закуски", "Chicken & snacks")

# venue key -> [(section, [(dish key, price), ...]), ...]
MENUS: dict[str, list] = {
    "evos": [
        (S_FAST, [("lavash", 32000), ("lavash_pishloq", 36000), ("lavash_mol", 38000), ("donar", 33000),
                  ("gamburger", 30000), ("chizburger", 34000), ("hotdog", 18000)]),
        (S_CHICKEN, [("tovuq", 45000), ("qanotcha", 39000), ("fri", 15000), ("sezar", 30000)]),
        (S_DRINK, [("kola", 9000), ("limonad", 15000), ("kapuchino", 20000), ("kok_choy", 6000)]),
    ],
    "jasmin": [
        (S_BAKERY, [("somsa", 7000), ("patir", 6000), ("ponchik", 8000), ("kruassan", 14000), ("bulochka", 10000)]),
        (S_SWEET, [("muzqaymoq", 15000), ("medovik", 18000), ("chizkeyk", 25000), ("napoleon", 18000), ("milksheyk", 22000)]),
        (S_DRINK, [("kok_choy", 5000), ("amerikano", 15000), ("kapuchino", 20000), ("latte", 22000), ("limonad", 14000)]),
    ],
    "texas": [
        (S_BURGER, [("gamburger", 32000), ("chizburger", 36000), ("texas_burger", 48000), ("tovuq_burger", 33000)]),
        (S_SNACK, [("fri", 15000), ("piyoz_halqa", 16000), ("hotdog", 20000), ("tovuq", 42000), ("lavash", 31000)]),
        (S_DRINK, [("kola", 9000), ("limonad", 15000), ("milksheyk", 25000), ("amerikano", 16000)]),
    ],
    "sabo": [
        (S_NAT, [("osh", 32000), ("lagmon", 30000), ("shivit", 30000), ("tuxum_barak", 27000), ("manti", 28000),
                 ("chuchvara", 26000), ("achchiq", 12000)]),
        (S_GRILL, [("shashlik", 17000), ("shashlik_tovuq", 16000), ("shashlik_jigar", 16000), ("kabob", 22000)]),
        (S_FAST, [("lavash", 30000), ("gamburger", 30000), ("hotdog", 16000), ("fri", 14000)]),
        (S_DRINK, [("kok_choy", 5000), ("amerikano", 15000), ("kapuchino", 19000), ("limonad", 14000), ("kompot", 12000)]),
    ],
    "maxfood": [
        (S_FAST, [("lavash", 28000), ("donar", 27000), ("gamburger", 27000), ("chizburger", 31000), ("hotdog", 15000)]),
        (S_GRILL, [("shashlik", 16000), ("shashlik_tovuq", 16000), ("kabob", 20000), ("tovuq", 40000)]),
        (S_DRINK, [("kola", 8000), ("ayron", 7000), ("kok_choy", 5000), ("limonad", 13000)]),
    ],
    "milliy": [
        (S_XOR, [("shivit", 30000), ("tuxum_barak", 28000), ("xorazm_somsa", 9000), ("gulli_xonim", 25000), ("govurma", 45000)]),
        (S_NAT, [("osh", 35000), ("lagmon", 32000), ("manti", 30000), ("norin", 30000), ("shorva", 28000)]),
        (S_SALAD, [("achchiq", 12000), ("olivye", 18000), ("svejiy", 15000), ("turp", 10000)]),
        (S_DRINK, [("kok_choy", 5000), ("qora_choy", 5000), ("kompot", 12000), ("ayron", 7000)]),
    ],
    "gumbaz": [
        (S_NAT, [("osh", 38000), ("lagmon", 35000), ("manti", 33000), ("qozon_kabob", 65000), ("govurma", 48000)]),
        (S_GRILL, [("shashlik", 20000), ("kabob", 24000), ("shashlik_jigar", 18000), ("shashlik_assorti", 90000)]),
        (S_PIZZA, [("pitsa_margarita", 65000), ("pitsa_pepperoni", 79000), ("gamburger", 38000), ("sezar", 35000)]),
        (S_SWEET, [("medovik", 22000), ("muzqaymoq", 18000), ("kapuchino", 24000), ("kok_choy", 8000)]),
    ],
    "sushimir": [
        (S_ROLLS, [("roll_kaliforniya", 55000), ("roll_filadelfiya", 75000), ("roll_tempura", 60000),
                   ("maki_kappa", 30000), ("maki_sake", 40000)]),
        (S_SETS, [("set_mini", 95000), ("set_talaba", 110000), ("set_mir", 150000), ("sezar", 35000)]),
        (S_HOTJP, [("ramen", 45000), ("udon", 42000), ("tovuq", 48000), ("fri", 18000)]),
        (S_DRINK, [("sencha", 15000), ("kok_choy", 8000), ("limonad", 18000), ("mojito", 22000)]),
    ],
    "grizin": [
        (S_GEO, [("xachapuri_adj", 55000), ("xachapuri_imer", 48000), ("xinkali", 40000), ("chaxoxbili", 58000), ("lobio", 35000)]),
        (S_GRILL, [("mtsvadi", 28000), ("kabob", 26000), ("tabaka", 60000), ("shashlik", 22000)]),
        (S_SALAD, [("gruzin_salat", 30000), ("achchiq", 14000), ("sezar", 35000), ("grill_sabzavot", 28000)]),
        (S_DRINK, [("tarxun", 18000), ("limonad", 18000), ("kok_choy", 8000), ("amerikano", 18000)]),
    ],
    "favvora": [
        (S_GRILL, [("shashlik", 18000), ("shashlik_tovuq", 16000), ("kabob", 22000), ("qozon_kabob", 60000), ("tovuq", 48000)]),
        (S_NAT, [("osh", 35000), ("lagmon", 32000), ("manti", 30000), ("chuchvara", 28000)]),
        (S_SALAD, [("achchiq", 12000), ("sezar", 32000), ("olivye", 20000), ("svejiy", 16000)]),
        (S_SWEET, [("medovik", 20000), ("muzqaymoq", 16000), ("kok_choy", 6000), ("kapuchino", 20000)]),
    ],
    "fayz": [
        (S_NAT, [("osh", 33000), ("lagmon", 30000), ("norin", 30000), ("manti", 28000), ("chuchvara", 26000), ("shorva", 28000)]),
        (S_XOR, [("shivit", 30000), ("tuxum_barak", 27000), ("xorazm_somsa", 8000), ("gulli_xonim", 24000)]),
        (S_SALAD, [("achchiq", 10000), ("svejiy", 14000), ("turp", 10000), ("olivye", 17000)]),
        (S_DRINK, [("kok_choy", 5000), ("qora_choy", 5000), ("kompot", 10000), ("kola", 8000)]),
    ],
    "bellissimo": [
        (S_PIZZA, [("pitsa_margarita", 65000), ("pitsa_pepperoni", 79000), ("pitsa_4", 85000), ("pitsa_assorti", 98000),
                   ("pitsa_bbq", 82000), ("pitsa_kichik", 45000)]),
        (S_SNACK, [("fri", 15000), ("qanotcha", 38000), ("sezar", 32000), ("piyoz_halqa", 16000)]),
        (S_DRINK, [("kola_1l", 14000), ("limonad", 15000), ("kapuchino", 20000), ("kok_choy", 6000)]),
    ],
    "xorazm": [
        (S_XOR, [("shivit", 30000), ("tuxum_barak", 26000), ("xorazm_somsa", 8000), ("gulli_xonim", 25000), ("govurma", 44000)]),
        (S_NAT, [("osh", 33000), ("lagmon", 30000), ("norin", 32000), ("shorva", 28000)]),
        (S_SALAD, [("achchiq", 10000), ("turp", 10000), ("svejiy", 14000), ("patir", 6000)]),
        (S_DRINK, [("kok_choy", 5000), ("qora_choy", 5000), ("kompot", 10000), ("ayron", 7000)]),
    ],
    "premium": [
        (S_COFFEE, [("espresso", 14000), ("amerikano", 18000), ("kapuchino", 24000), ("latte", 26000), ("raf", 28000), ("muzli_latte", 28000)]),
        (S_DRINK, [("kok_choy", 8000), ("matcha", 30000), ("kakao", 22000), ("limonad", 20000)]),
        (S_SWEET, [("chizkeyk", 30000), ("medovik", 25000), ("kruassan", 18000), ("brauni", 22000)]),
        (S_BREAKFAST, [("nonushta", 38000), ("blinchik", 28000), ("sendvich", 32000), ("omlet", 26000)]),
    ],
    "zarhal": [
        (S_NAT, [("osh", 36000), ("lagmon", 33000), ("qozon_kabob", 62000), ("manti", 30000)]),
        (S_XOR, [("shivit", 32000), ("tuxum_barak", 29000), ("gulli_xonim", 26000), ("xorazm_somsa", 9000)]),
        (S_GRILL, [("shashlik", 19000), ("kabob", 23000), ("baliq", 60000), ("shashlik_assorti", 85000)]),
        (S_DRINK, [("kok_choy", 6000), ("kompot", 12000), ("limonad", 15000), ("kola", 9000)]),
    ],
    "caramell": [
        (S_COFFEE, [("espresso", 13000), ("amerikano", 16000), ("kapuchino", 22000), ("latte", 24000), ("karamel_latte", 27000)]),
        (S_SWEET, [("chizkeyk", 28000), ("medovik", 22000), ("muzqaymoq", 18000), ("ponchik", 9000), ("tiramisu", 30000)]),
        (S_DRINK, [("kok_choy", 7000), ("limonad", 18000), ("milksheyk", 26000), ("kakao", 20000)]),
    ],
    "sevinch": [
        (S_NAT, [("osh", 34000), ("lagmon", 31000), ("manti", 29000), ("chuchvara", 27000), ("norin", 31000)]),
        (S_XOR, [("shivit", 31000), ("tuxum_barak", 28000), ("xorazm_somsa", 9000), ("govurma", 45000)]),
        (S_GRILL, [("shashlik", 18000), ("kabob", 22000), ("shashlik_tovuq", 16000), ("baliq", 55000)]),
        (S_DRINK, [("kok_choy", 5000), ("kompot", 12000), ("ayron", 8000), ("limonad", 15000)]),
    ],
    "xochu": [
        (S_STEAK, [("steak_ribay", 165000), ("steak_striploin", 145000), ("steak_tovuq", 65000), ("texas_burger", 55000)]),
        (S_GRILL, [("shashlik", 22000), ("kabob", 25000), ("qanotcha", 40000), ("tovuq", 50000)]),
        (S_SIDES, [("fri", 15000), ("grill_sabzavot", 25000), ("sezar", 35000), ("achchiq", 14000)]),
        (S_DRINK, [("limonad", 18000), ("kok_choy", 7000), ("amerikano", 18000), ("kola", 10000)]),
    ],
    "anna": [
        (S_BREAKFAST, [("nonushta", 30000), ("blinchik", 22000), ("quymoq", 20000), ("omlet", 22000)]),
        (S_GRILL, [("shashlik", 17000), ("shashlik_tovuq", 16000), ("kabob", 21000), ("tovuq", 42000)]),
        (S_SWEET, [("muzqaymoq", 15000), ("medovik", 18000), ("napoleon", 18000), ("milksheyk", 22000)]),
        (S_DRINK, [("amerikano", 15000), ("kapuchino", 19000), ("kok_choy", 5000), ("limonad", 14000)]),
    ],
    "vanilla": [
        (S_BAKERY, [("kruassan", 16000), ("bulochka", 12000), ("ponchik", 9000), ("patir", 7000)]),
        (S_SWEET, [("medovik", 24000), ("chizkeyk", 30000), ("napoleon", 22000), ("shokolad_tort", 26000)]),
        (S_COFFEE, [("amerikano", 17000), ("kapuchino", 23000), ("latte", 25000), ("kakao", 20000)]),
        (S_BREAKFAST, [("nonushta", 35000), ("sendvich", 28000), ("blinchik", 25000), ("omlet", 24000)]),
    ],
    "karat": [
        (S_COFFEE, [("amerikano", 16000), ("kapuchino", 22000), ("latte", 24000), ("muzli_latte", 26000)]),
        (S_GRILL, [("shashlik", 18000), ("kabob", 22000), ("shashlik_tovuq", 16000), ("donar", 30000)]),
        (S_SWEET, [("muzqaymoq", 16000), ("milksheyk", 25000), ("chizkeyk", 27000), ("brauni", 22000)]),
        (S_DRINK, [("limonad", 16000), ("mojito", 22000), ("kok_choy", 6000), ("kola", 9000)]),
    ],
    "oqtepa": [
        (S_LAVASH, [("lavash", 30000), ("lavash_pishloq", 34000), ("lavash_mol", 36000), ("lavash_mini", 22000)]),
        (S_BURGER, [("gamburger", 29000), ("chizburger", 33000), ("donar", 30000), ("hotdog", 17000)]),
        (S_SNACK, [("fri", 14000), ("tovuq", 40000), ("qanotcha", 36000), ("piyoz_halqa", 15000)]),
        (S_DRINK, [("kola", 9000), ("ayron", 8000), ("limonad", 14000), ("kok_choy", 5000)]),
    ],
    "talabalar": [
        (S_FIRST, [("moshxorda", 16000), ("shorva", 18000), ("mastava", 17000), ("lagmon", 22000)]),
        (S_SECOND, [("osh", 24000), ("grechka", 20000), ("kotlet", 20000), ("manti", 20000)]),
        (S_BAKERY, [("somsa", 6000), ("patir", 5000), ("pirojki", 5000), ("achchiq", 8000)]),
        (S_DRINK, [("kok_choy", 5000), ("qora_choy", 5000), ("kompot", 6000), ("ayron", 6000)]),
    ],
    "akbar": [
        (S_OSH, [("osh_toy", 32000), ("osh_katta", 40000), ("osh_yarim", 22000), ("osh_qazi", 45000), ("osh", 34000)]),
        (S_SALAD, [("achchiq", 10000), ("turp", 10000), ("svejiy", 14000), ("olivye", 16000)]),
        (S_EXTRA, [("patir", 6000), ("somsa", 8000), ("norin", 28000), ("qazi", 25000)]),
        (S_DRINK, [("kok_choy", 5000), ("kompot", 10000), ("ayron", 7000), ("kola", 8000)]),
    ],
}

# Which menu items get the student discount, per venue (default: lunch/dinner dishes).
# "all" = every item, "coffee" = coffee/dessert/bakery, "lunch" = lunch-tagged.
DISCOUNT_SCOPE = {
    "sabo": "lunch",
    "jasmin": "coffee",
    "maxfood": "all",
    "milliy": "lunch",
    "xorazm": "lunch",
    "premium": "coffee",
    "caramell": "coffee",
    "talabalar": "all",
}

# Venue style -> interior photo alternatives + review text pool.
STYLE_PHOTO = {
    "fast": ("fastfood_interior", "cafe_interior_2"),
    "national": ("choyxona", "restaurant_interior_1"),
    "restaurant": ("restaurant_interior_1", "restaurant_interior_2"),
    "coffee": ("coffee_shop_interior", "cafe_interior_1"),
    "bakery": ("bakery", "coffee_shop_interior"),
    "cafe": ("cafe_interior_1", "cafe_interior_2", "cafe_interior_3"),
}

# ---------------------------------------------------------------------------- venues

_LUNCH_NOTE = ("tushlik menyusiga", "на обеденное меню", "on the lunch menu")
_COFFEE_NOTE = ("kofe va shirinliklarga", "на кофе и десерты", "on coffee and desserts")
_ALL_NOTE = ("barcha taomlarga", "на все блюда", "on all dishes")
_COURSES_NOTE = ("barcha kurslarga", "на все курсы", "on all courses")

_ITPARK_STOP = (("IT Park bekati", "Остановка «IT Park»", "IT Park stop"), 90, ["2", "7", "19"])
_UNI_STOP = (("Al-Xorazmiy universiteti bekati", "Остановка «Университет Аль-Хорезми»", "Al-Khwarizmi University stop"), 120, ["5", "9", "19"])
_ALX_STOP = (("Al-Xorazmiy koʻchasi bekati", "Остановка «ул. Аль-Хорезми»", "Al-Khwarizmi St stop"), 110, ["1", "5", "12"])
_URDU_STOP = (("UrDU bekati", "Остановка «УрГУ»", "UrSU stop"), 100, ["3", "7", "14"])
_PED_STOP = (("Pedagogika instituti bekati", "Остановка «Пединститут»", "Teachers' Institute stop"), 80, ["2", "14"])
_PARK_STOP = (("Amir Temur bogʻi bekati", "Остановка «Парк Амира Темура»", "Amir Temur Park stop"), 70, ["2", "3", "7"])

VENUES: list[dict] = [
    # =============================================================== food: near IT Park
    dict(key="evos", cat="kafe", style="fast", name=("EVOS", "EVOS", "EVOS"), ll=(41.559452, 60.621955),
         street="Pahlavon Mahmud", no="8", hours=_every("10:00", "02:00"), price_from=35000, unit=PriceUnit.check,
         tags=["late_night", "delivery"], verified=True, plan="standart", transit=_ITPARK_STOP,
         landmark=("IT Park roʻparasida, Yoshlar kutubxonasi yonida", "Напротив IT Park, рядом с молодёжной библиотекой",
                   "Opposite IT Park, next to the Youth Library"),
         desc=("Mashhur lavash va burgerlar tarmogʻining IT Park yonidagi filiali. Kechasi soat 2 gacha ishlaydi, "
               "buyurtmani olib ketish va yetkazib berish bor.",
               "Филиал известной сети лавашей и бургеров рядом с IT Park. Работает до 2 ночи, есть навынос и доставка.",
               "The IT Park branch of the popular lavash and burger chain. Open until 2 am, takeaway and delivery.")),
    dict(key="jasmin", cat="kafe", style="bakery", name=("Jasmin", "Жасмин", "Jasmin"), ll=(41.558609, 60.621314),
         street="Pahlavon Mahmud", no="4", hours=_every("08:00", "22:00"), price_from=20000, unit=PriceUnit.check,
         offer="Choy bepul",
         landmark=("IT Park bilan yonma-yon", "Рядом с IT Park, соседнее здание", "Right next to IT Park"),
         desc=("Nonvoyxona va muzqaymoq kafesi: har tong yangi somsa, patir non va kruassan. "
               "IT Park xodimlari va talabalarning sevimli kofe nuqtasi.",
               "Пекарня и кафе-мороженое: каждое утро свежая самса, патир и круассаны. Любимое место IT Park.",
               "Bakery and ice-cream café: fresh samsa, patir bread and croissants every morning. An IT Park favourite.")),
    dict(key="texas", cat="kafe", style="fast", name=("Texas Burger", "Texas Burger", "Texas Burger"), ll=(41.559383, 60.619328),
         street="Pahlavon Mahmud", no="14", hours=_every("10:00", "00:00"), price_from=40000, unit=PriceUnit.check,
         tags=["late_night"], transit=_ITPARK_STOP,
         landmark=("IT Parkdan 200 m gʻarbda, SABO kafesi yonida", "В 200 м к западу от IT Park, рядом с кафе SABO",
                   "200 m west of IT Park, next to SABO cafe"),
         desc=("Katta suvli burgerlar, BBQ sousli dabl burger va qarsildoq tovuq. Doʻstlar bilan futbol koʻrish uchun ekran bor.",
               "Большие сочные бургеры, дабл с соусом BBQ и хрустящая курица. Есть экран для футбола.",
               "Big juicy burgers, a BBQ double and crispy chicken. Big screen for football nights.")),
    dict(key="sabo", cat="kafe", style="cafe", name=("SABO", "SABO", "SABO"), ll=(41.559497, 60.619089),
         street="Pahlavon Mahmud", no="16", hours=_every("08:00", "23:00"), price_from=35000, unit=PriceUnit.check,
         discount=15, discount_note=_LUNCH_NOTE, discount_hours="11:00-16:00", verified=True, owner=True,
         plan="start", plan_days=12, transit=_ITPARK_STOP, photo_first=("cafe_interior_1",),
         landmark=("IT Park roʻparasida, Texas Burger bilan yonma-yon", "Напротив IT Park, рядом с Texas Burger",
                   "Opposite IT Park, next to Texas Burger"),
         desc=("IT Park roʻparasidagi oilaviy kafe: Xorazm va milliy taomlar, tez tushlik, shashlik va yaxshi kofe. "
               "Talabalar uchun tushlik menyusiga 15% chegirma (11:00–16:00).",
               "Семейное кафе напротив IT Park: хорезмская и национальная кухня, быстрый обед, шашлык и хороший кофе. "
               "Студентам −15% на обеденное меню (11:00–16:00).",
               "Family café opposite IT Park: Khorezm and national dishes, quick lunches, shashlik and good coffee. "
               "Students get 15% off the lunch menu (11:00–16:00).")),
    dict(key="maxfood", cat="kafe", style="fast", name=("Max Food", "Max Food", "Max Food"), ll=(41.559958, 60.618035),
         street="Pahlavon Mahmud", no="20", hours=_every("09:00", "00:00"), price_from=30000, unit=PriceUnit.check,
         discount=10, discount_note=_ALL_NOTE, tags=["late_night"],
         landmark=("IT Parkdan 350 m, Amir Temur bogʻi tomonda", "В 350 м от IT Park, в сторону парка Амира Темура",
                   "350 m from IT Park, towards Amir Temur Park"),
         desc=("Arzon va toʻyimli fast food: lavash, donar va shashlik. Talabalar uchun barcha taomlarga 10% chegirma.",
               "Недорогой и сытный фастфуд: лаваш, донар и шашлык. Студентам −10% на всё меню.",
               "Cheap and filling fast food: lavash, doner and shashlik. 10% off everything for students.")),
    dict(key="milliy", cat="restoran", style="national", name=("Milliy taomlar", "Национальные блюда", "Milliy Taomlar"),
         ll=(41.555276, 60.622755), street="Oʻzbekiston", no="15", hours=_every("09:00", "22:00"),
         price_from=40000, unit=PriceUnit.check, discount=10, discount_note=_LUNCH_NOTE, discount_hours="12:00-15:00",
         verified=True,
         landmark=("Rasmlar galereyasi yonida, IT Parkdan 350 m janubda", "Рядом с картинной галереей, в 350 м к югу от IT Park",
                   "Next to the Art Gallery, 350 m south of IT Park"),
         desc=("Xorazmcha shivit oshi, tuxum barak va gulli xonim — barchasi uy usulida. "
               "Tushlikda tez xizmat, kechqurun oilaviy xonalar.",
               "Хорезмский шивит оши, тухум барак и гулли хоним по-домашнему. Быстрый обед, вечером семейные кабинки.",
               "Khorezm shivit oshi, tukhum barak and gulli khonim, home-style. Fast lunch, family rooms in the evening.")),
    dict(key="gumbaz", cat="restoran", style="restaurant", name=("Gumbaz Palace", "Gumbaz Palace", "Gumbaz Palace"),
         ll=(41.562399, 60.624685), street="Abdugʻozi Bahodirxon", no="180", hours=_every("09:00", "23:30"),
         price_from=60000, unit=PriceUnit.check, verified=True, plan="standart", transit=_UNI_STOP,
         landmark=("Al-Xorazmiy universitetidan 300 m gʻarbda", "В 300 м к западу от университета Аль-Хорезми",
                   "300 m west of Al-Khwarizmi University"),
         desc=("Gumbazli zal, milliy va yevropa taomlari, pitsa va shirinliklar. Toʻy va tugʻilgan kunlar uchun 200 oʻrinli zal.",
               "Зал под куполом, национальная и европейская кухня, пицца и десерты. Банкетный зал на 200 мест.",
               "A domed hall with national and European dishes, pizza and desserts. Banquet hall for 200 guests.")),
    dict(key="sushimir", cat="restoran", style="restaurant", name=("SUSHI MIR", "SUSHI MIR", "SUSHI MIR"),
         ll=(41.555048, 60.627519), street="Pahlavon Mahmud", no="37", hours=_every("11:00", "23:00"),
         price_from=110000, unit=PriceUnit.check, tags=["delivery"], plan="standart", photo_first=("restaurant_interior_2",),
         landmark=("Host Food yonida, Ogahiy teatri tomonga", "Рядом с Host Food, в сторону театра Огахи",
                   "Next to Host Food, towards Ogahiy Theatre"),
         desc=("Urganchdagi yapon oshxonasi: rollar, setlar, ramen va udon. Kompaniya uchun 32 donali «Mir» seti.",
               "Японская кухня в Ургенче: роллы, сеты, рамен и удон. Сет «Мир» на 32 штуки для компании.",
               "Japanese cuisine in Urgench: rolls, sets, ramen and udon. The 32-piece Mir set is made for groups.")),
    dict(key="grizin", cat="restoran", style="restaurant", name=("Grizin taomlari", "Грузинская кухня «Гризин»", "Grizin Georgian Cuisine"),
         ll=(41.564208, 60.620638), street="Gurlan", no="12", hours=_every("11:00", "23:00"),
         price_from=70000, unit=PriceUnit.check, verified=True, transit=_PED_STOP, photo_first=("restaurant_interior_2",),
         landmark=("Pedagogika instituti yonida", "Рядом с педагогическим институтом", "Next to the Teachers' Institute"),
         desc=("Gruzin oshxonasi: adjarcha xachapuri, xinkali, chaxoxbili va mtsvadi. Tandirdan issiq non har doim.",
               "Грузинская кухня: хачапури по-аджарски, хинкали, чахохбили и мцвади.",
               "Georgian cuisine: Adjarian khachapuri, khinkali, chakhokhbili and mtsvadi.")),
    dict(key="favvora", cat="restoran", style="restaurant", name=("Favvora restorani", "Ресторан «Фаввора»", "Favvora Restaurant"),
         ll=(41.558446, 60.613348), street="Pahlavon Mahmud", no="41", hours=_every("10:00", "23:00"),
         price_from=55000, unit=PriceUnit.check, transit=_PARK_STOP,
         landmark=("Amir Temur bogʻi roʻparasida, favvora yonida", "Напротив парка Амира Темура, у фонтана",
                   "Opposite Amir Temur Park, by the fountain"),
         desc=("Favvora boʻyidagi yozgi ayvon va issiq zal: shashlik, qozon kabob va milliy taomlar. Kechqurun jonli musiqa.",
               "Летняя веранда у фонтана и тёплый зал: шашлык, казан-кебаб и национальные блюда. Вечером живая музыка.",
               "A fountain-side terrace and a warm hall: shashlik, kazan kebab and national dishes. Live music at night.")),
    dict(key="fayz", cat="restoran", style="national", name=("Fayz oʻzbek taomlari", "Узбекская кухня «Файз»", "Fayz Uzbek Cuisine"),
         ll=(41.553133, 60.62699), street="Oʻzbekiston", no="38", hours=_every("09:00", "22:00"),
         price_from=35000, unit=PriceUnit.check, price_age=29,
         landmark=("Avesto bogʻiga boradigan yoʻl ustida", "По дороге к парку Авесто", "On the way to Avesto Park"),
         desc=("Oddiy va mazali oʻzbek oshxonasi: osh, norin, shoʻrva va Xorazm somsasi. Narxlar hamyonbop.",
               "Простая и вкусная узбекская кухня: плов, нарын, шурпа и хорезмская самса. Доступные цены.",
               "Simple, tasty Uzbek food: plov, norin, shurpa and Khorezm samsa at fair prices.")),
    dict(key="bellissimo", cat="kafe", style="cafe", name=("Bellissimo", "Bellissimo", "Bellissimo"),
         ll=(41.561259, 60.629794), street="Abdugʻozi Bahodirxon", no="201", hours=_every("10:00", "23:00"),
         price_from=70000, unit=PriceUnit.check, tags=["delivery"], transit=_UNI_STOP, photo_first=("cafe_interior_2",),
         landmark=("Al-Xorazmiy universiteti roʻparasida", "Напротив университета Аль-Хорезми", "Opposite Al-Khwarizmi University"),
         desc=("Pitsa ustaxonasi: xamir har kuni qoʻlda tayyorlanadi, pechdan 12 daqiqada. Talabalar guruh boʻlib keladigan joy.",
               "Пиццерия: тесто каждый день вручную, пицца из печи за 12 минут.",
               "Pizzeria with hand-made dough every day, out of the oven in 12 minutes.")),
    dict(key="xorazm", cat="restoran", style="national", name=("Xorazm taomlari", "Хорезмская кухня", "Khorezm Cuisine"),
         ll=(41.559188, 60.630707), street="Al-Xorazmiy", no="62", hours=_every("08:00", "22:00"),
         price_from=35000, unit=PriceUnit.check, discount=10, discount_note=_LUNCH_NOTE, discount_hours="11:00-15:00",
         verified=True, transit=_ALX_STOP,
         landmark=("Al-Xorazmiy koʻchasi, Zarhal restorani yonida", "Ул. Аль-Хорезми, рядом с рестораном «Зархал»",
                   "Al-Khwarizmi St, next to Zarhal restaurant"),
         desc=("Haqiqiy Xorazm taomlari: shivit oshi, tuxum barak, gʻovurma va tandir somsa. Ertalab 8 dan nonushta.",
               "Настоящая хорезмская кухня: шивит оши, тухум барак, говурма и самса из тандыра. Завтраки с 8 утра.",
               "Authentic Khorezm food: shivit oshi, tukhum barak, govurma and tandoor samsa. Breakfast from 8 am.")),
    dict(key="premium", cat="kafe", style="coffee", name=("Premium Coffee Shop", "Premium Coffee Shop", "Premium Coffee Shop"),
         ll=(41.557842, 60.63073), street="Al-Xorazmiy", no="56", hours=_every("08:00", "23:00"),
         price_from=30000, unit=PriceUnit.check, offer="2-kofe −50%", discount_hours="08:00-12:00",
         verified=True, tags=["wifi"], transit=_ALX_STOP,
         landmark=("Al-Xorazmiy koʻchasi, Sevinch restorani yonida", "Ул. Аль-Хорезми, рядом с рестораном «Севинч»",
                   "Al-Khwarizmi St, next to Sevinch restaurant"),
         desc=("Specialty kofe, tez Wi-Fi va rozetkali stollar — noutbuk bilan ishlash uchun qulay. Ertalab talabalarga ikkinchi kofe yarim narxda.",
               "Спешелти-кофе, быстрый Wi-Fi и розетки у столов. Утром студентам второй кофе за полцены.",
               "Specialty coffee, fast Wi-Fi and sockets at every table. Students get the second coffee half price in the morning.")),
    dict(key="zarhal", cat="restoran", style="restaurant", name=("Zarhal", "Зархал", "Zarhal"),
         ll=(41.560382, 60.630627), street="Al-Xorazmiy", no="70", hours=_every("10:00", "23:00"),
         price_from=50000, unit=PriceUnit.check, photo_first=("restaurant_interior_2",),
         landmark=("Al-Xorazmiy universitetidan 300 m sharqda", "В 300 м к востоку от университета Аль-Хорезми",
                   "300 m east of Al-Khwarizmi University"),
         desc=("Zarhal naqshli zal, Xorazm va milliy taomlar, Amudaryo sazani. Banketlar uchun alohida xonalar bor.",
               "Зал с золотой росписью, хорезмские и национальные блюда, амударьинский сазан. Есть банкетные комнаты.",
               "A gilded hall serving Khorezm and national dishes and Amu Darya carp. Private banquet rooms.")),
    dict(key="caramell", cat="kafe", style="coffee", name=("Caramell", "Caramell", "Caramell"),
         ll=(41.556237, 60.63082), street="Al-Xorazmiy", no="44", hours=_every("09:00", "22:00"),
         price_from=30000, unit=PriceUnit.check, discount=10, discount_note=_COFFEE_NOTE,
         landmark=("Al-Xorazmiy koʻchasi, Maftuna kafesi yonida", "Ул. Аль-Хорезми, рядом с кафе «Мафтуна»",
                   "Al-Khwarizmi St, next to Maftuna cafe"),
         desc=("Shinam qahvaxona: karamel latte, uy tiramisusi va chizkeyk. Kitob oʻqish uchun tinch burchak.",
               "Уютная кофейня: карамельный латте, домашний тирамису и чизкейк. Тихий уголок для чтения.",
               "A cosy coffee house: caramel latte, home-made tiramisu and cheesecake. A quiet reading corner.")),
    dict(key="sevinch", cat="restoran", style="national", name=("Sevinch", "Севинч", "Sevinch"),
         ll=(41.558486, 60.63159), street="Al-Xorazmiy", no="58", hours=_every("09:00", "22:00"),
         price_from=40000, unit=PriceUnit.check, price_age=23, transit=_ALX_STOP,
         photo_first=("cafe_interior_3", "restaurant_interior_1"),
         landmark=("Al-Xorazmiy va Pahlavon Mahmud koʻchalari chorrahasi yaqinida",
                   "У перекрёстка улиц Аль-Хорезми и Пахлавана Махмуда",
                   "Near the Al-Khwarizmi / Pahlavon Mahmud crossroads"),
         desc=("Xorazmcha va milliy taomlar, baliq va shashlik. Tushlikda tez, kechqurun oilaviy muhit.",
               "Хорезмская и национальная кухня, рыба и шашлык. Быстрые обеды, вечером семейная атмосфера.",
               "Khorezm and national dishes, fish and shashlik. Fast at lunch, family atmosphere in the evening.")),
    dict(key="xochu", cat="restoran", style="restaurant", name=("Xochu Steyk", "Хочу Стейк", "Xochu Steak"),
         ll=(41.556472, 60.631752), street="Al-Xorazmiy", no="52", hours=_every("11:00", "23:00"),
         price_from=90000, unit=PriceUnit.check, plan="standart",
         landmark=("Al-Xorazmiy koʻchasi, Caramell kafesi roʻparasida", "Ул. Аль-Хорезми, напротив кафе Caramell",
                   "Al-Khwarizmi St, opposite Caramell cafe"),
         desc=("Steyk-xaus: ribay va striploin koʻmirda, grill sabzavotlar va qanotchalar. Goʻsht 21 kun yetiltiriladi.",
               "Стейк-хаус: рибай и стриплойн на углях, овощи гриль и крылышки. Мясо 21 день сухой выдержки.",
               "Steak house: charcoal ribeye and striploin, grilled vegetables and wings. 21-day dry-aged beef.")),
    dict(key="anna", cat="kafe", style="cafe", name=("Anna German kafesi", "Кафе «Анна Герман»", "Anna German Cafe"),
         ll=(41.55106, 60.620169), street="Ulugʻbek", no="12", hours=_every("07:00", "23:00"),
         price_from=30000, unit=PriceUnit.check, photo_first=("cafe_interior_3",),
         landmark=("IT Parkdan 800 m janubda, Ulugʻbek koʻchasida", "В 800 м к югу от IT Park, на ул. Улугбека",
                   "800 m south of IT Park on Ulugbek St"),
         desc=("Ertalab 7 dan nonushta: blinchik, quymoq va omlet. Kunduzi grill va muzqaymoq, retro musiqa.",
               "Завтраки с 7 утра: блинчики, оладьи и омлет. Днём гриль и мороженое, ретро-музыка.",
               "Breakfast from 7 am: crêpes, fritters and omelettes. Grill and ice cream later, retro music.")),
    dict(key="vanilla", cat="kafe", style="bakery", name=("Vanilla Cafe & Bakery", "Vanilla Cafe & Bakery", "Vanilla Cafe & Bakery"),
         ll=(41.562291, 60.631281), street="Al-Xorazmiy", no="84", hours=_every("08:00", "22:00"),
         price_from=35000, unit=PriceUnit.check, verified=True,
         landmark=("American House oʻquv markazi bilan bir binoda", "В одном здании с American House",
                   "Same building as American House learning centre"),
         desc=("Oʻzimiz pishiradigan tortlar, kruassan va dolchinli bulochkalar. Darsdan oldin kofe va nonushta uchun qulay.",
               "Собственная выпечка: торты, круассаны и булочки с корицей. Кофе и завтрак перед занятиями.",
               "Home-baked cakes, croissants and cinnamon rolls. Coffee and breakfast before class.")),
    dict(key="karat", cat="kafe", style="cafe", name=("KARAT", "KARAT", "KARAT"),
         ll=(41.562181, 60.611108), street="Pahlavon Mahmud", no="75", hours=_every("09:00", "23:00"),
         price_from=40000, unit=PriceUnit.check, price_age=18, tags=["wifi"], photo_first=("cafe_interior_2",),
         landmark=("Pahlavon Mahmud koʻchasi, Lion restorani roʻparasida", "Ул. Пахлавана Махмуда, напротив ресторана Lion",
                   "Pahlavon Mahmud St, opposite Lion restaurant"),
         desc=("Kofe, muzqaymoq va kabob bir joyda. Bepul Wi-Fi, yozda ochiq ayvon.",
               "Кофе, мороженое и кебаб в одном месте. Бесплатный Wi-Fi, летом открытая веранда.",
               "Coffee, ice cream and kebab in one place. Free Wi-Fi and a summer terrace.")),
    dict(key="oqtepa", cat="kafe", style="fast", name=("Oqtepa Lavash", "Oqtepa Lavash", "Oqtepa Lavash"),
         ll=(41.567365, 60.615339), street="Gurlan", no="3", hours=_every("09:00", "03:00"),
         price_from=35000, unit=PriceUnit.check, offer="Student kombo 25 000", tags=["late_night", "delivery"],
         transit=_PED_STOP, plan="start", plan_days=20,
         landmark=("Pedagogika instituti roʻparasida", "Напротив педагогического института", "Opposite the Teachers' Institute"),
         desc=("Mashhur lavash tarmogʻining Urganch filiali. Tungi soat 3 gacha ochiq.",
               "Ургенчский филиал известной сети лавашей. Открыто до 3 ночи.",
               "The Urgench branch of the famous lavash chain. Open until 3 am.")),
    dict(key="talabalar", cat="kafe", style="cafe", name=("Talabalar oshxonasi", "Студенческая столовая", "Student Canteen"),
         ll=(41.555942, 60.606243), street="Hamid Olimjon", no="12", hours=_days("08:00", "18:00", closed=(6,)),
         price_from=20000, unit=PriceUnit.check, offer="Talaba kombo 22 000", transit=_URDU_STOP,
         photo_first=("cafe_interior_1", "choyxona"),
         landmark=("Urganch davlat universiteti bosh binosi yonida", "Рядом с главным корпусом УрГУ",
                   "Next to the Urgench State University main building"),
         desc=("Universitet yonidagi arzon oshxona: birinchi va ikkinchi taomlar, issiq somsa. Talabalar uchun kombo: birinchi, ikkinchi taom va choy — 22 000 soʻm.",
               "Недорогая столовая у университета: первые и вторые блюда, горячая самса. Студенческое комбо: первое, второе и чай — 22 000 сум.",
               "Budget canteen by the university: soups, mains and hot samsa. Student combo: soup, main and tea for 22 000 UZS.")),
    dict(key="akbar", cat="kafe", style="national", name=("Akbar osh", "Акбар ош", "Akbar Osh"),
         ll=(41.546776, 60.613916), street="Xonqa", no="11", hours=_every("11:00", "22:00"),
         price_from=30000, unit=PriceUnit.check,
         landmark=("Yoshlar koʻlidan 700 m janubda", "В 700 м к югу от озера Ёшлар", "700 m south of Yoshlar Lake"),
         desc=("Osh markazi: toʻy oshi, qazili osh va katta qozondan choyxona oshi. Osh tugaguncha ishlaydi!",
               "Центр плова: свадебный плов, плов с казы и чайханский из большого казана. Работает, пока есть плов!",
               "Plov centre: wedding plov, plov with qazi and teahouse plov from a giant kazan. Open until it runs out!")),
    # ================================================================= education
    dict(key="itpark", cat="oquv-markazi", name=("IT Park Urganch", "IT Park Ургенч", "IT Park Urgench"), ll=ITPARK,
         street="Pahlavon Mahmud", no="6", hours=[[["09:00", "20:00"]]] * 6 + [[["10:00", "16:00"]]],
         unit=PriceUnit.month, discount=20, discount_note=_COURSES_NOTE, tags=["first_lesson_free", "coworking"],
         verified=True, owner=True, plan="biznes", plan_days=140, transit=_ITPARK_STOP,
         photos=[("it_classroom_1", "classroom_1"), "it_classroom_2", "classroom_1"],
         landmark=("Axborot texnologiyalari kolleji binosi, EVOS roʻparasida",
                   "Здание колледжа информационных технологий, напротив EVOS",
                   "IT College building, opposite EVOS"),
         desc=("Xorazmdagi IT markaz: dasturlash, mobil ilovalar, dizayn va robototexnika kurslari, kovorking va startaplar uchun "
               "inkubatsiya. Darslar real loyihalar asosida, bitiruvchilarga sertifikat beriladi.",
               "IT-центр Хорезма: курсы программирования, мобильной разработки, дизайна и робототехники, коворкинг и "
               "инкубация стартапов. Обучение на реальных проектах, выпускникам — сертификат.",
               "Khorezm's tech hub: programming, mobile, design and robotics courses, a coworking space and a startup "
               "incubator. Project-based learning with a certificate at the end.")),
    dict(key="binary", cat="oquv-markazi", name=("Binary oʻquv markazi", "Учебный центр «Binary»", "Binary Learning Centre"),
         ll=(41.560558, 60.628117), street="Abdugʻozi Bahodirxon", no="197", hours=_days("09:00", "20:00", closed=(6,)),
         unit=PriceUnit.month, discount=15, discount_note=_COURSES_NOTE, verified=True, transit=_UNI_STOP,
         photos=[("it_classroom_2", "classroom_2"), "classroom_2"],
         landmark=("Al-Xorazmiy universiteti yonida", "Рядом с университетом Аль-Хорезми", "Next to Al-Khwarizmi University"),
         desc=("Dasturlash va matematika markazi: Python, web, informatika olimpiadasi va DTM matematikasi. Kichik guruhlar.",
               "Центр программирования и математики: Python, веб, олимпиадная информатика и математика к DTM.",
               "Programming and maths centre: Python, web, olympiad informatics and university-entrance maths.")),
    dict(key="hdp", cat="oquv-markazi", name=("HDP oʻquv markazi", "Учебный центр HDP", "HDP Learning Centre"),
         ll=(41.560638, 60.614934), street="Pahlavon Mahmud", no="55", hours=_days("08:30", "20:00", closed=(6,)),
         unit=PriceUnit.month, tags=["first_lesson_free"], photos=["classroom_1", "library"],
         landmark=("Amir Temur bogʻidan 300 m shimolda", "В 300 м к северу от парка Амира Темура", "300 m north of Amir Temur Park"),
         desc=("Abituriyentlar uchun matematika, fizika va tillar. Haftalik test sinovlari, birinchi dars bepul.",
               "Математика, физика и языки для абитуриентов. Еженедельные тесты, первый урок бесплатно.",
               "Maths, physics and languages for university applicants. Weekly mock tests, first lesson free.")),
    dict(key="impera", cat="oquv-markazi", name=("IELTS Impera learning center", "IELTS Impera", "IELTS Impera Learning Center"),
         ll=(41.553961, 60.62665), street="Oʻzbekiston", no="30", hours=_days("09:00", "21:00", closed=(6,)),
         unit=PriceUnit.month, discount=10, discount_note=_COURSES_NOTE, verified=True, photos=["classroom_2", "library"],
         landmark=("Medkollej roʻparasida, IT Parkdan 650 m", "Напротив медколледжа, в 650 м от IT Park",
                   "Opposite the medical college, 650 m from IT Park"),
         desc=("IELTS va CEFR tayyorlov: haftalik mock test, speaking club va 7.5+ ballik ustozlar.",
               "Подготовка к IELTS и CEFR: еженедельные пробные тесты, speaking club, преподаватели с 7.5+.",
               "IELTS and CEFR preparation: weekly mock tests, a speaking club and 7.5+ band teachers.")),
    dict(key="american", cat="oquv-markazi", name=("American House learning center", "American House", "American House Learning Center"),
         ll=(41.562411, 60.631274), street="Al-Xorazmiy", no="84", hours=_days("09:00", "21:00", closed=(6,)),
         unit=PriceUnit.month, verified=True, photos=["classroom_1", "classroom_2"],
         landmark=("Vanilla Cafe & Bakery bilan bir binoda", "В одном здании с Vanilla Cafe & Bakery",
                   "Same building as Vanilla Cafe & Bakery"),
         desc=("Bolalar va kattalar uchun ingliz tili, IELTS va SAT. Haftasiga bir marta ona tili ingliz boʻlgan mehmon bilan suhbat.",
               "Английский для детей и взрослых, IELTS и SAT. Раз в неделю разговорный клуб с носителем языка.",
               "English for kids and adults, IELTS and SAT. A weekly conversation club with a native speaker.")),
    dict(key="arastu", cat="oquv-markazi", name=("ARASTU oʻquv markazi", "Учебный центр «Арасту»", "ARASTU Learning Centre"),
         ll=(41.557905, 60.604678), street="Hamid Olimjon", no="20", hours=_days("08:00", "20:00", closed=(6,)),
         unit=PriceUnit.month, discount=10, discount_note=_COURSES_NOTE, tags=["first_lesson_free"], transit=_URDU_STOP,
         photos=["library", "classroom_2"],
         landmark=("Urganch davlat universiteti roʻparasida", "Напротив Ургенчского госуниверситета",
                   "Opposite Urgench State University"),
         desc=("Matematika, kimyo, biologiya va ona tili — DTM va milliy sertifikatga tayyorlov. Natijalar har oy ota-onalarga yuboriladi.",
               "Математика, химия, биология и родной язык — подготовка к DTM и национальному сертификату.",
               "Maths, chemistry, biology and Uzbek — preparation for university entrance and the national certificate.")),
    # =================================================================== theatre
    dict(key="ogahiy", cat="teatr", name=("Ogahiy nomidagi Xorazm viloyat musiqali drama teatri",
                                         "Хорезмский областной музыкально-драматический театр им. Огахи",
                                         "Ogahiy Khorezm Regional Music and Drama Theatre"),
         ll=(41.550837, 60.632843), street="Al-Xorazmiy", no="21", hours=_days("10:00", "20:00", closed=(0,)),
         unit=PriceUnit.ticket, discount=25, discount_note=("spektakl chiptalariga", "на билеты", "on tickets"),
         verified=True, owner=True, plan="pro", plan_days=45,
         transit=(("Teatr bekati", "Остановка «Театр»", "Theatre stop"), 100, ["1", "5", "12"]),
         photos=[("urgench_ogahiy_theatre", "theatre_stage"), "theatre_hall", "theatre_stage", "poster_tohir_zuhra"],
         landmark=("Markaziy maydon, Tibbiyot instituti yonida", "Центральная площадь, рядом с медицинским институтом",
                   "Central square, next to the Medical Institute"),
         desc=("Xorazmning eng qadimiy teatri: musiqali dramalar, komediyalar va bolalar ertaklari. "
               "Dushanba — dam olish kuni, kassa 10:00 dan ochiq.",
               "Старейший театр Хорезма: музыкальные драмы, комедии и детские сказки. Понедельник — выходной, касса с 10:00.",
               "Khorezm's oldest theatre: musical dramas, comedies and fairy tales for kids. Closed Mondays; box office from 10:00.")),
    # ==================================================================== cinema
    dict(key="iqbol", cat="kinoteatr", name=("Iqbol kinoteatri", "Кинотеатр «Икбол»", "Iqbol Cinema"),
         ll=(41.557378, 60.581073), street="Mustaqillik", no="2", hours=_every("10:00", "00:00"),
         unit=PriceUnit.ticket, discount=20,
         discount_note=("ish kunlari kunduzgi seanslarga", "на дневные сеансы в будни", "on weekday daytime shows"),
         discount_hours="10:00-17:00", verified=True,
         transit=(("Iqbol bekati", "Остановка «Икбол»", "Iqbol stop"), 60, ["3", "14"]),
         photos=["cinema_hall", "poster_kino_1", "poster_kino_3"],
         landmark=("Mustaqillik koʻchasi boshida, IT Parkdan taksida 7 daqiqa",
                   "В начале ул. Мустакиллик, 7 минут на такси от IT Park",
                   "Start of Mustaqillik St, 7 minutes by taxi from IT Park"),
         desc=("Ikki zalli kinoteatr: Dolby ovoz, qulay kreslolar va VIP zal. Yangi oʻzbek filmlari va multfilmlar.",
               "Кинотеатр с двумя залами: звук Dolby, удобные кресла и VIP-зал. Новые узбекские фильмы и мультфильмы.",
               "Two-screen cinema with Dolby sound, comfy seats and a VIP hall. New Uzbek films and cartoons.")),
    # ============================================================= entertainment
    dict(key="amir_temur", cat="kongilochar", name=("Amir Temur istirohat bogʻi", "Парк культуры и отдыха им. Амира Темура", "Amir Temur Park"),
         ll=(41.557789, 60.616362), street="Pahlavon Mahmud", no="30", hours=_every("07:00", "23:00"),
         is_free=True, tags=["kids"], verified=True, transit=_PARK_STOP, no_phone=True,
         photos=[("urgench_park", "park_1"), "park_1", "fountain"],
         landmark=("IT Parkdan 500 m gʻarbda", "В 500 м к западу от IT Park", "500 m west of IT Park"),
         desc=("Shahar markazidagi katta bogʻ: xiyobonlar, favvoralar, attraksionlar va harbiy texnika koʻrgazmasi. "
               "Kirish bepul, attraksionlar alohida toʻlanadi.",
               "Большой парк в центре: аллеи, фонтаны, аттракционы и выставка военной техники. Вход бесплатный.",
               "A big central park with alleys, fountains, rides and a military vehicle display. Free entry; rides are paid.")),
    dict(key="yoshlar", cat="kongilochar", name=("Yoshlar koʻli", "Озеро «Ёшлар»", "Yoshlar Lake"),
         ll=(41.552789, 60.613096), street="Ulugʻbek", no="1", hours=_every("08:00", "23:00"),
         is_free=True, tags=["kids"], no_phone=True, photos=[("park_2", "urgench_park"), "fountain", "urgench_street"],
         landmark=("Tarixiy binolar maketlari yonida", "Рядом с макетами исторических зданий", "Next to the historic building models"),
         desc=("Koʻl boʻyidagi dam olish markazi: qayiqlar, velosiped yoʻlaklari va Xiva obidalarining kichik maketlari. "
               "Kechqurun chiroqlar yonadi.",
               "Зона отдыха у озера: лодки, велодорожки и мини-копии памятников Хивы. Вечером подсветка.",
               "Lakeside leisure area with boats, cycle paths and mini replicas of Khiva's monuments. Lit up at night.")),
    dict(key="avesto", cat="kongilochar", name=("Avesto bogʻi", "Парк «Авесто»", "Avesto Park"),
         ll=(41.547604, 60.628248), street="Avesto", no="1", hours=_every("06:00", "23:00"),
         is_free=True, tags=["kids"], no_phone=True, photos=[("fountain", "park_2"), "park_1"],
         landmark=("Avesto muzeyi va amfiteatr yonida", "Рядом с музеем «Авесто» и амфитеатром",
                   "Next to the Avesto Museum and amphitheatre"),
         desc=("«Avesto» kitobiga bagʻishlangan bogʻ: yodgorlik, amfiteatr va favvoralar. Bayramlarda konsertlar oʻtadi.",
               "Парк, посвящённый «Авесте»: монумент, амфитеатр и фонтаны. По праздникам концерты.",
               "A park devoted to the Avesta: a monument, an amphitheatre and fountains. Concerts on holidays.")),
    dict(key="galereya", cat="kongilochar", name=("Xorazm viloyat rasmlar galereyasi", "Хорезмская областная картинная галерея", "Khorezm Regional Art Gallery"),
         ll=(41.555547, 60.623982), street="Oʻzbekiston", no="21", hours=_days("10:00", "17:00", closed=(6,)),
         price_from=10000, unit=PriceUnit.entry, discount=20, discount_note=("kirish chiptasiga", "на входной билет", "on the entry ticket"),
         photos=["gallery", "museum"],
         landmark=("IT Parkdan 400 m janubda, Milliy taomlar restorani yonida",
                   "В 400 м к югу от IT Park, рядом с рестораном «Миллий таомлар»",
                   "400 m south of IT Park, next to Milliy Taomlar"),
         desc=("Xorazm rassomlarining asarlari, amaliy sanʼat va vaqtinchalik koʻrgazmalar. Guruhlarga ekskursiya bor.",
               "Работы хорезмских художников, прикладное искусство и временные выставки. Экскурсии для групп.",
               "Works by Khorezm artists, applied arts and temporary exhibitions. Guided tours for groups.")),
    dict(key="pondora", cat="kongilochar", name=("Pondora game club", "Pondora game club", "Pondora Game Club"),
         ll=(41.563103, 60.600059), street="Gurlan", no="58", hours=_every("10:00", "02:00"),
         price_from=12000, unit=PriceUnit.hour, discount=20,
         discount_note=("kunduzgi soatlarga", "на дневные часы", "on daytime hours"), discount_hours="10:00-16:00",
         tags=["late_night"], photos=["gaming_club"],
         landmark=("Yuridik texnikum yonida", "Рядом с юридическим техникумом", "Next to the Law College"),
         desc=("30 ta kuchli kompyuter (RTX), PlayStation 5 xonalari va haftalik CS2 turnirlari.",
               "30 мощных ПК с RTX, комнаты PlayStation 5 и еженедельные турниры по CS2.",
               "30 RTX gaming PCs, PlayStation 5 rooms and weekly CS2 tournaments.")),
    dict(key="makar", cat="kongilochar", name=("Bilyard MAKAR", "Бильярд «Макар»", "MAKAR Billiards"),
         ll=(41.563052, 60.598667), street="Gurlan", no="60", hours=_every("12:00", "02:00"),
         price_from=40000, unit=PriceUnit.hour, tags=["late_night"], photos=["billiard"],
         landmark=("Pondora game club yonida", "Рядом с Pondora game club", "Next to Pondora game club"),
         desc=("Rus bilyardi va pul uchun 8 ta professional stol, kichik bar va choy. Hafta oxiri turnirlar.",
               "8 профессиональных столов (русский бильярд и пул), бар и чай. Турниры по выходным.",
               "8 pro tables for Russian billiards and pool, a small bar and tea. Weekend tournaments.")),
]

# ---------------------------------------------------------------------------- courses

_LANG_S = ("Tillar", "Языки", "Languages")
_MATH_S = ("Aniq fanlar", "Точные науки", "Sciences")
_IT_S = ("IT", "IT", "IT")

# venue -> [(section, (title uz, ru, en), days, start, months, group, price, desc (uz, ru, en) | None)]
COURSES: dict[str, list] = {
    "itpark": [
        (_IT_S, ("Frontend dasturlash (HTML, CSS, JavaScript, React)", "Frontend-разработка (HTML, CSS, JavaScript, React)",
                 "Frontend development (HTML, CSS, JavaScript, React)"), [1, 3, 5], "14:00", 6, 14, 700000,
         ("Noldan React gacha: 3 ta real loyiha va portfolio.", "С нуля до React: 3 реальных проекта и портфолио.",
          "From zero to React: 3 real projects and a portfolio.")),
        (_IT_S, ("Backend dasturlash · Python (Django)", "Backend-разработка · Python (Django)", "Backend · Python (Django)"),
         [2, 4, 6], "14:00", 7, 14, 750000,
         ("Python, Django, REST API, PostgreSQL va Docker asoslari.", "Python, Django, REST API, PostgreSQL и основы Docker.",
          "Python, Django, REST APIs, PostgreSQL and Docker basics.")),
        (_IT_S, ("Mobil ilovalar · Flutter", "Мобильные приложения · Flutter", "Mobile apps · Flutter"),
         [1, 3, 5], "17:00", 6, 12, 800000,
         ("Android va iOS uchun bitta kod bilan ilova yaratish.", "Одно приложение для Android и iOS.",
          "One codebase for Android and iOS apps.")),
        (_IT_S, ("Mobil ilovalar · Android (Kotlin)", "Мобильные приложения · Android (Kotlin)", "Mobile apps · Android (Kotlin)"),
         [2, 4, 6], "17:00", 6, 12, 800000,
         ("Kotlin, Jetpack Compose, Google Play ga chiqarish.", "Kotlin, Jetpack Compose, публикация в Google Play.",
          "Kotlin, Jetpack Compose and publishing to Google Play.")),
        (_IT_S, ("Grafik dizayn (Figma, Photoshop)", "Графический дизайн (Figma, Photoshop)", "Graphic design (Figma, Photoshop)"),
         [2, 4], "10:00", 4, 12, 550000, None),
        (_IT_S, ("Kompyuter savodxonligi", "Компьютерная грамотность", "Computer literacy"),
         [1, 3, 5], "10:00", 2, 15, 350000,
         ("Word, Excel, internet va elektron hukumat xizmatlari.", "Word, Excel, интернет и госуслуги онлайн.",
          "Word, Excel, the internet and e-government services.")),
        (_IT_S, ("Robototexnika bolalar uchun (10–14 yosh)", "Робототехника для детей (10–14 лет)", "Robotics for kids (10–14)"),
         [6, 7], "11:00", 3, 10, 450000,
         ("Arduino va LEGO bilan robot yasash, yakshanba kunlari ham.", "Роботы на Arduino и LEGO, занятия и по воскресеньям.",
          "Building robots with Arduino and LEGO, Sundays included.")),
        (_LANG_S, ("Ingliz tili IT mutaxassislar uchun", "Английский для IT-специалистов", "English for IT specialists"),
         [2, 4], "18:30", 4, 12, 400000, None),
    ],
    "binary": [
        (_IT_S, ("Python asoslari", "Основы Python", "Python basics"), [1, 3, 5], "15:00", 4, 12, 600000, None),
        (_IT_S, ("Web dasturlash", "Веб-разработка", "Web development"), [2, 4, 6], "15:00", 6, 12, 650000, None),
        (_IT_S, ("Informatika · olimpiadaga tayyorlov", "Информатика · олимпиадная подготовка", "Olympiad informatics"),
         [6], "10:00", 6, 8, 450000, None),
        (_MATH_S, ("Matematika · abituriyentlar", "Математика · абитуриенты", "Maths for applicants"), [1, 3, 5], "17:00", 9, 15, 400000, None),
    ],
    "hdp": [
        (_MATH_S, ("Matematika · DTM", "Математика · DTM", "Maths · entrance exam"), [1, 3, 5], "14:00", 9, 15, 380000, None),
        (_MATH_S, ("Fizika", "Физика", "Physics"), [2, 4, 6], "14:00", 9, 15, 380000, None),
        (_LANG_S, ("Ingliz tili · General English", "Английский · General English", "General English"), [2, 4, 6], "16:30", 6, 12, 400000, None),
        (_LANG_S, ("Rus tili · boshlangʻich", "Русский язык · начальный", "Russian · beginner"), [1, 3, 5], "16:30", 4, 12, 350000, None),
    ],
    "impera": [
        (_LANG_S, ("IELTS 6.5+", "IELTS 6.5+", "IELTS 6.5+"), [1, 3, 5], "15:00", 4, 10, 650000,
         ("Har shanba mock test, speaking club bepul.", "Каждую субботу пробный тест, speaking club бесплатно.",
          "Mock test every Saturday, free speaking club.")),
        (_LANG_S, ("IELTS Intensive (har kuni)", "IELTS Intensive (ежедневно)", "IELTS Intensive (daily)"),
         [1, 2, 3, 4, 5], "09:00", 2, 8, 900000, None),
        (_LANG_S, ("General English · Beginner", "General English · Beginner", "General English · Beginner"),
         [2, 4, 6], "17:00", 3, 12, 450000, None),
        (_LANG_S, ("CEFR B2 tayyorlov", "Подготовка к CEFR B2", "CEFR B2 preparation"), [2, 4, 6], "15:00", 3, 12, 550000, None),
    ],
    "american": [
        (_LANG_S, ("English for Kids (7–12 yosh)", "English for Kids (7–12 лет)", "English for Kids (7–12)"),
         [2, 4, 6], "14:00", 6, 10, 400000, None),
        (_LANG_S, ("IELTS", "IELTS", "IELTS"), [1, 3, 5], "16:00", 5, 10, 750000, None),
        (_MATH_S, ("SAT Math", "SAT Math", "SAT Math"), [2, 4], "18:00", 4, 8, 850000, None),
        (_LANG_S, ("Speaking club", "Разговорный клуб", "Speaking club"), [6], "11:00", 1, 20, 350000, None),
    ],
    "arastu": [
        (_MATH_S, ("Matematika · milliy sertifikat", "Математика · нацсертификат", "Maths · national certificate"),
         [1, 3, 5], "14:00", 8, 15, 400000, None),
        (_MATH_S, ("Kimyo va biologiya", "Химия и биология", "Chemistry and biology"), [2, 4, 6], "14:00", 8, 15, 420000, None),
        (_LANG_S, ("Ingliz tili · Pre-IELTS", "Английский · Pre-IELTS", "English · Pre-IELTS"), [2, 4, 6], "16:30", 6, 12, 450000, None),
        (_LANG_S, ("Ona tili va adabiyot", "Родной язык и литература", "Uzbek language and literature"),
         [1, 3, 5], "16:30", 6, 15, 350000, None),
    ],
}

# ---------------------------------------------------------------------------- shows

# key: (kind, title, genre, description, minutes, age, poster)
SHOWS: dict[str, tuple] = {
    "tohir": (ShowKind.play, ("Tohir va Zuhra", "Тахир и Зухра", "Tohir and Zuhra"),
              ("Musiqali drama", "Музыкальная драма", "Musical drama"),
              ("Xalq dostoni asosidagi muhabbat qissasi: Xorazm kuy-qoʻshiqlari jonli ijroda.",
               "История любви по народному дастану, хорезмские песни вживую.",
               "A love story from the folk epic with live Khorezm music."), 150, "12+", "poster_tohir_zuhra"),
    "kelinlar": (ShowKind.play, ("Kelinlar qoʻzgʻoloni", "Бунт невесток", "The Brides' Revolt"),
                 ("Komediya", "Комедия", "Comedy"),
                 ("Said Ahmadning mashhur komediyasi: Farmon bibi va uning yetti kelini.",
                  "Знаменитая комедия Саида Ахмада: Фармон-биби и её семь невесток.",
                  "Said Ahmad's famous comedy about Farmon Bibi and her seven daughters-in-law."), 130, "12+", "poster_kelinlar"),
    "alpomish": (ShowKind.play, ("Alpomish", "Алпомиш", "Alpomish"),
                 ("Qahramonlik dostoni", "Героический эпос", "Heroic epic"),
                 ("Alpomish botirning sadoqati va jasorati haqida sahnaviy doston.",
                  "Сценический эпос о верности и отваге богатыря Алпомиша.",
                  "A stage epic about the loyalty and courage of the hero Alpomish."), 140, "12+", "poster_alpomish"),
    "baliqcha": (ShowKind.play, ("Oltin baliqcha", "Золотая рыбка", "The Golden Fish"),
                 ("Bolalar ertagi", "Детская сказка", "Fairy tale for kids"),
                 ("Qoʻshiqli va raqsli ertak — kichik tomoshabinlar uchun.",
                  "Сказка с песнями и танцами для маленьких зрителей.",
                  "A fairy tale with songs and dances for young audiences."), 60, "0+", "poster_oltin_baliqcha"),
    "bekat": (ShowKind.movie, ("Soʻnggi bekat", "Последняя остановка", "The Last Stop"),
              ("Drama", "Драма", "Drama"),
              ("Urganchdan Xivaga ketayotgan soʻnggi avtobus yoʻlovchilarining bir kechasi.",
               "Одна ночь пассажиров последнего автобуса из Ургенча в Хиву.",
               "One night aboard the last bus from Urgench to Khiva."), 104, "12+", "poster_kino_1"),
    "sayyoh": (ShowKind.movie, ("Kichik sayyoh", "Маленький путешественник", "Little Traveller"),
               ("Multfilm", "Мультфильм", "Animation"),
               ("Kichkina laylakning Amudaryo boʻylab sayohati haqida multfilm.",
                "Мультфильм о путешествии маленького аиста вдоль Амударьи.",
                "A little stork's journey along the Amu Darya."), 86, "0+", "poster_kino_2"),
    "tungi": (ShowKind.movie, ("Tungi Urganch", "Ночной Ургенч", "Urgench by Night"),
              ("Detektiv", "Детектив", "Thriller"),
              ("Taksi haydovchisi bir kechada shahardagi eng gʻalati ishni ochadi.",
               "Таксист за одну ночь раскрывает самое странное дело города.",
               "A taxi driver cracks the city's strangest case in a single night."), 112, "16+", "poster_kino_3"),
    "kulgili": (ShowKind.movie, ("Kulgili oila", "Весёлая семейка", "Funny Family"),
                ("Oilaviy komediya", "Семейная комедия", "Family comedy"),
                ("Katta oila bir hafta bir uyda — kulgu kafolatlangan.",
                 "Большая семья неделю под одной крышей — смех гарантирован.",
                 "A big family, one house, one week — laughs guaranteed."), 95, "6+", "poster_kino_4"),
}

# Theatre repertoire by weekday (Monday=0): [(show, "HH:MM", price, hall)]. Monday dark;
# Thursday off. Sunday evening alternates between two plays week by week.
THEATRE_WEEK = {
    1: [("kelinlar", "18:00", 40000, "Katta zal")],
    2: [("alpomish", "18:00", 50000, "Katta zal")],
    4: [("tohir", "18:00", 50000, "Katta zal")],
    5: [("baliqcha", "11:00", 20000, "Kichik zal"), ("kelinlar", "17:00", 40000, "Katta zal")],
    6: [("baliqcha", "11:00", 20000, "Kichik zal"), ("tohir|alpomish", "18:00", 60000, "Katta zal")],
}

# Cinema day plan: (show, "HH:MM", hall). Weekend-only rows are marked with "we".
CINEMA_DAY = [
    ("sayyoh", "10:00", "1-zal", ""), ("kulgili", "12:00", "1-zal", ""), ("bekat", "14:10", "1-zal", ""),
    ("kulgili", "16:30", "1-zal", ""), ("tungi", "19:00", "1-zal", ""), ("bekat", "21:30", "1-zal", ""),
    ("sayyoh", "11:30", "VIP zal", "we"), ("tungi", "15:00", "VIP zal", ""), ("kulgili", "18:20", "VIP zal", ""),
    ("tungi", "20:40", "VIP zal", ""),
]


def _cinema_price(hall: str, hhmm: str, weekend: bool) -> int:
    evening = hhmm >= "17:00"
    if hall.startswith("VIP"):
        return 45000
    if weekend:
        return 40000 if evening else 30000
    return 35000 if evening else 25000


# ---------------------------------------------------------------------------- people

DEMO_USERS = [
    "Dilnoza R.", "Jasur T.", "Nilufar S.", "Otabek R.", "Shahnoza K.", "Sardor B.", "Madina Y.", "Ulugʻbek D.",
    "Gulnoza A.", "Rustam E.", "Zarina B.", "Farrux N.", "Kamola I.", "Doniyor Q.", "Sevara H.", "Bekzod A.",
    "Malika O.", "Sherzod X.", "Feruza M.", "Azizbek Sh.", "Nodira J.", "Islom P.", "Mohira U.", "Temur K.", "Laylo G.",
]


def _demo_phone(i: int) -> str:
    """+998 90 000 1x xx — clearly fake."""
    return f"+99890000{1000 + i + 1}"


# Review pools: style -> [(min_rating, text)]. min_rating 3 = mixed review (rating 3),
# 4 = positive (rating 4-5). Placeholders: {dish}, {dish_l} (mid-sentence), {dish_ru}, {course}, {show}.
_FOOD_POS = [
    "Taomlar mazali, porsiyalar katta. {dish} ayniqsa yoqdi.",
    "{dish} juda mazali ekan, yana kelamiz.",
    "Xizmat tez, ofitsiantlar xushmuomala. Narxlar ilovadagidek.",
    "Oilamiz bilan keldik, bolalarga ham yoqdi. Joy toza va shinam.",
    "Narxlar meʼyorida, hisobda hech qanday qoʻshimcha toʻlov chiqmadi.",
    "{dish} — shahardagi eng yaxshilaridan biri. Tavsiya qilaman!",
    "Doʻstlar bilan kechki ovqatga keldik, musiqa ham yoqimli edi.",
    "Очень вкусно, особенно {dish_ru}. Обслуживание быстрое.",
    "Хорошее место, чисто и уютно. Цены адекватные.",
    "Ilovada menyuni koʻrib keldim — hammasi mos, kutish ham kam boʻldi.",
    "Choy bepul olib kelishdi, {dish_l} issiq va yangi edi.",
]
_FOOD_MIX = [
    "Taom mazali, lekin tushlik paytida biroz kutishga toʻgʻri keldi.",
    "Yaxshi, lekin {dish_l} biroz shoʻr edi.",
    "Narxlar biroz qimmatroq, lekin sifat yaxshi.",
    "Kechqurun joy topish qiyin, oldindan qoʻngʻiroq qiling.",
    "Нормально, но в обед долго ждали заказ.",
]
_NATIONAL_POS = [
    "Xorazmcha taomlar xuddi uydagidek. {dish}ni albatta tatib koʻring.",
    "Shivit oshi va tuxum barak — haqiqiy Xorazm taʼmi!",
    "Mehmonlarni olib kelgandim, hammasi mamnun boʻlib ketishdi.",
    "Настоящая хорезмская кухня, {dish_ru} — супер.",
]
_FAST_POS = [
    "{dish} tez tayyor boʻldi, issiq va mazali.",
    "Darsdan keyin shu yerga kelamiz, arzon va toʻyimli.",
    "Yetkazib berish ham bor ekan, ofisga buyurtma qildik.",
    "Вкусно и быстро, {dish_ru} большой.",
    "Kech soatgacha ochiq, bu juda qulay.",
]
_FAST_MIX = ["Odam koʻp boʻlganda navbat uzun.", "Sousi koʻp ekan, keyingi safar kamroq soʻrayman."]
_COFFEE_POS = [
    "Kofesi kuchli, desertlari yangi. Ertalab shu yerda nonushta qilishni yaxshi koʻraman.",
    "Wi-Fi tez, noutbuk bilan oʻtirib ishlasa boʻladi.",
    "{dish} juda yoqdi, interyer ham chiroyli.",
    "Уютно, кофе отличный, {dish_ru} — рекомендую.",
    "Doʻstim bilan uchrashuv uchun eng yaxshi joy, tinch va shinam.",
]
_COFFEE_MIX = ["Kofe yaxshi, lekin dam olish kunlari joy kam.", "Desertlar mazali, lekin narxi biroz baland."]
_NEAR_ITPARK = [
    "IT Parkdan chiqib tushlikka shu yerga kelamiz, {dish_l} har doim issiq.",
    "IT Parkdagi darsdan keyin 2 daqiqada yetib kelasiz, juda qulay.",
]
_DISCOUNT_POS = [
    "Talaba chegirmasi haqiqatan ishlaydi — QR-kodni koʻrsatdim, darhol hisobladi.",
    "Talabalar uchun chegirma borligi zoʻr, stipendiyaga ham yetadi :)",
]
_EDU_POS = [
    "Ustozlar kuchli, darslar amaliy. «{course}» kursida oʻqiyapman.",
    "Guruhlar kichik, har bir oʻquvchiga eʼtibor beriladi.",
    "Birinchi darsga bepul qatnashdim, keyin yozildim.",
    "Xonalar issiq, kompyuterlar yangi.",
    "Преподаватели отличные, «{course}» — рекомендую.",
    "Har oy natijalarni koʻrsatib turishadi, ota-onalar ham xursand.",
]
_EDU_MIX = [
    "Dars jadvali baʼzan oʻzgarib turadi, oldindan aytishsa yaxshi boʻlardi.",
    "Narxi biroz qimmat, lekin natija bor.",
]
_ITPARK_POS = [
    "«{course}» kursini tugatdim, hozir freelance loyihalar olyapman.",
    "Kovorkingi zoʻr, internet tez va bepul choy bor.",
    "Mentorlar real loyihalarda ishlagan odamlar, savollarga doim javob berishadi.",
    "Hackathonda qatnashdik, jamoamiz 2-oʻrinni oldi!",
]
_THEATRE_POS = [
    "«{show}» spektakli ajoyib! Aktyorlar mahorati zoʻr.",
    "Bolalar bilan «Oltin baliqcha»ga bordik, juda xursand boʻlishdi.",
    "Teatr binosi chiroyli, zal qulay. Talaba chiptasi arzon.",
    "Спектакль «{show}» очень понравился, рекомендую.",
    "Jonli musiqa va liboslar — haqiqiy bayram.",
]
_THEATRE_MIX = ["Spektakl yaxshi, lekin zal biroz salqin edi.", "Chiptani oldindan olish kerak ekan, joy qolmagan edi."]
_CINEMA_POS = [
    "Ovoz va ekran sifati yaxshi, kreslolar qulay.",
    "«{show}»ni koʻrdik, juda yoqdi!",
    "Talaba chegirmasi bilan kunduzgi seans arzon.",
    "Попкорн свежий, зал чистый.",
    "VIP zal pulga arziydi.",
]
_CINEMA_MIX = ["Kinoteatr markazdan biroz uzoq, lekin taksida 7–8 daqiqa."]
_PARK_POS = [
    "Kechqurun sayr qilish uchun zoʻr joy.",
    "Bolalar uchun attraksionlar bor, toza va xavfsiz.",
    "Favvoralar yonida rasmga tushish ajoyib.",
    "Отличное место для прогулки с семьёй.",
    "Yugurish uchun yoʻlaklari yaxshi, ertalab tinch.",
]
_PARK_MIX = ["Qishda biroz sokin, yozda yaxshiroq.", "Dam olish kunlari odam juda koʻp."]
_GAME_POS = [
    "Kompyuterlar kuchli, internet tez.",
    "Doʻstlar bilan turnir oʻynadik, zoʻr!",
    "Kunduzi talaba chegirmasi bor, arzon chiqadi.",
    "Klaviatura va sichqonchalar yangi, FPS baland.",
]
_GAME_MIX = ["Kechasi biroz shovqinli."]
_BILLIARD_POS = ["Stollar sifatli, kiylar yangi.", "Doʻstlar bilan dam olish uchun yaxshi joy.", "Хорошие столы, приятная атмосфера."]
_BILLIARD_MIX = ["Hafta oxiri stol band boʻladi, oldindan qoʻngʻiroq qiling."]
_GALLERY_POS = [
    "Xorazm rassomlarining asarlari bor, juda qiziqarli.",
    "Chipta arzon, ekskursiya ham qilishdi.",
    "Talabalarga chegirma bor, guruhimiz bilan bordik.",
]
_GALLERY_MIX = ["Yakshanba kuni yopiq ekan, buni bilmagandim."]


def _pools(key: str, spec: dict, near: bool) -> tuple[list[str], list[str]]:
    style = spec.get("style")
    cat = spec["cat"]
    pos: list[str]
    mix: list[str]
    if cat in ("kafe", "restoran"):
        if style == "fast":
            pos, mix = _FAST_POS + _FOOD_POS[:4], _FAST_MIX + _FOOD_MIX[:2]
        elif style in ("coffee", "bakery"):
            pos, mix = _COFFEE_POS + _FOOD_POS[2:5], _COFFEE_MIX + _FOOD_MIX[2:3]
        elif style == "national":
            pos, mix = _NATIONAL_POS + _FOOD_POS, list(_FOOD_MIX)
        else:
            pos, mix = list(_FOOD_POS), list(_FOOD_MIX)
        if near:
            pos = pos + _NEAR_ITPARK
    elif cat == "oquv-markazi":
        pos, mix = list(_EDU_POS), list(_EDU_MIX)
        if key == "itpark":
            pos += _ITPARK_POS
    elif cat == "teatr":
        pos, mix = list(_THEATRE_POS), list(_THEATRE_MIX)
    elif cat == "kinoteatr":
        pos, mix = list(_CINEMA_POS), list(_CINEMA_MIX)
    elif key == "pondora":
        pos, mix = list(_GAME_POS), list(_GAME_MIX)
    elif key == "makar":
        pos, mix = list(_BILLIARD_POS), list(_BILLIARD_MIX)
    elif key == "galereya":
        pos, mix = list(_GALLERY_POS), list(_GALLERY_MIX)
    else:
        pos, mix = list(_PARK_POS), list(_PARK_MIX)
    if (spec.get("discount") or spec.get("offer")) and cat in ("kafe", "restoran"):
        pos += _DISCOUNT_POS
    return pos, mix


# ---------------------------------------------------------------------------- demand

# Unmet budget demand near IT Park (no menu item matches): (query, searches per week).
DEMAND = [
    ("tushlik 15000", 34),
    ("ingliz tili 300000", 15),
    ("nonushta 10000", 12),
    ("pitsa 40000", 11),
    ("kofe 10000", 9),
    ("python kurs 400000", 8),
    ("vegetarian 30000", 7),
    ("teatr chiptasi 20000", 6),
]
# Searches with results: (query, results_count, searches in 30 days).
SEARCHES_OK = [
    ("tushlik 30000", 28, 40), ("kofe", 9, 25), ("osh", 8, 22), ("ingliz tili kursi", 4, 18), ("pitsa", 3, 14),
    ("python kurs", 2, 12), ("lagʻmon 30000", 11, 10), ("teatr chiptasi", 1, 9), ("kino", 1, 8), ("IT Park", 1, 6),
    ("shashlik", 9, 7), ("sushi", 1, 5),
]
STUDENT_RECENT = ["tushlik 30000", "ingliz tili kursi", "kofe", "teatr chiptasi"]

# Hour-of-day weights for analytics events.
_H_FOOD = [1, 0, 0, 0, 0, 0, 1, 2, 4, 5, 6, 9, 14, 15, 10, 6, 6, 8, 11, 13, 11, 8, 4, 2]
_H_EDU = [0, 0, 0, 0, 0, 0, 0, 2, 6, 9, 9, 8, 7, 7, 8, 9, 9, 8, 8, 7, 5, 3, 1, 0]
_H_SHOW = [0, 0, 0, 0, 0, 0, 0, 1, 2, 4, 6, 7, 8, 8, 8, 8, 9, 10, 9, 8, 6, 4, 2, 1]

# venue key -> (per-day base counts, weekend multiplier, hour weights)
OWNER_EVENTS = {
    "sabo": ({VenueEventType.view: 95, VenueEventType.direction: 14, VenueEventType.call: 3,
              VenueEventType.qr_visit: 7, VenueEventType.favorite: 1.3}, 1.25, _H_FOOD),
    "itpark": ({VenueEventType.view: 70, VenueEventType.direction: 9, VenueEventType.call: 4,
                VenueEventType.qr_visit: 3, VenueEventType.favorite: 1.0}, 0.7, _H_EDU),
    "ogahiy": ({VenueEventType.view: 55, VenueEventType.direction: 8, VenueEventType.call: 2.5,
                VenueEventType.qr_visit: 4, VenueEventType.favorite: 0.8}, 1.4, _H_SHOW),
}
OWNER_EVENT_DAYS = 60  # two full "month" periods so the month-over-month change is meaningful
OTHER_EVENT_DAYS = 14


# ---------------------------------------------------------------------------- wipe


def _old_names() -> list[str]:
    return [v["name"][0] for v in base_seed.VENUES] + [v["name"][0] for v in VENUES]


def _show_titles() -> list[str]:
    return [s[1][0] for s in base_seed.SHOWS.values()] + [s[1][0] for s in SHOWS.values()]


async def wipe_demo(session: AsyncSession, city_id: int) -> int:
    """Delete the demo venues of ``city_id`` and everything attached to them. Returns
    the number of venues removed. Does not commit."""
    ids = list(
        (
            await session.scalars(
                select(Venue.id).where(
                    Venue.city_id == city_id,
                    or_(Venue.tags.contains([DEMO_TAG]), Venue.name["uz"].astext.in_(_old_names())),
                )
            )
        ).all()
    )
    nosync = {"synchronize_session": False}
    if ids:
        sec_ids = select(MenuSection.id).where(MenuSection.venue_id.in_(ids))
        course_ids = select(Course.id).where(Course.venue_id.in_(ids))
        for stmt in (
            delete(VenuePhoto).where(VenuePhoto.venue_id.in_(ids)),
            delete(Review).where(Review.venue_id.in_(ids)),
            delete(Favorite).where(Favorite.venue_id.in_(ids)),
            delete(VenueEvent).where(VenueEvent.venue_id.in_(ids)),
            delete(Enrollment).where(Enrollment.course_id.in_(course_ids)),
            delete(Course).where(Course.venue_id.in_(ids)),
            delete(CourseSection).where(CourseSection.venue_id.in_(ids)),
            delete(MenuItem).where(MenuItem.section_id.in_(sec_ids)),
            delete(MenuSection).where(MenuSection.venue_id.in_(ids)),
            delete(Session).where(Session.venue_id.in_(ids)),
            delete(Venue).where(Venue.id.in_(ids)),
        ):
            await session.execute(stmt.execution_options(**nosync))
    # Demo shows that no remaining session uses.
    await session.execute(
        delete(Show)
        .where(Show.title["uz"].astext.in_(_show_titles()), ~exists().where(Session.show_id == Show.id))
        .execution_options(**nosync)
    )
    # Search logs written by the demo seeds.
    demo_phones = [_demo_phone(i) for i in range(len(DEMO_USERS))] + [STUDENT_PHONE]
    demo_user_ids = select(User.id).where(User.phone.in_(demo_phones))
    old_queries = [q for _, q, *_ in base_seed.DEMAND] + [q for _, q, *_ in base_seed.SEARCHES_OK]
    await session.execute(
        delete(SearchLog)
        .where(or_(SearchLog.user_id.in_(demo_user_ids),
                   (SearchLog.user_id.is_(None)) & SearchLog.query.in_(old_queries)))
        .execution_options(**nosync)
    )
    await session.flush()
    return len(ids)


# ---------------------------------------------------------------------------- seed


async def _ensure_city(session: AsyncSession) -> tuple[City, dict[str, Category]]:
    city = await session.scalar(select(City).where(City.slug == CITY_SLUG))
    if city is None:
        city = City(slug=CITY_SLUG, name=_i18n("Urganch", "Ургенч", "Urgench"), lat=CENTER[0], lng=CENTER[1], sort=0)
        session.add(city)
    cats = {c.slug: c for c in (await session.scalars(select(Category))).all()}
    for i, (slug, kind, uz, ru, en, icon) in enumerate(CATEGORIES):
        if slug not in cats:
            cats[slug] = Category(slug=slug, kind=kind, name=_i18n(uz, ru, en), icon=icon, sort=i + 1)
            session.add(cats[slug])
    await session.flush()
    return city, cats


async def _user(session: AsyncSession, phone: str, name: str, city_id: int, role: UserRole = UserRole.user) -> User:
    u = await session.scalar(select(User).where(User.phone == phone))
    if u is None:
        u = User(phone=phone, name=name, role=role, city_id=city_id, lang=Lang.uz)
        session.add(u)
    else:
        u.name = name
        u.is_active = True
        if u.role != UserRole.admin:
            u.role = role
    await session.flush()
    return u


def _scope_ok(scope: str, tags: list[str]) -> bool:
    if scope == "all":
        return True
    if scope == "coffee":
        return bool({"coffee", "dessert", "breakfast"} & set(tags))
    return bool({"lunch", "dinner"} & set(tags))


async def seed_itpark(session: AsyncSession, *, now: datetime | None = None, media_src: Path | None = None) -> dict:
    """Replace the Urganch demo venues with the IT Park demo. Commits. Returns a summary."""
    settings = get_settings()
    tz = ZoneInfo(settings.timezone)
    now = (now or datetime.now(timezone.utc)).astimezone(tz)
    today = now.date()
    rng = random.Random(20261220)
    media = _Media(media_src or DEMO_MEDIA_DIR, Path(settings.media_dir))

    def ago(**kw) -> datetime:
        return now - timedelta(**kw)

    city, cats = await _ensure_city(session)
    removed = await wipe_demo(session, city.id)

    # -- users
    owner = await _user(session, OWNER_PHONE, "Biznes demo", city.id, UserRole.owner)
    student = await _user(session, STUDENT_PHONE, "Talaba demo", city.id)
    profile = await session.get(StudentProfile, student.id)
    if profile is None:
        profile = StudentProfile(user_id=student.id, full_name="Talaba demo", university="")
        session.add(profile)
    profile.full_name = "Talaba demo"
    profile.university = "Urganch davlat universiteti"
    profile.course_year = 2
    profile.status = StudentStatus.verified
    profile.reject_reason = None
    profile.verified_at = profile.verified_at or ago(days=21)
    people = [await _user(session, _demo_phone(i), n, city.id) for i, n in enumerate(DEMO_USERS)]

    # -- venues
    venues: dict[str, Venue] = {}
    specs = {s["key"]: s for s in VENUES}
    menu_age: dict[str, int] = {}
    for n, spec in enumerate(VENUES):
        key = spec["key"]
        transit = spec.get("transit")
        tags = [DEMO_TAG, *spec.get("tags", [])]
        # Menu/price age in days: fresh (< price_stale_days) except a few venues with
        # ``price_age`` (15-30 days) so the "price may be outdated" label shows in the demo.
        age = 0 if spec.get("owner") else rng.choice([0, 0, 1, 1, 2, 3, 5, 7, 10, 12])
        if spec.get("price_age"):
            age = spec["price_age"]
        menu_age[key] = age
        v = Venue(
            city_id=city.id,
            category_id=cats[spec["cat"]].id,
            owner_id=owner.id if spec.get("owner") else None,
            name=_i18n(*spec["name"]),
            description=_t(spec.get("desc")),
            landmark=_t(spec.get("landmark")),
            address=_address(spec["street"], spec["no"]),
            lat=spec["ll"][0],
            lng=spec["ll"][1],
            phone=None if spec.get("no_phone") else f"+998 62 000 0{1 + n // 100} {n % 100 + 1:02d}",
            hours=spec.get("hours"),
            always_open=spec.get("always_open", False),
            transit_stop=_i18n(*transit[0]) if transit else None,
            transit_stop_distance_m=transit[1] if transit else None,
            transit_routes=list(transit[2]) if transit else [],
            student_discount_percent=spec.get("discount"),
            discount_note=_t(spec.get("discount_note")),
            discount_hours=spec.get("discount_hours"),
            student_offer=spec.get("offer"),
            price_from=spec.get("price_from"),
            price_unit=spec.get("unit"),
            is_free=spec.get("is_free", False),
            tags=tags,
            is_verified=spec.get("verified", False),
            subscription_plan=spec.get("plan"),
            subscription_until=now + timedelta(days=spec.get("plan_days", 90), hours=1) if spec.get("plan") else None,
            rating_avg=0.0,
            rating_count=0,
            listing_updated_at=ago(hours=2) if age == 0 else ago(days=age, hours=rng.randint(1, 8)),
            is_active=True,
        )
        venues[key] = v
        session.add(v)
    await session.flush()

    # -- menus
    menu_names: dict[str, list[tuple[str, str]]] = {}
    for key, sections in MENUS.items():
        v = venues[key]
        scope = DISCOUNT_SCOPE.get(key, "lunch")
        has_discount = bool(v.student_discount_percent)
        age = menu_age[key]
        names: list[tuple[str, str]] = []
        for s_i, (sec_name, items) in enumerate(sections):
            sec = MenuSection(venue_id=v.id, name=_i18n(*sec_name), sort=s_i)
            rows = []
            for i, (dish, price) in enumerate(items):
                uz, ru, en, desc, tags, photo = DISHES[dish]
                item_age = age if rng.random() > 0.2 else max(0, age - rng.randint(1, 3))
                rows.append(MenuItem(
                    name=_i18n(uz, ru, en),
                    description=_t(desc),
                    price=price,
                    tags=list(tags),
                    discount_eligible=has_discount and _scope_ok(scope, tags),
                    photo_url=media.get(photo),
                    price_updated_at=ago(hours=rng.randint(1, 3)) if item_age == 0 else ago(days=item_age, hours=rng.randint(1, 6)),
                    is_available=True,
                    sort=i,
                ))
                if s_i == 0:
                    names.append((uz, ru))
            sec.items = rows
            session.add(sec)
        menu_names[key] = names
    await session.flush()

    # -- venue photos: place photo(s) first, then dishes from the menu
    photo_rows: list[dict] = []
    for key, spec in specs.items():
        v = venues[key]
        urls: list[str] = []
        if "photos" in spec:
            wanted = list(spec["photos"])
        else:
            first = spec.get("photo_first") or STYLE_PHOTO.get(spec.get("style", "cafe"), STYLE_PHOTO["cafe"])
            wanted = [tuple(first)]
            for _, items in MENUS.get(key, []):
                for dish, _price in items:
                    wanted.append(DISHES[dish][5])
        limit = 4 if key in ("sabo", "itpark", "ogahiy") else rng.choice([3, 3, 4])
        for w in wanted:
            url = media.get(w)
            if url and url not in urls:
                urls.append(url)
            if len(urls) >= limit:
                break
        for i, url in enumerate(urls):
            photo_rows.append(dict(venue_id=v.id, review_id=None, url=url, sort=i, created_at=ago(days=30, minutes=i)))
    if photo_rows:
        await session.execute(insert(VenuePhoto), photo_rows)

    # -- shows + sessions
    shows: dict[str, Show] = {}
    for key, (kind, title, genre, desc, minutes, age_r, poster) in SHOWS.items():
        shows[key] = Show(kind=kind, title=_i18n(*title), genre=_i18n(*genre), description=_i18n(*desc),
                          duration_min=minutes, age_rating=age_r, poster_url=media.get(poster))
        session.add(shows[key])
    await session.flush()

    def at(day, hhmm: str) -> datetime:
        h, m = map(int, hhmm.split(":"))
        return datetime.combine(day, time(h, m), tzinfo=tz)

    session_rows: list[dict] = []
    for off in range(10):
        day = today + timedelta(days=off)
        for show_key, hhmm, price, hall in THEATRE_WEEK.get(day.weekday(), []):
            if "|" in show_key:
                a, b = show_key.split("|")
                show_key = a if (off // 7) % 2 == 0 else b
            session_rows.append(dict(venue_id=venues["ogahiy"].id, show_id=shows[show_key].id,
                                     starts_at=at(day, hhmm), price=price, hall=hall))
    for off in range(7):
        day = today + timedelta(days=off)
        weekend = day.weekday() >= 5
        for show_key, hhmm, hall, flag in CINEMA_DAY:
            if flag == "we" and not weekend:
                continue
            session_rows.append(dict(venue_id=venues["iqbol"].id, show_id=shows[show_key].id, starts_at=at(day, hhmm),
                                     price=_cinema_price(hall, hhmm, weekend), hall=hall))
    await session.execute(insert(Session), session_rows)

    # -- courses
    course_titles: dict[str, list[str]] = {}
    for vkey, courses in COURSES.items():
        v = venues[vkey]
        sections: dict[str, CourseSection] = {}
        for sec_name, *_ in courses:
            if sec_name[0] not in sections:
                sections[sec_name[0]] = CourseSection(venue_id=v.id, name=_i18n(*sec_name), sort=len(sections))
                session.add(sections[sec_name[0]])
        await session.flush()
        for i, (sec_name, title, days, start, months, group, price, desc) in enumerate(courses):
            h, m = map(int, start.split(":"))
            session.add(Course(venue_id=v.id, section_id=sections[sec_name[0]].id, title=_i18n(*title),
                               description=_t(desc), days=list(days), start_time=time(h, m), duration_months=months,
                               max_group=group, price_monthly=price, is_active=True, sort=i))
        v.price_from = min(c[6] for c in courses)
        course_titles[vkey] = [c[1][0] for c in courses]
    venues["ogahiy"].price_from = 20000
    venues["iqbol"].price_from = 25000
    await session.flush()

    # -- reviews
    review_rows: list[dict] = []
    for key, spec in specs.items():
        v = venues[key]
        near = _haversine(ITPARK, spec["ll"]) < 600
        pos, mix = _pools(key, spec, near)
        n = 12 if spec.get("owner") else rng.randint(4, 11)
        authors = rng.sample(range(len(people)), n)
        used: set[str] = set()
        for j, ai in enumerate(authors):
            rating = rng.choices([5, 4, 3], weights=[55, 33, 12])[0]
            pool = mix if rating == 3 else pos
            choices = [t for t in pool if t not in used] or pool
            text_ = rng.choice(choices)
            used.add(text_)
            dish_uz, dish_ru = rng.choice(menu_names.get(key) or [("Osh", "Плов")])
            course = rng.choice(course_titles.get(key) or ["Ingliz tili"])
            show = rng.choice(["Tohir va Zuhra", "Kelinlar qoʻzgʻoloni", "Alpomish"] if key == "ogahiy"
                              else ["Soʻnggi bekat", "Tungi Urganch", "Kulgili oila", "Kichik sayyoh"])
            text_ = text_.format(dish=dish_uz, dish_l=dish_uz[:1].lower() + dish_uz[1:], dish_ru=dish_ru.lower(),
                                 course=course, show=show)
            # Spread over the last 2 months; the first review of every venue is recent.
            created = ago(days=rng.randint(1, 9) if j == 0 else rng.randint(2, 60), minutes=rng.randint(0, 600))
            review_rows.append(dict(venue_id=v.id, user_id=people[ai].id, author_name=people[ai].name, rating=rating,
                                    text=text_, status=ReviewStatus.published, created_at=created))
    await session.execute(insert(Review), review_rows)
    await session.flush()
    await recompute_ratings(session, [v.id for v in venues.values()])

    # A few reviews carry a photo of a dish.
    for key in MENUS:
        if rng.random() > 0.4:
            continue
        photos = [p for p in (media.get(DISHES[d][5]) for _, items in MENUS[key] for d, _ in items) if p]
        if not photos:
            continue
        rid = await session.scalar(
            select(Review.id).where(Review.venue_id == venues[key].id, Review.rating >= 4)
            .order_by(Review.created_at.desc()).limit(1)
        )
        if rid is not None:
            session.add(VenuePhoto(venue_id=venues[key].id, review_id=rid, url=rng.choice(photos), sort=0))

    # -- favorites of the demo student
    for key in ("sabo", "itpark", "ogahiy", "iqbol", "jasmin", "amir_temur", "premium"):
        session.add(Favorite(user_id=student.id, venue_id=venues[key].id, created_at=ago(days=rng.randint(1, 20))))

    # -- enrollments (admin inbox)
    it_courses = list((await session.scalars(
        select(Course).where(Course.venue_id == venues["itpark"].id).order_by(Course.sort))).all())
    impera_course = await session.scalar(select(Course).where(Course.venue_id == venues["impera"].id).order_by(Course.sort).limit(1))
    for course, person, note, st in (
        (it_courses[0], people[5], "Kechki guruh boʻlsa yaxshi", RequestStatus.new),
        (it_courses[1], people[10], None, RequestStatus.new),
        (it_courses[6], people[16], "Oʻgʻlim 11 yoshda", RequestStatus.in_progress),
        (impera_course, people[2], "Hozirgi darajam B1", RequestStatus.new),
    ):
        session.add(Enrollment(course_id=course.id, user_id=person.id, name=person.name, phone=person.phone,
                               note=note, status=st, created_at=ago(days=rng.randint(0, 5), hours=rng.randint(1, 10))))

    # -- analytics events
    event_rows: list[dict] = []
    people_ids = [p.id for p in people]

    def add_events(v: Venue, base: dict, weekend_mult: float, hours_w: list[int], days: int, growth: float) -> None:
        for d in range(days, -1, -1):
            day = today - timedelta(days=d)
            progress = 1 - d / days
            f = (1 + growth * progress) * (weekend_mult if day.weekday() >= 5 else 1.0) * rng.uniform(0.85, 1.15)
            for etype, per_day in base.items():
                lam = per_day * f
                cnt = int(lam) + (1 if rng.random() < lam - int(lam) else 0)
                for _ in range(cnt):
                    hour = rng.choices(range(24), weights=hours_w)[0]
                    ts = datetime.combine(day, time(hour, rng.randrange(60), rng.randrange(60)), tzinfo=tz)
                    if ts >= now:
                        continue
                    uid = rng.choice(people_ids) if etype in (VenueEventType.qr_visit, VenueEventType.favorite) else None
                    event_rows.append(dict(venue_id=v.id, type=etype, user_id=uid, created_at=ts))

    for key, (base, wk, hw) in OWNER_EVENTS.items():
        add_events(venues[key], base, wk, hw, OWNER_EVENT_DAYS, 0.6)
    for key, spec in specs.items():
        if key in OWNER_EVENTS:
            continue
        views = rng.uniform(4, 16)
        base = {VenueEventType.view: views, VenueEventType.direction: views * 0.14, VenueEventType.call: views * 0.03}
        hw = _H_EDU if spec["cat"] == "oquv-markazi" else _H_SHOW if spec["cat"] in ("teatr", "kinoteatr", "kongilochar") else _H_FOOD
        add_events(venues[key], base, 1.2, hw, OTHER_EVENT_DAYS, 0.2)
    for i in range(0, len(event_rows), 5000):
        await session.execute(insert(VenueEvent), event_rows[i : i + 5000])

    # -- search logs (unmet demand + popular searches near IT Park)
    log_rows: list[dict] = []

    def jitter(meters: float = 1200) -> tuple[float, float]:
        lat, lng = ITPARK
        return (lat + rng.uniform(-meters, meters) / 111_320,
                lng + rng.uniform(-meters, meters) / (111_320 * math.cos(math.radians(lat))))

    def log(q: str, results: int, created: datetime, user_id: int | None) -> None:
        bq = parse_budget(q)
        budget = bq.has_price
        la, ln = jitter()
        log_rows.append(dict(
            user_id=user_id, city_id=city.id, query=q,
            parsed={**bq.to_dict(), "radius_m": bq.radius_m or 1500} if budget else None,
            demand_key=demand_key(bq) if budget else None,
            results_count=results, lat=la, lng=ln, created_at=created,
        ))

    for q, per_week in DEMAND:
        for _ in range(per_week):  # last 7 days
            log(q, 0, ago(seconds=rng.randint(600, 7 * 86400 - 600)), rng.choice(people_ids))
        for _ in range(int(per_week * 2.6)):  # days 7..30 (a bit lower: demand is growing)
            log(q, 0, ago(seconds=rng.randint(7 * 86400 + 600, 30 * 86400)), rng.choice(people_ids))
    for q, results, count in SEARCHES_OK:
        for _ in range(count):
            log(q, results, ago(seconds=rng.randint(600, 30 * 86400)), rng.choice(people_ids))
    for i, q in enumerate(STUDENT_RECENT):
        log(q, 5, ago(hours=3 + i * 7), student.id)
    await session.execute(insert(SearchLog), log_rows)

    await session.commit()

    by_cat: dict[str, list[tuple[str, int]]] = {}
    for key, spec in specs.items():
        by_cat.setdefault(spec["cat"], []).append((spec["name"][0], round(_haversine(ITPARK, spec["ll"]))))
    return {
        "removed_venues": removed,
        "venues": len(venues),
        "by_category": by_cat,
        "photos_found": sum(1 for u in media.cache.values() if u),
        "photos_missing": sorted(k for k, u in media.cache.items() if not u),
        "reviews": len(review_rows),
        "sessions": len(session_rows),
        "events": len(event_rows),
        "search_logs": len(log_rows),
        "owner_phone": OWNER_PHONE,
        "student_phone": STUDENT_PHONE,
        "owner_venues": [specs[k]["name"][0] for k in specs if specs[k].get("owner")],
    }


# ---------------------------------------------------------------------------- CLI


async def _main() -> None:
    from app import models  # noqa: F401  (register tables)

    try:
        await base_seed.init_schema(False)
        async with SessionLocal() as s:
            summary = await seed_itpark(s)
        print(f"removed {summary['removed_venues']} old demo venues, added {summary['venues']}")
        for cat, items in summary["by_category"].items():
            print(f"  {cat}: " + ", ".join(f"{n} ({d} m)" for n, d in sorted(items, key=lambda x: x[1])))
        print(f"reviews {summary['reviews']}, sessions {summary['sessions']}, events {summary['events']}, "
              f"search logs {summary['search_logs']}")
        print(f"photos: {summary['photos_found']} copied; missing: {', '.join(summary['photos_missing']) or '-'}")
        print(f"owner {summary['owner_phone']} -> {', '.join(summary['owner_venues'])}; student {summary['student_phone']}")
    finally:
        await engine.dispose()


def main() -> None:
    asyncio.run(_main())


if __name__ == "__main__":
    main()
