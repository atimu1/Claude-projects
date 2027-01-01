package com.blackhole.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Keeps the button on screen over other apps and opens the black hole while it's held. */
public class BtnService extends AccessibilityService implements SharedPreferences.OnSharedPreferenceChangeListener {
    static BtnService instance;

    private final Handler h = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    private WindowManager wm;
    private ScreenButtons btn;
    final Passer passer = new Passer(this);
    private boolean redoSoon;
    private Rect keyboard;
    private Talk talk, ready;
    private Bitmap pic;
    private int grabNo;
    private View card;
    private final Runnable hideCard = this::dropCard;
    private final Runnable kbCheck = this::checkKeyboard;
    private final Runnable poke = () -> { if (ready != null) ready.poke(); };
    private final java.util.concurrent.ExecutorService shots = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Runnable redo = () -> { redoSoon = false; if (btn != null) btn.refresh(); };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        Health.watch(this);
        shutdown();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = Look.get(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        btn = new ScreenButtons(this, wm);
        instance = this;
        registerReceiver(gesture, new android.content.IntentFilter("com.blackhole.app.EDGE_GESTURE"), Context.RECEIVER_EXPORTED);
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(power, f);
        listening = true;
        dark = !getSystemService(android.os.PowerManager.class).isInteractive();
        if (!dark) later(300);
        RepairJob.plan(this);
        Repair.running(this);
        Inbox.run(this, true);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (key == null || !(key.equals(ScreenBtn.KEY) || key.startsWith("pass_") || key.equals("tap2"))) later(500);
        if (key == null || key.equals(ScreenBtn.KEY)) {
            if (redoSoon) return;   // keeps up with a slider while it's still moving
            redoSoon = true;
            h.postDelayed(redo, 30);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (btn != null) btn.screenChanged();
        h.removeCallbacks(kbCheck);
        h.postDelayed(kbCheck, 60);
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {   // the phone may have cleared our graphics
            h.removeCallbacks(poke);
            if (!dark) h.postDelayed(poke, 600);
        }
    }

    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        h.postDelayed(redo, 150);   // unfolded, folded or turned
        later(300);
    }

    @Override public boolean onUnbind(Intent i) { shutdown(); return super.onUnbind(i); }
    @Override public void onDestroy() { shutdown(); super.onDestroy(); }

    private void shutdown() {
        if (listening) {
            try { unregisterReceiver(gesture); } catch (RuntimeException ignored) { }
            try { unregisterReceiver(power); } catch (RuntimeException ignored) { }
        }
        listening = false;
        instance = null;
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        discard();
        if (talk != null) { talk.finish(false); dropTalk(); }
        dropCard();
        h.removeCallbacksAndMessages(null);
        redoSoon = false;
        passer.stop();
        if (btn != null) btn.shutdown();
        btn = null;
    }

