# Yonimda API — contract (v1)

Yonimda is a city guide for students (first city: Urganch, Khorezm). The Android app
(Kotlin/Compose) talks to this FastAPI backend. Designs: `design/*.dc.html` (static HTML
mockups, one per screen; titles in `design/canvas.json`).

Base URL: `https://<host>/api/v1`. All responses are JSON, snake_case.

## Conventions

- **Language**: `?lang=uz|ru|en` or `Accept-Language`; default `uz`. Localized fields come
  back as plain strings in that language (`app.i18n.tr`).
- **Location**: endpoints that show distances take optional `?lat=&lng=` (user position).
  Without it, distances are null and "distance" sorting falls back to rating.
- **Auth**: `Authorization: Bearer <access_token>`. Guests can browse everything; writes
  need a user.
- **Paging**: `?limit=20&offset=0`; list responses are `{"items": [...], "total": N}`.
- **Errors**: FastAPI default `{"detail": "<code>"}` with short snake_case codes
  (`auth_required`, `not_found`, `invalid_code`, ...). Validation errors are 422.
- **Money**: integers in so'm. Display strings are pre-formatted by the server where the
  design shows them (`price_text`, `"32 000"`), but raw ints are always included too.
- **Times**: ISO-8601 with offset; local timezone Asia/Tashkent.
- **Venue card**: every venue list uses `VenueCard` from `app/cards.py` (build with
  `venue_card(...)`). Do not invent other venue list shapes.
  `VenueCard` = `{id, name, category, address, lat, lng, rating, rating_count, distance_m, distance_text, open, discount_percent, badge, price_text, extra, photo_url, is_verified, is_favorite, is_demo, student_offer}`:
  - `is_demo: bool` — invented demo content (venue has the hidden `demo` tag); show a "Demo maʼlumot" label. Venue tags are never returned by the API.
  - `student_offer: str | null` — free-form student deal when there is no percent ("Choy bepul", "Talaba kombo 22 000").
  - `badge` = "Talaba −10%" when `discount_percent` is set, else `student_offer`, else "1-dars bepul" (education), else null.
  - `is_verified` ("Tasdiqlangan") is set only by an admin; it is not tied to a subscription plan or payment.

## Shared code (already written — use, don't rewrite)

| module | what |
|---|---|
| `app/models.py` | all tables + enums (read its docstring for JSON formats) |
| `app/deps.py` | `DB`, `LangDep`, `OptionalUser`, `CurrentUser`, `OwnerUser`, `PointDep`, `PageDep` |
| `app/i18n.py` | `tr(json, lang)`, `msg(key, lang)` |
| `app/hours.py` | `open_status(...)`, `hours_summary(...)`, `local_now()` |
| `app/geo.py` | `distance_expr(lat,lng)` (SQL), `haversine_m`, `format_distance`, `walk_minutes`, `format_price`, `discounted` |
| `app/cards.py` | `VenueCard`, `venue_card(...)`, `CategoryOut`, `category_out`, `media(path)` |
| `app/security.py` | `make_token`, `decode_token`, `hash_code`, `normalize_phone` |
| `app/main.py` | includes `app/routers/<name>.py` → `router` under `/api/v1`; admin from `app/admin.py:setup_admin(app)` |

## Endpoints

### catalog (`app/routers/catalog.py`)
- `GET /cities` → `[{id, slug, name, lat, lng}]`
- `GET /categories?city=` → `[CategoryOut + venue_count]` (sorted by `sort`)
- `GET /home?city=urganch&lat&lng` → `{city, categories:[...], afisha:[AfishaItem], nearby:[VenueCard] (≤10, by distance or rating)}`
  - `AfishaItem` = `{session_id, show_id, venue_id, venue_name, title, kind_label ("Kino"/"Teatr"), starts_at, time ("19:30"), poster_url, price, discounted_price}` — today's upcoming sessions, earliest first, one per show, ≤10.
