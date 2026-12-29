package com.tuesdaysaver.app;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The small card that floats at the top: the countdown, what it's doing, and how it went. */
final class Overlay {
    private static final int SECONDS = 8;
    private final Context c;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final float d;
    private View card;
    private TextView words;
    private boolean asking;

    Overlay(Context c) {
        this.c = c;
        wm = c.getSystemService(WindowManager.class);
        d = c.getResources().getDisplayMetrics().density;
    }

    boolean asking() { return asking; }

    void ask(Runnable yes, Runnable later) {
        show("", "Not now", () -> { hide(); later.run(); }, "Start", () -> { hide(); yes.run(); });
        asking = true;
        count(SECONDS, yes);
    }

    private void count(int n, Runnable yes) {
        if (!asking) return;
        if (n == 0) { hide(); yes.run(); return; }
        words.setText("Saving your Tuesday perks in " + n);
        ui.postDelayed(() -> count(n - 1, yes), 1000);
    }

    void working(String s, Runnable stop) { show(s, "Stop", () -> { status("Stopping…"); stop.run(); }, null, null); }

    void status(String s) { if (words != null && !asking) words.setText(s); }

    void done(String s, Runnable open) {
        show(s, "Open", () -> { hide(); open.run(); }, null, null);
        ui.postDelayed(this::hide, 9000);
    }

    void hide() {
        ui.removeCallbacksAndMessages(null);
        asking = false;
        words = null;
        if (card != null) try { wm.removeView(card); } catch (RuntimeException ignored) { }
        card = null;
    }

    private void show(String s, String a, Runnable onA, String b, Runnable onB) {
        hide();
        Look look = new Look(c);
        int bg = look.appBg(), ink = Look.ink(bg), accent = look.accent();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(8), dp(8), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Look.alpha(bg, 0.96f));
        g.setCornerRadius(dp(26));
        g.setStroke(dp(1), Look.alpha(accent, 0.5f));
        row.setBackground(g);
        words = new TextView(c);
        words.setText(s);
        words.setTextColor(ink);
        words.setTextSize(14);
        words.setMaxLines(3);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(button(a, onA, Look.alpha(ink, 0.14f), ink));
        if (b != null) row.addView(button(b, onB, accent | 0xFF000000, Look.ink(accent)));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP;
        lp.horizontalMargin = 0.03f;
        lp.width = Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.94f);
        lp.y = dp(8);
        try { wm.addView(row, lp); card = row; } catch (RuntimeException ignored) { }
    }

    private TextView button(String s, Runnable r, int bg, int ink) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(ink);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(22));
        t.setBackground(g);
        t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(44));
        lp.leftMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(int v) { return Math.round(v * d); }
}
