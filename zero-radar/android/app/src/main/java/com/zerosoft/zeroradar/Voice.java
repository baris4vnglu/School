package com.zerosoft.zeroradar;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Locale;

/**
 * Ziro'nun tek sesi: kamera uyarıları, sesli cevaplar ve sabah özeti aynı sıradan geçer.
 * Kamera uyarısı her şeyi keser. Konuşurken müzik durur (ya da kısılır), ses yükseltilir.
 * Ana iş parçacığında çalışır.
 */
final class Voice {
    enum Rank { DIGEST, INFO, ALERT }

    /** CUT: araya daha önemli bir ses girdi. BUSY: telefon görüşmesi gibi. LOST: kullanıcı başka bir ses açtı. */
    enum End { DONE, CUT, BUSY, LOST }

    interface Done { void on(End end); }

    private static final class Item {
        final String text;
        final Rank rank;
        final Done done;
        Item(String text, Rank rank, Done done) { this.text = text; this.rank = rank; this.done = done; }
        void end(End e) { if (done != null) done.on(e); }
    }

    /** Ayarlardaki "Normal / Yüksek / Çok yüksek" (binde bir desibel) */
    static final int[] BOOST_MB = {0, 900, 1500};
    private static Voice one;

    static Voice get(Context c) {
        if (one == null) one = new Voice(c.getApplicationContext());
        return one;
    }

    private final Context ctx;
    private final ZiroStore store;
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Deque<Item> queue = new ArrayDeque<>();
    private final Runnable stuck = () -> finish(End.DONE);
    private final int sessionId;
    private final AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private TextToSpeech tts;
    private LoudnessEnhancer louder;
    private AudioFocusRequest focus;
    private boolean ready, failed, beeping, retried, listening;
    private Item now;
    private int turn;

    private Voice(Context c) {
        ctx = c;
        store = new ZiroStore(c);
        audio = c.getSystemService(AudioManager.class);
        sessionId = audio.generateAudioSessionId();
        open();
    }

