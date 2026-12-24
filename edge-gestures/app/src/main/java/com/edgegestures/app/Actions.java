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
            "split", "screenshot", "lock", "power", APP, PANEL};
    static final String[] LABELS = {
            "Nothing (pass touches through)", "Back", "Home", "Recent apps",
            "Previous app", "Notifications", "Quick settings", "Split screen",
            "Screenshot", "Lock screen", "Power menu", "Open an app…", "Open an edge panel…"};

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

    static String appName(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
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
            Intent i = s.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) {
                Toast.makeText(s, "Can't open " + pkg, Toast.LENGTH_SHORT).show();
                return;
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try {
                s.startActivity(i);
            } catch (RuntimeException e) {
                Toast.makeText(s, "Can't open that app", Toast.LENGTH_SHORT).show();
            }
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
            case "split":
                s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN); break;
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
            default: break;
        }
    }
}
