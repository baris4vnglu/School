package com.zerosoft.zeroradar.car;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Harita karoları: önce bellek, sonra telefondaki kopya, en son OpenFreeMap (ücretsiz, hesapsız).
 * İnen karo saklanır; aynı yol internet yokken de çizilir.
 */
public class TileStore {
    public static final int Z = 14;
    private static final String TAG = "ZiroHarita";
    private static final String INDEX = "https://tiles.openfreemap.org/planet";
    private static final long INDEX_MS = 24 * 3600_000L, TILE_MS = 60L * 24 * 3600_000, RETRY_MS = 20_000;
    private static final long DISK_MAX = 80L * 1024 * 1024;
    private static final int MEMORY_TILES = 36;

    private final File dir;
    private final ExecutorService pool = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "ziro-harita");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.setDaemon(true);
        return t;
    });
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Long, VectorTile> memory = new LinkedHashMap<Long, VectorTile>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, VectorTile> e) { return size() > MEMORY_TILES; }
    };
    private final Set<Long> busy = new HashSet<>();
    private final Map<Long, Long> failed = new HashMap<>();
    private final Object indexLock = new Object();
    private String template;
    private long templateAt, indexFailedAt = -RETRY_MS;
    private volatile Runnable onTile;

    public TileStore(File cacheDir) {
        dir = new File(cacheDir, "harita");
        dir.mkdirs();
        pool.execute(this::prune);
    }

    /** Yeni karo çizilmeye hazır olunca ana iş parçacığında çağrılır. */
    public void setListener(Runnable r) { onTile = r; }

    /** Karo hazırsa verir; değilse arka planda getirmeye başlar ve null döner. */
    public VectorTile get(int x, int y) {
        int n = 1 << Z;
        if (x < 0 || y < 0 || x >= n || y >= n) return null;
        long key = key(x, y);
        synchronized (this) {
            VectorTile t = memory.get(key);
            if (t != null) return t;
            if (!claim(key)) return null;
        }
        pool.execute(() -> {
            VectorTile t = null;
            try {
                byte[] data = bytes(x, y);
                t = VectorTile.decode(Z, x, y, data);
            } catch (IOException e) {
                Log.i(TAG, "Karo alınamadı: " + e.getMessage());
            } catch (RuntimeException e) {
                file(x, y).delete(); // yarım kalmış dosya: bir dahakine yeniden insin
                Log.w(TAG, "Karo okunamadı", e);
            }
            release(key, t);
            Runnable r = onTile;
            if (t != null && r != null) main.post(r);
        });
        return null;
    }

    /** Rota boyunca geçilecek karoları önceden indirir; yolda internet koparsa harita kaybolmaz. */
    public void prefetch(double[] lat, double[] lng) {
        Set<Long> want = new HashSet<>();
        int n = 1 << Z;
        for (int i = 0; i < lat.length; i++) {
            int x = (int) (Mercator.x(lng[i]) * n), y = (int) (Mercator.y(lat[i]) * n);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) want.add(key(x + dx, y + dy));
        }
        if (want.size() > 600) return; // ülke dışı uzun rota: yolda indikçe çizilir
        for (long key : want) {
            int x = (int) (key >> 20), y = (int) (key & 0xFFFFF);
            pool.execute(() -> {
                if (file(x, y).exists()) return;
                synchronized (this) { if (!claim(key)) return; }
                boolean ok = false;
                try {
                    bytes(x, y);
                    ok = true;
                } catch (IOException ignored) {
                    // Bağlantı yok: ekrana gelince yeniden denenir.
                } finally {
                    synchronized (this) {
                        busy.remove(key);
                        if (!ok) failed.put(key, System.currentTimeMillis());
                    }
                }
            });
        }
    }

    private static long key(int x, int y) { return ((long) x << 20) | y; }

    private boolean claim(long key) {
        Long f = failed.get(key);
        if (busy.contains(key) || (f != null && System.currentTimeMillis() - f < RETRY_MS)) return false;
        busy.add(key);
        return true;
    }

    private synchronized void release(long key, VectorTile t) {
        busy.remove(key);
        if (t != null) {
            memory.put(key, t);
            failed.remove(key);
        } else failed.put(key, System.currentTimeMillis());
    }

    private File file(int x, int y) { return new File(dir, Z + "-" + x + "-" + y + ".pbf"); }

    private byte[] bytes(int x, int y) throws IOException {
        File f = file(x, y);
        boolean have = f.exists();
        if (have && System.currentTimeMillis() - f.lastModified() < TILE_MS) return Files.readAllBytes(f.toPath());
        try {
            byte[] data = download(template().replace("{z}", "" + Z).replace("{x}", "" + x).replace("{y}", "" + y));
            save(f, data);
            return data;
        } catch (IOException e) {
            if (have) return Files.readAllBytes(f.toPath()); // eski harita, hiç olmamasından iyidir
            throw e;
        }
    }

    /** Karo adresi haftalık değişir; güncel adres dizinden okunur. */
    private String template() throws IOException {
        // Ayrı kilit: indirme sürerken çizim (get) beklemesin.
        synchronized (indexLock) { return readTemplate(); }
    }

    private String readTemplate() throws IOException {
        long now = System.currentTimeMillis();
        if (template != null && now - templateAt < INDEX_MS) return template;
        if (now - indexFailedAt < RETRY_MS) {
            if (template != null) return template;
            throw new IOException("harita adresi yok");
        }
        try {
            template = new JSONObject(new String(download(INDEX), StandardCharsets.UTF_8)).getJSONArray("tiles").getString(0);
            templateAt = now;
        } catch (Exception e) {
            indexFailedAt = now;
            if (template == null) throw new IOException("harita adresi alınamadı", e);
        }
        return template;
    }

    /** Testlerde ağ yerine dosya vermek için değiştirilebilir. */
    protected byte[] download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12_000);
        c.setRequestProperty("User-Agent", "ZiroRadar");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
                byte[] buf = new byte[16 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    private static void save(File f, byte[] data) {
        File tmp = new File(f.getPath() + "." + Thread.currentThread().getId() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) tmp.delete();
    }

    private void prune() {
        File[] all = dir.listFiles();
        if (all == null) return;
        long total = 0;
        for (File f : all) total += f.length();
        if (total < DISK_MAX) return;
        Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : all) {
            if (total < DISK_MAX * 3 / 4) return;
            total -= f.length();
            f.delete();
        }
    }
}
