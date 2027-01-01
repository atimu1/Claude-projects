package com.fanswitch.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

/** Home Screen card: one row and one switch per thermostat. The fan icon spins while its fan is on. */
public class FanWidget extends AppWidgetProvider {
    static final String FLIP = "com.fanswitch.app.FLIP", REFRESH = "com.fanswitch.app.REFRESH";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        WidgetJob.plan(c);
        redraw(c);
        if (Fans.signedIn(c)) FanJob.start(c, "", false);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (REFRESH.equals(i.getAction())) {
            FanJob.start(c, "", false);
        } else if (FLIP.equals(i.getAction())) {
            String id = i.getStringExtra("id");
            if (id == null) return;
            boolean on = i.getBooleanExtra("on", true);
            if (Fans.mark(c, Fans.one(id), on).isEmpty()) return;
            Buzz.spin(c, on);
            FanJob.start(c, id, on);
        } else {
            super.onReceive(c, i);
        }
    }

    static void redraw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, FanWidget.class));
        if (ids.length > 0) try { m.updateAppWidget(ids, build(c)); } catch (RuntimeException ignored) { }
    }

    private static RemoteViews build(Context c) {
        Look look = new Look(c);
        int bg = look.widgetBg(), accent = look.accent();
        boolean clear = look.widgetOpacity() < 40;
        int ink = clear ? 0xFFFFFFFF : Look.ink(bg), muted = clear ? 0xFFE6E9EC : Look.muted(bg);
        List<Sensi.Fan> fans = Fans.list(c);
        String problem = Fans.problem(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(R.id.w_bg, "setColorFilter", bg | 0xFF000000);
        v.setInt(R.id.w_bg, "setImageAlpha", Math.round(look.widgetOpacity() * 2.55f));
        v.setTextViewText(R.id.w_title, problem.isEmpty() ? c.getString(R.string.widget_name) : problem);
        v.setTextColor(R.id.w_title, ink);
        v.setTextColor(R.id.w_refresh, ink);
        v.setTextColor(R.id.w_empty, ink);
        v.setTextViewText(R.id.w_empty, !Fans.signedIn(c) ? "Tap to sign in to Sensi" : "No thermostats yet. Tap to open.");
        v.setViewVisibility(R.id.w_empty, fans.isEmpty() ? View.VISIBLE : View.GONE);
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(c, 1,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_title, open);
        v.setOnClickPendingIntent(R.id.w_empty, open);
        v.setOnClickPendingIntent(R.id.w_refresh, PendingIntent.getBroadcast(c, 2,
                new Intent(c, FanWidget.class).setAction(REFRESH), f | PendingIntent.FLAG_IMMUTABLE));

        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder()
                .setHasStableIds(true).setViewTypeCount(2);
        for (Sensi.Fan x : fans) {
            Boolean want = Fans.pending(c, x.id);
            boolean on = want != null ? want : x.on;
            RemoteViews r = new RemoteViews(c.getPackageName(), on ? R.layout.row_on : R.layout.row_off);
            r.setInt(R.id.r_bg, "setColorFilter", on ? accent : ink);
            r.setInt(R.id.r_bg, "setImageAlpha", on ? 60 : 26);
            if (on) r.setColorStateList(R.id.r_fan, "setIndeterminateTintList", ColorStateList.valueOf(accent));
            else r.setInt(R.id.r_fan, "setColorFilter", muted);
            r.setTextViewText(R.id.r_name, x.name);
            r.setTextColor(R.id.r_name, ink);
            r.setTextViewText(R.id.r_note, Fans.note(c, x));
            r.setTextColor(R.id.r_note, muted);
            r.setTextViewText(R.id.r_btn, want != null ? "…" : on ? "ON" : "OFF");
            r.setContentDescription(R.id.r_btn, x.name + " fan is " + (on ? "on" : "off") + ". Tap to turn " + (on ? "off" : "on"));
            r.setColorStateList(R.id.r_btn, "setBackgroundTintList",
                    ColorStateList.valueOf(on ? accent : Look.alpha(ink, 0.18f)));
            r.setTextColor(R.id.r_btn, on ? Look.ink(accent) : ink);
            // The whole row is the switch, so it's easy to hit.
            r.setOnClickFillInIntent(R.id.r_root, new Intent().putExtra("id", x.id).putExtra("on", !on));
            items.addItem(x.id.hashCode(), r);
        }
        v.setRemoteAdapter(R.id.w_list, items.build());
        v.setPendingIntentTemplate(R.id.w_list, PendingIntent.getBroadcast(c, 3,
                new Intent(c, FanWidget.class).setAction(FLIP), f | PendingIntent.FLAG_MUTABLE));
        return v;
    }
}
