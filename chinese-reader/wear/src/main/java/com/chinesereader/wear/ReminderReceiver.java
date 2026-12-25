package com.chinesereader.wear;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarm went off: show the next word and set the following alarm. */
public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Reminders.fire(c);
        Reminders.schedule(c);
    }
}
