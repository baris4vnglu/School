package com.zerosoft.zeroradar.car;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Araba ekranındaki harita: gidiş yönü yukarıda, araç altta ortada; yollar, rota, trafik ve kameralar.
 * Yollar arka planda büyükçe bir resme çizilir; her karede bu resim yalnızca kaydırılıp döndürülür, böylece akıcı kalır.
 */
public final class MapPainter {
    /** Gündüz ve gece renkleri. */
    private static final class Look {
        final int land, town, green, water, building, casing, road, main, mainCasing, text, halo, card, cardText, dim, route, routeEdge;
        Look(int... c) {
            land = c[0]; town = c[1]; green = c[2]; water = c[3]; building = c[4]; casing = c[5]; road = c[6]; main = c[7];
            mainCasing = c[8]; text = c[9]; halo = c[10]; card = c[11]; cardText = c[12]; dim = c[13]; route = c[14]; routeEdge = c[15];
        }
    }
    private static final Look DAY = new Look(0xFFF3F1EA, 0xFFEAEBEC, 0xFFCFE8C9, 0xFF9AD2EC, 0xFFDEDDD8, 0xFFC9CED6, 0xFFFFFFFF, 0xFFFFE39B,
            0xFFE3B95A, 0xFF46505A, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF1B2126, 0xFF5E6A73, 0xFF1F6FEB, 0xFF0F4BB0);
    private static final Look NIGHT = new Look(0xFF1C2329, 0xFF232B32, 0xFF1E3329, 0xFF12303F, 0xFF2A333A, 0xFF161B20, 0xFF3C4851, 0xFF6A6142,
            0xFF161B20, 0xFFC4CDD3, 0xFF151A1E, 0xFF12171B, 0xFFF5F3EC, 0xFFA3ADB1, 0xFF4C93FF, 0xFF123C80);
    static final int GREEN = 0xFF00623B, RED = 0xFFD6212C, WHITE = 0xFFFFFFFF, INK = 0xFF14181A;
    private static final int[] JAM = { 0, 0xFFF5A623, 0xFFE8432E, 0xFF9C1520 };
    private static final int[] LOAD_DAY = { 0xFF0B7A43, 0xFFB45F06, 0xFFC5221F }, LOAD_NIGHT = { 0xFF4CD08A, 0xFFFFB74D, 0xFFFF6B70 };
    /** Yol genişliği: gerçek metre ve ekranda en az (480 px'lik ekranda) piksel. */
    private static final float[] ROAD_M = { 4.5f, 8, 11, 13, 16 }, ROAD_MIN = { 1.2f, 2.4f, 4, 5.5f, 6.5f };
    private static final int MAX_BASE = 2048, MAX_LABELS = 12;

    /** Arka planda çizilmiş, kuzeyi yukarıda harita parçası. */
    private static final class Base {
        Bitmap image;
        double x, y, scale; // merkez ve dünya genişliği (piksel)
        Look look;
        final List<VectorTile.Label> labels = new ArrayList<>();
    }

