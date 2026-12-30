package com.zerosoft.zeroradar;

import static org.junit.Assert.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Yolculuk ölçümü ve okunacak özet. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class DailyTest {
    private static final double M = 1 / 111_195.0; // bir metrenin enlem karşılığı

    @Test
    public void tripMeasuresTheRoadNotTheNoise() throws Exception {
        Trip t = new Trip();
        long at = 1_000_000;
        double lat = 35.3;
        for (int i = 0; i <= 100; i++) t.add(lat + i * 20 * M, 33.3, 20, 5, at + i * 1000); // 2 km
        lat += 2000 * M;
        for (int i = 1; i <= 600; i++) t.add(lat + (i % 3) * 5 * M, 33.3, 0.3, 10, at + (100 + i) * 1000); // 10 dk ışıkta, GPS oynuyor
        t.add(lat + 3000 * M, 33.3, 20, 5, at + 701_000); // sıçrama: saniyede 3 km
        t.add(lat + 3020 * M, 33.3, 20, 400, at + 702_000); // çok belirsiz konum
        assertEquals(2000, t.meters, 20);
        assertEquals(701_000, t.end - t.start);
        assertEquals(100_000, t.movingMs);
        assertTrue(t.worthSaving());
        assertEquals(2000 / 100_000.0 * 4.7 * 70, t.json(4.7, 70).getDouble("cost"), 0.2);
        Trip back = Trip.parse(t.json().toString());
        assertEquals(t.meters, back.meters, 1);
        assertEquals(t.start, back.start);
        assertNull(Trip.parse(""));
    }

    @Test
    public void digestTellsTodayAndTomorrow() {
        LocalDate today = LocalDate.of(2026, 12, 31);
        List<Is> all = Is.parse("[{\"text\":\"Fatura\",\"day\":\"2026-12-30\"},{\"text\":\"Diş hekimi\",\"day\":\"2026-12-31\"},"
                + "{\"text\":\"Spor\",\"day\":null,\"doneOn\":\"2026-12-31\"},{\"text\":\"Galeriyi ara\",\"day\":\"2027-01-01\",\"doneOn\":null},"
                + "{\"text\":\"Uzak\",\"day\":\"2027-01-09\"}]");
        assertEquals(5, all.size());
        List<Ozet.Part> parts = Ozet.build(LocalDateTime.of(2026, 12, 31, 8, 0), null, Arrays.asList(), Is.today(all, today),
                Arrays.asList("Saat 10:00, Toplantı"), Is.tomorrow(all, today), null);
        assertTrue(parts.get(0).say.startsWith("Günaydın. Bugün 31 Aralık Perşembe."));
        assertEquals("Bugün 2 işin var. Bir: Fatura. İki: Diş hekimi.", parts.get(1).say);
        assertEquals("Yarın 2 işin var. Bir: Saat 10:00, Toplantı. İki: Galeriyi ara.", parts.get(2).say);
        assertTrue(parts.get(3).say.endsWith("İyi yolculuklar."));
        assertTrue(Is.parse("bozuk").isEmpty());
    }
}
