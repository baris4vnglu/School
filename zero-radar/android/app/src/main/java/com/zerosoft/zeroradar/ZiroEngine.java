package com.zerosoft.zeroradar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Uyarı motoru: src/alerts.js ve src/speech-text.js'in Java karşılığı.
 * Arka plan servisi (uygulama kapalıyken bile) bunu kullanır. İkisi aynı kurallarla çalışmalı;
 * değişiklik yaparken iki tarafı ve testlerini birlikte güncelle.
 */
public class ZiroEngine {

    // ---------- Veri tipleri ----------
    public static class Point {
        public String id, type, name;
        public double lat, lng;
        public Integer limit; // null = yok
        public Double dir; // null = her yön
        public Point(String id, String type, double lat, double lng, Integer limit, Double dir, String name) {
            this.id = id; this.type = type; this.lat = lat; this.lng = lng; this.limit = limit; this.dir = dir;
            this.name = name == null ? "" : name;
        }
    }

    public static class Fix {
        public double lat, lng;
        public Double speed, heading; // m/s, derece; null olabilir
        public long time;
        public Fix(double lat, double lng, Double speed, Double heading, long time) {
            this.lat = lat; this.lng = lng; this.speed = speed; this.heading = heading; this.time = time;
        }
    }

    public static class Alert {
        public final Point point; public final String kind, text; public final double distance;
        Alert(Point p, String kind, String text, double d) { point = p; this.kind = kind; this.text = text; distance = d; }
    }

    public static class Settings {
        public double warnDistance = 500, leadSeconds = 15, maxWarnDistance = 900, tolerance = 3;
        public double beepDistance = 300, speedOffset = 6; // speedOffset: GPS hızına eklenen km/sa
        public boolean quietWhenUnder = false, overspeedRepeat = true, beep = true;
    }

    // ---------- Geo ----------
    static final double R = 6371000;

