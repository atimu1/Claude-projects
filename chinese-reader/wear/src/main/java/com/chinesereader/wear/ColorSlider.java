package com.chinesereader.wear;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.SeekBar;

/**
 * One slider that picks any color: white → greys → black → dark red, then the full rainbow.
 * Replaces the old rows of color circles.
 */
final class ColorSlider {
    static final int MAX = 1000;
    private static final int SEG = 125;
    /** The track, in the same evenly spaced steps that fromPos() uses. */
    static final int[] TRACK = {0xFFFFFFFF, 0xFF000000, 0xFFFF0000, 0xFFFFFF00, 0xFF00FF00,
            0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};

    interface Pick { void pick(int color); }

    private ColorSlider() { }

    static int fromPos(int v) {
        v = Math.max(0, Math.min(MAX, v));
        if (v <= SEG) {
            int g = Math.round(255f * (1f - v / (float) SEG));
            return Color.rgb(g, g, g);
        }
        if (v <= 2 * SEG) {
            int r = Math.round(255f * (v - SEG) / (float) SEG);
            return Color.rgb(r, 0, 0);
        }
        float hue = (v - 2 * SEG) * 360f / (MAX - 2 * SEG);
        return Color.HSVToColor(new float[]{hue % 360f, 1f, 1f});
    }

    /** Where a saved color sits on the slider (close enough for colors it can't make exactly). */
    static int toPos(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        if (hsv[1] < 0.2f) return Math.round((1f - hsv[2]) * SEG);
        if (hsv[2] < 0.75f && (hsv[0] < 15f || hsv[0] > 345f)) return SEG + Math.round(hsv[2] * SEG);
        return 2 * SEG + Math.round(hsv[0] / 360f * (MAX - 2 * SEG));
    }

    /**
     * A ready slider. onMove gets every color while dragging; onDone (may be null) runs when the
     * finger lifts.
     */
    static SeekBar make(Context ctx, int current, Pick onMove, Runnable onDone) {
        float d = ctx.getResources().getDisplayMetrics().density;
        SeekBar sb = new SeekBar(ctx);
        sb.setMax(MAX);
        sb.setProgress(toPos(current));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, TRACK);
        g.setCornerRadius(8 * d);
        sb.setProgressDrawable(g);
        sb.setMinimumHeight(Math.round(16 * d));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (user) onMove.pick(fromPos(v));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                if (onDone != null) onDone.run();
            }
        });
        return sb;
    }
}
