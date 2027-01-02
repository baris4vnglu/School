package com.zerosoft.zeroradar;

import java.util.ArrayList;
import java.util.List;

/** Yolculuk verisine bakıp Toyota Yaris 1.5 hibrit için tasarruf önerileri. En önemlisi başta, en çok 4. */
final class Oneri {
    private Oneri() {}

    static List<String> tips(Surus s, double km) {
        List<String> out = new ArrayList<>();
        double per10 = 10 / Math.max(km, 2);
        long moving = Math.max(1, s.movingMs());
        double over110 = (double) s.bandMs[Surus.BANDS.length] / moving;
        double mid = (double) (s.bandMs[3] + s.bandMs[4]) / moving; // 50–90
        double accRate = s.hardAcc * per10, brakeRate = s.hardBrake * per10;

        if (accRate >= 1) {
            out.add(s.hardAcc + " sert kalkış var. Yaris hibrit hafif gazla 40–50 km/sa'e kadar elektrikle hızlanabilir; "
                    + "gaza sert basınca benzin motoru hemen devreye girer. Kalkışta gaz pedalını yavaş ve az bas.");
        }
        if (brakeRate >= 1) {
            out.add(s.hardBrake + " sert fren var. Erken ve yumuşak frenlemede frenin çoğunu elektrik motoru yapar, enerji bataryaya döner "
                    + "(hibrit göstergesinde CHARGE bölgesi). Sert frende bu enerji disklerde ısı olarak boşa gider. Önündeki ışığı erken görüp gazı bırak.");
        }
        if (over110 >= 0.1) {
            out.add("Yolun %" + Math.round(over110 * 100) + "'inde 110 km/sa üstündeydin. Hava direnci hız arttıkça çok hızlı büyür; "
                    + "hibritin avantajı yüksek hızda azalır. 90–100 km/sa'te gitmek belirgin şekilde daha az yakar.");
        }
        if (s.hasObd()) {
            double idleEng = (double) s.idleEngineMs / Math.max(1, s.obdMs);
            if (idleEng >= 0.15) {
                out.add("Dururken motorun çalıştığı süre uzun (%" + Math.round(idleEng * 100) + "). Hibrit dururken motoru kendisi kapatır; "
                        + "çalışıyorsa genelde motor soğuktur, batarya şarj oluyordur ya da klima/ısıtma (özellikle cam buğu çözme) açıktır. "
                        + "Isıtmayı Auto/ECO modunda, fanı düşükte kullanmak motoru daha az çalıştırır.");
            }
            if (s.coolantMax > -1000 && s.coolantMax < 70 && km < 8) {
                out.add("Motor hiç tam ısınmadı (en çok " + Math.round(s.coolantMax) + " °C). Soğuk motor hem daha çok yakar hem elektrikli modu engeller. "
                        + "Kısa işleri tek yolculukta birleştirmek tasarruf sağlar.");
            }
        } else if (km < 3 && km > 0.3) {
            out.add("Kısa yolculuk. Motor ısınana kadar hibrit elektrikli moda pek geçmez ve yakıt tüketimi yüksek olur; kısa işleri birleştirmeyi dene.");
        }
        if (s.stops >= 6 && s.stops * per10 >= 6) {
            out.add(s.stops + " kez durdun. Dur-kalk trafikte sabit ve yumuşak gitmek, öndeki araçla aranı açıp ışığa süzülerek yaklaşmak yakıtı düşürür. "
                    + "Ziro'nun \"ışıklardan kaçın\" rotasını da deneyebilirsin.");
        }
        double ev = s.evShare();
        if (out.isEmpty()) {
            if (mid >= 0.4) out.add("Çok iyi! Yolun çoğunu 50–90 km/sa arasında sabit gittin; bu Yaris hibrit için en verimli aralık.");
            else out.add("Güzel sürüş: sert kalkış ve fren yok. Böyle devam.");
        }
        if (out.size() < 4 && ev < 0.25 && km >= 3) {
            out.add("Elektrikli gidiş payı düşük (%" + Math.round(ev * 100) + (s.hasObd() ? "" : ", tahmini") + "). ECO modunu aç, sabit hızda gazı hafifçe "
                    + "geri alırsan (hibrit göstergesi ECO bölgesinin ortasında) motor kapanıp elektrikle süzülür.");
        }
        return out.size() > 4 ? out.subList(0, 4) : out;
    }

    /** Bildirim ve sesli özet için tek cümle. */
    static String summary(Surus s, double km, long movingMs) {
        StringBuilder b = new StringBuilder();
        b.append(String.format(java.util.Locale.forLanguageTag("tr-TR"), "%.1f km", km)).append(" · puan ").append(s.score(km));
        b.append(" · elektrik %").append(Math.round(s.evShare() * 100));
        if (s.fuelL >= 0 && km > 1) b.append(String.format(java.util.Locale.forLanguageTag("tr-TR"), " · %.1f L/100 km", s.fuelL / km * 100));
        return b.toString();
    }
}
