package com.zerosoft.zeroradar;

import static org.junit.Assert.*;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowTextToSpeech;

/** Arabaya binişten park edişe kadar bir gün. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class DriveFlowTest {
    private static final String CAR = "00:11:22:33:44:55";
    private static final double M = 1 / 111_195.0;
    private final Application app = RuntimeEnvironment.getApplication();
    private final ZiroStore store = new ZiroStore(app);
    private ServiceController<DriveService> ctl;
    private long clock = System.currentTimeMillis();
    private double lat = 35.3;

    @Before
    public void setUp() throws Exception {
        forget(Voice.class);
        forget(Reader.class);
        ShadowTextToSpeech.addLanguageAvailability(new Locale("tr", "TR"));
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        store.setCars(new HashSet<>(Arrays.asList(CAR)));
        store.digestPlayed(LocalDate.now(), true); // özet internetten beslenir; burada ayrı denenir
        store.newsCheckedAt(System.currentTimeMillis()); // yeni haberler de
    }

    @After
    public void tearDown() {
        if (DriveService.isRunning()) ctl.destroy();
    }

    // Shadows.shadowOf yeni Android sürümlerinde kaldırılan sınıfları da ister ve derlenmez.
    private static ShadowApplication shadowOf(Application a) { return Shadow.extract(a); }
    private static ShadowLooper shadowOf(Looper l) { return Shadow.extract(l); }
    private static ShadowTextToSpeech shadowOf(TextToSpeech t) { return Shadow.extract(t); }
    private static ShadowNotificationManager shadowOf(NotificationManager n) { return Shadow.extract(n); }
    private static ShadowAudioManager shadowOf(AudioManager a) { return Shadow.extract(a); }

    private static void forget(Class<?> c) throws Exception {
        Field f = c.getDeclaredField("one");
        f.setAccessible(true);
        f.set(null, null);
    }

    private void pass(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }

    private void bluetooth(String action, String address) {
        BluetoothDevice d = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address);
        new CarBluetoothReceiver().onReceive(app, new Intent(action).putExtra(BluetoothDevice.EXTRA_DEVICE, d));
        Intent i = shadowOf(app).getNextStartedService();
        if (i != null) {
            ctl = Robolectric.buildService(DriveService.class, i).create().startCommand(0, 1);
        }
        pass(0);
        ready();
    }

    private void connect() { bluetooth(BluetoothDevice.ACTION_ACL_CONNECTED, CAR); }
    private void disconnect() { bluetooth(BluetoothDevice.ACTION_ACL_DISCONNECTED, CAR); }

    private String lastId;
    private UtteranceProgressListener real;

    /** Sahte ses motoru cümleyi anında bitirir; bitişi test söylesin. */
    private void ready() {
        TextToSpeech t = ShadowTextToSpeech.getLastTextToSpeechInstance();
        if (t == null || real != null) return;
        shadowOf(t).getOnInitListener().onInit(TextToSpeech.SUCCESS);
        pass(0);
        real = shadowOf(t).getUtteranceProgressListener();
        t.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { lastId = id; }
            @Override public void onError(String id) {}
        });
    }

    private List<String> said() { return shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).getSpokenTextList(); }

    private void drive(int seconds, double mps) {
        for (int i = 0; i < seconds; i++) {
            lat += mps * M;
            clock += 1000;
            Location l = new Location(LocationManager.GPS_PROVIDER);
            l.setLatitude(lat);
            l.setLongitude(33.3);
            l.setAccuracy(5);
            l.setSpeed((float) mps);
            l.setBearing(0);
            l.setTime(clock);
            ctl.get().onLocationChanged(l);
            pass(1000);
        }
    }

    private Notification parkNote() { return shadowOf(app.getSystemService(NotificationManager.class)).getNotification(4343); }

    @Test
    public void aDayWithTheCar() throws Exception {
        bluetooth(BluetoothDevice.ACTION_ACL_CONNECTED, "AA:11:22:33:44:55");
        assertFalse("seçilmemiş cihazda başladı", DriveService.isRunning());
        connect();
        assertTrue(DriveService.isRunning());
        pass(7000);
        assertFalse("arabanın sesi açılmadan konuştu", said().toString().contains("hazır"));
        pass(2000);
        assertTrue(said().toString().contains("Ziro hazır"));
        drive(100, 20);

        // Yolda Bluetooth kopması yolculuğu bölmez.
        disconnect();
        drive(130, 20);
        assertTrue("yolda kapandı", DriveService.isRunning());
        connect();
        drive(50, 20);
        assertEquals(0, store.trips().length());
        drive(5, 0);
        double parked = lat;

        // Park: kontak kapanır, sahibi yürür.
        disconnect();
        drive(30, 1.4);
        assertTrue(DriveService.isRunning());
        drive(35, 1.4);
        assertFalse(DriveService.isRunning());
        assertEquals(1, store.trips().length());
        JSONObject t = store.trips().getJSONObject(0);
        assertEquals(280 * 20, t.getDouble("m"), 60);
        assertTrue(t.getDouble("cost") > 0);
        assertEquals("park yeri yürünen yere kaydı", parked, store.park().getDouble("lat"), 3 * M);
        assertTrue(parkNote().extras.getString(Notification.EXTRA_TITLE).startsWith("Araba"));
        assertEquals(2, parkNote().actions.length);
        assertTrue(Garage.shareText(store.park()).contains("https://www.google.com/maps/search/?api=1&query=35."));
        assertNull(store.openTrip());

        // Yeni biniş eski park bildirimini kaldırır.
        connect();
        assertNull(parkNote());
        ctl.get().onStartCommand(new Intent(DriveService.ACTION_STOP), 0, 2);
        pass(0);
        assertFalse(DriveService.isRunning());
        assertEquals("kıpırdamadan bitince defter dolmamalı", 1, store.trips().length());
        assertEquals(parked, store.park().getDouble("lat"), 3 * M);
    }

    @Test
    public void cameraWarningPausesMusicAndSpeaksLoud() {
        store.saveData("[{\"id\":\"k\",\"type\":\"camera\",\"lat\":" + (35.3 + 1000 * M) + ",\"lng\":33.3,\"limit\":50}]", "{\"v\":2}");
        connect();
        pass(9000);
        real.onDone(lastId);
        pass(0);
        drive(30, 25);
        String all = said().toString();
        assertTrue(all, all.contains("kamera"));
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                shadowOf(app.getSystemService(AudioManager.class)).getLastAudioFocusRequest().durationHint);
    }

    @Test
    public void digestWaitsForCameraAndMicrophone() throws Exception {
        connect();
        pass(9000);
        real.onDone(lastId);
        pass(0);
        Reader r = Reader.get(app);
        r.active = true;
        r.parts = Arrays.asList(new Ozet.Part(Ozet.Kind.WEATHER, "a", "", "Birinci.", ""), new Ozet.Part(Ozet.Kind.NEWS, "b", "", "İkinci.", ""));
        r.index = 1;
        r.skip(-1);
        pass(500);
        assertEquals("Birinci.", last());
        Voice.get(app).say("Kamera var.", Voice.Rank.ALERT, true, null);
        pass(1000);
        assertEquals("özet uyarıyı kesti", "Kamera var.", last());
        real.onDone(lastId);
        pass(1000);
        assertEquals("uyarıdan sonra sürmedi", "Birinci.", last());
        Voice.get(app).listening(true);
        int n = said().size();
        pass(5000);
        assertEquals("mikrofon açıkken konuştu", n, said().size());
        Voice.get(app).listening(false);
        pass(4000);
        assertEquals("Birinci.", last());
        real.onDone(lastId);
        pass(100);
        assertEquals("İkinci.", last());
        real.onDone(lastId);
        pass(100);
        assertFalse(r.active);
    }

    private String last() { return shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).getLastSpokenText(); }

    @Test
    public void tellsWhenLocationPermissionIsMissing() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        connect();
        assertFalse(DriveService.isRunning());
        Notification n = shadowOf(app.getSystemService(NotificationManager.class)).getNotification(4344);
        assertTrue(n.extras.getString(Notification.EXTRA_TEXT).contains("Her zaman"));
    }

    @Test
    public void unfinishedTripIsNotLost() {
        connect();
        drive(100, 20);
        Trip open = store.openTrip();
        assertTrue(open.meters > 1500);
        open.end -= 3600_000;
        store.openTrip(open);
        ctl.get().onDestroy(); // sistem kapattı
        store.trips();
        assertEquals(1, store.trips().length());
    }
}
