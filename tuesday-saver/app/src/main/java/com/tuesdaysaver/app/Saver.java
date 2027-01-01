package com.tuesdaysaver.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.app.UiModeManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** Sees and taps T-Life. Between Tuesdays it only waits; it never reads any other app's screen. */
public class Saver extends AccessibilityService implements Brain.Phone {
    static final String TLIFE = "com.tmobile.tuesdays";
    private static final int TRIES = 3;
    static volatile Saver on;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Overlay overlay;
    private String target;
    private volatile boolean running, stop;
    private int nodes;
    private LocalDate shotWeek = Store.week();

    static boolean busy() { Saver s = on; return s != null && s.running; }

    @Override
    protected void onServiceConnected() {
        on = this;
        overlay = new Overlay(this);
        IntentFilter f = new IntentFilter(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED);
        plan(this);
        ui.postDelayed(tick, 5000);
        background();
        TuesdayWidget.redraw(this);
    }

    @Override
    public boolean onUnbind(Intent i) { gone(); return super.onUnbind(i); }

    @Override
    public void onDestroy() { gone(); super.onDestroy(); }

    private void gone() {
        if (on != this) return;
        on = null;
        stop = true;
        ui.removeCallbacksAndMessages(null);
        try { unregisterReceiver(screen); } catch (RuntimeException ignored) { }
        overlay.hide();
        new Thread(() -> Link.serve(getApplicationContext())).start();
        TuesdayWidget.redraw(this);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    // ---- when to run

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { ui.postDelayed(() -> maybe(false), 2500); }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            maybe(false);
            background();
            // every 5 minutes only matters on Tuesdays; unlocking the phone and the alarm check too
            boolean tuesday = LocalDate.now(Rules.NY).getDayOfWeek() == java.time.DayOfWeek.TUESDAY;
            ui.postDelayed(this, (tuesday ? 5 : 26) * 60000L);
        }
    };

    /** A choice was made: go back for that perk as soon as it's a decent moment. */
    void answered() { ui.postDelayed(() -> maybe(true), 1200); }

    /** Keeps the two phones in touch. */
    void background() {
        new Thread(() -> {
            Link.serve(this);
            if (System.currentTimeMillis() - polled > (Rules.tuesday(System.currentTimeMillis()).equals(LocalDate.now(Rules.NY)) ? 9 : 25) * 60000L) { polled = System.currentTimeMillis(); if (Link.poll(this)) ui.post(() -> TuesdayWidget.redraw(this)); }
        }, "link-check").start();
    }

    private volatile long polled;

    /** Sets the next Tuesday's alarm. It only matters when the phone is asleep and allowed to wake itself. */
    static void plan(Context c) {
        PendingIntent pi = PendingIntent.getBroadcast(c, 9, new Intent(c, Alarm.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager a = c.getSystemService(AlarmManager.class);
        Store s = new Store(c);
        long now = System.currentTimeMillis(), at = Rules.nextStart(now, s.hour());
        if (s.wake() && Rules.late(now, s.hour()) && !s.done(Store.week()) && s.tries(Store.week()) < TRIES) at = Math.max(now + 60000, s.snooze() + 60000);
        if (s.auto()) a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else a.cancel(pi);
    }

    /** Offers to run if it's Tuesday, it hasn't been done, and this is a decent moment. */
    void maybe(boolean alarm) {
        Store s = new Store(this);
        long now = System.currentTimeMillis();
        LocalDate t = Rules.tuesday(now);
        if (running || overlay.asking() || (!s.answered() && (!s.auto() || !Rules.late(now, s.hour()) || s.done(t))) || s.tries(t) >= TRIES || now < s.snooze()) return;
        KeyguardManager k = getSystemService(KeyguardManager.class);
        boolean awake = getSystemService(PowerManager.class).isInteractive();
        if (k.isKeyguardLocked() || !awake) {
            if (alarm && s.wake() && !k.isDeviceSecure()) startActivity(new Intent(this, WakeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;   // otherwise the next unlock brings it back here
        }
        if (getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL) return;   // on a call
        if (getSystemService(UiModeManager.class).getCurrentModeType() == Configuration.UI_MODE_TYPE_CAR) return;
        Rect r = getSystemService(android.view.WindowManager.class).getCurrentWindowMetrics().getBounds();
        if (r.width() > r.height() * 1.25f) return;   // sideways: a video or a map
        overlay.ask(this::go, () -> { s.snooze(System.currentTimeMillis() + 3600000); plan(this); });
    }

    // ---- a run

    void go() {
        if (running) return;
        if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
        running = true;
        stop = false;
        LocalDate week = Store.week();
        String before = front();
        overlay.working("Opening T-Life…", () -> stop = true);
        TuesdayWidget.redraw(this);
        new Thread(() -> {
            Brain b = new Brain(this, week, new Store(this).known(week));
            Shots.newWeek(this, week);
            shotWeek = week;
            try {
                b.run();
            } catch (RuntimeException e) {
                b.problem = "Something went wrong (" + e.getClass().getSimpleName() + ")";
                b.log.append(e).append('\n');
            }
            if (b.problem.equals("Stopped")) b.log.append(getSystemService(KeyguardManager.class).isKeyguardLocked() ? "(the phone locked)\n" : "(Stop was tapped)\n");
            Store s = new Store(this);
            s.finish(week, b);
            News.refresh(this, false);
            ui.post(() -> {
                running = false;
                if (on != this) return;
                leave(before);
                List<Perk> l = s.perks(week);
                int n = Store.count(l, Perk.SAVED);
                boolean ok = b.problem.isEmpty();
                overlay.done(!s.alert().isEmpty() ? s.alert() : ok ? n + (n == 1 ? " perk" : " perks") + " in My Stuff" : b.problem, () -> startActivity(
                        new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
                if (s.alert().isEmpty()) Notify.clear(this, false); else Notify.problem(this, s.alert(), false);
                Notify.choices(this, s.choices(), false);
                Buzz.spin(this, ok && s.alert().isEmpty());
                TuesdayWidget.redraw(this);
                MainActivity.refresh();
                plan(this);
            });
        }, "saver").start();
    }

    private String front() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        return r == null || r.getPackageName() == null ? "" : r.getPackageName().toString();
    }

    /** Back to what you were doing. */
    private void leave(String before) {
        if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
        Intent i = before.isEmpty() || before.equals(target) ? null : getPackageManager().getLaunchIntentForPackage(before);
        if (i == null) { performGlobalAction(GLOBAL_ACTION_HOME); return; }
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { performGlobalAction(GLOBAL_ACTION_HOME); }
    }

    static String find(Context c) {
        if (c.getPackageManager().getLaunchIntentForPackage(TLIFE) != null) return TLIFE;
        for (ResolveInfo i : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String n = i.loadLabel(c.getPackageManager()).toString().toLowerCase(Locale.US).replace('-', ' ');
            if (n.equals("t life") || n.equals("t mobile tuesdays")) return i.activityInfo.packageName;
        }
        return null;
    }

    // ---- Brain.Phone (called off the main thread)

    @Override
    public boolean open() {
        target = find(this);
        Intent i = target == null ? null : getPackageManager().getLaunchIntentForPackage(target);
        if (i == null) return false;
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }

    @Override public Item screen() { return look(false); }
    @Override public Item shell() { return look(true); }
    @Override public void shot(String what) { Shots.take(this, shotWeek, what); }
    @Override public String lastChoice() { return Shots.lastChoice(this); }
    @Override public void shellTried() { new Store(this).shellTried(shotWeek); }

    @Override
    public boolean openShell() {
        for (String n : new String[]{"com.shell.sitibv.motorist.america", "com.shell.sitibv.motorist"}) {
            Intent i = getPackageManager().getLaunchIntentForPackage(n);
            if (i == null) continue;
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            return true;
        }
        return false;
    }

    /** The front app's screen, if it's T-Life, or the Shell app when that's what is asked for. */
    private Item look(boolean shell) {
        AccessibilityNodeInfo r = null;
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || w.isInPictureInPictureMode()) continue;
                AccessibilityNodeInfo x = w.getRoot();
                String name = x == null || x.getPackageName() == null ? "" : x.getPackageName().toString();
                if (shell ? name.startsWith("com.shell.") || name.contains("fuelrewards") : name.equals(target)) r = x;
                break;   // the front app only
            }
        } catch (RuntimeException e) { return null; }
        if (r == null) return null;
        nodes = 0;
        return copy(r, 0);
    }

    private Item copy(AccessibilityNodeInfo n, int depth) {
        nodes++;
        Item i = new Item();
        CharSequence t = n.getText() != null && n.getText().length() > 0 ? n.getText() : n.getContentDescription();
        i.password = n.isPassword();
        i.edit = n.isEditable();
        i.empty = i.edit && (n.isShowingHintText() || n.getText() == null || n.getText().length() == 0);
        i.text = t == null || i.password || n.isEditable() ? "" : t.toString();
        i.click = n.isClickable();
        i.scroll = n.isScrollable();
        String cls = String.valueOf(n.getClassName());
        i.radio = cls.endsWith("RadioButton");
        i.checked = n.isChecked() || (i.radio && n.isSelected());
        i.busy = cls.endsWith("ProgressBar") && n.getRangeInfo() == null && n.isVisibleToUser();
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        i.l = r.left; i.t = r.top; i.r = r.right; i.b = r.bottom;
        i.node = n;
        if (depth < 60) for (int k = 0; k < n.getChildCount() && nodes < 4000; k++) {
            AccessibilityNodeInfo c = n.getChild(k);
            if (c != null && (c.isVisibleToUser() || c.getChildCount() > 0)) {
                Item x = copy(c, depth + 1);
                if (!c.isVisibleToUser()) { x.text = ""; x.click = false; x.scroll = false; }
                i.add(x);
            }
        }
        return i;
    }

    @Override
    public boolean tap(Item i) {
        // The thing itself, or a wrapper that holds nothing else.
        Item x = i;
        for (int up = 0; up < 4 && x != null; up++, x = x.parent) {
            if (x != i && x.texts().size() > i.texts().size()) break;
            if (x.click && ((AccessibilityNodeInfo) x.node).performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        if (i.w() <= 0 || i.h() <= 0) return false;
        Path p = new Path();
        p.moveTo((i.l + i.r) / 2f, (i.t + i.b) / 2f);
        return gesture(p, 60);
    }

    @Override
    public void scroll(Item i, boolean sideways, boolean forward) {
        if (i != null && ((AccessibilityNodeInfo) i.node).performAction(forward ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return;
        Rect s = getSystemService(android.view.WindowManager.class).getCurrentWindowMetrics().getBounds();
        float l = i == null ? 0 : Math.max(0, i.l), r = i == null ? s.width() : Math.min(s.width(), i.r);
        float t = i == null ? s.height() * 0.15f : Math.max(0, i.t), b = i == null ? s.height() * 0.85f : Math.min(s.height(), i.b);
        if (r <= l || b <= t) return;
        float x1 = (l + r) / 2, x2 = x1, y1 = (t + b) / 2, y2 = y1;
        if (sideways) { x1 = l + (r - l) * (forward ? 0.8f : 0.2f); x2 = l + (r - l) * (forward ? 0.2f : 0.8f); }
        else { y1 = t + (b - t) * (forward ? 0.75f : 0.25f); y2 = t + (b - t) * (forward ? 0.25f : 0.75f); }
        Path p = new Path();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        gesture(p, 450);
        sleep(500);
    }

    /** Eases in and out, and rests before lifting so the page stops where it's put. */
    @Override
    public void drag(int fromY, int toY) {
        float x = getSystemService(android.view.WindowManager.class).getCurrentWindowMetrics().getBounds().width() / 2f;
        int far = Math.abs(toY - fromY), steps = 8;
        long each = Math.max(60, Math.min(130, 45 + far / 12));
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        ui.post(() -> part(x, fromY, toY, 0, steps, each, null, done));
        try { done.await(each * steps + 2500, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        sleep(350);
    }

    private void part(float x, int from, int to, int n, int steps, long each, GestureDescription.StrokeDescription last, java.util.concurrent.CountDownLatch done) {
        boolean rest = n == steps;
        Path p = new Path();
        p.moveTo(x, ease(from, to, n, steps));
        p.lineTo(x, rest ? to + 1 : ease(from, to, n + 1, steps));
        long ms = rest ? 200 : each;
        GestureDescription.StrokeDescription s = last == null ? new GestureDescription.StrokeDescription(p, 0, ms, true) : last.continueStroke(p, 0, ms, !rest);
        boolean ok = dispatchGesture(new GestureDescription.Builder().addStroke(s).build(), new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { if (rest) done.countDown(); else part(x, from, to, n + 1, steps, each, s, done); }
            @Override public void onCancelled(GestureDescription g) { done.countDown(); }
        }, ui);
        if (!ok) done.countDown();
    }

    private static float ease(int from, int to, int n, int steps) {
        float t = n / (float) steps;
        return from + (to - from) * t * t * (3 - 2 * t);
    }

    private boolean gesture(Path p, long ms) {
        return dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build(), null, null);
    }

    @Override public void back() { performGlobalAction(GLOBAL_ACTION_BACK); }
    @Override public void sleep(long ms) { SystemClock.sleep(ms); }
    @Override public long now() { return SystemClock.elapsedRealtime(); }
    @Override public boolean stopped() { return stop || getSystemService(KeyguardManager.class).isKeyguardLocked(); }
    @Override public void say(String s) { ui.post(() -> { if (running) overlay.status(s); }); }
}
