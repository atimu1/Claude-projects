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
 * The binder tabs along the bottom. Normally a slim strip, each tab's width an equal share.
 * Touch it and it pops up into a wheel: slide your thumb left and right, the tab under your thumb
 * grows biggest, and letting go opens that tab.
 */
@SuppressLint("ViewConstructor")
final class TabWheel extends View {

    interface OnPick { void pick(int i); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private String[] labels = new String[0];
    private int[] fills = new int[0], inks = new int[0];
    private int selected;
    private boolean open;
    private float focus = -1, startFocus, startX;
    private int lastTick = -1;
    private OnPick onPick;

    /** Height of the touch area, how thick the visible strip is, and how far the thumb travels per tab. */
    private int touchH, stripH;
    private float sens = 1f;

    TabWheel(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setContentDescription("Tabs. Touch and slide left or right to choose.");
    }

    void setFeel(int touchHeightPx, int stripHeightPx, int sensPct) {
        touchH = touchHeightPx;
        stripH = Math.min(stripHeightPx, touchHeightPx);
        sens = Math.max(0.25f, sensPct / 100f);
        if (!open && getLayoutParams() != null) {
            getLayoutParams().height = touchH;
            setLayoutParams(getLayoutParams());
        }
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

    private void setOpen(boolean on) {
        open = on;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        lp.height = on ? Math.max(Math.round(150 * d), touchH) : touchH;
        setLayoutParams(lp);
        invalidate();
    }

    private float clamp(float f) {
        return Math.max(0, Math.min(labels.length - 1, f));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                getParent().requestDisallowInterceptTouchEvent(true);
                float slot = getWidth() / (float) Math.max(1, labels.length);
                startX = e.getX();
                startFocus = clamp(startX / slot - 0.5f);
                focus = startFocus;
                lastTick = Math.round(focus);
                setOpen(true);
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float slot = getWidth() / (float) Math.max(1, labels.length);
                focus = clamp(startFocus + (e.getX() - startX) / slot * sens);
                int now = Math.round(focus);
                if (now != lastTick) {
                    lastTick = now;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int pick = Math.round(focus);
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
        float slot = W / n;
        if (!open) {
            // slim: equal-width tabs at the bottom of the touch area, the open one taller
            for (int i = 0; i < n; i++) {
                float h = i == selected ? stripH : stripH * 0.65f;
                r.set(i * slot + d, H - h, (i + 1) * slot - d, H + 10 * d);
                p.setColor(fills[i]);
                c.drawRoundRect(r, 6 * d, 6 * d, p);
            }
            return;
        }
        // popped up: a dim backdrop, then the wheel
        p.setColor(0x99000000);
        c.drawRect(0, 0, W, H, p);
        float maxH = H - 8 * d, minH = Math.min(maxH, 46 * d);
        for (int i = 0; i < n; i++) {
            float dist = Math.abs(i - focus);
            float grow = (float) Math.exp(-dist * dist / 0.9f);      // 1 under the thumb, falling off around it
            float h = minH + (maxH - minH) * grow;
            float w = slot * (0.82f + 0.45f * grow);
            float cx = (i + 0.5f) * slot;
            r.set(cx - w / 2, H - h, cx + w / 2, H + 12 * d);
            int a = Math.max(0x60, fills[i] >>> 24);   // stays readable while popped up
            p.setColor((fills[i] & 0xFFFFFF) | (a << 24));
            c.drawRoundRect(r, 14 * d, 14 * d, p);
            p.setColor(inks[i]);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            float size = (11 + 7 * grow) * getResources().getDisplayMetrics().scaledDensity;
            p.setTextSize(size);
            String label = labels[i] + (i == selected ? " •" : "");
            float tw = p.measureText(label), room = w - 10 * d;
            if (tw > room) p.setTextSize(size * room / tw);
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(label, cx, H - h + 22 * d + 10 * d * grow - (fm.ascent + fm.descent) / 2, p);
        }
    }
}
