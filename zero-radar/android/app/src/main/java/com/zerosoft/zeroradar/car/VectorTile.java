package com.zerosoft.zeroradar.car;

import android.graphics.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tek bir harita karosu (Mapbox Vector Tile, OpenMapTiles şeması). Yollar ve alanlar 0–4096 karo biriminde tutulur. */
public final class VectorTile {
    public static final int EXTENT = 4096;
    /** Yol sınıfları, çizim sırasıyla: servis, sokak, cadde, ana yol, otoyol. */
    public static final int SERVICE = 0, MINOR = 1, SECONDARY = 2, PRIMARY = 3, MOTORWAY = 4;

    public static final class Label {
        public final String text;
        /** Dünya koordinatı (Web Mercator, 0–1). */
        public final double x, y;
        /** Küçük olan önce yazılır. Yer adları 0–9, yollar 10 ve üstü. */
        public final int rank;
        Label(String text, double x, double y, int rank) { this.text = text; this.x = x; this.y = y; this.rank = rank; }
        public boolean place() { return rank < 10; }
    }

    public final int z, x, y;
    public final Path water = new Path(), green = new Path(), town = new Path(), building = new Path(), stream = new Path();
    public final Path[] roads = new Path[5];
    public final List<Label> labels = new ArrayList<>();

    private VectorTile(int z, int x, int y) {
        this.z = z; this.x = x; this.y = y;
        for (int i = 0; i < roads.length; i++) roads[i] = new Path();
    }

    /** @throws RuntimeException veri bozuksa */
    public static VectorTile decode(int z, int x, int y, byte[] data) {
        VectorTile t = new VectorTile(z, x, y);
        Reader r = new Reader(data, 0, data.length);
        while (r.more()) {
            int tag = r.varint32();
            if (tag >>> 3 == 3) t.layer(r.sub());
            else r.skip(tag & 7);
        }
        return t;
    }

    private void layer(Reader r) {
        String name = "";
        int extent = EXTENT;
        List<Reader> features = new ArrayList<>();
        List<String> keys = new ArrayList<>(), values = new ArrayList<>();
        while (r.more()) {
            int tag = r.varint32();
            switch (tag >>> 3) {
                case 1: name = r.string(); break;
                case 2: features.add(r.sub()); break;
                case 3: keys.add(r.string()); break;
                case 4: values.add(value(r.sub())); break;
                case 5: extent = r.varint32(); break;
                default: r.skip(tag & 7);
            }
        }
        switch (name) {
            case "water": case "waterway": case "landcover": case "landuse": case "park": case "building":
            case "transportation": case "transportation_name": case "place": break;
            default: return;
        }
        for (Reader f : features) feature(name, f, keys, values, (float) EXTENT / extent);
    }

    /** Yalnızca metin ve tam sayı değerler işe yarıyor. */
    private static String value(Reader r) {
        String out = "";
        while (r.more()) {
            int tag = r.varint32();
            int f = tag >>> 3;
            if (f == 1) out = r.string();
            else if (f == 4 || f == 5 || f == 7) out = String.valueOf(r.varint());
            else r.skip(tag & 7);
        }
        return out;
    }

    private void feature(String layer, Reader r, List<String> keys, List<String> values, float k) {
        Map<String, String> a = new HashMap<>();
        int type = 0;
        Reader geom = null;
        while (r.more()) {
            int tag = r.varint32();
            switch (tag >>> 3) {
                case 2: {
                    Reader s = r.sub();
                    while (s.more()) {
                        int key = s.varint32(), val = s.varint32();
                        a.put(keys.get(key), values.get(val));
                    }
                    break;
                }
                case 3: type = r.varint32(); break;
                case 4: geom = r.sub(); break;
                default: r.skip(tag & 7);
            }
        }
        if (geom == null) return;
        String cls = a.getOrDefault("class", "");
        if ("place".equals(layer)) {
            placeLabel(cls, name(a), geom, k);
            return;
        }
        if ("transportation_name".equals(layer)) {
            roadLabels(cls, name(a), geom, k);
            return;
        }
        Path into = target(layer, cls, a, type);
        if (into != null) geometry(geom, k, into, type == 3, null);
    }

    private Path target(String layer, String cls, Map<String, String> a, int type) {
        switch (layer) {
            case "water": return type == 3 ? water : null;
            case "waterway": return type == 2 ? stream : null;
            case "building": return type == 3 ? building : null;
            case "park": return type == 3 ? green : null;
            case "landcover": return type == 3 && ("wood".equals(cls) || "grass".equals(cls)) ? green : null;
            case "landuse":
                if (type != 3) return null;
                switch (cls) {
                    case "residential": case "suburb": case "neighbourhood": case "commercial": case "retail": case "industrial": return town;
                    case "cemetery": case "pitch": case "stadium": return green;
                    default: return null;
                }
            default: {
                int road = roadClass(cls);
                return type != 2 || road < 0 ? null : roads[road];
            }
        }
    }

