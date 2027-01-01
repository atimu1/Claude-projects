package com.blackhole.app;

import android.annotation.SuppressLint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts the Screen Buttons on screen. Each one is two windows: the picture (never touchable) and an
 * invisible touch area, so the touch area can be bigger or smaller than the picture.
 */
final class ScreenButtons {
    private final BtnService svc;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, ScreenBtnView> pics = new HashMap<>();
    private final Map<String, View> touches = new HashMap<>();
    private List<ScreenBtn> list = new ArrayList<>();

    ScreenButtons(BtnService svc, WindowManager wm) {
        this.svc = svc;
        this.wm = wm;
        refresh();
    }

    void refresh() {
        list = new ArrayList<>();
        list.add(ScreenBtn.one(svc.prefs));
        List<String> keep = new ArrayList<>();
        for (ScreenBtn b : list) {
            keep.add(b.id);
            ScreenBtnView v = pics.get(b.id);
            if (v == null) {
                v = new ScreenBtnView(svc, b);
                pics.put(b.id, v);
                touches.put(b.id, touchView(b.id));
            } else {
                v.set(b);
            }
        }
        for (String id : new ArrayList<>(pics.keySet())) {
            if (keep.contains(id)) continue;
            remove(pics.remove(id));
            remove(touches.remove(id));
        }
        layout();
    }

    private ScreenBtn byId(String id) {
        for (ScreenBtn b : list) if (b.id.equals(id)) return b;
        return null;
    }

