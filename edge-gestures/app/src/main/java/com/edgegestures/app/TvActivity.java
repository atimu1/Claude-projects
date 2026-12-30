package com.edgegestures.app;

import android.app.Activity;
import android.os.Bundle;

/** The "Living room TV" icon: an invisible screen that presses the TV's power button and closes. */
public class TvActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
        if (b == null) Tv.toggle(this);
        finish();
        overridePendingTransition(0, 0);
    }
}
