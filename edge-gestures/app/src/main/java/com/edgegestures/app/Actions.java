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

    static final String[] CODES = {
            "", "back", "home", "recents", "prev_app", "notifications", "quick_settings",
            "split", "screenshot", "lock", "power", APP};
    static final String[] LABELS = {
            "Nothing (pass touches through)", "Back", "Home", "Recent apps",
            "Previous app", "Notifications", "Quick settings", "Split screen",
            "Screenshot", "Lock screen", "Power menu", "Open an app…"};

    private Actions() {}

    static String label(Context c, String code) {
        if (code == null || code.isEmpty()) return "Nothing";
        if (code.startsWith(APP + ":")) return "Open " + appName(c, code.substring(4));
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
