package com.zerosoft.zeroradar;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Sabah özetini ve sonraki binişlerde yeni haberleri parça parça okur. Kamera uyarısı araya girerse aynı haberin başından sürer. */
final class Reader {
    interface Listener { void onDigest(); }

    /** Gece yarısından sonra eve dönüş "yeni gün" sayılmasın. */
    static final int FIRST_HOUR = 5;
    private static final long RETRY_MS = 3000;
    private static final int MAX_RETRY = 200; // yaklaşık 10 dakika
    private static Reader one;

    static Reader get(Context c) {
        if (one == null) one = new Reader(c.getApplicationContext());
        return one;
    }

    final List<Listener> listeners = new CopyOnWriteArrayList<>();
    List<Ozet.Part> parts = new ArrayList<>();
    int index;
    /** İstendi, yükleniyor ya da okunuyor. */
    boolean active;

    private final Context ctx;
    private final ZiroStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaSession session;
    private int turn, retries;

    private Reader(Context c) {
        ctx = c;
        store = new ZiroStore(c);
    }

    /** Kısa molada (benzinlik, market) yeniden bağlanınca haberler tekrar sorulmasın. */
    static final long PAUSE_MS = 15 * 60_000;

    boolean dueToday() {
        return store.flag("digest", true) && LocalTime.now().getHour() >= FIRST_HOUR && !store.digestPlayed(LocalDate.now());
    }

    /** Araba bağlanınca ne okunur: günün ilk binişinde tam özet, sonra yalnızca yeni haberler; null: hiçbiri. */
    Ozet.Mode onBoard() {
        if (!store.flag("digest", true)) return null;
        if (dueToday()) return Ozet.Mode.FULL;
        long now = System.currentTimeMillis(), at = store.newsCheckedAt();
        return at > 0 && now - at >= 0 && now - at < PAUSE_MS ? null : Ozet.Mode.UPDATE;
    }

    /** Arabaya binince; okunacak bir şey yoksa false döner, çağıran kendi selamını verir. */
    boolean board(long delayMs) {
        Ozet.Mode m = onBoard();
        if (m == null) return false;
        store.newsCheckedAt(System.currentTimeMillis());
        start(delayMs, m);
        return true;
    }

    void start(long delayMs) { start(delayMs, Ozet.Mode.FULL); }

    void start(long delayMs, Ozet.Mode mode) {
        if (active) return;
        active = true;
        parts = new ArrayList<>();
        index = 0;
        int mine = ++turn;
        long at = android.os.SystemClock.uptimeMillis() + delayMs;
        changed();
        Kaynak.load(ctx, mode, list -> main.postAtTime(() -> {
            if (mine != turn) return;
            parts = list;
            retries = 0;
            if (LocalTime.now().getHour() >= FIRST_HOUR) store.digestPlayed(LocalDate.now(), true);
            openSession();
            read();
        }, Math.max(at, android.os.SystemClock.uptimeMillis())));
    }

    private void read() {
        int mine = ++turn;
        changed();
        Voice.get(ctx).say(parts.get(index).say, Voice.Rank.DIGEST, true, end -> {
            if (mine != turn) return;
            if (end == Voice.End.DONE) {
                retries = 0;
                skip(1);
            } else if (end == Voice.End.LOST || ++retries > MAX_RETRY) {
                stop();
            } else {
                main.postDelayed(() -> { if (mine == turn) read(); }, end == Voice.End.CUT ? 300 : RETRY_MS);
            }
        });
    }

    void skip(int by) {
        if (!active || parts.isEmpty()) return;
        Ozet.Part p = parts.get(Math.min(index, parts.size() - 1));
        // dinlenen ya da ileri atlanan haber bir daha okunmaz
        if (by > 0 && p.kind == Ozet.Kind.NEWS && p.detail.startsWith("Haber ")) store.heard(p.title, System.currentTimeMillis());
        if (index + by >= parts.size()) {
            stop();
            return;
        }
        index = Math.max(0, index + by);
        read();
    }

    void stop() {
        if (!active) return;
        active = false;
        turn++;
        Voice.get(ctx).cut(Voice.Rank.DIGEST);
        if (session != null) session.release();
        session = null;
        changed();
    }

    Ozet.Part part() { return active && index < parts.size() ? parts.get(index) : null; }

    /** Direksiyondaki ileri/geri tuşları özet okunurken haber atlasın. */
    private void openSession() {
        session = new MediaSession(ctx, "ZiroOzet");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() { skip(-1); }
            @Override public void onPause() { Reader.this.stop(); }
            @Override public void onStop() { Reader.this.stop(); }
        });
        session.setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 0)
                .setActions(PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP).build());
        session.setActive(true);
    }

    private void changed() {
        if (session != null && part() != null) {
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, part().title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, part().detail).build());
        }
        for (Listener l : listeners) l.onDigest();
    }
}
