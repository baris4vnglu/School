package com.zerosoft.zeroradar.car;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
import androidx.car.app.model.CarColor;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.DateTimeWithZone;
import androidx.car.app.model.Distance;
import androidx.car.app.model.Template;
import androidx.car.app.navigation.NavigationManager;
import androidx.car.app.navigation.NavigationManagerCallback;
import androidx.car.app.navigation.model.Destination;
import androidx.car.app.navigation.model.Maneuver;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.car.app.navigation.model.RoutingInfo;
import androidx.car.app.navigation.model.Step;
import androidx.car.app.navigation.model.TravelEstimate;
import androidx.car.app.navigation.model.Trip;
import androidx.core.graphics.drawable.IconCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import com.zerosoft.zeroradar.DriveService;
import com.zerosoft.zeroradar.R;
import com.zerosoft.zeroradar.ZiroEngine;
import java.util.TimeZone;

/**
 * Navigasyon türündeki Android Auto ekranı: harita kenardan kenara bizim, dönüş kartı ve varış süresi
 * Android Auto'nun kendi kartlarıdır (Google Maps'teki gibi).
 */
public class ZiroCarScreen extends Screen implements DriveService.Listener, SurfaceCallback {
    private static final long FRAME_MS = 50, INFO_MS = 1000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final MapPainter painter;
    private final NavigationManager navigation;
    private final Runnable frame = this::drawFrame;
    private Surface surface;
    private Rect area;
    private int width, height;
    private long infoAt;
    private boolean navigating;
    private int iconType = -1;
    private CarIcon icon;

