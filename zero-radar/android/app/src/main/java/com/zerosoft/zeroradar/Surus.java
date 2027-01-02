package com.zerosoft.zeroradar;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Bir yolculuğun sürüş verisi: hangi hızda ne kadar gidildi, sert kalkış/fren, bekleme,
 * elektrikli gidiş ve (OBD varsa) gerçek yakıt, motor sıcaklığı, akü. Her saniye beslenir.
 */
final class Surus {
    /** Hız aralıklarının üst sınırı (km/sa); son aralık 110 üstü. 0. aralık: duruş. */
    static final int[] BANDS = {2, 30, 50, 70, 90, 110};
    static final String[] BAND_NAMES = {"Duruş", "2–30", "30–50", "50–70", "70–90", "90–110", "110+"};
    /** m/s²: yaklaşık saniyede 10 km/sa hızlanma ya da 12,5 km/sa yavaşlama. */
    static final double HARD_ACC = 2.8, HARD_BRAKE = -3.5;
    /** Yaris hibrit hafif gaz ve düşük hızda çoğunlukla elektrikle gider: GPS'ten tahmin sınırları. */
    static final double EV_MAX_MPS = 50 / 3.6, EV_MAX_ACC = 0.8;
    private static final int MAX_TRACK = 1500;
    private static final double TRACK_STEP_M = 40;
    private static final double AIR_FUEL = 14.7, FUEL_G_PER_L = 745;

    final long[] bandMs = new long[BANDS.length + 1];
    final double[] bandM = new double[BANDS.length + 1];
    long totalMs, idleMs, evGuessMs, obdMs, engineOffMs, engineOffMovingMs, idleEngineMs;
    int stops, hardAcc, hardBrake;
    double fuelL = -1, coolantMax = -1000, voltMin = 100, socStart = -1, socEnd = -1;

    /** Hızların haritada renkli çizilmesi için seyreltilmiş iz: [enlem, boylam, km/sa]. Kayıtla birlikte saklanmaz. */
    final List<double[]> track = new ArrayList<>();

    private long lastAt, obdAt;
    private double lastMps = -1;
    private boolean inAcc, inBrake, stopped = true;

    /** mps: gösterilen hız (m/s), metres: son noktadan beri gidilen yol. */
    void gps(long time, double mps, double metres, double lat, double lng) {
        if (lastAt > 0 && time > lastAt) {
            long ms = time - lastAt;
            if (ms <= 5000) {
                double kmh = mps * 3.6;
                int b = band(kmh);
                bandMs[b] += ms;
                bandM[b] += metres;
                totalMs += ms;
                if (b == 0) idleMs += ms;
                if (b > 0 && mps <= EV_MAX_MPS && lastMps >= 0 && (mps - lastMps) / (ms / 1000.0) <= EV_MAX_ACC) evGuessMs += ms;
                if (lastMps >= 0 && ms >= 500 && ms <= 3000) {
                    double acc = (mps - lastMps) / (ms / 1000.0);
                    if (acc >= HARD_ACC && !inAcc) hardAcc++;
                    if (acc <= HARD_BRAKE && !inBrake) hardBrake++;
                    inAcc = acc >= HARD_ACC * 0.7;
                    inBrake = acc <= HARD_BRAKE * 0.7;
                }
                if (b == 0 && !stopped) stops++;
                stopped = b == 0;
            }
        }
        lastAt = time;
        lastMps = mps;
        keep(lat, lng, mps * 3.6);
    }

    private void keep(double lat, double lng, double kmh) {
        if (!track.isEmpty()) {
            double[] p = track.get(track.size() - 1);
            boolean far = ZiroEngine.distance(p[0], p[1], lat, lng) >= TRACK_STEP_M;
            if (!far && band(p[2]) == band(kmh)) return;
            if (!far && ZiroEngine.distance(p[0], p[1], lat, lng) < 8) return;
        }
        if (track.size() >= MAX_TRACK) { // çok uzun yolculuk: her ikinci noktayı at
            for (int i = track.size() - 2; i > 0; i -= 2) track.remove(i);
        }
        track.add(new double[] {lat, lng, Math.round(kmh)});
    }

    static int band(double kmh) {
        for (int i = 0; i < BANDS.length; i++) if (kmh < BANDS[i]) return i;
        return BANDS.length;
    }

