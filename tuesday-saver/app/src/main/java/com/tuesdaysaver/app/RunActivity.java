package com.tuesdaysaver.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** The Home Screen shortcut and the widget's button: starts a run, or opens the app if it isn't set up. */
public class RunActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Saver s = Saver.on;
        if (s != null) s.go();
        else startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
