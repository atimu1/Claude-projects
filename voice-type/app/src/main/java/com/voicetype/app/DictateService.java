package com.voicetype.app;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows the mic tab on the right edge while a keyboard is open, records when tapped,
 * and types the words into the text box you were in.
 */
public class DictateService extends AccessibilityService {
    private static final long MAX_RECORD_MS = 10 * 60 * 1000;
    private static final int QUIET_PEAK = 500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private BubbleView bubble;
    private boolean shown;
    private Prefs prefs;
    private Look look;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener lookChanged =
            (sp, key) -> applyLook();

    private MediaRecorder rec;
    private File file;
    private long recStart;
    private int peak;
    private AccessibilityNodeInfo target;
    private String targetApp = "";
    private History history;

    private final Runnable reposition = this::reposition;

    private final Runnable meter = new Runnable() {
        @Override public void run() {
            if (rec == null) return;
            try {
                int amp = rec.getMaxAmplitude();
                if (amp > peak) peak = amp;
                bubble.setLevel(Math.min(1f, amp / 12000f));
            } catch (RuntimeException ignored) { }
            if (SystemClock.uptimeMillis() - recStart > MAX_RECORD_MS) {
                stopAndSend();
                return;
            }
            main.postDelayed(this, 50);
        }
    };