    static int roadClass(String cls) {
        switch (cls) {
            case "motorway": return MOTORWAY;
            case "trunk": case "primary": return PRIMARY;
            case "secondary": case "tertiary": return SECONDARY;
            case "minor": return MINOR;
            case "service": return SERVICE;
            default: return -1; // patika, demiryolu, feribot…
        }
    }

    private static String name(Map<String, String> a) {
        for (String k : new String[] { "name:tr", "name:latin", "name" }) {
            String s = a.get(k);
            if (s != null && !s.isEmpty()) return s;
        }
        return "";
    }

    private void placeLabel(String cls, String name, Reader geom, float k) {
        int rank;
        switch (cls) {
            case "city": rank = 0; break;
            case "town": rank = 1; break;
            case "village": rank = 2; break;
            case "suburb": case "quarter": case "neighbourhood": case "hamlet": rank = 3; break;
            default: return;
        }
        List<float[]> pts = new ArrayList<>();
        geometry(geom, k, null, false, pts);
        if (!name.isEmpty() && !pts.isEmpty()) label(name, pts.get(0), rank);
    }

    /** Uzun yolun adı karo içinde birkaç kez yazılabilsin diye aralıklı noktalar bırakır. */
    private void roadLabels(String cls, String name, Reader geom, float k) {
        int road = roadClass(cls);
        if (name.isEmpty() || road < 0) return;
        List<float[]> pts = new ArrayList<>();
        geometry(geom, k, null, false, pts);
        float walked = 0, next = 250;
        for (int i = 1; i < pts.size(); i++) {
            float[] a = pts.get(i - 1), b = pts.get(i);
            if (b[2] == 1) continue; // yeni parça
            float d = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
            while (d > 0 && walked + d >= next) {
                float t = (next - walked) / d;
                label(name, new float[] { a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t }, 14 - road);
                next += 900;
            }
            walked += d;
        }
    }

    private void label(String text, float[] p, int rank) {
        if (p[0] < 0 || p[1] < 0 || p[0] >= EXTENT || p[1] >= EXTENT) return; // komşu karo yazar
        double n = 1 << z;
        labels.add(new Label(text, (x + p[0] / EXTENT) / n, (y + p[1] / EXTENT) / n, rank));
    }

    private static void geometry(Reader g, float k, Path path, boolean close, List<float[]> pts) {
        int cx = 0, cy = 0;
        while (g.more()) {
            int cmd = g.varint32(), id = cmd & 7, count = cmd >>> 3;
            if (id == 7) {
                if (path != null && close) path.close();
                continue;
            }
            for (int i = 0; i < count; i++) {
                cx += zig(g.varint32());
                cy += zig(g.varint32());
                if (pts != null) pts.add(new float[] { cx * k, cy * k, id == 1 ? 1 : 0 });
                if (path == null) continue;
                if (id == 1) path.moveTo(cx * k, cy * k);
                else path.lineTo(cx * k, cy * k);
            }
        }
    }

    private static int zig(int n) { return (n >>> 1) ^ -(n & 1); }

    /** En küçük protobuf okuyucu. */
    private static final class Reader {
        private final byte[] b;
        private int at;
        private final int end;
        Reader(byte[] b, int from, int end) {
            if (from < 0 || end < from || end > b.length) throw new IllegalArgumentException("Bozuk karo");
            this.b = b; at = from; this.end = end;
        }
        boolean more() { return at < end; }
        long varint() {
            long v = 0;
            for (int s = 0; s < 64; s += 7) {
                if (at >= end) throw new IllegalArgumentException("Bozuk karo");
                byte c = b[at++];
                v |= (long) (c & 0x7f) << s;
                if (c >= 0) return v;
            }
            throw new IllegalArgumentException("Bozuk karo");
        }
        int varint32() { return (int) varint(); }
        Reader sub() {
            int n = varint32();
            Reader r = new Reader(b, at, at + n);
            at += n;
            return r;
        }
        String string() {
            Reader r = sub();
            return new String(b, r.at, r.end - r.at, StandardCharsets.UTF_8);
        }
        void skip(int wire) {
            if (wire == 0) varint();
            else if (wire == 1) at += 8;
            else if (wire == 2) sub();
            else if (wire == 5) at += 4;
            else throw new IllegalArgumentException("Bozuk karo");
        }
    }
}
