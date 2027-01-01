package com.edgegestures.app;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import rikka.shizuku.Shizuku;

/**
 * Button Mapping. With the screen on, volume and other buttons come from the accessibility service.
 * With the screen off, Android hides them from apps, so {@link KeyReader} reads them through Shizuku.
 */
final class ButtonEngine {
    /** What it noticed lately, newest first, for the Setup tab. */
    static final ArrayDeque<String> LOG = new ArrayDeque<>();
    /** What the screen-off reader is doing, in words. */
    static String readerStatus = "off";
    /** While true, any button pressed gets added to Other buttons. */
    static boolean learning;

    final Store store;
    private final EdgeService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final PowerManager pm;
    private final AudioManager audio;
    private final SensorManager sm;
    private final KeyLogic logicOn, logicOff;
    private final Set<Integer> eaten = new HashSet<>();
    private boolean live = true;
    private long lastFire;

    private final Shizuku.OnBinderReceivedListener shizukuUp = () -> h.post(this::refresh);
    private final Shizuku.OnBinderDeadListener shizukuGone = () -> h.post(this::refresh);
    private final Shizuku.OnRequestPermissionResultListener shizukuAnswer = (code, r) -> h.post(this::refresh);

    ButtonEngine(EdgeService svc, Store store) {
        this.svc = svc;
        this.store = store;
        pm = svc.getSystemService(PowerManager.class);
        audio = svc.getSystemService(AudioManager.class);
        sm = svc.getSystemService(SensorManager.class);
        logicOn = new KeyLogic(new Host(true));
        logicOff = new KeyLogic(new Host(false));
        wasOn = pm.isInteractive();
        brief = lock("keys");
        motionLock = lock("motion");
        alert = lock("alert");
        Torch.init(svc);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        svc.registerReceiver(screen, f);
        Shizuku.addBinderReceivedListenerSticky(shizukuUp);
        Shizuku.addBinderDeadListener(shizukuGone);
        Shizuku.addRequestPermissionResultListener(shizukuAnswer);
        refresh();
    }

    void shutdown() {
        live = false;
        try { svc.unregisterReceiver(screen); } catch (RuntimeException ignored) { }
        Shizuku.removeBinderReceivedListener(shizukuUp);
        Shizuku.removeBinderDeadListener(shizukuGone);
        Shizuku.removeRequestPermissionResultListener(shizukuAnswer);
        h.removeCallbacksAndMessages(null);
        stopReader();
        stopMotion();
        detachSpot();
        release(brief);
        release(alert);
        NotificationManager nm = svc.getSystemService(NotificationManager.class);
        nm.cancel(41);
    }