- `GET /venues?category=<slug>&city=&lat&lng&sort=distance|rating|price&open_now=bool&discount=bool&free=bool&max_distance_m=&tag=&section=&day=today|tomorrow&limit&offset`
  (`discount=true` = percent discount **or** free-form `student_offer`; `tag=demo` is ignored.)
  → `{items:[VenueCard], total, header:{title, subtitle, hint}}`
  - `subtitle` like the design: "24 ta joy", "3 ta kinoteatr · bugun 21 seans", "31 ta markaz · narx oyiga".
  - Category-specific card fields: cinema/theatre → `extra` = "seans 19:30" / "bugun 20:00" (next session), `price_text` = cheapest upcoming ticket; education → `price_text` = cheapest course `/oy`; `section` filters education venues by course section name; food → `price_text` from `price_from` (`~35 000 so'm`).
  - `sort=price`: cheapest first ("Arzonroq birinchi").
- `GET /venues/{id}?lat&lng` → `VenueDetail` = VenueCard fields + `{description, landmark, phone, hours_lines:[str], photos:[url], photo_count, transit:{stop, distance_m, distance_text, routes:[str]} | null, walk:{distance_text, minutes} | null, tabs:["overview","menu"|"sessions"|"courses","reviews"], discount:{percent, note, hours, offer} | null, listing_updated_at, is_favorite}`. Records a `view` VenueEvent.
  - `discount` is set when the venue has a percent or a `student_offer`. Offer-only venues: `percent` = null, `note` = the offer text (plus " · <discount note>" if any) — render `note` alone; `offer` = the raw offer text (null for percent-only venues).
- `POST /venues/{id}/events` body `{type: "direction"|"call"}` → 204. (Analytics for the business panel.)
- `GET /map/venues?city&category&lat&lng` → `[VenueCard]` (all active, ≤500).
- `GET /afisha?city&date=YYYY-MM-DD` → `[AfishaItem]`.

### search (`app/routers/search.py`)
- `GET /search?q=&city&lat&lng` → `{categories:[CategoryOut + venue_count], venues:[VenueCard] (≤5), total_venues, budget: BudgetResult | null}`
  - Matches venue names/addresses (any language, case-insensitive) and category names.
  - If `q` looks like a budget query (contains a price), `budget` is filled (same as below).
- `GET /search/budget?q=&city&lat&lng&radius_m=` → `BudgetResult`
  - `{understood:{what: str|null, tags:[str], max_price:int|null, max_price_text, radius_m, radius_text}, items:[BudgetItem], total}`
  - `BudgetItem` = `{venue: VenueCard, item_id, item_name, item_description, price, price_text, discounted_price, discounted_text ("−10% · 13 500") | null, no_discount_text | null, price_updated_text ("Narx: bugun" / "2 kun oldin"), price_stale: bool}` — menu items with `price <= max_price` whose tags match, within radius, cheapest first.
  - `venue.is_demo` / `venue.student_offer` / `venue.badge` come with the embedded `VenueCard`.
  - `price_stale` = price not updated for more than `price_stale_days` (14) days → show "Narx eskirgan boʻlishi mumkin".
  - `no_discount_text` is null for venues with a `student_offer` (the badge shows the offer). A "talaba/chegirma" query keeps discount-eligible items of percent venues and all items of offer venues.
  - Parser (rule-based, uz/ru/en): numbers "20 000", "20000", "20k", "20 ming", "20 тыс"; keywords → tags (tushlik/обед/lunch→lunch, nonushta/завтрак/breakfast→breakfast, kechki ovqat/ужин/dinner→dinner, kofe/кофе/coffee→coffee, choy/чай/tea→tea, shirinlik/десерт/dessert→dessert, vegetarian, fast food/fastfud), distance "1,5 km"/"500 m"; default radius 1500 m.
  - Logs every search into `SearchLog` (`demand_key` like "Tushlik 20 000 soʻmgacha", `results_count`).
- `GET /search/suggestions?city` → `{budget_examples:[str], recent:[str]}` ("Tushlik 20 000 soʻmgacha", "Kofe 15 000 gacha", "Talaba chegirmasi bor", "Hozir ochiq").

