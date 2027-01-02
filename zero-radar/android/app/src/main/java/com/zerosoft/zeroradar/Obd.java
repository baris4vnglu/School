package com.zerosoft.zeroradar;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Bluetooth ELM327 OBD adaptörüne bağlanır, saniyede bir hız/devir/yakıt, ara ara motor suyu,
 * akü ve hibrit batarya okur; bağlanınca arıza kodlarına bakar. Sürüş açıkken çalışır.
 */
final class Obd {
    interface Listener {
        void onSample(ObdCodec.Sample s);
        void onCodes(boolean mil, List<String> codes);
        void onState(String state, String message);
    }

    private static final String TAG = "ZiroObd";
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final long RETRY_MS = 20_000, READ_MS = 4000;

    /** Son durum: ekranda göstermek için. */
    static volatile String state = "off", message = "";
    static volatile ObdCodec.Sample last;
    static volatile Set<String> supported = new HashSet<>();
    static volatile List<String> lastCodes = new ArrayList<>();
    static volatile boolean lastMil;
    private static volatile boolean wantCodes;

    private final Context ctx;
    private final String address;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private volatile BluetoothSocket socket;
    private Thread thread;

    Obd(Context c, String address, Listener l) {
        ctx = c.getApplicationContext();
        this.address = address;
        listener = l;
    }

    /** Ayarlardaki "Arıza kodlarını oku". */
    static void requestCodes() { wantCodes = true; }

    static boolean connected() { return "connected".equals(state); }

    void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::loop, "ZiroObd");
        thread.start();
    }

    void stop() {
        running = false;
        close();
        if (thread != null) thread.interrupt();
        set("off", "");
        last = null;
    }

    private void set(String s, String msg) {
        state = s;
        message = msg;
        main.post(() -> listener.onState(s, msg));
    }

    private void loop() {
        while (running) {
            try {
                set("connecting", "Bağlanıyor");
                connect();
                set("connected", "Bağlı");
                session();
            } catch (SecurityException e) {
                set("error", "Bluetooth izni yok");
                return;
            } catch (Exception e) {
                if (!running) return;
                Log.w(TAG, "OBD bağlantısı koptu", e);
                set("error", "Adaptöre bağlanılamadı; kontak açık mı? " + RETRY_MS / 1000 + " sn sonra yeniden denenecek");
            } finally {
                close();
            }
            try {
                Thread.sleep(RETRY_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void connect() throws IOException {
        if (Build.VERSION.SDK_INT >= 31 && ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("BLUETOOTH_CONNECT");
        }
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
        if (ad == null || !ad.isEnabled()) throw new IOException("Bluetooth kapalı");
        BluetoothDevice d = ad.getRemoteDevice(address);
        try {
            socket = d.createRfcommSocketToServiceRecord(SPP);
            socket.connect();
        } catch (IOException first) {
            close();
            try { // bazı ucuz adaptörler yalnızca 1. kanaldan bağlanır
                socket = (BluetoothSocket) d.getClass().getMethod("createRfcommSocket", int.class).invoke(d, 1);
            } catch (Exception e) {
                throw first;
            }
            socket.connect();
        }
    }

    private void session() throws IOException, InterruptedException {
        InputStream in = socket.getInputStream();
        OutputStream out = socket.getOutputStream();
        for (String c : ObdCodec.INIT) {
            ask(in, out, c);
            if (c.equals("ATZ")) Thread.sleep(800);
        }
        Set<String> sup = new HashSet<>();
        sup.addAll(ObdCodec.supported(ask(in, out, "0100"), 0x00));
        if (sup.isEmpty()) throw new IOException("Araç yanıt vermiyor");
        if (sup.contains("20")) sup.addAll(ObdCodec.supported(ask(in, out, "0120"), 0x20));
        if (sup.contains("40")) sup.addAll(ObdCodec.supported(ask(in, out, "0140"), 0x40));
        supported = sup;
        readCodes(in, out);
        int round = 0, silent = 0;
        while (running) {
            ObdCodec.Sample s = new ObdCodec.Sample(System.currentTimeMillis());
            s.kmh = read(in, out, sup, "0D");
            s.rpm = read(in, out, sup, "0C");
            if (sup.contains("5E")) s.fuelLph = read(in, out, sup, "5E");
            else s.maf = read(in, out, sup, "10");
            if (round % 15 == 0) {
                s.coolant = read(in, out, sup, "05");
                s.volt = sup.contains("42") ? read(in, out, sup, "42") : ObdCodec.volts(ask(in, out, "ATRV"));
                if (sup.contains("5B")) s.soc = read(in, out, sup, "5B");
            }
            silent = s.kmh == null && s.rpm == null ? silent + 1 : 0;
            if (silent >= 10) throw new IOException("Araç yanıt vermiyor (kontak kapalı olabilir)");
            last = merge(last, s);
            ObdCodec.Sample fresh = s;
            main.post(() -> listener.onSample(fresh));
            if (wantCodes) readCodes(in, out);
            round++;
            long wait = 1000 - (System.currentTimeMillis() - s.time);
            if (wait > 0) Thread.sleep(wait);
        }
    }

    /** Ekran için: yavaş okunan değerler bir sonraki okumaya kadar görünsün. */
    private static ObdCodec.Sample merge(ObdCodec.Sample old, ObdCodec.Sample s) {
        ObdCodec.Sample m = new ObdCodec.Sample(s.time);
        m.kmh = s.kmh; m.rpm = s.rpm; m.maf = s.maf; m.fuelLph = s.fuelLph;
        m.coolant = s.coolant != null ? s.coolant : old == null ? null : old.coolant;
        m.volt = s.volt != null ? s.volt : old == null ? null : old.volt;
        m.soc = s.soc != null ? s.soc : old == null ? null : old.soc;
        return m;
    }

    private void readCodes(InputStream in, OutputStream out) throws IOException {
        wantCodes = false;
        int[] st = ObdCodec.status(ask(in, out, "0101"));
        List<String> codes = new ArrayList<>(ObdCodec.codes(ask(in, out, "03"), "03"));
        for (String c : ObdCodec.codes(ask(in, out, "07"), "07")) if (!codes.contains(c)) codes.add(c);
        boolean mil = st != null && st[0] == 1;
        lastMil = mil;
        lastCodes = codes;
        main.post(() -> listener.onCodes(mil, codes));
    }

    private Double read(InputStream in, OutputStream out, Set<String> sup, String pid) throws IOException {
        if (!sup.contains(pid)) return null;
        return ObdCodec.value(pid, ObdCodec.bytes(ask(in, out, "01" + pid), pid));
    }

    /** Komutu gönderir, '>' gelene kadar okur. */
    private String ask(InputStream in, OutputStream out, String cmd) throws IOException {
        out.write((cmd + "\r").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        StringBuilder b = new StringBuilder();
        long until = SystemClock.elapsedRealtime() + READ_MS;
        while (SystemClock.elapsedRealtime() < until) {
            if (in.available() == 0) {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    throw new IOException("durdu");
                }
                continue;
            }
            int ch = in.read();
            if (ch < 0) throw new IOException("Bağlantı kapandı");
            if (ch == '>') return b.toString();
            b.append((char) ch);
        }
        return b.toString(); // zaman aşımı: yanıt yok sayılır
    }

    private void close() {
        BluetoothSocket s = socket;
        socket = null;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }
}
