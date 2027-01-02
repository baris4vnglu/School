package com.zerosoft.zeroradar;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import com.zerosoft.zeroradar.car.CarMap;
import com.zerosoft.zeroradar.car.RouteTrack;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Web arayüzü ile yerel sürüş servisi arasındaki köprü (JS tarafı: src/platform.js). */
@CapacitorPlugin(
    name = "Ziro",
    permissions = {
        @Permission(alias = "location", strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }),
        @Permission(alias = "backgroundLocation", strings = { Manifest.permission.ACCESS_BACKGROUND_LOCATION }),
        @Permission(alias = "bluetooth", strings = { Manifest.permission.BLUETOOTH_CONNECT }),
        @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS }),
        @Permission(alias = "calendar", strings = { Manifest.permission.READ_CALENDAR }),
        @Permission(alias = "microphone", strings = { Manifest.permission.RECORD_AUDIO })
    }
)
public class ZiroPlugin extends Plugin implements DriveService.Listener, Reader.Listener {
    private ZiroStore store;

    @Override
    public void load() {
        store = new ZiroStore(getContext());
        DriveService.addListener(this);
        Reader.get(getContext()).listeners.add(this);
    }

    @Override
    protected void handleOnDestroy() {
        DriveService.removeListener(this);
        Reader.get(getContext()).listeners.remove(this);
        main.removeCallbacks(listenTimeout);
        dropRecognizer();
    }

    // ---------- İzin yardımcıları (eski Android sürümlerinde bazı izinler yok sayılır) ----------
    private boolean granted(String alias) {
        if ("bluetooth".equals(alias) && Build.VERSION.SDK_INT < 31) return true;
        if ("notifications".equals(alias) && Build.VERSION.SDK_INT < 33) return true;
        if ("backgroundLocation".equals(alias) && Build.VERSION.SDK_INT < 29) return granted("location");
        return getPermissionState(alias) == PermissionState.GRANTED;
    }

    // ---------- Veri ----------
    @PluginMethod
    public void syncData(PluginCall call) {
        store.saveData(call.getString("points"), call.getString("settings"));
        if (call.getString("tasks") != null) store.saveTasks(call.getString("tasks"));
        DriveService.reload();
        call.resolve();
    }

    /** Android Auto ekranından eklenen noktaları web tarafına verir (sonra silinir). */
    @PluginMethod
    public void takePendingPoints(PluginCall call) {
        JSObject r = new JSObject();
        r.put("points", store.takePending());
        call.resolve(r);
    }

    /** Araba ekranında izlenecek rota; "route" yoksa rota kapanır. */
    @PluginMethod
    public void setRoute(PluginCall call) {
        JSObject o = call.getObject("route");
        try {
            RouteTrack r = o == null ? null : new RouteTrack(o);
            DriveService.setRoute(r);
            if (r != null) CarMap.store(getContext()).prefetch(r.lat, r.lng);
            call.resolve();
        } catch (JSONException e) {
            call.reject("Rota okunamadı");
        }
    }

    // ---------- Sürüş ----------
    @PluginMethod
    public void start(PluginCall call) {
        if (!granted("location")) {
            requestPermissionForAlias("location", call, "startLocationCb");
            return;
        }
        if (!granted("notifications")) {
            requestPermissionForAlias("notifications", call, "startNotifCb");
            return;
        }
        doStart(call);
    }

    @PermissionCallback
    private void startLocationCb(PluginCall call) {
        if (!granted("location")) {
            call.reject("Konum izni verilmedi", "NOT_AUTHORIZED");
            return;
        }
        start(call);
    }

    @PermissionCallback
    private void startNotifCb(PluginCall call) {
        doStart(call); // bildirim izni verilmese de servis çalışır, sadece bildirim görünmez
    }

    private void doStart(PluginCall call) {
        DriveService.start(getContext(), false);
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        DriveService.stop(getContext());
        call.resolve();
    }

    @PluginMethod
    public void status(PluginCall call) {
        JSObject r = new JSObject();
        r.put("running", DriveService.isRunning());
        r.put("autoStart", store.autoStart());
        r.put("cars", new JSArray(store.cars()));
        r.put("location", granted("location"));
        r.put("backgroundLocation", granted("backgroundLocation"));
        r.put("bluetooth", granted("bluetooth"));
        call.resolve(r);
    }

