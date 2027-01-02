package com.zerosoft.zeroradar;

import org.json.JSONException;
import org.json.JSONObject;

/** Bir yolculuk: GPS noktalarından toplanan yol, süre, sürüş verisi ve yakıt (OBD varsa ölçülen, yoksa tahmini). */
final class Trip {
    /** Bundan kısa hareketler (park yeri değiştirme, GPS oynaması) deftere yazılmaz. */
    static final double MIN_M = 300;
    private static final double MAX_ACCURACY = 60, MAX_MPS = 70, STILL_MPS = 0.8;

    long start, end, movingMs;
    double meters, maxMps;
    double[] from, to;
    /** Hız aralıkları, sert kalkış/fren, OBD verisi. */
    Surus stats = new Surus();
    private long lastAt;

    void add(double lat, double lng, double mps, double accuracy, long time) {
        if (accuracy > MAX_ACCURACY || time <= lastAt) return;
        if (from == null) {
            from = new double[] {lat, lng};
            start = time;
            stats.gps(time, mps, 0, lat, lng);
        } else {
            double d = ZiroEngine.distance(to[0], to[1], lat, lng);
            long ms = time - lastAt;
            // Dururken GPS birkaç metre oynar: araç hareket etmiyorsa eski nokta kalır, böylece yol birikmez.
            if (mps < STILL_MPS && d < 40) {
                stats.gps(time, 0, 0, to[0], to[1]);
                lastAt = end = time;
                return;
            }
            boolean real = d / (ms / 1000.0) <= MAX_MPS;
            if (real) { // sıçrama değilse; tünelde kopan yol düz çizgi olarak eklenir
                meters += d;
                if (ms < 30_000) movingMs += ms;
            }
            stats.gps(time, Math.min(mps, MAX_MPS), real ? d : 0, lat, lng);
        }
        maxMps = Math.max(maxMps, Math.min(mps, MAX_MPS));
        to = new double[] {lat, lng};
        lastAt = end = time;
    }

    boolean worthSaving() { return from != null && meters >= MIN_M; }

    static double liters(double meters, double per100) { return meters / 100_000 * per100; }

    JSONObject json() throws JSONException {
        return new JSONObject().put("start", start).put("end", end).put("moving", movingMs).put("m", Math.round(meters))
                .put("max", Math.round(maxMps * 3.6)).put("fromLat", from[0]).put("fromLng", from[1]).put("toLat", to[0]).put("toLng", to[1])
                .put("stats", stats.json(meters / 1000));
    }

    /** OBD yolculuğun çoğunda bağlıysa yakıt arabadan ölçülmüştür. */
    boolean fuelMeasured() { return stats.fuelL >= 0 && stats.obdMs >= 0.8 * Math.max(1, stats.totalMs); }

    /** Defterdeki kayıt: yakıt o günkü tüketim ve fiyatla hesaplanıp yazılır, sonradan fiyat değişince eskisi değişmez. */
    JSONObject json(double per100, double price) throws JSONException {
        boolean real = fuelMeasured();
        double l = real ? stats.fuelL : liters(meters, per100);
        JSONObject o = json().put("id", start).put("liters", Math.round(l * 100) / 100.0).put("cost", Math.round(l * price * 100) / 100.0)
                .put("fuelReal", real);
        org.json.JSONArray tips = new org.json.JSONArray();
        for (String t : Oneri.tips(stats, meters / 1000)) tips.put(t);
        o.getJSONObject("stats").put("tips", tips);
        return o;
    }

    static Trip parse(String s) {
        try {
            JSONObject o = new JSONObject(s);
            Trip t = new Trip();
            t.start = o.getLong("start");
            t.end = t.lastAt = o.getLong("end");
            t.movingMs = o.getLong("moving");
            t.meters = o.getDouble("m");
            t.maxMps = o.getDouble("max") / 3.6;
            t.from = new double[] {o.getDouble("fromLat"), o.getDouble("fromLng")};
            t.to = new double[] {o.getDouble("toLat"), o.getDouble("toLng")};
            t.stats = Surus.parse(o.optJSONObject("stats"));
            return t;
        } catch (JSONException e) {
            return null;
        }
    }
}
