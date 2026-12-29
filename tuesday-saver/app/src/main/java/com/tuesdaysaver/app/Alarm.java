package com.tuesdaysaver.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Tuesday morning. */
public class Alarm extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Saver.plan(c);
        Saver s = Saver.on;
        if (s != null) s.maybe(true);
        TuesdayWidget.redraw(c);
    }
}
