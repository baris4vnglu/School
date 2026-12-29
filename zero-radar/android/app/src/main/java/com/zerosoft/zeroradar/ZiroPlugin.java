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

/** Web arayüzü ile yerel sürüş servisi arasındaki köprü (JS tarafı: src/platform.js). */
@CapacitorPlugin(
    name = "Ziro",
    permissions = {
        @Permission(alias = "location", strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }),
        @Permission(alias = "backgroundLocation", strings = { Manifest.permission.ACCESS_BACKGROUND_LOCATION }),
        @Permission(alias = "bluetooth", strings = { Manifest.permission.BLUETOOTH_CONNECT }),
        @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS }),
        @Permission(alias = "microphone", strings = { Manifest.permission.RECORD_AUDIO })
    }
)
public class ZiroPlugin extends Plugin implements DriveService.Listener {
    private ZiroStore store;

    @Override
    public void load() {
        store = new ZiroStore(getContext());
        DriveService.addListener(this);
    }

    @Override
    protected void handleOnDestroy() {
        DriveService.removeListener(this);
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
        store.setStartedByCar(false);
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
