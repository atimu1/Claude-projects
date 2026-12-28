package com.blackhole.app;

import android.view.MotionEvent;

/** Tells an edge gesture (back, home, or any swipe that starts at the edge) from an ordinary tap. */
final class EdgeSwipe {
    private float sx, sy;
    private boolean edge;

    /** True once, when an edge gesture is recognised. w, h = the screen (px). */
    boolean on(MotionEvent e, int w, int h, float dpi) {
        float x = e.getRawX(), y = e.getRawY(), zone = 0.32f * dpi;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                sx = x;
                sy = y;
                edge = x < zone || y < zone || x > w - zone || y > h - zone;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!edge || Math.hypot(x - sx, y - sy) < 0.22f * dpi) return false;
                edge = false;
                return true;
            case MotionEvent.ACTION_CANCEL:   // the phone took the touch for its own back or home gesture
                boolean was = edge;
                edge = false;
                return was;
            default:
                edge = false;
                return false;
        }
    }
}
