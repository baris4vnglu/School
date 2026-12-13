package com.zerosoft.zeroradar;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;

/** Web arayüzü ile yerel sürüş servisi arasındaki köprü (JS tarafı: src/platform.js). */
@CapacitorPlugin(
    name = "Ziro",
    permissions = {
        @Permission(alias = "location", strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }),
        @Permission(alias = "backgroundLocation", strings = { Manifest.permission.ACCESS_BACKGROUND_LOCATION }),
        @Permission(alias = "bluetooth", strings = { Manifest.permission.BLUETOOTH_CONNECT }),
        @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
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
    public void onState(boolean running) {
        notifyListeners("state", new JSObject().put("running", running));
    }
}
