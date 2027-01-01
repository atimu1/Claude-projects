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

    private View widget;
    private final java.util.function.Supplier<View> remake;
    private final Info info;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final int slop;
    private float sx, sy;
    private boolean moved, longDone;
    private final int holdMs;

    WidgetBox(Context c, View widget, Info info, java.util.function.Supplier<View> remake) {
        super(c);
        this.widget = widget;
        this.remake = remake;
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
                int rx = Math.round(e.getRawX()), ry = Math.round(e.getRawY());
                // First choice: send the widget's own tap action (its PendingIntent) ourselves. The usual
                // route goes through Android's widget code, which quietly drops it inside an overlay.
                if (sendOwn(rx, ry)) { reloadSoon(); return true; }
                reloadSoon();
                View t = clickableAt(widget, rx, ry);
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

    // ---- keeping the picture current
    // Some phones don't pass a widget's own updates on to a panel, so its picture froze at whatever it
    // showed when the panel opened. Rebuilding the view fetches what the widget shows now: done a few
    // times after a tap (so you see "Updating…", then the result) and every 15 s while it's on screen.

    private final Runnable reload = this::reload;

    private void reload() {
        if (remake == null || !isAttachedToWindow() || down) return;
        try {
            View fresh = remake.get();
            if (fresh == null) return;
            removeView(widget);
            widget = fresh;
            addView(fresh, 0, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (RuntimeException ignored) { }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow()) return;
            android.os.PowerManager pm = getContext().getSystemService(android.os.PowerManager.class);
            if (pm == null || pm.isInteractive()) reload();   // nobody is looking while the screen is off
            h.postDelayed(this, 15000);
        }
    };

    private void reloadSoon() {
        for (int ms : new int[]{900, 2500, 5000, 9000}) h.postDelayed(reload, ms);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        h.postDelayed(tick, 15000);
    }

    @Override
    protected void onDetachedFromWindow() {
        down = false;
        h.removeCallbacks(tick);
        h.removeCallbacks(reload);
        h.removeCallbacks(longPress);
        super.onDetachedFromWindow();
    }

    private static int piTag = -1;

    /** The tap action Android's widget code stores on each tappable view, found under the point. */
    private android.app.PendingIntent pendingAt(int rx, int ry) {
        if (piTag == -1) piTag = android.content.res.Resources.getSystem().getIdentifier("pending_intent_tag", "id", "android");
        if (piTag == 0) return null;
        View v = deepestAt(widget, rx, ry);
        while (v != null) {
            Object o = v.getTag(piTag);
            if (o instanceof android.app.PendingIntent) return (android.app.PendingIntent) o;
            if (v == widget || !(v.getParent() instanceof View)) break;
            v = (View) v.getParent();
        }
        return null;
    }

    private boolean sendOwn(int rx, int ry) {
        android.app.PendingIntent pi;
        try { pi = pendingAt(rx, ry); } catch (RuntimeException e) { return false; }
        if (pi == null) return false;
        try {
            android.os.Bundle opts = null;
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                opts = o.toBundle();
            }
            pi.send(getContext(), 0, null, null, null, null, opts);
            return true;
        } catch (Exception ex) {
            android.widget.Toast.makeText(getContext(), "The widget's app refused the tap (" + ex.getClass().getSimpleName() + ")",
                    android.widget.Toast.LENGTH_SHORT).show();
            return true;
        }
    }

    /** The deepest visible view under the point. */
    private static View deepestAt(View v, int rx, int ry) {
        if (v.getVisibility() != VISIBLE) return null;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        if (rx < loc[0] || ry < loc[1] || rx >= loc[0] + v.getWidth() || ry >= loc[1] + v.getHeight()) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View found = deepestAt(g.getChildAt(i), rx, ry);
                if (found != null) return found;
            }
        }
        return v;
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