    public ZiroCarScreen(@NonNull CarContext ctx) {
        super(ctx);
        painter = new MapPainter(CarMap.store(ctx), this::drawFrame);
        navigation = ctx.getCarService(NavigationManager.class);
        navigation.setNavigationManagerCallback(new NavigationManagerCallback() {
            // Başka bir navigasyon uygulaması başladı ya da araba durdurdu.
            @Override public void onStopNavigation() {
                navigating = false;
                DriveService.closeRoute();
                invalidate();
            }
        });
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

            @Override public void onDestroy(@NonNull LifecycleOwner owner) {
                if (navigating) navigation.navigationEnded();
                navigation.clearNavigationManagerCallback();
            }
        });
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        CarView v = DriveService.carView();
        boolean running = v.running;
        ActionStrip.Builder strip = new ActionStrip.Builder();
        if (running) {
            strip.addAction(new Action.Builder().setTitle("+ Kamera")
                    .setOnClickListener(() -> getScreenManager().push(new AddCameraScreen(getCarContext()))).build());
        }
        if (v.route != null) {
            strip.addAction(new Action.Builder().setTitle("Rotayı bitir").setOnClickListener(() -> {
                DriveService.closeRoute();
                refreshInfo();
            }).build());
        } else {
            strip.addAction(new Action.Builder().setTitle(running ? "Bitir" : "Başlat").setOnClickListener(() -> {
                if (DriveService.isRunning()) {
                    DriveService.stop(getCarContext());
                    return;
                }
                String problem = CarDrive.start(getCarContext());
                if (problem != null) toast(problem);
            }).build());
        }
        NavigationTemplate.Builder t = new NavigationTemplate.Builder().setActionStrip(strip.build());
        if (getCarContext().getCarAppApiLevel() >= 2) {
            t.setMapActionStrip(new ActionStrip.Builder()
                    .addAction(zoom(R.drawable.ic_car_zoom_in, 1.35)).addAction(zoom(R.drawable.ic_car_zoom_out, 1 / 1.35)).build());
        }
        if (v.route != null) {
            t.setNavigationInfo(new RoutingInfo.Builder().setCurrentStep(step(v), distance(v.turnM)).build())
                    .setDestinationTravelEstimate(estimate(v.leftM, v.leftS, v.route.load()));
        }
        return t.build();
    }

    private Action zoom(int image, double factor) {
        return new Action.Builder()
                .setIcon(new CarIcon.Builder(IconCompat.createWithResource(getCarContext(), image)).build())
                .setOnClickListener(() -> {
                    painter.zoomBy(factor);
                    drawFrame();
                }).build();
    }

    private Step step(CarView v) {
        int type = v.turn == null ? 4 : v.turn.type;
        if (type != iconType) {
            iconType = type;
            icon = new CarIcon.Builder(IconCompat.createWithBitmap(TurnIcon.bitmap(type, 128))).build();
        }
        // Tür bilinmiyor denir: Android Auto kendi okunu seçmesin, bizim okumuz görünsün.
        Step.Builder s = new Step.Builder(v.turnText()).setManeuver(new Maneuver.Builder(Maneuver.TYPE_UNKNOWN).setIcon(icon).build());
        if (v.turn != null && !v.turn.street.isEmpty()) s.setRoad(v.turn.street);
        return s.build();
    }

    static Distance distance(double m) {
        return m >= 1000 ? Distance.create(Math.round(m / 100) / 10.0, Distance.UNIT_KILOMETERS_P1)
                : Distance.create(Math.max(0, Math.round(m / 10) * 10), Distance.UNIT_METERS);
    }

    private static TravelEstimate estimate(double meters, double seconds, int load) {
        long sec = Math.max(0, Math.round(seconds));
        return new TravelEstimate.Builder(distance(meters),
                DateTimeWithZone.create(System.currentTimeMillis() + sec * 1000, TimeZone.getDefault()))
                .setRemainingTimeSeconds(sec)
                .setRemainingTimeColor(load == 0 ? CarColor.GREEN : load == 1 ? CarColor.YELLOW : CarColor.RED)
                .build();
    }

    /** Dönüş kartını ve gösterge panelini günceller. */
    private void refreshInfo() {
        infoAt = SystemClock.elapsedRealtime();
        CarView v = DriveService.carView();
        if (v.route != null) {
            if (!navigating) navigation.navigationStarted();
            navigating = true;
            navigation.updateTrip(new Trip.Builder()
                    .addStep(step(v), estimate(v.turnM, v.leftM > 0 ? v.leftS * v.turnM / v.leftM : 0, 0))
                    .addDestination(new Destination.Builder().setName(v.route.name.isEmpty() ? "Hedef" : v.route.name).build(),
                            estimate(v.leftM, v.leftS, v.route.load()))
                    .build());
        } else if (navigating) {
            navigating = false;
            navigation.navigationEnded();
        }
        invalidate();
    }

    private void toast(String text) {
        CarToast.makeText(getCarContext(), text, CarToast.LENGTH_LONG).show();
    }

    // ---- Çizim alanı ----
    @Override public void onSurfaceAvailable(@NonNull SurfaceContainer c) {
        surface = c.getSurface();
        width = c.getWidth();
        height = c.getHeight();
        area = null;
        drawFrame();
    }

    @Override public void onVisibleAreaChanged(@NonNull Rect visible) {
        area = new Rect(visible);
        drawFrame();
    }

    @Override public void onScale(float focusX, float focusY, float factor) {
        if (factor <= 0) return; // çift dokunma
        painter.zoomBy(factor);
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
                RectF safe = area != null && !area.isEmpty() ? new RectF(area) : new RectF(0, 0, width, height);
                painter.draw(c, width, height, safe, DriveService.carView(), getCarContext().isDarkMode(), false);
            } finally {
                surface.unlockCanvasAndPost(c);
            }
        } catch (RuntimeException e) {
            Log.w("ZiroCar", "Kare çizilemedi", e);
        }
        if (DriveService.isRunning()) main.postDelayed(frame, FRAME_MS);
    }

    @Override public void onFix(ZiroEngine.Fix fix, Double heading, Double speed) {
        if ((navigating || DriveService.route() != null) && SystemClock.elapsedRealtime() - infoAt >= INFO_MS - 100) refreshInfo();
    }

    @Override public void onAlert(ZiroEngine.Alert alert) {
        toast(alert.text.isEmpty() ? CarView.label(alert.point) + " · " + CarView.distanceText(alert.distance) : alert.text);
    }

    @Override public void onState(boolean running) {
        refreshInfo();
        drawFrame();
    }
}
