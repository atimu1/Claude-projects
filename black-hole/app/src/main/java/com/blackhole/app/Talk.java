package com.blackhole.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** One recording: the full-screen picture plus the microphone behind it. */
@SuppressLint("ViewConstructor")
final class Talk extends FrameLayout {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final HoleView hole;
    private final TextView words;
    private final String hint;
    private final Runnable closed;
    private LiveRecorder rec;
    private Thread starter;
    private int loudest;
    private long started;
    private String live = "";
    private boolean over;

    /** Null when ready; otherwise what's missing. */
    static String missing(Context c) {
        if (Look.key(c).isEmpty()) return "Black Hole needs your Groq key: open the app › Setup";
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            return "Black Hole needs the microphone: open the app › Setup";
        return null;
    }

    Talk(Context c, boolean handsFree, Runnable closed) {
        super(c);
        this.closed = closed;
        hint = (handsFree ? "Tap anywhere when you're done" : "Let go when you're done")
                + "\nSay urgent, today, soon or later";
        hole = new HoleView(c);
        addView(hole, new LayoutParams(-1, -1));
        words = new TextView(c);
        words.setTextColor(0xFFFFFFFF);
        words.setTextSize(16);
        words.setGravity(Gravity.CENTER_HORIZONTAL);
        words.setShadowLayer(12, 0, 1, 0xFF000000);
        words.setMaxLines(5);
        words.setEllipsize(android.text.TextUtils.TruncateAt.START);
        words.setText(hint);
        words.setAlpha(0);
        addView(words, new LayoutParams(-1, -2, Gravity.TOP));
        if (handsFree) setOnClickListener(v -> finish(false));
    }

    @Override
    protected void onSizeChanged(int w, int ht, int ow, int oh) {
        super.onSizeChanged(w, ht, ow, oh);
        float d = getResources().getDisplayMetrics().density;
        LayoutParams lp = (LayoutParams) words.getLayoutParams();
        lp.topMargin = Math.round(Math.min(ht / 2f + HoleView.radiusPx(getContext(), w, ht) * 0.95f, ht - 150 * d));
        lp.leftMargin = lp.rightMargin = Math.round(28 * d);
        h.post(() -> words.setLayoutParams(lp));
    }

    void setScreen(Bitmap b) { hole.setScreen(b); }

    /** Call once this view is on screen. */
    void begin() {
        begin(0);
    }

    void poke() { hole.poke(); }

    /** sinceDown = how long the finger has been down already. */
    void begin(long sinceDown) {
        hole.arm();
        hole.haptics.start(Math.max(0, 110 - sinceDown));
        words.animate().alpha(1).setStartDelay(1100).setDuration(400);
        SharedPreferences p = Look.get(getContext());
        rec = new LiveRecorder(h, getContext().getCacheDir(), Look.key(getContext()), p.getBoolean("english", true),
                p.getString("vocab", ""), p.getBoolean("live", true), t -> { live = t; if (!over) words.setText(t); });
        rec.steady = Haptics.enabled(getContext());
        started = SystemClock.uptimeMillis();
        LiveRecorder r = rec;
        MicService.start(getContext());
        starter = new Thread(() -> {
            if (r.start()) return;
            h.post(() -> {
                if (over) return;
                rec = null;
                Toast.makeText(getContext(), "The microphone is busy or blocked. Try again.", Toast.LENGTH_LONG).show();
                finish(true);
            });
        }, "mic-start");
        starter.start();
        hole.setLevel(() -> {
            if (rec == null) return 0;
            int a = rec.takeAmp();
            loudest = Math.max(loudest, a);
            return (float) Math.sqrt(a / 20000f);
        });
    }

    void armCancel(boolean on) {
        words.setText(on ? "Let go to throw this one away" : live.isEmpty() ? hint : live);
    }

    /** It was only a tap: vanish at once and keep nothing. */
    void drop() {
        if (over) return;
        over = true;
        hole.haptics.stop(true);
        LiveRecorder r = rec;
        rec = null;
        if (r != null) new Thread(() -> { waitForMic(); r.stop(null); h.post(() -> {
            // unless you're already holding again, which needs it
            if (BtnService.instance == null || !BtnService.instance.talking()) MicService.stop(getContext());
        }); }).start();
        closed.run();
    }

    private void waitForMic() {
        try { if (starter != null) starter.join(800); } catch (InterruptedException ignored) { }
    }

    void finish(boolean cancel) {
        if (over) return;
        over = true;
        boolean kept = false;
        if (rec != null) {
            waitForMic();
            loudest = Math.max(loudest, rec.takeAmp());
            boolean tooShort = SystemClock.uptimeMillis() - started < 500;
            if (cancel) {
                rec.stop(null);
            } else if (tooShort || loudest < 400) {
                rec.stop(null);
                Toast.makeText(getContext(), tooShort ? "Hold a little longer while you talk" : "Didn't hear anything", Toast.LENGTH_SHORT).show();
            } else {
                // written under another name first, so a half-written recording is never picked up
                File dir = Inbox.dir(getContext()), part = new File(dir, "part.wav");
                kept = rec.stop(part) && part.renameTo(new File(dir, "rec_" + System.currentTimeMillis() + ".wav"));
                if (!kept) Toast.makeText(getContext(), "That recording couldn't be saved. Please try again.", Toast.LENGTH_LONG).show();
            }
            rec = null;
        }
        MicService.stop(getContext());
        if (kept) Inbox.run(getContext(), false);
        words.animate().cancel();
        words.animate().alpha(0).setStartDelay(0).setDuration(150);
        hole.haptics.letGo();
        hole.collapse(() -> {
            hole.haptics.stop(false);
            closed.run();
        });
    }
}
