package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * A small black orb floating in the bottom-right corner, over the page. Hold it and the tabs
 * fan out around it in an arc; move your thumb around the arc, the tab you point at grows,
 * and letting go opens it. Letting go back on the orb changes nothing.
 * The view covers the whole page but only catches touches that start on the orb.
 */
@SuppressLint("ViewConstructor")
final class TabWheel extends View {

    interface OnPick { void pick(int i); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private String[] labels = new String[0];
    private int[] fills = new int[0], inks = new int[0];
    private int selected, orbColor = 0xFF000000;
    private boolean open;
    private float focus = -1, open01;
    private int lastTick = -1;
    private OnPick onPick;

    private float orbR, marginRight, marginBottom, ring = 1f;

    TabWheel(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        orbR = 22 * d;
        marginRight = 18 * d;
        marginBottom = 18 * d;
        setContentDescription("Tabs. Hold the orb and slide to a tab.");
    }

    /** Orb size and position (dp) and ring size (percent). */
    void setFeel(int orbDp, int rightDp, int bottomDp, int ringPct, int orbAlpha) {
        orbR = orbDp * d / 2f;
        marginRight = rightDp * d;
        marginBottom = bottomDp * d;
        ring = Math.max(0.6f, ringPct / 100f);
        orbColor = (Math.max(0x30, orbAlpha) << 24);
        invalidate();
    }

    void setTabs(String[] labels, int[] fills, int[] inks, int selected, OnPick onPick) {
        this.labels = labels;
        this.fills = fills;
        this.inks = inks;
        this.selected = selected;
        this.onPick = onPick;
        invalidate();
    }

    private float cx() { return getWidth() - marginRight - orbR; }
    private float cy() { return getHeight() - marginBottom - orbR; }

    /** Ring radius grows with the number of tabs so they don't crowd. */
    private float radius() {
        return Math.max(120 * d, labels.length * 30 * d) * ring;
    }

    /** Angle of tab i, spread from straight left (180°) to straight up (270°, screen coords). */
    private float angleOf(int i) {
        int n = labels.length;
        if (n <= 1) return 225;
        return 180 + 90f * i / (n - 1);
    }

    private float focusAt(float x, float y) {
        float dx = x - cx(), dy = y - cy();
        if (Math.hypot(dx, dy) < orbR * 1.3f) return -1;   // still on the orb: nothing picked
        float a = (float) Math.toDegrees(Math.atan2(dy, dx));
        if (a < 0) a += 360;
        // anything pointing right or down sticks to the nearest end
        if (a < 90) a = 270 + Math.min(a, 45);           // right → just past "up"
        else if (a < 180) a = 180 - Math.min(180 - a, 45); // down → just past "left"
        a = Math.max(180, Math.min(270, a));
        int n = labels.length;
        if (n <= 1) return 0;
        return (a - 180) / 90f * (n - 1);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float dx = e.getX() - cx(), dy = e.getY() - cy();
                if (Math.hypot(dx, dy) > orbR + 10 * d) return false;   // not on the orb: let the page have it
                getParent().requestDisallowInterceptTouchEvent(true);
                open = true;
                focus = -1;
                lastTick = -1;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                animateOpen();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!open) return false;
                focus = focusAt(e.getX(), e.getY());
                int now = focus < 0 ? -1 : Math.round(focus);
                if (now != lastTick) {
                    lastTick = now;
                    if (now >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!open) return false;
                float f = focusAt(e.getX(), e.getY());
                open = false;
                open01 = 0;
                focus = -1;
                invalidate();
                if (f >= 0 && onPick != null) onPick.pick(Math.round(f));
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                open = false;
                open01 = 0;
                focus = -1;
                invalidate();
                return true;
            default:
                return open;
        }
    }

    private void animateOpen() {
        final long t0 = System.currentTimeMillis();
        Runnable step = new Runnable() {
            @Override public void run() {
                if (!open) return;
                float t = Math.min(1f, (System.currentTimeMillis() - t0) / 160f);
                open01 = 1 - (1 - t) * (1 - t) * (1 - t);
                invalidate();
                if (t < 1) postOnAnimation(this);
            }
        };
        open01 = 0;
        postOnAnimation(step);
    }

    @Override
    protected void onDraw(Canvas c) {
        float x0 = cx(), y0 = cy();
        int n = labels.length;
        if (open && n > 0) {
            p.setColor((Math.round(0x99 * open01) << 24));
            c.drawRect(0, 0, getWidth(), getHeight(), p);
            float R = radius() * (0.4f + 0.6f * open01);
            for (int i = 0; i < n; i++) {
                float dist = focus < 0 ? 9 : Math.abs(i - focus);
                float grow = (float) Math.exp(-dist * dist / 0.6f);
                double a = Math.toRadians(angleOf(i));
                float tx = x0 + (float) Math.cos(a) * R, ty = y0 + (float) Math.sin(a) * R;
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextAlign(Paint.Align.CENTER);
                float size = (12 + 6 * grow) * getResources().getDisplayMetrics().scaledDensity;
                p.setTextSize(size);
                String label = labels[i];
                float tw = p.measureText(label);
                float ph = size * 1.9f, pw = tw + 22 * d;
                // keep the pill on screen
                float left = Math.max(4 * d, Math.min(getWidth() - 4 * d - pw, tx - pw / 2));
                float top = Math.max(4 * d, ty - ph / 2);
                r.set(left, top, left + pw, top + ph);
                int al = Math.max(0x70, fills[i] >>> 24);
                p.setColor((fills[i] & 0xFFFFFF) | (Math.round(al * open01) << 24));
                c.drawRoundRect(r, ph / 2, ph / 2, p);
                if (i == selected) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2 * d);
                    p.setColor((inks[i] & 0xFFFFFF) | (Math.round(0xCC * open01) << 24));
                    c.drawRoundRect(r, ph / 2, ph / 2, p);
                    p.setStyle(Paint.Style.FILL);
                }
                p.setColor((inks[i] & 0xFFFFFF) | (Math.round(0xFF * open01) << 24));
                Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText(label, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, p);
            }
        }
        // the orb
        float rr = orbR * (open ? 1.12f : 1f);
        p.setColor(0x40000000);
        c.drawCircle(x0, y0 + 2 * d, rr + 2 * d, p);
        p.setColor(orbColor);
        c.drawCircle(x0, y0, rr, p);
        // a small mark of the open tab's color
        if (selected < fills.length) {
            p.setColor(fills[selected] | 0xFF000000);
            c.drawCircle(x0, y0, rr * 0.22f, p);
        }
    }
}
