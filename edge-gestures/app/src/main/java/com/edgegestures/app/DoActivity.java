package com.edgegestures.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** An invisible screen that does one thing and closes: the flashlight shortcut, or a held power button (assistant). */
public class DoActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
        if (Intent.ACTION_ASSIST.equals(getIntent().getAction())) {
            String code = new Store(this).btn("PH", true);
            if ("flash".equals(code)) Torch.toggle(this);
            else if (EdgeService.instance == null) Toast.makeText(this, "Turn on " + Store.name(this) + " in Accessibility settings first", Toast.LENGTH_LONG).show();
            else if (code.isEmpty()) Toast.makeText(this, "Nothing set for Hold power yet", Toast.LENGTH_SHORT).show();
            else EdgeService.instance.buttons.fire("PH", true);
        } else {
            Torch.toggle(this);
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
