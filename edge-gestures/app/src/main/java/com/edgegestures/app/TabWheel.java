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
import android.widget.FrameLayout;

/**
 * The binder tabs down the right edge. Normally a slim strip, each tab's height an equal share.
 * Touch it and it pops out into a scroll wheel: move your thumb up and down, the tab nearest your
 * thumb grows biggest, and letting go opens that tab.
 */
@SuppressLint("ViewConstructor")
final class TabWheel extends View {

    interface OnPick { void pick(int i); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private final int slimW;
    private String[] labels = new String[0];
    private int[] fills = new int[0], inks = new int[0];
    private int selected;
    private boolean open;
    private float focus = -1;   // which tab the thumb is on (can be between two)
    private int lastTick = -1;
    private OnPick onPick;

    TabWheel(Context c, int slimWidthPx) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        slimW = slimWidthPx;
        setContentDescription("Tabs. Touch and slide up or down to choose.");
    }

    void setTabs(String[] labels, int[] fills, int[] inks, int selected, OnPick onPick) {
        this.labels = labels;
        this.fills = fills;
        this.inks = inks;
        this.selected = selected;
        this.onPick = onPick;
        invalidate();
    }

    private int openWidth() {
        View parent = (View) getParent();
        int pw = parent == null ? Math.round(300 * d) : parent.getWidth();
        return Math.min(Math.round(pw * 0.75f), Math.round(300 * d));
    }

    private void setOpen(boolean on) {
        open = on;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        lp.width = on ? openWidth() : slimW;
        setLayoutParams(lp);
        invalidate();
    }

    private float indexAt(float y) {
        int n = labels.length;
        if (n == 0) return -1;
        float slot = getHeight() / (float) n;
        return Math.max(0, Math.min(n - 1, y / slot - 0.5f));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                setOpen(true);
                focus = indexAt(e.getY());
                lastTick = Math.round(focus);
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                return true;
            case MotionEvent.ACTION_MOVE: {
                focus = indexAt(e.getY());
                int now = Math.round(focus);
                if (now != lastTick) {
                    lastTick = now;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int pick = Math.round(indexAt(e.getY()));
                setOpen(false);
                focus = -1;
                if (pick >= 0 && onPick != null) onPick.pick(pick);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                setOpen(false);
                focus = -1;
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = labels.length;
        if (n == 0) return;
        float W = getWidth(), H = getHeight();
        float slot = H / n;
        if (!open) {
            // slim: equal-height tabs, the open one a bit wider and brighter
            for (int i = 0; i < n; i++) {
                float w = i == selected ? W : W * 0.7f;
                r.set(W - w, i * slot + d, W + 10 * d, (i + 1) * slot - d);
                p.setColor(fills[i]);
                c.drawRoundRect(r, 6 * d, 6 * d, p);
            }
            return;
        }
        // open: a dim backdrop, then the wheel
        p.setColor(0x99000000);
        c.drawRect(0, 0, W, H, p);
        float maxW = W - 8 * d, minW = Math.min(maxW, 110 * d);
        for (int i = 0; i < n; i++) {
            float dist = Math.abs(i - focus);
            float grow = (float) Math.exp(-dist * dist / 0.9f);      // 1 under the thumb, falling off around it
            float w = minW + (maxW - minW) * grow;
            float hgt = slot * (0.78f + 0.5f * grow);
            float cy = (i + 0.5f) * slot;
            r.set(W - w, cy - hgt / 2, W + 12 * d, cy + hgt / 2);
            int a = Math.max(0x60, fills[i] >>> 24);   // stays readable while popped out
            p.setColor((fills[i] & 0xFFFFFF) | (a << 24));
            c.drawRoundRect(r, 14 * d, 14 * d, p);
            p.setColor(inks[i]);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize((13 + 7 * grow) * getResources().getDisplayMetrics().scaledDensity);
            Paint.FontMetrics fm = p.getFontMetrics();
            String label = labels[i] + (i == selected ? "  •" : "");
            c.drawText(label, W - w + 16 * d, cy - (fm.ascent + fm.descent) / 2, p);
        }
    }
}
