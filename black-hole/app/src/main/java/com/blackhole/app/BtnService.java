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
import android.os.VibrationEffect;
import android.os.Vibrator;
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
    private final Runnable redo = () -> { redoSoon = false; if (btn != null) btn.refresh(); };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        shutdown();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = Look.get(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        btn = new ScreenButtons(this, wm);
        instance = this;
        h.postDelayed(this::warmUp, 400);
        Inbox.run(this, true);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if ("style".equals(key)) h.postDelayed(this::warmUp, 200);
        if (key == null || key.equals(ScreenBtn.KEY)) {
            if (redoSoon) return;   // keeps up with a slider while it's still moving
            redoSoon = true;
            h.postDelayed(redo, 30);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        h.removeCallbacks(kbCheck);
        h.postDelayed(kbCheck, 60);
    }

    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        h.postDelayed(redo, 150);   // unfolded, folded or turned
    }

    @Override public boolean onUnbind(Intent i) { shutdown(); return super.onUnbind(i); }
    @Override public void onDestroy() { shutdown(); super.onDestroy(); }

    private void shutdown() {
        instance = null;
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        unprepare();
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

    void buzz() {
        if (!prefs.getBoolean("buzz", true)) return;
        try { getSystemService(Vibrator.class).vibrate(VibrationEffect.createOneShot(18, 120)); }
        catch (RuntimeException ignored) { }
    }

    void openApp(String page) {
        try {
            startActivity(new Intent(this, MainActivity.class).putExtra("page", page == null ? "list" : page)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (RuntimeException ignored) { }
    }

    // ---- talking

    boolean talking() { return talk != null; }

    /** Takes a picture of the screen for the vortex. It stays in memory and is dropped when the hole closes. */
    void grab() {
        pic = null;
        int mine = ++grabNo;
        if (!prefs.getBoolean("pull", true)) return;
        try {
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
        } catch (RuntimeException ignored) { }
    }

    /** Runs the animation once in a window too small to see, so the first real launch isn't the slow one. */
    private void warmUp() {
        if (wm == null || talk != null) return;
        HoleView v = new HoleView(this);
        WindowManager.LayoutParams lp = params(0, 0, 4, 4);
        lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm.addView(v, lp); } catch (RuntimeException e) { return; }
        h.postDelayed(() -> { try { wm.removeViewImmediate(v); } catch (RuntimeException ignored) { } }, 900);
    }

    private boolean put(Talk t, boolean touchable) {
        Rect s = screen();
        WindowManager.LayoutParams lp = params(0, 0, s.width(), s.height());
        if (!touchable) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;   // your finger stays on the button
        lp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        try { wm.addView(t, lp); return true; } catch (RuntimeException e) { return false; }
    }

    /** Your finger is down: have everything in place, invisible, for the moment it counts as a hold. */
    void prepare() {
        if (talk != null || ready != null || Talk.missing(this) != null) return;
        Talk t = new Talk(this, false, this::dropTalk);
        if (put(t, false)) ready = t;
    }

    void unprepare() {
        Talk t = ready;
        ready = null;
        if (t != null) try { wm.removeViewImmediate(t); } catch (RuntimeException ignored) { }
    }

    void startTalk(boolean handsFree) {
        if (talk != null) return;
        String need = Talk.missing(this);
        if (need != null) {
            Toast.makeText(this, need, Toast.LENGTH_LONG).show();   // never opens the app: you may just be typing
            return;
        }
        dropCard();
        if (handsFree) unprepare();
        Talk t = ready;
        ready = null;
        if (t == null) {
            t = new Talk(this, handsFree, this::dropTalk);
            if (!put(t, handsFree)) return;
        }
        talk = t;
        if (pic != null) t.setScreen(pic);
        t.begin();
    }

    /** From the Home screen widget: no finger to hold, so a tap ends it. */
    void handsFree() {
        if (talk != null) return;
        h.postDelayed(this::grab, 120);
        h.postDelayed(() -> startTalk(true), 260);
    }

    void cancelArmed(boolean on) {
        if (talk != null) talk.armCancel(on);
        buzz();
    }

    /** The touch turned out to be a tap or a swipe, not a hold. */
    void dropTap() { if (talk != null) talk.drop(); }

    void endTalk(boolean cancel) {
        if (talk == null) return;
        buzz();
        talk.finish(cancel);
    }

    private void dropTalk() {
        Talk t = talk;
        talk = null;
        pic = null;
        grabNo++;
        if (t != null) try { wm.removeViewImmediate(t); } catch (RuntimeException ignored) { }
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
