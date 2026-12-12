package com.zerosoft.zeroradar.car;

import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.validation.HostValidator;

/**
 * Android Auto girişi. Araba ekranında "Ziro Radar" simgesi buradan gelir.
 * Not: Play Store dışından kurulan uygulamalar için Android Auto'da "Bilinmeyen kaynaklar" açık olmalı.
 */
public class ZiroCarAppService extends CarAppService {
    @NonNull
    @Override
    public HostValidator createHostValidator() {
        // Kişisel kurulum (APK) için her Android Auto sürümüne izin ver.
        // Google Play'e çıkarken resmi host listesiyle (HostValidator.Builder) değiştirilmeli.
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR;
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
