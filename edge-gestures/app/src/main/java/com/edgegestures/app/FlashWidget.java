package com.edgegestures.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home Screen widget: one tap turns the flashlight on or off. Also receives the notification's button. */
public class FlashWidget extends AppWidgetProvider {
    static final String ACTION_FLASH = "com.edgegestures.app.FLASH";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { draw(c, m, ids); }

    @Override
    public void onReceive(Context c, Intent i) {
        if (ACTION_FLASH.equals(i.getAction())) {
            Torch.toggle(c);
            return;
        }
        super.onReceive(c, i);
    }

    static PendingIntent toggle(Context c) {
        return PendingIntent.getBroadcast(c, 2, new Intent(c, FlashWidget.class).setAction(ACTION_FLASH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void draw(Context c, AppWidgetManager m, int[] ids) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setImageViewResource(R.id.icon, R.drawable.ic_flash);
        v.setTextViewText(R.id.label, Torch.on ? "Light ON" : "Light");
        v.setInt(R.id.root, "setBackgroundResource", Torch.on ? R.drawable.widget_on : R.drawable.widget_off);
        v.setOnClickPendingIntent(R.id.root, toggle(c));
        m.updateAppWidget(ids, v);
    }
}
