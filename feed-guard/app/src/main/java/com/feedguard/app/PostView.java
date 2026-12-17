package com.feedguard.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

import java.util.Random;

/** One Instagram-style post: header, a drawn scene with the text on it, icons and caption. */
final class PostView extends View {
    private Feed.Post post;
    private int bg = 0xFFFFFFFF;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    // Sky colors: top, bottom, and the color of the land or water in front.
    private static final int[][] SKIES = {
            {0xFF1A2A6C, 0xFFFDBB2D, 0xFF2B1B3D},   // dawn
            {0xFF0F2027, 0xFF2C5364, 0xFF0B1A22},   // deep blue
            {0xFF355C7D, 0xFFF67280, 0xFF2A1E3B},   // dusk pink
            {0xFF56CCF2, 0xFFD6F3FF, 0xFF2F6B4F},   // clear day
            {0xFF0B0F2E, 0xFF3A1C71, 0xFF07081A},   // night violet
            {0xFFFF512F, 0xFFF09819, 0xFF3B1F1F},   // blaze
            {0xFF134E5E, 0xFF71B280, 0xFF0D2E2A},   // aurora green
            {0xFF614385, 0xFF516395, 0xFF1C1A33},   // lavender
    };

    PostView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    private boolean fb;

    /** fb: draw it like a Facebook post instead of an Instagram one. */
    void bind(Feed.Post post, int bg, boolean fb) {
        boolean relayout = this.fb != fb;
        this.post = post;
        this.bg = bg;
        this.fb = fb;
        if (relayout) requestLayout();
        invalidate();
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (fb) setMeasuredDimension(w, (int) (d * 92 + w * 1.05f + d * 82));
        else setMeasuredDimension(w, (int) (d * 56 + w * 1.15f + d * 78));
    }

    @Override protected void onDraw(Canvas c) {
        if (post == null) return;
        if (fb) { drawFacebook(c); return; }
        int w = getWidth();
        float head = d * 56, img = w * 1.15f;
        c.drawColor(bg | 0xFF000000);
        int ink = Look.ink(bg), muted = Look.muted(bg);

        // Header: ring avatar and handle.
        float cx = d * 30, cy = head / 2, rad = d * 16;
        p.setShader(new LinearGradient(cx - rad, cy + rad, cx + rad, cy - rad,
                new int[]{0xFFFEDA75, 0xFFD62976, 0xFF4F5BD5}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, p);
        p.setShader(null);
        p.setColor(bg | 0xFF000000);
        c.drawCircle(cx, cy, rad - d * 2.5f, p);
        p.setColor(skies()[1]);
        c.drawCircle(cx, cy, rad - d * 4.5f, p);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize(d * 14);
        tp.setColor(ink);
        tp.setShadowLayer(0, 0, 0, 0);
        c.drawText(post.handle, d * 56, cy + d * 5, tp);
        p.setColor(muted);
        for (int i = 0; i < 3; i++) c.drawCircle(w - d * 20, cy - d * 6 + i * d * 6, d * 1.8f, p);

        drawPicture(c, w, head, img);

        // Icons: heart, comment, send, bookmark.
        float iy = head + img + d * 22;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d * 2);
        p.setColor(ink);
        Path heart = new Path();
        float hx = d * 22, s = d * 10;
        heart.moveTo(hx, iy + s * 0.9f);
        heart.cubicTo(hx - s * 1.6f, iy - s * 0.2f, hx - s * 0.7f, iy - s * 1.3f, hx, iy - s * 0.4f);
        heart.cubicTo(hx + s * 0.7f, iy - s * 1.3f, hx + s * 1.6f, iy - s * 0.2f, hx, iy + s * 0.9f);
        c.drawPath(heart, p);
        c.drawCircle(d * 58, iy, d * 9, p);
        Path send = new Path();
        send.moveTo(d * 84, iy - d * 8);
        send.lineTo(d * 104, iy - d * 8);
        send.lineTo(d * 92, iy + d * 10);
        send.close();
        c.drawPath(send, p);
        Path mark = new Path();
        mark.moveTo(w - d * 28, iy - d * 10);
        mark.lineTo(w - d * 14, iy - d * 10);
        mark.lineTo(w - d * 14, iy + d * 10);
        mark.lineTo(w - d * 21, iy + d * 4);
        mark.lineTo(w - d * 28, iy + d * 10);
        mark.close();
        c.drawPath(mark, p);
        p.setStyle(Paint.Style.FILL);

        // Caption.
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize(d * 13);
        tp.setColor(ink);
        float ty = head + img + d * 56;
        c.drawText(post.handle, d * 12, ty, tp);
        float hw = tp.measureText(post.handle + "  ");
        tp.setTypeface(Typeface.DEFAULT);
        tp.setColor(muted);
        String cap = post.caption;
        while (cap.length() > 3 && tp.measureText(cap) > w - hw - d * 24)
            cap = cap.substring(0, cap.length() - 4) + "…";
        c.drawText(cap, d * 12 + hw, ty, tp);
    }

