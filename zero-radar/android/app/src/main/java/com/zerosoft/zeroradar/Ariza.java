package com.zerosoft.zeroradar;

import java.util.HashMap;
import java.util.Map;

/** OBD arıza kodlarının Türkçe açıklaması. Bilinmeyen kod için konusu söylenir. */
final class Ariza {
    private static final Map<String, String> KNOWN = new HashMap<>();

    static {
        String[][] a = {
            {"P0010", "Eksantrik (VVT) ayar devresi arızası"},
            {"P0011", "Eksantrik zamanlaması fazla ileri"},
            {"P0012", "Eksantrik zamanlaması fazla geri"},
            {"P0100", "Hava akış (MAF) sensörü devresi arızası"},
            {"P0101", "Hava akış (MAF) sensörü ölçümü hatalı"},
            {"P0102", "Hava akış (MAF) sensörü sinyali düşük"},
            {"P0110", "Emme havası sıcaklık sensörü arızası"},
            {"P0115", "Motor suyu sıcaklık sensörü arızası"},
            {"P0116", "Motor suyu sıcaklık sensörü ölçümü hatalı"},
            {"P0120", "Gaz kelebeği/pedal konum sensörü arızası"},
            {"P0128", "Termostat: motor yeterince ısınmıyor"},
            {"P0130", "Oksijen sensörü (1. sensör) devresi arızası"},
            {"P0133", "Oksijen sensörü (1. sensör) yavaş tepki veriyor"},
            {"P0136", "Oksijen sensörü (2. sensör) devresi arızası"},
            {"P0171", "Karışım fazla fakir (hava kaçağı ya da yakıt azlığı olabilir)"},
            {"P0172", "Karışım fazla zengin"},
            {"P0300", "Birden fazla silindirde tekleme"},
            {"P0301", "1. silindirde tekleme"},
            {"P0302", "2. silindirde tekleme"},
            {"P0303", "3. silindirde tekleme"},
            {"P0325", "Vuruntu sensörü devresi arızası"},
            {"P0335", "Krank mili konum sensörü arızası"},
            {"P0340", "Eksantrik mili konum sensörü arızası"},
            {"P0401", "EGR akışı yetersiz"},
            {"P0420", "Katalizör verimi düşük"},
            {"P0440", "Yakıt buharı (EVAP) sistemi arızası"},
            {"P0441", "Yakıt buharı (EVAP) temizleme akışı hatalı"},
            {"P0442", "Yakıt buharı sisteminde küçük kaçak (depo kapağını kontrol et)"},
            {"P0455", "Yakıt buharı sisteminde büyük kaçak (depo kapağı gevşek olabilir)"},
            {"P0456", "Yakıt buharı sisteminde çok küçük kaçak (depo kapağını kontrol et)"},
            {"P0500", "Araç hız sensörü arızası"},
            {"P0505", "Rölanti kontrol sistemi arızası"},
            {"P0560", "Sistem (12 V) voltajı hatalı"},
            {"P0562", "Sistem (12 V) voltajı düşük: 12 voltluk akü zayıf olabilir"},
            {"P0563", "Sistem (12 V) voltajı yüksek"},
            {"P0606", "Motor beyni (ECU) iç arızası"},
            {"P0A08", "Hibrit DC/DC dönüştürücü (12 V şarj) arızası"},
            {"P0A0F", "Motor çalıştırılamadı (hibrit sistem)"},
            {"P0A1A", "Hibrit güç kontrol ünitesi arızası"},
            {"P0A7F", "Hibrit bataryada yıpranma"},
            {"P0A80", "Hibrit bataryanın değişmesi gerekiyor"},
            {"P0A93", "İnverter soğutma sistemi arızası (inverter suyu/pompası)"},
            {"P0AA6", "Hibrit yüksek voltaj yalıtım arızası"},
            {"P3000", "Hibrit batarya kontrol sistemi arızası"},
            {"P3190", "Motor gücü düşük (yakıt azlığı ya da hava filtresi olabilir)"},
            {"P3191", "Motor çalışmadı ya da hemen durdu (yakıt bitmiş olabilir)"},
            {"C1201", "Motor kontrol sistemi arızası (fren/denge sistemi bildiriyor)"},
            {"U0100", "Motor beyniyle iletişim kesildi"},
        };
        for (String[] p : a) KNOWN.put(p[0], p[1]);
    }

    private Ariza() {}

    static String explain(String code) {
        String k = KNOWN.get(code);
        return k != null ? k : topic(code);
    }

    static String topic(String code) {
        if (code == null || code.length() != 5) return "Bilinmeyen arıza kodu";
        char s = code.charAt(0);
        if (s == 'C') return "Şasi sistemi (fren, ABS, direksiyon) arızası";
        if (s == 'B') return "Gövde sistemi (hava yastığı, klima, elektrik) arızası";
        if (s == 'U') return "Araç içi iletişim (beyinler arası bağlantı) arızası";
        if (code.startsWith("P0A") || code.startsWith("P3")) return "Hibrit sistemi arızası";
        switch (code.charAt(2)) {
            case '1': case '2': return "Yakıt ve hava ölçüm sistemi arızası";
            case '3': return "Ateşleme sistemi ya da tekleme";
            case '4': return "Egzoz emisyon kontrol sistemi arızası";
            case '5': return "Hız, rölanti ya da yardımcı sistem arızası";
            case '6': return "Motor beyni ya da çıkış devresi arızası";
            case '7': case '8': case '9': return "Şanzıman (hibrit aktarma) arızası";
            default: return "Motor sistemi arızası";
        }
    }
}
