package com.wristclaude.app;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

/** The Home Screen shortcut: flips "Hey Claude" on the watch. */
public class FlipActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        boolean on = !Watch.wake(this);
        Watch.setWake(this, on);
        Toast.makeText(this, "\"Hey Claude\" " + (on ? "on" : "off"), Toast.LENGTH_SHORT).show();
        finish();
    }
}