    /** The picture (AI image or drawn scene) with the words on it, at y = top. */
    private void drawPicture(Canvas c, int w, float top, float img) {
        c.save();
        c.clipRect(0, top, w, top + img);
        c.translate(0, top);
        android.graphics.Bitmap bmp = post.image == null ? null : bitmap(post.image);
        if (bmp != null) {
            // Center-crop the AI picture into the frame.
            float scale = Math.max(w / (float) bmp.getWidth(), img / bmp.getHeight());
            float bw = bmp.getWidth() * scale, bh = bmp.getHeight() * scale;
            RectF dst = new RectF((w - bw) / 2, (img - bh) / 2, (w + bw) / 2, (img + bh) / 2);
            p.setFilterBitmap(true);
            c.drawBitmap(bmp, null, dst, p);
        } else {
            drawScene(c, w, img);
        }
        drawWords(c, w, img);
        c.restore();
    }

    /** Facebook look: page name and time, post text above the picture, reactions, Like / Comment / Share. */
    private void drawFacebook(Canvas c) {
        int w = getWidth();
        c.drawColor(bg | 0xFF000000);
        int ink = Look.ink(bg), muted = Look.muted(bg);
        tp.setShadowLayer(0, 0, 0, 0);
        String name = Feed.displayName(post.handle);

        // Header: round avatar with an initial, name, "time · globe", menu and close.
        float cx = d * 32, cy = d * 32, rad = d * 20;
        p.setColor(skies()[1]);
        c.drawCircle(cx, cy, rad, p);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize(d * 18);
        tp.setColor(0xFFFFFFFF);
        String initial = name.substring(0, 1).toUpperCase();
        c.drawText(initial, cx - tp.measureText(initial) / 2, cy + d * 6.5f, tp);
        tp.setTextSize(d * 15);
        tp.setColor(ink);
        c.drawText(fit(name, w - d * 130), d * 62, d * 28, tp);
        tp.setTypeface(Typeface.DEFAULT);
        tp.setTextSize(d * 12.5f);
        tp.setColor(muted);
        long h = Math.abs(post.seed);
        String when = (h % 5 == 0) ? "Just now" : (1 + h % 11) + "h";
        c.drawText(when + " · 🌐", d * 62, d * 47, tp);
        tp.setTextSize(d * 18);
        c.drawText("⋯", w - d * 64, d * 36, tp);
        c.drawText("✕", w - d * 30, d * 36, tp);

        // Post text above the picture.
        tp.setTextSize(d * 15);
        tp.setColor(ink);
        c.drawText(fit(post.caption, w - d * 24), d * 12, d * 78, tp);

        float top = d * 92, img = w * 1.05f;
        drawPicture(c, w, top, img);

        // Reactions and counts.
        float ry = top + img + d * 20;
        p.setColor(0xFF1877F2);
        c.drawCircle(d * 20, ry, d * 9, p);
        p.setColor(0xFFF33E58);
        c.drawCircle(d * 34, ry, d * 9, p);
        tp.setTextSize(d * 10);
        c.drawText("👍", d * 20 - tp.measureText("👍") / 2, ry + d * 3.5f, tp);
        c.drawText("❤️", d * 34 - tp.measureText("❤️") / 2, ry + d * 3.5f, tp);
        tp.setTextSize(d * 13);
        tp.setColor(muted);
        c.drawText(count(100 + h % 4900), d * 50, ry + d * 4.5f, tp);
        String right = (5 + (h / 7) % 300) + " comments · " + (1 + (h / 11) % 90) + " shares";
        c.drawText(right, w - d * 12 - tp.measureText(right), ry + d * 4.5f, tp);

        // Divider, then the action row.
        float dy = top + img + d * 38;
        p.setColor((muted & 0x00FFFFFF) | 0x44000000);
        c.drawRect(d * 12, dy, w - d * 12, dy + Math.max(1, d * 0.8f), p);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize(d * 14);
        tp.setColor(muted);
        String[] acts = {"👍  Like", "💬  Comment", "↗  Share"};
        for (int i = 0; i < 3; i++) {
            float colX = w * (i + 0.5f) / 3f;
            c.drawText(acts[i], colX - tp.measureText(acts[i]) / 2, dy + d * 28, tp);
        }
        tp.setTypeface(Typeface.DEFAULT);
    }

