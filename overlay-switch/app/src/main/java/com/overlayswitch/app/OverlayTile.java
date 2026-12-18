package com.overlayswitch.app;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** Quick Settings tile: tap to turn overlays off, tap again to turn them back on. */
public class OverlayTile extends TileService {
    private volatile boolean busy;

    @Override
    public void onStartListening() { show(); }

    @Override
    public void onClick() {
        if (busy) return;
        busy = true;
        Tile t = getQsTile();
        if (t != null) {
            t.setState(Tile.STATE_UNAVAILABLE);
            if (Build.VERSION.SDK_INT >= 29) t.setSubtitle("Working…");
            t.updateTile();
        }
        new Thread(() -> {
            Ovl.State st = Ovl.state(this, 3000);
            String msg = st == Ovl.State.READY ? Ovl.toggle(this) : null;
            new Handler(Looper.getMainLooper()).post(() -> {
                busy = false;
                show();
                if (msg != null) {
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                } else {
                    openApp();
                }
            });
        }).start();
    }

    @SuppressWarnings("deprecation")
    private void openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(i);
        }
    }

    private void show() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean off = Ovl.isOff(this);
        // Tile lit = overlays are paused (the switch is "on").
        t.setState(off ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(off ? "Overlays off" : "Overlays");
        if (Build.VERSION.SDK_INT >= 29) {
            t.setSubtitle(off ? Ovl.pausedCount(this) + " paused · tap to restore" : "On · tap to pause");
        }
        t.updateTile();
    }
}
