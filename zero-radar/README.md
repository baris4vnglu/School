# Ziro Radar · Zerosoft

Kendi işaretlediğin hız kameralarına, kasislere, okul bölgelerine ve tehlikeli yerlere yaklaşınca **sesli uyarı** veren uygulama.
Web: https://ziro-radar.vercel.app

Hem **web sitesi** hem **Android uygulaması** olarak çalışır; ikisi de aynı koddan üretilir. Üyelik yok, veriler sadece cihazda durur.

## Özellikler (v0.1)

- **Google Maps gibi kullanım:** haritada bir yere dokun → işaretçi düşer, altta kart açılır: "Yol tarifi", "Başlat", "Nokta ekle". İşaretçiyi sürükleyerek yerini düzeltebilirsin. Üstteki arama çubuğundan adres ya da kayıtlı yerlerini (ev, iş…) arayabilirsin. ＋ düğmesi bulunduğun yere nokta ekler.
- Türler: hız kamerası (limitli), okul bölgesi, kasis, tehlikeli yer, çevirme noktası, 🚦 trafik lambası, ev, iş, arkadaş, diğer.
- **Akıllı uyarı:**
  - Sadece noktaya doğru giderken uyarır; yanından geçerken ya da uzaklaşırken susar.
  - Kameranın yönü kaydedildiyse sadece o yönde gidenleri uyarır.
  - Hıza göre erken uyarır (en az 500 m, hızlıysa ~15 saniye kala, en fazla 900 m).
  - Kameraya 300 m kala "dıt dıt dıt" sinyali verir; limiti aşıyorsan hızını da söyler.
  - Hız düzeltmesi: GPS hızına +6 km/sa ekler (araç göstergesiyle uyuşsun diye; Ayarlar'dan değiştirilebilir).
  - Limiti aşıyorsan "Hızınız 82, lütfen yavaşlayın" der; kameraya 130 m kala hâlâ hızlıysan tekrar uyarır.
- **Ziro sesli komut** (Ziro butonuna bas): "yetmiş beşlik kamera", "kasis", "ışık", "okul bölgesi otuz", "tehlike", "geri al", "hızım kaç", "sıradaki ne".
- **Arabaya binince kendiliğinden başlar** (uygulama): Menü → Ayarlar → "Arabamı seç". Telefon o Bluetooth cihazına bağlanınca sürüş başlar, kopunca bir dakika bekleyip biter (yolda anlık kopma yolculuğu bölmez).
- **"Kamera hâlâ orada mı?"**: kameranın yanından geçince sorar, "evet" ya da "hayır" dersin. İki kez "hayır" denen kamera kalkar (Ziro ekranı açıkken).
- **Ses** (uygulama): konuşurken müziği durdurur, bitince devam ettirir; ses yüksekliği Menü → Ayarlar → "Ziro'nun sesi"nden seçilir.
- **Sabah özeti ve haberler** (Menü → Bugün, uygulama): günün ilk araba bağlantısında (05.00'ten sonra) hava durumu, bugünün ve yarının işleri, haber başlıkları okunur. Sonraki her binişte, saat kaç olursa olsun, yalnızca o zamandan beri çıkan ve henüz dinlenmemiş haberler okunur (15 dakikadan kısa molalarda tekrar okunmaz). Haberler konu sırasıyla gelir: Kıbrıs, gündem, dünya, teknoloji ve yapay zekâ. Direksiyondaki ileri/geri tuşları haber atlar; kamera uyarısı araya girer, özet kaldığı yerden sürer.
- **Yolculuk defteri** (Menü → Defter, uygulama): her yolculuğun kilometresi, süresi ve tahmini yakıt tutarı (100 km tüketimi × litre fiyatı) aylık toplanır.
- **Araba nerede** (uygulama): Bluetooth koptuğu andaki konum kaydedilir, bildirim ve haritada araba işareti çıkar; yol tarifi açılır ya da WhatsApp'tan paylaşılır.
- **Sürüş verisi ve tasarruf önerileri** (Menü → Defter, uygulama): her yolculukta hangi hızda kaç dakika/km gidildiği, sert kalkış ve fren, bekleme, elektrikli gidiş payı ve 0–100 sürüş puanı. Yolculuğa dokununca ayrıntı ve Toyota Yaris 1.5 hibrite göre öneriler; "Hızları haritada göster" yolu hıza göre renkli çizer (son 60 yolculuk). Aynı yol daha önce gidildiyse süre ve tüketim karşılaştırılır, günün hangi bölümünde daha hızlı olduğu söylenir. Yolculuk bitince bildirimde kısa özet.
- **Yakıt aldım** (Defter): iki tam depo arasından gerçek tüketim; tutar girilirse litre fiyatı güncellenir.
- **OBD adaptörü** (Ayarlar, uygulama): Bluetooth ELM327 adaptörüyle gerçek yakıt, benzin motorunun kapalı olduğu süre (gerçek elektrikli gidiş), motor suyu, 12 V akü, hibrit batarya yüzdesi (araç destekliyorsa) ve arıza kodlarının Türkçe açıklaması. Arıza lambası, yüksek motor sıcaklığı ve düşük akü sesli söylenir. Hız OBD'den gelir (tünelde de doğru), +6 km/sa düzeltmesi yine eklenir.
- **İpuçları** (Menü → İpuçları): haberlerde adı geçen kamera yerleri, kaynak ve tarihleriyle. Koordinat olmadığı için yaklaşık bölgedir, uyarı vermez.
- **KKTC paketi** (Menü → Yedek): kullanıcıların işaretlediği kameralar herkesin haritasına kendiliğinden gelir.
- **Rota** (kartta "Yol tarifi"): bulunduğun yerden işaretlediğin yere en hızlı yol; alternatifler süre ve ışık sayısıyla listelenir, haritada gri yola dokunarak da seçebilirsin. "Trafik ışıklarından kaçın" açıksa ışıksız (ya da en az ışıklı) en hızlı yolu bulur ve ikisini süre ve ışık sayısıyla yan yana gösterir.
  - Işıklar: senin eklediğin 🚦 noktalar + OpenStreetMap'teki trafik lambaları (7 gün saklanır).
  - "Ziro ile git": Türkçe sesli yol tarifi, rotadan çıkınca yeniden hesaplar. Kamera uyarıları da devam eder.
  - "Google Maps'te aç": seçilen rotayı ara duraklarla Google Maps'e (ve Android Auto'ya) aktarır.
  - Sesle: "Ziro eve git", "Ziro işe ışıksız git", "Ziro rotayı bitir".
  - Yol tarifi Valhalla (FOSSGIS, OpenStreetMap), adres arama Nominatim ile yapılır; ikisi de ücretsiz ve hesapsızdır.
- Deneme sürüşü (Menü → Ayarlar): evden uyarıları test etmek için sanal sürüş.
- Yedek al / yükle (JSON), arkadaşınla nokta paylaşmak için de kullanılabilir.

## Web ile uygulama arasındaki fark

| | Web | Android uygulaması |
|---|---|---|
| Kurulum | Yok, link yeterli | APK indirilir |
| Google Maps açıkken / ekran kapalıyken uyarı | ❌ Sayfa açık kalmalı | ✅ Arka planda çalışır |
| Ziro sesli komut | Chrome'da ✅ | ✅ |

## Android Auto

Asıl uygulama (`sade`, ziro-radar.apk) araba ekranında görünmez: telefonda arka planda çalışır, sesi arabadan gelir.

`nav` sürümü (ziro-radar-nav.apk) ayrıca tam ekran navigasyon haritası çizer (`car/MapPainter`), ama arabada görünmesi için
Play Console dahili testinden kurulması gerekir. Aynı anda yalnızca biri kurulu olabilir. Hedef telefonda seçilir ("Başla"),
araba ekranı aynı rotayı izler. Harita karoları OpenFreeMap'ten (OpenStreetMap verisi) gelir, telefonda saklanır.

**Canlı trafik** isteğe bağlıdır: Menü → Ayarlar → "Canlı trafik" bölümüne ücretsiz bir TomTom API anahtarı yapıştırılır
(my.tomtom.com). Anahtar koda ya da depoya yazılmaz, yalnızca telefonda durur. Anahtar yoksa süreler trafiksizdir.

Play paketi: CI `ziro-radar-play-imzasiz.aab` üretir; depo dışında duran gizli yükleme anahtarıyla `jarsigner` ile imzalanıp
Play Console → Dahili test'e yüklenir. Play'den gelen uygulamanın imzası farklıdır: önce APK sürümü kaldırılmalı (yedek al).

## APK'yı indirme ve kurma

1. Telefondan şu bağlantıyı aç: https://github.com/baris4vnglu/School/releases/download/ziro-radar-latest/ziro-radar.apk
2. İndirilen dosyaya dokun. "Bilinmeyen kaynaklardan yükleme" uyarısı gelirse Chrome'a (ya da dosya yöneticisine) izin ver.
3. Uygulamayı aç, **Sürüşü başlat**'a bas ve izinleri ver:
   - Konum → **"Uygulamayı kullanırken"** (bildirim çubuğundaki "Ziro Radar çalışıyor" bildirimi sayesinde arka planda devam eder)
   - Bildirimler → İzin ver
   - Mikrofon (Ziro için) → İzin ver
4. Bazı telefonlarda (Xiaomi, Huawei, Oppo, Samsung) pil tasarrufu uygulamayı kapatabilir:
   Ayarlar → Uygulamalar → Ziro Radar → Pil → **Kısıtlama yok**.

## KKTC paketine kamera ekleme

1. Kullanıcı uygulamada Menü → Yedek → **"Kameralarımı pakete gönder"** der ve gelen metni (WhatsApp vb.) gönderir.
   Bu metinde sadece kamera/okul/kasis/tehlike/çevirme noktaları vardır; isimler ve ev/iş yerleri yoktur.
2. Metni bir dosyaya kaydet (ör. `katki.json`) ve çalıştır:
   ```bash
   node scripts/add-to-pack.mjs katki.json
   ```
3. `public/packs/kktc.json` güncellenir (sürüm numarası artar). Commit + push sonrası site yeniden yayınlanınca
   uygulamalar yeni kameraları kendiliğinden alır. Bir kamerayı paketten silmek için o kaydı dosyadan sil ve `version`'ı bir artır.

İpuçları listesi `src/hints.js` içinde; yeni bir haber çıkınca kaynak linkiyle buraya eklenir.

## Geliştirme

```bash
npm install
npm run dev      # web sürümü: http://localhost:5173
npm test         # uyarı motoru ve Ziro komut testleri
npm run build    # dist/ (web sitesi)
npx cap sync android   # web'i Android projesine kopyalar
```

APK, `zero-radar/` altında bir değişiklik push edildiğinde GitHub Actions tarafından derlenir
(`.github/workflows/zero-radar.yml`). İndirme bağlantısı yalnızca yayın dalından güncellenir; diğer dalların APK'sı
Actions sayfasındaki `ziro-radar-apk` dosyasındadır.

### Klasörler

- `src/alerts.js` uyarı motoru (saf mantık, testli)
- `src/zero.js` Ziro sesli komut çözümleyici (Türkçe sayılar dahil)
- `src/speech-text.js` Türkçe uyarı cümleleri ("65'lik", "40'lık" ekleri)
- `src/platform.js` web / Android farkları (konum, konuşma, dinleme, ekranı açık tutma)
- `android/app/src/main/java/com/zerosoft/zeroradar/` yerel kısım: `DriveService` (arka plan GPS + konuşma),
  `Voice` (tek ses sırası), `Reader`/`Ozet`/`Kaynak` (sabah özeti), `Trip`/`Garage` (yolculuk ve park),
  `ZiroEngine` (alerts.js'in Java karşılığı, testli), `CarBluetoothReceiver` (araba bağlanınca başlat), `ZiroPlugin` (JS köprüsü)
- `src/main.js` arayüz; `src/daily.js` ve `src/daily-ui.js` Bugün ve Defter sekmeleri
- `android/app/src/main/java/.../car/` araba ekranının ortak kısmı; `src/nav` Android Auto navigasyon sürümü
- `android/` Capacitor Android projesi

### Not

`android/app/zero-debug.keystore` herkese açık bir test anahtarıdır, sadece kişisel kurulum içindir.
Google Play'e çıkarken yeni ve gizli bir yayın anahtarı oluşturulmalıdır.

Uyarılar yardımcıdır; her zaman trafik işaretlerine ve hız limitlerine uyun.