    private String fit(String s, float max) {
        if (tp.measureText(s) <= max) return s;
        while (s.length() > 2 && tp.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static String count(long n) {
        return n >= 1000 ? String.format(java.util.Locale.US, "%.1fK", n / 1000.0) : String.valueOf(n);
    }

    private static final android.util.LruCache<String, android.graphics.Bitmap> CACHE =
            new android.util.LruCache<String, android.graphics.Bitmap>(24 * 1024 * 1024) {
                @Override protected int sizeOf(String k, android.graphics.Bitmap b) { return b.getByteCount(); }
            };

    private static android.graphics.Bitmap bitmap(String path) {
        android.graphics.Bitmap b = CACHE.get(path);
        if (b == null) {
            b = android.graphics.BitmapFactory.decodeFile(path);
            if (b != null) CACHE.put(path, b);
        }
        return b;
    }

    private int[] skies() {
        return SKIES[(int) ((post.seed >>> 8) % SKIES.length)];
    }

    private void drawScene(Canvas c, int w, float h) {
        Random r = new Random(post.seed);
        int[] sky = skies();
        int scene = post.scene;
        if (scene == Feed.NIGHT) sky = new int[]{0xFF05061A, 0xFF1B2459, 0xFF04050F};
        p.setShader(new LinearGradient(0, 0, 0, h, sky[0], sky[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        float horizon = h * (0.55f + r.nextFloat() * 0.12f);

        // Sun or moon with a glow.
        float sx = w * (0.25f + r.nextFloat() * 0.5f), sy = horizon - h * (0.12f + r.nextFloat() * 0.18f);
        float sr = w * 0.09f;
        int sunColor = scene == Feed.NIGHT ? 0xFFF4F1DE : 0xFFFFF1C1;
        p.setShader(new RadialGradient(sx, sy, sr * 4, (sunColor & 0x00FFFFFF) | 0x66000000, 0,
                Shader.TileMode.CLAMP));
        c.drawCircle(sx, sy, sr * 4, p);
        p.setShader(null);
        p.setColor(sunColor);
        c.drawCircle(sx, sy, sr, p);

        if (scene == Feed.NIGHT || scene == Feed.SKY) {
            p.setColor(0xCCFFFFFF);
            int n = scene == Feed.NIGHT ? 120 : 0;
            for (int i = 0; i < n; i++)
                c.drawCircle(r.nextFloat() * w, r.nextFloat() * horizon, d * (0.5f + r.nextFloat() * 1.3f), p);
        }

        int land = sky[2];
        switch (scene) {
            case Feed.MOUNTAIN:
            case Feed.NIGHT:
                ridge(c, r, w, h, horizon - h * 0.12f, h * 0.22f, blend(land, sky[1], 0.55f), 5);
                ridge(c, r, w, h, horizon - h * 0.04f, h * 0.16f, blend(land, sky[1], 0.3f), 7);
                ridge(c, r, w, h, horizon + h * 0.06f, h * 0.10f, land, 9);
                break;
            case Feed.OCEAN:
            case Feed.SUNRISE:
                ridge(c, r, w, h, horizon - h * 0.02f, h * 0.06f, blend(land, sky[1], 0.5f), 4);
                p.setShader(new LinearGradient(0, horizon, 0, h, blend(sky[1], land, 0.3f), land,
                        Shader.TileMode.CLAMP));
                c.drawRect(0, horizon, w, h, p);
                p.setShader(null);
                p.setColor((sunColor & 0x00FFFFFF) | 0x55000000);
                for (int i = 0; i < 14; i++) {
                    float y = horizon + (h - horizon) * (i + 1) / 15f;
                    float half = w * 0.04f + i * w * 0.012f;
                    c.drawRect(sx - half, y, sx + half, y + d * 2, p);
                }
                break;
            case Feed.CITY: {
                ridge(c, r, w, h, horizon, h * 0.05f, blend(land, sky[1], 0.4f), 3);
                float x = 0;
                while (x < w) {
                    float bw = w * (0.06f + r.nextFloat() * 0.08f);
                    float bh = h * (0.12f + r.nextFloat() * 0.32f);
                    p.setColor(blend(land, 0xFF000000, r.nextFloat() * 0.3f));
                    c.drawRect(x, horizon + h * 0.08f - bh, x + bw, h, p);
                    p.setColor(0xAAFFE7A3);
                    for (float wy = horizon + h * 0.08f - bh + d * 6; wy < h - d * 6; wy += d * 9)
                        for (float wx = x + d * 4; wx < x + bw - d * 5; wx += d * 7)
                            if (r.nextFloat() < 0.35f) c.drawRect(wx, wy, wx + d * 3, wy + d * 4, p);
                    x += bw + d * 2;
                }
                p.setColor(land);
                c.drawRect(0, horizon + h * 0.08f, w, h, p);
                break;
            }
            case Feed.FOREST:
                ridge(c, r, w, h, horizon - h * 0.05f, h * 0.10f, blend(land, sky[1], 0.5f), 5);
                p.setColor(land);
                c.drawRect(0, horizon + h * 0.05f, w, h, p);
                for (int layer = 0; layer < 2; layer++) {
                    int col = layer == 0 ? blend(land, sky[1], 0.3f) : land;
                    for (float x = -d * 10; x < w + d * 10; x += d * (14 + r.nextInt(14))) {
                        float th = h * (0.14f + r.nextFloat() * 0.14f) * (layer == 0 ? 0.8f : 1.1f);
                        float base = horizon + h * (layer == 0 ? 0.06f : 0.14f);
                        Path t = new Path();
                        t.moveTo(x, base - th);
                        t.lineTo(x - th * 0.28f, base);
                        t.lineTo(x + th * 0.28f, base);
                        t.close();
                        p.setColor(col);
                        c.drawPath(t, p);
                    }
                }
                break;
            case Feed.ROAD: {
                ridge(c, r, w, h, horizon - h * 0.06f, h * 0.12f, blend(land, sky[1], 0.45f), 5);
                p.setColor(blend(land, sky[1], 0.15f));
                c.drawRect(0, horizon, w, h, p);
                Path road = new Path();
                road.moveTo(w * 0.48f, horizon);
                road.lineTo(w * 0.52f, horizon);
                road.lineTo(w * 0.95f, h);
                road.lineTo(w * 0.05f, h);
                road.close();
                p.setColor(0xFF2B2B2E);
                c.drawPath(road, p);
                p.setColor(0xFFF2D16B);
                for (int i = 0; i < 8; i++) {
                    float t0 = (float) Math.pow(i / 8f, 1.6), t1 = (float) Math.pow((i + 0.5f) / 8f, 1.6);
                    float y0 = horizon + (h - horizon) * t0, y1 = horizon + (h - horizon) * t1;
                    float hw0 = d * 0.6f + t0 * d * 4, hw1 = d * 0.6f + t1 * d * 4;
                    Path dash = new Path();
                    dash.moveTo(w / 2f - hw0, y0);
                    dash.lineTo(w / 2f + hw0, y0);
                    dash.lineTo(w / 2f + hw1, y1);
                    dash.lineTo(w / 2f - hw1, y1);
                    dash.close();
                    c.drawPath(dash, p);
                }
                break;
            }
            case Feed.LIGHTHOUSE: {
                p.setColor(blend(land, sky[1], 0.25f));
                c.drawRect(0, horizon, w, h, p);
                float lx = w * 0.72f, top = horizon - h * 0.30f;
                p.setColor(0x33FFF6C8);
                Path beam = new Path();
                beam.moveTo(lx, top + d * 6);
                beam.lineTo(-w * 0.1f, top - h * 0.12f);
                beam.lineTo(-w * 0.1f, top + h * 0.10f);
                beam.close();
                c.drawPath(beam, p);
                ridge(c, r, w, h, horizon + h * 0.04f, h * 0.05f, land, 4);
                Path tower = new Path();
                tower.moveTo(lx - w * 0.035f, top + d * 10);
                tower.lineTo(lx + w * 0.035f, top + d * 10);
                tower.lineTo(lx + w * 0.055f, horizon + h * 0.05f);
                tower.lineTo(lx - w * 0.055f, horizon + h * 0.05f);
                tower.close();
                p.setColor(0xFFF1ECE2);
                c.drawPath(tower, p);
                p.setColor(0xFFC1121F);
                for (int i = 1; i < 4; i += 2) {
                    float y0 = top + d * 10 + (horizon - top) * i / 5f;
                    c.drawRect(lx - w * 0.05f, y0, lx + w * 0.05f, y0 + (horizon - top) / 7f, p);
                }
                p.setColor(0xFFFFF3B0);
                c.drawCircle(lx, top + d * 4, d * 7, p);
                break;
            }
            default: { // open sky with clouds and birds
                p.setColor(0x66FFFFFF);
                for (int i = 0; i < 6; i++) {
                    float cx = r.nextFloat() * w, cy = r.nextFloat() * horizon * 0.9f, cw = w * (0.1f + r.nextFloat() * 0.15f);
                    c.drawOval(new RectF(cx - cw, cy - cw * 0.22f, cx + cw, cy + cw * 0.22f), p);
                }
                ridge(c, r, w, h, horizon + h * 0.1f, h * 0.08f, land, 6);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(d * 2);
                p.setColor(0xDD1A1A1A);
                for (int i = 0; i < 7; i++) {
                    float bx = w * (0.2f + r.nextFloat() * 0.6f), by = horizon * (0.25f + r.nextFloat() * 0.5f);
                    float bw = d * (6 + r.nextFloat() * 6);
                    Path b = new Path();
                    b.moveTo(bx - bw, by - bw * 0.4f);
                    b.quadTo(bx - bw * 0.4f, by - bw * 0.5f, bx, by);
                    b.quadTo(bx + bw * 0.4f, by - bw * 0.5f, bx + bw, by - bw * 0.4f);
                    c.drawPath(b, p);
                }
                p.setStyle(Paint.Style.FILL);
            }
        }
    }

    /** A jagged band of hills from x=0 to x=w, filled down to the bottom. */
    private void ridge(Canvas c, Random r, int w, float h, float base, float amp, int color, int peaks) {
        Path path = new Path();
        path.moveTo(0, h);
        path.lineTo(0, base - r.nextFloat() * amp * 0.5f);
        for (int i = 1; i <= peaks; i++) {
            float x = w * i / (float) peaks;
            float midX = x - w / (2f * peaks);
            path.lineTo(midX, base - amp * (0.4f + r.nextFloat() * 0.6f));
            path.lineTo(x, base - r.nextFloat() * amp * 0.4f);
        }
        path.lineTo(w, h);
        path.close();
        p.setColor(color);
        c.drawPath(path, p);
    }

    private void drawWords(Canvas c, int w, float h) {
        // Soft dark band behind the words so they read on any scene.
        p.setShader(new LinearGradient(0, h * 0.15f, 0, h * 0.85f,
                new int[]{0x00000000, 0x66000000, 0x00000000}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        tp.setColor(0xFFFFFFFF);
        tp.setShadowLayer(d * 6, 0, d * 2, 0xAA000000);
        int width = (int) (w - d * 48);
        StaticLayout lay = null;
        for (float size = 30; size >= 15; size -= 1) {
            tp.setTextSize(d * size);
            lay = StaticLayout.Builder.obtain(post.text, 0, post.text.length(), tp, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(0, 1.08f)
                    .build();
            if (lay.getHeight() < h * 0.62f) break;
        }
        c.save();
        c.translate(d * 24, (h - lay.getHeight()) / 2f);
        lay.draw(c);
        c.restore();
        tp.setShadowLayer(0, 0, 0, 0);
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8)
                | (int) (ab + (bb - ab) * t);
    }
}