    private PowerManager.WakeLock lock(String name) {
        PowerManager.WakeLock l = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "enigma:" + name);
        l.setReferenceCounted(false);
        return l;
    }

    private static void release(PowerManager.WakeLock l) { if (l.isHeld()) l.release(); }

    private boolean master() { return store.p.getBoolean("btn_master", true); }

    boolean set(String id, boolean on) {
        // back taps keep the motion sensor running nonstop, so they're off unless switched on on purpose
        if ((id.equals("BT2") || id.equals("BT3")) && !store.p.getBoolean("bt_on", false)) return false;
        // the same goes for shake and twist
        if ((id.equals("SH") || id.equals("TW")) && !store.p.getBoolean("mo_on", false)) return false;
        return master() && !store.btn(id, on).isEmpty();
    }

    static void note(String s) {
        String at = new java.text.SimpleDateFormat("h:mm:ss a", java.util.Locale.US).format(new java.util.Date());
        synchronized (LOG) {
            LOG.addFirst(at + " · " + s);
            while (LOG.size() > 12) LOG.removeLast();
        }
        android.util.Log.i("Enigma", s);
    }

    /** Re-reads the settings and turns on only what they need. */
    void refresh() {
        if (!live) return;
        boolean on = pm.isInteractive();
        logicOn.holdMs = logicOff.holdMs = store.p.getInt("btn_hold", 900);
        logicOn.gapMs = logicOff.gapMs = store.p.getInt("btn_gap", 350);

        // Only look at key presses with the screen on if something is set for them.
        boolean keysOn = learning || logicOn.wants('D') || logicOn.wants('U');
        for (int c : store.learned()) keysOn |= set("C" + c, true);
        AccessibilityServiceInfo info = svc.getServiceInfo();
        if (info != null) {
            int fl = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            int want = keysOn ? info.flags | fl : info.flags & ~fl;
            if (want != info.flags) { info.flags = want; svc.setServiceInfo(info); }
        }

        boolean keysOff = learning;
        for (Btn b : Btn.all(store)) keysOff |= b.shizuku && b.off && set(b.id, false);
        if (!on && keysOff && Shell.state(svc) == Shell.READY) {
            startReader();
            if (store.p.getBoolean("btn_alert", false)) alert.acquire(8 * 3600_000L); else release(alert);
        } else {
            stopReader();
            release(alert);
            readerStatus = !keysOff ? "not needed" : Shell.state(svc) != Shell.READY ? "waiting for Shizuku" : "ready, starts when the screen goes off";
        }
        startMotion(on);
        layoutSpot();
        updateNotification();
    }

    // ---- running what's set

    /** Actions that make no sense on a dark screen turn it on first. */
    private static boolean needsScreen(String code) {
        switch (code) {
            case "flash": case "play_pause": case "next_track": case "prev_track": case "mute": case "lock": return false;
            default: return true;
        }
    }

    void fire(String id, boolean on) {
        String code = store.btn(id, on);
        if (!live || !master() || code.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        // one long shake or a few extra twists must not switch it on and straight off again
        boolean moving = "SH".equals(id) || "TW".equals(id) || "WV".equals(id) || id.startsWith("BT");
        if (now - lastFire < (moving ? 1500 : 500)) return;
        String what = label(id) + (on ? " (screen on)" : " (screen off)") + " → " + Actions.label(svc, code);
        boolean guard = !on && "flash".equals(code) && !Torch.on && !"WV".equals(id) && !"FD".equals(id)
                && store.p.getBoolean("pocket_guard", true);
        if (guard) {
            brief.acquire(3000);
            covered(yes -> {
                if (yes) note("Ignored in pocket: " + what);
                else run(code, on, what);
            });
        } else run(code, on, what);
    }

    private void run(String code, boolean on, String what) {
        lastFire = SystemClock.uptimeMillis();
        note(what);
        if (store.p.getBoolean("test_mode", false)) {
            android.widget.Toast.makeText(svc, "Test · " + what, android.widget.Toast.LENGTH_SHORT).show();
        } else {
            if (!on && needsScreen(code)) wake();
            Actions.perform(svc, code);
        }
        svc.buzz();
    }

    private String label(String id) {
        for (Btn b : Btn.all(store)) if (b.id.equals(id)) return b.label;
        return id;
    }

    @SuppressWarnings("deprecation")
    private void wake() {
        PowerManager.WakeLock l = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                | PowerManager.ACQUIRE_CAUSES_WAKEUP, "enigma:wake");
        l.acquire(2000);
    }

    interface Answer { void is(boolean covered); }

    /** Is something right on top of the screen, like a pocket or a bag? No answer in time counts as no. */
    private void covered(Answer a) {
        Sensor p = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        if (p == null) { a.is(false); return; }
        final boolean[] done = {false};
        final SensorEventListener[] l = new SensorEventListener[1];
        l[0] = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                if (done[0]) return;
                done[0] = true;
                sm.unregisterListener(this);
                a.is(e.values[0] < Math.min(5f, p.getMaximumRange()));
            }
            @Override public void onAccuracyChanged(Sensor s, int i) { }
        };
        sm.registerListener(l[0], p, SensorManager.SENSOR_DELAY_FASTEST, h);
        h.postDelayed(() -> {
            if (done[0]) return;
            done[0] = true;
            sm.unregisterListener(l[0]);
            a.is(false);
        }, 300);
    }

    // ---- buttons

    private final class Host implements KeyLogic.Host {
        private final boolean on;
        Host(boolean on) { this.on = on; }
        public boolean mapped(String p) { return set(p, on); }
        public void fire(String p) {
            if (!on) restoreVolume();
            ButtonEngine.this.fire(p, on);
        }
        public void plain(char k) {
            // Screen off: we only listen, so the phone already handled it.
            if (on) audio.adjustSuggestedStreamVolume(k == 'U' ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                    AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
        }
        public void later(Runnable r, long ms) { h.postDelayed(r, ms); }
        public void cancel(Runnable r) { h.removeCallbacks(r); }
    }

    /** Screen on: from the accessibility service. True = the phone doesn't also handle it. */
    boolean onKey(KeyEvent e) {
        if (!live || !pm.isInteractive()) return false;
        int kc = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (kc == KeyEvent.KEYCODE_VOLUME_DOWN || kc == KeyEvent.KEYCODE_VOLUME_UP) {
            char k = kc == KeyEvent.KEYCODE_VOLUME_UP ? 'U' : 'D';
            if (down) {
                if (e.getRepeatCount() > 0) return eaten.contains(kc);
                if (!logicOn.wants(k)) return false;
                eaten.add(kc);
                logicOn.down(k);
                return true;
            }
            if (!eaten.remove(kc)) return false;
            logicOn.up(k);
            return true;
        }
        int scan = e.getScanCode();
        if (scan == 0) return false;
        if (!down) return eaten.remove(kc);
        if (e.getRepeatCount() > 0) return eaten.contains(kc);
        if (learning && !e.isPrintingKey() && kc != KeyEvent.KEYCODE_BACK && kc != KeyEvent.KEYCODE_HOME) learn(scan);
        if (!set("C" + scan, true)) return false;
        eaten.add(kc);
        fire("C" + scan, true);
        return true;
    }

    private void learn(int scan) {
        if (scan == 114 || scan == 115 || scan == 116) return;   // volume and power have their own tabs
        if (store.addLearned(scan)) note("Found a new button or gesture: #" + scan);
    }

    // ---- screen off: the Shizuku reader

    private final PowerManager.WakeLock brief, alert;
    private Process reader;
    /** Kept open on purpose: the reader stops when this closes. */
    private OutputStream readerIn;
    private int fails;
    private int volBefore = -1;

    private void startReader() {
        if (reader != null) return;
        readerStatus = "starting";
        final Process p;
        try {
            p = Shell.startReader(svc);
        } catch (Exception e) {
            readerStatus = "couldn't start: " + (e.getCause() != null ? e.getCause() : e);
            note("Screen-off reader " + readerStatus);
            return;
        }
        reader = p;
        final long began = SystemClock.elapsedRealtime();
        Thread t = new Thread(() -> {
            String last = "";
            try {
                readerIn = p.getOutputStream();
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.startsWith("K ")) {
                        brief.acquire(4000);   // stay awake long enough to time a hold
                        String[] a = line.split(" ");
                        int code = Integer.parseInt(a[1]);
                        boolean down = "1".equals(a[2]);
                        h.post(() -> rawKey(code, down));
                    } else {
                        last = line;
                        if (line.startsWith("READY")) readerStatus = "listening";
                    }
                }
            } catch (Exception e) {
                last = String.valueOf(e.getMessage());
            }
            final String why = last;
            h.post(() -> {
                if (reader != p) return;   // we stopped it ourselves
                reader = null;
                fails = SystemClock.elapsedRealtime() - began < 5000 ? fails + 1 : 0;
                readerStatus = "stopped: " + why;
                note("Screen-off reader " + readerStatus);
                if (fails < 3) h.postDelayed(this::refresh, 1500);
            });
        }, "key-reader");
        t.start();
    }

    private void stopReader() {
        Process p = reader;
        reader = null;
        logicOff.reset();
        if (p == null) return;
        new Thread(() -> { try { p.destroy(); } catch (RuntimeException ignored) { } }).start();
    }

    private void rawKey(int code, boolean down) {
        if (code == 114 || code == 115) {
            if (pm.isInteractive()) return;
            if (down && volBefore < 0) {
                volBefore = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                h.postDelayed(() -> volBefore = -1, 3000);
            }
            char k = code == 115 ? 'U' : 'D';
            if (down) logicOff.down(k); else logicOff.up(k);
            return;
        }
        if (!down || code == 116) return;
        if (learning) learn(code);
        fire("C" + code, false);
    }

    /** If music was playing, the press also moved the volume. Put it back. */
    private void restoreVolume() {
        if (volBefore < 0 || !audio.isMusicActive()) return;
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, volBefore, 0); } catch (RuntimeException ignored) { }
    }

    // ---- power ×3, seen as the screen flipping three times

    private final ArrayDeque<Long> flips = new ArrayDeque<>();
    private boolean wasOn;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            boolean nowOn = Intent.ACTION_SCREEN_ON.equals(i.getAction());
            long t = SystemClock.elapsedRealtime();
            if (nowOn != wasOn) {   // Android sometimes repeats a state when power is pressed quickly
                wasOn = nowOn;
                while (!flips.isEmpty() && t - flips.peekFirst() > 3200) flips.removeFirst();
                flips.addLast(t);
                if (flips.size() >= 3) {
                    flips.clear();
                    fire("P3", !nowOn);   // three flips end opposite to how they began
                }
            }
            fails = 0;
            // Wait a moment before stopping the reader: a wake-up tap turns the screen on and is still on its way.
            h.removeCallbacks(refreshSoon);
            h.postDelayed(refreshSoon, nowOn ? 700 : 0);
        }
    };
    private final Runnable refreshSoon = this::refresh;

    // ---- motion

    private final PowerManager.WakeLock motionLock;
    private HandlerThread motionThread;
    private String motionKey = "";
    private volatile boolean motionOn;

    private void startMotion(boolean on) {
        StringBuilder key = new StringBuilder(on ? "on" : "off");
        for (String id : new String[]{"BT2", "BT3", "SH", "TW", "FD", "WV"}) if (set(id, on)) key.append(' ').append(id);
        key.append(' ').append(store.p.getInt("tap_force", 50)).append(' ').append(store.p.getInt("shake_force", 50));
        boolean any = key.indexOf("BT") > 0 || key.indexOf("SH") > 0 || key.indexOf("TW") > 0 || key.indexOf("FD") > 0 || key.indexOf("WV") > 0;
        if (key.toString().equals(motionKey) && (motionThread != null) == any) return;
        stopMotion();
        motionKey = key.toString();
        if (!any) return;
        motionOn = on;
        motionThread = new HandlerThread("motion");
        motionThread.start();
        Handler mh = new Handler(motionThread.getLooper());
        boolean back = set("BT2", on) || set("BT3", on);
        tapLogic.reset();
        tapLogic.wantTriple = set("BT3", on);
        tapLogic.threshold = 1.5f + store.p.getInt("tap_force", 50) * 0.075f;
        shakeAt = 8f + store.p.getInt("shake_force", 50) * 0.2f;
        boolean batched = true;
        if (back || set("SH", on) || set("FD", on)) batched &= listen(Sensor.TYPE_ACCELEROMETER, back ? 5000 : 20000, mh, on);
        if (set("TW", on)) batched &= listen(Sensor.TYPE_GYROSCOPE, 20000, mh, on);
        if (set("WV", on)) batched &= listen(Sensor.TYPE_PROXIMITY, 20000, mh, on);
        // Only if a sensor couldn't wake the phone by itself do we keep the phone awake with the screen off.
        if (!on && !batched) motionLock.acquire(12 * 3600_000L);
    }

    /**
     * With the screen off, a "wake-up" sensor collects readings on its own chip and wakes the phone for
     * a moment about every 0.2 s to hand them over (taps are judged by their own timestamps, so nothing
     * is lost), instead of the phone staying fully awake all night. Returns false if that isn't possible.
     */
    private boolean listen(int type, int us, Handler mh, boolean screenOn) {
        if (!screenOn) {
            Sensor w = sm.getDefaultSensor(type, true);
            if (w != null && w.getFifoMaxEventCount() > 0 && sm.registerListener(motion, w, us, 200_000, mh)) {
                // back taps need quick answers, and the wave sensor only reports changes: those stay as they are
                if (us >= 20000 && type != Sensor.TYPE_PROXIMITY) synchronized (batches) { batches.put(w, us); batchHandler = mh; }
                return true;
            }
        }
        Sensor s = sm.getDefaultSensor(type);
        if (s != null) sm.registerListener(motion, s, us, mh);
        return screenOn;
    }

    // Lying still for two minutes: readings are handed over once a second instead of five times, so the phone
    // sleeps more. The first movement (you picking it up) switches back.
    private final java.util.Map<Sensor, Integer> batches = new java.util.HashMap<>();
    private Handler batchHandler;
    private boolean resting;
    private long stirredAt;
    private final float[] lastSeen = new float[3];

    /** On the motion thread. */
    private void stir(int type, long ms, float[] v) {
        boolean moved;
        if (type == Sensor.TYPE_GYROSCOPE) moved = Math.abs(v[0]) + Math.abs(v[1]) + Math.abs(v[2]) > 0.4f;
        else {
            moved = Math.abs(v[0] - lastSeen[0]) + Math.abs(v[1] - lastSeen[1]) + Math.abs(v[2] - lastSeen[2]) > 0.8f;
            System.arraycopy(v, 0, lastSeen, 0, 3);
        }
        if (moved || stirredAt == 0) stirredAt = ms;
        boolean rest = ms - stirredAt > 120_000;
        if (rest == resting) return;
        synchronized (batches) {
            if (batches.isEmpty()) return;
            resting = rest;
            for (java.util.Map.Entry<Sensor, Integer> b : batches.entrySet()) {
                sm.unregisterListener(motion, b.getKey());
                sm.registerListener(motion, b.getKey(), b.getValue(), rest ? 1_000_000 : 200_000, batchHandler);
            }
        }
    }

    private void stopMotion() {
        synchronized (batches) { batches.clear(); resting = false; stirredAt = 0; }
        sm.unregisterListener(motion);
        if (motionThread != null) motionThread.quitSafely();
        motionThread = null;
        motionKey = "";
        release(motionLock);
    }

    private void motionFire(String id) {
        final boolean on = motionOn;
        h.post(() -> { if (set(id, on)) fire(id, on); });
    }

    private float shakeAt;
    private final TapLogic tapLogic = new TapLogic(n -> motionFire(n == 3 ? "BT3" : "BT2"));
    private final SensorEventListener motion = new SensorEventListener() {
        private int shakes, shakeSign, shakeAxis, twists, twistSign, waves;
        private long shakeT, twistT, waveT, upT, downT;
        private boolean near;

        @Override public void onSensorChanged(SensorEvent e) {
            long ms = e.timestamp / 1_000_000L;
            float[] v = e.values;
            if (!motionOn && e.sensor.getType() != Sensor.TYPE_PROXIMITY) stir(e.sensor.getType(), ms, v);
            switch (e.sensor.getType()) {
                case Sensor.TYPE_ACCELEROMETER:
                    // our own buzz would feel like tapping
                    if (SystemClock.uptimeMillis() - lastFire > 700) tapLogic.sample(ms, v[0], v[1], v[2]);
                    shake(ms, v);
                    face(ms, v[2]);
                    break;
                case Sensor.TYPE_GYROSCOPE:
                    if (Math.abs(v[1]) > 5f) {
                        int s = v[1] > 0 ? 1 : -1;
                        if (ms - twistT > 700) { twists = 0; twistSign = 0; }
                        if (s != twistSign) { twists++; twistSign = s; twistT = ms; }
                        if (twists >= 4) { twists = 0; twistSign = 0; motionFire("TW"); }
                    }
                    break;
                case Sensor.TYPE_PROXIMITY: {
                    boolean n = v[0] < Math.min(5f, e.sensor.getMaximumRange());
                    if (n && !near) { if (ms - waveT > 1200) waves = 0; waveT = ms; }
                    if (!n && near) {   // a wave = covered briefly, then clear
                        if (ms - waveT < 700) waves++; else waves = 0;
                        if (waves >= 2) { waves = 0; motionFire("WV"); }
                    }
                    near = n;
                    break;
                }
                default: break;
            }
        }

        private void shake(long ms, float[] v) {
            int ax = Math.abs(v[0]) > Math.abs(v[1]) ? 0 : 1;
            if (Math.abs(v[ax]) < shakeAt) return;
            int s = v[ax] > 0 ? 1 : -1;
            if (ms - shakeT > 500 || ax != shakeAxis) { shakes = 0; shakeSign = 0; }
            shakeAxis = ax;
            if (s != shakeSign) { shakes++; shakeSign = s; shakeT = ms; }
            if (shakes >= 5) { shakes = 0; motionFire("SH"); }
        }

        private void face(long ms, float z) {
            if (z > 5f) { upT = ms; downT = 0; }
            else if (z < -8.8f) {
                if (downT == 0) downT = ms;
                if (upT > 0 && downT - upT < 2500 && ms - downT > 500) { upT = 0; motionFire("FD"); }
            } else downT = 0;
        }

        @Override public void onAccuracyChanged(Sensor s, int i) { }
    };

    // ---- tap spot

    TapSpot spot;

    void layoutSpot() {
        if (!set("S2", true) && !set("S_", true)) { detachSpot(); return; }
        if (spot == null) spot = new TapSpot(svc, this);
        android.graphics.Rect s = svc.screen();
        float d = svc.getResources().getDisplayMetrics().density;
        int w = Math.round(store.p.getInt("spot_w", 90) * d), hgt = Math.round(store.p.getInt("spot_h", 28) * d);
        int x = (s.width() - w) * store.p.getInt("spot_x", 50) / 100, y = (s.height() - hgt) * store.p.getInt("spot_y", 4) / 100;
        WindowManager.LayoutParams lp = svc.params(x, y, w, hgt);
        try {
            WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
            if (spot.attached) wm.updateViewLayout(spot, lp);
            else { wm.addView(spot, lp); spot.attached = true; }
            spot.invalidate();
        } catch (RuntimeException ignored) { }
    }

    private void detachSpot() {
        if (spot == null) return;
        if (spot.attached) {
            try { ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).removeViewImmediate(spot); } catch (RuntimeException ignored) { }
        }
        spot = null;
    }

    // ---- flashlight button in the notifications and on the lock screen

    void updateNotification() {
        NotificationManager nm = svc.getSystemService(NotificationManager.class);
        if (!live || !store.p.getBoolean("flash_note", false)) { nm.cancel(41); return; }
        NotificationChannel ch = new NotificationChannel("flash", "Flashlight button", NotificationManager.IMPORTANCE_LOW);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
        Notification n = new Notification.Builder(svc, "flash")
                .setSmallIcon(R.drawable.ic_flash)
                .setContentTitle(Torch.on ? "Flashlight is on" : "Flashlight")
                .setContentText(Torch.on ? "Tap to turn it off" : "Tap to turn it on")
                .setContentIntent(FlashWidget.toggle(svc))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setShowWhen(false)
                .build();
        try { nm.notify(41, n); } catch (RuntimeException ignored) { }
    }
}
