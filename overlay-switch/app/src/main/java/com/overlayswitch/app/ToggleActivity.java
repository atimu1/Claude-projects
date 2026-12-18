package com.overlayswitch.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** No screen: flips overlays and closes. Opened by the widget, the notification and the app shortcut. */
public class ToggleActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        new Thread(() -> {
            Ovl.State st = Ovl.state(this, 3000);
            String msg = st == Ovl.State.READY ? Ovl.toggle(this) : null;
            runOnUiThread(() -> {
                if (msg != null) {
                    Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
                } else {
                    startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                finish();
                overridePendingTransition(0, 0);
            });
        }).start();
    }
}
