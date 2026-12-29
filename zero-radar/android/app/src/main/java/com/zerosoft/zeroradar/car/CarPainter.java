package com.zerosoft.zeroradar.car;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Araba ekranını çizer: önde yol, yaklaşan noktalar, hız ve limit levhası. İki Android Auto sürümü de bunu kullanır. */
public final class CarPainter {
    static final int ASPHALT = 0xFF1D2225, LANE = 0xFF2A3135, PAINT = 0xFFF5F3EC, DIM = 0xFFA3ADB1;
    static final int GREEN = 0xFF00623B, YELLOW = 0xFFFFD23F, RED = 0xFFD6212C;
    private static final double SHOWN_M = 1000;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Typeface bold = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    public void draw(Canvas c, float left, float top, float right, float bottom, CarView v) {
        c.drawColor(ASPHALT);
        float w = right - left, h = bottom - top;
        if (w <= 0 || h <= 0) return;
        if (w > h * 1.25f) {
            float split = left + w * 0.42f, m = h * 0.06f;
            road(c, split, top, right, bottom, v);
            plate(c, left + m, top + m, split - m, top + h * 0.42f, v);
            speed(c, left + m, bottom - m, h * 0.36f, v);
        } else {
            float m = w * 0.05f;
            road(c, left, top, right, bottom, v);
            plate(c, left + m, top + m, right - m, top + h * 0.27f, v);
            speed(c, left + m, bottom - m, h * 0.25f, v);
        }
    }

    private void road(Canvas c, float l, float t, float r, float b, CarView v) {
        c.save();
        c.clipRect(l, t, r, b);
        float w = r - l, h = b - t, cx = (l + r) / 2, cy = t + h * 0.84f, scale = (float) (h * 0.56f / SHOWN_M);
        float half = Math.min(w, h) * 0.11f;
        fill(LANE);
        c.drawRect(cx - half, t, cx + half, b, p);
        fill(DIM);
        for (float y = t; y < b; y += h * 0.09f) c.drawRect(cx - h * 0.005f, y, cx + h * 0.005f, y + h * 0.045f, p);
        // Mesafe yayları: 250, 500 ve 1000 m
        for (int m : new int[] { 250, 500, 1000 }) {
            float rad = m * scale;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(h * 0.004f);
            p.setColor(0x55A3ADB1);
            box.set(cx - rad, cy - rad, cx + rad, cy + rad);
            c.drawArc(box, 200, 140, false, p);
        }
        if (v.hasFix) {
            // Uzaktakiler önce çizilir ki en yakındaki üstte kalsın.
            for (int i = v.items.size() - 1; i >= 0; i--) {
                CarView.Item it = v.items.get(i);
                if (it.distance > SHOWN_M * 1.2) continue;
                double a = Math.toRadians(it.angle);
                float x = cx + (float) (Math.sin(a) * it.distance) * scale, y = cy - (float) (Math.cos(a) * it.distance) * scale;
                sign(c, x, y, Math.min(w, h) * (it == v.next ? 0.075f : 0.05f), it);
            }
        }
        float s = Math.min(w, h) * 0.06f;
        path.reset();
        path.moveTo(cx, cy - s);
        path.lineTo(cx + s * 0.75f, cy + s * 0.8f);
        path.lineTo(cx, cy + s * 0.4f);
        path.lineTo(cx - s * 0.75f, cy + s * 0.8f);
        path.close();
        fill(YELLOW);
        c.drawPath(path, p);
        c.restore();
    }

    /** Üstteki levha: sıradaki nokta ve mesafesi. Limit aşılıyorsa kırmızıya döner. */
    private void plate(Canvas c, float l, float t, float r, float b, CarView v) {
        float h = b - t, rad = h * 0.14f;
        fill(v.over ? RED : GREEN);
        box.set(l, t, r, b);
        c.drawRoundRect(box, rad, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(h * 0.03f);
        p.setColor(PAINT);
        float in = h * 0.06f;
        box.set(l + in, t + in, r - in, b - in);
        c.drawRoundRect(box, rad * 0.7f, rad * 0.7f, p);

        float x = l + h * 0.2f, end = r - h * 0.2f;
        if (v.hasFix && v.next != null) {
            float sr = h * 0.31f;
            sign(c, x + sr, t + h / 2, sr, v.next);
            x += sr * 2 + h * 0.18f;
            text(c, CarView.distanceText(v.next.distance), x, t + h * 0.55f, end - x, h * 0.44f, v.over ? PAINT : YELLOW);
            text(c, v.over ? "Yavaşla" : name(v.next), x, t + h * 0.82f, end - x, h * 0.22f, PAINT);
        } else {
            text(c, v.title(), x, t + h * 0.62f, end - x, h * 0.36f, v.running ? YELLOW : PAINT);
        }
    }

    private void speed(Canvas c, float l, float b, float size, CarView v) {
        if (!v.running) return;
        String s = v.speedKmh == null ? "–" : String.valueOf(v.speedKmh);
        text(c, s, l, b - size * 0.3f, size * 2, size, v.over ? 0xFFFF6B70 : PAINT);
        text(c, "km/sa", l, b, size * 2, size * 0.24f, DIM);
    }

    private static String name(CarView.Item it) {
        return "camera".equals(it.point.type) ? "Hız kamerası" : CarView.label(it.point);
    }

    /** Limit varsa hız levhası, yoksa üçgen uyarı levhası. */
    private void sign(Canvas c, float x, float y, float r, CarView.Item it) {
        if (it.point.limit != null || "camera".equals(it.point.type)) {
            fill(RED);
            c.drawCircle(x, y, r, p);
            fill(0xFFFFFFFF);
            c.drawCircle(x, y, r * 0.78f, p);
            String s = it.point.limit != null ? String.valueOf(it.point.limit) : "?";
            fill(0xFF14181A);
            p.setTypeface(bold);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(r * (s.length() > 2 ? 0.78f : 1.05f));
            c.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p);
            return;
        }
        triangle(x, y, r * 1.1f);
        fill(RED);
        c.drawPath(path, p);
        triangle(x, y + r * 0.06f, r * 0.72f);
        fill(0xFFFFFFFF);
        c.drawPath(path, p);
        fill(0xFF14181A);
        p.setTypeface(bold);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(r * 0.85f);
        c.drawText("!", x, y + r * 0.42f, p);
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

    /** Sola yaslı yazı; sığmazsa küçülür. */
    private void text(Canvas c, String s, float x, float baseline, float maxWidth, float size, int color) {
        fill(color);
        p.setTypeface(bold);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(size);
        float w = p.measureText(s);
        if (w > maxWidth) p.setTextSize(size * maxWidth / w);
        c.drawText(s, x, baseline, p);
    }
}
