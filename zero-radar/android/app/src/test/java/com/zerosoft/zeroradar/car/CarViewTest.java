package com.zerosoft.zeroradar.car;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import com.zerosoft.zeroradar.ZiroEngine;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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

    @Test public void drawsEveryState() throws Exception {
        List<ZiroEngine.Point> pts = Arrays.asList(at("camera", 65, 92, 450, null), at("bump", null, 70, 700, null),
                at("camera", 100, 86, 950, null), at("school", 30, 150, 400, null));
        shot("medya-normal", 480, 480, view(62, pts));
        shot("medya-hizli", 480, 480, view(82, pts));
        shot("medya-acik", 480, 480, view(54, Collections.emptyList()));
        shot("medya-kapali", 480, 480, CarView.of(false, null, null, null, Collections.emptyList(), 3));
        shot("nav-normal", 1280, 720, view(62, pts));
        shot("nav-hizli", 800, 480, view(82, pts));
    }

    private static void shot(String name, int w, int h, CarView v) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new CarPainter().draw(new Canvas(b), 0, 0, w, h, v);
        File dir = new File(System.getProperty("ziro.shots", "build/araba-ekrani"));
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        // Levha, beyaz kenar çizgisinin dışında her zaman yeşil ya da kırmızı olmalı
        int plate = w > h * 1.25f ? b.getPixel((int) (w * 0.2f), (int) (h * 0.068f)) : b.getPixel(w / 2, (int) (w * 0.058f));
        assertEquals(v.over ? CarPainter.RED : CarPainter.GREEN, plate);
    }
}