### venue tabs (`app/routers/venue_tabs.py`)
- `GET /venues/{id}/menu` → `{updated_text ("Menyu yangilandi: 2 kun oldin"), discount_percent, sections:[{id, name, items:[{id, name, description, price, price_text, discounted_price, photo_url, price_updated_at, price_stale}]}]}`
  - `price_stale: bool` = `price_updated_at` older than `price_stale_days` (default 14; null → false).
- `GET /venues/{id}/sessions?date=YYYY-MM-DD` → `{dates:[{date, label ("Bugun","Ertaga","Sha 14")}] (next 7 days having sessions, always incl. today), updated_text, shows:[{show_id, title, kind, genre, duration_text ("1 soat 45 daq"), age_rating, poster_url, price, price_text, discounted_price, discounted_text, times:[{session_id, time, starts_at, is_past}]}]}`
- `GET /venues/{id}/courses?section=` → `{sections:[{id, name}], updated_text, items:[{id, title, section, days_text ("Du, Chor, Ju"), start_time ("15:00"), duration_text ("6 oy"), group_text ("12 kishigacha guruh"), price_monthly, price_text, discounted_price}]}`
- `POST /courses/{id}/enroll` body `{name, phone, note?}` (user optional) → `{id, status}` 201
- `GET /venues/{id}/reviews?limit&offset` → `{rating, rating_count, distribution:{"5":n,...,"1":n}, photos:[url], photo_count, items:[{id, author_name, initial, rating, text, created_text ("3 kun oldin"), created_at, photos:[url], is_mine}], total}`
- `POST /venues/{id}/reviews` (auth) multipart: `rating` 1-5, `text?`, `photos[]?` (≤5 images) → review; one per user per venue (second → 409 `already_reviewed`; use PUT to edit). Updates `rating_avg/rating_count`.
- `PUT /venues/{id}/reviews/mine`, `DELETE /venues/{id}/reviews/mine`.

### auth (`app/routers/auth.py`)
- `POST /auth/otp/request` `{phone}` → `{sent: true, resend_after: 60, dev_code?}` (`dev_code` only when `env != prod`). Rate-limit: one per `otp_resend_seconds` per phone (429 `too_many_requests`).
- `POST /auth/otp/verify` `{phone, code}` → `{access_token, refresh_token, user: UserOut, is_new}`; errors `invalid_code`, `code_expired`, `too_many_attempts`.
- `POST /auth/refresh` `{refresh_token}` → `{access_token, refresh_token}`.
- SMS sender: `log` provider logs the code; `eskiz` provider stub (Eskiz.uz API) behind `sms_provider` setting.

### me (`app/routers/me.py`)
- `GET /me` → `UserOut` = `{id, phone, name, lang, city:{slug,name}|null, role, student: StudentOut|null, owned_venue_ids:[int]}`
- `PATCH /me` `{name?, lang?, city?}`
- `GET /me/favorites?category=&lat&lng` → `{items:[VenueCard], total, categories:[CategoryOut + count]}`
- `PUT /me/favorites/{venue_id}` → 204; `DELETE /me/favorites/{venue_id}` → 204
- `POST /feedback` `{message, contact?}` (user optional) → 201

### student (`app/routers/student.py`)
- `GET /student` (auth) → `StudentOut` = `{full_name, university, course_year, status, reject_reason}` or 404
- `POST /student` (auth) multipart `full_name, university, course_year, card_photo` → status `pending` (re-submit allowed when rejected)
- `GET /student/qr` (auth, verified only, else 403 `student_not_verified`) → `{token, code ("YON · 4821"), expires_at, refresh_in_seconds, full_name, university, course_year}`
  - `token` = base64url("`<user_id>.<window>.<nonce>.<hmac>`"): window = `unix_time // qr_window_seconds` (**60 s**), random 12-hex nonce so every issued token is unique, HMAC-SHA256 (24 hex) over user id, window and nonce. The app renders it as a QR and must refresh after `refresh_in_seconds` (≤ 60). `code` = 4 digits derived from the same HMAC, for display.
  - A token is accepted in its own window and the next one (clock skew / network delay), nothing older, and **can be redeemed only once** (see scan).
