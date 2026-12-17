# RentShield — Ne anlatacağım? / What will I say?

Toplam süre: **yaklaşık 3 dakika**. Sınıfa **İngilizce**, hocaya istersen **Türkçe**. İkisi de aşağıda.

---

## 🇬🇧 English (for the class)

**1. The problem (30 sec)**
> Hi everyone. Raise your hand if you or a friend almost got scammed while looking for a flat here.
> *(wait — many hands)*
> The story is always the same: "I'm abroad, I can't show you the flat, send the deposit and I'll send the keys by courier."
> Students lose hundreds of pounds, and the scammer disappears. My project, **RentShield**, stops this.

**2. Demo: checking a screenshot (1 min)** — *open the app, click "Example screenshot"* (or upload a real screenshot from your phone)
> Here listings are mostly on Facebook groups and WhatsApp, so you don't copy text — you take a **screenshot**.
> I upload it. The app **reads the text in the image** on my own device, finds the city (Girne), the rooms (2+1) and the rent (£250) by itself,
> and checks it. Risk score: **100, high risk**.
> It shows **why**: the landlord is "abroad", can't show the flat, keys by courier, money to his brother's account,
> "decide today", messages only — and the rent is **far below the Girne average**. All these phrases are **marked in the text**.
> Now the **normal example**: viewing by appointment, contract with the title-deed owner, receipt — **low risk**.
> And it works in **Turkish and English**. *(click EN)*

**3. Where is the AI? (30 sec)** — *scroll down to "How does it decide?"*
> Four parts. Zero: **OCR** reads the text from the screenshot. First, **pattern matching** finds known scam phrases in both languages.
> Second, a **Naive Bayes classifier** — the same idea as an email spam filter — learned from example listings and says
> how similar this text is to scam listings. Third, a **price anomaly** check: a flat at half the normal price is a red flag.
> The final score combines all three, and every point is explained.

**4. How does it make money? (40 sec)** — *click "Safe Deposit"*
> Checking is free for everyone. The money comes from **Safe Deposit**: the scam always happens at the deposit, so
> the renter pays the deposit to RentShield, the money is **held**, and it goes to the landlord **only after the renter
> has seen the flat and got the keys**. If the flat isn't real, the money comes back. We take a **3% fee**.
> *(pay with the test card → SMS code → "Your deposit is held" → "I've seen it and got the keys")*
> Landlords and agents can also pay for a **Verified Listing** badge. *(click "Pricing")*
> And professor, there is a special **Professor Plan** — the price is one AA. *(click "Pay with a grade")*

**5. Closing (10 sec)**
> RentShield: free protection for renters, a safe deposit for a small fee, and trust for honest landlords. Thank you!

---

## 🇹🇷 Türkçe (hocaya)

**1. Problem**
> Hocam, burada ev ararken dolandırılan ya da az kalsın dolandırılan çok öğrenci var. Hikâye hep aynı:
> "Yurt dışındayım, evi gösteremiyorum, kaporayı gönder, anahtarı kargoyla yollarım." Öğrenci parasını kaybediyor,
> dolandırıcı kayboluyor. Projem **RentShield** bunu önlüyor.

**2. Demo** — *"Örnek ekran görüntüsü"ne bas (ya da telefondan gerçek bir ekran görüntüsü yükle)*
> Hocam, burada ilanlar çoğunlukla Facebook gruplarında ve WhatsApp'ta dönüyor; o yüzden metin değil **ekran görüntüsü** yüklüyoruz.
> Uygulama **resimdeki yazıyı okuyor** (OCR), şehri (Girne), oda sayısını (2+1) ve kirayı (£250) kendisi buluyor ve kontrol ediyor.
> Risk puanı **100, yüksek risk**. **Nedenlerini** gösteriyor: ev sahibi "yurt dışında", evi gösteremiyor, anahtar kargoyla,
> para kardeşinin hesabına, "bugün karar verin", sadece mesaj ve kira **Girne ortalamasının çok altında**. Bu ifadelerin hepsi **metinde işaretleniyor**.
> Normal örnek ilanda ise randevuyla gezme, tapu sahibiyle sözleşme, makbuz var; sonuç **düşük risk**.
> Türkçe ve İngilizce çalışıyor.

**3. Yapay zekâ kısmı** — *aşağıdaki "Neye göre karar veriyor?" bölümünü göster*
> Önce **OCR** resimdeki yazıyı okuyor. Sonra üç kontrol var. Birincisi **desen tanıma**: bilinen dolandırıcılık ifadelerini iki dilde buluyor.
> İkincisi **Naive Bayes sınıflandırıcı**: e-posta spam filtrelerinin kullandığı yöntem; örnek ilanlardan öğrenip bu metnin
> dolandırıcılık ilanlarına ne kadar benzediğini söylüyor. Üçüncüsü **fiyat anomalisi**: normalin yarı fiyatına bir ev şüphelidir.
> Sonuç puanı üçünü birleştiriyor ve her puanın nedeni görünüyor.