    private void checkKeyboard() {
        if (btn == null) return;
        Rect found = null;
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                Rect r = new Rect();
                w.getBoundsInScreen(r);
                if (r.height() > dp(60)) found = r;
            }
        } catch (RuntimeException ignored) { }
        if (found == null ? keyboard != null : !found.equals(keyboard)) {
            keyboard = found;
            btn.layout();
        }
    }

    // ---- used by ScreenButtons

    void touchable(boolean on) { if (btn != null) btn.setTouchable(on); }

    Rect keyboardRect() { return keyboard; }

    Rect screen() {
        DisplayMetrics m = new DisplayMetrics();
        ((DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m);
        return new Rect(0, 0, m.widthPixels, m.heightPixels);
    }

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    WindowManager.LayoutParams params(int x, int y, int w, int hgt) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, hgt,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return lp;
    }

    void buzz() { Haptics.once(this, 18, 0.5f); }

    void openApp(String page) {
        try {
            startActivity(new Intent(this, MainActivity.class).putExtra("page", page == null ? "list" : page)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (RuntimeException ignored) { }
    }

    // ---- talking

    boolean talking() { return talk != null; }

    /** Is a newer recording than this one running? */
    boolean talkingOther(Talk t) { return talk != null && talk != t; }

    /** Takes a picture of the screen for the vortex. It stays in memory and is dropped when the hole closes. */
    void grab() {
        pic = null;
        int mine = ++grabNo;
        if (!prefs.getBoolean("pull", true)) return;
        shots.execute(() -> { try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult r) {
                    try (HardwareBuffer hb = r.getHardwareBuffer()) {
                        if (mine != grabNo) return;
                        pic = Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                        if (talk != null) talk.setScreen(pic);
                        else if (ready != null) ready.setScreen(pic);
                    } catch (RuntimeException ignored) { }
                }
                @Override public void onFailure(int code) { }   // the vortex still runs, just without the screen in it
            });
        } catch (RuntimeException ignored) { } });
    }

    private WindowManager.LayoutParams full(boolean touchable, boolean shown) {
        Rect s = screen();
        WindowManager.LayoutParams lp = params(0, 0, s.width(), s.height());
        if (!touchable) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;   // your finger stays on the button
        lp.alpha = shown ? 1f : 0f;
        return lp;
    }

    private boolean put(Talk t, boolean touchable, boolean shown) {
        WindowManager.LayoutParams lp = full(touchable, shown);
        if (shown && touchable) lp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        try { wm.addView(t, lp); return true; } catch (RuntimeException e) { return false; }
    }

    private void show(Talk t, boolean shown, boolean awake) {
        WindowManager.LayoutParams lp = full(false, shown);
        if (awake) lp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        try { wm.updateViewLayout(t, lp); } catch (RuntimeException ignored) { }
    }

    /**
     * The next black hole, fully loaded and waiting, invisible and touching nothing, so a hold only
     * has to switch it on. Rebuilt after each use and whenever a setting or the screen's shape changes.
     */
    private final Runnable load = this::load;

    // A full-screen animation kept ready takes a lot of memory, which makes the phone pick this app when it
    // needs some. So it's let go while the screen is off (or memory is short) and loaded again at unlock.
    private boolean dark;
    private final Runnable letGo = () -> { if (dark) discard(); };
    private final android.content.BroadcastReceiver power = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                dark = true;
                h.removeCallbacks(load);
                h.postDelayed(letGo, 3000);
                return;
            }
            dark = false;
            h.removeCallbacks(letGo);
            android.app.KeyguardManager k = getSystemService(android.app.KeyguardManager.class);
            if (ready == null && (Intent.ACTION_USER_PRESENT.equals(a) || !k.isKeyguardLocked())) later(400);
        }
    };

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (talk == null && (level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE)) discard();
    }

    private void load() {
        if (wm == null || instance != this) return;
        if (talk != null) { later(800); return; }
        discard();
        if (Talk.missing(this) != null) return;
        Talk t = new Talk(this, false, this::dropTalk);
        if (put(t, false, false)) ready = t;
    }

    private void later(long ms) {
        h.removeCallbacks(load);
        if (!dark) h.postDelayed(load, ms);
    }

    private void discard() {
        Talk t = ready;
        ready = null;
        if (t != null) try { wm.removeViewImmediate(t); } catch (RuntimeException ignored) { }
    }

    private long downAt;
    /** Milliseconds from the touch: until this app heard of it, until the hold counted, until it was on screen. */
    static volatile int msHeard, msHold, msShown;

    /** Your finger landed. */
    void fingerDown(long eventTime) {
        downAt = eventTime;
        msHeard = (int) (android.os.SystemClock.uptimeMillis() - eventTime);
    }

    /** It may turn into a hold: let the waiting one be seen (it draws nothing yet). */
    void prepare() {
        if (talk != null) return;
        if (ready == null) load();
        if (ready != null) show(ready, true, false);
    }

    void unprepare() {
        if (ready != null) show(ready, false, false);
    }

    void startTalk(boolean handsFree) {
        if (talk != null) return;
        String need = Talk.missing(this);
        if (need != null) {
            Toast.makeText(this, need, Toast.LENGTH_LONG).show();   // never opens the app: you may just be typing
            return;
        }
        dropCard();
        long now = android.os.SystemClock.uptimeMillis(), down = handsFree ? now : downAt;
        msHold = (int) (now - down);
        Talk t = handsFree ? null : ready;
        if (t == null) {
            t = new Talk(this, handsFree, this::dropTalk);
            if (!put(t, handsFree, true)) return;
        } else {
            ready = null;
            show(t, true, true);
        }
        talk = t;
        if (pic != null) t.setScreen(pic);
        t.getViewTreeObserver().registerFrameCommitCallback(() -> msShown = (int) (android.os.SystemClock.uptimeMillis() - down));
        t.begin(now - down);
    }

    /** From the Home screen widget: no finger to hold, so a tap ends it. */
    void handsFree() {
        if (talk != null) return;
        h.postDelayed(this::grab, 120);
        h.postDelayed(() -> startTalk(true), 260);
    }

    /** PyroPhone says one of its edge gestures was used. All it can do is end the pull early. */
    private boolean listening;
    private final android.content.BroadcastReceiver gesture = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (talk != null) talk.fizzle(); }
    };

    /** While the screen is being swallowed, touches stay here (nothing under it can be hit by accident) and edge gestures end it. */
    void catchTouches(Talk t, float seconds) {
        if (talk != t) return;
        touchable(t, true);
        h.postDelayed(() -> { if (talk == t) touchable(t, false); }, Math.max(0, Math.round(seconds * 1000) - 350));
    }

    void letThrough(Talk t) { if (talk == t) touchable(t, false); }

    private void touchable(Talk t, boolean on) {
        WindowManager.LayoutParams lp = full(on, true);
        lp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        try { wm.updateViewLayout(t, lp); } catch (RuntimeException ignored) { }
    }

    void grabHole(float x, float y) { if (talk != null) talk.grab(x, y); }

    void slide(android.view.MotionEvent e) { if (talk != null) talk.slide(e); }

    void release(android.view.MotionEvent e) { if (talk != null) talk.release(e); }

    /** The touch turned out to be a tap or a swipe, not a hold. */
    void dropTap() { if (talk != null) talk.drop(); }

    private void dropTalk() {
        Talk t = talk;
        talk = null;
        pic = null;
        grabNo++;
        if (t != null) try { wm.removeViewImmediate(t); } catch (RuntimeException ignored) { }
        if (instance == this) later(250);
    }

    // ---- what was just added

    void showCard(List<Tasks.Task> pts) {
        if (!prefs.getBoolean("card", true) || wm == null) return;
        dropCard();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF0101016);
        g.setCornerRadius(dp(20));
        g.setStroke(dp(1), 0x33FFFFFF);
        box.setBackground(g);
        int shown = Math.min(6, pts.size());
        for (int i = 0; i < shown; i++) box.addView(cardRow(pts.get(i)));
        TextView foot = label(pts.size() > shown ? "+ " + (pts.size() - shown) + " more · tap to open" : "Tap a color to change how urgent it is · ✎ edit · ✕ delete", 11, 0xFFA1A1AA);
        foot.setPadding(0, dp(4), 0, 0);
        foot.setOnClickListener(v -> { dropCard(); openApp(null); });
        box.addView(foot);
        int w = Math.min(screen().width() - dp(32), dp(420));
        WindowManager.LayoutParams lp = params((screen().width() - w) / 2, dp(56), w, WindowManager.LayoutParams.WRAP_CONTENT);
        try { wm.addView(box, lp); } catch (RuntimeException e) { return; }
        card = box;
        box.setAlpha(0);
        box.animate().alpha(1).setDuration(200);
        h.postDelayed(hideCard, cardMs());
    }

    private int cardMs() { return prefs.getInt("card_s", 8) * 1000; }

    private void editPoint(String id) {
        dropCard();
        try {
            startActivity(new Intent(this, EditActivity.class).putExtra("id", id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
        } catch (RuntimeException ignored) { }
    }

    private View cardRow(Tasks.Task t) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView pill = label("", 12, 0xFFFFFFFF);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(0, dp(7), 0, dp(7));
        paint(pill, t.p);
        pill.setOnClickListener(v -> {
            t.p = (t.p + 1) % 4;
            int p = t.p;
            Tasks.edit(this, t.id, x -> x.p = p);
            paint(pill, p);
            h.removeCallbacks(hideCard);
            h.postDelayed(hideCard, cardMs());
        });
        r.addView(pill, new LinearLayout.LayoutParams(dp(66), -2));
        TextView x = label(t.text, 15, 0xFFFFFFFF);
        x.setPadding(dp(10), dp(9), 0, dp(9));
        x.setOnClickListener(v -> editPoint(t.id));
        r.addView(x, new LinearLayout.LayoutParams(0, -2, 1));
        TextView ed = label("✎", 20, 0xFFFFFFFF), del = label("✕", 18, 0xFFFF7B7B);
        ed.setContentDescription("Edit " + t.text);
        del.setContentDescription("Delete " + t.text);
        for (TextView b : new TextView[]{ed, del}) {
            b.setGravity(Gravity.CENTER);
            r.addView(b, new LinearLayout.LayoutParams(dp(42), dp(44)));
        }
        ed.setOnClickListener(v -> editPoint(t.id));
        del.setOnClickListener(v -> {
            Tasks.Task gone = Tasks.delete(this, t.id);
            r.removeAllViews();
            TextView undo = label("Deleted · tap to undo", 14, 0xFFA1A1AA);
            undo.setPadding(dp(4), dp(12), 0, dp(12));
            r.addView(undo, new LinearLayout.LayoutParams(0, -2, 1));
            undo.setOnClickListener(k -> {
                if (gone != null) Tasks.add(this, List.of(gone));
                dropCard();
            });
            h.removeCallbacks(hideCard);
            h.postDelayed(hideCard, cardMs());
        });
        return r;
    }

    private void paint(TextView pill, int p) {
        GradientDrawable g = new GradientDrawable();
        int c = Tasks.color(this, p);
        g.setColor(c);
        g.setCornerRadius(dp(10));
        pill.setBackground(g);
        pill.setText(Tasks.NAMES[p]);
        pill.setTextColor(Look.ink(c));
    }

    private TextView label(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private void dropCard() {
        h.removeCallbacks(hideCard);
        View c = card;
        card = null;
        if (c != null) try { wm.removeViewImmediate(c); } catch (RuntimeException ignored) { }
    }

    static boolean enabled(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on == null) return false;
        android.content.ComponentName me = new android.content.ComponentName(c, BtnService.class);
        for (String s : on.split(":")) if (me.equals(android.content.ComponentName.unflattenFromString(s))) return true;
        return false;
    }
}
