package com.fivegswitch.app;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** Quick Settings tile: lit = 5G, dark = 4G only. Tap to switch. */
public class NetTile extends TileService {
    private volatile boolean busy;

    @Override
    public void onStartListening() {
        show();
        // Catch changes made elsewhere (Settings), at most every 15 seconds.
        if (!busy && System.currentTimeMillis() - Net.lastChecked(this) > 15000) {
            new Thread(() -> {
                if (Net.state(this, 1500) == Net.State.READY) Net.read(this, 0);
                new Handler(Looper.getMainLooper()).post(this::show);
            }).start();
        }
    }

    @Override
    public void onClick() {
        if (busy) return;
        busy = true;
        Tile t = getQsTile();
        if (t != null) {
            t.setState(Tile.STATE_UNAVAILABLE);
            if (Build.VERSION.SDK_INT >= 29) t.setSubtitle("Switching…");
            t.updateTile();
        }
        new Thread(() -> {
            Net.State st = Net.state(this, 3000);
            String msg = st == Net.State.READY ? Net.toggle(this) : null;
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
        if (t == null || busy) return;
        String mode = Net.mode(this);
        boolean on = "5g".equals(mode);
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(mode.isEmpty() ? "5G / 4G" : on ? "5G" : "4G only");
        if (Build.VERSION.SDK_INT >= 29) {
            t.setSubtitle(mode.isEmpty() ? "Tap to set up"
                    : on ? (Net.blocked(this) ? "Blocked elsewhere" : "Tap for 4G") : "Tap for 5G");
        }
        t.updateTile();
    }
}