    void layout() {
        Rect s = svc.screen();
        Rect kb = svc.keyboardRect();
        boolean kbOpen = kb != null && kb.top > 0 && kb.top < s.height();
        for (ScreenBtn b : list) {
            ScreenBtnView pic = pics.get(b.id);
            View touch = touches.get(b.id);
            boolean show = b.on && !(b.kb == 2 && kbOpen);
            if (!show) { remove(pic); remove(touch); continue; }
            int up = b.kb == 1 && kbOpen ? kbShift(b, s, kb) : 0;
            place(pic, b, s, dp(b.len), dp(b.depth), false, up);
            place(touch, b, s, dp(b.touchLen), dp(b.touchDepth), true, up);
            if (b.showArea) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(0x3300E5FF);
                g.setStroke(dp(2), 0xCC00E5FF, dp(6), dp(4));
                g.setCornerRadius(dp(6));
                touch.setBackground(g);
            } else {
                touch.setBackground(null);
            }
        }
    }

    /** How far to lift a button so it sits right on top of the keyboard. */
    private int kbShift(ScreenBtn b, Rect s, Rect kb) {
        int len = dp(b.len), depth = dp(b.depth);   // the button itself; the activation area may well cover keys
        boolean horizontal = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int picLen = dp(b.len);
        int edgeLen = horizontal ? s.width() : s.height();
        int center = Math.round((edgeLen - picLen) * b.pos / 100f) + picLen / 2;
        int bottom;
        if (b.edge == ScreenBtn.BOTTOM) bottom = s.height() - dp(b.lift);
        else if (b.edge == ScreenBtn.TOP) bottom = dp(b.lift) + depth;
        else bottom = center + len / 2;
        return Math.max(0, bottom - kb.top);
    }

    private void place(View v, ScreenBtn b, Rect s, int len, int depth, boolean touchable, int up) {
        boolean horizontal = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int edgeLen = horizontal ? s.width() : s.height();
        // the center sits at pos% along the edge, using the picture's length so the touch area stays centered on it
        int picLen = dp(b.len);
        int center = Math.round((edgeLen - picLen) * b.pos / 100f) + picLen / 2;
        if (touchable) len = Math.min(len, edgeLen);
        int start = center - len / 2;
        // near a corner, a big activation area grows inward instead of off the screen
        if (touchable) start = Math.max(0, Math.min(edgeLen - len, start));
        int lift = dp(b.lift);
        int x, y, w, hgt;
        switch (b.edge) {
            case ScreenBtn.TOP: x = start; y = lift; w = len; hgt = depth; break;
            case ScreenBtn.LEFT: x = lift; y = start; w = depth; hgt = len; break;
            case ScreenBtn.RIGHT: x = s.width() - depth - lift; y = start; w = depth; hgt = len; break;
            default: x = start; y = s.height() - depth - lift; w = len; hgt = depth; break;
        }
        y -= up;
        WindowManager.LayoutParams lp = svc.params(x, y, Math.max(1, w), Math.max(1, hgt));
        lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (!touchable || svc.passer.busy()) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        // battery: asking the phone to lay a window out again when nothing moved costs as much as moving it
        if (v.getParent() != null && v.getLayoutParams() instanceof WindowManager.LayoutParams) {
            WindowManager.LayoutParams o = (WindowManager.LayoutParams) v.getLayoutParams();
            if (o.x == lp.x && o.y == lp.y && o.width == lp.width && o.height == lp.height && o.flags == lp.flags) return;
        }
        try {
            if (v.getParent() != null) wm.updateViewLayout(v, lp);
            else wm.addView(v, lp);
        } catch (RuntimeException ignored) { }
    }

    private void remove(View v) {
        if (v == null || v.getParent() == null) return;
        try { wm.removeViewImmediate(v); } catch (RuntimeException ignored) { }
    }

    void shutdown() {
        h.removeCallbacksAndMessages(null);
        for (View v : pics.values()) remove(v);
        for (View v : touches.values()) remove(v);
        pics.clear();
        touches.clear();
    }

    private int dp(float v) { return Math.round(v * svc.getResources().getDisplayMetrics().density); }

    /** Let go sooner than this and it was a tap, even if the hold time is set shorter. */
    static final int TAP = 180;

    // ---- touches: only a hold belongs to the black hole; everything else goes to whatever is underneath

    @SuppressLint("ClickableViewAccessibility")
    private View touchView(String id) {
        View t = new View(svc);
        final boolean[] held = {false}, moved = {false}, drag = {false}, ours = {false}, onBtn = {false};
        final float[] down = {0, 0}, now = {0, 0};
        final List<float[]> pts = new ArrayList<>();
        final int slop = android.view.ViewConfiguration.get(svc).getScaledTouchSlop();
        Runnable shot = () -> { svc.prepare(); svc.grab(); };   // a picture of the screen, and the animation ready to go
        Runnable hold = () -> {
            held[0] = true;
            ScreenBtnView pv = pics.get(id);
            if (pv != null) pv.pressed();
            svc.startTalk(false);
            svc.grabHole(now[0], now[1]);
        };
        t.setOnTouchListener((v, e) -> {
            ScreenBtn b = byId(id);
            if (b == null) return false;
            float x = e.getRawX(), y = e.getRawY();
            now[0] = x;
            now[1] = y;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    svc.fingerDown(e.getEventTime());
                    held[0] = moved[0] = drag[0] = false;
                    ours[0] = svc.passer.isOurs(e);   // our own passed-on tap came back: never pass it on again
                    if (ours[0] || svc.talking()) return true;
                    down[0] = x;
                    down[1] = y;
                    pts.clear();
                    pts.add(new float[]{x, y});
                    onBtn[0] = visible(b).contains(Math.round(x), Math.round(y));
                    int ms = svc.prefs.getInt("hold_ms", 250);
                    svc.passer.open();
                    if (ms <= 140) shot.run(); else h.postDelayed(shot, ms - 140);
                    h.postAtTime(hold, e.getEventTime() + ms);   // counted from the touch itself
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (ours[0]) return true;
                    double far = Math.hypot(x - down[0], y - down[1]);
                    if (held[0] && far > slop && e.getEventTime() - e.getDownTime() < TAP) {
                        // already moving: a swipe or scroll that only looked like a hold
                        held[0] = false;
                        svc.dropTap();
                    }
                    if (held[0]) {   // the hole follows your finger
                        svc.slide(e);
                        return true;
                    }
                    if (svc.talking()) return true;
                    pts.add(new float[]{x, y});
                    if (!moved[0] && far > slop) {
                        moved[0] = true;
                        h.removeCallbacks(shot);
                        h.removeCallbacks(hold);
                        svc.unprepare();
                        boolean flat = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
                        float along = Math.abs(flat ? x - down[0] : y - down[1]), out = Math.abs(flat ? y - down[1] : x - down[0]);
                        drag[0] = onBtn[0] && !b.lockPos && along > out;
                    }
                    if (drag[0]) dragTo(b, x, y, false);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (ours[0]) return true;
                    boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                    h.removeCallbacks(shot);
                    h.removeCallbacks(hold);
                    svc.unprepare();
                    if (held[0] && up && e.getEventTime() - e.getDownTime() < TAP) {
                        held[0] = false;   // let go this fast, it was a tap: hand it to what's underneath
                        svc.dropTap();
                    }
                    if (held[0]) { svc.passer.close(); svc.release(e); return true; }
                    if (drag[0]) { svc.passer.close(); dragTo(b, x, y, true); return true; }
                    if (!up || svc.talking() || pts.isEmpty()) { svc.passer.close(); return true; }
                    pts.add(new float[]{x, y});
                    svc.passer.pass(new ArrayList<>(pts), e.getEventTime() - e.getDownTime(), !moved[0]);
                    return true;
                }
                default:
                    return true;
            }
        });
        return t;
    }

    /** While a tap is being passed on, the activation area lets everything through. */
    void setTouchable(boolean on) {
        for (View v : touches.values()) {
            if (v.getParent() == null) continue;
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
            if (on) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            try { wm.updateViewLayout(v, lp); } catch (RuntimeException ignored) { }
        }
    }

    /** Where the button is actually drawn on the screen. */
    private Rect visible(ScreenBtn b) {
        View pic = pics.get(b.id);
        if (pic == null || pic.getParent() == null) return new Rect();
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) pic.getLayoutParams();
        float[] vis = new ScreenBtnView(svc, b).visibleDp();
        int along = dp(vis[0]), out = dp(vis[1]);
        int cx = lp.x + lp.width / 2, cy = lp.y + lp.height / 2;
        switch (b.edge) {
            case ScreenBtn.TOP: return new Rect(cx - along / 2, lp.y, cx + along / 2, lp.y + out);
            case ScreenBtn.LEFT: return new Rect(lp.x, cy - along / 2, lp.x + out, cy + along / 2);
            case ScreenBtn.RIGHT: return new Rect(lp.x + lp.width - out, cy - along / 2, lp.x + lp.width, cy + along / 2);
            default: return new Rect(cx - along / 2, lp.y + lp.height - out, cx + along / 2, lp.y + lp.height);
        }
    }

    /** Follows the finger along the edge; a side button let go on the other half of the screen jumps to that side. */
    private void dragTo(ScreenBtn b, float rx, float ry, boolean done) {
        Rect s = svc.screen();
        boolean horizontal = b.edge == ScreenBtn.BOTTOM || b.edge == ScreenBtn.TOP;
        int picLen = dp(b.len);
        int edgeLen = horizontal ? s.width() : s.height();
        float c = horizontal ? rx : ry;
        int room = Math.max(1, edgeLen - picLen);
        b.pos = Math.max(0, Math.min(100, Math.round((c - picLen / 2f) * 100f / room)));
        if (done) {
            if (b.edge == ScreenBtn.LEFT && rx > s.width() / 2f) b.edge = ScreenBtn.RIGHT;
            else if (b.edge == ScreenBtn.RIGHT && rx < s.width() / 2f) b.edge = ScreenBtn.LEFT;
            ScreenBtn.save(svc.prefs, list);   // refresh() follows from the saved list
        } else {
            layout();
        }
    }
}
