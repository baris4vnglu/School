package com.zerosoft.zeroradar.car;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;
import androidx.annotation.NonNull;
import androidx.car.app.AppManager;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.SurfaceCallback;
import androidx.car.app.SurfaceContainer;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.Template;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import com.zerosoft.zeroradar.DriveService;
import com.zerosoft.zeroradar.ZiroEngine;

/** Navigasyon türündeki Android Auto ekranı: haritanın yerine CarPainter'ın çizdiği yolu gösterir. */
public class ZiroCarScreen extends Screen implements DriveService.Listener, SurfaceCallback {
    private static final long FRAME_MS = 50;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final CarPainter painter = new CarPainter();
    private final Runnable frame = this::drawFrame;
    private Surface surface;
    private Rect area;

    public ZiroCarScreen(@NonNull CarContext ctx) {
        super(ctx);
        ctx.getCarService(AppManager.class).setSurfaceCallback(this);
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onStart(@NonNull LifecycleOwner owner) {
                DriveService.addListener(ZiroCarScreen.this);
                String problem = CarDrive.start(getCarContext());
                if (problem != null) toast(problem);
                drawFrame();
            }

            @Override public void onStop(@NonNull LifecycleOwner owner) {
                DriveService.removeListener(ZiroCarScreen.this);
                main.removeCallbacks(frame);
            }
        });
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        boolean running = DriveService.isRunning();
        ActionStrip.Builder strip = new ActionStrip.Builder();
        if (running) {
            strip.addAction(new Action.Builder().setTitle("+ Kamera")
                    .setOnClickListener(() -> getScreenManager().push(new AddCameraScreen(getCarContext()))).build());
        }
        strip.addAction(new Action.Builder().setTitle(running ? "Bitir" : "Başlat").setOnClickListener(() -> {
            if (DriveService.isRunning()) {
                DriveService.stop(getCarContext());
                return;
            }
            String problem = CarDrive.start(getCarContext());
            if (problem != null) toast(problem);
        }).build());
        return new NavigationTemplate.Builder().setActionStrip(strip.build()).build();
    }

    private void toast(String text) {
        CarToast.makeText(getCarContext(), text, CarToast.LENGTH_LONG).show();
    }

    // ---- Çizim alanı ----
    @Override public void onSurfaceAvailable(@NonNull SurfaceContainer c) {
        surface = c.getSurface();
        area = null;
        drawFrame();
    }

    @Override public void onVisibleAreaChanged(@NonNull Rect visible) {
        area = new Rect(visible);
        drawFrame();
    }

    @Override public void onSurfaceDestroyed(@NonNull SurfaceContainer c) {
        surface = null;
        main.removeCallbacks(frame);
    }

    private void drawFrame() {
        main.removeCallbacks(frame);
        if (surface == null || !surface.isValid()) return;
        try {
            Canvas c = surface.lockHardwareCanvas();
            try {
                Rect a = area != null && !area.isEmpty() ? area : new Rect(0, 0, c.getWidth(), c.getHeight());
                painter.draw(c, a.left, a.top, a.right, a.bottom, DriveService.carView());
            } finally {
                surface.unlockCanvasAndPost(c);
            }
        } catch (RuntimeException e) {
            Log.w("ZiroCar", "Kare çizilemedi", e);
        }
        if (DriveService.isRunning()) main.postDelayed(frame, FRAME_MS);
    }

    @Override public void onFix(ZiroEngine.Fix fix, Double heading, Double speed) {}

    @Override public void onAlert(ZiroEngine.Alert alert) {
        toast(alert.text.isEmpty() ? CarView.label(alert.point) + " · " + CarView.distanceText(alert.distance) : alert.text);
    }

    @Override public void onState(boolean running) {
        invalidate();
        drawFrame();
    }
}
