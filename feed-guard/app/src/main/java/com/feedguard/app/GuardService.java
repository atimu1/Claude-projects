package com.feedguard.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/** Watches Instagram and Facebook and covers what should not be seen. */
public class GuardService extends AccessibilityService {
    /** Last screen seen in each app, for the screen report in the app. */
    static volatile Snap lastIg, lastFb;
    static volatile String lastIgVerdict = "", lastFbVerdict = "";
    static volatile boolean running;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Overlay overlay;
    private Prefs prefs;
    private AudioManager audio;
    private boolean pending, muted, onFacebook;
    /** Facebook hides its bars while you scroll; this keeps the feed covered meanwhile. */
    private boolean fbFeedSticky;
    private String fbActivity = "";

    private boolean inViewer;
    private String candidateKey;          // story owner seen once, counted when seen again
    private long lastBackAt;

    private boolean inReel, reelGrace;
    private long reelSince;
    private String prevWhy = "";

    private final Runnable eval = this::evaluate;

    @Override protected void onServiceConnected() {
        overlay = new Overlay(this);
        prefs = new Prefs(this);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        running = true;
        watch(false);
        look();
    }

    /**
     * Battery: every scroll and redraw in every app used to be sent here. Now those only come while Instagram
     * or Facebook is open; the rest of the time this hears only that a different window came up.
     */
    private boolean watching = true;
    private long lastOurs;

    private void watch(boolean on) {
        if (on == watching) return;
        android.accessibilityservice.AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        int few = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED;
        i.eventTypes = on ? few | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED | AccessibilityEvent.TYPE_VIEW_SCROLLED : few;
        setServiceInfo(i);
        watching = on;
    }

    private static boolean ours(CharSequence p) { return p != null && (Rules.IG.contentEquals(p) || Rules.FB.contentEquals(p)); }

    private final Runnable again = this::evaluate;

