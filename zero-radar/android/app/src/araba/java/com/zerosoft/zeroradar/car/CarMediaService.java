package com.zerosoft.zeroradar.car;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.media.MediaBrowserService;
import com.zerosoft.zeroradar.DriveService;
import com.zerosoft.zeroradar.R;
import com.zerosoft.zeroradar.ZiroEngine;
import java.util.ArrayList;
import java.util.List;

/**
 * Android Auto ekranı (medya türü). "Şarkı adı" yerine sıradaki kamerayı, kapak resmi yerine çizdiğimiz
 * yolu veririz. Ses çalmayız; sesli uyarıları DriveService verir, bu ekran kapalıyken de sürer.
 */
public final class CarMediaService extends MediaBrowserService implements DriveService.Listener {
    private static final String ROOT = "root", ROAD = "yol", ADD = "ekle", STATUS = "durum", CAMERA = "kamera:";
    private static final String ACTION_ADD = "kamera_ekle", ACTION_STOP = "bitir";
    private static final String ANDROID_AUTO = "com.google.android.projection.gearhead";
    private static final int IMAGE_PX = 480, MAX_ROWS = 6;
    private static final long TICK_MS = 1000, NOTICE_MS = 4000, LIST_MS = 5000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final CarPainter painter = new CarPainter();
    private final Runnable tick = this::refresh;
    private MediaSession session;
    private String notice, shown = "";
    private long noticeUntil, listAt;

    @Override public void onCreate() {
        super.onCreate();
        session = new MediaSession(this, "ZiroRadar");
        session.setCallback(new Controls());
        session.setActive(true);
        setSessionToken(session.getSessionToken());
        DriveService.addListener(this);
        refresh();
    }

    @Override public void onDestroy() {
        DriveService.removeListener(this);
        main.removeCallbacks(tick);
        session.release();
        super.onDestroy();
    }

    @Override public BrowserRoot onGetRoot(String pkg, int uid, Bundle hints) {
        // Konum ve kameraları yalnızca Android Auto görebilsin.
        return ANDROID_AUTO.equals(pkg) || getPackageName().equals(pkg) ? new BrowserRoot(ROOT, null) : null;
    }

    @Override public void onLoadChildren(String parent, Result<List<MediaItem>> result) {
        List<MediaItem> items = new ArrayList<>();
        if (ROOT.equals(parent)) {
            items.add(item(ROAD, "Yol", null, MediaItem.FLAG_BROWSABLE));
            items.add(item(ADD, "Kamera ekle", null, MediaItem.FLAG_BROWSABLE));
        } else if (ROAD.equals(parent)) {
            CarView v = DriveService.carView();
            items.add(item(STATUS, v.title(), v.subtitle(), MediaItem.FLAG_PLAYABLE));
            for (CarView.Item it : v.items.subList(0, Math.min(MAX_ROWS, v.items.size()))) {
                items.add(item(STATUS + it.point.id, CarView.label(it.point),
                        CarView.distanceText(it.distance) + (it == v.next ? " · önünde" : ""), MediaItem.FLAG_PLAYABLE));
            }
        } else if (ADD.equals(parent)) {
            for (Integer lim : CarDrive.LIMITS) {
                items.add(item(CAMERA + (lim == null ? "" : lim), lim == null ? "Limiti bilmiyorum" : ZiroEngine.withLik(lim) + " kamera",
                        "Bulunduğun yere ekler", MediaItem.FLAG_PLAYABLE));
            }
        }
        result.sendResult(items);
    }

    private static MediaItem item(String id, String title, String subtitle, int flag) {
        return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(subtitle).build(), flag);
    }

    /** Ekranı günceller; sürüş açıkken saniyede bir kendini yineler. */
    private void refresh() {
        main.removeCallbacks(tick);
        CarView v = DriveService.carView();
        long now = SystemClock.elapsedRealtime();
        if (notice != null && now >= noticeUntil) notice = null;
        String title = notice != null ? notice : v.title(), sub = v.subtitle();

        String state = v.running + "";
        String key = state + "|" + title + "|" + sub + "|" + picture(v);
        if (!key.equals(shown)) {
            if (!shown.startsWith(state + "|")) showState(v.running);
            shown = key;
            Bitmap image = Bitmap.createBitmap(IMAGE_PX, IMAGE_PX, Bitmap.Config.ARGB_8888);
            painter.draw(new Canvas(image), 0, 0, IMAGE_PX, IMAGE_PX, v);
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, sub)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, sub)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, image)
                    .build());
            if (now - listAt >= LIST_MS || !v.running) {
                listAt = now;
                notifyChildrenChanged(ROAD);
            }
        }
        if (v.running || notice != null) main.postDelayed(tick, TICK_MS);
    }

    /** Resimde görünen her şeyin özeti: değişmediyse yeniden çizip göndermeyiz. */
    private static String picture(CarView v) {
        StringBuilder b = new StringBuilder();
        for (CarView.Item it : v.items) b.append(Math.round(it.distance / 10)).append(',').append(Math.round(it.angle / 3)).append(';');
        return b.toString();
    }

    private void showState(boolean running) {
        // Direksiyondaki "duraklat" tuşu radarı yanlışlıkla kapatmasın diye PAUSE eylemi sunulmaz; bitirmek için ayrı düğme var.
        PlaybackState.Builder s = new PlaybackState.Builder()
                .setState(running ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN, running ? 1 : 0)
                .setActions((running ? 0 : PlaybackState.ACTION_PLAY) | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID);
        if (running) {
            s.addCustomAction(ACTION_ADD, "Buraya kamera ekle", R.drawable.ic_car_add);
            s.addCustomAction(ACTION_STOP, "Sürüşü bitir", R.drawable.ic_car_stop);
        }
        session.setPlaybackState(s.build());
    }

    private void say(String text) {
        notice = text;
        noticeUntil = SystemClock.elapsedRealtime() + NOTICE_MS;
        refresh();
    }

    private void startDrive() {
        String problem = CarDrive.start(this);
        if (problem != null) say(problem);
    }

    @Override public void onFix(ZiroEngine.Fix fix, Double heading, Double speed) { refresh(); }
    @Override public void onAlert(ZiroEngine.Alert alert) {}
    @Override public void onState(boolean running) { refresh(); }

    private final class Controls extends MediaSession.Callback {
        @Override public void onPlay() { startDrive(); }

        @Override public void onPlayFromMediaId(String id, Bundle extras) {
            if (id == null || !id.startsWith(CAMERA)) {
                startDrive();
                return;
            }
            String lim = id.substring(CAMERA.length());
            say(CarDrive.addCamera(CarMediaService.this, lim.isEmpty() ? null : Integer.valueOf(lim)));
        }

        @Override public void onCustomAction(String action, Bundle extras) {
            if (ACTION_ADD.equals(action)) say(CarDrive.addCamera(CarMediaService.this, null));
            else if (ACTION_STOP.equals(action)) DriveService.stop(CarMediaService.this);
        }
    }
}
