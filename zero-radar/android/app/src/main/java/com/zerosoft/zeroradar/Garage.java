package com.zerosoft.zeroradar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import org.json.JSONObject;

/** Yolculuk defteri ve "araba nerede". */
final class Garage {
    private static final String CHANNEL = "ziro_park";
    private static final int PARK_NOTIF = 4343;
    private static final Locale TR = new Locale("tr", "TR");
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    private Garage() {}

    /**
     * Yolculuğu deftere yazar; park noktası varsa kaydedip bildirir. Kayıt hemen yapılır,
     * sokak adları (internet ister) sonradan eklenir.
     */
    static void close(Context context, Trip trip, double[] park, Runnable done) {
        Context c = context.getApplicationContext();
        ZiroStore store = new ZiroStore(c);
        boolean save = trip != null && trip.worthSaving();
        long id = save ? trip.start : 0;
        try {
            if (save) {
                store.addTrip(trip.json(store.decimal("consumption", 4.7), store.decimal("fuelPrice", 69.12)));
                store.saveTrack(id, trip.stats.track);
                notifyTrip(c, trip);
            }
            if (park != null) {
                store.setPark(new JSONObject().put("lat", park[0]).put("lng", park[1]).put("time", System.currentTimeMillis()));
                notifyPark(c, store.park());
            }
        } catch (JSONException e) {
            Log.w("ZiroGarage", "Yolculuk yazılamadı", e);
        }
        WORK.execute(() -> {
            try {
                String to = park != null ? address(c, park) : save ? address(c, trip.to) : null;
                if (save) store.nameTrip(id, address(c, trip.from), to);
                if (park != null && to != null) {
                    JSONObject p = store.park();
                    if (p != null) {
                        store.setPark(p.put("name", to));
                        notifyPark(c, p);
                    }
                }
            } catch (JSONException e) {
                Log.w("ZiroGarage", "Adres yazılamadı", e);
            }
            if (done != null) new Handler(Looper.getMainLooper()).post(done);
        });
    }

    @SuppressWarnings("deprecation") // yenisi yalnızca Android 13+
    private static String address(Context c, double[] at) {
        if (at == null || !Geocoder.isPresent()) return null;
        try {
            List<Address> l = new Geocoder(c, TR).getFromLocation(at[0], at[1], 1);
            if (l == null || l.isEmpty()) return null;
            Address a = l.get(0);
            String street = a.getThoroughfare(), area = a.getSubLocality() != null ? a.getSubLocality() : a.getLocality();
            if (street != null && a.getSubThoroughfare() != null) street += " " + a.getSubThoroughfare();
            if (street != null && area != null) return street + ", " + area;
            if (street != null || area != null) return street != null ? street : area;
            return a.getMaxAddressLineIndex() >= 0 ? a.getAddressLine(0) : null;
        } catch (Exception e) {
            return null;
        }
    }

    static String mapLink(JSONObject p) {
        return "https://www.google.com/maps/search/?api=1&query=" + p.optDouble("lat") + "," + p.optDouble("lng");
    }

    static String shareText(JSONObject p) {
        String name = p.optString("name"), time = new SimpleDateFormat("d MMMM HH:mm", TR).format(new Date(p.optLong("time")));
        return "🚗 Araba burada" + (name.isEmpty() ? "" : ": " + name) + " (" + time + ")\n" + mapLink(p);
    }

    static Intent walkTo(JSONObject p) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=walking&destination="
                + p.optDouble("lat") + "," + p.optDouble("lng"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** WhatsApp kuruluysa onu, değilse paylaşım menüsünü açar. Kime gideceğini ve göndermeyi kullanıcı seçer. */
    static Intent share(Context c, JSONObject p) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText(p));
        for (String app : new String[] {"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                c.getPackageManager().getPackageInfo(app, 0);
                return send.setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        return Intent.createChooser(send, "Park yerini paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private static void notifyPark(Context c, JSONObject p) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Araba nerede", NotificationManager.IMPORTANCE_DEFAULT));
        String name = p.optString("name"), time = new SimpleDateFormat("HH:mm", TR).format(new Date(p.optLong("time")));
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent walk = PendingIntent.getActivity(c, 11, walkTo(p), flags);
        try {
            nm.notify(PARK_NOTIF, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_tracking).setColor(0xFF00623B)
                    .setContentTitle(name.isEmpty() ? "Araba park edildi" : "Araba burada: " + name)
                    .setContentText("Saat " + time + ". Yol tarifi için dokun.")
                    .setOnlyAlertOnce(true).setContentIntent(walk)
                    .addAction(new Notification.Action.Builder(null, "Yol tarifi", walk).build())
                    .addAction(new Notification.Action.Builder(null, "Paylaş", PendingIntent.getActivity(c, 12, share(c, p), flags)).build())
                    .build());
        } catch (SecurityException ignored) { // bildirim izni yok; uygulamada yine görünür
        }
    }

    private static final String TRIP_CHANNEL = "ziro_trip";
    private static final int TRIP_NOTIF = 4345;

    /** Yolculuk bitince kısa özet: puan, elektrikli gidiş ve ilk öneri. */
    private static void notifyTrip(Context c, Trip t) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(TRIP_CHANNEL, "Yolculuk özeti", NotificationManager.IMPORTANCE_LOW));
        double km = t.meters / 1000;
        List<String> tips = Oneri.tips(t.stats, km);
        PendingIntent open = PendingIntent.getActivity(c, 13, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            nm.notify(TRIP_NOTIF, new Notification.Builder(c, TRIP_CHANNEL).setSmallIcon(R.drawable.ic_tracking).setColor(0xFF19D3FF)
                    .setContentTitle("Yolculuk: " + Oneri.summary(t.stats, km, t.movingMs))
                    .setContentText(tips.isEmpty() ? "Ayrıntılar Defter'de" : tips.get(0))
                    .setStyle(new Notification.BigTextStyle().bigText(tips.isEmpty() ? "Ayrıntılar Defter'de" : String.join("\n\n", tips)))
                    .setContentIntent(open).setAutoCancel(true).build());
        } catch (SecurityException ignored) {
        }
    }

    static void hidePark(Context c) { c.getSystemService(NotificationManager.class).cancel(PARK_NOTIF); }
}
