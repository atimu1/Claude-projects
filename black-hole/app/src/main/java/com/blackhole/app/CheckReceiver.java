package com.blackhole.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** PyroPhone taps this when you unlock the phone, so a stopped button comes back within seconds. It can only start a check. */
public class CheckReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        PendingResult r = goAsync();
        if (!Repair.start(c, r::finish)) r.finish();
    }
}
