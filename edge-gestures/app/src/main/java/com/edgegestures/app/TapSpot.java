package com.edgegestures.app;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;

/** A small area on the screen: double-tap or hold it to run something. Other touches go through to what's underneath. */
@SuppressLint("ViewConstructor")
final class TapSpot extends View {
    private final EdgeService svc;
    private final ButtonEngine eng;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int slop;
    private final ArrayList<float[]> pts = new ArrayList<>();
    private long t0, waitingLen;
    private boolean done, moved, waiting;
    boolean attached;

    private final Runnable hold = this::held;
    /** No second tap came: it was an ordinary tap. */
    private final Runnable single = this::passOn;

    TapSpot(EdgeService svc, ButtonEngine eng) {
        super(svc);
        this.svc = svc;
        this.eng = eng;
        slop = ViewConfiguration.get(svc).getScaledTouchSlop();
    }

    private void held() {
        if (moved) return;
        done = true;
        eng.fire("S_", true);
    }

    private void passOn() {
        waiting = false;
        svc.replay(new ArrayList<>(pts), waitingLen, true);
    }

    @Override
    protected void onDraw(Canvas c) {
        int a = Math.round(eng.store.p.getInt("spot_solid", 25) * 2.55f);
        paint.setColor((eng.store.p.getInt("spot_color", 0xFFF2B705) & 0xFFFFFF) | (a << 24));
        float r = Math.min(getWidth(), getHeight()) / 2f;
        c.drawRoundRect(0, 0, getWidth(), getHeight(), r, r, paint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (svc.isReplaying()) {
            svc.noteBounce(e.getActionMasked(), e.getRawX(), e.getRawY());
            return true;
        }
        float x = e.getRawX(), y = e.getRawY();
        long t = e.getEventTime();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                done = false;
                moved = false;
                if (waiting) {
                    removeCallbacks(single);
                    waiting = false;
                    done = true;
                    eng.fire("S2", true);
                    return true;
                }
                pts.clear();
                t0 = t;
                pts.add(new float[]{x, y, t});
                if (eng.set("S_", true)) postDelayed(hold, eng.store.p.getInt("btn_hold", 900));
                return true;
            case MotionEvent.ACTION_MOVE:
                if (done) return true;
                pts.add(new float[]{x, y, t});
                if (Math.hypot(x - pts.get(0)[0], y - pts.get(0)[1]) > slop) { moved = true; removeCallbacks(hold); }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(hold);
                if (done) return true;
                boolean tap = !moved && t - t0 < 300;
                if (tap && eng.set("S2", true)) {
                    waiting = true;
                    waitingLen = t - t0;
                    postDelayed(single, 280);
                } else svc.replay(new ArrayList<>(pts), t - t0, tap);
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(hold);
                return true;
            default:
                return true;
        }
    }
}
