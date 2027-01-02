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
import com.zerosoft.zeroradar.ZiroEngine;

/** Araba ekranından tek dokunuşla bulunduğun yere kamera ekleme. Gittiğin yön kameranın yönü olarak kaydedilir. */
public class AddCameraScreen extends Screen {
    public AddCameraScreen(@NonNull CarContext ctx) {
        super(ctx);
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        ItemList.Builder list = new ItemList.Builder();
        for (Integer lim : CarDrive.LIMITS) {
            list.addItem(new Row.Builder()
                    .setTitle(lim != null ? ZiroEngine.withLik(lim) + " kamera" : "Limiti bilmiyorum")
                    .setOnClickListener(() -> {
                        CarToast.makeText(getCarContext(), CarDrive.addCamera(getCarContext(), lim), CarToast.LENGTH_SHORT).show();
                        getScreenManager().pop();
                    })
                    .build());
        }
        return new ListTemplate.Builder().setTitle("Buraya kamera ekle").setHeaderAction(Action.BACK).setSingleList(list.build()).build();
    }
}
