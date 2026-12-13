package com.glass.headunit;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Three bars that rise and fall like a level meter: shown on the station that is playing. Still bars while paused. */
final class EqualizerView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean moving = true;

    EqualizerView(Context ctx, int color) {
        super(ctx);
        paint.setColor(color);
    }

    void setMoving(boolean m) { moving = m; invalidate(); }

    void setColor(int color) { paint.setColor(color); invalidate(); }

    /** Height of bar i (0..2) as a share of the view, at time ms. Pure so it can be tested. */
    static float level(int i, long ms, boolean moving) {
        if (!moving) return 0.55f;
        double phase = ms / (i == 0 ? 330.0 : i == 1 ? 250.0 : 410.0) + i * 1.7;
        return 0.25f + 0.75f * (float) (0.5 + 0.5 * Math.sin(phase));
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float bar = w / 5f, gap = bar / 2f;
        float x = (w - (3 * bar + 2 * gap)) / 2f;
        long t = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i < 3; i++) {
            float bh = h * level(i, t, moving);
            rect.set(x, h - bh, x + bar, h);
            c.drawRoundRect(rect, bar / 2f, bar / 2f, paint);
            x += bar + gap;
        }
        if (moving) postInvalidateOnAnimation();
    }
}
