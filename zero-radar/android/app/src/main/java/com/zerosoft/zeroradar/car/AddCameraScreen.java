package com.zerosoft.zeroradar.car;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import com.zerosoft.zeroradar.DriveService;
import com.zerosoft.zeroradar.ZiroEngine;
import com.zerosoft.zeroradar.ZiroStore;
import org.json.JSONObject;

/** Araba ekranından tek dokunuşla bulunduğun yere kamera ekleme. Gittiğin yön kameranın yönü olarak kaydedilir. */
public class AddCameraScreen extends Screen {
    private static final Integer[] LIMITS = { 50, 65, 75, 100, null };

    public AddCameraScreen(@NonNull CarContext ctx) {
        super(ctx);
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        ItemList.Builder list = new ItemList.Builder();
        for (Integer lim : LIMITS) {
            list.addItem(new Row.Builder()
                    .setTitle(lim != null ? ZiroEngine.withLik(lim) + " kamera" : "Limit bilmiyorum")
                    .setOnClickListener(() -> add(lim))
                    .build());
        }
        return new ListTemplate.Builder()
                .setTitle("Buraya kamera ekle")
                .setHeaderAction(Action.BACK)
                .setSingleList(list.build())
                .build();
    }

    private void add(Integer limit) {
        ZiroEngine.Fix fix = DriveService.lastFix();
        if (fix == null) {
            CarToast.makeText(getCarContext(), "Konum yok", CarToast.LENGTH_SHORT).show();
            getScreenManager().pop();
            return;
        }
        try {
            JSONObject p = new JSONObject();
            p.put("id", "car-" + System.currentTimeMillis());
            p.put("type", "camera");
            p.put("lat", fix.lat);
            p.put("lng", fix.lng);
            p.put("limit", limit == null ? JSONObject.NULL : limit);
            Double h = DriveService.lastHeading();
            p.put("dir", h == null ? JSONObject.NULL : (double) Math.round(h));
            p.put("name", "");
            p.put("createdAt", System.currentTimeMillis());
            new ZiroStore(getCarContext()).addPendingPoint(p);
            DriveService.reload();
            CarToast.makeText(getCarContext(), "Kamera eklendi", CarToast.LENGTH_SHORT).show();
        } catch (Exception e) {
            CarToast.makeText(getCarContext(), "Eklenemedi", CarToast.LENGTH_SHORT).show();
        }
        getScreenManager().pop();
    }
}
