package com.zerosoft.zeroradar.car;

import com.zerosoft.zeroradar.ZiroEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Araba ekranında izlenen rota. Rotayı ve trafiği telefon ekranı (src/main.js) hesaplayıp gönderir;
 * burada yalnızca "rotanın neresindeyim, sırada ne var, ne kadar kaldı" bulunur. Kurallar src/guide.js ile aynıdır.
 */
public final class RouteTrack {
    private static final double OFF_ROUTE_M = 45;

    public static final class Step {
        public final int type, begin;
        public final String text, street;
        Step(int type, int begin, String text, String street) { this.type = type; this.begin = begin;
            this.text = text.isEmpty() ? text : text.substring(0, 1).toUpperCase(new Locale("tr", "TR")) + text.substring(1);
            this.street = street; }
    }

    /** Trafiğin yavaşladığı parça; level: 1 hafif, 2 orta, 3 ağır. */
    public static final class Jam {
        public final double from, to; // rota başından metre
        public final int level;
        Jam(double from, double to, int level) { this.from = from; this.to = to; this.level = level; }
    }

    public final double[] lat, lng, cum;
    public final List<Step> steps = new ArrayList<>();
    public final List<Jam> jams = new ArrayList<>();
    public final String name;
    /** Canlı trafik biliniyor mu; bilinmiyorsa süre trafiksizdir. */
    public final boolean traffic;
    public final double total;
    private final double secPerM;
    private final double delay;

    private int seg = 1;
    private double along;
    private boolean onRoute, placed;

    public RouteTrack(JSONObject o) throws JSONException {
        JSONArray line = o.getJSONArray("line");
        int n = line.length() / 2;
        if (n < 2) throw new JSONException("Rota boş");
        lat = new double[n];
        lng = new double[n];
        cum = new double[n];
        for (int i = 0; i < n; i++) {
            lat[i] = line.getDouble(i * 2);
            lng[i] = line.getDouble(i * 2 + 1);
            if (i > 0) cum[i] = cum[i - 1] + ZiroEngine.distance(lat[i - 1], lng[i - 1], lat[i], lng[i]);
        }
        total = cum[n - 1];
        name = o.optString("name", "");
        traffic = o.optBoolean("traffic", false);
        secPerM = o.getDouble("secPerM");
        delay = o.optDouble("delay", 0);
        JSONArray ms = o.getJSONArray("steps");
        for (int i = 0; i < ms.length(); i++) {
            JSONObject m = ms.getJSONObject(i);
            int begin = Math.max(0, Math.min(n - 1, m.getInt("begin")));
            steps.add(new Step(m.optInt("type"), begin, m.optString("text"), m.optString("street")));
        }
        JSONArray js = o.optJSONArray("jams");
        for (int i = 0; js != null && i < js.length(); i++) {
            JSONObject j = js.getJSONObject(i);
            jams.add(new Jam(j.getDouble("from"), j.getDouble("to"), j.getInt("level")));
        }
    }

    /** Yeni GPS konumu. */
    public synchronized void update(double la, double ln) {
        double best = Double.MAX_VALUE, bestT = 0;
        int bi = seg;
        double kx = 111320 * Math.cos(Math.toRadians(la)), ky = 110540;
        // İlk konumda bütün rotaya bakılır: trafik yenilenince rota yol ortasında baştan gelir.
        int from = placed ? Math.max(1, seg - 3) : 1, to = placed ? Math.min(lat.length - 1, seg + 80) : lat.length - 1;
        for (int i = from; i <= to; i++) {
            double ax = (lng[i - 1] - ln) * kx, ay = (lat[i - 1] - la) * ky;
            double dx = (lng[i] - lng[i - 1]) * kx, dy = (lat[i] - lat[i - 1]) * ky, len2 = dx * dx + dy * dy;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
            double d = Math.hypot(ax + t * dx, ay + t * dy);
            if (d < best) { best = d; bi = i; bestT = t; }
        }
        onRoute = best <= OFF_ROUTE_M;
        if (!onRoute) return;
        placed = true;
        seg = bi;
        along = cum[bi - 1] + bestT * (cum[bi] - cum[bi - 1]);
    }

    public synchronized boolean onRoute() { return onRoute; }

    /** Son konumdan bu yana gidilen yol eklenmiş rota mesafesi. */
    public synchronized double along(double extra) { return Math.min(total, along + Math.max(0, extra)); }

    /** Rotanın bu mesafesindeki parça: [index-1, index]. */
    public int segment(double m) {
        int lo = 1, hi = cum.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (cum[mid] < m) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** [lat, lng] */
    public double[] point(double m) {
        int i = segment(m);
        double len = cum[i] - cum[i - 1], t = len == 0 ? 0 : Math.max(0, Math.min(1, (m - cum[i - 1]) / len));
        return new double[] { lat[i - 1] + (lat[i] - lat[i - 1]) * t, lng[i - 1] + (lng[i] - lng[i - 1]) * t };
    }

    /** Gidiş yönü: birkaç metre öndeki noktaya bakar ki kısa parçalarda titremesin. */
    public double heading(double m) {
        double[] a = point(Math.max(0, Math.min(m, total - 12) - 4)), b = point(Math.min(total, m + 12));
        return ZiroEngine.bearing(a[0], a[1], b[0], b[1]);
    }

    /** Sıradaki dönüş; varışta null. */
    public Step next(double m) {
        for (int i = 1; i < steps.size(); i++) if (cum[steps.get(i).begin] > m + 5) return steps.get(i);
        return null;
    }

    public double secondsLeft(double m) { return (total - m) * secPerM; }

    /** Yolun geneline göre trafik: 0 açık, 1 biraz yoğun, 2 yoğun. */
    public int load() { return !traffic || delay < 120 ? 0 : delay < 600 ? 1 : 2; }
}