**4. Para kazanma**
> Kontrol herkese ücretsiz. Gelir **Güvenli Kapora**'dan geliyor: dolandırıcılık hep kaporada oluyor. Kiracı kaporayı
> RentShield'a ödüyor, para **emanette** bekliyor ve kiracı **evi görüp anahtarı aldıktan sonra** ev sahibine geçiyor.
> Ev yoksa para iade ediliyor. Bundan **%3 hizmet bedeli** alıyoruz. Ev sahipleri ve emlakçılar da
> **Doğrulanmış İlan** rozeti için aylık ödeme yapıyor. Hocam, size özel bir de **Hoca Paketi** var: fiyatı bir AA.

**5. Kapanış**
> Kiracıya ücretsiz koruma, küçük bir ücretle güvenli kapora ve dürüst ev sahiplerine güven. Teşekkürler.

---

## ❓ Olası sorular / Likely questions

| Soru / Question | Cevap / Answer |
|---|---|
| **Where is the AI?** / Yapay zekâ nerede? | Naive Bayes text classifier + pattern matching (NLP) + price anomaly detection. / Naive Bayes metin sınıflandırıcı, desen tanıma ve fiyat anomalisi. |
| **Neye göre dolandırıcılık diyor?** / How does it decide it's a scam? | 1) Polisin ve tüketici derneklerinin uyardığı 10 kalıp (evi görmeden kapora, yurt dışındayım, anahtar kargoyla, başkasının IBAN'ı, acele ettirme…), her biri puan ekliyor. 2) Naive Bayes modeli: metin dolandırıcılık ilanlarına yüzde kaç benziyor. 3) Fiyat bölge ortalamasının çok altında mı. Evi görmeye davet, sözleşme, tapu, makbuz gibi güven işaretleri puanı düşürüyor. / 10 warning patterns, a Naive Bayes similarity score and a price check; trust signs lower the score. |
| **Is the screenshot uploaded somewhere?** / Ekran görüntüsü bir yere gidiyor mu? | No. OCR (Tesseract) runs in the browser, on the device. / Hayır, yazı okuma tarayıcıda, cihazın kendisinde yapılıyor. |
| **Can it read links?** / Link okuyabilir mi? | Not in this prototype. Sites like sahibinden block automatic reading and Facebook needs a login, so a screenshot works everywhere. / Bu prototipte yok; sahibinden otomatik okumayı engelliyor, Facebook giriş istiyor. Ekran görüntüsü her platformda çalışıyor. |
| **Does this really happen?** / Gerçekten oluyor mu? | Yes — Turkish news reports deposit scams with fake listings every year, especially at university enrolment time, and KKTC police have caught people renting non-existent flats on Facebook. / Evet; Türkiye'de her yıl, özellikle kayıt döneminde haber oluyor, KKTC polisi de Facebook'ta olmayan daireyi kiraya veren birini yakaladı. |
| **How big is the training data?** / Eğitim verisi ne kadar? | 24 example listings we wrote ourselves, as a prototype. A real product would learn from thousands of listings reported by users. / Prototip için yazdığımız 24 örnek ilan; gerçekte kullanıcıların bildirdiği binlerce ilanla eğitilir. |
| **Can it be wrong?** / Yanılabilir mi? | Yes — it's a first check. That's why the real protection is Safe Deposit: even if a scam passes the check, the money isn't released. / Evet, ön kontrol. Asıl koruma Güvenli Kapora: kontrolden kaçan bir dolandırıcılıkta bile para ev sahibine geçmez. |
| **Why would landlords pay?** / Ev sahipleri neden ödesin? | Honest landlords lose renters because people are afraid of scams. The badge gets them renters faster. / Dürüst ev sahipleri, insanlar korktuğu için kiracı kaybediyor; rozet onlara daha hızlı kiracı getirir. |
| **Is the payment real?** / Ödeme gerçek mi? | Test mode with the real flow. For real money we'd use a licensed payment provider such as iyzico; holding deposits (escrow) also needs a licensed partner. / Test modu. Gerçek para için iyzico gibi lisanslı bir ödeme kuruluşu, emanet (escrow) için de lisanslı bir ortak gerekir. |
| **How is it different from Sahibinden?** / Sahibinden'den farkı? | Listing sites show ads; RentShield checks any listing or WhatsApp chat from any site and secures the deposit. / İlan siteleri ilan gösterir; RentShield her siteden ilanı veya WhatsApp yazışmasını kontrol eder ve kaporayı güvenceye alır. |

## Demo ipuçları
- **IBAN'ı önceden yaz:** Fiyatlar → Güvenli Kapora → Ödemeye geç → "Havale / EFT" sekmesi → IBAN kutusuna dokun. Sadece o bilgisayarda kalır.
- **Kart:** "Test kartıyla doldur" butonu her şeyi doldurur; uydurma 16 haneli numara da geçer. 4000 0000 0000 0002 = reddedilen ödeme.
- **Ev sahibi adını** Güvenli Kapora ekranında yaz (ör. "Mehmet Yılmaz"); makbuzda ve emanet mesajında görünür.
