package com.edgegestures.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * An invisible screen that opens an app and closes at once. Android only lets the app on screen
 * bring an already-running app back to the front, so the panel and gestures open apps through this.
 */
public class LaunchActivity extends Activity {
    private boolean done;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (done) { finish(); return; }
        done = true;
        String pkg = getIntent().getStringExtra("pkg");
        if (pkg != null) {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                try {
                    startActivity(i);
                } catch (RuntimeException ignored) { }
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