    @Override
    protected void onServiceConnected() {
        prefs = new Prefs(this);
        look = new Look(this);
        history = new History(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        float d = getResources().getDisplayMetrics().density;

        bubble = new BubbleView(this);
        bubble.setOnClickListener(v -> onTap());
        bubble.setContentDescription("Voice Type: tap to talk");

        lp = new WindowManager.LayoutParams(
                size(46), size(50),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = 0;
        lp.y = 0;
        if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        bubble.setVisibility(View.GONE);
        try {
            wm.addView(bubble, lp);
        } catch (RuntimeException e) {
            bubble = null;
        }
        look.prefs().registerOnSharedPreferenceChangeListener(lookChanged);
    }

    private int size(int dp) {
        float d = getResources().getDisplayMetrics().density;
        return Math.round(dp * d * look.bubbleSize() / 100f);
    }

    /** Colors or size changed in the app: redraw right away. */
    private void applyLook() {
        if (bubble == null) return;
        int w = size(46), h = size(50);
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            try { wm.updateViewLayout(bubble, lp); } catch (RuntimeException ignored) { }
            main.post(reposition);
        }
        bubble.invalidate();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        main.removeCallbacks(reposition);
        main.postDelayed(reposition, 60);
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (look != null) look.prefs().unregisterOnSharedPreferenceChangeListener(lookChanged);
        releaseRecorder();
        MicService.stop(this);
        if (bubble != null) {
            try { wm.removeView(bubble); } catch (RuntimeException ignored) { }
        }
        net.shutdownNow();
        super.onDestroy();
    }

    // ---- where the bubble sits

    private void reposition() {
        if (bubble == null) return;
        if (bubble.state() != BubbleView.IDLE) { show(true); return; }
        if (!prefs.bubbleOn()) { show(false); return; }

        Rect ime = keyboardBounds();
        if (ime == null) { show(false); return; }

        AccessibilityNodeInfo focus = null;
        try { focus = findFocus(AccessibilityNodeInfo.FOCUS_INPUT); } catch (RuntimeException ignored) { }
        if (focus != null && focus.isPassword()) { show(false); return; }

        float d = getResources().getDisplayMetrics().density;
        int h = lp.height;
        int margin = Math.round(10 * d);
        int lowest = ime.top - h - margin;            // just above the keyboard
        int highest = ime.top - h - Math.round(170 * d); // never float too far up
        int y = lowest;
        if (focus != null) {
            Rect f = new Rect();
            focus.getBoundsInScreen(f);
            if (f.top > 0 && f.top < ime.top) y = f.top - h - margin; // just above the text box
        }
        y = Math.max(y, highest);
        y = Math.min(y, lowest);
        y = Math.max(y, Math.round(40 * d));

        if (lp.y != y) {
            lp.y = y;
            try { wm.updateViewLayout(bubble, lp); } catch (RuntimeException ignored) { }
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
        if (on == shown) return;
        shown = on;
        bubble.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    // ---- recording

    private void onTap() {
        int s = bubble.state();
        if (s == BubbleView.IDLE) startRecording();
        else if (s == BubbleView.LISTENING) stopAndSend();
    }

    private void startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Open Voice Type and allow the microphone");
            openApp();
            return;
        }
        if (prefs.apiKey().isEmpty()) {
            toast("Open Voice Type and paste your Groq key");
            openApp();
            return;
        }
        try { target = findFocus(AccessibilityNodeInfo.FOCUS_INPUT); } catch (RuntimeException e) { target = null; }
        targetApp = appName(target);

        bubble.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        bubble.setState(BubbleView.LISTENING);
        MicService.start(this);
        // Give the "listening" notification a moment to come up so Android allows the mic.
        main.postDelayed(this::beginRecorder, 150);
    }

    @SuppressWarnings("deprecation")
    private void beginRecorder() {
        if (bubble.state() != BubbleView.LISTENING) return;
        file = new File(getCacheDir(), "speech.m4a");
        try {
            rec = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
            rec.setAudioSource(MediaRecorder.AudioSource.MIC);
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setAudioChannels(1);
            rec.setAudioSamplingRate(16000);
            rec.setAudioEncodingBitRate(32000);
            rec.setOutputFile(file.getAbsolutePath());
            rec.prepare();
            rec.start();
        } catch (Exception e) {
            releaseRecorder();
            MicService.stop(this);
            bubble.setState(BubbleView.IDLE);
            toast("Couldn't start the microphone");
            return;
        }
        recStart = SystemClock.uptimeMillis();
        peak = 0;
        main.post(meter);
    }

    private void stopAndSend() {
        main.removeCallbacks(meter);
        long len = SystemClock.uptimeMillis() - recStart;
        boolean ok = rec != null;
        if (rec != null) {
            try { rec.stop(); } catch (RuntimeException e) { ok = false; }
        }
        releaseRecorder();
        MicService.stop(this);

        if (!ok || len < 500 || peak < QUIET_PEAK) {
            bubble.setState(BubbleView.IDLE);
            toast(peak == 0 && ok ? "No sound came through. Is the mic allowed?" : "Didn't catch that");
            main.post(reposition);
            return;
        }

        bubble.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        bubble.setState(BubbleView.WORKING);
        File audio = file;
        String key = prefs.apiKey();
        boolean english = prefs.englishOnly();
        String vocab = prefs.vocabulary();
        net.execute(() -> {
            String text = null, err = null;
            try {
                text = Groq.transcribe(audio, key, english, vocab);
            } catch (Exception e) {
                err = e.getMessage() == null ? "No connection" : e.getMessage();
            } finally {
                audio.delete();
            }
            String t = text, er = err;
            main.post(() -> finish(t, er));
        });
    }

    private void finish(String text, String err) {
        if (bubble == null) return;
        bubble.setState(BubbleView.IDLE);
        if (err != null) toast(err);
        else if (text == null || text.isEmpty()) toast("Didn't catch that");
        else {
            insert(text);
            String app = targetApp;
            net.execute(() -> {
                try { history.add(text, app); } catch (RuntimeException ignored) { }
            });
        }
        target = null;
        main.post(reposition);
    }

    private void releaseRecorder() {
        if (rec != null) {
            try { rec.release(); } catch (RuntimeException ignored) { }
            rec = null;
        }
    }

    // ---- typing the words in

    private void insert(String text) {
        AccessibilityNodeInfo node = target;
        if (node != null && !node.refresh()) node = null;
        if (node == null) {
            try { node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT); } catch (RuntimeException ignored) { }
        }
        if (node != null && node.isEditable() && setText(node, text)) return;
        if (node != null && paste(node, text)) return;
        copy(text);
        toast("Copied. Long-press the box and tap Paste.");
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
        copy(text);
        return node.performAction(AccessibilityNodeInfo.ACTION_PASTE);
    }

    private void copy(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Voice Type", text));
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
