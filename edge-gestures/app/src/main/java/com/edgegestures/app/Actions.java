package com.edgegestures.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** The things a gesture can do. Each is stored as a short code; apps are "app:<package>". */
final class Actions {
    static final String APP = "app";
    /** "panel:<id>" opens the edge panels at that panel. */
    static final String PANEL = "panel";

    static final String[] CODES = {
            "", "back", "home", "recents", "prev_app", "notifications", "quick_settings",
            "split", "screenshot", "lock", "power", "flash", Tv.CODE, "camera", "assistant",
            "play_pause", "next_track", "prev_track", "mute", APP, PANEL};
    static final String[] LABELS = {
            "Nothing (pass touches through)", "Back", "Home", "Recent apps",
            "Previous app", "Notifications", "Quick settings", "Split screen",
            "Screenshot", "Lock screen", "Power menu", "Flashlight on/off", Tv.NAME + " on/off", "Camera", "Voice assistant",
            "Play / pause", "Next track", "Previous track", "Mute / unmute media", "Open an app…", "Open an edge panel…"};

    private Actions() {}

    /** "find:<name>" = an app picked by its name; it is matched to an installed app when first possible. */
    static final String FIND = "find:";

    /** Turns "find:<name>" into "app:<package>" when an installed app's name matches; otherwise returns it unchanged. */
    static String resolve(Context c, String code) {
        if (code == null || !code.startsWith(FIND)) return code;
        String want = code.substring(FIND.length()).trim().toLowerCase();
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String best = null;
        int bestScore = 0, bestLen = Integer.MAX_VALUE;
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            String label = r.loadLabel(pm).toString().trim().toLowerCase();
            int score = label.equals(want) ? 3 : label.startsWith(want) ? 2 : label.contains(want) ? 1 : 0;
            if (score > bestScore || (score == bestScore && score > 0 && label.length() < bestLen)) {
                bestScore = score;
                bestLen = label.length();
                best = r.activityInfo.packageName;
            }
        }
        return best == null ? code : APP + ":" + best;
    }

    static String label(Context c, String code) {
        if (code == null || code.isEmpty()) return "Nothing";
        if (code.startsWith(FIND)) return "\"" + code.substring(FIND.length()) + "\" not found · tap to pick";
        if (code.startsWith(APP + ":")) return "Open " + appName(c, code.substring(4));
        if (code.startsWith(PANEL + ":")) return "Panel: " + new Store(c).panelName(code.substring(PANEL.length() + 1));
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return LABELS[i];
        return code;
    }

    /** "package/activity" entries name one icon of an app that has several (Honor's Phone + Contacts). */
    static android.content.ComponentName component(String entry) {
        if (entry == null || entry.indexOf('/') < 0) return null;
        return android.content.ComponentName.unflattenFromString(entry);
    }

    static String pkgOf(String entry) {
        int i = entry == null ? -1 : entry.indexOf('/');
        return i < 0 ? entry : entry.substring(0, i);
    }

    /** The intent that opens this entry (a package, or one icon of it). */
    static Intent launchIntent(Context c, String entry) {
        android.content.ComponentName cn = component(entry);
        if (cn != null) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn);
            return c.getPackageManager().resolveActivity(i, 0) != null ? i : null;
        }
        // this app has two icons (itself and the TV button); its plain name always means itself
        if (c.getPackageName().equals(entry)) return new Intent(c, MainActivity.class)
                .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        return c.getPackageManager().getLaunchIntentForPackage(entry);
    }

    static boolean canLaunch(Context c, String entry) {
        return launchIntent(c, entry) != null;
    }

    static String appName(Context c, String pkg) {
        android.content.ComponentName cn = component(pkg);
        if (cn != null) {
            try {
                return c.getPackageManager().getActivityInfo(cn, 0).loadLabel(c.getPackageManager()).toString();
            } catch (PackageManager.NameNotFoundException e) {
                return pkg;
            }
        }
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    /**
     * Opens an app the way a home screen does (LauncherApps), falling back to a normal launch.
     * Then checks the app really came up; if not, explains the Honor setting that blocks it.
     */
    static boolean launchApp(Context c, String pkg) {
        if (Tv.ENTRY.equals(pkg)) { Tv.toggle(c); return true; }   // a button, not a screen to open
        if (!canLaunch(c, pkg)) return false;
        // 1. through our own invisible screen (works even if the app is already running)
        try {
            Intent t = new Intent(c, LaunchActivity.class)
                    .putExtra("pkg", pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            c.startActivity(t);
            if (EdgeService.instance != null) EdgeService.instance.expectLaunch(pkgOf(pkg));
            return true;
        } catch (RuntimeException ignored) { }
        // 2. the way a home screen does it, 3. a plain launch
        boolean started = false;
        try {
            android.content.pm.LauncherApps la = c.getSystemService(android.content.pm.LauncherApps.class);
            android.os.UserHandle me = android.os.Process.myUserHandle();
            android.content.ComponentName want = component(pkg);
            java.util.List<android.content.pm.LauncherActivityInfo> acts = la.getActivityList(pkgOf(pkg), me);
            if (acts != null && !acts.isEmpty()) {
                android.content.ComponentName cn = acts.get(0).getComponentName();
                if (want != null) for (android.content.pm.LauncherActivityInfo a : acts) if (a.getComponentName().equals(want)) cn = want;
                la.startMainActivity(cn, me, null, null);
                started = true;
            }
        } catch (RuntimeException ignored) { }
        if (!started) {
            Intent i = launchIntent(c, pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try {
                c.startActivity(i);
                started = true;
            } catch (RuntimeException e) {
                return false;
            }
        }
        if (EdgeService.instance != null) EdgeService.instance.expectLaunch(pkgOf(pkg));
        return true;
    }

    static void perform(AccessibilityService s, String code) {
        if (code == null || code.isEmpty()) return;
        if (code.startsWith(FIND)) {
            code = resolve(s, code);
            if (code.startsWith(FIND)) {
                Toast.makeText(s, "No app called \"" + code.substring(FIND.length()) + "\" found", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        if (code.startsWith(PANEL + ":")) {
            if (s instanceof EdgeService) ((EdgeService) s).openPanel(code.substring(PANEL.length() + 1));
            return;
        }
        if (code.startsWith(APP + ":")) {
            String pkg = code.substring(4);
            if (!launchApp(s, pkg)) Toast.makeText(s, "Can't open " + appName(s, pkg), Toast.LENGTH_SHORT).show();
            return;
        }
        switch (code) {
            case "back": s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); break;
            case "home": s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); break;
            case "recents": s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS); break;
            case "prev_app":
                // Opening Recents twice quickly jumps to the last app on most phones.
                s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS);
                new Handler(Looper.getMainLooper()).postDelayed(() ->
                        s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS), 280);
                break;
            case "notifications":
                s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); break;
            case "quick_settings":
                s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); break;
            case "split": {
                // Honor's MagicOS often ignores Android's split-screen action. If no split divider
                // shows up, open Recents instead, where the app cards have a split-screen button.
                boolean sent = s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (sent && hasSplitDivider(s)) return;
                    s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS);
                    Toast.makeText(s, "Your phone didn't start split screen for the app. In Recents, tap the split-screen icon on an app card.", Toast.LENGTH_LONG).show();
                }, sent ? 700 : 0);
                break;
            }
            case "screenshot":
                if (Build.VERSION.SDK_INT >= 28)
                    s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT);
                break;
            case "lock":
                if (Build.VERSION.SDK_INT >= 28)
                    s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
                break;
            case "power":
                s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG); break;
            case "flash": Torch.toggle(s); break;
            case Tv.CODE: Tv.toggle(s); break;
            case "camera": open(s, new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); break;
            case "assistant": open(s, new Intent(Intent.ACTION_VOICE_COMMAND)); break;
            case "play_pause": media(s, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); break;
            case "next_track": media(s, android.view.KeyEvent.KEYCODE_MEDIA_NEXT); break;
            case "prev_track": media(s, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS); break;
            case "mute":
                s.getSystemService(android.media.AudioManager.class).adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_TOGGLE_MUTE, 0);
                break;
            default: break;
        }
    }

    private static void open(Context c, Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Toast.makeText(c, "Nothing on this phone can open that", Toast.LENGTH_SHORT).show();
        }
    }

    private static void media(Context c, int key) {
        android.media.AudioManager am = c.getSystemService(android.media.AudioManager.class);
        am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key));
        am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key));
    }

    private static boolean hasSplitDivider(AccessibilityService s) {
        try {
            int apps = 0;
            for (android.view.accessibility.AccessibilityWindowInfo w : s.getWindows()) {
                if (w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER) return true;
                if (w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) apps++;
            }
            if (apps >= 2) return true;   // two apps showing side by side (Honor's own split screen)
        } catch (Exception ignored) { }
        return false;
    }
}
