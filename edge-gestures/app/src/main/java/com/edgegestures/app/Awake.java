package com.edgegestures.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;
import android.view.View;

/** Battery: lets a view stop animating while the screen is off (or only the always-on clock shows), and start again after. */
final class Awake extends BroadcastReceiver {
    private final View v;
    private boolean listening;
    boolean on = true;

    Awake(View v) { this.v = v; }

    /** Call from onAttachedToWindow. */
    void start() {
        if (listening) return;
        PowerManager pm = v.getContext().getSystemService(PowerManager.class);
        on = pm == null || pm.isInteractive();
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        v.getContext().registerReceiver(this, f);
        listening = true;
    }

    /** Call from onDetachedFromWindow. */
    void stop() {
        if (!listening) return;
        listening = false;
        try { v.getContext().unregisterReceiver(this); } catch (RuntimeException ignored) { }
    }

    @Override public void onReceive(Context c, Intent i) {
        on = Intent.ACTION_SCREEN_ON.equals(i.getAction());
        if (on) v.invalidate();
    }
}
