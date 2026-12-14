package com.staypayout.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

/**
 * Home-screen widget. Widgets can't hold text fields, so tapping the rate or the
 * pencil chip opens a small edit popup over the home screen; -/+ nudge the rate by $1
 * and the chips set 7, 14 or 30 nights. Tapping the payout opens the app.
 */
public class PayoutWidget extends AppWidgetProvider {
    static final String ACTION_RATE = "com.staypayout.app.RATE";
    static final String ACTION_NIGHTS = "com.staypayout.app.NIGHTS";
    static final String EXTRA_DELTA = "delta";
    static final String EXTRA_NIGHTS = "nights";

    static final int[] WIDGET_NIGHTS = {7, 14, 30};
    private static final int[] CHIP_IDS = {R.id.n7, R.id.n14, R.id.n30};

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        m.updateAppWidget(ids, build(c));
    }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        SharedPreferences p = Calc.prefs(c);
        if (ACTION_RATE.equals(a)) {
            float r = Math.max(0f, Calc.rate(p) + i.getFloatExtra(EXTRA_DELTA, 0f));
            p.edit().putFloat("rate", r).apply();
            updateAll(c);
        } else if (ACTION_NIGHTS.equals(a)) {
            p.edit().putInt("nights", i.getIntExtra(EXTRA_NIGHTS, 30)).apply();
            updateAll(c);
        }
    }

    /** Redraw every placed copy of the widget. Safe to call when none exist. */
    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, PayoutWidget.class));
        if (ids != null && ids.length > 0) m.updateAppWidget(ids, build(c));
    }

    static RemoteViews build(Context c) {
        SharedPreferences p = Calc.prefs(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_payout);
        int n = Calc.nights(p);

        int bg = Look.bg(p);
        int ink = Look.ink(bg);
        int mute = Look.mute(bg);
        int accIdx = Look.accentIdx(p);
        int acc = Look.accentOn(Look.accent(p), bg);
        int onAcc = Look.onAccent(Look.accent(p));
        int chipOff = Look.chipOffRes(bg);

        // Background: white shape at the chosen corner radius, tinted and faded.
        v.setImageViewResource(R.id.w_bg, Look.BG_RES[Look.radiusIdx(p)]);
        v.setInt(R.id.w_bg, "setColorFilter", bg);
        v.setInt(R.id.w_bg, "setImageAlpha", Math.round(Look.opacity(p) * 2.55f));

        v.setTextViewText(R.id.w_net, Calc.money(Calc.net(p)));
        v.setTextColor(R.id.w_net, acc);
        v.setTextColor(R.id.w_label, mute);
        v.setTextViewText(R.id.w_detail, n + (n == 1 ? " night" : " nights")
                + " · after " + Calc.plain(Calc.fee(p)) + "% fee");
        v.setTextColor(R.id.w_detail, mute);
        v.setTextViewText(R.id.w_fee, "Airbnb fee −" + Calc.money(Calc.feeAmount(p)));
        v.setTextColor(R.id.w_fee, mute);

        v.setTextViewText(R.id.w_rate, "$" + Calc.plain(Calc.rate(p)) + "/night ✎");
        for (int id : new int[]{R.id.r_minus, R.id.w_rate, R.id.r_plus}) {
            v.setInt(id, "setBackgroundResource", chipOff);
            v.setTextColor(id, ink);
        }
        rateButton(c, v, R.id.r_minus, -1f, 1);
        rateButton(c, v, R.id.r_plus, 1f, 2);
        v.setOnClickPendingIntent(R.id.w_rate, editor(c, "rate", 20));

        boolean custom = true;
        for (int k = 0; k < CHIP_IDS.length; k++) {
            int nights = WIDGET_NIGHTS[k];
            boolean on = nights == n;
            if (on) custom = false;
            chip(v, CHIP_IDS[k], on, accIdx, chipOff, ink, onAcc);
            Intent i = new Intent(c, PayoutWidget.class)
                    .setAction(ACTION_NIGHTS)
                    .putExtra(EXTRA_NIGHTS, nights);
            v.setOnClickPendingIntent(CHIP_IDS[k], PendingIntent.getBroadcast(c, 10 + k, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        v.setTextViewText(R.id.nx, custom ? n + " ✎" : "✎");
        chip(v, R.id.nx, custom, accIdx, chipOff, ink, onAcc);
        v.setOnClickPendingIntent(R.id.nx, editor(c, "nights", 21));

        PendingIntent open = PendingIntent.getActivity(c, 100, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_top, open);
        return v;
    }

    private static void chip(RemoteViews v, int id, boolean on, int accIdx, int chipOff, int ink, int onAcc) {
        v.setInt(id, "setBackgroundResource", on ? Look.CHIP_ON[accIdx] : chipOff);
        v.setTextColor(id, on ? onAcc : ink);
    }

    private static PendingIntent editor(Context c, String focus, int code) {
        Intent i = new Intent(c, EditActivity.class)
                .putExtra(EditActivity.EXTRA_FOCUS, focus)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return PendingIntent.getActivity(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void rateButton(Context c, RemoteViews v, int id, float delta, int code) {
        Intent i = new Intent(c, PayoutWidget.class)
                .setAction(ACTION_RATE)
                .putExtra(EXTRA_DELTA, delta);
        v.setOnClickPendingIntent(id, PendingIntent.getBroadcast(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }
}
