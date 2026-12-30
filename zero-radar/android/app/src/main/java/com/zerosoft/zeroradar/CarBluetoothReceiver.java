package com.zerosoft.zeroradar;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

/**
 * Telefon, seçilen araba Bluetooth cihazına bağlanınca sürüş servisini başlatır, bağlantı kopunca bitirir.
 * Uygulama kapalıyken de çalışır (Android bu yayını uygulamaya iletir).
 */
public class CarBluetoothReceiver extends BroadcastReceiver {
    private static final String TAG = "ZiroBT", CHANNEL = "ziro_sorun";
    private static final int NOTIF_ID = 4344;

    @Override
    @SuppressWarnings("deprecation") // yenisi yalnızca Android 13+
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getAction();
        BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (dev == null || action == null) return;
        ZiroStore store = new ZiroStore(ctx);
        if (!store.autoStart() || !store.cars().contains(dev.getAddress())) return;

        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            if (DriveService.isRunning()) DriveService.carConnected();
            else start(ctx);
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
            DriveService.carDisconnected();
        }
    }

    private static void start(Context ctx) {
        // Ekran kapalıyken konum ancak "Her zaman" izniyle alınır; yoksa Android servisi başlatmaz.
        boolean ok = granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
                && (Build.VERSION.SDK_INT < 29 || MainActivity.visible || granted(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION));
        if (ok) {
            try {
                DriveService.start(ctx, true);
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "Servis başlatılamadı", e);
            }
        }
        tell(ctx, ok ? "Açmak için dokun, sonra Sürüşü başlat'a bas." : "Konum izni \"Her zaman izin ver\" olmalı. Ayarlamak için dokun.");
    }

    private static boolean granted(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static void tell(Context ctx, String text) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Başlatma sorunları", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(NOTIF_ID, new Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_tracking)
                .setContentTitle("Ziro arabada başlayamadı").setContentText(text).setAutoCancel(true).setContentIntent(open).build());
    }
}
