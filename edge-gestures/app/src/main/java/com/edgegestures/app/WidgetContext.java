package com.edgegestures.app;

import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.widget.Toast;

/**
 * The context hosted widgets run in inside a panel. A widget tap goes through startIntentSender;
 * from an accessibility service that can fail where a launcher's wouldn't, so if it does we send
 * the widget's action directly instead, and say so if even that fails.
 */
final class WidgetContext extends ContextThemeWrapper {
    WidgetContext(Context base) { super(base, android.R.style.Theme_DeviceDefault); }

    @Override
    public void startIntentSender(IntentSender is, Intent fillIn, int mask, int values, int extra, Bundle options)
            throws IntentSender.SendIntentException {
        try {
            super.startIntentSender(is, fillIn, mask, values, extra, options);
        } catch (Exception first) {
            try {
                Intent f = fillIn != null ? new Intent(fillIn) : new Intent();
                f.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                is.sendIntent(getApplicationContext(), 0, f, null, null);
            } catch (Exception second) {
                Toast.makeText(getApplicationContext(), "That widget's tap was refused: " + second.getClass().getSimpleName(),
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void startIntentSender(IntentSender is, Intent fillIn, int mask, int values, int extra)
            throws IntentSender.SendIntentException {
        startIntentSender(is, fillIn, mask, values, extra, null);
    }
}
