package com.staypayout.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

/** Applies the chosen look to app screens. Views are styled by their android:tag. */
final class Ui {
    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable round(Context c, int fill, float radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(dp(c, 1), stroke);
        return g;
    }

    @SuppressWarnings("deprecation")
    /** App background, see-through to the wallpaper by the chosen amount. */
    static void window(Activity a, SharedPreferences p, View root) {
        int bg = Look.appBg(p);
        // The window itself must stay fully transparent so Android clears it on every
        // redraw; a part-transparent window background leaves old frames behind.
        // The see-through colour goes on the content view instead.
        a.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        root.setBackgroundColor(Look.appBgWithAlpha(p));
        a.getWindow().setStatusBarColor(Look.appBgWithAlpha(p));
        a.getWindow().setNavigationBarColor(Look.appBgWithAlpha(p));
        View d = a.getWindow().getDecorView();
        int f = d.getSystemUiVisibility();
        int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) light |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        f = Look.dark(bg) ? (f & ~light) : (f | light);
        d.setSystemUiVisibility(f);
    }

    static void style(View root, Context c, SharedPreferences p) {
        int bg = Look.appBg(p);
        walk(root, c, bg, Look.accentOn(Look.appAccent(p), bg));
    }

    private static void walk(View v, Context c, int bg, int acc) {
        Object t = v.getTag();
        if (t instanceof String && v instanceof TextView) {
            TextView tv = (TextView) v;
            switch ((String) t) {
                case "ink":
                    tv.setTextColor(Look.ink(bg));
                    break;
                case "mute":
                    tv.setTextColor(Look.mute(bg));
                    break;
                case "title":
                    tv.setTextColor(Look.ink(bg));
                    tv.setTypeface(null, android.graphics.Typeface.BOLD);
                    break;
                case "accent":
                    tv.setTextColor(acc);
                    break;
                case "field":
                    tv.setBackground(round(c, Look.field(bg), 12, Look.line(bg)));
                    tv.setTextColor(Look.ink(bg));
                    if (tv instanceof EditText) tv.setHintTextColor(Look.mute(bg));
                    break;
                case "btn":
                    tv.setBackground(round(c, acc, 24, 0));
                    tv.setTextColor(Look.onAccent(acc));
                    break;
                case "btn2":
                    tv.setBackground(round(c, Look.chip(bg), 24, 0));
                    tv.setTextColor(Look.ink(bg));
                    break;
                default:
                    break;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), c, bg, acc);
        }
    }

    interface RatePick { void pick(float rate); }

    /** Fill 6 rate buttons: 3 most used, then 3 most recent. Highlight the current rate. */
    static void rateChips(TextView[] chips, Context c, SharedPreferences p, float current, RatePick pick) {
        float[] rates = Rates.slots(c);
        for (int k = 0; k < chips.length; k++) {
            TextView t = chips[k];
            if (k >= rates.length || rates[k] <= 0) {
                t.setVisibility(View.INVISIBLE);
                t.setOnClickListener(null);
                continue;
            }
            final float r = rates[k];
            t.setVisibility(View.VISIBLE);
            t.setText("$" + Calc.plain(r));
            chip(t, c, p, r == current);
            t.setOnClickListener(v -> pick.pick(r));
        }
    }

    /** Style a chip: filled with the accent when selected. */
    static void chip(TextView tv, Context c, SharedPreferences p, boolean on) {
        int bg = Look.appBg(p);
        int acc = Look.accentOn(Look.appAccent(p), bg);
        tv.setBackground(round(c, on ? acc : Look.chip(bg), 16, 0));
        tv.setTextColor(on ? Look.onAccent(acc) : Look.ink(bg));
    }
}
