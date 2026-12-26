package com.staypayout.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The rate/nights editor drawn as a floating panel over whatever is on screen, instead of
 * opening a screen. Opening a screen closes the phone's sidebar; a floating panel may not,
 * so after Save you can stay where the widget was. Needs "display over other apps".
 */
final class OverlayEditor {
    private static View shown;

    private OverlayEditor() {}

    static boolean allowed(Context c) {
        return Settings.canDrawOverlays(c);
    }

    static void show(Context ctx, String focus) {
        Context c = ctx.getApplicationContext();
        if (!allowed(c)) return;
        close(c);
        SharedPreferences p = Calc.prefs(c);
        WindowManager wm = c.getSystemService(WindowManager.class);
        if (wm == null) return;

        int bg = Look.appBg(p);
        int ink = Look.ink(bg), mute = Look.mute(bg);
        int acc = Look.accentOn(Look.appAccent(p), bg);

        // Full-screen, see-through dim layer; tapping outside the card closes it.
        FrameLayout dim = new FrameLayout(c) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    close(c);
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        dim.setBackgroundColor(0x55000000);

        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 20);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(Ui.round(c, bg, 24, 0));
        card.setClickable(true); // taps on the card don't close it

        card.addView(text(c, "You receive", mute, 13));
        TextView net = text(c, "", acc, 32);
        net.setTypeface(null, Typeface.BOLD);
        card.addView(net);

        LinearLayout fields = new LinearLayout(c);
        fields.setPadding(0, dp(c, 12), 0, 0);
        LinearLayout rc = column(c), nc = column(c);
        rc.addView(text(c, "Nightly rate ($)", mute, 13));
        nc.addView(text(c, "Nights", mute, 13));
        EditText rate = field(c, Calc.plain(Calc.rate(p)), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, bg, ink);
        EditText nights = field(c, String.valueOf(Calc.nights(p)), InputType.TYPE_CLASS_NUMBER, bg, ink);
        rate.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        nights.setImeOptions(EditorInfo.IME_ACTION_DONE);
        rc.addView(rate);
        nc.addView(nights);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMarginEnd(dp(c, 8));
        l2.setMarginStart(dp(c, 8));
        fields.addView(rc, l1);
        fields.addView(nc, l2);
        card.addView(fields);

        // Your saved rates
        LinearLayout chips = new LinearLayout(c);
        chips.setPadding(0, dp(c, 10), 0, 0);
        TextView[] chipViews = new TextView[Rates.SLOTS];
        for (int i = 0; i < chipViews.length; i++) {
            TextView t = text(c, "", ink, 14);
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(c, 40), 1f);
            if (i > 0) cl.setMarginStart(dp(c, 6));
            chipViews[i] = t;
            chips.addView(t, cl);
        }
        card.addView(chips);

        LinearLayout buttons = new LinearLayout(c);
        TextView cancel = text(c, "Cancel", ink, 16);
        TextView save = text(c, "Save", Look.onAccent(acc), 16);
        for (TextView b : new TextView[]{cancel, save}) {
            b.setGravity(Gravity.CENTER);
            b.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, dp(c, 48), 1f);
            bl.topMargin = dp(c, 16);
            if (b == save) bl.setMarginStart(dp(c, 12));
            buttons.addView(b, bl);
        }
        cancel.setBackground(Ui.round(c, Look.chip(bg), 24, 0));
        save.setBackground(Ui.round(c, acc, 24, 0));
        card.addView(buttons);

        int w = Math.min(c.getResources().getDisplayMetrics().widthPixels - dp(c, 32), dp(c, 420));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        clp.topMargin = dp(c, 90);
        dim.addView(card, clp);
        dim.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) close(c);
            return true;
        });

        Runnable preview = () -> {
            float r = Calc.parse(rate.getText().toString(), 0);
            int n = (int) Calc.parse(nights.getText().toString(), 0);
            double gross = (double) r * n + Calc.clean(p);
            net.setText(Calc.money(gross * (1 - Math.min(100f, Calc.fee(p)) / 100.0)));
            float[] slots = Rates.slots(c);
            for (int i = 0; i < chipViews.length; i++) {
                TextView t = chipViews[i];
                if (i >= slots.length || slots[i] <= 0) { t.setVisibility(View.INVISIBLE); continue; }
                final float v = slots[i];
                boolean on = v == r;
                t.setVisibility(View.VISIBLE);
                t.setText("$" + Calc.plain(v));
                t.setTextColor(on ? Look.onAccent(acc) : ink);
                t.setBackground(Ui.round(c, on ? acc : Look.chip(bg), 20, 0));
                t.setOnClickListener(x -> {
                    rate.setText(Calc.plain(v));
                    rate.setSelection(rate.getText().length());
                });
            }
        };
        TextWatcher tw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) { preview.run(); }
        };
        rate.addTextChangedListener(tw);
        nights.addTextChangedListener(tw);
        preview.run();

        Runnable doSave = () -> {
            float r = Calc.parse(rate.getText().toString(), Calc.rate(p));
            Rates.use(c, r);
            p.edit()
                    .putFloat("rate", r)
                    .putInt("nights", (int) Calc.parse(nights.getText().toString(), Calc.nights(p)))
                    .apply();
            PayoutWidget.updateAll(c);
            close(c);
        };
        save.setOnClickListener(v -> doSave.run());
        cancel.setOnClickListener(v -> close(c));
        nights.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_DONE) { doSave.run(); return true; }
            return false;
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                0, // focusable so you can type; nothing else changes what's behind (the sidebar)
                PixelFormat.TRANSLUCENT);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        lp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(dim, lp);
            shown = dim;
        } catch (RuntimeException e) {
            return;
        }
        EditText target = "nights".equals(focus) ? nights : rate;
        target.requestFocus();
        target.selectAll();
        target.postDelayed(() -> {
            InputMethodManager imm = c.getSystemService(InputMethodManager.class);
            if (imm != null) imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
        }, 150);
    }

    static void close(Context c) {
        if (shown == null) return;
        try {
            WindowManager wm = c.getApplicationContext().getSystemService(WindowManager.class);
            if (wm != null) wm.removeView(shown);
        } catch (RuntimeException ignored) {
            // already gone
        }
        shown = null;
    }

    private static int dp(Context c, float v) { return Ui.dp(c, v); }

    private static TextView text(Context c, String s, int color, float sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        return t;
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static EditText field(Context c, String value, int type, int bg, int ink) {
        EditText e = new EditText(c);
        e.setText(value);
        e.setInputType(type);
        e.setSingleLine();
        e.setTextSize(20);
        e.setTextColor(ink);
        e.setBackground(Ui.round(c, Look.field(bg), 12, Look.line(bg)));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        e.setSelectAllOnFocus(true);
        return e;
    }
}
