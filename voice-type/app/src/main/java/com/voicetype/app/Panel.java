package com.voicetype.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The pill that pops out next to the bubble.
 * Recording:  ( mode | • • • • • | ■ )  [×]
 * Choosing:        ( ‹  icon Label  › )  [✓]
 */
final class Panel extends LinearLayout {
    interface Listener {
        void onCancel();
        void onStop();
        void onModePicked(int mode);
        void onPickerClosed();
        void onStartMove();
        void onNudge(int dir);      // -1 = left/up, +1 = right/down
        void onCenter();
        void onMoveDone();
        /** Dragging the recording pill: total finger movement so far; done = finger lifted. */
        void onPanelDrag(float dx, float dy, boolean done);
    }

    static final int RECORDING = 0, PICKING = 1, MOVING = 2;
    private boolean allowMove, horizontal;

    private final float d;
    private final Look look;
    private final Listener listener;
    private int state = RECORDING;
    private int mode;
    private Dots dots;

    Panel(Context c, Listener l) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        look = new Look(c);
        listener = l;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
    }

    int state() { return state; }
    int mode() { return mode; }

    void showRecording(int mode) {
        this.mode = mode;
        state = RECORDING;
        build();
    }

    void showPicker(int mode) { showPicker(mode, false); }

    /** allowMove: also show ✥ Move (when opened by holding the bubble, not while recording). */
    void showPicker(int mode, boolean allowMove) {
        this.mode = mode;
        this.allowMove = allowMove;
        state = PICKING;
        build();
    }

    /** Arrows to nudge the bubble without dragging. horizontal = it's at the bottom. */
    void showMover(boolean horizontal) {
        this.horizontal = horizontal;
        state = MOVING;
        build();
    }

    void setLevel(float level) {
        if (dots != null) dots.level = Math.max(level, dots.level * 0.6f);
    }

    /** Colors changed in the app. */
    void restyle() { build(); }

    private void build() {
        removeAllViews();
        dots = null;
        int bg = Look.withAlpha(look.panel(), look.panelOpacity());
        int ink = Look.ink(look.panel());

        if (state == MOVING) {
            LinearLayout pill = pill(bg);
            pill.addView(repeater(horizontal ? R.drawable.ic_left : R.drawable.ic_up, ink, -1));
            pill.addView(circle(R.drawable.ic_center, Look.withAlpha(ink, 22), ink, 44, v -> listener.onCenter()));
            pill.addView(repeater(horizontal ? R.drawable.ic_right : R.drawable.ic_down, ink, 1));
            addView(pill);
            addView(margins(circle(R.drawable.ic_check, bg, ink, 40, v -> listener.onMoveDone()), 8, 0));
        } else if (state == RECORDING) {
            LinearLayout pill = pill(bg);
            pill.addView(circle(Modes.ICON[mode], Look.withAlpha(ink, 22), ink, 44,
                    v -> showPicker(mode)));
            dots = new Dots(getContext(), ink);
            pill.addView(dots, new LayoutParams(dp(92), dp(44)));
            pill.addView(circle(R.drawable.ic_stop, look.listen(), 0xFFFFFFFF, 44, v -> listener.onStop()));
            dragToMove(pill);   // slide the whole thing while you talk (grab the dots or the pill)
            addView(pill);
            // × sits to the right of the stop button
            addView(margins(circle(R.drawable.ic_close, bg, ink, 40, v -> listener.onCancel()), 8, 0));
        } else {
            LinearLayout pill = pill(bg);
            pill.addView(circle(R.drawable.ic_left, 0, ink, 40, v -> step(-1)));
            LinearLayout mid = new LinearLayout(getContext());
            mid.setGravity(Gravity.CENTER);
            mid.setMinimumWidth(dp(116));
            ImageView icon = new ImageView(getContext());
            icon.setImageResource(Modes.ICON[mode]);
            icon.setImageTintList(ColorStateList.valueOf(ink));
            mid.addView(icon, new LayoutParams(dp(24), dp(24)));
            TextView label = new TextView(getContext());
            label.setText(Modes.LABEL[mode]);
            label.setTextColor(ink);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            label.setPadding(dp(8), 0, 0, 0);
            mid.addView(label);
            mid.setOnClickListener(v -> step(1));
            pill.addView(mid, new LayoutParams(-2, dp(44)));
            pill.addView(circle(R.drawable.ic_right, 0, ink, 40, v -> step(1)));
            addView(pill);
            if (allowMove) {
                addView(margins(circle(R.drawable.ic_move, bg, ink, 40, v -> listener.onStartMove()), 8, 0));
            }
            addView(margins(circle(R.drawable.ic_check, bg, ink, 40, v -> listener.onPickerClosed()), 8, 0));
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void dragToMove(View v) {
        int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
        float[] down = new float[2];
        boolean[] moving = new boolean[1];
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX();
                    down[1] = e.getRawY();
                    moving[0] = false;
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                    if (!moving[0] && Math.hypot(dx, dy) > slop) moving[0] = true;
                    if (moving[0]) listener.onPanelDrag(dx, dy, false);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (moving[0]) listener.onPanelDrag(e.getRawX() - down[0], e.getRawY() - down[1], true);
                    moving[0] = false;
                    return true;
            }
            return false;
        });
    }

    /** An arrow that nudges once on press and keeps going while held. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private View repeater(int icon, int ink, int dir) {
        View v = circle(icon, 0, ink, 44, null);
        Runnable[] again = new Runnable[1];
        again[0] = () -> {
            listener.onNudge(dir);
            v.postDelayed(again[0], 70);
        };
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    listener.onNudge(dir);
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    view.postDelayed(again[0], 350);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.removeCallbacks(again[0]);
                    return true;
            }
            return true;
        });
        return v;
    }

    private void step(int dir) {
        mode = (mode + dir + Modes.COUNT) % Modes.COUNT;
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        listener.onModePicked(mode);
        build();
    }

    private LinearLayout pill(int bg) {
        LinearLayout p = new LinearLayout(getContext());
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(28));
        g.setColor(bg);
        g.setStroke(dp(1), Look.withAlpha(Look.ink(look.panel()), 18));
        p.setBackground(g);
        return p;
    }

    private View circle(int iconRes, int fill, int tint, int sizeDp, OnClickListener click) {
        FrameLayout f = new FrameLayout(getContext());
        if (fill != 0) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(fill);
            f.setBackground(g);
        }
        ImageView i = new ImageView(getContext());
        i.setImageResource(iconRes);
        i.setImageTintList(ColorStateList.valueOf(tint));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(22), dp(22));
        lp.gravity = Gravity.CENTER;
        f.addView(i, lp);
        f.setOnClickListener(click);
        f.setLayoutParams(new LayoutParams(dp(sizeDp), dp(sizeDp)));
        return f;
    }

    private View margins(View v, int left, int right) {
        ((LayoutParams) v.getLayoutParams()).setMargins(dp(left), 0, dp(right), 0);
        return v;
    }

    private int dp(int v) { return Math.round(v * d); }

    /** A row of dots that bounce with your voice. */
    private static final class Dots extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float level;
    private final Awake awake = new Awake(this);

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); awake.start(); }
    @Override protected void onDetachedFromWindow() { awake.stop(); super.onDetachedFromWindow(); }

        Dots(Context c, int color) {
            super(c);
            p.setColor(color);
        }

        @Override
        protected void onDraw(Canvas c) {
            int n = 8;
            float w = getWidth(), h = getHeight();
            float step = w / (n + 1);
            float r = h * 0.05f + 1.5f;
            long t = SystemClock.uptimeMillis();
            for (int i = 0; i < n; i++) {
                float wave = (float) Math.sin(t / 110.0 + i * 0.8);
                float rise = level * h * 0.28f * (0.5f + 0.5f * wave);
                c.drawCircle(step * (i + 1), h / 2f - rise, r, p);
            }
            level *= 0.92f;
            if (awake.on) postInvalidateDelayed(16);   // a long memo with the screen off draws nothing
        }
    }
}
