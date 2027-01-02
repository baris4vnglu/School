package com.zerosoft.zeroradar;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CalendarContract.Instances;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.JulianFields;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/** Özetin malzemesini toplar: hava (Open-Meteo), haberler (gazetelerin RSS'i), takvim ve işler. */
final class Kaynak {
    /** Ad, adres, konu. Adlar src/daily.js ile aynı olmalı; konu sırası Haber.TOPICS. */
    static final String[][] SOURCES = {
        {"Gündem Kıbrıs", "https://www.gundemkibris.com/rss", "Kıbrıs"},
        {"Kıbrıs Gazetesi", "https://www.kibrisgazetesi.com/feed", "Kıbrıs"},
        {"Yenidüzen", "https://www.yeniduzen.com/rss", "Kıbrıs"},
        {"Havadis", "https://www.havadiskibris.com/feed/", "Kıbrıs"},
        {"TRT Haber", "https://www.trthaber.com/manset_articles.rss", "Gündem"},
        {"TRT Dünya", "https://www.trthaber.com/dunya_articles.rss", "Dünya"},
        {"BBC Türkçe", "https://feeds.bbci.co.uk/turkce/rss.xml", "Dünya"},
        {"TRT Bilim-Teknoloji", "https://www.trthaber.com/bilim_teknoloji_articles.rss", "Teknoloji"},
        {"Webtekno", "https://www.webtekno.com/rss.xml", "Teknoloji"},
    };
    private static final long FRESH_MS = 10 * 60_000;
    private static final int LIMIT_BYTES = 4 << 20, WAIT_S = 12;
    private static final ExecutorService WORK = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** İnternetten gelen kısım; kısa süre saklanır ki "Çal"a basınca beklenmesin. */
    private static final class Net {
        String key;
        long at;
        Hava weather;
        List<List<Haber>> news = new ArrayList<>();
        boolean complete;
    }

    private static volatile Net last;

    private Kaynak() {}

    static void load(Context context, Consumer<List<Ozet.Part>> done) { load(context, Ozet.Mode.FULL, done); }

    /** FULL: hava, işler, haberler. UPDATE: yalnızca son binişten beri çıkan, okunmamış haberler. */
    static void load(Context context, Ozet.Mode mode, Consumer<List<Ozet.Part>> done) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            ZiroStore a = new ZiroStore(c);
            Net n = net(a);
            LocalDateTime now = LocalDateTime.now();
            long ms = System.currentTimeMillis();
            List<String> heard = mode == Ozet.Mode.PREVIEW ? new ArrayList<>() : a.heardNews(ms);
            List<Haber> news = n.news.isEmpty() && !a.newsSources().isEmpty() ? null
                    : Haber.pick(n.news, a.number("newsCount", 8), ms, heard);
            if (mode == Ozet.Mode.UPDATE) {
                List<Ozet.Part> parts = Ozet.update(now, news);
                MAIN.post(() -> done.accept(parts));
                return;
            }
            List<Is> tasks = a.tasks();
            List<Ozet.Part> parts = Ozet.build(now, n.weather, events(c, a, 0), Is.today(tasks, now.toLocalDate()),
                    events(c, a, 1), Is.tomorrow(tasks, now.toLocalDate()), news);
            MAIN.post(() -> done.accept(parts));
        });
    }

    private static Net net(ZiroStore a) {
        int city = Math.max(0, Math.min(Hava.CITIES.length - 1, a.number("city", 0)));
        Set<String> wanted = a.newsSources();
        String key = city + "|" + wanted;
        Net old = last;
        if (old != null && old.complete && old.key.equals(key) && SystemClock.elapsedRealtime() - old.at < FRESH_MS) return old;
        Net n = new Net();
        n.key = key;
        Future<Hava> weather = WORK.submit(twice(() -> weather(city)));
        List<Future<List<Haber>>> news = new ArrayList<>();
        for (String[] s : SOURCES) {
            if (wanted.contains(s[0])) news.add(WORK.submit(twice(() -> Haber.parse(get(s[1]), s[0], s[2]))));
        }
        long deadline = SystemClock.elapsedRealtime() + WAIT_S * 1000;
        n.weather = wait(weather, deadline);
        for (Future<List<Haber>> f : news) {
            List<Haber> l = wait(f, deadline);
            if (l != null) n.news.add(l);
        }
        n.complete = n.weather != null && n.news.size() == news.size();
        n.at = SystemClock.elapsedRealtime();
        last = n;
        return n;
    }

    /** Arabaya binerken telefon wifi'dan mobile geçebilir: ilk deneme olmazsa bir kez daha. */
    private static <T> Callable<T> twice(Callable<T> job) {
        return () -> {
            try {
                return job.call();
            } catch (Exception first) {
                Thread.sleep(2000);
                return job.call();
            }
        };
    }

    private static <T> T wait(Future<T> f, long deadline) {
        try {
            return f.get(Math.max(1, deadline - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            f.cancel(true);
            Log.w("ZiroOzet", "Kaynak alınamadı", e);
            return null;
        }
    }

    private static Hava weather(int city) throws IOException, JSONException {
        String[] c = Hava.CITIES[city];
        return weather(city, new String(get("https://api.open-meteo.com/v1/forecast?latitude=" + c[2] + "&longitude=" + c[3]
                + "&current=temperature_2m,weather_code,wind_speed_10m"
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1"), "UTF-8"));
    }

    static Hava weather(int city, String json) throws JSONException {
        JSONObject o = new JSONObject(json), now = o.getJSONObject("current"), day = o.getJSONObject("daily");
        return new Hava(city, now.getDouble("temperature_2m"), day.getJSONArray("temperature_2m_max").getDouble(0),
                day.getJSONArray("temperature_2m_min").getDouble(0), day.getJSONArray("precipitation_probability_max").optInt(0),
                now.optDouble("wind_speed_10m", 0), now.getInt("weather_code"));
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(5000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ZiroRadar");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode() + " " + url);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) {
                    buf.write(b, 0, n);
                    if (buf.size() > LIMIT_BYTES) throw new IOException("Yanıt çok büyük " + url);
                }
            }
            return buf.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    /** Telefon takvimindeki etkinlikler (0: bugün, 1: yarın); bitmiş olanlar okunmaz. */
    private static List<String> events(Context c, ZiroStore a, int after) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (!a.flag("calendar", false) || c.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return new ArrayList<>();
        long day = LocalDate.now().plusDays(after).getLong(JulianFields.JULIAN_DAY), now = System.currentTimeMillis();
        Uri.Builder uri = Instances.CONTENT_BY_DAY_URI.buildUpon();
        ContentUris.appendId(uri, day);
        ContentUris.appendId(uri, day);
        try (Cursor q = c.getContentResolver().query(uri.build(),
                new String[] {Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY},
                Instances.VISIBLE + "=1", null, Instances.ALL_DAY + " DESC, " + Instances.BEGIN)) {
            while (q != null && q.moveToNext()) {
                String title = q.getString(0);
                boolean allDay = q.getInt(3) == 1;
                if (title == null || title.trim().isEmpty() || !allDay && q.getLong(2) < now) continue;
                out.add(allDay ? title.trim() : "Saat " + Instant.ofEpochMilli(q.getLong(1)).atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("HH:mm")) + ", " + title.trim());
            }
        } catch (RuntimeException e) {
            Log.w("ZiroOzet", "Takvim okunamadı", e);
        }
        return new ArrayList<>(out);
    }
}
