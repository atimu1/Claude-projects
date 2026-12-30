package com.tuesdaysaver.app;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** You answered from the notification. */
public class Pick extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String id = i.getStringExtra("id"), pick = i.getStringExtra("pick");
        boolean far = i.getBooleanExtra("far", false);
        if (id == null || pick == null) return;
        PendingResult r = goAsync();
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                if (send(app, id, pick, far)) app.getSystemService(NotificationManager.class).cancel("choice", i.getIntExtra("note", 0));
                else Notify.problem(app, "Your pick (" + pick + ") didn't reach the spare phone. Try again from the Choices tab.", true);
            } finally { r.finish(); }
        }).start();
    }

    /** Off the main thread for far. Saves the answer where the question came from, and goes back for that perk. */
    static boolean send(Context c, String id, String pick, boolean far) {
        if (far) return Link.pick(c, id, pick);
        boolean again = new Store(c).pick(id, pick);
        Saver s = Saver.on;
        if (again && s != null) s.answered();
        TuesdayWidget.redraw(c);
        return true;
    }
}
