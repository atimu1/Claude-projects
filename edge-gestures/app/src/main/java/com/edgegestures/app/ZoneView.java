package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;

/**
 * The visible strip. It catches every touch that starts inside it and decides:
 * a swipe that matches a gesture runs its action; anything else (a tap, a long
 * press, a swipe with nothing assigned) is replayed to whatever is underneath.
 */
@SuppressLint("ViewConstructor")
final class ZoneView extends View {
    private static final int NONE = -1, TOWARD_EDGE = -2;

    final EdgeService svc;
    Zone zone;
    /** -1 = the whole bar; 0 / 1 = the part above / below the gap left for the phone's own edge swipe. */
    int part = -1;
    boolean attached;

    private final Paint paint = new Paint();
    private final int slop;
    private final long longPress;
    private final ArrayList<float[]> pts = new ArrayList<>();
    private boolean pressed;
    private boolean done;
    private int dir = NONE;
    private float x0, y0, ax, ay;
    private long t0;

    private final Runnable holdCheck = this::holdReached;

    private void holdReached() {
        if (done || dir < 0) return;
        String hold = zone.actions[dir + Zone.DIRS];
        if (svc.testMode || (hold != null && !hold.isEmpty())) {
            done = true;
            fireNow(dir + Zone.DIRS, gest(ax, ay));
        }
    }

    ZoneView(Context c, EdgeService svc, Zone z) {
        super(c);
        this.svc = svc;
        this.zone = z;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        longPress = ViewConfiguration.getLongPressTimeout();
    }

