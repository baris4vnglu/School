package com.zerosoft.zeroradar;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** ELM327 (Bluetooth OBD adaptörü) yanıtlarını çözer. Android'e bağlı değil, testli. */
final class ObdCodec {
    /** Bir anlık okuma; adaptörün desteklemediği değer null. */
    static final class Sample {
        final long time;
        Double kmh, rpm, maf, fuelLph, coolant, volt, soc;

        Sample(long time) { this.time = time; }
    }

    static final String[] INIT = {"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0"};

    private ObdCodec() {}

    /** Boşluk, '>', SEARCHING... gibi artıkları atar; veri yoksa null. */
    static String clean(String raw) {
        if (raw == null) return null;
        String s = raw.toUpperCase(Locale.ROOT).replace("SEARCHING...", "").replace(">", "");
        if (s.contains("NO DATA") || s.contains("ERROR") || s.contains("UNABLE") || s.contains("STOPPED") || s.contains("?")) return null;
        StringBuilder b = new StringBuilder();
        for (String line : s.split("[\\r\\n]+")) {
            String l = line.trim().replaceAll("^[0-9A-F]:", "").replaceAll("\\s", ""); // çok parçalı CAN yanıtında "0:" "1:"
            if (l.matches("[0-9A-F]+")) b.append(l).append('\n');
        }
        String out = b.toString().trim();
        return out.isEmpty() ? null : out;
    }

    /** "01 0D" isteğinin yanıtından veri baytları (41 0D'den sonrası). */
    static int[] bytes(String raw, String pid) {
        String c = clean(raw);
        if (c == null) return null;
        String key = "41" + pid.toUpperCase(Locale.ROOT);
        for (String line : c.split("\n")) {
            int i = line.indexOf(key);
            if (i < 0) continue;
            String hex = line.substring(i + key.length());
            int[] out = new int[hex.length() / 2];
            for (int k = 0; k < out.length; k++) out[k] = Integer.parseInt(hex.substring(k * 2, k * 2 + 2), 16);
            return out;
        }
        return null;
    }

    static Double value(String pid, int[] b) {
        if (b == null || b.length == 0) return null;
        int a = b[0], c = b.length > 1 ? b[1] : -1;
        switch (pid) {
            case "0D": return (double) a;
            case "0C": return c < 0 ? null : (256 * a + c) / 4.0;
            case "05": return a - 40.0;
            case "10": return c < 0 ? null : (256 * a + c) / 100.0;
            case "5E": return c < 0 ? null : (256 * a + c) / 20.0;
            case "5B": return a * 100 / 255.0;
            case "42": return c < 0 ? null : (256 * a + c) / 1000.0;
            default: return null;
        }
    }

    /** "ATRV" yanıtı: "12.6V" */
    static Double volts(String raw) {
        if (raw == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}[.,]\\d)\\s*V").matcher(raw.toUpperCase(Locale.ROOT));
        return m.find() ? Double.parseDouble(m.group(1).replace(',', '.')) : null;
    }

    /** 0100 / 0120 / 0140 yanıtındaki bit haritası: desteklenen PID'ler ("0D" gibi). */
    static Set<String> supported(String raw, int base) {
        Set<String> out = new HashSet<>();
        int[] b = bytes(raw, String.format(Locale.ROOT, "%02X", base));
        if (b == null || b.length < 4) return out;
        for (int i = 0; i < 32; i++) {
            if ((b[i / 8] >> (7 - i % 8) & 1) == 1) out.add(String.format(Locale.ROOT, "%02X", base + i + 1));
        }
        return out;
    }

    /** 0101: arıza lambası yanıyor mu ve kaç kod var. {mil 0/1, adet} */
    static int[] status(String raw) {
        int[] b = bytes(raw, "01");
        if (b == null) return null;
        return new int[] {b[0] >> 7 & 1, b[0] & 0x7F};
    }

    /** 03 (kayıtlı) ya da 07 (bekleyen) arıza kodları: P0420 gibi. */
    static List<String> codes(String raw, String mode) {
        List<String> out = new ArrayList<>();
        String c = clean(raw);
        if (c == null) return out;
        String head = mode.equals("07") ? "47" : "43";
        String all = c.replace("\n", "");
        int i = all.indexOf(head);
        if (i < 0) return out;
        String hex = all.substring(i + 2);
        // CAN'de ilk bayt kod sayısıdır: kalan bayt sayısı tekse ya da sayı tutuyorsa atla
        if (hex.length() >= 2 && (hex.length() / 2) % 2 == 1) hex = hex.substring(2);
        for (int k = 0; k + 4 <= hex.length(); k += 4) {
            int v = Integer.parseInt(hex.substring(k, k + 4), 16);
            if (v == 0) continue;
            String code = "PCBU".charAt(v >> 14) + String.format(Locale.ROOT, "%d%03X", v >> 12 & 3, v & 0xFFF);
            if (!out.contains(code)) out.add(code);
        }
        return out;
    }
}
