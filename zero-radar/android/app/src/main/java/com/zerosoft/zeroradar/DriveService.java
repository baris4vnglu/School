package com.zerosoft.zeroradar;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import com.zerosoft.zeroradar.car.CarView;
import com.zerosoft.zeroradar.car.RouteTrack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Sürüş servisi: GPS'i dinler, ZiroEngine ile uyarıya karar verir ve Türkçe konuşur.
 * Ön plan servisi olduğu için ekran kapalıyken ve Google Maps açıkken de çalışır.
 * Konuşurken müziği/Maps'i kısar (audio ducking), bitince geri açar.
 */
public class DriveService extends Service implements LocationListener {
    private static final String TAG = "ZiroDrive";
    private static final String CHANNEL = "ziro_drive";
    private static final int NOTIF_ID = 4242;
    static final String ACTION_STOP = "com.zerosoft.zeroradar.STOP";
    static final String EXTRA_BY_CAR = "byCar";

    /** Uygulama açıkken ekrana bilgi taşımak için (ZiroPlugin dinler). */
    public interface Listener {
        void onFix(ZiroEngine.Fix fix, Double heading, Double speed);
        void onAlert(ZiroEngine.Alert alert);
        void onState(boolean running);
        /** Rota araba ekranından kapatıldı. */
        default void onRouteClosed() {}
    }

    private static volatile DriveService instance;
    private static final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private static volatile ZiroEngine.Fix lastFix;
    private static volatile Double lastHeading, lastSpeed;
    private static volatile long lastFixAt;
    private static volatile RouteTrack route;
    private static final long FRESH_MS = 10_000;

    public static boolean isRunning() {
        return instance != null;
    }

    /** Uygulama ekranı (ZiroPlugin) ve Android Auto ekranı (car/) dinler. */
    public static void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public static void removeListener(Listener l) {
        listeners.remove(l);
    }

    public static ZiroEngine.Fix lastFix() { return lastFix; }
    public static Double lastHeading() { return lastHeading; }
    public static Double lastSpeed() { return lastSpeed; }

    /** Son 10 saniyede gelen konum; sürüş kapalıysa ya da GPS koptuysa null. */
    public static ZiroEngine.Fix freshFix() {
        return isRunning() && lastFix != null && SystemClock.elapsedRealtime() - lastFixAt < FRESH_MS ? lastFix : null;
    }

    /** Araba ekranının göstereceği durum. GPS saniyede bir geldiği için aradaki konum hızdan tahmin edilir. */
    public static CarView carView() {
        DriveService s = instance;
        ZiroEngine.Fix fix = freshFix();
        if (s == null) return CarView.of(false, null, null, null, new ArrayList<>(), 0);
        double sec = Math.min(1.5, (SystemClock.elapsedRealtime() - lastFixAt) / 1000.0);
        RouteTrack r = route;
        if (fix != null && r != null && r.onRoute()) {
            // Rotadayken konum yolun üstüne oturtulur; ok yolun yanında gitmez, virajda köşe kesmez.
            double along = r.along(fix.speed == null ? 0 : fix.speed * sec);
            double[] at = r.point(along);
            fix = new ZiroEngine.Fix(at[0], at[1], fix.speed, fix.heading, fix.time);
            return CarView.of(true, fix, r.heading(along), lastSpeed, s.points, s.engine.settings.tolerance).follow(r, along);
        }
        if (fix != null && lastHeading != null && fix.speed != null) {
            double[] at = ZiroEngine.offset(fix.lat, fix.lng, lastHeading, fix.speed * sec);
            fix = new ZiroEngine.Fix(at[0], at[1], fix.speed, fix.heading, fix.time);
        }
        CarView v = CarView.of(true, fix, lastHeading, lastSpeed, s.points, s.engine.settings.tolerance);
        return r == null || fix == null ? v : v.follow(r, r.along(0));
    }

    /** Telefonda başlatılan rota; null rotayı kapatır. */
    public static void setRoute(RouteTrack r) {
        ZiroEngine.Fix fix = freshFix();
        if (r != null && fix != null) r.update(fix.lat, fix.lng);
        route = r;
    }

    public static RouteTrack route() { return route; }

    /** Araba ekranındaki "Rotayı bitir". */
    public static void closeRoute() {
        if (route == null) return;
        route = null;
        for (Listener l : listeners) l.onRouteClosed();
    }

    public static void start(Context ctx, boolean byCar) {
        Intent i = new Intent(ctx, DriveService.class).putExtra(EXTRA_BY_CAR, byCar);
        ContextCompat.startForegroundService(ctx, i);
    }

