# Barış'ın görevi: takım projesine eklenecek değişiklikler

Takım deposu: `ismailkaradayii/AI-Powered-University-Student-Assistant`
Hedef dal: `feature/baris-courses-exams`

Bu klasör, takım projesinin `main` dalının (yüklenen zip) üzerine yapılmış değişiklikleri içerir.
Altı yama var, sırayla uygulanır:

1. `0001-...patch`: filtreler, örnek veriler, testler. Yalnızca `backend/apps/courses/` ve
   `docs/API_CONTRACT.md` değişir.
2. `0002-...patch`: kampüs haritası. Backend tarafı yine `apps/courses/` içinde. Frontend'de yeni
   dosyalar (`pages/map.js`, `components/CampusMap.jsx`, `lib/campus.js`) eklenir ve Rabia ile
   Fatih'in dosyalarında küçük değişiklikler olur: `Layout.jsx` menüsüne "Campus Map" linki,
   `dashboard.js` içinde derslik adının haritaya link olması, `_app.js` içinde harita stilinin
   eklenmesi, `next.config.js` içinde `/pages/map` yolu, `package.json` içinde `leaflet`.
   **Bunu eklemeden önce Rabia ve Fatih'e haber ver.**
3. `0003-...patch`: el kitabı PDF'i ve kampüs ders programı (`timetable.xlsx`) `backend/data` altına eklenir.
4. `0004-...patch`: el kitabı chatbot'un okuyacağı biçimde, Article 101–115 olarak
   `data/regulations/software_engineering_handbook_2026_2027.txt` dosyasına yazılır. PDF
   `data/handbook/` klasörüne taşınır, çünkü `data/regulations` içindeki her PDF her soruda
   yeniden okunuyordu (TC-04 821 ms'den 18 ms'ye indi). Mustafa'nın `rag_engine.py` dosyasına
   dokunulmadı. **Mustafa'ya haber ver.**
5. `0005-...patch`: ders programından Yazılım Mühendisliği dersleri çekilir. `python manage.py
   build_timetable_csv` Excel'den `data/timetable/software_engineering_timetable.csv` üretir
   (26 ders, 48 ders saati). `seed_data` her ders için bir haftalık saati veritabanına ekler,
   haritaya EZ, VT ve INO binalarını ekler. SWE488 gibi zaten olan dersler değişmez.
6. `0006-...patch`: chatbot ücretsiz Google Gemini Flash ile cevap yazabilir. `GEMINI_API_KEY`
   ayarlanınca `rag_engine.py` bulunan maddeleri Gemini'ye verir (varsayılan model
   `gemini-3.5-flash-lite`, soru başına yaklaşık 0,5–1 saniye). Cevap sorunun dilinde ve kısa olur,
   "Article 18" kaynağını yazar. Anahtar yoksa ya da limit dolar, hata olur, 2,5 saniyede cevap
   gelmezse chatbot eskisi gibi madde metnini gösterir. Testler gerçek API'yi çağırmaz.
   **Bu Mustafa'nın dosyası, eklemeden önce ona haber ver.**

## Ne değişti?

