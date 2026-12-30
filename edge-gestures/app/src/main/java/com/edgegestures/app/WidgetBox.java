package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Holds a widget inside a panel and makes sure taps reach it: a tap is handed straight to the
 * widget's tappable part (the normal route from an accessibility overlay was being lost), a press
 * shows a little bounce, and a long press opens the widget app's info page.
 */
@SuppressLint("ViewConstructor")
final class WidgetBox extends FrameLayout {
    interface Info { void open(String pkg); }

    private final View widget;
    private final Info info;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final int slop;
    private float sx, sy;
    private boolean moved, longDone;
    private final int holdMs;

    WidgetBox(Context c, View widget, Info info) {
        super(c);
        this.widget = widget;
        this.info = info;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        holdMs = new Store(c).p.getInt("pn_widget_hold", 800);
        addView(widget, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private String pkg() {
        if (widget instanceof AppWidgetHostView) {
            AppWidgetProviderInfo i = ((AppWidgetHostView) widget).getAppWidgetInfo();
            if (i != null && i.provider != null) return i.provider.getPackageName();
        }
        return null;
    }

    private final Runnable longPress = this::onLong;

    private boolean down;

    private void onLong() {
        // Only while the finger is still down on this very widget, on screen. Swiping to the next panel
        // takes this widget away mid-touch without telling it, and its timer used to fire anyway,
        // opening this app's info while you were looking at a different widget.
        if (!down || !isAttachedToWindow() || !isShown() || moved) return;
        String p = pkg();
        if (p == null || info == null) return;
        longDone = true;
        bounce(1f);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        info.open(p);
    }

    private void bounce(float to) {
        animate().scaleX(to).scaleY(to).setDuration(110).start();
    }

    /**
     * Movement is watched here, not in onInterceptTouchEvent: a scrolling list inside a widget can
     * stop the intercept from seeing moves, and then a swipe across the widget counted as a long press.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                sx = e.getRawX();
                sy = e.getRawY();
                moved = false;
                longDone = false;
                down = true;
                bounce(0.97f);
                h.removeCallbacks(longPress);
                h.postDelayed(longPress, holdMs);
                break;
            case MotionEvent.ACTION_MOVE:
                if (!moved && Math.hypot(e.getRawX() - sx, e.getRawY() - sy) > slop) {
                    moved = true;
                    h.removeCallbacks(longPress);
                    bounce(1f);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                down = false;
                h.removeCallbacks(longPress);
                bounce(1f);
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                return false;
            case MotionEvent.ACTION_UP: {
                h.removeCallbacks(longPress);
                bounce(1f);
                if (moved) return false;
                if (longDone) return true;
                View t = clickableAt(widget, Math.round(e.getRawX()), Math.round(e.getRawY()));
                if (t == null) return false;   // lists and the like handle their own taps: let it through
                t.performClick();
                return true;   // handled here; the widget itself gets a cancel, so it isn't tapped twice
            }
            case MotionEvent.ACTION_CANCEL:
                h.removeCallbacks(longPress);
                bounce(1f);
                return false;
            default:
                return false;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        down = false;
        h.removeCallbacks(longPress);
        super.onDetachedFromWindow();
    }

    /** The deepest view under the point that has a tap action, or null. */
    private static View clickableAt(View v, int rx, int ry) {
        if (v.getVisibility() != VISIBLE) return null;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        Rect r = new Rect(loc[0], loc[1], loc[0] + v.getWidth(), loc[1] + v.getHeight());
        if (!r.contains(rx, ry)) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View found = clickableAt(g.getChildAt(i), rx, ry);
                if (found != null) return found;
            }
        }
        return v.hasOnClickListeners() && v.isEnabled() ? v : null;
    }
}
