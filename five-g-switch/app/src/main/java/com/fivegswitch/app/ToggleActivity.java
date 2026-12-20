package com.fivegswitch.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** No screen: switches 5G/4G and closes. Opened by the widget and the app shortcut. */
public class ToggleActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        new Thread(() -> {
            Net.State st = Net.state(this, 3000);
            String msg = st == Net.State.READY ? Net.toggle(this) : null;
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