    // ---------- Ses ----------
    /** Cümle bitince (ya da araya uyarı girince) sonuçlanır. */
    @PluginMethod
    public void say(PluginCall call) {
        String text = call.getString("text", "");
        boolean interrupt = Boolean.TRUE.equals(call.getBoolean("interrupt", true));
        main.post(() -> Voice.get(getContext()).say(text, Voice.Rank.INFO, interrupt, end -> call.resolve()));
    }

    // ---------- Sabah özeti ----------
    @PluginMethod
    public void digest(PluginCall call) {
        Kaynak.load(getContext(), Ozet.Mode.PREVIEW, parts -> {
            JSArray arr = new JSArray();
            for (Ozet.Part p : parts) {
                arr.put(new JSObject().put("kind", p.kind.name()).put("title", p.title).put("detail", p.detail));
            }
            call.resolve(new JSObject().put("parts", arr));
        });
    }

    /** action: play, stop, next; başka bir değer yalnızca durumu döner */
    @PluginMethod
    public void digestControl(PluginCall call) {
        String action = call.getString("action", "");
        main.post(() -> {
            Reader r = Reader.get(getContext());
            if ("play".equals(action)) r.start(0);
            else if ("next".equals(action)) r.skip(1);
            else if ("stop".equals(action)) r.stop();
            call.resolve(digestState());
        });
    }

    private JSObject digestState() {
        Reader r = Reader.get(getContext());
        Ozet.Part p = r.part();
        return new JSObject().put("active", r.active).put("title", p == null ? "" : p.title);
    }

    @Override
    public void onDigest() {
        notifyListeners("digest", digestState());
    }

    @PluginMethod
    public void requestCalendar(PluginCall call) {
        if (granted("calendar")) call.resolve(new JSObject().put("granted", true));
        else requestPermissionForAlias("calendar", call, "calendarCb");
    }

    @PermissionCallback
    private void calendarCb(PluginCall call) {
        call.resolve(new JSObject().put("granted", granted("calendar")));
    }

    // ---------- Yolculuk defteri ----------
    @PluginMethod
    public void trips(PluginCall call) {
        JSObject r = new JSObject();
        r.put("trips", store.trips());
        r.put("park", store.park());
        call.resolve(r);
    }

    /** Haritada hızlara göre renkli çizmek için yolculuğun izi: [[enlem, boylam, km/sa], ...] */
    @PluginMethod
    public void track(PluginCall call) {
        String t = store.track(call.getData().optLong("id"));
        try {
            call.resolve(new JSObject().put("points", t == null ? new JSArray() : new JSArray(t)));
        } catch (JSONException e) {
            call.resolve(new JSObject().put("points", new JSArray()));
        }
    }

    // ---------- OBD ----------
    @PluginMethod
    public void setObd(PluginCall call) {
        String a = call.getString("address");
        store.setObd(a == null || a.isEmpty() ? null : a, call.getString("name", ""));
        DriveService.restartObd();
        call.resolve(obdState());
    }

    @PluginMethod
    public void obdStatus(PluginCall call) { call.resolve(obdState()); }

    @PluginMethod
    public void obdReadCodes(PluginCall call) {
        if (!Obd.connected()) {
            call.reject("OBD adaptörü bağlı değil. Kontağı aç ve Ziro'da sürüşü başlat.");
            return;
        }
        Obd.requestCodes();
        call.resolve();
    }

    private JSObject obdState() {
        JSObject o = new JSObject();
        o.put("address", store.obd() == null ? "" : store.obd());
        o.put("name", store.obdName());
        o.put("state", store.obd() == null ? "none" : Obd.state);
        o.put("message", Obd.message);
        ObdCodec.Sample s = Obd.last;
        if (s != null && Obd.connected()) {
            JSObject live = new JSObject();
            if (s.kmh != null) live.put("kmh", Math.round(s.kmh));
            if (s.rpm != null) live.put("rpm", Math.round(s.rpm));
            if (s.coolant != null) live.put("coolant", Math.round(s.coolant));
            if (s.volt != null) live.put("volt", Math.round(s.volt * 10) / 10.0);
            if (s.soc != null) live.put("soc", Math.round(s.soc));
            Double lph = s.fuelLph != null ? s.fuelLph : s.maf != null ? s.maf * 3600 / (14.7 * 745) : null;
            if (lph != null) live.put("lph", Math.round(lph * 10) / 10.0);
            o.put("live", live);
        }
        JSArray codes = new JSArray();
        for (String c : Obd.lastCodes) codes.put(new JSObject().put("code", c).put("text", Ariza.explain(c)));
        o.put("codes", codes);
        o.put("mil", Obd.lastMil);
        return o;
    }

