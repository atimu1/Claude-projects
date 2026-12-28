package com.updateall.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

import java.util.concurrent.BlockingQueue;

/** Widget taps, answers from Android's installer, and "this app was just updated". */
public class Receiver extends BroadcastReceiver {
    static final String INSTALL_STATUS = "com.updateall.app.INSTALL_STATUS";
    static final String RUN = "com.updateall.app.RUN";

    @Override
    public void onReceive(Context c, Intent i) {
        String act = i.getAction();
        if (INSTALL_STATUS.equals(act)) {
            BlockingQueue<Intent> q = Engine.answers.get(i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1));
            if (q != null) q.add(i);
        } else if (RUN.equals(act)) {
            if (!Engine.running()) UpdateJob.now(c);
        } else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(act)) {
            UpdateJob.schedule(c);
            UpdateWidget.updateAll(c);
        }
    }
}
