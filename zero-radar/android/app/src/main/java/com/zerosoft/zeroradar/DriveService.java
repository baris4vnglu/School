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
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import com.zerosoft.zeroradar.car.CarView;
import com.zerosoft.zeroradar.car.RouteTrack;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONObject;

/**
 * Sürüş servisi: GPS'i dinler, ZiroEngine ile uyarıya karar verir, yolculuğu deftere yazar.
 * Ön plan servisi olduğu için ekran kapalıyken ve Google Maps açıkken de çalışır.
 * Sesin tamamı Voice üzerinden çıkar.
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
        /** Yolculuk ya da park yeri kaydedildi. */
        default void onTrips() {}
        /** OBD adaptörünün durumu ya da okuması değişti. */
        default void onObd() {}
    }

    private static volatile DriveService instance;
    private static final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private static volatile ZiroEngine.Fix lastFix;
    private static volatile Double lastHeading, lastSpeed;
    private static volatile long lastFixAt;
    private static volatile RouteTrack route;
    private static final long FRESH_MS = 10_000;

    /** Android Auto ses hattı bağlantıdan birkaç saniye sonra açılır; erken konuşulursa duyulmaz. */
    static final long GREET_MS = 8_000, DIGEST_MS = 12_000;
    /** Bluetooth yolda bir an kopabilir: yolculuk hemen bitirilmez. */
    static final long LEAVE_MS = 60_000;
    private static final long LEAVE_MAX_MS = 10 * 60_000, RESUME_MS = 10 * 60_000, SAVE_MS = 20_000, CLOSE_MAX_MS = 15_000;
    private static final double DRIVING_MPS = 5, PARKED_MPS = 3, GOOD_M = 60;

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
        MAIN.post(() -> {
            DriveService s = instance;
            if (s != null) s.finish(s.parkedHere());
        });
    }

    static void carConnected() {
        DriveService s = instance;
        if (s == null) return;
        MAIN.removeCallbacks(s.leave);
        s.leaving = false;
        Reader.get(s).board(DIGEST_MS);
    }

    static void carDisconnected() {
        DriveService s = instance;
        if (s == null || s.leaving) return;
        Reader.get(s).stop();
        s.leaving = true;
        s.leftAt = SystemClock.elapsedRealtime();
        s.parkAt = s.good;
        MAIN.postDelayed(s.leave, LEAVE_MS);
    }

    /** Noktalar/ayarlar değişince çağrılır. */
    public static void reload() {
        DriveService s = instance;
        if (s != null) s.loadData();
    }

    /** OBD adaptörü seçilince/kaldırılınca, sürüş açıksa hemen bağlan. */
    static void restartObd() {
        DriveService s = instance;
        if (s != null) s.startObd();
    }

    private final ZiroEngine engine = new ZiroEngine();
    private List<ZiroEngine.Point> points = new ArrayList<>();
    private ZiroStore store;
    private LocationManager lm;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final Runnable leave = this::left;
    private Trip trip = new Trip();
    private Obd obd;
    private static volatile ObdCodec.Sample obdNow;
    private static volatile long obdAt;
    /** Bu yolculukta söylenen OBD uyarıları: sıcaklık, akü. */
    private boolean saidHot, saidVolt;
    private long savedAt, leftAt;
    private boolean leaving;
    /** Son güvenilir konum ve araba bağlantısı koptuğu andaki yeri */
    private double[] good, parkAt;

    @Override
    public void onCreate() {
        super.onCreate();
        store = new ZiroStore(this);
        Voice.get(this); // ses motoru ilk uyarıya hazır olsun
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            if (instance == this) stop(this);
            else stopSelf();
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
            openTrip();
            startObd();
            Garage.hidePark(this);
            boolean byCar = intent != null && intent.getBooleanExtra(EXTRA_BY_CAR, false);
            if (byCar && Reader.get(this).board(DIGEST_MS)) {
                // özet ya da yeni haberler zaten selamlıyor
            } else {
                MAIN.postDelayed(() -> { if (instance == this) speak("Ziro hazır. İyi yolculuklar.", false); }, byCar ? GREET_MS : 0);
            }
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

    // ---- OBD ----

    private void startObd() {
        stopObd();
        saidHot = saidVolt = false;
        String a = store.obd();
        if (a == null) return;
        obd = new Obd(this, a, new Obd.Listener() {
            @Override public void onSample(ObdCodec.Sample s) { obdSample(s); }
            @Override public void onCodes(boolean mil, List<String> codes) { obdCodes(mil, codes); }
            @Override public void onState(String st, String msg) { for (Listener l : listeners) l.onObd(); }
        });
        obd.start();
    }

    private void stopObd() {
        if (obd != null) obd.stop();
        obd = null;
        obdNow = null;
    }

    /** OBD hızı son 2,5 saniyede geldiyse GPS hızı yerine o kullanılır (tünelde, yavaş giderken daha doğru). */
    static Double obdSpeed() {
        ObdCodec.Sample s = obdNow;
        return s != null && s.kmh != null && SystemClock.elapsedRealtime() - obdAt < 2500 ? s.kmh / 3.6 : null;
    }

    private void obdSample(ObdCodec.Sample s) {
        if (instance != this) return;
        obdNow = s;
        obdAt = SystemClock.elapsedRealtime();
        if (!leaving) trip.stats.obd(s);
        if (s.coolant != null && s.coolant >= 112 && !saidHot) {
            saidHot = true;
            speak("Dikkat, motor sıcaklığı yüksek: " + Math.round(s.coolant) + " derece. Güvenli bir yerde durup motor suyunu kontrol ettir.", true);
        }
        // Hibritte 12 voltluk akü araç hazırken (READY) şarj edilir; giderken 12 voltun altı zayıf aküdür.
        if (s.volt != null && s.volt < 12.0 && s.kmh != null && s.kmh > 5 && !saidVolt) {
            saidVolt = true;
            speak("12 voltluk akü gerilimi düşük: " + String.format(new java.util.Locale("tr", "TR"), "%.1f", s.volt)
                    + " volt. Aküyü kontrol ettir.", false);
        }
        for (Listener l : listeners) l.onObd();
    }

    private void obdCodes(boolean mil, List<String> codes) {
        for (Listener l : listeners) l.onObd();
        if (instance != this || codes.isEmpty() && !mil) return;
        String key = java.time.LocalDate.now() + ":" + String.join(",", codes) + (mil ? "!" : "");
        if (key.equals(store.codesSaid())) return; // bugün zaten söylendi
        store.codesSaid(key);
        StringBuilder b = new StringBuilder(mil ? "Dikkat, motor arıza lambası yanıyor. " : "Araçta kayıtlı arıza kodu var. ");
        for (int i = 0; i < Math.min(3, codes.size()); i++) {
            String c = codes.get(i);
            b.append(spell(c)).append(": ").append(Ariza.explain(c)).append(". ");
        }
        if (codes.size() > 3) b.append("Toplam ").append(codes.size()).append(" kod var. ");
        b.append("Ayrıntısı Ziro ayarlarında, OBD bölümünde.");
        MAIN.postDelayed(() -> { if (instance == this) speak(b.toString(), false); }, GREET_MS + 20_000);
    }

    /** P0420 -> "P 0 4 2 0": kod tek tek okunsun. */
    static String spell(String code) { return String.join(" ", code.split("")); }

    @Override
    public void onLocationChanged(Location loc) {
        Double exact = obdSpeed();
        ZiroEngine.Fix fix = new ZiroEngine.Fix(loc.getLatitude(), loc.getLongitude(),
                exact != null ? exact : loc.hasSpeed() ? (double) loc.getSpeed() : null,
                loc.hasBearing() ? (double) loc.getBearing() : null,
                loc.getTime() > 0 ? loc.getTime() : System.currentTimeMillis());
        List<ZiroEngine.Alert> alerts = engine.update(fix, points);
        for (ZiroEngine.Alert a : alerts) {
            if ("chime".equals(a.kind)) Voice.get(this).chime();
            else if ("beep".equals(a.kind)) Voice.get(this).beeps(a.text);
            else speak(a.text, true);
            updateNotification(a.text.isEmpty() ? "Kamera " + Math.round(a.distance / 50) * 50 + " m" : a.text);
        }
        lastHeading = engine.heading;
        lastSpeed = engine.speed;
        lastFixAt = SystemClock.elapsedRealtime();
        lastFix = fix;
        log(loc, fix);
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

    private void speak(String text, boolean alert) {
        Voice.get(this).say(text, alert ? Voice.Rank.ALERT : Voice.Rank.INFO, alert, null);
    }

    // ---- Yolculuk ----

    /** Telefon uygulamayı yolda kapattıysa yarım kalan yolculuk sürdürülür ya da deftere yazılır. */
    private void openTrip() {
        leaving = false;
        good = null;
        savedAt = 0;
        trip = new Trip();
        Trip old = store.openTrip();
        if (old == null) return;
        if (System.currentTimeMillis() - old.end < RESUME_MS) trip = old;
        else Garage.close(this, old, null, DriveService::tellTrips);
    }

    private void log(Location loc, ZiroEngine.Fix fix) {
        double accuracy = loc.hasAccuracy() ? loc.getAccuracy() : 0;
        if (accuracy <= GOOD_M) good = new double[] {fix.lat, fix.lng};
        if (leaving) return; // arabadan inip yürüyor olabilir
        trip.add(fix.lat, fix.lng, lastSpeed == null ? 0 : lastSpeed, accuracy, fix.time);
        long now = SystemClock.elapsedRealtime();
        if (savedAt == 0 || now - savedAt > SAVE_MS) {
            savedAt = now;
            store.openTrip(trip);
        }
    }

    /** Bağlantı koptuktan bir dakika sonra: hâlâ hızlı gidiliyorsa yalnızca Bluetooth kopmuştur, yolculuk sürer. */
    private void left() {
        if (instance != this || !leaving) return;
        ZiroEngine.Fix fix = freshFix();
        if (fix != null && lastSpeed != null && lastSpeed > DRIVING_MPS && SystemClock.elapsedRealtime() - leftAt < LEAVE_MAX_MS) {
            trip.add(fix.lat, fix.lng, lastSpeed, 0, fix.time);
            parkAt = good;
            MAIN.postDelayed(leave, LEAVE_MS);
            return;
        }
        // Araba hiç kıpırdamadıysa eski park kaydı doğrudur.
        JSONObject old = store.park();
        boolean same = !trip.worthSaving() && old != null && parkAt != null
                && ZiroEngine.distance(old.optDouble("lat"), old.optDouble("lng"), parkAt[0], parkAt[1]) < 100;
        finish(same ? null : parkAt);
    }

    /** Elle durdurulunca: yolculuk yapıldıysa ve araç duruyorsa burası park yeridir. */
    private double[] parkedHere() {
        if (leaving) return parkAt;
        return trip.worthSaving() && (lastSpeed == null || lastSpeed < PARKED_MPS) ? good : null;
    }

    /** Sürüşü bitirir. Sokak adı internetten gelene kadar servis kısa süre açık kalır. */
    private void finish(double[] park) {
        if (instance != this) return;
        end(park, () -> { if (instance != this) stopSelf(); });
        MAIN.postDelayed(() -> { if (instance != this) stopSelf(); }, CLOSE_MAX_MS);
    }

    private void end(double[] park, Runnable done) {
        instance = null;
        route = null;
        MAIN.removeCallbacks(leave);
        if (lm != null) lm.removeUpdates(this);
        Reader.get(this).stop();
        stopObd();
        Voice.get(this).cut(Voice.Rank.INFO);
        updateNotification("Yolculuk kaydediliyor");
        store.openTrip(null);
        Garage.close(this, trip, park, () -> {
            tellTrips();
            done.run();
        });
        tellTrips();
        for (Listener l : listeners) l.onState(false);
    }

    private static void tellTrips() {
        for (Listener l : listeners) l.onTrips();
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
        if (instance == this) end(parkedHere(), () -> {});
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
