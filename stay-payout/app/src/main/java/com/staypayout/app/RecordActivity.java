package com.staypayout.app;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * Pop-up to tell the app what's going on with your rooms, by voice or by typing.
 * Opens over the home screen from the widget's mic, from the app, or from a shortcut.
 */
public class RecordActivity extends Activity {
    static final String EXTRA_AUTO = "auto"; // start recording right away

    private SharedPreferences p;
    private TextView mic, status, reply;
    private LinearLayout changes, after;
    private EditText typed;
    private MediaRecorder rec;
    private File file;
    private long started;
    private boolean recording, working;
    private Brain.Result last;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!recording) return;
            long s = (SystemClock.elapsedRealtime() - started) / 1000;
            status.setText("Listening… " + s + "s · tap to stop");
            if (s >= 300) stopAndSend(); // 5 minutes max
            else h.postDelayed(this, 500);
        }
    };

    private int bg, ink, mute, acc;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Calc.prefs(this);
        bg = Look.appBg(p);
        ink = Look.ink(bg);
        mute = Look.mute(bg);
        acc = Look.accentOn(Look.appAccent(p), bg);
        getWindow().setBackgroundDrawable(Ui.round(this, bg, 24, 0));
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setContentView(build());
        int w = Math.min(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24), Ui.dp(this, 460));
        getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);

        if (Brain.key(p).isEmpty()) {
            status.setText("Add your free Groq key on the app's Rooms tab first.");
            mic.setAlpha(0.4f);
            return;
        }
        if (getIntent().getBooleanExtra(EXTRA_AUTO, false)) startRecording();
    }

    private android.view.View build() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        col.setPadding(pad, pad, pad, pad);
        sv.addView(col);

        TextView title = text("What's going on with your rooms?", ink, 18);
        title.setTypeface(null, Typeface.BOLD);
        col.addView(title);
        col.addView(text("e.g. \"225 room 2 might move out by January 1st, still waiting to hear back. "
                + "927 R2 is vacant but being shown on SpareRoom.\"", mute, 13));

        mic = text("🎤  Tap to talk", Look.onAccent(acc), 18);
        mic.setTypeface(null, Typeface.BOLD);
        mic.setGravity(Gravity.CENTER);
        mic.setBackground(Ui.round(this, acc, 32, 0));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 64));
        ml.topMargin = Ui.dp(this, 16);
        col.addView(mic, ml);
        mic.setOnClickListener(v -> {
            if (working) return;
            if (recording) stopAndSend(); else startRecording();
        });

        status = text("", mute, 13);
        status.setPadding(0, Ui.dp(this, 8), 0, 0);
        col.addView(status);

        typed = new EditText(this);
        typed.setHint("…or type it here");
        typed.setTextColor(ink);
        typed.setHintTextColor(mute);
        typed.setMinLines(2);
        typed.setBackground(Ui.round(this, Look.field(bg), 12, Look.line(bg)));
        typed.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(this, 12);
        col.addView(typed, tl);
        TextView send = button("Send", false);
        col.addView(send, buttonLp());
        send.setOnClickListener(v -> {
            String t = typed.getText().toString().trim();
            if (t.isEmpty() || working) return;
            process(null, t);
        });

        reply = text("", ink, 15);
        reply.setPadding(0, Ui.dp(this, 14), 0, 0);
        col.addView(reply);
        changes = new LinearLayout(this);
        changes.setOrientation(LinearLayout.VERTICAL);
        col.addView(changes);

        after = new LinearLayout(this);
        after.setOrientation(LinearLayout.HORIZONTAL);
        after.setVisibility(android.view.View.GONE);
        TextView undo = button("Undo", false);
        TextView more = button("Add more", false);
        TextView done = button("Done", true);
        for (TextView t : new TextView[]{undo, more, done}) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
            l.topMargin = Ui.dp(this, 14);
            if (t != undo) l.setMarginStart(Ui.dp(this, 8));
            after.addView(t, l);
        }
        undo.setOnClickListener(v -> {
            Brain.undo(p, last);
            refreshEverything();
            reply.setText("Undone. Nothing was changed.");
            changes.removeAllViews();
            after.setVisibility(android.view.View.GONE);
        });
        more.setOnClickListener(v -> {
            reply.setText("");
            changes.removeAllViews();
            after.setVisibility(android.view.View.GONE);
            startRecording();
        });
        done.setOnClickListener(v -> finish());
        col.addView(after);

        TextView close = text("Close", mute, 14);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, Ui.dp(this, 14), 0, 0);
        close.setOnClickListener(v -> finish());
        col.addView(close);
        return sv;
    }

    // ---- Recording ----

    private void startRecording() {
        if (Brain.key(p).isEmpty()) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        try {
            file = new File(getCacheDir(), "rooms_dictation.m4a");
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
            recording = true;
            started = SystemClock.elapsedRealtime();
            mic.setText("■  Stop");
            mic.setBackground(Ui.round(this, 0xFFE11D48, 32, 0));
            mic.setTextColor(0xFFFFFFFF);
            h.post(tick);
        } catch (Exception e) {
            release();
            status.setText("Couldn't start the microphone. Is another app using it?");
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startRecording();
        else status.setText("Microphone permission is needed to talk. You can still type.");
    }

    private void stopAndSend() {
        if (!recording) return;
        recording = false;
        h.removeCallbacks(tick);
        long ms = SystemClock.elapsedRealtime() - started;
        try {
            rec.stop();
        } catch (RuntimeException ignored) {
            // too short to save anything
        }
        release();
        resetMic();
        if (ms < 800) {
            status.setText("That was too short. Tap and talk, then tap Stop.");
            return;
        }
        process(file, null);
    }

    private void release() {
        if (rec != null) {
            try { rec.release(); } catch (RuntimeException ignored) { }
            rec = null;
        }
    }

    private void resetMic() {
        mic.setText("🎤  Tap to talk");
        mic.setBackground(Ui.round(this, acc, 32, 0));
        mic.setTextColor(Look.onAccent(acc));
    }

    // ---- Sending ----

    private void process(File audio, String text) {
        working = true;
        mic.setAlpha(0.4f);
        status.setText(audio != null ? "Writing down what you said…" : "Updating your rooms…");
        String key = Brain.key(p);
        StringBuilder vocab = new StringBuilder("Room codes: ");
        for (Rooms.Room r : Rooms.all(p)) vocab.append(r.name).append(", ");
        new Thread(() -> {
            try {
                String said = text;
                if (audio != null) {
                    said = Groq.transcribe(audio, key, true, vocab.toString());
                    if (said.isEmpty()) throw new java.io.IOException("Didn't catch anything. Try again a bit closer.");
                    final String s = said;
                    runOnUiThread(() -> status.setText("You said: \"" + s + "\"\nUpdating your rooms…"));
                }
                Brain.Result r = Brain.apply(p, said);
                runOnUiThread(() -> show(r));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    working = false;
                    mic.setAlpha(1f);
                    status.setText(e.getMessage() == null ? "Something went wrong. Try again." : e.getMessage());
                });
            }
        }).start();
    }

    private void show(Brain.Result r) {
        working = false;
        mic.setAlpha(1f);
        last = r;
        typed.setText("");
        status.setText("You said: \"" + r.transcript + "\"");
        reply.setText(r.reply.isEmpty() ? (r.changes.isEmpty() ? "I didn't find a room to update." : "Updated.") : r.reply);
        changes.removeAllViews();
        for (String c : r.changes) {
            TextView t = text("•  " + c, ink, 14);
            t.setPadding(0, Ui.dp(this, 4), 0, 0);
            changes.addView(t);
        }
        after.setVisibility(android.view.View.VISIBLE);
        refreshEverything();
    }

    private void refreshEverything() {
        PayoutWidget.updateAll(this);
        Notifier.check(this, false);
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacks(tick);
        if (recording) {
            try { rec.stop(); } catch (RuntimeException ignored) { }
        }
        release();
        super.onDestroy();
    }

    // ---- Small view helpers ----

    private TextView text(String s, int color, float sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        return t;
    }

    private TextView button(String s, boolean primary) {
        TextView t = text(s, primary ? Look.onAccent(acc) : ink, 15);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(null, Typeface.BOLD);
        t.setBackground(Ui.round(this, primary ? acc : Look.chip(bg), 23, 0));
        return t;
    }

    private LinearLayout.LayoutParams buttonLp() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46));
        l.topMargin = Ui.dp(this, 8);
        return l;
    }

    @SuppressWarnings("unused")
    private static String join(List<String> l) { return String.join(", ", l); }
}
