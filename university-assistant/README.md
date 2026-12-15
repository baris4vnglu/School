# Öğrenci Asistanı (University Student Assistant)

Ders programı, sınav takvimi ve duyuruları gösteren bir Django + REST API uygulaması.
Kural tabanlı basit bir sohbet asistanı da içeriyor. Arayüz lacivert ve altın sarısı
renklerle, UZEBİM öğrenci portalı tarzında hazırlandı.

Bu klasör, takım projesindeki (`AI-Powered-University-Student-Assistant`) Barış Avanoğlu'nun
görevlerini içeriyor: WBS 2.1 ve 2.3, TC-03 (veritabanı sorguları) ve TC-05 (admin güncelleme).
Klasör yapısı takım projesiyle aynı. Dosyalar `backend/apps/courses/` altına doğrudan kopyalanabilir.

## Hızlı başlangıç

- **Windows:** `baslat.bat` dosyasına çift tıkla.
- **Mac/Linux:** `./baslat.sh` çalıştır.

Ardından http://127.0.0.1:8000 adresini aç. Betikler sanal ortamı kurar, veritabanını oluşturur,
örnek verileri yükler ve sunucuyu başlatır.

Demo hesaplar (yalnızca yerel geliştirme için):

| Kullanıcı | Şifre | Yetki |
|-----------|-------|-------|
| `admin` | `admin12345` | Yönetici (`is_staff=True`), `/admin/` paneline girer, veri değiştirebilir |
| `ogrenci` | `ogrenci12345` | Öğrenci, sadece okuyabilir |

## Vercel'de yayınlama

Proje Vercel'e hazır: `api/index.py` Django uygulamasını sunucusuz fonksiyon olarak açıyor,
`vercel.json` bütün istekleri oraya yönlendiriyor. Vercel projesinde **Root Directory**
`university-assistant` olmalı ve `DJANGO_SECRET_KEY` ortam değişkeni tanımlanmalı.

Vercel'de kalıcı disk yok. SQLite veritabanı her soğuk başlangıçta `/tmp` içinde
örnek verilerle yeniden kuruluyor, yani yönetim panelinden yapılan değişiklikler
bir süre sonra kayboluyor. Gösterim için yeterli. Kalıcı veri için PostgreSQL gibi
bir veritabanı bağlanmalı.

## Elle kurulum

```bash
python -m venv .venv
source .venv/bin/activate          # Windows: .venv\Scripts\activate
pip install -r requirements.txt
cd backend
python manage.py migrate
python manage.py seed_data         # --demo-users ile demo hesapları da oluşturur
python manage.py runserver
```

## API

Herkes okuyabilir. Ekleme, güncelleme ve silme işlemlerini sadece yöneticiler (`is_staff=True`) yapabilir.
Öğrenci bu işlemleri denerse **403 Forbidden** alır.

| Uç nokta | Filtreler |
|----------|-----------|
| `GET /api/courses/` | `?day=Wednesday`, `?code=SWE488` |
| `GET /api/exams/` | `?course_code=SWE488`, `?exam_type=Midterm` (Midterm, Final, Quiz, Makeup) |
| `GET /api/announcements/` | `?important=true` / `?important=false` |
| `PUT/PATCH/DELETE /api/<kaynak>/<id>/` | sadece yönetici |
| `POST /api/assistant/ask/` | gövde: `{"question": "SWE488 vizesi ne zaman?"}` |

Filtreler büyük/küçük harfe duyarsız ve birlikte kullanılabilir:
`/api/exams/?course_code=swe488&exam_type=midterm`

Sınavlarda ders, id ile değil ders koduyla yazılır:

```json
PUT /api/exams/1/
{"course": "SWE488", "exam_type": "Midterm", "date": "2026-11-13",
 "start_time": "10:00", "duration_minutes": 90, "classroom": "C-201"}
```

## Örnek veriler (`seed_data.py`)

- **Dersler:** SWE488, SWE402, ECC201, MAT101, SWE314, ENG102 (gün, saat, derslik, öğretim elemanı).
- **Sınavlar:** her dersin vizesi (7–14 Kasım 2026) ve finali (4–8 Ocak 2027).
- **Duyurular:** 21 Eylül 2026 ders başlangıcı, 7–14 Kasım vize haftası, 18 Aralık ders bırakma son günü, final dönemi ve iki genel duyuru.

Komut tekrar çalıştırılabilir. Kayıtlar güncellenir, kopya oluşmaz.

## Testler

```bash
cd backend
python manage.py test
```

Toplam 27 test var:
- **Filtreleme (TC-03):** gün, kod, ders kodu, sınav türü ve önemli duyuru filtreleri. Sınav listesinin tek sorguyla geldiği de kontrol ediliyor.
- **Örnek veriler:** gerekli derslerin, sınavların ve takvim tarihlerinin yüklendiği ve komut tekrar çalışınca kopya oluşmadığı.
- **TC-05:** Öğrencinin `PUT`, `PATCH` ve `DELETE` denemeleri 403 alıyor ve veritabanı değişmiyor. Yöneticinin `PUT /api/exams/<id>/` isteği SQLite'a hemen yazılıyor (`refresh_from_db` ile kontrol ediliyor).
- **Asistan:** Türkçe ve İngilizce örnek sorular.

## Klasör yapısı

```
backend/
  config/                 Django ayarları ve URL'ler
  apps/courses/           Ders, sınav, duyuru: models, views (filtreler), serializers,
                          permissions, seed_data.py, tests.py
  apps/assistant/         Kural tabanlı soru-cevap (engine.py), /api/assistant/ask/
  templates/index.html    Öğrenci paneli
  static/css/style.css    Renkler en üstteki :root değişkenlerinde
  static/js/app.js        Sayfalar ve API çağrıları
```

## Renkleri değiştirmek

Tüm renkler `backend/static/css/style.css` dosyasının başındaki `:root` bloğunda.
`--navy` (yan menü), `--primary` (butonlar) ve `--gold` (vurgular) değerlerini değiştirmek yeterli.

## Asistan hakkında

`apps/assistant/engine.py` yapay zekâ modeli değil, anahtar kelimeye dayalı basit bir kural motoru.
Sorudaki ders kodunu, günü ve "vize", "final", "duyuru" gibi kelimeleri yakalayıp veritabanından cevap veriyor.
Takımın yapay zekâ modeli hazır olduğunda aynı `/api/assistant/ask/` uç noktasının arkasına konabilir.
