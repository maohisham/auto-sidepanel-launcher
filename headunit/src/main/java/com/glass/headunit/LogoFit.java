package com.glass.headunit;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * How a station's logo sits in its rounded square. A picture with its own solid background and a near-square shape fills
 * the whole square (no frame). Anything else (transparent, or wide) sits on a backing with a little room round it: white
 * for a transparent logo, the picture's own edge colour for a solid one.
 */
final class LogoFit {

    /** What to draw: the backing colour behind the logo and whether the logo fills the square. */
    static final class Plan {
        final int backing;
        final boolean bleed;
        Plan(int backing, boolean bleed) { this.backing = backing; this.bleed = bleed; }
    }

    static final Plan WHITE_FIT = new Plan(0xFFFFFFFF, false);

    private LogoFit() { }

    /** Decides from sampled border pixels (ARGB) of a picture w by h. Pure. */
    static Plan plan(int[] edge, int w, int h) {
        if (edge == null || edge.length == 0 || w <= 0 || h <= 0) return WHITE_FIT;
        long r = 0, g = 0, b = 0;
        int solid = 0;
        for (int p : edge) {
            if ((p >>> 24) >= 235) { solid++; r += (p >> 16) & 0xFF; g += (p >> 8) & 0xFF; b += p & 0xFF; }
        }
        if (solid < edge.length * 0.9) return WHITE_FIT;   // a transparent edge: white behind, room round the logo
        int back = 0xFF000000 | ((int) (r / solid) << 16) | ((int) (g / solid) << 8) | (int) (b / solid);
        float aspect = (float) w / h;
        return new Plan(back, aspect >= 0.8f && aspect <= 1.25f);
    }

    /** About 4 x 48 pixels along the border of the picture. */
    static int[] sampleEdge(Bitmap bm) {
        int w = bm.getWidth(), h = bm.getHeight(), n = 48;
        int[] out = new int[4 * n];
        for (int i = 0; i < n; i++) {
            int x = Math.min(w - 1, i * w / n), y = Math.min(h - 1, i * h / n);
            out[i] = bm.getPixel(x, 0);
            out[n + i] = bm.getPixel(x, h - 1);
            out[2 * n + i] = bm.getPixel(0, y);
            out[3 * n + i] = bm.getPixel(w - 1, y);
        }
        return out;
    }

    static Plan plan(Bitmap bm) { return bm == null ? WHITE_FIT : plan(sampleEdge(bm), bm.getWidth(), bm.getHeight()); }

    /** Draws the backing over the whole rect (the caller clips the corners), then the logo by the plan. */
    static void draw(Canvas c, Bitmap bm, Plan plan, RectF rect, Paint paint) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(plan.backing);
        c.drawRect(rect, paint);
        float w = rect.width(), h = rect.height();
        float inset = plan.bleed ? 0f : Math.min(w, h) * 0.10f;
        float bw = bm.getWidth(), bh = bm.getHeight();
        float aw = w - 2 * inset, ah = h - 2 * inset;
        float scale = plan.bleed ? Math.max(aw / bw, ah / bh) : Math.min(aw / bw, ah / bh);
        float dw = bw * scale, dh = bh * scale;
        float cx = rect.left + w / 2f, cy = rect.top + h / 2f;
        paint.setFilterBitmap(true);
        paint.setColor(0xFFFFFFFF);
        c.save();
        c.clipRect(rect);
        c.drawBitmap(bm, null, new RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f), paint);
        c.restore();
    }
}