    @Override
    public void onObd() {
        notifyListeners("obd", obdState());
    }

    @PluginMethod
    public void deleteTrip(PluginCall call) {
        store.deleteTrip(call.getData().optLong("id"));
        call.resolve();
    }

    /** action: walk (yol tarifi), share (WhatsApp), clear */
    @PluginMethod
    public void park(PluginCall call) {
        JSONObject p = store.park();
        String action = call.getString("action", "");
        if (p == null) {
            call.reject("Kayıtlı park yeri yok");
            return;
        }
        try {
            if ("walk".equals(action)) getContext().startActivity(Garage.walkTo(p));
            else if ("share".equals(action)) getContext().startActivity(Garage.share(getContext(), p));
            else if ("clear".equals(action)) {
                store.setPark(null);
                Garage.hidePark(getContext());
            }
            call.resolve();
        } catch (android.content.ActivityNotFoundException e) {
            call.reject("Bunu açacak bir uygulama bulunamadı");
        }
    }

    @Override
    public void onTrips() {
        notifyListeners("trips", new JSObject());
    }

    // ---------- Araba Bluetooth'u ----------
    @PluginMethod
    public void listDevices(PluginCall call) {
        if (!granted("bluetooth")) {
            requestPermissionForAlias("bluetooth", call, "listDevicesCb");
            return;
        }
        JSArray arr = new JSArray();
        try {
            BluetoothManager bm = (BluetoothManager) getContext().getSystemService(android.content.Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
            if (ad == null) {
                call.reject("Bu telefonda Bluetooth yok");
                return;
            }
            Set<String> cars = store.cars();
            for (BluetoothDevice d : ad.getBondedDevices()) {
                JSObject o = new JSObject();
                o.put("name", d.getName() == null ? d.getAddress() : d.getName());
                o.put("address", d.getAddress());
                o.put("selected", cars.contains(d.getAddress()));
                o.put("obd", d.getAddress().equals(store.obd()));
                arr.put(o);
            }
        } catch (SecurityException e) {
            call.reject("Bluetooth izni verilmedi", "NOT_AUTHORIZED");
            return;
        }
        JSObject r = new JSObject();
        r.put("devices", arr);
        call.resolve(r);
    }

    @PermissionCallback
    private void listDevicesCb(PluginCall call) {
        if (!granted("bluetooth")) {
            call.reject("Bluetooth izni verilmedi", "NOT_AUTHORIZED");
            return;
        }
        listDevices(call);
    }

    @PluginMethod
    public void setCars(PluginCall call) {
        Set<String> set = new HashSet<>();
        JSONArray arr = call.getArray("addresses", new JSArray());
        for (int i = 0; i < arr.length(); i++) set.add(arr.optString(i));
        store.setCars(set);
        Boolean auto = call.getBoolean("autoStart");
        if (auto != null) store.setAutoStart(auto);
        call.resolve();
    }

    /** Ekran kapalıyken otomatik başlamak için konum izni "Her zaman izin ver" olmalı. */
    @PluginMethod
    public void requestBackgroundLocation(PluginCall call) {
        if (!granted("location")) {
            requestPermissionForAlias("location", call, "bgAfterFineCb");
            return;
        }
        if (granted("backgroundLocation")) {
            call.resolve(new JSObject().put("granted", true));
            return;
        }
        requestPermissionForAlias("backgroundLocation", call, "bgCb");
    }

    @PermissionCallback
    private void bgAfterFineCb(PluginCall call) {
        if (!granted("location")) {
            call.reject("Konum izni verilmedi", "NOT_AUTHORIZED");
            return;
        }
        requestBackgroundLocation(call);
    }

    @PermissionCallback
    private void bgCb(PluginCall call) {
        call.resolve(new JSObject().put("granted", granted("backgroundLocation")));
    }

    @PluginMethod
    public void openSettings(PluginCall call) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getContext().getPackageName(), null));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
        call.resolve();
    }

    // ---------- Sesli komut ----------
    // Duydukça "partial" olayı gönderir; web tarafı komutu anladığı anda stopListening der,
    // böylece Android'in cümle sonu sessizliğini beklemesi gerekmez.
    private static final long LISTEN_MAX_MS = 10_000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable listenTimeout = () -> endListening(new ArrayList<>(), null);
    private SpeechRecognizer recognizer;
    private PluginCall listenCall;

    @PluginMethod
    public void listen(PluginCall call) {
        if (!granted("microphone")) {
            requestPermissionForAlias("microphone", call, "listenCb");
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(getContext())) {
            call.reject("Bu telefonda ses tanıma yok. Google uygulamasını yükle.");
            return;
        }
        main.post(() -> beginListening(call));
    }

    @PermissionCallback
    private void listenCb(PluginCall call) {
        if (granted("microphone")) listen(call);
        else call.reject("Mikrofon izni verilmedi", "NOT_AUTHORIZED");
    }

    @PluginMethod
    public void stopListening(PluginCall call) {
        main.post(() -> {
            endListening(new ArrayList<>(), null);
            call.resolve();
        });
    }

    private void beginListening(PluginCall call) {
        endListening(new ArrayList<>(), null);
        listenCall = call;
        Voice.get(getContext()).listening(true);
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(getContext());
                recognizer.setRecognitionListener(new Ears());
            }
            recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getContext().getPackageName())
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 800)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800));
            main.postDelayed(listenTimeout, LISTEN_MAX_MS);
        } catch (Exception e) {
            dropRecognizer();
            endListening(null, "Dinleme başlatılamadı");
        }
    }

    /** Bekleyen dinlemeyi tam bir kez sonuçlandırır. */
    private void endListening(ArrayList<String> matches, String error) {
        main.removeCallbacks(listenTimeout);
        PluginCall call = listenCall;
        listenCall = null;
        if (call == null) return;
        Voice.get(getContext()).listening(false);
        if (recognizer != null) recognizer.cancel();
        if (error != null) call.reject(error);
        else call.resolve(new JSObject().put("matches", new JSArray(matches)));
    }

    private void dropRecognizer() {
        if (recognizer != null) recognizer.destroy();
        recognizer = null;
    }

    private final class Ears implements RecognitionListener {
        private ArrayList<String> texts(Bundle b) {
            ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return l == null ? new ArrayList<>() : l;
        }

        @Override public void onPartialResults(Bundle b) {
            ArrayList<String> t = texts(b);
            if (listenCall != null && !t.isEmpty() && !t.get(0).isEmpty()) {
                notifyListeners("partial", new JSObject().put("matches", new JSArray(t)));
            }
        }

        @Override public void onResults(Bundle b) { endListening(texts(b), null); }

        @Override public void onError(int error) {
            if (listenCall == null) return; // kendi iptalimizden kalan hata
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                endListening(new ArrayList<>(), null);
                return;
            }
            dropRecognizer(); // bozuk kalmasın, bir dahaki sefere yenisi açılır
            boolean net = error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                    || error == SpeechRecognizer.ERROR_SERVER;
            endListening(null, net ? "Ses tanıma için internet gerekli" : "Dinleyemedim, tekrar dene");
        }

        @Override public void onReadyForSpeech(Bundle b) { notifyListeners("ready", new JSObject()); }
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float v) {}
        @Override public void onBufferReceived(byte[] b) {}
        @Override public void onEndOfSpeech() {}
        @Override public void onEvent(int t, Bundle b) {}
    }

    // ---------- Servisten gelen olaylar ----------
    @Override
    public void onFix(ZiroEngine.Fix fix, Double heading, Double speed) {
        JSObject o = new JSObject();
        o.put("lat", fix.lat);
        o.put("lng", fix.lng);
        o.put("speed", fix.speed);
        o.put("heading", fix.heading);
        o.put("time", fix.time);
        notifyListeners("fix", o);
    }

    @Override
    public void onAlert(ZiroEngine.Alert a) {
        JSObject o = new JSObject();
        o.put("text", a.text);
        o.put("kind", a.kind);
        o.put("pointId", a.point.id);
        o.put("distance", a.distance);
        notifyListeners("alert", o);
    }

    @Override
    public void onRouteClosed() {
        notifyListeners("routeClosed", new JSObject());
    }

    @Override
    public void onState(boolean running) {
        notifyListeners("state", new JSObject().put("running", running));
    }
}