    /** OBD'den bir okuma. */
    void obd(ObdCodec.Sample s) {
        long ms = obdAt > 0 && s.time > obdAt ? Math.min(s.time - obdAt, 5000) : 0;
        obdAt = s.time;
        if (s.rpm != null) {
            obdMs += ms;
            boolean off = s.rpm < 100;
            boolean moving = s.kmh != null ? s.kmh > 2 : lastMps * 3.6 > 2;
            if (off) engineOffMs += ms;
            if (off && moving) engineOffMovingMs += ms;
            if (!off && !moving) idleEngineMs += ms;
        }
        Double lph = s.fuelLph != null ? s.fuelLph : s.maf != null ? s.maf * 3600 / (AIR_FUEL * FUEL_G_PER_L) : null;
        if (lph != null) fuelL = Math.max(0, fuelL) + lph * ms / 3_600_000.0;
        if (s.coolant != null) coolantMax = Math.max(coolantMax, s.coolant);
        if (s.volt != null && s.volt > 5) voltMin = Math.min(voltMin, s.volt);
        if (s.soc != null) {
            if (socStart < 0) socStart = s.soc;
            socEnd = s.soc;
        }
    }

    boolean hasObd() { return obdMs > 0; }

    long movingMs() { return totalMs - idleMs; }

    double metres() {
        double m = 0;
        for (double v : bandM) m += v;
        return m;
    }

    /** 0–100. Sert kalkış/fren (10 km başına), 110 üstü ve motor çalışırken uzun bekleme puan düşürür. */
    int score(double km) {
        double per10 = 10 / Math.max(km, 2);
        double s = 100;
        s -= Math.min(30, hardAcc * per10 * 6);
        s -= Math.min(30, hardBrake * per10 * 7);
        long moving = Math.max(1, movingMs());
        s -= Math.min(20, 80.0 * bandMs[BANDS.length] / moving);
        if (hasObd()) s -= Math.min(10, 30.0 * idleEngineMs / Math.max(1, obdMs));
        return (int) Math.max(0, Math.min(100, Math.round(s)));
    }

    /** Elektrikle (motor kapalı) gidilen payı; OBD yoksa hızdan tahmin. */
    double evShare() {
        long moving = Math.max(1, movingMs());
        if (hasObd()) {
            long obdMoving = Math.max(1, obdMs - (idleEngineMs + (engineOffMs - engineOffMovingMs)));
            return Math.min(1, (double) engineOffMovingMs / obdMoving);
        }
        return Math.min(1, (double) evGuessMs / moving);
    }

    JSONObject json(double km) throws JSONException {
        JSONArray ms = new JSONArray(), m = new JSONArray();
        for (int i = 0; i < bandMs.length; i++) {
            ms.put(bandMs[i]);
            m.put(Math.round(bandM[i]));
        }
        JSONObject o = new JSONObject().put("bandMs", ms).put("bandM", m).put("total", totalMs).put("idle", idleMs)
                .put("evGuess", evGuessMs).put("stops", stops).put("hardAcc", hardAcc).put("hardBrake", hardBrake)
                .put("score", score(km)).put("ev", Math.round(evShare() * 100)).put("evReal", hasObd());
        if (hasObd()) {
            o.put("obdMs", obdMs).put("engineOff", engineOffMs).put("engineOffMoving", engineOffMovingMs).put("idleEngine", idleEngineMs);
        }
        if (fuelL >= 0) o.put("fuelL", Math.round(fuelL * 1000) / 1000.0);
        if (coolantMax > -1000) o.put("coolantMax", Math.round(coolantMax));
        if (voltMin < 100) o.put("voltMin", Math.round(voltMin * 10) / 10.0);
        if (socStart >= 0) o.put("socStart", Math.round(socStart)).put("socEnd", Math.round(socEnd));
        return o;
    }

    static Surus parse(JSONObject o) {
        Surus s = new Surus();
        if (o == null) return s;
        JSONArray ms = o.optJSONArray("bandMs"), m = o.optJSONArray("bandM");
        for (int i = 0; i < s.bandMs.length; i++) {
            s.bandMs[i] = ms == null ? 0 : ms.optLong(i);
            s.bandM[i] = m == null ? 0 : m.optDouble(i, 0);
        }
        s.totalMs = o.optLong("total");
        s.idleMs = o.optLong("idle");
        s.evGuessMs = o.optLong("evGuess");
        s.stops = o.optInt("stops");
        s.hardAcc = o.optInt("hardAcc");
        s.hardBrake = o.optInt("hardBrake");
        s.obdMs = o.optLong("obdMs");
        s.engineOffMs = o.optLong("engineOff");
        s.engineOffMovingMs = o.optLong("engineOffMoving");
        s.idleEngineMs = o.optLong("idleEngine");
        s.fuelL = o.optDouble("fuelL", -1);
        s.coolantMax = o.optDouble("coolantMax", -1000);
        s.voltMin = o.optDouble("voltMin", 100);
        s.socStart = o.optDouble("socStart", -1);
        s.socEnd = o.optDouble("socEnd", -1);
        return s;
    }
}
