# Yonimda backend — serverga oʻrnatish

Server: Debian, Docker + compose bor, 80/443 ni host nginx (4aral.uz) ushlab turadi.
Manzil: `https://4aral.uz/yonimda/` (API: `/yonimda/api/v1/...`, admin: `/yonimda/admin`).
Papka: `/opt/yonimda` (shu `backend/` papkasining nusxasi). Compose loyiha nomi: `yonimda`.

## 1. Kodni koʻchirish

```bash
rsync -av --exclude .env --exclude osrm-data --exclude __pycache__ backend/ root@SERVER:/opt/yonimda/
```

## 2. `.env`

```bash
cd /opt/yonimda
cp .env.example .env
# POSTGRES_PASSWORD, JWT_SECRET, SESSION_SECRET, ADMIN_PASSWORD ni toʻldiring:
openssl rand -hex 32
chmod 600 .env
```

`ENV=dev` — SMS test rejimi (kod API javobida `dev_code` boʻlib qaytadi). Haqiqiy SMS
ulanganda: `ENV=prod`, `SMS_PROVIDER=eskiz`, `ESKIZ_EMAIL/ESKIZ_PASSWORD`.

## 3. Xarita yoʻnalishlari (OSRM) — bir marta

```bash
deploy/osrm-prepare.sh          # Oʻzbekiston xaritasi: yuklab olish + foot/car tayyorlash
# keyinroq xaritani yangilash:
FORCE=1 deploy/osrm-prepare.sh && docker compose restart osrm-foot osrm-car
```

## 4. Ishga tushirish

```bash
docker compose up -d --build
docker compose ps
curl -s http://127.0.0.1:8110/api/v1/health      # {"status":"ok"}
```

Jadvallar API konteyneri ishga tushganda avtomatik yaratiladi (`python -m app.seed --schema-only`).

## 5. Demo maʼlumotlar (Urganch, dizayndagi maskanlar)

```bash
docker compose exec api python -m app.seed            # bir marta qoʻshadi (bor boʻlsa hech narsa qilmaydi)
docker compose exec api python -m app.seed --reset    # DIQQAT: hamma jadvallarni oʻchirib qaytadan yaratadi
```

Demo foydalanuvchilar: `+998900000000` (admin), `+998900000001` (Lola kafesi egasi),
`+998900000002` (tasdiqlangan talaba). Kirish — SMS kod (test rejimida `dev_code`).

## 6. nginx

`deploy/nginx-yonimda.conf` dagi `location` bloklarini 4aral.uz ning `server { listen 443 ssl; ... }`
bloki ichiga qoʻying, soʻng:

```bash
nginx -t && systemctl reload nginx
curl -s https://4aral.uz/yonimda/api/v1/health
```

## 7. Admin

`https://4aral.uz/yonimda/admin` — login/parol `.env` dagi `ADMIN_USERNAME` / `ADMIN_PASSWORD`
(parol boʻsh yoki `change-me` boʻlsa kirish oʻchiq). Parolni almashtirish: `.env` ni tahrirlab
`docker compose up -d api`.

Ilovadagi foydalanuvchini admin/biznes egasi qilish: admin → Foydalanuvchilar → rol
(`admin` / `owner`); maskanga egasini biriktirish: Maskanlar → tahrirlash → «Egasi (user id)».

## 8. Testlar (serverda, alohida vaqtinchalik baza bilan)

```bash
docker compose -f docker-compose.test.yml run --rm --build tests
docker compose -f docker-compose.test.yml down -v
```

## Foydali buyruqlar

```bash
docker compose logs -f api
docker compose exec db pg_dump -U yonimda yonimda | gzip > /root/yonimda-$(date +%F).sql.gz   # zaxira
docker compose pull && docker compose up -d --build                                           # yangilash
```
