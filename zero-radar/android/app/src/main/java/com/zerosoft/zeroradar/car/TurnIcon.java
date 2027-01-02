package com.zerosoft.zeroradar.car;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Dönüş okları. type: Valhalla'nın dönüş numarası. */
final class TurnIcon {
    private static final int ARRIVE = 1000, ROUND = 1001;

    private TurnIcon() {}

    /** Dönüş açısı: 0 düz, + sağ, − sol. */
    static int angle(int type) {
        switch (type) {
            case 4: case 5: case 6: return ARRIVE;
            case 26: case 27: return ROUND;
            case 9: case 18: case 20: case 23: case 37: return 40;
            case 10: case 2: return 90;
            case 11: return 135;
            case 12: return 180;
            case 13: return -180;
            case 14: return -135;
            case 15: case 3: return -90;
            case 16: case 19: case 21: case 24: case 38: return -40;
            default: return 0;
        }
    }

    /** (x, y) merkezli, s kenarlı kareye çizer. */
    static void draw(Canvas c, float x, float y, float s, int type, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStrokeWidth(s * 0.13f);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);
        int a = angle(type);
        c.save();
        c.translate(x, y);
        Path path = new Path();
        if (a == ARRIVE) {
            p.setStyle(Paint.Style.FILL);
            pin(c, 0, s * 0.42f, s * 0.8f, color, 0);
        } else if (a == ROUND) {
            // Trafik soldan akar: göbek saat yönünde dönülür.
            float r = s * 0.24f, y0 = -s * 0.08f;
            path.moveTo(0, s * 0.45f);
            path.lineTo(0, y0 + r);
            path.arcTo(new RectF(-r, y0 - r, r, y0 + r), 90, 235);
            c.drawPath(path, p);
            head(c, p, r * 0.94f, y0 - r * 0.1f, 165, s * 0.9f);
        } else if (Math.abs(a) == 180) {
            float d = Math.signum(a) * s * 0.17f;
            path.moveTo(-d, s * 0.42f);
            path.lineTo(-d, -s * 0.15f);
            path.arcTo(new RectF(-Math.abs(d), -s * 0.32f, Math.abs(d), s * 0.02f), a > 0 ? 180 : 0, a > 0 ? 180 : -180);
            path.lineTo(d, s * 0.1f);
            c.drawPath(path, p);
            head(c, p, d, s * 0.12f, 180, s);
        } else {
            double rad = Math.toRadians(a);
            float base = a == 0 ? 0 : -Math.signum(a) * s * 0.14f, bend = a == 0 ? 0 : -s * 0.02f;
            float len = a == 0 ? s * 0.18f : s * 0.27f;
            float ex = base + (float) Math.sin(rad) * len, ey = bend - (float) Math.cos(rad) * len;
            path.moveTo(base, s * 0.42f);
            path.lineTo(base, bend);
            path.lineTo(ex, ey);
            c.drawPath(path, p);
            head(c, p, ex, ey, a, s);
        }
        c.restore();
    }

    private static void head(Canvas c, Paint p, float x, float y, float deg, float s) {
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        Path h = new Path();
        h.moveTo(0, -s * 0.24f);
        h.lineTo(s * 0.2f, s * 0.04f);
        h.lineTo(-s * 0.2f, s * 0.04f);
        h.close();
        Paint.Style old = p.getStyle();
        p.setStyle(Paint.Style.FILL);
        c.drawPath(h, p);
        p.setStyle(old);
        c.restore();
    }

    /** Ucu (x, y) noktasına değen iğne. hole: ortadaki deliğin rengi, 0 ise delik gerçekten boştur. */
    static void pin(Canvas c, float x, float y, float h, int color, int hole) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = h * 0.36f, cy = y - h + r;
        Path path = new Path();
        path.setFillType(Path.FillType.EVEN_ODD);
        path.arcTo(new RectF(x - r, cy - r, x + r, cy + r), 150, 240);
        path.lineTo(x, y);
        path.close();
        path.addCircle(x, cy, r * 0.42f, Path.Direction.CW);
        p.setColor(color);
        c.drawPath(path, p);
        if (hole == 0) return;
        p.setColor(hole);
        c.drawCircle(x, cy, r * 0.42f, p);
    }

    static Bitmap bitmap(int type, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        draw(new Canvas(b), px / 2f, px / 2f, px, type, 0xFFFFFFFF);
        return b;
    }
}
