package com.zerosoft.zeroradar.car;

import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.validation.HostValidator;

/**
 * Android Auto girişi. Araba ekranında "Ziro Radar" simgesi buradan gelir.
 * Not: gerçek arabada yalnızca Google Play'den (ör. dahili test) kurulunca görünür; "Bilinmeyen kaynaklar" ayarı bu türe yetmez.
 */
public class ZiroCarAppService extends CarAppService {
    @NonNull
    @Override
    public HostValidator createHostValidator() {
        // Konumu ve rotayı yalnızca Google'ın gerçek Android Auto'su görebilsin.
        return new HostValidator.Builder(getApplicationContext())
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build();
    }

    @NonNull
    @Override
    public Session onCreateSession() {
        return new Session() {
            @NonNull
            @Override
            public Screen onCreateScreen(@NonNull Intent intent) {
                return new ZiroCarScreen(getCarContext());
            }
        };
    }
}
