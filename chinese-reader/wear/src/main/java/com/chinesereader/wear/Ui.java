package com.chinesereader.wear;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers for building the round-screen layouts in code. */
final class Ui {
    static final int[] TONE = {0, 0xFFFF6B6B, 0xFFFFAD4D, 0xFF5FD07A, 0xFF6FB2FF, 0xFF9DA0B3};
    static final int INK = 0xFFF2F2F5, MUT = 0xFFA1A1AA, CARD = 0xFF22222E, FIX = 0xFFFFB000;

    private Ui() { }

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static float size(Store s, float sp) { return sp * s.textSize() / 100f; }

    static int withAlpha(int color, int percent) {
        int a = Math.round(percent * 255 / 100f);
        return (a << 24) | (color & 0x00FFFFFF);
    }

    static boolean light(int c) {
        return 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c) > 150;
    }

    static GradientDrawable round(int color, float rDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, rDp));
        return g;
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** A pill button in the accent color (or a quiet one). */
    static Button button(Context c, String label, int bg, float sp) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(sp);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(light(bg) ? 0xFF111118 : Color.WHITE);
        b.setBackground(round(bg, 24, c));
        b.setStateListAnimator(null);
        b.setPadding(dp(c, 10), 0, dp(c, 10), 0);
        b.setMinHeight(dp(c, 44));
        b.setMinimumHeight(dp(c, 44));
        return b;
    }

    static LinearLayout.LayoutParams wrap(Context c, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topDp);
        return lp;
    }

    /** Pinyin with each syllable in its tone color. */
    static CharSequence pinyin(String py) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        if (py == null) return b;
        for (String syl : py.trim().split("\\s+")) {
            if (syl.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            int start = b.length();
            b.append(syl);
            int t = Dict.tone(syl);
            b.setSpan(new ForegroundColorSpan(TONE[Math.max(1, Math.min(5, t))]), start, b.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }
}
