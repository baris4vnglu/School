package com.zerosoft.zeroradar.car;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarColor;
import androidx.car.app.model.CarLocation;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.Metadata;
import androidx.car.app.model.Place;
import androidx.car.app.model.PlaceListMapTemplate;
import androidx.car.app.model.PlaceMarker;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import com.zerosoft.zeroradar.DriveService;
import com.zerosoft.zeroradar.ZiroEngine;
import com.zerosoft.zeroradar.ZiroStore;
import java.util.ArrayList;
import java.util.List;

/**
 * Android Auto ana ekranı: haritada yakındaki kameralar, listede mesafeleri,
 * üstte "Başlat/Durdur" ve "Kamera ekle" butonları.
 * Sesli uyarıları bu ekran değil DriveService verir; bu ekran kapalıyken (Maps açıkken) de uyarılar sürer.
 */
public class ZiroCarScreen extends Screen implements DriveService.Listener {
    private static final int MAX_ITEMS = 6;
    private static final double RANGE_M = 5000;
    private static final long REFRESH_MS = 5000;
    private long lastRefresh;

    public ZiroCarScreen(@NonNull CarContext ctx) {
        super(ctx);
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override
            public void onStart(@NonNull LifecycleOwner owner) {
                DriveService.addListener(ZiroCarScreen.this);
                // Android Auto'da Ziro açıldıysa sürüşü de başlat.
                if (!DriveService.isRunning()) {
                    try {
                        DriveService.start(getCarContext(), false);
                    } catch (Exception e) {
                        CarToast.makeText(getCarContext(), "Telefonda Ziro'yu açıp sürüşü başlat", CarToast.LENGTH_LONG).show();
                    }
                }
            }

            @Override
            public void onStop(@NonNull LifecycleOwner owner) {
                DriveService.removeListener(ZiroCarScreen.this);
            }
        });
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        ZiroStore store = new ZiroStore(getCarContext());
        ZiroEngine.Fix fix = DriveService.lastFix();
        Double heading = DriveService.lastHeading();
        boolean running = DriveService.isRunning();

        ItemList.Builder list = new ItemList.Builder();
        if (fix == null) {
            list.setNoItemsMessage(running ? "Konum bekleniyor…" : "Sürüş kapalı. Başlat'a dokun.");
        } else {
            List<Item> items = new ArrayList<>();
            for (ZiroEngine.Point p : store.points()) {
                if (!ZiroEngine.alerts(p.type)) continue;
                double d = ZiroEngine.distance(fix.lat, fix.lng, p.lat, p.lng);
                if (d > RANGE_M) continue;
                boolean ahead = heading != null
                        && ZiroEngine.angleDiff(heading, ZiroEngine.bearing(fix.lat, fix.lng, p.lat, p.lng)) <= 60;
                items.add(new Item(p, d, ahead));
            }
            // Önce önümdekiler, sonra en yakınlar
            items.sort((a, b) -> a.ahead != b.ahead ? (a.ahead ? -1 : 1) : Double.compare(a.d, b.d));
            for (int i = 0; i < Math.min(MAX_ITEMS, items.size()); i++) list.addItem(row(items.get(i)));
            list.setNoItemsMessage("5 km içinde kayıtlı kamera yok. Yol açık!");
        }

        Action toggle = new Action.Builder()
                .setTitle(running ? "Durdur" : "Başlat")
                .setOnClickListener(() -> {
                    if (DriveService.isRunning()) DriveService.stop(getCarContext());
                    else DriveService.start(getCarContext(), false);
                    invalidate();
                })
                .build();
        Action add = new Action.Builder()
                .setTitle("+ Kamera")
                .setOnClickListener(() -> {
                    if (DriveService.lastFix() == null) {
                        CarToast.makeText(getCarContext(), "Konum yok, önce sürüşü başlat", CarToast.LENGTH_SHORT).show();
                        return;
                    }
                    getScreenManager().push(new AddCameraScreen(getCarContext()));
                })
                .build();

        return new PlaceListMapTemplate.Builder()
                .setTitle("Ziro Radar")
                .setHeaderAction(Action.APP_ICON)
                .setItemList(list.build())
                .setCurrentLocationEnabled(androidx.core.content.ContextCompat.checkSelfPermission(getCarContext(),
                        android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                .setActionStrip(new ActionStrip.Builder().addAction(add).addAction(toggle).build())
                .build();
    }

    private Row row(Item it) {
        ZiroEngine.Point p = it.p;
        String title = label(p);
        String dist = it.d >= 1000 ? String.format(java.util.Locale.US, "%.1f km", it.d / 1000) : Math.round(it.d / 10) * 10 + " m";
        PlaceMarker.Builder marker = new PlaceMarker.Builder().setColor("camera".equals(p.type) ? CarColor.RED : CarColor.YELLOW);
        if (p.limit != null) marker.setLabel(String.valueOf(p.limit));
        return new Row.Builder()
                .setTitle(title)
                .addText(dist + (it.ahead ? " · önünde" : ""))
                .setMetadata(new Metadata.Builder()
                        .setPlace(new Place.Builder(CarLocation.create(p.lat, p.lng)).setMarker(marker.build()).build())
                        .build())
                .build();
    }

    static String label(ZiroEngine.Point p) {
        switch (p.type) {
            case "camera": return p.limit != null ? ZiroEngine.withLik(p.limit) + " kamera" : "Hız kamerası";
            case "school": return "Okul bölgesi" + (p.limit != null ? " (" + p.limit + ")" : "");
            case "bump": return "Kasis";
            case "police": return "Çevirme noktası";
            case "danger": return p.name.isEmpty() ? "Tehlikeli yer" : p.name;
            default: return p.name.isEmpty() ? "Nokta" : p.name;
        }
    }

    private static class Item {
        final ZiroEngine.Point p; final double d; final boolean ahead;
        Item(ZiroEngine.Point p, double d, boolean ahead) { this.p = p; this.d = d; this.ahead = ahead; }
    }

    // ---- Servisten gelenler: ekranı en fazla 5 saniyede bir yenile (Android Auto sınırları) ----
    @Override
    public void onFix(ZiroEngine.Fix fix, Double heading, Double speed) {
        long now = System.currentTimeMillis();
        if (now - lastRefresh >= REFRESH_MS) {
            lastRefresh = now;
            invalidate();
        }
    }

    @Override
    public void onAlert(ZiroEngine.Alert alert) {
        String t = alert.text.isEmpty() ? label(alert.point) + " · " + Math.round(alert.distance / 50) * 50 + " m" : alert.text;
        CarToast.makeText(getCarContext(), t, CarToast.LENGTH_LONG).show();
    }

    @Override
    public void onState(boolean running) {
        invalidate();
    }
}