    /** A window change can be reported before the new app is really in front, so look again shortly after. */
    private void look() {
        h.removeCallbacks(again);
        h.postDelayed(again, 400);
        h.postDelayed(again, 1200);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (overlay == null) return;
        CharSequence pkg = e.getPackageName();
        if (pkg != null && getPackageName().contentEquals(pkg)) return;
        int type = e.getEventType();
        if (ours(pkg)) { lastOurs = SystemClock.uptimeMillis(); watch(true); }
        if (!watching) look();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != null
                && Rules.FB.contentEquals(pkg) && e.getClassName() != null) {
            String cls = e.getClassName().toString();
            if (cls.startsWith("com.facebook") && cls.endsWith("Activity")) {
                if (!cls.equals(fbActivity)) fbFeedSticky = false;   // a different screen opened
                fbActivity = cls;
            }
        }
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && inReel && reelGrace
                && SystemClock.uptimeMillis() - reelSince > 1200) {
            reelGrace = false; // swiped past the reel that was sent in a message
        }
        if (!pending) {
            pending = true;
            h.postDelayed(eval, type == AccessibilityEvent.TYPE_VIEW_SCROLLED ? 16 : 60);
        }
    }

    private void evaluate() {
        pending = false;
        AccessibilityNodeInfo root;
        try {
            root = getRootInActiveWindow();
        } catch (RuntimeException ex) {
            return;
        }
        if (root == null) return;
        CharSequence p = root.getPackageName();
        String pkg = p == null ? "" : p.toString();
        if (pkg.equals("com.android.systemui")) return;   // shade pulled down: keep as is
        if (!pkg.equals(Rules.IG) && !pkg.equals(Rules.FB)) {
            release();
            inViewer = false;
            inReel = false;
            candidateKey = null;
            prevWhy = "";
            if (watching) {
                if (SystemClock.uptimeMillis() - lastOurs > 2500) watch(false);
                else { h.removeCallbacks(again); h.postDelayed(again, 1000); }   // just opening or just left: check once more
            }
            return;
        }
        watch(true);

        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        Snap s = new Snap(root, dm.widthPixels, dm.heightPixels);
        Rules.Decision d = Rules.decide(s, prefs);
        if (pkg.equals(Rules.FB)) d = facebookSticky(s, d);
        if (pkg.equals(Rules.IG)) { lastIg = s; lastIgVerdict = d.toString(); }
        else { lastFb = s; lastFbVerdict = d.toString(); }

        long now = SystemClock.uptimeMillis();
        String app = pkg.equals(Rules.IG) ? Prefs.IG : Prefs.FB;
        onFacebook = pkg.equals(Rules.FB);
        switch (d.kind) {
            case ALLOW:
                release();
                inViewer = false;
                inReel = false;
                break;

            case BLOCK:
                inViewer = false;
                inReel = false;
                cover(d.rect, null, storiesLine(app), true);
                refreshAiIfDue();
                break;

            case REEL:
                inViewer = false;
                if (!inReel) {
                    inReel = true;
                    reelSince = now;
                    reelGrace = prefs.on(Prefs.IG_DM_REELS) && prevWhy.startsWith("ig dm");
                }
                if (reelGrace) release();
                else cover(d.rect, null, "Reels sent to you in messages still open.", true);
                break;

            case STORY:
                inReel = false;
                boolean fresh = !inViewer;
                inViewer = true;
                if (fresh) candidateKey = null;
                String key = d.key;
                if (d.ad) { release(); break; }
                if (key == null) {
                    // No name readable: count each time the viewer opens instead.
                    if (!fresh) { release(); break; }
                    key = "open:" + System.currentTimeMillis();
                } else if (!key.equals(candidateKey)) {
                    candidateKey = key;  // wait for a second look so a passing frame doesn't count
                    if (!prefs.seenToday(app).contains(key) && prefs.leftToday(app) == 0) {
                        limitReached(app, dm, now);
                    } else release();
                    break;
                }
                if (prefs.allowStory(app, key)) release();
                else limitReached(app, dm, now);
                break;
        }
        prevWhy = d.why;
    }

    private void limitReached(String app, DisplayMetrics dm, long now) {
        int n = prefs.limit(app);
        cover(new Rect(0, 0, dm.widthPixels, dm.heightPixels), "Story limit reached",
                n == 0 ? "Stories are turned off." : "That's your " + n + ". More at " + prefs.nextResetText() + ".",
                false);
        if (now - lastBackAt > 1500) {
            lastBackAt = now;
            h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 400);
        }
    }

    /**
     * Facebook hides its tab bar while the feed scrolls, which would look like leaving the feed.
     * After the feed was covered, keep covering the whole screen until a real other screen shows:
     * the tab bar comes back, a story opens, a search box appears, or another screen opens.
     */
    private Rules.Decision facebookSticky(Snap s, Rules.Decision d) {
        if (d.kind == Rules.Kind.BLOCK && d.why.startsWith("fb home")) {
            fbFeedSticky = true;
            return d;
        }
        if (!fbFeedSticky) return d;
        boolean barsHidden = d.kind == Rules.Kind.ALLOW && d.why.equals("fb screen without tab bar");
        boolean mainScreen = fbActivity.isEmpty() || fbActivity.endsWith("FbMainTabActivity");
        boolean searching = false;
        for (Snap.Node n : s.nodes) if (n.cls.endsWith("EditText")) { searching = true; break; }
        if (barsHidden && mainScreen && !searching && prefs.on(Prefs.FB_HOME))
            return new Rules.Decision(Rules.Kind.BLOCK, new Rect(0, 0, s.w, s.h), null, false,
                    "fb home (bars hidden while scrolling)");
        if (d.kind != Rules.Kind.ALLOW || !barsHidden) fbFeedSticky = false;
        else if (searching || !mainScreen) fbFeedSticky = false;
        return d;
    }

    /** Makes a fresh batch of AI posts about once a day, in the background. */
    private void refreshAiIfDue() {
        android.content.SharedPreferences sp = getSharedPreferences("guard", MODE_PRIVATE);
        if (AiGen.running || !sp.getBoolean("ai_on", true) || !sp.getBoolean("ai_daily", true)) return;
        long last = sp.getLong("ai_last", 0), tried = sp.getLong("ai_tried", 0);
        long now = System.currentTimeMillis();
        if (now - last < 24 * 3600000L || now - tried < 3 * 3600000L) return;
        sp.edit().putLong("ai_tried", now).apply();
        AiGen.start(this);
    }

    private String storiesLine(String app) {
        int limit = prefs.limit(app);
        if (limit == 0) return "";
        int left = prefs.leftToday(app);
        return left == 0 ? "No stories left until " + prefs.nextResetText() + "."
                : left + " of " + limit + " stories left until " + prefs.nextResetText() + ".";
    }

    /** head null = your motivational message; feed = the motivational feed may be used. */
    private void cover(Rect r, String head, String line, boolean feed) {
        overlay.show(r, head, line, feed, onFacebook);
        if (!muted && audio != null && overlay.isShown()) {
            try {
                if (!audio.isStreamMute(AudioManager.STREAM_MUSIC)) {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0);
                    muted = true;
                }
            } catch (RuntimeException ignored) { }
        }
    }

    private void release() {
        overlay.hide();
        if (muted && audio != null) {
            try {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
            } catch (RuntimeException ignored) { }
            muted = false;
        }
    }

    @Override public void onInterrupt() {
        if (overlay != null) release();
    }

    @Override public void onDestroy() {
        running = false;
        h.removeCallbacksAndMessages(null);
        if (overlay != null) release();
        super.onDestroy();
    }
}