- `GET /student/discounts?lat&lng` → `[VenueCard]` venues with a student discount (percent or `student_offer`).

### business (`app/routers/business.py`) — owners (role owner/admin) for their venues
- `POST /business/requests` (auth) `{venue_name, category_id, landmark?, address, lat?, lng?, contact_name?, phone?, note?}` → 201 (the "Maskan qoʻshish" form; phone defaults to the user's).
- `GET /business/venues` → `[{venue: VenueCard, subscription:{plan, until, days_left, text ("Start obunasi · bepul oy, 12 kun qoldi")}}]`
- `GET /business/venues/{id}/stats?period=today|week|month` → `{period, metrics:[{key: qr_visit|view|direction|call, label, value, change_percent}]}` — change vs previous period of equal length.
  - `qr_visit` label: "Tasdiqlangan chegirmalar" / "Подтверждённые скидки" / "Verified discount redemptions" (key unchanged).
- `GET /business/venues/{id}/demand?period=` → `[{label: demand_key, count}]` — unmet searches (results_count = 0) in the venue's city within 3 km, top 10.
- `GET /business/venues/{id}/price-compare` → `[{item_id, item_name, price, avg_price, venues_compared, text ("1 km ichidagi 3 kafeda oʻrtacha 28 500 soʻm")}]` — same-named items (case-insensitive uz name) in same-category venues within 1 km.
- `POST /business/venues/{id}/scan` `{token}` → `{valid, student:{full_name, university, course_year}, discount_percent, discount_note, discount_hours, student_offer}`; records `qr_visit` and a `qr_redemptions` row (sha256 of the token payload, student, venue, scanning user, time — one-time use + audit log).
  - Offer-only venues: `discount_percent` = null, `discount_note` = the offer text (plus " · <note>"), `student_offer` = the offer.
  - Errors: 400 `invalid_token` (bad format/signature/future window), 400 `token_expired` (older than the previous window), **409 `token_used`** (already redeemed), 400 `student_not_verified`. A failed scan does not consume the token.

### route (`app/routers/route.py`)
- `GET /route?from_lat&from_lng&to_lat&to_lng&mode=foot|car` → `{mode, distance_m, distance_text, duration_s, duration_text ("5 daqiqa"), geometry:[[lat,lng],...], steps:[{instruction ("Chapga buriling"), distance_m, distance_text, maneuver, modifier, street, location:[lat,lng] (maneuver point, used for in-app turn-by-turn navigation)}]}`
  - Proxies OSRM (`osrm_foot_url`/`osrm_car_url`, `/route/v1/{profile}/{lng,lat;lng,lat}?overview=full&geometries=geojson&steps=true`), translates maneuvers into uz/ru/en.
  - `GET /route/modes` → `[{mode:"foot", available:true}, {mode:"car", available:true}, {mode:"bus", available:false, label:"Tez orada"}, {mode:"taxi", available:false, label:"Tez orada"}]`.
  - OSRM down → 503 `route_unavailable`.

## Admin panel (`app/admin.py`)
SQLAdmin at `/admin`, login from `ADMIN_USERNAME/ADMIN_PASSWORD`. CRUD for every table; image upload for venue photos, show posters; student verification (approve/reject actions); business requests & enrollments & feedback status.
- **Demo flag**: Maskanlar list has a "Demo" column; actions "Haqiqiy maʼlumot (demo belgisini olib tashlash)" / "Demo deb belgilash" remove/add the hidden `demo` tag (or edit "Teglar" by hand).
- **Talaba taklifi (foizsiz)** = `Venue.student_offer` (≤ 60 chars), used when "Talaba chegirmasi %" is empty.
- **Tasdiqlangan** (`is_verified`) is an admin-only checkbox; creating a venue from a business request gives a "start" subscription but never sets it.
- **Statistika → KPI** (`/admin/kpi`): last 7 days and all time — registered users, active users (distinct signed-in users with a venue event, search, review or QR redemption; guests are not counted), searches, searches with ≥1 result, Search Success Rate %, budget searches, venue detail views, direction requests, calls, QR redemptions; snapshot: venues total/active/demo/verified, menu items, fresh-price items, Price Freshness %.
- **Statistika → Tasdiqlangan chegirmalar (QR)**: read-only `qr_redemptions` log.
- `GET /api/v1/admin/kpi` → the same numbers as JSON: `{generated_at, period_days: 7, last_7_days:{registered_users, active_users, searches, successful_searches, search_success_rate (float % | null), budget_searches, venue_views, direction_requests, calls, qr_redemptions}, all_time:{same keys}, snapshot:{venues_total, venues_active, venues_demo, venues_verified, menu_items, menu_items_fresh, price_freshness (float % | null)}}`. Auth: the admin panel session cookie (log in at `/admin` first) or a Bearer token of a user with role `admin`; otherwise 401 `auth_required` / 403 `admin_required`.

## Deployed

- Base URL: `https://4aral.uz/yonimda/api/v1` (OpenAPI: `https://4aral.uz/yonimda/openapi.json`, Swagger: `/yonimda/docs`, admin: `/yonimda/admin`).
- Server: `/opt/yonimda` on the VPS, compose project `yonimda`, api on `127.0.0.1:8110`, host nginx `location /yonimda/` in the 4aral.uz site.
- `ENV=dev` for now: `POST /auth/otp/request` returns `dev_code` (no real SMS yet). Switch to `prod` + Eskiz before public launch.
- Demo accounts (seed): admin `+998900000000`, owner of Lola kafesi `+998900000001`, verified student `+998900000002`.

## Implementation notes (differences from the sections above — the OpenAPI schema is the source of truth)

- `price_text` on menu items / sessions / courses has **no currency**; use `currency_text` ("soʻm") or `price_unit_text` ("soʻm/oy" for courses). `VenueCard.price_text` does include the unit ("~35 000 soʻm", "300 000/oy").
- `GET /search` logs to SearchLog only with `log=true` (send it when the user submits, not on each keystroke). `/search/budget` always logs; it also takes `limit/offset`.
- Errors: unknown city → 404 `city_not_found`, unknown category → 404 `category_not_found`; OTP `invalid_code`/`code_expired` → 400, `too_many_attempts`/`too_many_requests`/`daily_limit` → 429, `sms_failed` → 503, `user_blocked` → 403; QR scan errors → 400 (not 401), except `token_used` → 409; route `no_route` → 404, `route_unavailable` → 503; photo `photo_too_large`/`file_too_large` → 413, `invalid_photo`/`invalid_image`/`too_many_photos` → 422.
- OTP codes are 5 digits.
- Extra fields: menu `discounted_text`; sessions top-level `date`, `discount_percent`, per show `meta_text`, per time `hall`; courses `description`, `section_id`, `days`, `schedule_text`, `discounted_text`; reviews `my_review`; route `duration_short`, `summary_text`, step `duration_s`/`street`; stats `value_text`/`change_text`; demand `count_text`; subscription `plan_name`/`detail_text`/`is_active`.
- Review create/edit is multipart (`rating`, `text`, `photos` or `photos[]`); PUT keeps old photos unless new ones are sent or `clear_photos=true`.
- `/business/requests` takes `landmark` (stored in its own column). Admin "Maskan yaratish" action turns a request into a draft venue and makes the user an owner.
- `/student/discounts` also accepts `city`, `category`; card `extra` = discount note.
- Settings: `QR_WINDOW_SECONDS` (default **60**), `PRICE_STALE_DAYS` (default 14).
- Schema: tables come from `create_all`; columns added later are applied at startup by `app.db.SCHEMA_UPGRADES` (`ALTER TABLE ... ADD COLUMN IF NOT EXISTS`), currently `venues.student_offer`. The new `qr_redemptions` table is created by `create_all`.