    public static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, DriveService.class));
    }

    /** Noktalar/ayarlar değişince çağrılır. */
    public static void reload() {
        DriveService s = instance;
        if (s != null) s.loadData();
    }

    private final ZiroEngine engine = new ZiroEngine();
    private List<ZiroEngine.Point> points = new ArrayList<>();
    private ZiroStore store;
    private LocationManager lm;
    private TextToSpeech tts;
    private boolean ttsReady;
    private final List<String> pending = new ArrayList<>();
    private AudioManager audio;
    private AudioFocusRequest focusReq;

    @Override
    public void onCreate() {
        super.onCreate();
        store = new ZiroStore(this);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build();
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            tts.setLanguage(new Locale("tr", "TR"));
            tts.setAudioAttributes(attrs);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { if (!tts.isSpeaking()) audio.abandonAudioFocusRequest(focusReq); }
                @Override public void onError(String id) { audio.abandonAudioFocusRequest(focusReq); }
            });
            ttsReady = true;
            for (String t : pending) speak(t, false);
            pending.clear();
        });
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification("Kameralara yaklaşınca sesli uyaracağım."),
                    Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : 0);
        } catch (Exception e) {
            // Ör. Android konum iznini arka planda vermediyse. Uygulama açılınca kullanıcıya söylenir.
            Log.w(TAG, "Ön plan servisi başlatılamadı", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (instance == null) {
            instance = this;
            lastFix = null;
            engine.reset();
            loadData();
            if (!startLocation()) {
                stopSelf();
                return START_NOT_STICKY;
            }
            boolean byCar = intent != null && intent.getBooleanExtra(EXTRA_BY_CAR, false);
            speak(byCar ? "Arabaya bağlandın. Ziro hazır, iyi yolculuklar." : "Ziro hazır. İyi yolculuklar.", false);
            for (Listener l : listeners) l.onState(true);
        }
        return START_NOT_STICKY;
    }

    void loadData() {
        points = store.points();
        engine.settings = store.settings();
    }

    private boolean startLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Konum izni yok");
            return false;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, Looper.getMainLooper());
            return true;
        } catch (Exception e) {
            Log.w(TAG, "GPS başlatılamadı", e);
            return false;
        }
    }

    @Override
    public void onLocationChanged(Location loc) {
        ZiroEngine.Fix fix = new ZiroEngine.Fix(loc.getLatitude(), loc.getLongitude(),
                loc.hasSpeed() ? (double) loc.getSpeed() : null,
                loc.hasBearing() ? (double) loc.getBearing() : null,
                loc.getTime() > 0 ? loc.getTime() : System.currentTimeMillis());
        List<ZiroEngine.Alert> alerts = engine.update(fix, points);
        for (ZiroEngine.Alert a : alerts) {
            if ("chime".equals(a.kind)) chime();
            else if ("beep".equals(a.kind)) beeps(a.text);
            else speak(a.text, true);
            updateNotification(a.text.isEmpty() ? "Kamera " + Math.round(a.distance / 50) * 50 + " m" : a.text);
        }
        lastHeading = engine.heading;
        lastSpeed = engine.speed;
        lastFixAt = SystemClock.elapsedRealtime();
        lastFix = fix;
        RouteTrack r = route;
        if (r != null) r.update(fix.lat, fix.lng);
        for (Listener l : listeners) {
            l.onFix(fix, engine.heading, engine.speed);
            for (ZiroEngine.Alert a : alerts) l.onAlert(a);
        }
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) { speak("Konum kapalı. Uyarı veremiyorum.", true); }

    private void speak(String text, boolean flush) {
        if (!ttsReady) {
            pending.add(text);
            return;
        }
        audio.requestAudioFocus(focusReq);
        tts.speak(text, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "z" + System.nanoTime());
    }

    private void chime() {
        try {
            ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 300);
            new android.os.Handler(Looper.getMainLooper()).postDelayed(tg::release, 500);
        } catch (Exception ignored) {}
    }

    /** "Dıt dıt dıt", ardından (varsa) hız uyarısı. */
    private void beeps(String then) {
        try {
            audio.requestAudioFocus(focusReq);
            ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_MUSIC, 90);
            android.os.Handler h = new android.os.Handler(Looper.getMainLooper());
            for (int i = 0; i < 3; i++) h.postDelayed(() -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 140), i * 230L);
            h.postDelayed(() -> {
                tg.release();
                if ((then == null || then.isEmpty()) && !tts.isSpeaking()) audio.abandonAudioFocusRequest(focusReq);
            }, 900);
            if (then != null && !then.isEmpty()) h.postDelayed(() -> speak(then, true), 750);
        } catch (Exception e) {
            if (then != null && !then.isEmpty()) speak(then, true);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Sürüş uyarıları", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Ziro sürüş sırasında çalışırken görünen bildirim");
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, DriveService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_tracking)
                .setColor(0xFF19D3FF)
                .setContentTitle("Ziro Radar çalışıyor")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(0, "Durdur", stop)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    private void updateNotification(String text) {
        try {
            getSystemService(NotificationManager.class).notify(NOTIF_ID, buildNotification(text));
        } catch (Exception ignored) {}
    }

    @Override
    public void onDestroy() {
        if (lm != null) lm.removeUpdates(this);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (audio != null) audio.abandonAudioFocusRequest(focusReq);
        store.setStartedByCar(false);
        if (instance == this) {
            instance = null;
            route = null;
        }
        for (Listener l : listeners) l.onState(false);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
