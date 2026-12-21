# Yonimda — kengayish rejasi (pilotdan keyin)

## Asosiy qoida: avval pilot
Yangi funksiyalarni faqat pilot natija bergandan keyin boshlaymiz. Shartlar:
- **1000 ta faol foydalanuvchi** bo‘lishi kerak. Yuklab olishlar soni hisobga olinmaydi.
- **20%+** foydalanuvchi 7 kun ichida ilovaga qaytgan bo‘lishi kerak.
- **30+** ta QR chegirma ishlatilgan bo‘lishi kerak.
- Kamida **3 ta** biznes pullik tarifga tayyor bo‘lishi kerak.

Bunga yetmasak, avval asosiy mahsulotni tuzatamiz. Yangi funksiya bu muammoni yechmaydi.

Keyingi ikki bosqichning maqsadi bitta: Yonimda **«talabalar ilovasi»**dan **«shaharga yangi kelgan har bir odamning yordamchisi»**ga aylanadi. Talaba esa birinchi va eng kuchli auditoriya bo‘lib qoladi.

## Ma’lumot bormi? OpenStreetMap tekshiruvi (2026-12-20)

### Urganch

| Nima | Soni | Ish vaqti yozilgani |
|---|---|---|
| Yoqilg‘i shoxobchasi | 56 | 8 |
| Dorixona | 77 | 9 |
| Bank | 38 | 19 |
| Bankomat | 21 | 17 |
| Mehmonxona | 34 | 3 |
| Hostel / mehmon uyi | 5 / 4 | 1 / 0 |
| Valyuta ayirboshlash | 1 | 0 |
| Shifoxona / klinika | 40 / 43 | 9 / 8 |
| Aeroport | Bor | — |

### Xiva

| Nima | Soni | Ish vaqti yozilgani |
|---|---|---|
| Mehmonxona | 63 | 10 |
| Mehmon uyi | 30 | 1 |
| Diqqatga sazovor joy | 45 | 0 |
| Muzey | 17 | 0 |
| Tarixiy obida | 60+ | 0 |
| Bankomat | 22 | 6 |
| Valyuta ayirboshlash | 5 | 3 |

### Xulosa
- **Joylashuvlar bor.** OSM’dan bir kunda import qilsa bo‘ladi, chunki xuddi shunday import seed_itpark’da allaqachon qilingan.
- **Joylarning faqat ~15 foizida ish vaqti yozilgan.** «Qachongacha ochiq?» savoliga javob berish uchun ish vaqtini o‘zimiz tekshirishimiz kerak: jamoa, biznes egalari va foydalanuvchilar orqali.
- **Metan.** Urganchda nomida «Metan» so‘zi bor ~20 ta shoxobcha bor. Lekin ulardan faqat 8 tasida `fuel:cng` belgisi qo‘yilgan. Hozir metan bor-yo‘qligi haqida esa OSM’da umuman ma’lumot yo‘q. Bu bo‘shliqni aynan biz to‘ldiramiz.
- **Turistlar uchun Xiva’da ma’lumot ancha boy.** Ichan qal’a Urganchdan ~30 km uzoqlikda, Urganch aeroporti esa Xiva’ga kirish darvozasi.

## 2-bosqich: «Shahar yordamchisi» (1000 foydalanuvchidan keyin)
Bu bosqich boshqa shahardan kelgan talaba, haydovchi va mehmon uchun. Talabaga ham foydali.

### 1. Yoqilg‘i: metan, propan, benzin
- Xaritada yoqilg‘i turi bo‘yicha filtr: metan, propan, AI-80/91/95, dizel, elektr zaryad.
- Har shoxobchada ish vaqti, «24/7» belgisi va yo‘l ko‘rsatish bo‘ladi.
- **Asosiy funksiya — jonli holat.** Haydovchi bir tugma bilan xabar beradi: «Metan bor / yo‘q» va «Navbat: kam / o‘rta / ko‘p».
  - Xabar 2–3 soatdan keyin eskiradi.
  - Ilovada «20 daqiqa oldin, 3 kishi tasdiqladi» ko‘rinishida chiqadi.
  - Qishda metan topish qiyinlashsa, bu ilovani har kuni ochishga sabab bo‘ladi.
- Shoxobcha egasi holatni o‘zi tasdiqlashi mumkin. Bu — pullik tarif uchun yangi mijoz.

### 2. Pul: bankomat, bank, ayirboshlash
- Bankomat qaysi bankniki ekani va qaysi kartalarni qabul qilishi ko‘rsatiladi: Uzcard, Humo, Visa, Mastercard.
- Shuningdek: 24/7 ishlashi, «Hozir ochiq» belgisi va valyuta ayirboshlash joylari.
- Jonli holat: «Ishlamayapti» yoki «Pul yo‘q». Bu ham eskiradigan xabar.

### 3. «Hozir ochiq» va zarur joylar
- Barcha toifalar uchun bitta «Hozir ochiq» filtri bo‘ladi.
- Navbatchi (24/7) dorixona, shifoxona, politsiya va avtovokzal qo‘shiladi.
- Ish vaqtini foydalanuvchi tasdiqlaydi: «Ish vaqti to‘g‘rimi?» degan savolga «Ha» yoki «Yo‘q» deb javob beradi.

