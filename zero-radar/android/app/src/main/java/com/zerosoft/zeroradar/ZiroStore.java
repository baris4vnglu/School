package com.zerosoft.zeroradar;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Arka plan servisinin okuduğu veriler. Web tarafı (localStorage) her değişiklikte buraya kopyalar,
 * böylece uygulama ekranı kapalıyken de servis güncel noktaları bilir.
 */
public class ZiroStore {
    private static final String PREFS = "ziro";
    private final SharedPreferences sp;

    public ZiroStore(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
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

    /** Servis Bluetooth ile mi başladı? (Bağlantı kopunca sadece o zaman otomatik durur.) */
    public boolean startedByCar() {
        return sp.getBoolean("startedByCar", false);
    }

    public void setStartedByCar(boolean v) {
        sp.edit().putBoolean("startedByCar", v).apply();
    }
}
