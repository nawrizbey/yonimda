# Xarita tayllari — o‘z serverimizda

Ilova xaritani `https://4aral.uz/yonimda/tiles/style.json` dan oladi. Hech qanday tashqi tayl xizmatiga bog‘liq emas.

## Tarkibi (`/opt/yonimda/tiles/` VPS'da)
| Fayl | Nima | Hajmi |
|---|---|---|
| `uzbekistan-uz.pmtiles` | Butun O‘zbekiston vektor tayllari (OpenMapTiles sxemasi, z0–14), har bir nomda `name:uz` | ~174 MB |
| `uzbekistan.pmtiles` | Eski versiya (o‘zbekcha nomsiz), eski keshlar uchun qoldirilgan | ~170 MB |
| `style.json` | OpenFreeMap «Liberty» uslubi: manbalar bizning serverda, Natural Earth olib tashlangan, yozuvlar `coalesce(name:uz, name:latin, name)` (nusxasi: `backend/deploy/tiles/style.json`) | 43 KB |
| `sprites/ofm*.{json,png}` | Belgilar (ikonkalar) | 232 KB |
| `fonts/Noto Sans {Regular,Bold,Italic}/*.pbf` | Shrift gliflari (openmaptiles/fonts v2.0) | 102 MB |

nginx: `/etc/nginx/sites-available/4aral.uz` ichida `location /yonimda/tiles/ { alias /opt/yonimda/tiles/; ... }`. Range so‘rovlari ishlaydi (PMTiles uchun kerak). Kesh: 1 kun.

MapLibre Android `pmtiles://https://...` manbasini o‘zi o‘qiydi (11.8+), alohida tayl server kerak emas.

## O‘zbekcha nomlar
`backend/deploy/tiles/uzname.py` (pyosmium) har bir nomli obyektga `name:uz` qo‘shadi:
- mavjud `name:uz` saqlanadi;
- lotincha nom o‘zi olinadi, `o'`/`g'` → `oʻ`/`gʻ`;
- kirillcha (o‘zbek, rus, qoraqalpoq) nom o‘zbek lotiniga o‘giriladi; «улица X» → «X koʻchasi», «проспект» → «shoh koʻchasi», «район» → «tumani» va h.k.

Ilovadagi manzil `style.json?v=2`: uslub keskin o‘zgarsa, `v` raqamini oshiring, shunda telefonlardagi kesh chetlab o‘tiladi. Serverda `style.json` 5 daqiqa keshlanadi.

## Yangilash (OSM ma’lumotlari yangilanganda, masalan oyiga bir marta)
```bash
cd /opt/yonimda/tiles-build
curl -L -o uz.osm.pbf https://download.geofabrik.de/asia/uzbekistan-latest.osm.pbf
# yonimda-osmium image: python:3.12-slim + libexpat1 + pip osmium (py/Dockerfile)
docker run --rm -v /opt/yonimda/tiles-build:/data yonimda-osmium python /data/py/uzname.py /data/uz.osm.pbf /data/uz-named.osm.pbf
nice -n 15 docker run --rm --name yonimda-planetiler --cpus=4 --memory=5g \
  -e JAVA_TOOL_OPTIONS="-Xmx3g" -v /opt/yonimda/tiles-build:/data \
  ghcr.io/onthegomap/planetiler:latest --osm-path=/data/uz-named.osm.pbf --download \
  --download-dir=/data/sources --output=/data/uzbekistan-uz.pmtiles --languages=uz,ru,en --threads=4 --force
# yangi fayl nomi bilan qo‘ying (masalan uzbekistan-uz-2.pmtiles) va style.json’dagi url’ni almashtiring —
# bir xil nom ostida faylni almashtirish telefonlardagi keshni buzadi.
```
Build ~1–2 daqiqa davom etadi. Boshqa loyihalarga xalaqit bermasligi uchun resurs cheklangan.

## Litsenziyalar
- Xarita ma’lumoti: © OpenStreetMap hissa qo‘shuvchilari (ODbL). Ilovada atribusiya ko‘rsatilishi shart.
- OpenMapTiles sxemasi (BSD/CC-BY), Liberty uslubi va sprite’lar (OpenFreeMap, BSD/CC), Noto Sans (OFL).
