package com.blackhole.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** The Talk button on the Home screen widget and in the app. Works even when the floating button is off. */
public class TalkActivity extends Activity {
    private Talk talk;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String need = Talk.missing(this);
        if (need != null) {
            Toast.makeText(this, need, Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, MainActivity.class).putExtra("page", "setup"));
            finish();
            return;
        }
        if (BtnService.instance != null) {
            BtnService.instance.handsFree();
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        getWindow().setDecorFitsSystemWindows(false);
        talk = new Talk(this, true, () -> { finish(); overridePendingTransition(0, 0); });
        setContentView(talk);
        talk.post(talk::begin);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (talk != null) talk.finish(false);
    }
}
