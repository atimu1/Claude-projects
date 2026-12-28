package com.edgegestures.app;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** The flashlight. Knows whether it is on even when something else switched it. */
final class Torch {
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static Context app;
    private static CameraManager cm;
    private static String id;
    private static int maxLevel = 1;
    private static boolean known;
    static boolean on;
    private static PowerManager.WakeLock lock;
    private static final Runnable autoOff = () -> set(app, false);

    private Torch() {}

    static synchronized void init(Context c) {
        if (cm != null) return;
        app = c.getApplicationContext();
        cm = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
        try {
            for (String s : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(s);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (!Boolean.TRUE.equals(cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) continue;
                if (id == null || (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK)) {
                    id = s;
                    Integer mx = Build.VERSION.SDK_INT >= 33
                            ? cc.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) : null;
                    maxLevel = mx == null ? 1 : mx;
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) break;
                }
            }
        } catch (Exception ignored) { }
        cm.registerTorchCallback(new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(String cam, boolean enabled) {
                if (!cam.equals(id)) return;
                known = true;
                boolean changed = on != enabled;
                on = enabled;
                if (changed) changed();
            }
        }, H);
    }

    static boolean dimmable(Context c) { init(c); return maxLevel > 1; }

    static void toggle(Context c) {
        init(c);
        if (known) set(c, !on);
        else H.postDelayed(() -> set(c, !on), 250);   // just started: Android is about to say whether it's on
    }

    static void set(Context c, boolean want) {
        init(c);
        if (id == null) {
            Toast.makeText(app, "No flashlight found on this phone", Toast.LENGTH_SHORT).show();
            return;
        }
        Store s = new Store(app);
        try {
            int pct = s.p.getInt("torch_bright", 100);
            if (want && maxLevel > 1 && Build.VERSION.SDK_INT >= 33) {
                cm.turnOnTorchWithStrengthLevel(id, Math.max(1, Math.round(maxLevel * pct / 100f)));
            } else {
                cm.setTorchMode(id, want);
            }
        } catch (Exception e) {
            // In use by the camera, or Honor blocks it on a low battery.
            Toast.makeText(app, "The phone won't allow the flashlight right now", Toast.LENGTH_SHORT).show();
        }
    }

    private static void changed() {
        H.removeCallbacks(autoOff);
        if (lock != null && lock.isHeld()) lock.release();
        int min = new Store(app).p.getInt("torch_off_min", 0);
        if (on && min > 0) {
            // Keep the processor awake so the timer still runs with the screen off.
            lock = app.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "enigma:torch");
            lock.setReferenceCounted(false);
            lock.acquire(min * 60_000L + 10_000);
            H.postDelayed(autoOff, min * 60_000L);
        }
        AppWidgetManager m = AppWidgetManager.getInstance(app);
        int[] ids = m.getAppWidgetIds(new ComponentName(app, FlashWidget.class));
        if (ids != null && ids.length > 0) FlashWidget.draw(app, m, ids);
        try {
            TileService.requestListeningState(app, new ComponentName(app, FlashTile.class));
        } catch (RuntimeException ignored) { }
        if (EdgeService.instance != null && EdgeService.instance.buttons != null) EdgeService.instance.buttons.updateNotification();
        if (EdgeService.instance != null) EdgeService.instance.torchChanged();
    }
}
