package com.zerosoft.zeroradar;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Arka plan servisinin okuduğu veriler. Web tarafı (localStorage) her değişiklikte buraya kopyalar,
 * böylece uygulama ekranı kapalıyken de servis güncel noktaları bilir.
 */
public class ZiroStore {
    private static final String PREFS = "ziro";
    private final SharedPreferences sp;
    private final Context ctx;

    public ZiroStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        sp = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void saveData(String pointsJson, String settingsJson) {
        SharedPreferences.Editor e = sp.edit();
        if (pointsJson != null) e.putString("points", pointsJson);
        if (settingsJson != null) e.putString("settings", settingsJson);
        e.apply();
    }

    public List<ZiroEngine.Point> points() {
        List<ZiroEngine.Point> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString("points", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!o.has("lat") || !o.has("lng")) continue;
                Integer limit = o.isNull("limit") || !o.has("limit") ? null : o.getInt("limit");
                Double dir = o.isNull("dir") || !o.has("dir") ? null : o.getDouble("dir");
                out.add(new ZiroEngine.Point(o.optString("id", "p" + i), o.optString("type", "place"),
                        o.getDouble("lat"), o.getDouble("lng"), limit, dir, o.optString("name", "")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public ZiroEngine.Settings settings() {
        ZiroEngine.Settings s = new ZiroEngine.Settings();
        try {
            JSONObject o = new JSONObject(sp.getString("settings", "{}"));
            s.warnDistance = o.optDouble("warnDistance", s.warnDistance);
            s.leadSeconds = o.optDouble("leadSeconds", s.leadSeconds);
            s.maxWarnDistance = o.optDouble("maxWarnDistance", s.maxWarnDistance);
            s.tolerance = o.optDouble("tolerance", s.tolerance);
            s.quietWhenUnder = o.optBoolean("quietWhenUnder", s.quietWhenUnder);
            s.overspeedRepeat = o.optBoolean("overspeedRepeat", s.overspeedRepeat);
            s.beep = o.optBoolean("beep", s.beep);
            s.beepDistance = o.optDouble("beepDistance", s.beepDistance);
            s.speedOffset = o.optDouble("speedOffset", s.speedOffset);
            // eski sürümden kalan 300 m varsayılanı
            if (o.optInt("v", 0) < 2 && s.warnDistance <= 300) { s.warnDistance = 500; s.maxWarnDistance = Math.max(s.maxWarnDistance, 900); }
        } catch (Exception ignored) {
        }
        return s;
    }

    // ---- Web tarafındaki ayarların geri kalanı (src/daily.js) ----
    private JSONObject raw() {
        try {
            return new JSONObject(sp.getString("settings", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    boolean flag(String key, boolean def) { return raw().optBoolean(key, def); }
    int number(String key, int def) { return raw().optInt(key, def); }
    double decimal(String key, double def) {
        double v = raw().optDouble(key, def);
        return v > 0 ? v : def;
    }

    Set<String> newsSources() {
        JSONArray a = raw().optJSONArray("newsSources");
        Set<String> out = new HashSet<>();
        if (a == null) {
            out.add("Gündem Kıbrıs");
            out.add("TRT Haber");
            out.add("TRT Dünya");
            out.add("TRT Bilim-Teknoloji");
        }
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    // ---- Sabah özeti ----
    List<Is> tasks() { return Is.parse(sp.getString("tasks", "[]")); }
    void saveTasks(String json) { sp.edit().putString("tasks", json).apply(); }
    boolean digestPlayed(LocalDate day) { return day.toString().equals(sp.getString("digestDay", "")); }
    void digestPlayed(LocalDate day, boolean yes) { sp.edit().putString("digestDay", yes ? day.toString() : "").apply(); }

    /** Okunan haber başlıkları; bir sonraki binişte yeniden okunmasınlar. İki günden eskiler unutulur. */
    static final long HEARD_KEEP_MS = 2 * 24 * 3600_000L;
    private static final Object HEARD = new Object();

    List<String> heardNews(long now) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString("heardNews", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (now - o.optLong("at") < HEARD_KEEP_MS) out.add(o.optString("t"));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    void heard(String title, long now) {
        synchronized (HEARD) {
            JSONArray out = new JSONArray();
            try {
                JSONArray a = new JSONArray(sp.getString("heardNews", "[]"));
                for (int i = Math.max(0, a.length() - 300); i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (now - o.optLong("at") < HEARD_KEEP_MS && !title.equals(o.optString("t"))) out.put(o);
                }
                out.put(new JSONObject().put("t", title).put("at", now));
            } catch (JSONException ignored) {
            }
            sp.edit().putString("heardNews", out.toString()).apply();
        }
    }

    /** Son araba binişinde haberlere ne zaman bakıldı. */
    long newsCheckedAt() { return sp.getLong("newsCheckedAt", 0); }
    void newsCheckedAt(long at) { sp.edit().putLong("newsCheckedAt", at).apply(); }

    // ---- Hız izi: son 60 yolculuk, ayrı dosyada (defter küçük kalsın) ----
    private static final int MAX_TRACKS = 60;

    private java.io.File tracks() {
        java.io.File d = new java.io.File(ctx.getFilesDir(), "tracks");
        d.mkdirs();
        return d;
    }

    void saveTrack(long id, List<double[]> pts) {
        if (pts == null || pts.size() < 2) return;
        JSONArray a = new JSONArray();
        try {
            for (double[] p : pts) a.put(new JSONArray().put(Math.round(p[0] * 1e6) / 1e6).put(Math.round(p[1] * 1e6) / 1e6).put((int) p[2]));
        } catch (JSONException e) {
            return;
        }
        java.io.File dir = tracks();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, id + ".json"))) {
            out.write(a.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            return;
        }
        java.io.File[] all = dir.listFiles();
        if (all != null && all.length > MAX_TRACKS) {
            java.util.Arrays.sort(all, (x, y) -> x.getName().compareTo(y.getName()));
            for (int i = 0; i < all.length - MAX_TRACKS; i++) all[i].delete();
        }
    }

    String track(long id) {
        java.io.File f = new java.io.File(tracks(), id + ".json");
        if (!f.exists()) return null;
        try {
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    void deleteTrack(long id) { new java.io.File(tracks(), id + ".json").delete(); }

    // ---- OBD adaptörü ----
    String obd() { String a = sp.getString("obd", ""); return a.isEmpty() ? null : a; }
    String obdName() { return sp.getString("obdName", ""); }
    void setObd(String address, String name) { sp.edit().putString("obd", address == null ? "" : address).putString("obdName", name == null ? "" : name).apply(); }
    /** Bugün söylenen arıza kodları: aynı kod her binişte tekrar okunmasın. */
    String codesSaid() { return sp.getString("codesSaid", ""); }
    void codesSaid(String v) { sp.edit().putString("codesSaid", v).apply(); }

    // ---- Yolculuk defteri ----
    private static final int MAX_TRIPS = 1000;
    private static final Object TRIPS = new Object();

    JSONArray trips() {
        try {
            return new JSONArray(sp.getString("trips", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** Yeni kayıt sona eklenir; aynı yolculuk iki kez yazılmaz. */
    void addTrip(JSONObject t) {
        synchronized (TRIPS) {
            JSONArray all = trips(), out = new JSONArray();
            for (int i = Math.max(0, all.length() - MAX_TRIPS + 1); i < all.length(); i++) {
                if (all.optJSONObject(i).optLong("id") != t.optLong("id")) out.put(all.optJSONObject(i));
            }
            sp.edit().putString("trips", out.put(t).toString()).remove("openTrip").apply();
        }
    }

    void nameTrip(long id, String from, String to) {
        synchronized (TRIPS) {
            JSONArray all = trips();
            for (int i = 0; i < all.length(); i++) {
                JSONObject t = all.optJSONObject(i);
                if (t.optLong("id") != id) continue;
                try {
                    if (from != null) t.put("from", from);
                    if (to != null) t.put("to", to);
                } catch (JSONException ignored) {
                }
            }
            sp.edit().putString("trips", all.toString()).apply();
        }
    }

    void deleteTrip(long id) {
        synchronized (TRIPS) {
            JSONArray all = trips(), out = new JSONArray();
            for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i).optLong("id") != id) out.put(all.optJSONObject(i));
            sp.edit().putString("trips", out.toString()).apply();
            deleteTrack(id);
        }
    }

    /** Süren yolculuk; telefon uygulamayı kapatırsa kaybolmasın diye ara ara yazılır. */
    Trip openTrip() { return Trip.parse(sp.getString("openTrip", "")); }
    void openTrip(Trip t) {
        try {
            sp.edit().putString("openTrip", t == null || t.from == null ? "" : t.json().toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    JSONObject park() {
        try {
            return new JSONObject(sp.getString("park", ""));
        } catch (Exception e) {
            return null;
        }
    }
    void setPark(JSONObject p) { sp.edit().putString("park", p == null ? "" : p.toString()).apply(); }

    // ---- Android Auto ekranından eklenen noktalar ----
    // Web tarafı açılınca bunları alıp kendi listesine ekler (takePending). O zamana kadar servis
    // de bunları bilsin diye "points" listesine de hemen eklenir.
    public void addPendingPoint(JSONObject p) {
        try {
            JSONArray pending = new JSONArray(sp.getString("pending", "[]"));
            pending.put(p);
            JSONArray pts = new JSONArray(sp.getString("points", "[]"));
            pts.put(p);
            sp.edit().putString("pending", pending.toString()).putString("points", pts.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Bekleyen noktaları JSON metni olarak verir ve listeyi boşaltır. */
    public synchronized String takePending() {
        String s = sp.getString("pending", "[]");
        sp.edit().putString("pending", "[]").apply();
        return s;
    }

    // ---- Araba Bluetooth cihazları ----
    public Set<String> cars() {
        return new HashSet<>(sp.getStringSet("cars", new HashSet<>()));
    }

    public void setCars(Set<String> addresses) {
        sp.edit().putStringSet("cars", new HashSet<>(addresses)).apply();
    }

    public boolean autoStart() {
        return sp.getBoolean("autoStart", true);
    }

    public void setAutoStart(boolean on) {
        sp.edit().putBoolean("autoStart", on).apply();
    }
}
