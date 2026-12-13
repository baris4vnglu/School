package com.zerosoft.zeroradar;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** tests/alerts.test.js ile aynı senaryolar: Java motoru JS motoruyla aynı davranmalı. */
public class ZiroEngineTest {
    static final double LAT = 35.3364, LNG = 33.3199;
    static final long T0 = 1_700_000_000_000L;

    static ZiroEngine.Point cam(Double dir) {
        double[] c = ZiroEngine.offset(LAT, LNG, 90, 900);
        return new ZiroEngine.Point("c1", "camera", c[0], c[1], 65, dir, "");
    }

    static List<ZiroEngine.Alert> drive(ZiroEngine e, ZiroEngine.Point p, double brg, double kmh, int seconds, boolean gpsHeading) {
        List<ZiroEngine.Alert> out = new ArrayList<>();
        double v = kmh / 3.6;
        for (int s = 0; s <= seconds; s++) {
            double[] pos = ZiroEngine.offset(LAT, LNG, brg, v * s);
            out.addAll(e.update(new ZiroEngine.Fix(pos[0], pos[1], v, gpsHeading ? brg : null, T0 + s * 1000L), Collections.singletonList(p)));
        }
        return out;
    }

    static long count(List<ZiroEngine.Alert> a, String kind) {
        return a.stream().filter(x -> x.kind.equals(kind)).count();
    }

    @Test public void suffixes() {
        assertEquals("65'lik", ZiroEngine.withLik(65));
        assertEquals("30'luk", ZiroEngine.withLik(30));
        assertEquals("40'lık", ZiroEngine.withLik(40));
        assertEquals("100'lük", ZiroEngine.withLik(100));
        assertEquals("110'luk", ZiroEngine.withLik(110));
        assertEquals("90'lık", ZiroEngine.withLik(90));
    }

    @Test public void warnsOnceApproaching() {
        List<ZiroEngine.Alert> a = drive(new ZiroEngine(), cam(null), 90, 60, 70, true);
        assertEquals(1, count(a, "approach"));
        ZiroEngine.Alert first = a.get(0);
        assertTrue(first.distance <= 500 && first.distance > 450);
        assertEquals("500 metre ileride 65'lik kamera var.", first.text);
        assertEquals(1, count(a, "beep"));
    }

    @Test public void fastWarnsEarlierAndRepeats() {
        List<ZiroEngine.Alert> a = drive(new ZiroEngine(), cam(null), 90, 100, 40, true);
        assertTrue(a.get(0).distance > 380);
        assertTrue(a.get(0).text.contains("yavaşlayın"));
        assertEquals(1, count(a, "overspeed"));
    }

    @Test public void beepsAt300AndSaysSpeedWhenOver() {
        // GPS 79 + 6 düzeltme = 85 > 65+3
        List<ZiroEngine.Alert> a = drive(new ZiroEngine(), cam(null), 90, 79, 60, true);
        ZiroEngine.Alert beep = a.stream().filter(x -> x.kind.equals("beep")).findFirst().get();
        assertTrue(beep.distance <= 300 && beep.distance > 260);
        assertEquals("Yavaşlayın! Hızınız 85, limit 65.", beep.text);
        ZiroEngine e = new ZiroEngine();
        e.settings.speedOffset = 0;
        List<ZiroEngine.Alert> b = drive(e, cam(null), 90, 55, 70, true);
        assertEquals("", b.stream().filter(x -> x.kind.equals("beep")).findFirst().get().text);
    }

    @Test public void silentWhenDrivingAway() {
        assertTrue(drive(new ZiroEngine(), cam(null), 270, 70, 60, true).isEmpty());
    }

    @Test public void respectsCameraDirection() {
        assertTrue(drive(new ZiroEngine(), cam(270.0), 90, 70, 70, true).isEmpty());
        assertFalse(drive(new ZiroEngine(), cam(90.0), 90, 70, 70, true).isEmpty());
    }

    @Test public void computesHeadingWithoutGps() {
        assertEquals(1, count(drive(new ZiroEngine(), cam(null), 90, 60, 70, false), "approach"));
    }

    @Test public void quietMode() {
        ZiroEngine e = new ZiroEngine();
        e.settings.quietWhenUnder = true;
        assertEquals("chime", drive(e, cam(null), 90, 50, 70, true).get(0).kind);
    }

    @Test public void ignoresPlaces() {
        double[] c = ZiroEngine.offset(LAT, LNG, 90, 300);
        ZiroEngine.Point home = new ZiroEngine.Point("h", "home", c[0], c[1], null, null, "");
        assertTrue(drive(new ZiroEngine(), home, 90, 70, 30, true).isEmpty());
    }
}