### Texnik jihatdan
Hozirgi arxitekturaga yaxshi tushadi:
1. Yangi toifalar va OSM import.
2. Jonli holat uchun alohida jadval: `status_reports` (joy, tur, qiymat, vaqt, muddat), ishonch reytingi va spamga qarshi limit bilan.

Taxminan **2–3 hafta** ish.

### KPI
- Haftalik jonli holat xabarlari soni.
- «Metan» qidiruvlari soni.
- Haydovchilar orasidagi qaytish ulushi.

## 3-bosqich: Turist rejimi
### Qanday ishlaydi
1. Ilova birinchi ochilganda so‘raydi: **«Kimsiz? Talaba / Shu shaharda yashayman / Mehmonman (turist)»**.
2. «Mehmonman» tanlansa, ilova moslashadi:
   - **Bosh sahifa** ko‘rsatadi: diqqatga sazovor joylar, mehmonxona, hostel va mehmon uylari, bankomat (Visa/Mastercard), valyuta ayirboshlash, SIM-karta, halol ovqat.
   - **Til:** ingliz va rus tillari bor. Keyin talabga qarab nemis, fransuz, xitoy, yapon va koreys tillari qo‘shiladi.
   - **Narx** so‘mda va USD/EUR’da ko‘rinadi, kurs kunlik yangilanadi.
   - **Qidiruv** «hostel 15$», «plov near me», «Ichan qal’a ticket» kabi so‘rovlarni tushunadi.
3. **Xiva yo‘riqnomasi:**
   - Ichan qal’a obidalari: ish vaqti, chipta narxi va qisqa tarixi bilan.
   - Bir kunlik piyoda marshrut.
   - Urganch–Xiva yo‘li: transport turlari va adolatli taksi narxi.
4. **Oflayn xarita.** Turistda roaming qimmat bo‘ladi. MapLibre bilan shahar xaritasini oldindan yuklab qo‘yish mumkin.
5. **«Adolatli narx» belgisi.** Turist uchun narx mahalliy narx bilan bir xil bo‘lgan joylar belgilanadi. Bu ishonchni oshiradi va bizni Booking yoki Google Maps’dan ajratib turadi.

### Turistni jalb qilish
- **Urganch aeroporti:** kelish zalida QR-kodli banner. QR bosilganda ilova to‘g‘ridan-to‘g‘ri turist rejimida va telefon tilida ochiladi.
- **Mehmonxona va hostel qabulxonasi:** stiker yoki stol kartochkasi. Hamkor mehmonxona buning evaziga ilovada ko‘rinadi.
- **Gidlar va turoperatorlar** bilan hamkorlik.
- Aeroport reklamasiga pul faqat turist rejimi tayyor bo‘lib, Xiva kontenti to‘ldirilgandan keyin sarflanadi. Bo‘sh ilovaga reklama — pulni yo‘qotish.

### Daromad
- **Mehmonxona va hostellar:** bron yoki ariza uchun komissiya (lead).
- **Ekskursiya va gidlar:** komissiya.
- **Hamkor taksi:** aeroportdan shaharga qat’iy narx.
- **Suvenir do‘konlari va restoranlar:** turistlar uchun maxsus takliflar. Bu hozirgi B2B tariflarimizning o‘zi.

### Xavflar
- **Raqobat.** Turistlar Google Maps, Booking va 2GIS’ni allaqachon biladi. Farqimiz:
  - mahalliy, tasdiqlangan narxlar;
  - adolatli narx belgisi;
  - Urganch–Xiva bo‘yicha bitta joyda to‘liq yo‘riqnoma.
- **Mavsumiylik.** Turistlar asosan bahor va kuzda keladi, shuning uchun talaba va mahalliy auditoriya asos bo‘lib qoladi.
- **Kontent sifati.** Obida, chipta va ish vaqti ma’lumotlarini har mavsumda tekshirish kerak.
- **Aeroport bilan shartnoma.** Narxi va ruxsatini oldindan aniqlash kerak.

### KPI
- Aeroport QR’i orqali o‘rnatishlar soni.
- Turist rejimidagi faol foydalanuvchilar.
- Mehmonxonalarga yuborilgan arizalar.
- Turistning o‘rtacha nechta joyni ochgani.

## Umumiy ketma-ketlik
| Bosqich | Nima | Boshlash sharti |
|---|---|---|
| 1. Pilot | Talabalar: arzon ovqat, chegirma, yo‘l | Hozir |
| 2. Shahar yordamchisi | Metan va yoqilg‘i, bankomat, «Hozir ochiq», navbatchi dorixona | 1000 faol foydalanuvchi va pilot KPI’lari bajarilgan |
| 3. Turist rejimi | Xiva yo‘riqnomasi, mehmonxona va hostellar, oflayn xarita, ko‘p til | 2-bosqichda jonli holat ishlayapti va Xiva kontenti tayyor |
| 4. Aeroport reklamasi | QR banner, mehmonxona stikerlari | Turist rejimi sinovdan o‘tgan |
| 5. Yangi shaharlar | Nukus, keyin boshqa shaharlar | Urganchda qayta foydalanish va to‘lovchi bizneslar bor |
