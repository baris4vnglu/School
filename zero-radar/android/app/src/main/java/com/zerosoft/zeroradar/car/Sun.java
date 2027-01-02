package com.zerosoft.zeroradar.car;

/** Güneş battı mı? Araba ekranı gece koyu renge geçsin diye; birkaç dakikalık hata önemsizdir. */
final class Sun {
    private Sun() {}

    static boolean down(double lat, double lng, long millis) {
        double days = millis / 86_400_000.0 - 10957.5; // 1 Ocak 2000 12:00 UTC'den beri
        double g = Math.toRadians(357.529 + 0.98560028 * days);
        double l = Math.toRadians(280.459 + 0.98564736 * days + 1.915 * Math.sin(g) + 0.02 * Math.sin(2 * g));
        double e = Math.toRadians(23.439), dec = Math.asin(Math.sin(e) * Math.sin(l));
        double ra = Math.toDegrees(Math.atan2(Math.cos(e) * Math.sin(l), Math.cos(l)));
        double hour = Math.toRadians(280.46061837 + 360.98564736629 * days + lng - ra);
        double la = Math.toRadians(lat);
        return Math.sin(la) * Math.sin(dec) + Math.cos(la) * Math.cos(dec) * Math.cos(hour) < Math.sin(Math.toRadians(-3));
    }
}
