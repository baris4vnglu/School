# RentShield — Ne anlatacağım? / What will I say?

Toplam süre: **yaklaşık 3 dakika**. Sınıfa **İngilizce**, hocaya istersen **Türkçe**. İkisi de aşağıda.

---

## 🇬🇧 English (for the class)

**1. The problem (30 sec)**
> Hi everyone. Raise your hand if you or a friend almost got scammed while looking for a flat here.
> *(wait — many hands)*
> The story is always the same: "I'm abroad, I can't show you the flat, send the deposit and I'll send the keys by courier."
> Students lose hundreds of pounds, and the scammer disappears. My project, **RentShield**, stops this.

**2. Demo: checking a listing (1 min)** — *open the app, click "Suspicious example"*
> I paste a listing and click **Check**. Risk score: **100, high risk**.
> It shows **why**: the landlord is "abroad", asks for a deposit before viewing, keys by courier, money to his brother's account,
> and the rent is **46% of the area average**. All these phrases are **marked in the text**.
> Now the **normal example**: viewing by appointment, contract with the title-deed owner, receipt — **low risk**.
> And it works in **Turkish and English**. *(click EN)*

**3. Where is the AI? (30 sec)**
> Three parts. First, **pattern matching** finds known scam phrases in both languages.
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

**2. Demo**
> İlan metnini yapıştırıp **Kontrol et**'e basıyorum. Risk puanı **100, yüksek risk**. **Nedenlerini** gösteriyor:
> ev sahibi "yurt dışında", evi görmeden kapora istiyor, anahtar kargoyla, para kardeşinin hesabına ve kira
> **bölge ortalamasının %46'sı**. Bu ifadelerin hepsi **metinde işaretleniyor**.
> Normal örnek ilanda ise randevuyla gezme, tapu sahibiyle sözleşme, makbuz var; sonuç **düşük risk**.
> Türkçe ve İngilizce çalışıyor.

**3. Yapay zekâ kısmı**
> Üç parça var. Birincisi **desen tanıma**: bilinen dolandırıcılık ifadelerini iki dilde buluyor.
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
| **How big is the training data?** / Eğitim verisi ne kadar? | 24 example listings we wrote ourselves, as a prototype. A real product would learn from thousands of listings reported by users. / Prototip için yazdığımız 24 örnek ilan; gerçekte kullanıcıların bildirdiği binlerce ilanla eğitilir. |
| **Can it be wrong?** / Yanılabilir mi? | Yes — it's a first check. That's why the real protection is Safe Deposit: even if a scam passes the check, the money isn't released. / Evet, ön kontrol. Asıl koruma Güvenli Kapora: kontrolden kaçan bir dolandırıcılıkta bile para ev sahibine geçmez. |
| **Why would landlords pay?** / Ev sahipleri neden ödesin? | Honest landlords lose renters because people are afraid of scams. The badge gets them renters faster. / Dürüst ev sahipleri, insanlar korktuğu için kiracı kaybediyor; rozet onlara daha hızlı kiracı getirir. |
| **Is the payment real?** / Ödeme gerçek mi? | Test mode with the real flow. For real money we'd use a licensed payment provider such as iyzico; holding deposits (escrow) also needs a licensed partner. / Test modu. Gerçek para için iyzico gibi lisanslı bir ödeme kuruluşu, emanet (escrow) için de lisanslı bir ortak gerekir. |
| **How is it different from Sahibinden?** / Sahibinden'den farkı? | Listing sites show ads; RentShield checks any listing or WhatsApp chat from any site and secures the deposit. / İlan siteleri ilan gösterir; RentShield her siteden ilanı veya WhatsApp yazışmasını kontrol eder ve kaporayı güvenceye alır. |

## Demo ipuçları
- **IBAN'ı önceden yaz:** Fiyatlar → Güvenli Kapora → Ödemeye geç → "Havale / EFT" sekmesi → IBAN kutusuna dokun. Sadece o bilgisayarda kalır.
- **Kart:** "Test kartıyla doldur" butonu her şeyi doldurur; uydurma 16 haneli numara da geçer. 4000 0000 0000 0002 = reddedilen ödeme.
- **Ev sahibi adını** Güvenli Kapora ekranında yaz (ör. "Mehmet Yılmaz"); makbuzda ve emanet mesajında görünür.