    public static double distance(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1), dLng = Math.toRadians(lng2 - lng1);
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLng / 2), 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    public static double bearing(double lat1, double lng1, double lat2, double lng2) {
        double y = Math.sin(Math.toRadians(lng2 - lng1)) * Math.cos(Math.toRadians(lat2));
        double x = Math.cos(Math.toRadians(lat1)) * Math.sin(Math.toRadians(lat2))
                - Math.sin(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.cos(Math.toRadians(lng2 - lng1));
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    public static double angleDiff(double a, double b) {
        double d = Math.abs((((a - b) % 360) + 360) % 360);
        return d > 180 ? 360 - d : d;
    }

    /** Testler için: bir noktadan belirli yön ve mesafede yeni nokta. [lat, lng] */
    public static double[] offset(double lat, double lng, double brg, double meters) {
        double d = meters / R, t = Math.toRadians(brg), lat1 = Math.toRadians(lat), lng1 = Math.toRadians(lng);
        double lat2 = Math.asin(Math.sin(lat1) * Math.cos(d) + Math.cos(lat1) * Math.sin(d) * Math.cos(t));
        double lng2 = lng1 + Math.atan2(Math.sin(t) * Math.sin(d) * Math.cos(lat1), Math.cos(d) - Math.sin(lat1) * Math.sin(lat2));
        return new double[] { Math.toDegrees(lat2), Math.toDegrees(lng2) };
    }

    // ---------- Türkçe metin ----------
    private static final String[] UNIT_SUF = { "", "lik", "lik", "lük", "lük", "lik", "lık", "lik", "lik", "luk" };
    private static final String[] TENS_SUF = { "", "luk", "lik", "luk", "lık", "lik", "lık", "lik", "lik", "lık" };

    public static String withLik(int n) {
        int units = n % 10, tens = (n / 10) % 10;
        String suf;
        if (units != 0) suf = UNIT_SUF[units];
        else if (tens != 0) suf = TENS_SUF[tens];
        else if (n % 1000 == 0 && n > 0) suf = "lik";
        else suf = "lük";
        return n + "'" + suf;
    }

    static String prefix(double m) {
        if (m < 100) return "Hemen ileride";
        return (Math.round(m / 50) * 50) + " metre ileride";
    }

    public static boolean alerts(String type) {
        return "camera".equals(type) || "school".equals(type) || "bump".equals(type)
                || "danger".equals(type) || "police".equals(type);
    }

    public static String approachText(Point p, double meters, Double speedKmh, boolean over) {
        String pre = prefix(meters);
        String main;
        switch (p.type) {
            case "camera":
                main = p.limit != null ? pre + " " + withLik(p.limit) + " kamera var." : pre + " hız kamerası var.";
                break;
            case "school":
                main = pre + " okul bölgesi" + (p.limit != null ? ", limit " + p.limit : "") + ". Dikkatli olun.";
                break;
            case "bump": main = pre + " kasis var."; break;
            case "police": main = pre + " çevirme noktası olabilir."; break;
            case "danger": main = pre + " " + (p.name.isEmpty() ? "tehlikeli bir yer" : p.name) + " var. Dikkat."; break;
            default: main = pre + " " + (p.name.isEmpty() ? "işaretli bir yer" : p.name) + " var.";
        }
        if (over && speedKmh != null) main += " Hızınız " + Math.round(speedKmh) + ", lütfen yavaşlayın.";
        return main;
    }

    public static String overspeedText(Point p, double speedKmh) {
        return "Yavaşlayın! Hızınız " + Math.round(speedKmh) + ", limit " + p.limit + ".";
    }

    // ---------- Motor ----------
    static final double SCAN_RADIUS = 2000, MIN_MOVING_SPEED = 2;
    static final long COOLDOWN_MS = 90_000;

    static boolean beeps(String type) {
        return "camera".equals(type) || "school".equals(type) || "police".equals(type);
    }

    private static class State { int stage; long lastAt; }

    public Settings settings = new Settings();
    private final Map<String, State> state = new HashMap<>();
    private Fix prev;
    public Double heading, speed;

    public void reset() { state.clear(); prev = null; heading = null; speed = null; }

    private void motion(Fix fix) {
        Double sp = (fix.speed != null && !fix.speed.isNaN() && fix.speed >= 0) ? fix.speed : null;
        Double hd = (fix.heading != null && !fix.heading.isNaN()) ? fix.heading : null;
        if (prev != null) {
            double d = distance(prev.lat, prev.lng, fix.lat, fix.lng);
            double dt = (fix.time - prev.time) / 1000.0;
            if (sp == null && dt > 0 && dt < 30) sp = d / dt;
            if (hd == null && d >= 8) hd = bearing(prev.lat, prev.lng, fix.lat, fix.lng);
        }
        if (hd != null && (sp == null || sp >= MIN_MOVING_SPEED)) heading = hd;
        if (sp != null && sp < MIN_MOVING_SPEED && hd == null) heading = null;
        if (prev == null || distance(prev.lat, prev.lng, fix.lat, fix.lng) >= 8 || fix.time - prev.time > 10_000) prev = fix;
        // Hız düzeltmesi: hareket halindeyken GPS hızına sabit km/sa ekle
        speed = (sp != null && sp > 1.4 && settings.speedOffset != 0) ? sp + settings.speedOffset / 3.6 : sp;
    }

    public double warnDistanceFor(Double sp) {
        double bySpeed = (sp == null ? 0 : sp) * settings.leadSeconds;
        return Math.min(settings.maxWarnDistance, Math.max(settings.warnDistance, bySpeed));
    }

    public List<Alert> update(Fix fix, List<Point> points) {
        motion(fix);
        long now = fix.time;
        Double speedKmh = speed != null ? speed * 3.6 : null;
        double warnDist = warnDistanceFor(speed);
        List<Alert> out = new ArrayList<>();
        for (Point p : points) {
            if (!alerts(p.type)) continue;
            double d = distance(fix.lat, fix.lng, p.lat, p.lng);
            if (d > SCAN_RADIUS) { state.remove(p.id); continue; }
            State st = state.get(p.id);
            if (st == null) { st = new State(); state.put(p.id, st); }
            if (st.stage > 0 && d > warnDist + 300 && now - st.lastAt > 20_000) st.stage = 0;
            if (heading == null) continue;
            double toPoint = bearing(fix.lat, fix.lng, p.lat, p.lng);
            double cone = d < 150 ? 60 : 40;
            boolean approaching = angleDiff(heading, toPoint) <= cone;
            if (approaching && p.dir != null && angleDiff(heading, p.dir) > 60) approaching = false;
            if (!approaching) continue;
            boolean over = p.limit != null && speedKmh != null && speedKmh > p.limit + settings.tolerance;
            if (st.stage == 0 && d <= warnDist && now - st.lastAt > COOLDOWN_MS) {
                st.stage = 1;
                st.lastAt = now;
                boolean quiet = settings.quietWhenUnder && p.limit != null && !over;
                out.add(new Alert(p, quiet ? "chime" : "approach", approachText(p, d, speedKmh, over), d));
            } else if (st.stage == 1 && settings.beep && beeps(p.type) && d <= settings.beepDistance && now - st.lastAt > 3000) {
                // 300 m: dıt dıt dıt (+ hızlıysan hızını söyle)
                st.stage = 2;
                st.lastAt = now;
                out.add(new Alert(p, "beep", over ? overspeedText(p, speedKmh) : "", d));
            } else if (st.stage >= 1 && st.stage < 3 && settings.overspeedRepeat && over && d <= 130 && now - st.lastAt > 4000) {
                st.stage = 3;
                st.lastAt = now;
                out.add(new Alert(p, "overspeed", overspeedText(p, speedKmh), d));
            }
        }
        return out;
    }
}
