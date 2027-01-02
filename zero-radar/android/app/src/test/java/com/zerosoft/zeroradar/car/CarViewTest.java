package com.zerosoft.zeroradar.car;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import com.zerosoft.zeroradar.ZiroEngine;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Araba ekranı: ne gösterileceği doğru mu ve gerçekten çiziliyor mu? Resimler build/araba-ekrani altına yazılır. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
public class CarViewTest {
    static final double LAT = 35.3364, LNG = 33.3199;

    static ZiroEngine.Point at(String type, Integer limit, double brg, double m, Double dir) {
        double[] c = ZiroEngine.offset(LAT, LNG, brg, m);
        return new ZiroEngine.Point(type + m, type, c[0], c[1], limit, dir, "");
    }

    static CarView view(double kmh, List<ZiroEngine.Point> pts) {
        return CarView.of(true, new ZiroEngine.Fix(LAT, LNG, kmh / 3.6, 90.0, 0), 90.0, kmh / 3.6, pts, 3);
    }

    @Test public void picksNearestAheadInMyDirection() {
        CarView v = view(62, Arrays.asList(at("camera", 65, 90, 450, null), at("camera", 50, 270, 200, null),
                at("camera", 75, 90, 300, 270.0), at("home", null, 90, 100, null)));
        assertEquals("65'lik kamera · 450 m", v.title());
        assertEquals("Hızın 62 km/sa", v.subtitle());
        assertEquals(3, v.items.size());
        assertFalse(v.over);
    }

    @Test public void saysSlowDownWhenOver() {
        CarView v = view(82, Collections.singletonList(at("camera", 65, 90, 300, null)));
        assertTrue(v.over);
        assertEquals("Yavaşla! Hızın 82 km/sa", v.subtitle());
    }

    @Test public void explainsMissingDriveAndGps() {
        assertEquals("Başlat'a dokun", CarView.of(false, null, null, null, Collections.emptyList(), 3).title());
        assertEquals("GPS bekleniyor…", CarView.of(true, null, null, null, Collections.emptyList(), 3).title());
        assertEquals("Yol açık", view(50, Collections.emptyList()).title());
    }

    /** Doğuya 1 km, sonra kuzeye 1 km giden rota; ilk parçada trafik var. */
    static RouteTrack route() throws Exception {
        double[] a = ZiroEngine.offset(LAT, LNG, 270, 200), turn = ZiroEngine.offset(LAT, LNG, 90, 400), end = ZiroEngine.offset(turn[0], turn[1], 0, 1000);
        return new RouteTrack(new JSONObject().put("name", "Ev").put("traffic", true).put("secPerM", 0.1).put("delay", 180)
                .put("line", new JSONArray(Arrays.asList(a[0], a[1], turn[0], turn[1], end[0], end[1])))
                .put("steps", new JSONArray().put(new JSONObject().put("type", 1).put("begin", 0))
                        .put(new JSONObject().put("type", 15).put("begin", 1).put("text", "Sola dönün.").put("street", "Atatürk Caddesi"))
                        .put(new JSONObject().put("type", 4).put("begin", 2).put("text", "Hedefinize vardınız.")))
                .put("jams", new JSONArray().put(new JSONObject().put("from", 350).put("to", 480).put("level", 2))));
    }

    @Test public void followsRoute() throws Exception {
        RouteTrack r = route();
        assertEquals(1600, r.total, 3);
        r.update(LAT, LNG);
        assertTrue(r.onRoute());
        double m = r.along(0);
        assertEquals(200, m, 2);
        assertEquals("Atatürk Caddesi", r.next(m).street);
        assertEquals(140, r.secondsLeft(m), 1);
        assertEquals(90, r.heading(m), 2);
        double[] off = ZiroEngine.offset(LAT, LNG, 0, 200);
        r.update(off[0], off[1]);
        assertFalse(r.onRoute());
        double[] late = r.point(1200);
        r.update(late[0], late[1]);
        assertEquals(1200, r.along(0), 3);
        assertEquals(4, r.next(1200).type);
        assertEquals(1600, r.along(900), 3);
    }

    /** Trafik yenilenince rota yol ortasında baştan gönderilir; yeri yine bulunmalı. */
    @Test public void findsPlaceOnLongRouteAfterRefresh() throws Exception {
        JSONArray line = new JSONArray();
        for (int i = 0; i < 400; i++) {
            double[] at = ZiroEngine.offset(LAT, LNG, 90, i * 20);
            line.put(at[0]).put(at[1]);
        }
        RouteTrack r = new RouteTrack(new JSONObject().put("line", line).put("secPerM", 0.1).put("steps", new JSONArray()));
        double[] at = ZiroEngine.offset(LAT, LNG, 90, 6000);
        r.update(at[0], at[1]);
        assertTrue(r.onRoute());
        assertEquals(6000, r.along(0), 5);
    }

