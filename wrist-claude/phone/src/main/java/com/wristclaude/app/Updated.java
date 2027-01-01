package com.wristclaude.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs once after this update: switches "Hey Claude" off on the watch, as asked. Later updates leave the switch alone. */
public class Updated extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) { if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) quiet(c); }

    static void quiet(Context c) {
        Look l = new Look(c);
        if (l.flag("quiet_jan27", false)) return;
        l.set("quiet_jan27", true);
        Watch.setWake(c, false);
    }
}
