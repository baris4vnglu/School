package com.zerosoft.zeroradar;

import static org.junit.Assert.*;

import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Sürüş verisi, öneriler ve OBD yanıtları. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class SurusTest {
    private static final double M = 1 / 111_195.0;

    /** Saniyede bir GPS: verilen hız listesiyle kuzeye gider. */
    private static Trip drive(double... kmh) {
        Trip t = new Trip();
        double lat = 35.2;
        long at = 1_000_000;
        t.add(lat, 33.3, 0, 5, at);
        for (double v : kmh) {
            at += 1000;
            lat += v / 3.6 * M;
            t.add(lat, 33.3, v / 3.6, 5, at);
        }
        return t;
    }

    private static double[] repeat(double v, int n) {
        double[] a = new double[n];
        java.util.Arrays.fill(a, v);
        return a;
    }

    private static double[] concat(double[]... parts) {
        int n = 0;
        for (double[] p : parts) n += p.length;
        double[] out = new double[n];
        int i = 0;
        for (double[] p : parts) for (double v : p) out[i++] = v;
        return out;
    }

    @Test
    public void countsSpeedBandsAndHardEvents() {
        // 0'dan 60'a 4 saniyede (sert), 60'ta 2 dk, 60'tan 0'a 3 saniyede (sert), 30 sn bekleme
        Trip t = drive(concat(new double[] {15, 30, 45, 60}, repeat(60, 120), new double[] {40, 20, 0}, repeat(0, 30)));
        Surus s = t.stats;
        assertEquals(1, s.hardAcc);
        assertEquals(1, s.hardBrake);
        assertEquals(1, s.stops);
        assertTrue("50-70 aralığı", s.bandMs[3] >= 120_000);
        assertTrue("bekleme", s.idleMs >= 29_000);
        assertEquals(2000, s.metres(), 60);
        assertTrue(s.score(t.meters / 1000) < 100);
        assertFalse(s.track.isEmpty());
    }

    @Test
    public void calmDrivingScoresHighAndIsPraised() {
        double[] up = new double[30];
        for (int i = 0; i < 30; i++) up[i] = (i + 1) * 2.5; // 30 saniyede 75'e, yumuşak
        Trip t = drive(concat(up, repeat(75, 600)));
        assertEquals(0, t.stats.hardAcc);
        assertEquals(100, t.stats.score(t.meters / 1000));
        List<String> tips = Oneri.tips(t.stats, t.meters / 1000);
        assertTrue(tips.get(0).startsWith("Çok iyi"));
    }

    @Test
    public void hardDrivingGetsHybridTips() {
        double[] cycle = concat(new double[] {20, 45, 70}, repeat(70, 30), new double[] {45, 15, 0}, repeat(0, 10));
        double[] all = new double[0];
        for (int i = 0; i < 6; i++) all = concat(all, cycle);
        Trip t = drive(all);
        assertTrue(t.stats.hardAcc >= 5);
        List<String> tips = Oneri.tips(t.stats, t.meters / 1000);
        assertTrue(tips.get(0).contains("sert kalkış"));
        assertTrue(tips.get(1).contains("sert fren"));
        assertTrue(tips.size() <= 4);
    }

    @Test
    public void obdGivesRealFuelAndElectricShare() throws Exception {
        Trip t = new Trip();
        double lat = 35.2;
        long at = 1_000_000;
        for (int i = 0; i <= 600; i++) { // 10 dk 36 km/sa; yarısında motor kapalı
            t.add(lat, 33.3, 10, 5, at);
            ObdCodec.Sample s = new ObdCodec.Sample(at);
            s.kmh = 36.0;
            s.rpm = i % 2 == 0 ? 0.0 : 1500.0;
            s.fuelLph = i % 2 == 0 ? 0.0 : 2.4;
            s.coolant = 88.0;
            s.volt = 14.1;
            t.stats.obd(s);
            lat += 10 * M;
            at += 1000;
        }
        Surus s = t.stats;
        assertTrue(s.hasObd());
        assertEquals(0.5, s.evShare(), 0.02);
        assertEquals(0.2, s.fuelL, 0.01); // 600 sn'nin yarısı 2,4 L/sa
        assertTrue(t.fuelMeasured());
        JSONObject o = t.json(4.7, 70);
        assertTrue(o.getBoolean("fuelReal"));
        assertEquals(0.2, o.getDouble("liters"), 0.01);
        assertEquals(88, o.getJSONObject("stats").getInt("coolantMax"));
        assertTrue(o.getJSONObject("stats").getJSONArray("tips").length() > 0);
        Trip back = Trip.parse(t.json().toString());
        assertEquals(s.hardAcc, back.stats.hardAcc);
        assertEquals(s.fuelL, back.stats.fuelL, 0.001);
    }

    @Test
    public void readsElmAnswers() {
        assertEquals(50.0, ObdCodec.value("0D", ObdCodec.bytes("41 0D 32 \r\r>", "0D")), 0);
        assertEquals(1726.0, ObdCodec.value("0C", ObdCodec.bytes("SEARCHING...\r410C1AF8\r\r>", "0C")), 0.01);
        assertEquals(88.0, ObdCodec.value("05", ObdCodec.bytes("41 05 80", "05")), 0);
        assertEquals(13.9, ObdCodec.value("42", ObdCodec.bytes("41 42 36 4C", "42")), 0.01);
        assertNull(ObdCodec.bytes("NO DATA\r\r>", "5E"));
        assertNull(ObdCodec.bytes("?\r>", "0D"));
        assertEquals(12.6, ObdCodec.volts("12.6V\r>"), 0.001);
        assertTrue(ObdCodec.supported("41 00 BE 1F B8 10", 0).containsAll(java.util.Arrays.asList("01", "05", "0C", "0D", "10", "1C")));
        assertFalse(ObdCodec.supported("41 00 BE 1F B8 10", 0).contains("02"));
        assertArrayEquals(new int[] {1, 2}, ObdCodec.status("41 01 82 07 65 04"));
    }

    @Test
    public void readsFaultCodes() {
        assertEquals(java.util.Arrays.asList("P0133", "P0420"), ObdCodec.codes("43 01 33 04 20 00 00\r>", "03"));
        assertEquals(java.util.Arrays.asList("P0133", "P0420"), ObdCodec.codes("43 02 01 33 04 20\r>", "03")); // CAN: önce adet
        assertEquals(java.util.Arrays.asList("P0A80"), ObdCodec.codes("47 01 0A 80", "07"));
        assertEquals(java.util.Arrays.asList("C1201", "U0100"), ObdCodec.codes("43 52 01 C1 00 00 00", "03"));
        assertTrue(ObdCodec.codes("43 00\r>", "03").isEmpty());
        assertEquals("Katalizör verimi düşük", Ariza.explain("P0420"));
        assertEquals("Hibrit sistemi arızası", Ariza.explain("P0A99"));
        assertEquals("Ateşleme sistemi ya da tekleme", Ariza.explain("P0399"));
        assertEquals("P 0 4 2 0", String.join(" ", "P0420".split("")));
    }
}