| Dosya | Değişiklik |
|-------|-----------|
| `views.py` | Dersler: `?day=Wednesday`. Sınavlar: `?course_code=SWE488`, `?exam_type=Midterm`. Duyurular: `?important=true/false`. Eski `?code=` filtresi aynen çalışıyor. |
| `models.py` + `migrations/0002_query_indexes.py` | Sık filtrelenen alanlara veritabanı indeksi (TC-03 sorgularını hızlandırır). |
| `management/commands/seed_data.py` | Yeni dersler: SWE402, ECC201, MAT101. Bunların vize ve final tarihleri. Akademik takvim duyuruları: 21 Eylül 2026 ders başlangıcı, 7–14 Kasım vize haftası, final dönemi, 18 Aralık ders bırakma son günü. Mevcut kayıtlar ve admin düzenlemeleri tekrar çalıştırınca korunuyor. SWE488 vizesi QA betiğinin beklediği gibi `2026-11-10`. |
| `tests.py` | 17 yeni test. Filtreler, örnek veriler ve TC-05: öğrencinin `PUT /api/exams/<id>/` isteği 403 alıyor ve veritabanı değişmiyor. Yöneticinin `PUT` isteği SQLite'a hemen yazılıyor. |
| `docs/API_CONTRACT.md` | Yeni filtreler ve `/api/buildings/` dokümante edildi. |
| `Building` modeli + `migrations/0003_campus_buildings.py` | Kampüs binaları: kod (`FE`), ad, fakülte, enlem, boylam. `GET /api/buildings/` herkese açık, değiştirmek sadece admin. 11 bina örnek veriye eklendi. |
| `frontend/src/pages/map.js` | Kampüs haritası (Leaflet + OpenStreetMap). "Find my location" ile konumunu bulur, en yakın fakülteyi ve her binaya mesafeyi gösterir. Derslerin ve sınavların hangi binada olduğunu listeler, tıklayınca haritada gösterir. |

**Koordinatlar yaklaşık.** Fakültelerin gerçek konumlarını doğrulayamadım. Doğru değerleri
Google Maps'ten (noktaya sağ tık → koordinatı kopyala) alıp Django admin → Buildings ekranından
düzeltebilirsin; `seed_data` tekrar çalışsa bile düzeltmeler korunur.

Sonuç: `python manage.py test apps` ile 69 testin hepsi geçiyor (önceden 30).
`python ../tests/run_test_cases.py` ile TC-01…TC-05 de geçiyor.

## Nasıl eklenir? (Yol A: yama, önerilen)

Commit senin adınla, hazır mesajıyla gelir.

```bash
git clone https://github.com/ismailkaradayii/AI-Powered-University-Student-Assistant.git
cd AI-Powered-University-Student-Assistant
git checkout feature/baris-courses-exams
git merge origin/main            # dal eskiyse önce main'i al
git am /YAMA/YOLU/000*.patch
cd backend && python manage.py test apps   # 69 test geçmeli
pip install -r requirements.txt            # openpyxl (sadece build_timetable_csv için)
cd ../frontend && npm install               # leaflet paketi için
cd .. && git push origin feature/baris-courses-exams
```

Sonra GitHub'da `feature/baris-courses-exams` → `main` için Pull Request aç.

`git am` çakışma verirse `git am --abort` yaz ve Yol B'yi kullan.

## Nasıl eklenir? (Yol B: dosyaları kopyala)

`files/` klasöründeki dosyaları takım deposunda aynı yollara kopyala (üzerine yaz). Sonra:

```bash
git rm --cached -q backend/data/regulations/*.pdf 2>/dev/null; rm -f backend/data/regulations/*.pdf
git add backend docs/API_CONTRACT.md frontend
git commit -m "feat(courses): filters, seed data, tests and campus map"
git push origin feature/baris-courses-exams
```

## Mevcut veritabanı için

```bash
cd backend
python manage.py migrate      # yeni indeksler ve Building tablosu
python manage.py seed_data    # yeni dersler, sınavlar, duyurular ve binalar eklenir
```

## Gemini'yi açmak

1. https://aistudio.google.com adresinden ücretsiz API anahtarı al.
2. `backend/.env` dosyasına `GEMINI_API_KEY=...` yaz. Vercel'de proje ayarlarına "sensitive"
   ortam değişkeni olarak ekle. Anahtarı asla GitHub'a koyma.
3. İsteğe bağlı: `LLM_MODEL` (model), `LLM_TIMEOUT_SECONDS` (bekleme süresi).

## Yeni ders programı gelirse

`backend/data/timetable/timetable.xlsx` dosyasını yenisiyle değiştir, sonra:

```bash
python manage.py build_timetable_csv   # CSV'yi yeniden üretir
python manage.py seed_data             # yeni dersleri ekler
```

Ders adları ve kredileri `apps/courses/timetable.py` içindeki `SOFTWARE_ENGINEERING_COURSES`
listesinden gelir. Listede olmayan kodlar atlanır.
