package com.glass.headunit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * A station's picture as one rounded square: the logo on a light ground (so logos of any shape look alike), or, with
 * no logo, a coloured square with the station's initials.
 */
final class StationLogoView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private String name = "";
    private String logo = "";
    private Bitmap bitmap;
    private LogoFit.Plan plan = LogoFit.WHITE_FIT;
    private int ring;   // 0 for none, else the colour of an outline just inside the edge
    private float ringDp = 3f;

    StationLogoView(Context ctx) { super(ctx); }

    /** An outline in this colour around the picture (0 removes it): the station that plays, or the one picked to move. */
    void setRing(int color) { if (ring != color) { ring = color; invalidate(); } }

    void set(String name, String logo) {
        this.name = name == null ? "" : name;
        this.logo = logo == null ? "" : logo;
        bitmap = RadioLogos.cached(getContext(), this.logo);
        plan = LogoFit.plan(bitmap);
        if (bitmap == null && !this.logo.isEmpty()) {
            final String asked = this.logo;
            RadioLogos.load(getContext(), asked, b -> { if (b != null && asked.equals(StationLogoView.this.logo)) { bitmap = b; plan = LogoFit.plan(b); invalidate(); } });
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w, h) * 0.2f;
        rect.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(rect, r, r, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        if (bitmap != null) {
            LogoFit.draw(c, bitmap, plan, rect, paint);   // fills the square, or sits on a backing with room round it
        } else {
            int hue = StationLook.hue(name);
            paint.setColor(Color.HSVToColor(new float[]{hue, 0.42f, 0.38f}));
            c.drawRect(rect, paint);
            paint.setColor(Color.HSVToColor(new float[]{hue, 0.18f, 0.97f}));
            paint.setTextSize(Math.min(w, h) * 0.38f);
            paint.setFakeBoldText(true);
            paint.setTextAlign(Paint.Align.CENTER);
            String t = StationLook.initials(name);
            c.drawText(t, w / 2f, h / 2f - (paint.ascent() + paint.descent()) / 2f, paint);
        }
        c.restore();
        if (ring != 0) {
            float sw = ringDp * getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(sw);
            paint.setColor(ring);
            rect.set(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f);
            c.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