    @Override
    protected void onDraw(Canvas c) {
        int extra = pressed && svc.highlight ? 90 : 0;
        if (svc.testMode) {
            int a = Math.min(255, Math.round(svc.testOpacity * 255 / 100f) + extra);
            paint.setColor((a << 24) | (zone.color & 0x00FFFFFF));
        } else {
            paint.setColor(zone.colorWithAlpha(extra));
        }
        int w = getWidth(), h = getHeight();
        float outer = zone.side == Zone.LEFT ? 0 : w, inner = zone.side == Zone.LEFT ? w : 0;
        int col = paint.getColor();
        switch (svc.barStyle) {
            case 1:   // fades in from the edge
                paint.setShader(new LinearGradient(outer, 0, inner, 0, col, col & 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
                break;
            case 2: { // neon line at the very edge with a soft glow
                int glow = ((Color.alpha(col) / 2) << 24) | (col & 0x00FFFFFF);
                paint.setShader(new LinearGradient(outer, 0, inner, 0, glow, col & 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
                float lw = Math.min(w, 3 * getResources().getDisplayMetrics().density);
                paint.setColor(col);
                if (zone.side == Zone.LEFT) c.drawRect(0, 0, lw, h, paint);
                else c.drawRect(w - lw, 0, w, h, paint);
                break;
            }
            default:
                c.drawRect(0, 0, w, h, paint);
        }
    }

    /** A gesture fired: drop the touch highlight right away so only the animation shows. */
    private void fireNow(int slot, FxView.Gest g) {
        pressed = false;
        invalidate();
        svc.fire(zone, slot, g);
    }

    private void up(float x, float y, long t) {
        if (done) return;
        if (dir >= 0) {
            String normal = zone.actions[dir];
            String hold = zone.actions[dir + Zone.DIRS];
            boolean hasNormal = normal != null && !normal.isEmpty();
            boolean hasHold = hold != null && !hold.isEmpty();
            if (hasNormal || svc.testMode) fireNow(dir, gest(x, y));
            else if (!hasHold) svc.replay(new ArrayList<>(pts), t - t0, false);
            // A swipe meant for a "& hold" action that wasn't held does nothing.
            return;
        }
        boolean still = Math.hypot(x - x0, y - y0) <= slop;
        boolean tap = still && (t - t0) < longPress;
        svc.replay(new ArrayList<>(pts), t - t0, tap);
    }

    /** What the animations need: where it started, where it is, how fast, and this bar's box. */
    private FxView.Gest gest(float x, float y) {
        float speed = 0;   // px per ms over the last ~60 ms
        if (pts.size() > 1) {
            float[] last = pts.get(pts.size() - 1);
            float[] from = pts.get(0);
            for (int i = pts.size() - 2; i >= 0; i--) {
                from = pts.get(i);
                if (last[2] - from[2] >= 60) break;
            }
            float dt = Math.max(1, last[2] - from[2]);
            speed = (float) Math.hypot(last[0] - from[0], last[1] - from[1]) / dt;
        }
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        android.graphics.RectF bar = new android.graphics.RectF(loc[0], loc[1], loc[0] + getWidth(), loc[1] + getHeight());
        FxView.Gest g = FxView.Gest.make(x0, y0, x, y, speed, zone.side, bar);
        for (float[] q : pts) g.trail.add(new float[]{q[0], q[1]});
        return g;
    }

    private float inward(float dx) {
        return zone.side == Zone.LEFT ? dx : -dx;
    }

    /**
     * Which way a swipe went. Angle 0 = straight out from the edge, +90 = up.
     * A diagonal with nothing set on it counts as the nearest straight direction.
     */
    private int classify(float in, float dy) {
        double a = Math.toDegrees(Math.atan2(-dy, in));
        if (Math.abs(a) > 157.5) return TOWARD_EDGE;  // toward the edge: not a gesture
        int d;
        // How far a swipe can tilt and still count as straight Out (set by Diagonal sensitivity).
        double out = svc.outAngle;
        if (Math.abs(a) <= out) d = Zone.OUT;
        else if (a > 0 && a <= 67.5) d = Zone.DIAG_UP;
        else if (a < 0 && a >= -67.5) d = Zone.DIAG_DOWN;
        else d = a > 0 ? Zone.UP : Zone.DOWN;
        if ((d == Zone.DIAG_UP || d == Zone.DIAG_DOWN) && !zone.has(d)) {
            d = Math.abs(a) <= (out + 67.5) / 2 ? Zone.OUT : (a > 0 ? Zone.UP : Zone.DOWN);
        }
        return d;
    }

    private void add(float x, float y, long t) {
        pts.add(new float[]{x, y, t});
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (svc.isReplaying()) {
            // Our own played-back touch landed here instead of going through.
            svc.noteBounce(e.getActionMasked(), e.getRawX(), e.getRawY());
            return true;
        }
        float offX = e.getRawX() - e.getX();
        float offY = e.getRawY() - e.getY();
        float x = e.getRawX(), y = e.getRawY();
        long t = e.getEventTime();

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pts.clear();
                done = false;
                dir = NONE;
                x0 = ax = x;
                y0 = ay = y;
                t0 = t;
                add(x, y, t);
                pressed = svc.highlight;
                if (pressed) invalidate();
                svc.openEarly(this);
                return true;

            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getHistorySize(); i++) {
                    add(e.getHistoricalX(i) + offX, e.getHistoricalY(i) + offY, e.getHistoricalEventTime(i));
                }
                add(x, y, t);
                if (done) {
                    svc.fxTrack(x, y);
                    return true;
                }
                if (dir == NONE) {
                    float in = inward(x - x0), dy = y - y0;
                    if (Math.hypot(in, dy) > svc.swipePx) dir = classify(in, dy);
                    if (dir >= 0) {
                        String normal = zone.actions[dir], hold = zone.actions[dir + Zone.DIRS];
                        boolean hasNormal = normal != null && !normal.isEmpty();
                        boolean hasHold = hold != null && !hold.isEmpty();
                        if (hasNormal && !hasHold && !svc.testMode) {
                            // Nothing to wait for: act now so it feels instant.
                            done = true;
                            fireNow(dir, gest(x, y));
                        } else if (hasHold || svc.testMode) {
                            ax = x;
                            ay = y;
                            removeCallbacks(holdCheck);
                            postDelayed(holdCheck, zone.holdMs > 0 ? zone.holdMs : svc.holdMs);
                        }
                    }
                } else if (dir >= 0) {
                    // Any real movement restarts the hold timer.
                    if (Math.hypot(x - ax, y - ay) > slop) {
                        ax = x;
                        ay = y;
                        removeCallbacks(holdCheck);
                        postDelayed(holdCheck, zone.holdMs > 0 ? zone.holdMs : svc.holdMs);
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                removeCallbacks(holdCheck);
                pressed = false;
                invalidate();
                add(x, y, t);
                up(x, y, t);
                svc.closeEarly();
                svc.fxRelease();
                return true;

            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(holdCheck);
                pressed = false;
                invalidate();
                svc.closeEarly();
                svc.fxRelease();
                return true;

            default:
                return true;
        }
    }
}
