package com.fanswitch.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** No screen: flips one fan and closes. Opened by the Home Screen shortcuts. */
public class ToggleActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent().getStringExtra("id");
        Sensi.Fan fan = null;
        for (Sensi.Fan f : Fans.list(this)) if (f.id.equals(id)) fan = f;
        if (fan == null || !Fans.signedIn(this)) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else {
            boolean on = !fan.on;
            if (Fans.mark(this, Fans.one(id), on).isEmpty()) {
                Toast.makeText(getApplicationContext(), fan.name + ": still switching…", Toast.LENGTH_SHORT).show();
            } else {
                Buzz.spin(this, on);
                FanJob.start(this, id, on);
                Toast.makeText(getApplicationContext(), fan.name + (on ? ": turning fan on" : ": turning fan off"), Toast.LENGTH_SHORT).show();
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
