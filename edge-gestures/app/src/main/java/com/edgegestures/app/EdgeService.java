package com.edgegestures.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Draws the edge strips over everything and runs their gestures. */
public class EdgeService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    static EdgeService instance;

    ButtonEngine buttons;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<ZoneView> views = new ArrayList<>();
    private WindowManager wm;
    Store store;
    private Vibrator vib;

    private Rect keyboard;          // null when the keyboard is closed
    private String foreground = "";
    private int replaying;

    // Cached settings, read by ZoneView.
    float swipePx = 60;
    int holdMs = 450;
    /** Swipes tilted up to this many degrees still count as straight Out. */
    double outAngle = 40;
    boolean highlight = true;
    /** Test mode: every bar shows (even ones that are off), swipes buzz and say what they'd do, nothing launches. */
    boolean testMode;
    int testOpacity = 35;
    int barStyle;
    private android.widget.Toast lastToast;
    private boolean vibrate = true;

    private final Runnable relayout = this::layoutAll;
    private final Runnable restoreTouch = () -> {
        replaying = 0;
        setTouchable(true);
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        store = new Store(this);
        store.upgradeLayout();
        if (!store.p.contains("pass_v2")) {   // the wait used to creep up to 300 ms and never came down
            store.p.edit().putInt("pass_delay", 40).putInt("pass_v2", 1).apply();
        }
        try {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            info.eventTypes |= AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED;   // only to know THAT you're typing
            setServiceInfo(info);
        } catch (RuntimeException ignored) { }
        PanelOverlay.warmUp(this);
        store.p.registerOnSharedPreferenceChangeListener(this);
        readSettings();
        rebuild();
        buttons = new ButtonEngine(this, store);
        screenBtns = new ScreenButtons(this, wm);
        flashFx = new FlashFx(this, wm);
        registerReceiver(unlocked, new android.content.IntentFilter(android.content.Intent.ACTION_USER_PRESENT));
        unlockedOn = true;
        Torch.init(this);
        h.postDelayed(this::torchChanged, 500);   // in case the flashlight was already on
    }

    FlashFx flashFx;

    /** The flashlight turned on or off, from anywhere. */
    void torchChanged() {
        if (flashFx != null) flashFx.update();
        if (screenBtns != null) screenBtns.torchChanged();
    }

    ScreenButtons screenBtns;

    Rect keyboardRect() { return keyboard; }

    @Override
    protected boolean onKeyEvent(android.view.KeyEvent e) {
        return buttons != null && buttons.onKey(e);
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        shutdown();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    /** At unlock, asks Black Hole to check that its button is still running (it repairs itself if the phone closed it). */
    private boolean unlockedOn;
    private final android.content.BroadcastReceiver unlocked = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, android.content.Intent i) {
            try {
                sendBroadcast(new android.content.Intent("com.blackhole.app.CHECK").setClassName("com.blackhole.app", "com.blackhole.app.CheckReceiver"));
            } catch (RuntimeException ignored) { }
        }
    };

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE) PanelOverlay.dropIcons();
    }

    private void shutdown() {
        if (unlockedOn) try { unregisterReceiver(unlocked); } catch (RuntimeException ignored) { }
        unlockedOn = false;
        if (store != null) store.p.unregisterOnSharedPreferenceChangeListener(this);
        h.removeCallbacksAndMessages(null);
        if (buttons != null) buttons.shutdown();
        buttons = null;
        if (screenBtns != null) screenBtns.shutdown();
        screenBtns = null;
        if (flashFx != null) flashFx.hide();
        flashFx = null;
        removeAll();
        views.clear();
        removeFx();
        closePanel();
        if (instance == this) instance = null;
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Rotation or folding/unfolding: the screen size changed.
        h.removeCallbacks(relayout);
        h.postDelayed(relayout, 120);
        removeFx();   // re-added at the new screen size next time
        if (buttons != null) h.postDelayed(() -> { if (buttons != null) buttons.layoutSpot(); }, 150);
        closePanel();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (key != null && key.startsWith("fl_")) {
            if (flashFx != null) flashFx.update();
            return;
        }
        if (ScreenBtn.KEY.equals(key)) {
            if (screenBtns != null) screenBtns.refresh();
            return;
        }
        if (key != null && Store.isButtonKey(key)) {   // nothing to do with the edge bars
            if (buttons != null) buttons.refresh();
            return;
        }
        readSettings();
        if (Store.K_ZONES.equals(key) || (key != null && key.startsWith("u_")) || (key != null && key.startsWith("gap_") && key.endsWith("_on"))) rebuild();
        else {
            layoutAll();
            for (ZoneView v : views) v.invalidate();
        }
    }

    private void readSettings() {
        swipePx = dp(store.swipeDp());
        holdMs = store.holdMs();
        outAngle = store.outAngle();
        highlight = store.highlight();
        vibrate = store.vibrate();
        passDelay = store.p.getInt("pass_delay", 40);
        testMode = store.p.getBoolean("test_mode", false);
        testOpacity = store.p.getInt("test_opacity", 35);
        barStyle = store.barStyle();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        int type = e.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) { typed(); if (screenBtns != null) screenBtns.screenChanged(); return; }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getPackageName() != null) {
            String pkg = e.getPackageName().toString();
            boolean other = !pkg.equals("com.android.systemui") && !pkg.equals(imePackage());
            // An app opened (e.g. from a widget in a panel): put the panel away.
            // The app that was already on screen doesn't count: opening the panel takes its focus (and its
            // keyboard), and some apps report their screen again when that happens, which closed the panel at once.
            if (other && panel != null && panel.shown && !pkg.equals(getPackageName())
                    && !pkg.equals(panelOver) && SystemClock.uptimeMillis() - panelAt > 700
                    && keyboard == null && !panel.typing() && isAppWindow(e)) panel.flyAway();
            if (pkg.equals(expectedApp)) expectedApp = null;
            if (other && !pkg.equals(foreground)) {
                foreground = pkg;
                layoutAll();
            }
        }
        checkKeyboard();
        if (screenBtns != null) screenBtns.screenChanged();
        // The keyboard slides in and out over a moment, and the phone reports it with a delay; look a few
        // more times right away so things that follow the keyboard keep up with it.
        int t = e.getEventType();
        if (t == AccessibilityEvent.TYPE_WINDOWS_CHANGED || t == AccessibilityEvent.TYPE_VIEW_FOCUSED) quickLook();
    }

    private final Runnable look = this::checkKeyboard;

    private void quickLook() {
        h.removeCallbacks(look);
        for (int ms : new int[]{60, 180, 380, 650}) h.postDelayed(look, ms);
    }

    /** True when the event is a real app screen opening (not a keyboard, popup or suggestion strip). */
    private boolean isAppWindow(AccessibilityEvent e) {
        CharSequence cls = e.getClassName();
        if (cls == null) return false;
        String c = cls.toString();
        if (c.contains("Toast") || c.contains("PopupWindow") || c.contains("Dialog") || c.contains("InputMethod")
                || c.contains("Keyboard") || c.contains("Autofill") || c.contains("FrameLayout") || c.contains("LinearLayout")) {
            return false;
        }
        return true;
    }

    private String imePackage() {
        String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (id == null) return "";
        int slash = id.indexOf('/');
        return slash > 0 ? id.substring(0, slash) : id;
    }

    private String homePkg;

    private String homePkg() {
        if (homePkg == null) {
            try {
                android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(
                        new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0);
                homePkg = ri != null && ri.activityInfo != null ? ri.activityInfo.packageName : "";
            } catch (RuntimeException e) { homePkg = ""; }
        }
        return homePkg;
    }

    private void checkKeyboard() {
        Rect found = null;
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    Rect r = new Rect();
                    w.getBoundsInScreen(r);
                    // the biggest one is the keyboard; key previews and popups are their own small windows
                    if (r.height() > dp(60) && (found == null || r.width() * r.height() > found.width() * found.height())) found = r;
                }
            }
        } catch (RuntimeException ignored) { }
        // In Recents or on the Home Screen the keyboard's window can still be listed (it's part of the
        // shrunken app card), which left buttons floating where the keyboard used to be. It isn't open there.
        if (found != null && foreground != null && foreground.equals(homePkg())) found = null;
        boolean changed = (found == null) != (keyboard == null)
                || (found != null && !found.equals(keyboard));
        if (!changed) { h.removeCallbacks(applyKb); pendingKb = null; return; }
        // While typing, the keyboard's top edge can bob for a moment (a key preview or the suggestion
        // strip changing). Small moves of the top only count once they last, so things above the
        // keyboard don't jump with every key press. Opening, closing and big changes apply at once.
        // only a small wobble of a keyboard that has been sitting still counts; while it opens or closes, follow it
        boolean settled = keyboard != null && SystemClock.uptimeMillis() - kbSince > 700;
        boolean sameBottom = found != null && keyboard != null && found.bottom == keyboard.bottom;
        // Some keyboards briefly report themselves taller while they show an inline suggestion (the grey
        // "of July" text) or a chip above the keys, and buttons that sit above the keyboard jumped up with
        // it. Once the keyboard has settled, growing taller only counts if it lasts; shrinking counts at once.
        long wait = 0;
        if (settled && sameBottom && found.top < keyboard.top) wait = 2500;
        else if (settled && sameBottom && Math.abs(found.top - keyboard.top) < dp(60)) wait = 600;
        if (wait > 0) {
            if (pendingKb == null || !pendingKb.equals(found)) {
                pendingKb = found;
                h.removeCallbacks(applyKb);
                h.postDelayed(applyKb, wait);
            }
            return;
        }
        h.removeCallbacks(applyKb);
        pendingKb = null;
        setKeyboard(found);
    }

    private Rect pendingKb;
    private final Runnable applyKb = () -> {
        Rect r = pendingKb;
        pendingKb = null;
        if (r != null) setKeyboard(r);
    };

    private long kbSince;

    private void setKeyboard(Rect found) {
        if ((found == null) != (keyboard == null)) kbSince = SystemClock.uptimeMillis();
        keyboard = found;
        if (found == null) typing = false;
        layoutAll();
    }

    // ---- strips

    private void rebuild() {
        removeAll();
        views.clear();
        for (Zone z0 : store.zones()) {
            Zone z = store.resolve(z0);
            if (store.gapOn(z.side)) {
                // two windows with a hole between them for the phone's own edge swipe
                ZoneView a = new ZoneView(this, this, z);
                a.part = 0;
                ZoneView b = new ZoneView(this, this, z);
                b.part = 1;
                views.add(a);
                views.add(b);
            } else {
                views.add(new ZoneView(this, this, z));
            }
        }
        layoutAll();
    }

    private void removeAll() {
        for (ZoneView v : views) detach(v);
    }

    Rect screen() {
        DisplayMetrics m = new DisplayMetrics();
        DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
        d.getRealMetrics(m);
        return new Rect(0, 0, m.widthPixels, m.heightPixels);
    }

    void layoutAll() {
        if (wm == null) return;
        if (screenBtns != null) screenBtns.layout();
        Rect s = screen();
        boolean landscape = s.width() > s.height();
        Set<String> excluded = store.excluded();
        boolean off = store.paused()
                || (landscape && store.offInLandscape())
                || excluded.contains(foreground);
        boolean kbOpen = keyboard != null && keyboard.top > 0 && keyboard.top < s.height();

        for (ZoneView v : views) {
            Zone z = v.zone;
            int w = Math.max(1, dp(z.widthDp));
            int top = s.height() * Math.min(z.top, z.bottom) / 100;
            int bottom = s.height() * Math.max(z.top, z.bottom) / 100;
            if (bottom - top < dp(24)) bottom = top + dp(24);
            boolean show = testMode || (!off && z.enabled);
            boolean move = false;
            switch (z.kb) {
                case Zone.KB_HIDE: if (kbOpen) show = false; break;
                case Zone.KB_ONLY: if (!kbOpen) show = false; else move = true; break;
                case Zone.KB_MOVE: if (kbOpen) move = true; break;
                default: break;
            }
            if (move) {
                int hgt = bottom - top;
                bottom = keyboard.top;
                top = Math.max(0, bottom - hgt);
                if (v.part == 1) show = false;
            } else if (v.part >= 0) {
                int gTop = s.height() * Math.min(store.gapTop(z.side), store.gapBottom(z.side)) / 100;
                int gBot = s.height() * Math.max(store.gapTop(z.side), store.gapBottom(z.side)) / 100;
                if (v.part == 0) bottom = Math.min(bottom, gTop);
                else top = Math.max(top, gBot);
                if (bottom - top < dp(12)) show = false;
            }
            int x = z.side == Zone.LEFT ? 0 : s.width() - w;
            if (show) attach(v, x, top, w, bottom - top);
            else detach(v);
        }
    }

    WindowManager.LayoutParams params(int x, int y, int w, int hgt) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, hgt,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (replaying > 0) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        return lp;
    }

    private void attach(ZoneView v, int x, int y, int w, int hgt) {
        WindowManager.LayoutParams lp = params(x, y, w, hgt);
        if (v == opened || overKeys(y, hgt)) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (v.attached && v.getLayoutParams() instanceof WindowManager.LayoutParams) {   // nothing moved: leave it alone
            WindowManager.LayoutParams o = (WindowManager.LayoutParams) v.getLayoutParams();
            if (o.x == lp.x && o.y == lp.y && o.width == lp.width && o.height == lp.height && o.flags == lp.flags) return;
        }
        try {
            if (v.attached) wm.updateViewLayout(v, lp);
            else {
                wm.addView(v, lp);
                v.attached = true;
            }
            v.invalidate();
        } catch (RuntimeException ignored) { }
    }

    private void detach(ZoneView v) {
        if (!v.attached) return;
        if (v == opened) opened = null;
        try {
            wm.removeViewImmediate(v);
        } catch (RuntimeException ignored) { }
        v.attached = false;
    }

    private void setTouchable(boolean on) {
        List<android.view.View> all = new ArrayList<>();
        for (ZoneView v : views) if (v.attached) all.add(v);
        if (buttons != null && buttons.spot != null && buttons.spot.attached) all.add(buttons.spot);
        for (android.view.View v : all) {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
            if (lp == null) continue;
            if (on && !(v instanceof ZoneView && overKeys(lp.y, lp.height))) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            try {
                wm.updateViewLayout(v, lp);
            } catch (RuntimeException ignored) { }
        }
    }

    // ---- typing: bars lying over the keyboard step aside while you type, so keys react at once

    private boolean typing;
    private ZoneView opened;      // the bar under your finger, already letting the next touch through
    private long openedAt;
    private final Runnable typingOver = () -> {
        typing = false;
        if (replaying == 0 && opened == null) setTouchable(true);
    };

    private void typed() {
        int pause = store == null ? 0 : store.p.getInt("type_pause", 900);
        if (pause <= 0 || keyboard == null) return;
        h.removeCallbacks(typingOver);
        h.postDelayed(typingOver, pause);
        if (typing) return;
        typing = true;
        if (replaying == 0 && opened == null) setTouchable(true);   // applies it to the bars over the keys
    }

    private boolean overKeys(int top, int height) {
        return typing && keyboard != null && top + height > keyboard.top;
    }


    /** Called as a finger lands: the bar keeps this touch, but a tap can then be passed on without waiting. */
    void openEarly(ZoneView v) {
        if (testMode || replaying > 0 || !v.attached) return;
        opened = v;
        openedAt = android.os.SystemClock.uptimeMillis();
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
        lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm.updateViewLayout(v, lp); } catch (RuntimeException ignored) { }
    }

    /** The finger left and nothing is being passed on: catch touches again. */
    void closeEarly() {
        if (opened == null) return;
        opened = null;
        if (replaying == 0) setTouchable(true);
    }

    // ---- called by the strips

    void fire(Zone z, int slot, FxView.Gest g) {
        String code = z.actions[slot];
        // Black Hole fades out its long pull when an edge gesture is used.
        try { sendBroadcast(new android.content.Intent("com.blackhole.app.EDGE_GESTURE").setPackage("com.blackhole.app")); } catch (RuntimeException ignored) { }
        // 0. A gesture while a panel is open: the panel shatters (or closes) first.
        if (panel != null && panel.shown) {
            panel.closeByGesture(g.x, g.y, g.dx, g.dy);
            if (code != null && code.startsWith(Actions.PANEL + ":")) {   // same kind of gesture = close it
                buzz();
                return;
            }
        }
        // 1. The action itself, right away.
        if (testMode) {
            String gname = Zone.slotLabel(slot);
            String what = code == null || code.isEmpty() ? "nothing set" : Actions.label(this, code);
            if (lastToast != null) lastToast.cancel();
            lastToast = android.widget.Toast.makeText(this, "Test · " + z.name + " · " + gname + " → " + what,
                    android.widget.Toast.LENGTH_SHORT);
            lastToast.show();
        } else if ("screenshot".equals(code)) {
            // Wait a moment so the bar and animations aren't in the picture.
            h.postDelayed(() -> Actions.perform(this, code), 120);
            buzz();
            h.postDelayed(() -> { try { playFx(z, slot, g); } catch (RuntimeException ignored) { } }, 700);
            return;
        } else {
            lastSide = z.side;
            Actions.perform(this, code);
        }
        buzz();
        // 3. Animations on the next frame, so they never hold up the action.
        h.post(() -> {
            try {
                playFx(z, slot, g);
            } catch (RuntimeException ignored) { }
        });
    }

    // ---- edge panels

    private PanelOverlay panel;
    private String panelOver;
    private long panelAt;
    private int lastSide = Zone.RIGHT;

    /** Opens the edge panels at this panel, on the side of the bar that was swiped (or the panel's own side). */
    void openPanel(String id) {
        if (wm == null) return;
        if (panel == null) panel = new PanelOverlay(this, wm, store);
        Tv.checkIfStale(this);   // so a TV widget in the panel shows the right color
        panelOver = foreground;
        panelAt = SystemClock.uptimeMillis();
        panel.open(id, lastSide);
    }

    void openPanelFrom(String id, int side) {
        lastSide = side;
        openPanel(id);
    }

    void closePanel() {
        if (panel != null) panel.close();
    }

    // ---- making sure an app we opened really opened

    private String expectedApp;
    private final Runnable checkLaunch = () -> {
        String pkg = expectedApp;
        expectedApp = null;
        if (pkg == null || pkg.equals(foreground)) return;
        String name = Actions.appName(this, pkg);
        android.widget.Toast.makeText(this, name + " didn't open. Your phone may be blocking it: Settings → Apps → App launch → "
                + name + " → Manage manually → turn on \"Secondary launch\".", android.widget.Toast.LENGTH_LONG).show();
    };

    void expectLaunch(String pkg) {
        expectedApp = pkg;
        h.removeCallbacks(checkLaunch);
        h.postDelayed(checkLaunch, 2500);
    }

    void buzz() {
        if (vibrate && vib != null && vib.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= 29) vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
                else vib.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE));
            } catch (RuntimeException ignored) { }
        }
    }

    // ---- animations

    private FxView fx;
    private boolean fxAttached;
    private final Runnable removeFxIfIdle = () -> { if (fx != null && !fx.busy()) removeFx(); };

    private void removeFx() {
        if (fx != null && fxAttached) {
            try { wm.removeViewImmediate(fx); } catch (RuntimeException ignored) { }
        }
        fxAttached = false;
        fx = null;
    }

    private FxView fxLayer() {
        if (fx != null && fxAttached) return fx;
        fx = new FxView(this);
        fx.onIdle = () -> { h.removeCallbacks(removeFxIfIdle); h.postDelayed(removeFxIfIdle, 600); };
        Rect s = screen();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                s.width(), s.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(fx, lp);
            fxAttached = true;
        } catch (RuntimeException e) {
            fx = null;
        }
        return fx;
    }

    private void playFx(Zone z, int slot, FxView.Gest g) {
        if (!store.fxOn() || g == null) return;
        List<String> list = store.effectsFor(z, slot);
        if (list.isEmpty()) return;
        int mode = store.fxColorMode();
        g.rainbow = mode == 1;
        g.boltColor = store.boltColor();
        g.color = mode == 2 ? store.fxColor() : z.color;
        float k = store.fxSpeedScale() ? Math.max(0.7f, Math.min(2.2f, g.k / 1.6f)) : 1f;
        g.k = k * store.fxSize() / 100f;
        float len = store.fxLength() / 100f;
        FxView layer = fxLayer();
        if (layer == null) return;
        h.removeCallbacks(removeFxIfIdle);
        List<String> later = new ArrayList<>();
        for (String id : list) {
            if (FxView.needsBackdrop(id) && Build.VERSION.SDK_INT >= 30) later.add(id);
            else layer.play(id, g, len);
        }
        if (later.isEmpty()) return;
        // Shake, earthquake and glitch move a picture of the screen. The picture is only kept in memory.
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult r) {
                    try {
                        android.graphics.Bitmap b = android.graphics.Bitmap.wrapHardwareBuffer(
                                r.getHardwareBuffer(), r.getColorSpace());
                        FxView l = fxLayer();
                        if (l == null) return;
                        l.backdrop = b;
                        for (String id : later) l.play(id, g, len);
                    } catch (RuntimeException ignored) { }
                }
                @Override public void onFailure(int code) {
                    FxView l = fxLayer();
                    if (l != null) for (String id : later) l.play(id, g, len);
                }
            });
        } catch (RuntimeException e) {
            for (String id : later) layer.play(id, g, len);
        }
    }

    void fxShatter(android.graphics.Bitmap pic, android.graphics.RectF where, int color, float fx, float fy, float speed,
                   int mode, float hx, float hy) {
        FxView layer = fxLayer();
        if (layer == null) return;
        h.removeCallbacks(removeFxIfIdle);
        layer.shatter(pic, where, color, fx, fy, speed, mode, hx, hy);
    }

    /** The bar (if any) under this screen point, for touches that land on an open panel. */
    ZoneView zoneAt(float x, float y) {
        for (int i = views.size() - 1; i >= 0; i--) {
            ZoneView v = views.get(i);
            if (!v.attached || v.getWidth() == 0) continue;
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            if (x >= loc[0] && x < loc[0] + v.getWidth() && y >= loc[1] && y < loc[1] + v.getHeight()) return v;
        }
        return null;
    }

    void fxTrack(float x, float y) {
        if (fx != null && fxAttached) fx.track(x, y);
    }

    void fxRelease() {
        if (fx != null && fxAttached) fx.release();
    }

    // ---- tap pass-through

    private GestureDescription pending;   // the touch being played back
    private boolean bounced;              // it landed on a strip instead of going through
    private int tries;
    private int passDelay = 40;
    private float sendX, sendY;           // ms to wait for strips to stop catching touches; learns upward

    boolean isReplaying() { return replaying > 0; }

    /**
     * Called by a strip for every touch while a playback is in progress. Any such
     * touch is our own playback that hit the strip because Android hadn't yet let
     * touches through. Swallow it, wait longer next time, and resend.
     */
    void noteBounce(int action, float x, float y) {
        if (action != android.view.MotionEvent.ACTION_DOWN) return;
        if (Math.hypot(x - sendX, y - sendY) > dp(6)) return;   // a real finger, not our playback
        bounced = true;
        if (passDelay < 300) {
            passDelay = Math.min(300, passDelay + 15);
            store.setInt("pass_delay", passDelay);
        }
        bump("bounced");
        setTouchable(false);
    }

    private void bump(String key) {
        android.content.SharedPreferences st = getSharedPreferences("stats", MODE_PRIVATE);
        st.edit().putInt(key, st.getInt(key, 0) + 1).apply();
    }

    /**
     * Sends a touch that landed on a strip to whatever is underneath: the strips
     * stop catching touches, the same touch is played back, then they catch
     * touches again.
     */
    void replay(List<float[]> pts, long duration, boolean tap) {
        if (pts.isEmpty() || replaying > 0) return;
        Path path = new Path();
        float[] first = pts.get(0);
        path.moveTo(Math.max(0, first[0]), Math.max(0, first[1]));
        sendX = Math.max(0, first[0]);
        sendY = Math.max(0, first[1]);
        long dur;
        if (tap) {
            dur = Math.max(1, Math.min(duration, 20));
        } else {
            int step = Math.max(1, pts.size() / 60);
            float[] last = first;
            for (int i = step; i < pts.size(); i += step) {
                last = pts.get(i);
                path.lineTo(Math.max(0, last[0]), Math.max(0, last[1]));
            }
            float[] end = pts.get(pts.size() - 1);
            if (end != last) path.lineTo(Math.max(0, end[0]), Math.max(0, end[1]));
            dur = Math.max(1, Math.min(duration, GestureDescription.getMaxGestureDuration()));
        }
        try {
            pending = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, dur))
                    .build();
        } catch (RuntimeException e) {
            return;
        }
        replaying = 1;
        tries = 0;
        setTouchable(false);
        h.removeCallbacks(restoreTouch);
        h.postDelayed(restoreTouch, dur + 3000);   // safety net
        // the time your finger was down already counts toward the wait, so a normal tap goes out at once
        long waited = opened != null ? android.os.SystemClock.uptimeMillis() - openedAt : 0;
        opened = null;
        h.postDelayed(this::send, Math.max(0, passDelay - waited));
    }

    private void send() {
        if (pending == null) { finished(); return; }
        bounced = false;
        tries++;
        bump("sent");
        boolean ok = dispatchGesture(pending, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { afterSend(true); }
            @Override public void onCancelled(GestureDescription d) { afterSend(false); }
        }, h);
        if (!ok) { bump("failed"); finished(); }
    }

    private void afterSend(boolean completed) {
        if (!completed) bump("cancelled");
        if (bounced && tries < 4) {
            // It hit our strip: try again, waiting longer.
            setTouchable(false);
            h.postDelayed(this::send, passDelay);
            return;
        }
        if (!bounced && completed) bump("through");
        finished();
    }

    private void finished() {
        pending = null;
        h.postDelayed(() -> {
            replaying = 0;
            h.removeCallbacks(restoreTouch);
            setTouchable(true);
        }, keyboard != null ? 250 : 40);   // the next keys then go straight through
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