    private void open() {
        ready = false;
        tts = new TextToSpeech(ctx, status -> main.post(() -> {
            failed = status != TextToSpeech.SUCCESS;
            if (failed) {
                dropAll();
                return;
            }
            int lang = tts.setLanguage(new Locale("tr", "TR"));
            if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) Log.w("ZiroVoice", "Türkçe ses yok");
            tts.setAudioAttributes(attrs);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { main.post(() -> heard(id)); }
                @Override public void onError(String id) { main.post(() -> heard(id)); }
            });
            ready = true;
            next();
        }));
    }

    /** Mikrofon açıkken özet susar, yoksa telefon kendi sesini komut sanır. */
    void listening(boolean on) {
        listening = on;
        if (on) cut(Rank.DIGEST);
    }

    /** interrupt: aynı ya da daha az önemli konuşmayı keser. Kamera uyarısını yalnızca yeni bir uyarı keser. */
    void say(String text, Rank rank, boolean interrupt, Done done) {
        if (failed) open(); // ses motoru sonradan kurulmuş olabilir
        if (interrupt) cut(rank);
        queue.add(new Item(text, rank, done));
        next();
    }

    /** Verilen önemdeki ve altındaki her şeyi susturur. */
    void cut(Rank upTo) {
        ArrayList<Item> gone = new ArrayList<>();
        if (now != null && now.rank.compareTo(upTo) <= 0) {
            gone.add(now);
            now = null;
            turn++;
            main.removeCallbacks(stuck);
            tts.stop();
        }
        for (Item i : new ArrayList<>(queue)) {
            if (i.rank.compareTo(upTo) > 0) continue;
            queue.remove(i);
            gone.add(i);
        }
        for (Item i : gone) i.end(End.CUT);
        if (!gone.isEmpty()) next();
    }

    /** "Dıt dıt dıt", ardından varsa hız uyarısı. */
    void beeps(String then) {
        cut(Rank.INFO);
        beeping = true;
        takeFocus(Rank.ALERT);
        ToneGenerator tg = tone();
        for (int i = 0; tg != null && i < 3; i++) main.postDelayed(() -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 140), 250 + i * 230L);
        main.postDelayed(() -> {
            if (tg != null) tg.release();
            beeping = false;
            if (then != null && !then.isEmpty()) say(then, Rank.ALERT, true, null);
            else next();
        }, 1000);
    }

    void chime() {
        ToneGenerator tg = tone();
        if (tg == null) return;
        tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 300);
        main.postDelayed(tg::release, 500);
    }

    private static ToneGenerator tone() {
        try {
            return new ToneGenerator(AudioManager.STREAM_MUSIC, ToneGenerator.MAX_VOLUME);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void next() {
        if (now != null || beeping || !ready) return;
        Item it = null;
        for (Item i : queue) if (it == null || i.rank.compareTo(it.rank) > 0) it = i;
        if (it == null) {
            dropFocus();
            return;
        }
        queue.remove(it);
        boolean fresh = focus == null;
        boolean digest = it.rank == Rank.DIGEST;
        // Görüşme sırasında uyarı yine söylenir, özet bekler.
        if (digest && listening || !takeFocus(it.rank) && digest) {
            it.end(End.BUSY);
            next();
            return;
        }
        now = it;
        int mine = ++turn;
        boost();
        Bundle p = new Bundle();
        p.putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, sessionId);
        p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
        // Müzik susarken ilk hece yutulmasın.
        if (fresh) tts.playSilentUtterance(300, TextToSpeech.QUEUE_FLUSH, null);
        if (tts.speak(it.text, fresh ? TextToSpeech.QUEUE_ADD : TextToSpeech.QUEUE_FLUSH, p, "" + mine) != TextToSpeech.SUCCESS) {
            now = null;
            if (retried) {
                retried = false;
                it.end(End.DONE);
                next();
            } else { // ses motoru kapanmış: yeniden aç, cümle kaybolmasın
                retried = true;
                queue.addFirst(it);
                tts.shutdown();
                open();
            }
            return;
        }
        retried = false;
        main.postDelayed(stuck, 8000 + it.text.length() * 150L);
    }

    private void heard(String id) {
        if (now != null && id.equals("" + turn)) finish(End.DONE);
    }

    private void finish(End e) {
        main.removeCallbacks(stuck);
        Item was = now;
        now = null;
        if (was != null) was.end(e);
        next();
    }

    private void dropAll() {
        while (!queue.isEmpty()) queue.remove().end(End.DONE);
        dropFocus();
    }

    private boolean takeFocus(Rank rank) {
        int kind = rank == Rank.DIGEST || store.flag("pauseMusic", true)
                ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT : AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK;
        if (focus != null && focus.getFocusGain() == kind) return true;
        AudioFocusRequest[] me = new AudioFocusRequest[1];
        AudioFocusRequest f = me[0] = new AudioFocusRequest.Builder(kind).setAudioAttributes(attrs).setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(change -> { if (focus == me[0]) onFocus(change); }, main).build();
        boolean ok = audio.requestAudioFocus(f) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (focus != null) audio.abandonAudioFocusRequest(focus);
        focus = ok ? f : null;
        return ok;
    }

    private void dropFocus() {
        if (focus != null) audio.abandonAudioFocusRequest(focus);
        focus = null;
    }

    /** Navigasyon ya da telefon araya girdi. Kamera uyarısı yine de söylenir, özet bekler. */
    private void onFocus(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN || now == null || now.rank != Rank.DIGEST) return;
        turn++;
        tts.stop();
        dropFocus();
        finish(change == AudioManager.AUDIOFOCUS_LOSS ? End.LOST : End.BUSY);
    }

    private void boost() {
        try {
            if (louder == null) louder = new LoudnessEnhancer(sessionId);
            int level = Math.max(0, Math.min(BOOST_MB.length - 1, store.number("voiceBoost", 1)));
            louder.setTargetGain(BOOST_MB[level]);
            louder.setEnabled(level > 0);
        } catch (RuntimeException e) { // bazı telefonlarda yok: normal sesle sürer
            Log.w("ZiroVoice", "Ses yükseltilemedi", e);
            louder = null;
        }
    }
}
