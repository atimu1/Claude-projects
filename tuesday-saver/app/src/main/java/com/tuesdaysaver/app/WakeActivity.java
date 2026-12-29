package com.tuesdaysaver.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** For a spare phone with no PIN: turns the screen on and swipes the lock screen away, then lets the run start. */
public class WakeActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getSystemService(KeyguardManager.class).requestDismissKeyguard(this, null);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Saver s = Saver.on;
            if (s != null) s.maybe(false);
            finish();
        }, 3000);
    }
}
