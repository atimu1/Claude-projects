package com.voicetype.app;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The mic bubble. Shows on the screen edge while a keyboard is open (or always, if chosen),
 * can be dragged anywhere, and on tap pops out a panel: cancel, mode, live dots, stop.
 * Depending on the mode the words are typed as spoken, cleaned up as a message, an email
 * or notes, or the recording is kept as a voice memo.
 */
public class DictateService extends AccessibilityService implements Panel.Listener {
    private static final long MAX_DICTATION_MS = 10 * 60 * 1000;
    private static final long MAX_MEMO_MS = 60 * 60 * 1000;
    private static final long MAX_UPLOAD_BYTES = 24L * 1024 * 1024; // Groq free plan: 25 MB
    private static final int QUIET_PEAK = 500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private WindowManager wm;
    private WindowManager.LayoutParams lp, panelLp;
    private BubbleView bubble;
    private Panel panel;
    private boolean shown, panelShown;
    private Prefs prefs;
    private Look look;
    private History history;

    private MediaRecorder rec;
    private LiveRecorder live;          // raw recorder used when words are shown while you talk
    private boolean liveTyping;         // the target box is taking live words
    private String liveOriginal = "", livePrefix = "", liveSuffix = "";
    private int liveCaretBase;
    private File file;
    private long recStart;
    private int peak;
    private boolean recording;
    private boolean dragging;
    private int recMode;
    private AccessibilityNodeInfo target;
    private AccessibilityNodeInfo lastBox;
    private String targetApp = "";

    private final SharedPreferences.OnSharedPreferenceChangeListener lookChanged = (sp, key) -> applyLook();
    private final Runnable reposition = this::reposition;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsChanged = (sp, key) -> {
        if ("locked".equals(key) && prefs.locked() && !prefs.bubbleBottom() && prefs.bubbleY() == -1 && shown) {
            prefs.setBubblePlace(lp.y, prefs.bubbleLeft());   // freeze it where it is right now
        }
        if ("bubble_left".equals(key) || "bubble_y".equals(key) || "bubble_bottom".equals(key)
                || "bottom_x".equals(key) || key == null) {
            if (!dragging) applySide();
        }
        main.post(reposition);
    };

    private final Runnable meter = new Runnable() {
        @Override public void run() {
            if (rec == null && live == null) return;
            try {
                int amp = live != null ? live.takeAmp() : rec.getMaxAmplitude();
                if (amp > peak) peak = amp;
                float lvl = Math.min(1f, amp / 12000f);
                bubble.setLevel(lvl);
                panel.setLevel(lvl);
            } catch (RuntimeException ignored) { }
            long max = recMode == Modes.MEMO ? MAX_MEMO_MS : MAX_DICTATION_MS;
            if (SystemClock.uptimeMillis() - recStart > max) {
                onStop();
                return;
            }
            main.postDelayed(this, 50);
        }
    };

    // ---- set up

    @Override
    protected void onServiceConnected() {
        prefs = new Prefs(this);
        look = new Look(this);
        history = new History(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);

        bubble = new BubbleView(this);
        bubble.setContentDescription("Voice Type: tap to talk, hold to pick a mode, drag to move");
        // The bubble only draws; a separate invisible window takes the presses, so the
        // press area can be bigger or smaller than the bubble (Main → Activation area).
        bubble.setOnTouchListener(null);
        touch = new TouchArea(this);
        touch.setOnTouchListener(new Drag());
        touch.setContentDescription("Voice Type: tap to talk, hold to pick a mode, drag to move");
        lp = overlayParams(size(BubbleView.W_DP), size(BubbleView.H_DP));
        bubble.setVisibility(View.GONE);

        panel = new Panel(this, this);
        panelLp = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, dp(56));
        panel.setVisibility(View.GONE);