    @Test public void routeTextShowsTurnTimeAndTraffic() throws Exception {
        CarView v = view(50, Collections.emptyList()).follow(route(), 200);
        assertEquals("400 m · Sola dönün.", v.title());
        assertTrue(v.subtitle(), v.subtitle().matches("2 dk · 1,4 km · \\d\\d:\\d\\d · trafik var"));
        // Kamera dönüşten önceyse başlıkta kamera durur.
        assertEquals("50'lik kamera · 300 m", view(40, Collections.singletonList(at("camera", 50, 90, 300, null))).follow(route(), 200).title());
        assertEquals("1 sa 5 dk", CarView.durationText(3900));
    }

    @Test public void knowsNight() {
        // Girne, 30 Aralık 2026 (UTC): 10.00 gündüz, 14.00 gün batımından önce, 16.00 ve 02.00 gece
        long day = 1798588800000L, hour = 3600_000L;
        assertFalse(Sun.down(LAT, LNG, day + 10 * hour));
        assertFalse(Sun.down(LAT, LNG, day + 14 * hour));
        assertTrue(Sun.down(LAT, LNG, day + 16 * hour));
        assertTrue(Sun.down(LAT, LNG, day + 2 * hour));
    }

    @Test public void survivesBrokenTile() throws Exception {
        byte[] ok = tile("/harita/14-9708-6470.pbf");
        assertFalse(VectorTile.decode(14, 9708, 6470, ok).roads[VectorTile.MINOR].isEmpty());
        assertThrows(RuntimeException.class, () -> VectorTile.decode(14, 9708, 6470, Arrays.copyOf(ok, ok.length / 2)));
    }

    @Test public void drawsEveryState() throws Exception {
        List<ZiroEngine.Point> pts = Arrays.asList(at("camera", 65, 90, 300, null), at("bump", null, 70, 220, null),
                at("camera", 100, 86, 950, null), at("school", 30, 150, 200, null));
        TileStore store = new TileStore(Files.createTempDirectory("ziro").toFile()) {
            @Override protected byte[] download(String url) throws IOException {
                return url.endsWith("planet") ? "{\"tiles\":[\"/harita/{z}-{x}-{y}.pbf\"]}".getBytes() : tile(url);
            }
        };
        new android.graphics.Path(); // Robolectric çizim kitaplığını burada yüklesin (saniyeler sürer), beklemeye sayılmasın
        store.get(9708, 6470);
        for (int i = 0; i < 100 && store.get(9708, 6470) == null; i++) Thread.sleep(50);
        assertNotNull("Harita karosu yüklenmedi", store.get(9708, 6470));
        shot(store, "medya-rota", 480, 480, view(62, pts).follow(route(), 200), false, true);
        shot(store, "medya-hizli", 480, 480, view(82, pts).follow(route(), 200), true, true);
        shot(store, "medya-rotasiz", 480, 480, view(54, pts), false, true);
        shot(store, "medya-kapali", 480, 480, CarView.of(false, null, null, null, Collections.emptyList(), 3), false, true);
        shot(store, "nav-rota", 1280, 720, view(62, pts).follow(route(), 200), false, false);
        shot(store, "nav-gece", 800, 480, view(62, pts).follow(route(), 200), true, false);
    }

    private static byte[] tile(String name) throws IOException {
        try (InputStream in = CarViewTest.class.getResourceAsStream(name)) {
            if (in == null) throw new IOException("yok: " + name);
            return in.readAllBytes();
        }
    }

    private static void shot(TileStore store, String name, int w, int h, CarView v, boolean night, boolean cards) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        // Karo hazır ve çizim aynı iş parçacığında: ilk kare tam olmalı.
        new MapPainter(store, () -> {}, Runnable::run).draw(new Canvas(b), w, h, new RectF(0, 0, w, h), v, night, cards);
        File dir = new File(System.getProperty("ziro.shots", "build/araba-ekrani"));
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        Set<Integer> colors = new HashSet<>();
        for (int x = 0; x < w; x += 4) for (int y = 0; y < h; y += 4) colors.add(b.getPixel(x, y));
        assertTrue(name + " boş çizildi", colors.size() > 20);
        if (v.route != null) assertTrue(name + ": rota çizilmedi", colors.contains(night ? 0xFF4C93FF : 0xFF1F6FEB));
        if (cards && v.route != null) assertTrue(name + ": dönüş kartı yok", colors.contains(MapPainter.GREEN));
        if (v.over) assertTrue(name + ": hız uyarısı yok", colors.contains(MapPainter.RED));
    }
}
