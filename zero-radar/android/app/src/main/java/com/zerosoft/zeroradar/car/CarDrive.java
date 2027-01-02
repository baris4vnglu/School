package com.zerosoft.zeroradar.car;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import androidx.core.content.ContextCompat;
import com.zerosoft.zeroradar.DriveService;
import com.zerosoft.zeroradar.MainActivity;
import com.zerosoft.zeroradar.ZiroEngine;
import com.zerosoft.zeroradar.ZiroStore;
import org.json.JSONObject;

/** Araba ekranından yapılan işler: sürüşü başlatma ve bulunulan yere kamera ekleme. Kullanıcıya gösterilecek mesajı döner. */
public final class CarDrive {
    public static final Integer[] LIMITS = { 50, 65, 75, 100, null };

    private CarDrive() {}

    /** @return sorun varsa ne yapılması gerektiği, başladıysa null */
    public static String start(Context ctx) {
        if (DriveService.isRunning()) return null;
        if (!granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) return "Telefonda Ziro'yu aç, konum iznini ver";
        // Uygulama telefonda açık değilken Android ancak "Her zaman" izniyle konum servisi başlattırır.
        if (Build.VERSION.SDK_INT >= 29 && !MainActivity.visible
                && !granted(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            return "Telefonda Ziro'yu açıp Başlat'a bas";
        }
        try {
            DriveService.start(ctx, false);
            return null;
        } catch (Exception e) {
            Log.w("ZiroCar", "Sürüş başlatılamadı", e);
            return "Telefonda Ziro'yu açıp Başlat'a bas";
        }
    }

    public static String addCamera(Context ctx, Integer limit) {
        ZiroEngine.Fix fix = DriveService.freshFix();
        if (fix == null) return "Konum yok, önce sürüşü başlat";
        try {
            Double h = DriveService.lastHeading();
            JSONObject p = new JSONObject();
            p.put("id", "car-" + System.currentTimeMillis());
            p.put("type", "camera");
            p.put("lat", fix.lat);
            p.put("lng", fix.lng);
            p.put("limit", limit == null ? JSONObject.NULL : limit);
            p.put("dir", h == null ? JSONObject.NULL : (double) Math.round(h));
            p.put("name", "");
            p.put("createdAt", System.currentTimeMillis());
            new ZiroStore(ctx).addPendingPoint(p);
            DriveService.reload();
            return (limit == null ? "Kamera" : ZiroEngine.withLik(limit) + " kamera") + " eklendi";
        } catch (Exception e) {
            Log.w("ZiroCar", "Kamera eklenemedi", e);
            return "Kamera eklenemedi";
        }
    }

    private static boolean granted(Context ctx, String perm) {
        return ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED;
    }
}
