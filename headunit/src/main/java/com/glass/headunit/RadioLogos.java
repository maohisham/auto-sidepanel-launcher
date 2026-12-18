package com.glass.headunit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Station logos for the built-in radio: fetched once, kept on disk (so they show with no signal), and shrunk to at most
 * 256 px. A station with no logo, or one that cannot be fetched, gets a small drawn radio symbol.
 */
final class RadioLogos {

    static final int MAX_PX = 256;
    private static final long MAX_BYTES = 4L * 1024 * 1024;
    private static final long RETRY_AFTER_FAIL_MS = 5 * 60_000L;

    private static final Map<String, Bitmap> MEMORY = new HashMap<>();
    private static final Map<String, Long> FAILED = new HashMap<>();   // address -> when it last failed
    private static Bitmap glyph;

    private RadioLogos() { }

    /** The largest power of two to shrink by so neither side stays over max. Pure. */
    static int sampleSize(int width, int height, int max) {
        int s = 1;
        while (max > 0 && (width / (s * 2) >= max || height / (s * 2) >= max)) s *= 2;
        return s;
    }

    /** The file name a logo address is kept under on disk. Pure. */
    static String fileName(String url) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(url.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return Integer.toHexString(url.hashCode()); }
    }

    /** The logo if it is already in memory or on disk (a quick read), else null. Call from the main thread only for small files. */
    static synchronized Bitmap cached(Context ctx, String url) {
        if (url == null || url.isEmpty()) return null;
        Bitmap b = MEMORY.get(url);
        if (b != null) return b;
        File f = new File(dir(ctx), fileName(url));
        if (!f.exists()) f = new File(new File(ctx.getCacheDir(), "radio-logos"), fileName(url));   // where earlier versions kept them
        if (!f.exists()) return null;
        b = decode(f);
        if (b != null) MEMORY.put(url, b);
        return b;
    }

    /** Gets the logo (disk, else the network) on a worker thread and hands it to done on the main thread; null when it cannot be had. */
    static void load(Context ctx, String url, Consumer<Bitmap> done) {
        final Context app = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        if (url == null || url.isEmpty()) { done.accept(null); return; }
        new Thread(() -> {
            Bitmap b = cached(app, url);
            if (b == null && !recentlyFailed(url)) {
                b = download(app, url);
                if (b == null) markFailed(url);
            }
            final Bitmap result = b;
            main.post(() -> done.accept(result));
        }, "radio-logo").start();
    }

    private static synchronized boolean recentlyFailed(String url) {
        Long t = FAILED.get(url);
        return t != null && System.currentTimeMillis() - t < RETRY_AFTER_FAIL_MS;
    }

    private static synchronized void markFailed(String url) { FAILED.put(url, System.currentTimeMillis()); }

    private static File dir(Context ctx) {
        File d = new File(ctx.getApplicationContext().getFilesDir(), "radio-logos");   // not the cache dir: the system may empty that when storage is low
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Whether this address gives a picture (fetches it now, so not on the main thread); the picture is kept for later. */
    static boolean works(Context ctx, String url) { return url != null && !url.isEmpty() && download(ctx, url) != null; }

    private static Bitmap download(Context ctx, String url) {
        try {
            String u = url;
            HttpURLConnection c = null;
            for (int hop = 0; hop < 4; hop++) {   // follow a few redirects, also from http to https, which the system will not do by itself
                c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                c.setInstanceFollowRedirects(false);
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) { u = new URL(new URL(u), c.getHeaderField("Location")).toString(); c.disconnect(); continue; }
                if (code != 200) return null;
                break;
            }
            byte[] data;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > MAX_BYTES) return null; }
                data = out.toByteArray();
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            if (bounds.outWidth <= 0) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_PX);
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (b == null) return null;
            try (FileOutputStream fo = new FileOutputStream(new File(dir(ctx), fileName(url)))) { b.compress(Bitmap.CompressFormat.PNG, 100, fo); }
            synchronized (RadioLogos.class) { MEMORY.put(url, b); }
            return b;
        } catch (Exception e) {
            Spike.log("radio: logo not loaded (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }

    private static Bitmap decode(File f) {
        try { return BitmapFactory.decodeFile(f.getPath()); } catch (RuntimeException e) { return null; }
    }

    /** Puts the station's logo in the picture: the radio symbol at once, the logo as soon as it is on the unit. */
    static void show(final android.widget.ImageView iv, Context ctx, String logo) {
        Bitmap have = cached(ctx, logo);
        iv.setImageBitmap(have != null ? have : glyph());
        if (have == null && logo != null && !logo.isEmpty()) load(ctx, logo, b -> { if (b != null) iv.setImageBitmap(b); });
    }

    /** A small drawn radio symbol, the same for every station without a logo. */
    static synchronized Bitmap glyph() {
        if (glyph != null) return glyph;
        int s = 192;
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF2C2D30);
        c.drawRoundRect(new RectF(0, 0, s, s), 36, 36, p);
        p.setColor(0xFFBDC1C6);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(8);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(s * 0.62f, s * 0.20f, s * 0.78f, s * 0.08f, p);                       // the aerial
        c.drawRoundRect(new RectF(s * 0.18f, s * 0.30f, s * 0.82f, s * 0.80f), 16, 16, p);   // the set
        c.drawCircle(s * 0.38f, s * 0.55f, s * 0.11f, p);                                   // the speaker
        c.drawLine(s * 0.58f, s * 0.46f, s * 0.72f, s * 0.46f, p);                          // the dial
        c.drawLine(s * 0.58f, s * 0.58f, s * 0.72f, s * 0.58f, p);
        glyph = b;
        return b;
    }

    /** The logo on a white rounded square with a little room round it (for the media session's picture), so a transparent logo is not left on a dark ground. */
    static Bitmap onWhite(Bitmap logo) {
        if (logo == null) return null;
        int side = 256;
        Bitmap out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(new RectF(0, 0, side, side), side * 0.2f, side * 0.2f, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        LogoFit.draw(c, logo, LogoFit.plan(logo), new RectF(0, 0, side, side), p);
        return out;
    }
}