        try {
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            wm.addView(bubble, lp);
            touchLp = overlayParams(dp(40), dp(60));
            touch.setVisibility(View.GONE);
            wm.addView(touch, touchLp);
            wm.addView(panel, panelLp);
        } catch (RuntimeException e) {
            bubble = null;
            return;
        }
        applySide();
        look.prefs().registerOnSharedPreferenceChangeListener(lookChanged);
        prefs.raw().registerOnSharedPreferenceChangeListener(prefsChanged);
    }

    private WindowManager.LayoutParams overlayParams(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.END;
        if (Build.VERSION.SDK_INT >= 30) p.setFitInsetsTypes(0);
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }

    private int size(int v) { return Math.round(dp(v) * look.bubbleSize() / 100f); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private int screenW() {
        if (Build.VERSION.SDK_INT >= 30) return wm.getCurrentWindowMetrics().getBounds().width();
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int screenH() {
        if (Build.VERSION.SDK_INT >= 30) return wm.getCurrentWindowMetrics().getBounds().height();
        return getResources().getDisplayMetrics().heightPixels;
    }

    /** Colors or size changed in the app: redraw right away. */
    private void applyLook() {
        if (bubble == null) return;
        if (look.colorSource() == 0) bubble.clearAutoColors();
        updateSampler();
        applySide();
        main.post(reposition);
        bubble.invalidate();
        if (panelShown) panel.restyle();
    }

    private void applySide() {
        boolean bottom = prefs.bubbleBottom();
        bubble.setBottom(bottom);
        lockedY = -1;
        if (bottom) {
            // lying on its side in the strip under the keyboard
            lp.width = size(BubbleView.H_DP);
            lp.height = size(BubbleView.W_DP);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.x = prefs.bottomX();
            lp.y = 0;
            bubble.setLeftSide(false);
        } else {
            boolean left = prefs.bubbleLeft();
            lp.width = size(BubbleView.W_DP);
            lp.height = size(BubbleView.H_DP);
            lp.gravity = Gravity.TOP | (left ? Gravity.START : Gravity.END);
            lp.x = 0;
            bubble.setLeftSide(left);
        }
        update(bubble, lp);
        placePanel();
    }

    // Where the bubble was put for the current keyboard, so typing doesn't make it jump.
    private int lockedY = -1, lockedImeTop = -1;
    private String lockedApp = "";

    private void update(View v, WindowManager.LayoutParams p) {
        try { wm.updateViewLayout(v, p); } catch (RuntimeException ignored) { }
        if (v == bubble) placeTouch();
    }

    // ---- the press area

    private TouchArea touch;
    private WindowManager.LayoutParams touchLp;

    /** Sizes and places the press area on the bubble's visible core, grown or shrunk by the slider. */
    private void placeTouch() {
        if (touch == null || touchLp == null) return;
        // the shape as it's actually drawn (a slim bar gets a slim press area, an orb a round one's box)
        android.graphics.RectF sb = bubble.shapeBounds(size(BubbleView.W_DP), size(BubbleView.H_DP));
        int out = Math.max(dp(6), Math.round(size(BubbleView.W_DP) - sb.left));   // how far it sticks out
        int len = Math.max(dp(10), Math.round(sb.height()));                     // its length along the edge
        int vw = dp(look.touchW()), vh = dp(look.touchH());  // width / height as you see them
        if (prefs.bubbleBottom()) {                          // lying flat: width runs along the edge
            touchLp.width = Math.max(dp(18), len + 2 * vw);
            touchLp.height = Math.max(dp(14), out + vh);
            touchLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            touchLp.x = lp.x;
            touchLp.y = 0;
        } else {                                             // on the side: width is how far it sticks out
            int along = Math.max(dp(18), len + 2 * vh);
            touchLp.width = Math.max(dp(14), out + vw);
            touchLp.height = along;
            touchLp.gravity = lp.gravity;
            touchLp.x = lp.x;
            touchLp.y = lp.y + (lp.height - along) / 2;
        }
        touch.setBottom(prefs.bubbleBottom(), prefs.bubbleLeft());
        try { wm.updateViewLayout(touch, touchLp); } catch (RuntimeException ignored) { }
        touch.invalidate();
    }

    /** Invisible, except for a dashed outline when "Show the activation area" is on. */
    private final class TouchArea extends View {
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lineP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF box = new android.graphics.RectF();
        private boolean bottom, left;

        TouchArea(android.content.Context c) {
            super(c);
            float d = getResources().getDisplayMetrics().density;
            fillP.setColor(0x3300E5FF);
            lineP.setStyle(Paint.Style.STROKE);
            lineP.setStrokeWidth(1.5f * d);
            lineP.setColor(0xCC00E5FF);
            lineP.setPathEffect(new android.graphics.DashPathEffect(new float[]{6 * d, 4 * d}, 0));
        }

        void setBottom(boolean b, boolean l) { bottom = b; left = l; }

        @Override
        protected void onDraw(Canvas c) {
            if (!look.showTouch()) return;
            float d = getResources().getDisplayMetrics().density;
            float w = getWidth(), h = getHeight(), r = 10 * d, ext = 20 * d;
            // round on the open sides; runs off the screen edge on the other
            if (bottom) box.set(d, d, w - d, h + ext);
            else if (left) box.set(-ext, d, w - d, h - d);
            else box.set(d, d, w + ext, h - d);
            c.drawRoundRect(box, r, r, fillP);
            c.drawRoundRect(box, r, r, lineP);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Remember the last text box you touched or typed in. Some apps (ChatGPT, for one)
        // don't report their box as "focused", so this is often the only way to find it.
        int t = event.getEventType();
        if (t == AccessibilityEvent.TYPE_VIEW_FOCUSED || t == AccessibilityEvent.TYPE_VIEW_CLICKED
                || t == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
                || t == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
            try {
                AccessibilityNodeInfo src = event.getSource();
                if (src != null && src.isEditable() && !src.isPassword()) lastBox = src;
            } catch (RuntimeException ignored) { }
        }
        if (t == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED || t == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
            // every key press lands here; the bubble doesn't move while you type, so look once you pause
            main.removeCallbacks(typedLook);
            main.postDelayed(typedLook, 400);
            return;
        }
        screenDirty = true;
        main.removeCallbacks(reposition);
        main.postDelayed(reposition, 60);
    }

    private final Runnable typedLook = this::reposition;

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        resumeAudio();
        if (look != null) look.prefs().unregisterOnSharedPreferenceChangeListener(lookChanged);
        if (prefs != null) prefs.raw().unregisterOnSharedPreferenceChangeListener(prefsChanged);
        releaseRecorder();
        MicService.stop(this);
        if (bubble != null) {
            try { wm.removeView(bubble); } catch (RuntimeException ignored) { }
            try { wm.removeView(touch); } catch (RuntimeException ignored) { }
            try { wm.removeView(panel); } catch (RuntimeException ignored) { }
        }
        net.shutdown();
        colorWork.shutdown();
        super.onDestroy();
    }

    // ---- where the bubble sits

    private void reposition() {
        if (bubble == null || dragging) return;
        if (recording || panelShown || bubble.state() != BubbleView.IDLE) { show(true); return; }
        if (!prefs.bubbleOn()) { show(false); return; }

        Rect ime = keyboardBounds();
        if (ime == null && !prefs.alwaysShow()) { show(false); return; }

        AccessibilityNodeInfo focus = null;
        if (ime != null) {
            try { focus = findFocus(AccessibilityNodeInfo.FOCUS_INPUT); } catch (RuntimeException ignored) { }
            if (focus != null && focus.isPassword()) { show(false); return; }
        }

        if (prefs.bubbleBottom()) { show(true); return; }   // sits in the strip under the keyboard

        int h = lp.height;
        int bottom = (ime != null ? ime.top : screenH() - dp(90)) - h - dp(2);
        int y;
        if (prefs.bubbleY() == Prefs.CENTERED) {
            y = (screenH() - h) / 2;             // snapped to the middle of the edge
        } else if (prefs.bubbleY() >= 0) {
            y = prefs.bubbleY();                 // where you dragged it
        } else if (ime == null) {
            y = Math.round(screenH() * 0.55f);
        } else {
            String app = focus != null && focus.getPackageName() != null ? focus.getPackageName().toString() : "";
            if (lockedY >= 0 && lockedImeTop == ime.top && (app.isEmpty() || lockedApp.equals(app))) {
                y = lockedY;                     // same keyboard, same app: stay put while typing
            } else {
                y = bottom;                      // just above the keyboard…
                if (focus != null) {
                    Rect f = new Rect();
                    focus.getBoundsInScreen(f);
                    if (f.top > 0 && f.top < ime.top) y = f.top - h / 2 - dp(36); // …or the text box
                }
                y = Math.max(y, ime.top - h - dp(170));
                lockedY = y;
                lockedImeTop = ime.top;
                lockedApp = app;
            }
        }
        y = Math.min(y, bottom);
        y = Math.max(y, dp(40));

        if (lp.y != y) {
            lp.y = y;
            update(bubble, lp);
        }
        show(true);
    }

    private Rect keyboardBounds() {
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    Rect r = new Rect();
                    w.getBoundsInScreen(r);
                    if (r.height() > 0) return r;
                }
            }
        } catch (RuntimeException ignored) { }
        return null;
    }

    private void show(boolean on) {
        if (!on) lockedY = -1;                   // next time, place it fresh
        if (on == shown) return;
        shown = on;
        bubble.setVisibility(on ? View.VISIBLE : View.GONE);
        if (touch != null) {
            touch.setVisibility(on ? View.VISIBLE : View.GONE);
            if (on) placeTouch();
        }
        updateSampler();
    }

    // ---- colors that follow the screen or the keyboard

    private final java.util.concurrent.ExecutorService colorWork = Executors.newSingleThreadExecutor();
    private boolean sampling, sampleBusy, screenDirty = true;
    private long lastShot;
    private final Runnable sampler = new Runnable() {
        @Override public void run() {
            if (!sampling) return;
            // battery: a screenshot only when something on screen changed, otherwise every 10 s; none with the screen off
            long now = SystemClock.uptimeMillis();
            android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
            boolean awake = pm == null || pm.isInteractive();
            if (awake && (screenDirty || now - lastShot > 10000)) {
                screenDirty = false;
                lastShot = now;
                sampleColors();
            }
            main.postDelayed(this, awake ? 1500 : 5000);
        }
    };

    /** Looks at the screen every 1.5 s, only while the bubble is showing and a match option is on. */
    private void updateSampler() {
        boolean want = shown && look != null && look.colorSource() != 0 && Build.VERSION.SDK_INT >= 30;
        if (want == sampling) return;
        sampling = want;
        main.removeCallbacks(sampler);
        if (want) main.post(sampler);
    }

    /** The screenshot never leaves the phone: it's shrunk to a few colors and thrown away. */
    private void sampleColors() {
        if (Build.VERSION.SDK_INT < 30 || sampleBusy) return;
        int source = look.colorSource();
        Rect region;
        if (source == 2) {
            region = keyboardBounds();
            if (region == null) return;            // no keyboard on screen: keep the last colors
        } else {
            region = new Rect(0, dp(40), screenW(), screenH());
        }
        sampleBusy = true;
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(),
                    new TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(ScreenshotResult result) {
                            colorWork.execute(() -> {
                                int[] colors = null;
                                android.hardware.HardwareBuffer hb = result.getHardwareBuffer();
                                try {
                                    android.graphics.Bitmap hw = android.graphics.Bitmap.wrapHardwareBuffer(
                                            hb, result.getColorSpace());
                                    if (hw != null) {
                                        android.graphics.Bitmap sw = hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                                        hw.recycle();
                                        if (sw != null) {
                                            colors = dominant(sw, region);
                                            sw.recycle();
                                        }
                                    }
                                } catch (RuntimeException ignored) {
                                } finally {
                                    hb.close();
                                }
                                int[] c = colors;
                                main.post(() -> {
                                    sampleBusy = false;
                                    if (c != null && bubble != null && look.colorSource() != 0) {
                                        bubble.setAutoColors(c[0], c[1]);
                                    }
                                });
                            });
                        }

                        @Override
                        public void onFailure(int errorCode) { sampleBusy = false; }
                    });
        } catch (RuntimeException e) {
            sampleBusy = false;
        }
    }

    /** The two most common colors in a part of the picture, made a little livelier. */
    private static int[] dominant(android.graphics.Bitmap b, Rect region) {
        Rect r = new Rect(region);
        if (!r.intersect(0, 0, b.getWidth(), b.getHeight()) || r.isEmpty()) return null;
        int[] count = new int[4096];
        long[] sr = new long[4096], sg = new long[4096], sb = new long[4096];
        int steps = 48;
        for (int i = 0; i < steps; i++) {
            for (int j = 0; j < steps; j++) {
                int x = r.left + (int) ((i + 0.5f) * r.width() / steps);
                int y = r.top + (int) ((j + 0.5f) * r.height() / steps);
                int px = b.getPixel(x, y);
                int red = (px >> 16) & 0xFF, gr = (px >> 8) & 0xFF, bl = px & 0xFF;
                int key = (red >> 4) << 8 | (gr >> 4) << 4 | (bl >> 4);
                count[key]++;
                sr[key] += red; sg[key] += gr; sb[key] += bl;
            }
        }
        int first = -1, second = -1;
        for (int k = 0; k < 4096; k++) {
            if (count[k] == 0) continue;
            if (first < 0 || count[k] > count[first]) first = k;
        }
        if (first < 0) return null;
        int c1 = avg(first, count, sr, sg, sb);
        for (int k = 0; k < 4096; k++) {
            if (count[k] == 0 || k == first) continue;
            if (colorDistance(avg(k, count, sr, sg, sb), c1) < 60) continue;   // must look different
            if (second < 0 || count[k] > count[second]) second = k;
        }
        int c2 = second >= 0 ? avg(second, count, sr, sg, sb) : shade(c1);
        return new int[]{lively(c1), lively(c2)};
    }

    private static int avg(int k, int[] n, long[] r, long[] g, long[] b) {
        return 0xFF000000 | (int) (r[k] / n[k]) << 16 | (int) (g[k] / n[k]) << 8 | (int) (b[k] / n[k]);
    }

    private static int colorDistance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** A lighter or darker version, for the second half of the gradient. */
    private static int shade(int c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        hsv[2] = hsv[2] > 0.5f ? hsv[2] * 0.6f : Math.min(1f, hsv[2] + 0.35f);
        return android.graphics.Color.HSVToColor(hsv);
    }

    /** Keeps the hue but makes sure it isn't too dull or too dark to see. */
    private static int lively(int c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        hsv[1] = Math.min(1f, hsv[1] * 1.25f);
        hsv[2] = Math.max(0.35f, hsv[2]);
        return android.graphics.Color.HSVToColor(hsv);
    }

    // ---- dragging, tapping, holding

    private final class Drag implements View.OnTouchListener {
        private float downX, downY;
        private int startY, startX;
        private boolean moved, held;
        private final int slop = ViewConfiguration.get(DictateService.this).getScaledTouchSlop();
        private final Runnable hold = () -> {
            held = true;
            bubble.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            onHold();
        };

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startY = lp.y;
                    startX = lp.x;
                    moved = held = false;
                    main.postDelayed(hold, 450);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!moved && !held && Math.hypot(dx, dy) > slop) {
                        moved = true;
                        dragging = true;
                        main.removeCallbacks(hold);
                    }
                    if (moved && prefs.locked()) {
                        // locked: ignore the drag
                    } else if (moved && prefs.bubbleBottom()) {     // bottom: slides left and right
                        int half = (screenW() - lp.width) / 2;
                        lp.x = Math.max(-half, Math.min(half, startX + Math.round(dx)));
                        update(bubble, lp);
                        placePanel();
                    } else if (moved) {
                        lp.y = Math.max(0, Math.min(screenH() - lp.height, startY + Math.round(dy)));
                        // follow the finger sideways too; snaps to an edge on release
                        boolean fromLeft = (lp.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.START;
                        int fx = Math.round(e.getRawX() - lp.width / 2f);
                        lp.x = Math.max(0, fromLeft ? fx : screenW() - fx - lp.width);
                        update(bubble, lp);
                        placePanel();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    main.removeCallbacks(hold);
                    if (moved && prefs.locked()) {
                        dragging = false;               // a swipe on a locked bubble does nothing
                    } else if (moved && prefs.bubbleBottom()) {
                        dragging = false;
                        prefs.setBottomX(lp.x);
                    } else if (moved) {
                        dragging = false;
                        boolean left = e.getRawX() < screenW() / 2f;
                        prefs.setBubblePlace(lp.y, left);
                        applySide();
                    } else if (!held && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        onTap();
                    }
                    return true;
            }
            return false;
        }
    }

    // ---- the pop-out panel

    private void placePanel() {
        if (panel == null) return;
        int ph = dp(56);
        if (prefs.bubbleBottom()) {               // pops out above the bottom bubble
            panelLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            panelLp.x = lp.x;
            panelLp.y = lp.height + dp(4);
            if (panelShown) update(panel, panelLp);
            return;
        }
        panelLp.gravity = lp.gravity;
        panelLp.x = lp.x + lp.width;   // the bubble already has a few dp of spare room
        panelLp.y = lp.y + (lp.height - ph) / 2;
        if (panelShown) update(panel, panelLp);
    }

    private void showPanel(boolean on) {
        panelShown = on;
        if (on) placePanel();
        panel.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) update(panel, panelLp);
    }

    /** Hold the bubble: choose the mode for next time without recording. */
    private void onHold() {
        if (recording || bubble.state() != BubbleView.IDLE) return;
        panel.showPicker(prefs.mode(), !prefs.locked());
        showPanel(true);
    }

    @Override
    public void onModePicked(int mode) {
        prefs.setMode(mode);
        if (recording) recMode = mode;
    }

    // ---- moving with arrows (no dragging, so the phone's swipe gestures can't interfere)

    @Override
    public void onStartMove() {
        panel.showMover(prefs.bubbleBottom());
        placePanel();
    }

    @Override
    public void onNudge(int dir) {
        int step = dp(6);
        if (prefs.bubbleBottom()) {
            int half = (screenW() - lp.width) / 2;
            lp.x = Math.max(-half, Math.min(half, lp.x + dir * step));
            update(bubble, lp);
            prefs.setBottomX(lp.x);
        } else {
            int bottom = screenH() - lp.height;
            Rect ime = keyboardBounds();
            if (ime != null) bottom = ime.top - lp.height - dp(2);
            lp.y = Math.max(dp(40), Math.min(bottom, lp.y + dir * step));
            update(bubble, lp);
            prefs.setBubblePlace(lp.y, prefs.bubbleLeft());
        }
        placePanel();
    }

    @Override
    public void onCenter() {
        if (prefs.bubbleBottom()) {
            lp.x = 0;
            update(bubble, lp);
            prefs.setBottomX(0);
        } else {
            lp.y = (screenH() - lp.height) / 2;
            update(bubble, lp);
            prefs.setBubblePlace(Prefs.CENTERED, prefs.bubbleLeft());
        }
        bubble.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        placePanel();
    }

    private int panelDragX = Integer.MIN_VALUE, panelDragY;

    /** Sliding the recording pill moves the whole bubble along its edge. */
    @Override
    public void onPanelDrag(float dx, float dy, boolean done) {
        if (prefs.locked()) return;
        if (panelDragX == Integer.MIN_VALUE) { panelDragX = lp.x; panelDragY = lp.y; }
        dragging = !done;
        if (prefs.bubbleBottom()) {
            int half = (screenW() - lp.width) / 2;
            lp.x = Math.max(-half, Math.min(half, panelDragX + Math.round(dx)));
        } else {
            lp.y = Math.max(dp(40), Math.min(screenH() - lp.height, panelDragY + Math.round(dy)));
        }
        try { wm.updateViewLayout(bubble, lp); } catch (RuntimeException ignored) { }
        placeTouch();
        placePanel();
        if (done) {
            panelDragX = Integer.MIN_VALUE;
            if (prefs.bubbleBottom()) prefs.setBottomX(lp.x);
            else prefs.setBubblePlace(lp.y, prefs.bubbleLeft());
        }
    }

    @Override
    public void onMoveDone() {
        showPanel(false);
        main.post(reposition);
    }

    @Override
    public void onPickerClosed() {
        if (recording) panel.showRecording(recMode);
        else showPanel(false);
        main.post(reposition);
    }

    @Override
    public void onCancel() {
        main.removeCallbacks(meter);
        if (live != null) {
            live.stop(null);
            live = null;
        }
        if (liveTyping) liveShow("");
        liveTyping = false;
        if (rec != null) {
            try { rec.stop(); } catch (RuntimeException ignored) { }
        }
        releaseRecorder();
        MicService.stop(this);
        recording = false;
        if (file != null) file.delete();
        bubble.setState(BubbleView.IDLE);
        showPanel(false);
        bubble.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        main.post(reposition);
    }

    // ---- recording

    private void onTap() {
        if (panelShown && panel.state() == Panel.MOVING) { onMoveDone(); return; }
        if (panelShown && panel.state() == Panel.PICKING && !recording) { onPickerClosed(); return; }
        if (recording) { onStop(); return; }
        if (bubble.state() == BubbleView.IDLE) startRecording();
    }

    private void startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Open Voice Type and allow the microphone");
            openApp();
            return;
        }
        recMode = prefs.mode();
        if (prefs.apiKey().isEmpty() && recMode != Modes.MEMO) {
            toast("Open Voice Type and paste your Groq key");
            openApp();
            return;
        }
        target = findBox();
        targetApp = appName(target);

        recording = true;
        bubble.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        bubble.setState(BubbleView.LISTENING);
        panel.showRecording(recMode);
        showPanel(true);
        pauseAudio();
        MicService.start(this);
        // Give the "listening" notification a moment to come up so Android allows the mic.
        main.postDelayed(this::beginRecorder, 150);
    }

    @SuppressWarnings("deprecation")
    private void beginRecorder() {
        if (!recording) return;
        boolean memo = recMode == Modes.MEMO;
        if (memo) {
            File dir = new File(getFilesDir(), "memos");
            dir.mkdirs();
            String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
            file = new File(dir, "Voice memo " + stamp + ".m4a");
        } else {
            file = new File(getCacheDir(), "speech.m4a");
            if (prefs.liveText()) {
                file = new File(getCacheDir(), "speech.wav");
                live = new LiveRecorder(main, getCacheDir(), prefs.apiKey(), prefs.englishOnly(),
                        prefs.vocabulary(), true, this::onLive);
                if (live.start()) {
                    setupLive();
                    recStart = SystemClock.uptimeMillis();
                    peak = 0;
                    main.post(meter);
                    return;
                }
                live = null; // couldn't open the raw mic: fall back to the normal recorder
                file = new File(getCacheDir(), "speech.m4a");
            }
        }
        try {
            rec = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
            rec.setAudioSource(MediaRecorder.AudioSource.MIC);
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setAudioChannels(1);
            rec.setAudioSamplingRate(memo ? 44100 : 16000);
            rec.setAudioEncodingBitRate(memo ? 64000 : 32000);
            rec.setOutputFile(file.getAbsolutePath());
            rec.prepare();
            rec.start();
        } catch (Exception e) {
            releaseRecorder();
            MicService.stop(this);
            resumeAudio();
            recording = false;
            bubble.setState(BubbleView.IDLE);
            showPanel(false);
            toast("Couldn't start the microphone");
            return;
        }
        recStart = SystemClock.uptimeMillis();
        peak = 0;
        main.post(meter);
    }

    @Override
    public void onStop() {
        if (!recording) return;
        main.removeCallbacks(meter);
        long len = SystemClock.uptimeMillis() - recStart;
        boolean ok;
        if (live != null) {
            ok = live.stop(file);
            live = null;
        } else {
            ok = rec != null;
            if (rec != null) {
                try { rec.stop(); } catch (RuntimeException e) { ok = false; }
            }
        }
        releaseRecorder();
        MicService.stop(this);
        resumeAudio();
        recording = false;
        showPanel(false);

        int mode = recMode;
        if (!ok || len < 500 || (mode != Modes.MEMO && peak < QUIET_PEAK)) {
            bubble.setState(BubbleView.IDLE);
            toast(ok && peak == 0 ? "No sound came through. Is the mic allowed?" : "Didn't catch that");
            if (file != null) file.delete();
            if (liveTyping) liveShow("");
            liveTyping = false;
            main.post(reposition);
            return;
        }
        bubble.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (mode == Modes.MEMO) saveMemo(file, len);
        else transcribe(file, mode);
    }

    // ---- pausing music / videos while you talk

    private android.media.AudioFocusRequest focus;
    private boolean pausedByKey;

    /**
     * Asks other apps to pause while you talk. Most players pause when another app takes the
     * audio for a moment, and start again when it's handed back. For any that keep playing,
     * a Pause button press is sent (and Play afterwards).
     */
    private void pauseAudio() {
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        boolean wasPlaying = am.isMusicActive();
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                focus = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                        .setAudioAttributes(new android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setOnAudioFocusChangeListener(ch -> { })
                        .build();
                am.requestAudioFocus(focus);
            }
        } catch (RuntimeException ignored) { }
        pausedByKey = false;
        if (wasPlaying) {
            main.postDelayed(() -> {
                if (recording && am.isMusicActive()) {
                    mediaKey(am, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE);
                    pausedByKey = true;
                }
            }, 300);
        }
    }

    /** Hands the audio back so what you were playing carries on. */
    private void resumeAudio() {
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        try {
            if (focus != null && Build.VERSION.SDK_INT >= 26) am.abandonAudioFocusRequest(focus);
        } catch (RuntimeException ignored) { }
        focus = null;
        if (pausedByKey) {
            pausedByKey = false;
            main.postDelayed(() -> { if (!am.isMusicActive()) mediaKey(am, android.view.KeyEvent.KEYCODE_MEDIA_PLAY); }, 250);
        }
    }

    private static void mediaKey(android.media.AudioManager am, int code) {
        try {
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
        } catch (RuntimeException ignored) { }
    }

    private void releaseRecorder() {
        if (rec != null) {
            try { rec.release(); } catch (RuntimeException ignored) { }
            rec = null;
        }
    }

    // ---- turning speech into text

    private void transcribe(File audio, int mode) {
        bubble.setState(BubbleView.WORKING);
        String key = prefs.apiKey();
        boolean english = prefs.englishOnly();
        String vocab = prefs.vocabulary();
        String app = targetApp;
        net.execute(() -> {
            String raw = null, text = null, err = null, warn = null;
            try {
                raw = Groq.transcribe(audio, key, english, vocab);
                text = raw;
                String prompt = Modes.prompt(mode);
                if (prompt != null && !raw.isEmpty()) {
                    try {
                        String cleaned = Ai.rewrite(raw, prompt, key);
                        if (!cleaned.isEmpty()) text = cleaned;
                    } catch (Exception e) {
                        warn = "Couldn't tidy it up, so it's typed as spoken";
                    }
                }
            } catch (Exception e) {
                err = e.getMessage() == null ? "No connection" : e.getMessage();
            } finally {
                audio.delete();
            }
            if (text != null && !text.isEmpty()) {
                try {
                    history.add(text, app, Modes.KEY[mode], text.equals(raw) ? null : raw, null, 0);
                } catch (RuntimeException ignored) { }
            }
            String t = text, er = err, w = warn;
            main.post(() -> finish(t, er, w));
        });
    }

    private void finish(String text, String err, String warn) {
        if (bubble == null) return;
        bubble.setState(BubbleView.IDLE);
        if (err != null) toast(err);
        else if (text == null || text.isEmpty()) toast("Didn't catch that");
        else {
            if (!liveTyping || !liveShow(text)) insert(text);
            if (warn != null) toast(warn);
        }
        liveTyping = false;
        target = null;
        main.post(reposition);
    }

    // ---- voice memos

    private void saveMemo(File audio, long len) {
        bubble.setState(BubbleView.IDLE);
        main.post(reposition);
        String app = targetApp;
        String key = prefs.apiKey();
        boolean english = prefs.englishOnly();
        String vocab = prefs.vocabulary();
        net.execute(() -> {
            String shared = exportMemo(audio);
            String where = audio.getAbsolutePath() + (shared != null ? "\n" + shared : "");
            long id = history.add("Voice memo", app, "memo", null, where, len);
            main.post(() -> toast(shared != null ? "Voice memo saved (also in Recordings › Voice Type)"
                    : "Voice memo saved in Voice Type › History"));
            // Also write down what was said, so the memo is searchable.
            if (!key.isEmpty() && audio.length() < MAX_UPLOAD_BYTES) {
                try {
                    String words = Groq.transcribe(audio, key, english, vocab);
                    if (!words.isEmpty()) history.setText(id, words);
                } catch (Exception ignored) { }
            }
        });
    }

    /** Puts a copy in the phone's Recordings folder so it shows up in Files and other apps. */
    private String exportMemo(File audio) {
        if (Build.VERSION.SDK_INT < 29) return null;
        ContentResolver cr = getContentResolver();
        Uri uri = null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, audio.getName());
            v.put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4");
            String dir = Build.VERSION.SDK_INT >= 31 ? Environment.DIRECTORY_RECORDINGS : Environment.DIRECTORY_MUSIC;
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, dir + "/Voice Type");
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            uri = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            if (uri == null) return null;
            try (InputStream in = new FileInputStream(audio); OutputStream out = cr.openOutputStream(uri)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, done, null, null);
            return uri.toString();
        } catch (Exception e) {
            if (uri != null) {
                try { cr.delete(uri, null, null); } catch (Exception ignored) { }
            }
            return null;
        }
    }

    // ---- live words while you talk

    /** Remembers the box's text around the cursor, so live words can be swapped in and out. */
    private void setupLive() {
        liveTyping = false;
        AccessibilityNodeInfo node = target;
        if (node == null) return;
        try {
            if (!node.refresh() || !node.isEditable()) return;
            CharSequence cur = node.getText();
            String s = cur == null ? "" : cur.toString();
            if (node.isShowingHintText()) s = "";
            CharSequence hint = node.getHintText();
            if (hint != null && s.contentEquals(hint)) s = "";
            int a = node.getTextSelectionStart(), b = node.getTextSelectionEnd();
            if (a < 0 || a > s.length()) a = s.length();
            if (b < a || b > s.length()) b = a;
            liveOriginal = s;
            livePrefix = s.substring(0, a) + (a > 0 && !Character.isWhitespace(s.charAt(a - 1)) ? " " : "");
            liveSuffix = (b < s.length() && !Character.isWhitespace(s.charAt(b)) ? " " : "") + s.substring(b);
            liveCaretBase = a;
            liveTyping = true;
        } catch (RuntimeException e) {
            liveTyping = false;
        }
    }

    private void onLive(String soFar) {
        if (liveTyping && recording) liveShow(soFar);
    }

    /** Puts these words where you were typing (empty = put the box back how it was). */
    private boolean liveShow(String words) {
        AccessibilityNodeInfo node = target;
        if (node == null) return false;
        try {
            if (!node.refresh()) return false;
            String out = words.isEmpty() ? liveOriginal : livePrefix + words + liveSuffix;
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, out);
            if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                if (!words.isEmpty()) liveTyping = false;
                return false;
            }
            int caret = words.isEmpty() ? liveCaretBase : livePrefix.length() + words.length();
            Bundle sel = new Bundle();
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, caret);
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, caret);
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
            return true;
        } catch (RuntimeException e) {
            liveTyping = false;
            return false;
        }
    }

    // ---- typing the words in

    private void insert(String text) {
        AccessibilityNodeInfo node = target;
        if (node != null && (!node.refresh() || !node.isEditable())) node = null;
        if (node == null) node = findBox();
        if (node == null) {
            copy(text, false);
            toast("Couldn't find the text box, so it's copied. Tap it in your keyboard's clipboard.");
            return;
        }
        if (setText(node, text)) return;
        // Some boxes only accept text once they're focused.
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        node.refresh();
        if (setText(node, text)) return;
        if (paste(node, text)) return;
        copy(text, false);
        toast("This box doesn't accept typed-in text, so it's copied. Tap it in your keyboard's clipboard.");
    }

    /**
     * The text box to type into. Tries, in order: the box that reports focus, the last box you
     * touched or typed in, then any text box on screen (the focused one, else the lowest one,
     * which is usually the chat/message box above the keyboard).
     */
    private AccessibilityNodeInfo findBox() {
        AccessibilityNodeInfo n = null;
        try { n = findFocus(AccessibilityNodeInfo.FOCUS_INPUT); } catch (RuntimeException ignored) { }
        if (usable(n)) return n;
        if (n != null) {
            AccessibilityNodeInfo inside = searchEditable(n);
            if (inside != null) return inside;
        }
        if (lastBox != null) {
            try {
                if (lastBox.refresh() && usable(lastBox)) return lastBox;
            } catch (RuntimeException ignored) { }
        }
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                AccessibilityNodeInfo found = searchEditable(root);
                if (found != null) return found;
            }
        } catch (RuntimeException ignored) { }
        return null;
    }

    private static boolean usable(AccessibilityNodeInfo n) {
        return n != null && n.isEditable() && !n.isPassword() && n.isVisibleToUser();
    }

    /** Looks through a part of the screen for a text box: the focused one first, else the lowest. */
    private static AccessibilityNodeInfo searchEditable(AccessibilityNodeInfo root) {
        java.util.ArrayDeque<AccessibilityNodeInfo> queue = new java.util.ArrayDeque<>();
        queue.add(root);
        AccessibilityNodeInfo lowest = null;
        int lowestBottom = -1, seen = 0;
        Rect r = new Rect();
        while (!queue.isEmpty() && seen < 1500) {
            AccessibilityNodeInfo n = queue.poll();
            seen++;
            if (n == null) continue;
            if (usable(n)) {
                if (n.isFocused()) return n;
                n.getBoundsInScreen(r);
                if (r.bottom > lowestBottom) { lowestBottom = r.bottom; lowest = n; }
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                try { queue.add(n.getChild(i)); } catch (RuntimeException ignored) { }
            }
        }
        return lowest;
    }

    private boolean setText(AccessibilityNodeInfo node, String text) {
        CharSequence cur = node.getText();
        String s = cur == null ? "" : cur.toString();
        if (node.isShowingHintText()) s = "";
        CharSequence hint = node.getHintText();
        if (hint != null && s.contentEquals(hint)) s = "";

        int a = node.getTextSelectionStart(), b = node.getTextSelectionEnd();
        if (a < 0 || a > s.length()) a = s.length();
        if (b < a || b > s.length()) b = a;

        String piece = text;
        if (a > 0 && !Character.isWhitespace(s.charAt(a - 1))) piece = " " + piece;
        if (b < s.length() && !Character.isWhitespace(s.charAt(b))) piece = piece + " ";
        String out = s.substring(0, a) + piece + s.substring(b);

        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, out);
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false;

        int caret = a + piece.length();
        Bundle sel = new Bundle();
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, caret);
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, caret);
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
        return true;
    }

    private boolean paste(AccessibilityNodeInfo node, String text) {
        copy(text, true);
        boolean ok = node.performAction(AccessibilityNodeInfo.ACTION_PASTE);
        if (!ok) return false;
        // Don't leave it sitting on the clipboard.
        main.postDelayed(() -> {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
            } catch (RuntimeException ignored) { }
        }, 400);
        return true;
    }

    /** hidden = ask keyboards not to keep it in their clipboard history (Android 13+). */
    private void copy(String text, boolean hidden) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("Voice Type", text);
            if (hidden) {
                android.os.PersistableBundle extras = new android.os.PersistableBundle();
                extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
        } catch (RuntimeException ignored) { }
    }

    private String appName(AccessibilityNodeInfo node) {
        if (node == null || node.getPackageName() == null) return "";
        String pkg = node.getPackageName().toString();
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); } catch (RuntimeException ignored) { }
    }
}
