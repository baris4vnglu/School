package com.zerosoft.zeroradar;

/** Bir şehrin bugünkü havası ve bunun Türkçesi. */
final class Hava {
    /** Ad, "-de" hali, enlem, boylam */
    static final String[][] CITIES = {
        {"Girne", "Girne'de", "35.34", "33.32"},
        {"Lefkoşa", "Lefkoşa'da", "35.19", "33.36"},
        {"Gazimağusa", "Gazimağusa'da", "35.12", "33.94"},
        {"Güzelyurt", "Güzelyurt'ta", "35.20", "32.99"},
        {"İskele", "İskele'de", "35.29", "33.88"},
        {"Lefke", "Lefke'de", "35.11", "32.85"},
    };

    final int city, now, max, min, rain, wind, code;

    Hava(int city, double now, double max, double min, int rain, double wind, int code) {
        this.city = city;
        this.now = (int) Math.round(now);
        this.max = (int) Math.round(max);
        this.min = (int) Math.round(min);
        this.rain = rain;
        this.wind = (int) Math.round(wind);
        this.code = code;
    }

    String title() { return CITIES[city][0] + " " + now + "°, " + sky(); }

    String detail() { return "En yüksek " + max + "°, en düşük " + min + "°, yağmur %" + rain; }

    String say() {
        String s = CITIES[city][1] + " hava " + degrees(now) + ", " + sky() + ". Bugün en yüksek " + degrees(max) + ", en düşük " + degrees(min) + ".";
        if (rain >= 50) s += " Yağmur ihtimali yüzde " + rain + ", şemsiyeni al.";
        else if (rain >= 25) s += " Yağmur ihtimali yüzde " + rain + ".";
        if (wind >= 40) s += " Rüzgar sert, dikkatli sür.";
        return s;
    }

    private static String degrees(int d) { return (d < 0 ? "eksi " + -d : "" + d) + " derece"; }

    /** WMO hava kodları */
    String sky() {
        if (code == 0) return "açık";
        if (code <= 2) return "az bulutlu";
        if (code == 3) return "bulutlu";
        if (code <= 48) return "sisli";
        if (code <= 57) return "çiseliyor";
        if (code <= 67) return "yağmurlu";
        if (code <= 77) return "karlı";
        if (code <= 82) return "sağanak yağışlı";
        if (code <= 86) return "kar sağanaklı";
        return "fırtınalı";
    }
}
