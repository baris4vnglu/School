package com.zerosoft.zeroradar.car;

import com.zerosoft.zeroradar.ZiroEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Araba ekranında ne gösterileceğinin hesabı. Android'e bağımlı değildir, testlidir. */
public final class CarView {
    public static final double RANGE_M = 2000;

    public static final class Item {
        public final ZiroEngine.Point point;
        public final double distance;
        /** Gidiş yönüne göre açı: 0 = tam önümde, 90 = sağımda. */
        public final double angle;
        Item(ZiroEngine.Point p, double d, double angle) { point = p; distance = d; this.angle = angle; }
    }

    public boolean running, hasFix, over;
    public Integer speedKmh;
    public Item next;
    public final List<Item> items = new ArrayList<>();

    public static CarView of(boolean running, ZiroEngine.Fix fix, Double heading, Double speed,
                             List<ZiroEngine.Point> points, double tolerance) {
        CarView v = new CarView();
        v.running = running;
        v.hasFix = running && fix != null;
        if (!v.hasFix) return v;
        if (speed != null) v.speedKmh = (int) Math.round(speed * 3.6);
        for (ZiroEngine.Point p : points) {
            if (!ZiroEngine.alerts(p.type)) continue;
            double d = ZiroEngine.distance(fix.lat, fix.lng, p.lat, p.lng);
            if (d > RANGE_M) continue;
            double brg = ZiroEngine.bearing(fix.lat, fix.lng, p.lat, p.lng);
            Item it = new Item(p, d, heading == null ? brg : (brg - heading + 360) % 360);
            v.items.add(it);
            // Uyarı motoruyla aynı kural: önümde mi ve kamera benim yönüme mi bakıyor?
            boolean ahead = heading != null && ZiroEngine.angleDiff(heading, brg) <= (d < 150 ? 60 : 40)
                    && (p.dir == null || ZiroEngine.angleDiff(heading, p.dir) <= 60);
            if (ahead && (v.next == null || d < v.next.distance)) v.next = it;
        }
        v.items.sort((a, b) -> Double.compare(a.distance, b.distance));
        v.over = v.next != null && v.next.point.limit != null && speed != null
                && speed * 3.6 > v.next.point.limit + tolerance;
        return v;
    }

    public String title() {
        if (!running) return "Başlat'a dokun";
        if (!hasFix) return "GPS bekleniyor…";
        return next == null ? "Yol açık" : label(next.point) + " · " + distanceText(next.distance);
    }

    public String subtitle() {
        if (!running) return "Ziro Radar kapalı";
        if (speedKmh == null) return "Ziro Radar";
        return (over ? "Yavaşla! Hızın " : "Hızın ") + speedKmh + " km/sa";
    }

    public static String distanceText(double m) {
        return m >= 1000 ? String.format(new Locale("tr", "TR"), "%.1f km", m / 1000) : Math.round(m / 10) * 10 + " m";
    }

    public static String label(ZiroEngine.Point p) {
        switch (p.type) {
            case "camera": return p.limit != null ? ZiroEngine.withLik(p.limit) + " kamera" : "Hız kamerası";
            case "school": return "Okul bölgesi" + (p.limit != null ? " (" + p.limit + ")" : "");
            case "bump": return "Kasis";
            case "police": return "Çevirme noktası";
            case "danger": return p.name.isEmpty() ? "Tehlikeli yer" : p.name;
            default: return p.name.isEmpty() ? "Nokta" : p.name;
        }
    }
}
