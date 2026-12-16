# Barış'ın görevi: takım projesine eklenecek değişiklikler

Takım deposu: `ismailkaradayii/AI-Powered-University-Student-Assistant`
Hedef dal: `feature/baris-courses-exams`

Bu klasör, takım projesinin `main` dalının (yüklenen zip) üzerine yapılmış değişiklikleri içerir.
Yalnızca `backend/apps/courses/` ve `docs/API_CONTRACT.md` dosyalarına dokunuldu, başka kimsenin
dosyası değişmedi.

## Ne değişti?

| Dosya | Değişiklik |
|-------|-----------|
| `views.py` | Dersler: `?day=Wednesday`. Sınavlar: `?course_code=SWE488`, `?exam_type=Midterm`. Duyurular: `?important=true/false`. Eski `?code=` filtresi aynen çalışıyor. |
| `models.py` + `migrations/0002_query_indexes.py` | Sık filtrelenen alanlara veritabanı indeksi (TC-03 sorgularını hızlandırır). |
| `management/commands/seed_data.py` | Yeni dersler: SWE402, ECC201, MAT101. Bunların vize ve final tarihleri. Akademik takvim duyuruları: 21 Eylül 2026 ders başlangıcı, 7–14 Kasım vize haftası, final dönemi, 18 Aralık ders bırakma son günü. Mevcut kayıtlar ve admin düzenlemeleri tekrar çalıştırınca korunuyor. SWE488 vizesi QA betiğinin beklediği gibi `2026-11-10`. |
| `tests.py` | 17 yeni test. Filtreler, örnek veriler ve TC-05: öğrencinin `PUT /api/exams/<id>/` isteği 403 alıyor ve veritabanı değişmiyor. Yöneticinin `PUT` isteği SQLite'a hemen yazılıyor. |
| `docs/API_CONTRACT.md` | Yeni filtreler dokümante edildi. |

Sonuç: `python manage.py test apps` ile 47 testin hepsi geçiyor (önceden 30).
`python ../tests/run_test_cases.py` ile TC-01…TC-05 de geçiyor.

## Nasıl eklenir? (Yol A: yama, önerilen)

Commit senin adınla, hazır mesajıyla gelir.

```bash
git clone https://github.com/ismailkaradayii/AI-Powered-University-Student-Assistant.git
cd AI-Powered-University-Student-Assistant
git checkout feature/baris-courses-exams
git merge origin/main            # dal eskiyse önce main'i al
git am /YAMA/YOLU/0001-feat-courses-add-day-exam-type-and-importance-filter.patch
cd backend && python manage.py test apps   # 47 test geçmeli
cd .. && git push origin feature/baris-courses-exams
```

Sonra GitHub'da `feature/baris-courses-exams` → `main` için Pull Request aç.

`git am` çakışma verirse `git am --abort` yaz ve Yol B'yi kullan.

## Nasıl eklenir? (Yol B: dosyaları kopyala)

`files/` klasöründeki dosyaları takım deposunda aynı yollara kopyala (üzerine yaz). Sonra:

```bash
git add backend/apps/courses docs/API_CONTRACT.md
git commit -m "feat(courses): add day, exam type and importance filters, richer seed data and TC-05 PUT tests"
git push origin feature/baris-courses-exams
```

## Mevcut veritabanı için

```bash
cd backend
python manage.py migrate      # yeni indeksler
python manage.py seed_data    # yeni dersler, sınavlar ve duyurular eklenir
```
