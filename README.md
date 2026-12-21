<p align="center"><img src="app/src/main/res/drawable-nodpi/logo_wordmark.png" alt="Yonimda" height="64"></p>

<h3 align="center">Qo‘rqmang. Yonimda bor.</h3>

<p align="center">Talabalar uchun shahar ilovasi — birinchi shahar: <b>Urganch</b>.<br>
Urganch IT Park hakatoni · jamoa <b>Qareken</b></p>

---

## Muammo

Talaba kafega kirguncha narxni bilmaydi. Menyuni ochadi, narxni ko‘radi va chiqib ketadi.
Kafe esa yonidan o‘tib ketayotgan talabani ko‘rmaydi.

## Yechim

Talaba pulini yozadi (masalan, `tushlik 25000`) — Yonimda yaqin atrofdagi:

1. **eng arzon taklifni** birinchi ko‘rsatadi,
2. **talaba chegirmasini** beradi — kassada QR-kod (har 60 soniyada yangilanadi, bir marta ishlaydi),
3. **yo‘lni** ilovaning o‘zida ko‘rsatadi (piyoda / mashinada).

Kafe esa o‘z panelida ko‘radi: nechta talaba kelgan va **talabalar nimani qidirib, topa olmagan**.

## Imkoniyatlar

| Talaba uchun | Kafe / biznes uchun |
|---|---|
| Byudjet bo‘yicha qidiruv («tushlik 25000») | Maskan qo‘shish, menyu va narxlar |
| Talaba chegirmasi + dinamik QR-kod | QR-kodni skaner qilish (kamera) |
| Xarita va yo‘l — o‘z serverimizda | Statistika: tashriflar, topilmagan qidiruvlar |
| «Bugun nima bor?» — kino, teatr, tadbirlar | Web admin panel |
| Saqlanganlar, sharhlar, kurslar | |
| O‘zbekcha · Русский · English | |

## Texnologiyalar

- **Android:** Kotlin, Jetpack Compose (Material 3), Retrofit + kotlinx.serialization, Coil, MapLibre, CameraX + ML Kit (QR skaner), zxing (QR chizish). minSdk 24.
- **Backend:** Python FastAPI, PostgreSQL + PostGIS, Docker Compose, 93 ta avtomatik test.
- **Xarita:** OpenStreetMap ma’lumotlari asosida o‘z vektor tayllarimiz (PMTiles) va o‘z OSRM yo‘nalish serverimiz — ko‘cha nomlari o‘zbekcha. Tashqi xarita xizmatiga to‘lov yo‘q.

## Tuzilma

```
app/       Android ilova (Kotlin, Compose)
backend/   FastAPI server, ma’lumotlar bazasi, testlar, deploy skriptlari
design/    UI/UX maketlar (23 ta ekran)
docs/      API, arxitektura, xarita, yo‘l xaritasi, pitch PDF va demo video
```

## Ishga tushirish

**Backend**

```bash
cd backend
cp .env.example .env          # parollarni to‘ldiring: openssl rand -hex 32
docker compose up -d --build
docker compose exec api python -m app.seed_itpark   # IT Park atrofidagi demo ma’lumotlar
```

Batafsil: [`backend/deploy/README.md`](backend/deploy/README.md), API: [`docs/API.md`](docs/API.md).

**Android**

Android Studio’da oching yoki:

```bash
./gradlew :app:assembleDebug
```

Server manzili `app/build.gradle.kts` dagi `API_BASE_URL` da.

## Demo

- **APK yuklab olish:** [yonimda-test.apk](https://github.com/nawrizbey/yonimda/releases/download/v1.0/yonimda-test.apk) (Android 7.0+, 17 MB)
- Video (1 daqiqa): [`docs/Yonimda_MVP_demo_10mb.mp4`](docs/Yonimda_MVP_demo_10mb.mp4)
- Pitch: [`docs/Yonimda_pitch_Qareken.pdf`](docs/Yonimda_pitch_Qareken.pdf)
- Test kirish (SMS test rejimida, kod ilovada ko‘rsatiladi):
  talaba `+998 90 000 00 02`, kafe egasi `+998 90 000 00 01`

> Joylar haqiqiy (OpenStreetMap). Menyu, narxlar va statistika — **namuna** (demo), pilotdan oldin o‘chiriladi.

## Jamoa — Qareken

| | |
|---|---|
| Baltabaev Nawrizbay | dasturchi, mentor |
| Najimov Aqilbek | UI/UX dizayner |
| Jenisbaeva Aysuliw | loyiha menejeri |
| Rauajov Ernazar | backend dasturchi |

## Litsenziyalar

Xarita ma’lumotlari © [OpenStreetMap](https://www.openstreetmap.org/copyright) hissachilari (ODbL).
Demo rasmlar mualliflari: [`backend/demo_media/CREDITS.md`](backend/demo_media/CREDITS.md).