    private static final Executor DRAW = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ziro-cizim");
        t.setDaemon(true);
        return t;
    });

    private final TileStore tiles;
    private final Executor worker;
    private final Runnable onReady;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Matrix matrix = new Matrix();
    private final Typeface bold = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Base base, spare;
    private boolean rendering, tilesChanged;
    private int version;
    // Yumuşatılmış kamera
    private double heading, ahead = 300;
    private long shownAt;
    private double zoom = 1;
    // Karenin dönüşümü
    private double cx, cy, scale, sin, cos;
    private float px, py, unit;

    /** onReady: haritanın yeni parçası hazır olunca (ana iş parçacığında) çağrılır. */
    public MapPainter(TileStore tiles, Runnable onReady) {
        this(tiles, onReady, DRAW);
    }

    MapPainter(TileStore tiles, Runnable onReady, Executor worker) {
        this.tiles = tiles;
        this.onReady = onReady;
        this.worker = worker;
        tiles.setListener(() -> {
            tilesChanged = true;
            onReady.run();
        });
    }

    /** Harita resmi değiştikçe artar. */
    public int version() { return version; }

    public void zoomBy(double factor) { zoom = Math.max(0.35, Math.min(2.5, zoom * factor)); }

    /**
     * @param w,h bütün çizim alanı; harita kenardan kenara dolar
     * @param safe Android Auto'nun kendi düğme ve kartlarının örtmediği alan
     * @param cards dönüş ve süre kartlarını da biz çizelim mi (navigasyon türünde Android Auto çizer)
     */
    public void draw(Canvas c, int w, int h, RectF safe, CarView v, boolean night, boolean cards) {
        Look k = night ? NIGHT : DAY;
        c.drawColor(k.land);
        if (safe.width() <= 0 || safe.height() <= 0) return;
        unit = Math.min(safe.width(), safe.height()) / 480f;
        if (!v.hasFix) {
            message(c, safe, v, k);
            return;
        }
        float topCard = cards && v.route != null ? 104 * unit : 0, bottomCard = cards && v.route != null ? 62 * unit : 0;
        camera(v, safe, topCard, bottomCard);
        base(w, h, k);
        if (base != null) {
            float s = (float) (scale / base.scale);
            matrix.setTranslate((float) ((base.x - cx) * base.scale) - base.image.getWidth() / 2f,
                    (float) ((base.y - cy) * base.scale) - base.image.getHeight() / 2f);
            matrix.postScale(s, s);
            matrix.postRotate((float) -heading);
            matrix.postTranslate(px, py);
            c.drawBitmap(base.image, matrix, p);
        }
        if (v.route != null) route(c, v, k, w, h);
        List<RectF> used = new ArrayList<>();
        used.add(new RectF(px - 26 * unit, py - 26 * unit, px + 26 * unit, py + 26 * unit));
        // Uzaktakiler önce çizilir ki en yakındaki üstte kalsın.
        for (int i = v.items.size() - 1; i >= 0; i--) {
            CarView.Item it = v.items.get(i);
            float[] at = at(it.point.lat, it.point.lng);
            float r = (it == v.next ? 24 : 17) * unit;
            if (at[0] < -r || at[1] < -r || at[0] > w + r || at[1] > h + r) continue;
            sign(c, at[0], at[1], r, it);
            used.add(new RectF(at[0] - r, at[1] - r, at[0] + r, at[1] + r));
        }
        used.add(speedBox(safe, bottomCard));
        if (v.next != null) used.add(cameraBox(safe, bottomCard));
        if (base != null) labels(c, k, new RectF(safe.left, safe.top + topCard, safe.right, safe.bottom - bottomCard), used);
        puck(c, k);
        speed(c, safe, bottomCard, v, k);
        camera(c, safe, bottomCard, v, k);
        if (topCard > 0) turnCard(c, safe, topCard, v);
        if (bottomCard > 0) etaCard(c, safe, bottomCard, v, k, night);
        text(c, "© OpenMapTiles © OpenStreetMap", safe.right - 6 * unit, safe.bottom - bottomCard - (bottomCard > 0 ? 14 : 5) * unit,
                safe.width() * 0.6f, 9.5f * unit, k.dim, Paint.Align.RIGHT, medium, k.halo);
    }

    // ---------- Kamera ----------
    private void camera(CarView v, RectF safe, float topCard, float bottomCard) {
        long now = SystemClock.uptimeMillis();
        double dt = shownAt == 0 ? 10 : (now - shownAt) / 1000.0;
        shownAt = now;
        double kmh = v.speedKmh == null ? 0 : v.speedKmh;
        double want = 260 + 640 * Math.max(0, Math.min(1, (kmh - 30) / 70));
        if (v.route != null && v.turnM < 250) want = Math.min(want, 260); // dönüşe yaklaşınca yakınlaş
        ahead += (want - ahead) * (1 - Math.exp(-dt / 1.2));
        if (v.heading != null) {
            double d = ((v.heading - heading + 540) % 360) - 180;
            heading = (heading + d * (1 - Math.exp(-dt / 0.35)) + 360) % 360;
        }
        float top = safe.top + topCard, bottom = safe.bottom - bottomCard;
        px = safe.centerX();
        py = top + (bottom - top) * 0.76f;
        cx = Mercator.x(v.lng);
        cy = Mercator.y(v.lat);
        scale = (py - top) / ahead * zoom * Mercator.meters(v.lat);
        double a = Math.toRadians(-heading);
        sin = Math.sin(a);
        cos = Math.cos(a);
    }

    private float[] at(double lat, double lng) { return screen(Mercator.x(lng), Mercator.y(lat)); }

    private float[] screen(double x, double y) {
        double dx = (x - cx) * scale, dy = (y - cy) * scale;
        return new float[] { px + (float) (dx * cos - dy * sin), py + (float) (dx * sin + dy * cos) };
    }

    // ---------- Yol resmi ----------
    private void base(int w, int h, Look k) {
        double reach = Math.hypot(Math.max(px, w - px), Math.max(py, h - py));
        int size = (int) Math.min(MAX_BASE, Math.ceil(reach * 2 * 1.3 / 64) * 64);
        boolean stale = base == null || base.look != k || tilesChanged
                || Math.abs(Math.log(scale / base.scale)) > 0.18
                || Math.hypot(cx - base.x, cy - base.y) * scale + reach > size / 2.0 * scale / base.scale;
        if (!stale || rendering) return;
        rendering = true;
        tilesChanged = false;
        Base next = spare != null ? spare : new Base();
        spare = null;
        next.x = cx;
        next.y = cy;
        next.scale = scale;
        next.look = k;
        float u = unit;
        double pxPerM = scale / Mercator.meters(Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * cy)))));
        worker.execute(() -> {
            render(next, size, u, (float) pxPerM);
            if (Looper.myLooper() == Looper.getMainLooper()) swap(next);
            else main.post(() -> {
                swap(next);
                onReady.run();
            });
        });
    }

    private void swap(Base next) {
        spare = base;
        base = next;
        rendering = false;
        version++;
    }

    private void render(Base b, int size, float u, float pxPerM) {
        if (b.image == null || b.image.getWidth() != size) b.image = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
        Look k = b.look;
        Canvas c = new Canvas(b.image);
        c.drawColor(k.land);
        b.labels.clear();
        int n = 1 << TileStore.Z;
        double half = size / 2.0 / b.scale;
        List<VectorTile> list = new ArrayList<>();
        for (int ty = (int) Math.floor((b.y - half) * n); ty <= (int) Math.floor((b.y + half) * n); ty++) {
            for (int tx = (int) Math.floor((b.x - half) * n); tx <= (int) Math.floor((b.x + half) * n); tx++) {
                VectorTile t = tiles.get(tx, ty);
                if (t != null) list.add(t);
            }
        }
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (VectorTile t : list) {
            float s = enter(c, b, size, t);
            q.setStyle(Paint.Style.FILL);
            area(c, q, t.town, k.town);
            area(c, q, t.green, k.green);
            area(c, q, t.water, k.water);
            stroke(c, q, t.stream, k.water, 1.6f * u / s);
            if (pxPerM > 0.6f * u) {
                q.setStyle(Paint.Style.FILL);
                area(c, q, t.building, k.building);
            }
            c.restore();
            b.labels.addAll(t.labels);
        }
        // Önce bütün kenarlar, sonra bütün yollar: karo sınırında ve kavşakta çizgi kalmaz.
        for (int pass = 0; pass < 2; pass++) {
            for (int r = 0; r < ROAD_M.length; r++) {
                if (r == VectorTile.SERVICE && pxPerM < 0.5f * u) continue;
                float wide = Math.max(ROAD_MIN[r] * u, ROAD_M[r] * pxPerM);
                boolean big = r >= VectorTile.PRIMARY;
                int color = pass == 0 ? (big ? k.mainCasing : k.casing) : (big ? k.main : k.road);
                for (VectorTile t : list) {
                    float s = enter(c, b, size, t);
                    stroke(c, q, t.roads[r], color, (pass == 0 ? wide + 2 * u : wide) / s);
                    c.restore();
                }
            }
        }
        b.labels.sort((x, y) -> Integer.compare(x.rank, y.rank));
    }

    /** Tuvali karonun kendi koordinatına geçirir; bir karo biriminin kaç piksel olduğunu döner. */
    private static float enter(Canvas c, Base b, int size, VectorTile t) {
        double n = 1 << t.z, s = b.scale / n / VectorTile.EXTENT;
        c.save();
        c.translate((float) ((t.x / n - b.x) * b.scale + size / 2.0), (float) ((t.y / n - b.y) * b.scale + size / 2.0));
        c.scale((float) s, (float) s);
        return (float) s;
    }

    private static void area(Canvas c, Paint q, Path a, int color) {
        q.setColor(color);
        c.drawPath(a, q);
    }

    private static void stroke(Canvas c, Paint q, Path a, int color, float width) {
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeCap(Paint.Cap.ROUND);
        q.setStrokeJoin(Paint.Join.ROUND);
        q.setStrokeWidth(width);
        q.setColor(color);
        c.drawPath(a, q);
    }

    // ---------- Rota ----------
    private void route(Canvas c, CarView v, Look k, int w, int h) {
        RouteTrack r = v.route;
        double see = Math.hypot(w, h) / scale * Mercator.meters(v.lat) * 1.2, end = Math.min(r.total, v.along + see);
        float wide = Math.max(9 * unit, (float) (12 * scale / Mercator.meters(v.lat)));
        piece(r, v.along, end);
        stroke(c, p, path, k.routeEdge, wide + 4 * unit);
        stroke(c, p, path, k.route, wide);
        for (RouteTrack.Jam j : r.jams) {
            double a = Math.max(j.from, v.along), b = Math.min(j.to, end);
            if (b <= a) continue;
            piece(r, a, b);
            stroke(c, p, path, JAM[Math.max(1, Math.min(3, j.level))], wide);
        }
        p.setStyle(Paint.Style.FILL);
        if (end >= r.total) {
            float[] at = at(r.lat[r.lat.length - 1], r.lng[r.lng.length - 1]);
            TurnIcon.pin(c, at[0], at[1], 48 * unit, RED, WHITE);
        }
    }

    private void piece(RouteTrack r, double from, double to) {
        path.reset();
        double[] a = r.point(from), b = r.point(to);
        float[] s = at(a[0], a[1]);
        path.moveTo(s[0], s[1]);
        for (int i = r.segment(from); i < r.cum.length && r.cum[i] < to; i++) {
            s = at(r.lat[i], r.lng[i]);
            path.lineTo(s[0], s[1]);
        }
        s = at(b[0], b[1]);
        path.lineTo(s[0], s[1]);
    }

    private void puck(Canvas c, Look k) {
        float s = 21 * unit;
        fill(0x33000000);
        c.drawCircle(px, py + 2 * unit, s * 1.12f, p);
        fill(WHITE);
        c.drawCircle(px, py, s * 1.08f, p);
        path.reset();
        path.moveTo(px, py - s * 0.78f);
        path.lineTo(px + s * 0.6f, py + s * 0.58f);
        path.lineTo(px, py + s * 0.3f);
        path.lineTo(px - s * 0.6f, py + s * 0.58f);
        path.close();
        fill(DAY.route);
        c.drawPath(path, p);
    }

    // ---------- Yazılar ----------
    private void labels(Canvas c, Look k, RectF area, List<RectF> used) {
        int shown = 0;
        List<String> names = new ArrayList<>();
        for (VectorTile.Label l : base.labels) {
            if (shown >= MAX_LABELS) return;
            float[] s = screen(l.x, l.y);
            if (!area.contains(s[0], s[1]) || names.contains(l.text)) continue;
            float size = (l.place() ? 21 - 2 * l.rank : 14.5f) * unit;
            p.setTypeface(l.place() ? bold : medium);
            p.setTextSize(size);
            float half = p.measureText(l.text) / 2;
            RectF r = new RectF(s[0] - half - 5 * unit, s[1] - size, s[0] + half + 5 * unit, s[1] + size * 0.45f);
            if (!area.contains(r) || hits(r, used)) continue;
            text(c, l.text, s[0], s[1], r.width(), size, k.text, Paint.Align.CENTER, l.place() ? bold : medium, k.halo);
            used.add(r);
            names.add(l.text);
            shown++;
        }
    }

    private static boolean hits(RectF r, List<RectF> used) {
        for (RectF u : used) if (RectF.intersects(r, u)) return true;
        return false;
    }

    // ---------- Kartlar ----------
    private RectF speedBox(RectF safe, float bottomCard) {
        float d = 74 * unit, l = safe.left + 12 * unit, b = safe.bottom - bottomCard - 12 * unit;
        return new RectF(l, b - d, l + d, b);
    }

    private RectF cameraBox(RectF safe, float bottomCard) {
        float b = safe.bottom - bottomCard - (bottomCard > 0 ? 28 : 20) * unit, r = safe.right - 12 * unit;
        return new RectF(r - 166 * unit, b - 60 * unit, r, b);
    }

    private void speed(Canvas c, RectF safe, float bottomCard, CarView v, Look k) {
        RectF at = speedBox(safe, bottomCard);
        float r = at.width() / 2, x = at.centerX(), y = at.centerY();
        fill(0x33000000);
        c.drawCircle(x, y + 2 * unit, r + unit, p);
        fill(v.over ? RED : k.card);
        c.drawCircle(x, y, r, p);
        int ink = v.over ? WHITE : k.cardText;
        text(c, v.speedKmh == null ? "–" : "" + v.speedKmh, x, y + 9 * unit, r * 1.6f, 36 * unit, ink, Paint.Align.CENTER, bold, 0);
        text(c, "km/sa", x, y + 24 * unit, r * 1.5f, 13 * unit, v.over ? WHITE : k.dim, Paint.Align.CENTER, medium, 0);
    }

    /** Sağ altta sıradaki kamera ve mesafesi. */
    private void camera(Canvas c, RectF safe, float bottomCard, CarView v, Look k) {
        if (v.next == null) return;
        RectF at = cameraBox(safe, bottomCard);
        float h = at.height(), b = at.bottom, r = at.right, l = at.left;
        card(c, l, b - h, r, b, v.over ? RED : k.card);
        sign(c, l + h / 2, b - h / 2, h * 0.4f, v.next);
        float x = l + h + 2 * unit, room = r - x - 10 * unit;
        text(c, CarView.distanceText(v.next.distance), x, b - 31 * unit, room, 25 * unit, v.over ? WHITE : k.cardText, Paint.Align.LEFT, bold, 0);
        text(c, v.over ? "Yavaşla" : "camera".equals(v.next.point.type) ? "Hız kamerası" : CarView.label(v.next.point),
                x, b - 12 * unit, room, 15 * unit, v.over ? WHITE : k.dim, Paint.Align.LEFT, medium, 0);
    }

    private void turnCard(Canvas c, RectF safe, float h, CarView v) {
        float m = 10 * unit, l = safe.left + m, t = safe.top + m, b = safe.top + h, r = Math.min(safe.right - m, l + 560 * unit);
        card(c, l, t, r, b, GREEN);
        float s = (b - t) * 0.82f;
        TurnIcon.draw(c, l + (b - t) / 2, (t + b) / 2, s, v.turn == null ? 4 : v.turn.type, WHITE);
        float x = l + (b - t) + 4 * unit, room = r - x - 12 * unit;
        text(c, CarView.distanceText(v.turnM), x, t + 42 * unit, room, 38 * unit, WHITE, Paint.Align.LEFT, bold, 0);
        String s2 = v.turn != null && !v.turn.street.isEmpty() ? v.turn.street : v.turnText();
        text(c, s2, x, t + 73 * unit, room, 23 * unit, WHITE, Paint.Align.LEFT, medium, 0);
    }

    private void etaCard(Canvas c, RectF safe, float h, CarView v, Look k, boolean night) {
        float t = safe.bottom - h;
        fill(k.card);
        c.drawRect(safe.left, t, safe.right, safe.bottom, p);
        float x = safe.left + 16 * unit, y = t + h * 0.66f;
        int load = v.route.load();
        float w = text(c, CarView.durationText(v.leftS), x, y, safe.width() * 0.4f, 34 * unit, (night ? LOAD_NIGHT : LOAD_DAY)[load],
                Paint.Align.LEFT, bold, 0);
        String rest = CarView.distanceText(v.leftM) + (load == 0 ? "" : load == 1 ? " · trafik var" : " · yoğun trafik");
        String clock = v.clock(System.currentTimeMillis());
        float cw = text(c, clock, safe.right - 16 * unit, y, safe.width() * 0.3f, 28 * unit, k.cardText, Paint.Align.RIGHT, bold, 0);
        text(c, rest, x + w + 14 * unit, y, safe.width() - w - cw - 60 * unit, 21 * unit, k.dim, Paint.Align.LEFT, medium, 0);
    }

    private void message(Canvas c, RectF safe, CarView v, Look k) {
        float y = safe.centerY();
        TurnIcon.pin(c, safe.centerX(), y - 18 * unit, 92 * unit, DAY.route, WHITE);
        text(c, v.title(), safe.centerX(), y + 36 * unit, safe.width() * 0.85f, 38 * unit, k.text, Paint.Align.CENTER, bold, 0);
        text(c, v.subtitle(), safe.centerX(), y + 68 * unit, safe.width() * 0.8f, 21 * unit, k.dim, Paint.Align.CENTER, medium, 0);
    }

    private void card(Canvas c, float l, float t, float r, float b, int color) {
        float rad = 14 * unit;
        fill(0x33000000);
        box.set(l - unit, t + unit, r + unit, b + 3 * unit);
        c.drawRoundRect(box, rad, rad, p);
        fill(color);
        box.set(l, t, r, b);
        c.drawRoundRect(box, rad, rad, p);
    }

    /** Limit varsa hız levhası, yoksa üçgen uyarı levhası. */
    private void sign(Canvas c, float x, float y, float r, CarView.Item it) {
        if (it.point.limit != null || "camera".equals(it.point.type)) {
            fill(WHITE);
            c.drawCircle(x, y, r * 1.08f, p);
            fill(RED);
            c.drawCircle(x, y, r, p);
            fill(WHITE);
            c.drawCircle(x, y, r * 0.77f, p);
            String s = it.point.limit != null ? String.valueOf(it.point.limit) : "?";
            text(c, s, x, y + r * 0.36f, r * 1.4f, r * (s.length() > 2 ? 0.78f : 1.02f), INK, Paint.Align.CENTER, bold, 0);
            return;
        }
        triangle(x, y, r * 1.1f);
        fill(RED);
        c.drawPath(path, p);
        triangle(x, y + r * 0.06f, r * 0.72f);
        fill(WHITE);
        c.drawPath(path, p);
        text(c, "!", x, y + r * 0.42f, r, r * 0.85f, INK, Paint.Align.CENTER, bold, 0);
    }

    private void triangle(float x, float y, float r) {
        path.reset();
        path.moveTo(x, y - r);
        path.lineTo(x + r * 0.95f, y + r * 0.7f);
        path.lineTo(x - r * 0.95f, y + r * 0.7f);
        path.close();
    }

    private void fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    /** Tek satır yazı; sığmazsa küçülür, çok uzunsa kısalır. Yazının genişliğini döner. */
    private float text(Canvas c, String s, float x, float baseline, float room, float size, int color, Paint.Align align, Typeface face, int halo) {
        p.setTypeface(face);
        p.setTextAlign(align);
        p.setTextSize(size);
        float w = p.measureText(s);
        if (w > room) {
            p.setTextSize(Math.max(size * 0.72f, size * room / w));
            w = p.measureText(s);
            if (w > room) {
                s = s.substring(0, p.breakText(s, true, room - p.measureText("…"), null)).trim() + "…";
                w = p.measureText(s);
            }
        }
        if (halo != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(size * 0.24f);
            p.setColor(halo);
            c.drawText(s, x, baseline, p);
        }
        fill(color);
        c.drawText(s, x, baseline, p);
        return w;
    }
}
