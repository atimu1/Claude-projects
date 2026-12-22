package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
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
    private static final int NONE = -1, OUT = -2;

    final EdgeService svc;
    Zone zone;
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
        String hold = zone.actions[dir + 3];
        if (hold != null && !hold.isEmpty()) {
            done = true;
            svc.fire(hold);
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
        paint.setColor(zone.colorWithAlpha(pressed && svc.highlight ? 90 : 0));
        c.drawRect(0, 0, getWidth(), getHeight(), paint);
    }

    private float inward(float dx) {
        return zone.side == Zone.LEFT ? dx : -dx;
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
                pressed = true;
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getHistorySize(); i++) {
                    add(e.getHistoricalX(i) + offX, e.getHistoricalY(i) + offY, e.getHistoricalEventTime(i));
                }
                add(x, y, t);
                if (done) return true;
                if (dir == NONE) {
                    float in = inward(x - x0), dy = y - y0, thr = svc.swipePx;
                    if (in > thr && in > Math.abs(dy)) dir = Zone.IN;
                    else if (Math.abs(dy) > thr && Math.abs(dy) > Math.abs(in)) dir = dy < 0 ? Zone.UP : Zone.DOWN;
                    else if (-in > thr) dir = OUT;
                    if (dir >= 0) {
                        String normal = zone.actions[dir], hold = zone.actions[dir + 3];
                        boolean hasNormal = normal != null && !normal.isEmpty();
                        boolean hasHold = hold != null && !hold.isEmpty();
                        if (hasNormal && !hasHold) {
                            // Nothing to wait for: act now so it feels instant.
                            done = true;
                            svc.fire(normal);
                        } else if (hasHold) {
                            ax = x;
                            ay = y;
                            removeCallbacks(holdCheck);
                            postDelayed(holdCheck, svc.holdMs);
                        }
                    }
                } else if (dir >= 0) {
                    // Any real movement restarts the hold timer.
                    if (Math.hypot(x - ax, y - ay) > slop) {
                        ax = x;
                        ay = y;
                        removeCallbacks(holdCheck);
                        postDelayed(holdCheck, svc.holdMs);
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                removeCallbacks(holdCheck);
                pressed = false;
                invalidate();
                add(x, y, t);
                if (done) return true;
                if (dir >= 0) {
                    String normal = zone.actions[dir];
                    String hold = zone.actions[dir + 3];
                    boolean hasNormal = normal != null && !normal.isEmpty();
                    boolean hasHold = hold != null && !hold.isEmpty();
                    if (hasNormal) svc.fire(normal);
                    else if (!hasHold) svc.replay(new ArrayList<>(pts), t - t0, false);
                    // A swipe meant for a "& hold" action that wasn't held does nothing.
                    return true;
                }
                boolean still = Math.hypot(x - x0, y - y0) <= slop;
                boolean tap = still && (t - t0) < longPress;
                svc.replay(new ArrayList<>(pts), t - t0, tap);
                return true;

            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(holdCheck);
                pressed = false;
                invalidate();
                return true;

            default:
                return true;
        }
    }
}
