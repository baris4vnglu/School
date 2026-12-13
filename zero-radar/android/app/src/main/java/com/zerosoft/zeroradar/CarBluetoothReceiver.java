package com.zerosoft.zeroradar;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Telefon, seçilen araba Bluetooth cihazına bağlanınca sürüş servisini başlatır, bağlantı kopunca durdurur.
 * Uygulama kapalıyken de çalışır (Android bu yayını uygulamaya iletir).
 */
public class CarBluetoothReceiver extends BroadcastReceiver {
    private static final String TAG = "ZiroBT";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getAction();
        BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (dev == null || action == null) return;
        String addr;
        try {
            addr = dev.getAddress();
        } catch (SecurityException e) {
            return;
        }
        ZiroStore store = new ZiroStore(ctx);
        if (!store.autoStart() || !store.cars().contains(addr)) return;

        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            Log.i(TAG, "Araba bağlandı, Ziro başlıyor");
            if (!DriveService.isRunning()) {
                store.setStartedByCar(true);
                DriveService.start(ctx, true);
            }
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
            if (DriveService.isRunning() && store.startedByCar()) {
                Log.i(TAG, "Araba bağlantısı koptu, Ziro duruyor");
                DriveService.stop(ctx);
            }
        }
    }
}
