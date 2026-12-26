package com.staypayout.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Home-screen widget built from sections you choose and order on the Widget tab:
 * the payout calculator, upcoming check-ins/check-outs, and vacancies. Urgent rows
 * flash; check-in/out rows have a check button to mark them done.
 */
public class PayoutWidget extends AppWidgetProvider {
    static final String ACTION_RATE = "com.staypayout.app.RATE";
    static final String ACTION_NIGHTS = "com.staypayout.app.NIGHTS";
    static final String ACTION_SET_RATE = "com.staypayout.app.SET_RATE";
    static final String ACTION_DONE = "com.staypayout.app.DONE";
    static final String EXTRA_DELTA = "delta";
    static final String EXTRA_NIGHTS = "nights";
    static final String EXTRA_RATE = "rate";
    static final String EXTRA_KEY = "key";
    static final String ACTION_EDIT = "com.staypayout.app.EDIT";
    static final String EXTRA_FOCUS = "focus";

    // ---- Sections ----
    static final String CALC = "calc", STAYS = "stays", VAC = "vac", ROOMS = "rooms";
    static final String[] ALL = {ROOMS, CALC, STAYS, VAC};

    static String title(String id) {
        switch (id) {
            case STAYS: return "Check-ins & check-outs";
            case VAC: return "Vacancies";
            case ROOMS: return "Rooms (your updates)";
            default: return "Payout calculator";
        }
    }

    static List<String> order(SharedPreferences p) {
        List<String> out = new ArrayList<>();
        for (String s : p.getString("secOrder", "rooms,calc,stays,vac").split(",")) {
            if (Arrays.asList(ALL).contains(s) && !out.contains(s)) out.add(s);
        }
        for (String s : ALL) if (!out.contains(s)) out.add(s);
        return out;
    }

    static void saveOrder(SharedPreferences p, List<String> order) {
        p.edit().putString("secOrder", String.join(",", order)).apply();
    }

    static boolean shown(SharedPreferences p, String id) { return p.getBoolean("sec_" + id, true); }
    static void setShown(SharedPreferences p, String id, boolean on) { p.edit().putBoolean("sec_" + id, on).apply(); }
    static int maxRows(SharedPreferences p) { return Math.max(1, Math.min(8, p.getInt("maxRows", 3))); }

    private static final int[] RATE_IDS = {R.id.q0, R.id.q1, R.id.q2, R.id.q3, R.id.q4, R.id.q5};

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        SyncJob.schedule(c);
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
            Rates.use(c, r);
            updateAll(c);
        } else if (ACTION_SET_RATE.equals(a)) {
            float r = i.getFloatExtra(EXTRA_RATE, Calc.rate(p));
            p.edit().putFloat("rate", r).apply();
            Rates.use(c, r);
            updateAll(c);
        } else if (ACTION_NIGHTS.equals(a)) {
            p.edit().putInt("nights", i.getIntExtra(EXTRA_NIGHTS, 30)).apply();
            updateAll(c);
        } else if (ACTION_EDIT.equals(a)) {
            OverlayEditor.show(c, i.getStringExtra(EXTRA_FOCUS));
        } else if (ACTION_DONE.equals(a)) {
            String key = i.getStringExtra(EXTRA_KEY);
            if (key != null) Cal.setDone(p, key, true);
            updateAll(c);
        }
    }

    /** Redraw every placed copy of the widget. Safe to call when none exist. */
    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, PayoutWidget.class));
        if (ids != null && ids.length > 0) m.updateAppWidget(ids, build(c));
    }

    /** Colours used while building, from the widget's own look settings. */
    static final class Theme {
        final int bg, ink, mute, acc, rawAcc, onAcc, accIdx, chipOff, row;
        Theme(SharedPreferences p) {
            bg = Look.bg(p);
            ink = Look.ink(bg);
            mute = Look.mute(bg);
            accIdx = Look.accentIdx(p);
            acc = Look.accentOn(Look.accent(p), bg);
            rawAcc = Look.accent(p);
            onAcc = Look.onAccent(rawAcc);
            chipOff = Look.chipOffRes(bg);
            row = Look.dark(bg) ? R.drawable.row_d : R.drawable.row_l;
        }
    }

    static RemoteViews build(Context c) {
        SharedPreferences p = Calc.prefs(c);
        Theme t = new Theme(p);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_root);
        v.setImageViewResource(R.id.w_bg, Look.BG_RES[Look.radiusIdx(p)]);
        v.setInt(R.id.w_bg, "setColorFilter", t.bg);
        v.setInt(R.id.w_bg, "setImageAlpha", Math.round(Look.opacity(p) * 2.55f));
        v.removeAllViews(R.id.w_stack);
        // Mic: white icon on a circle in the widget's accent colour.
        v.setInt(R.id.w_mic, "setColorFilter", Look.onAccent(t.rawAcc));
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            v.setColorStateList(R.id.w_mic, "setBackgroundTintList",
                    android.content.res.ColorStateList.valueOf(t.rawAcc));
        }
        v.setOnClickPendingIntent(R.id.w_mic, PendingIntent.getActivity(c, 600,
                new Intent(c, RecordActivity.class).putExtra(RecordActivity.EXTRA_AUTO, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        boolean any = false;
        for (String s : order(p)) {
            if (!shown(p, s)) continue;
            any = true;
            switch (s) {
                case CALC: v.addView(R.id.w_stack, calc(c, p, t)); break;
                case STAYS: v.addView(R.id.w_stack, stays(c, p, t)); break;
                case VAC: v.addView(R.id.w_stack, vacancies(c, p, t)); break;
                case ROOMS: v.addView(R.id.w_stack, rooms(c, p, t)); break;
                default: break;
            }
        }
        if (!any) v.addView(R.id.w_stack, calc(c, p, t));
        return v;
    }

    // ---- Calculator section ----

    private static RemoteViews calc(Context c, SharedPreferences p, Theme t) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_calc);
        int n = Calc.nights(p);

        v.setTextViewText(R.id.w_net, Calc.money(Calc.net(p)));
        v.setTextColor(R.id.w_net, t.acc);
        v.setTextColor(R.id.w_label, t.mute);
        v.setTextViewText(R.id.w_detail, n + (n == 1 ? " night ✎" : " nights ✎")
                + " · after " + Calc.plain(Calc.fee(p)) + "% fee");
        v.setTextColor(R.id.w_detail, t.mute);
        v.setTextViewText(R.id.w_fee, "Airbnb fee −" + Calc.money(Calc.feeAmount(p)));
        v.setTextColor(R.id.w_fee, t.mute);

        v.setTextViewText(R.id.w_rate, "$" + Calc.plain(Calc.rate(p)) + "/night ✎");
        for (int id : new int[]{R.id.r_minus, R.id.w_rate, R.id.r_plus}) {
            v.setInt(id, "setBackgroundResource", t.chipOff);
            v.setTextColor(id, t.ink);
        }
        rateButton(c, v, R.id.r_minus, -1f, 1);
        rateButton(c, v, R.id.r_plus, 1f, 2);
        v.setOnClickPendingIntent(R.id.w_rate, editor(c, "rate", 20));

        float[] rates = Rates.slots(c);
        float cur = Calc.rate(p);
        for (int k = 0; k < RATE_IDS.length; k++) {
            int id = RATE_IDS[k];
            if (k >= rates.length || rates[k] <= 0) {
                v.setViewVisibility(id, View.INVISIBLE);
                continue;
            }
            v.setViewVisibility(id, View.VISIBLE);
            v.setTextViewText(id, "$" + Calc.plain(rates[k]));
            boolean on = rates[k] == cur;
            v.setInt(id, "setBackgroundResource", on ? Look.CHIP_ON[t.accIdx] : t.chipOff);
            if (android.os.Build.VERSION.SDK_INT >= 31) {   // exact slider color on Android 12+
                v.setColorStateList(id, "setBackgroundTintList",
                        on ? android.content.res.ColorStateList.valueOf(t.rawAcc) : null);
            }
            v.setTextColor(id, on ? t.onAcc : t.ink);
            Intent i = new Intent(c, PayoutWidget.class)
                    .setAction(ACTION_SET_RATE)
                    .putExtra(EXTRA_RATE, rates[k]);
            v.setOnClickPendingIntent(id, PendingIntent.getBroadcast(c, 30 + k, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        v.setOnClickPendingIntent(R.id.w_label, openApp(c, 0));
        v.setOnClickPendingIntent(R.id.w_net, openApp(c, 0));
        v.setOnClickPendingIntent(R.id.w_detail, editor(c, "nights", 21));
        return v;
    }

    // ---- Check-ins / check-outs section ----

    private static RemoteViews stays(Context c, SharedPreferences p, Theme t) {
        RemoteViews v = list(c, t, "Check-ins & check-outs", 2);
        if (Cal.listings(p).isEmpty()) {
            empty(v, t, "Add your Airbnb calendar on the app's Stays tab");
            return v;
        }
        int rows = 0;
        PendingIntent open = openApp(c, 2);
        for (Cal.Event e : Cal.upcoming(p, Cal.stayDays(p))) {
            if (Cal.isDone(p, e.key())) continue;
            if (rows >= maxRows(p)) break;
            String kind = e.checkIn ? Alerts.CHECKIN : Alerts.CHECKOUT;
            String text = Cal.day(e.date) + " · " + e.listingName;
            PendingIntent check = PendingIntent.getBroadcast(c, 2000 + (e.key().hashCode() & 0xFFFF),
                    new Intent(c, PayoutWidget.class).setAction(ACTION_DONE).putExtra(EXTRA_KEY, e.key()),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            long d = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), e.date);
            v.addView(R.id.l_rows, styled(c, p, t, kind, e.checkIn ? "IN" : "OUT", text,
                    Alerts.highlight(p, kind, d), open, check));
            rows++;
        }
        if (rows == 0) {
            int d = Cal.stayDays(p);
            empty(v, t, "Nothing in the next " + d + (d == 1 ? " day" : " days"));
        }
        return v;
    }

    // ---- Vacancies section ----

    private static RemoteViews vacancies(Context c, SharedPreferences p, Theme t) {
        RemoteViews v = list(c, t, "Vacancies", 3);
        if (Cal.listings(p).isEmpty()) {
            empty(v, t, "Add your Airbnb calendar on the app's Stays tab");
            return v;
        }
        int rows = 0;
        for (Cal.Vacancy vac : Cal.vacancies(p, Cal.vacDays(p))) {
            if (rows >= maxRows(p)) break;
            long d = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), vac.from);
            PendingIntent open = PendingIntent.getActivity(c, 3000 + rows,
                    OpenActivity.intent(c, vac.calendarUrl),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            v.addView(R.id.l_rows, styled(c, p, t, Alerts.AIRBNB_VAC, "VACANT", Cal.vacancyText(vac),
                    Alerts.highlight(p, Alerts.AIRBNB_VAC, d), open, null));
            rows++;
        }
        if (rows == 0) {
            int d = Cal.vacDays(p);
            empty(v, t, "All booked for the next " + d + (d == 1 ? " day" : " days"));
        }
        return v;
    }

    // ---- Rooms section (what you dictated) ----

    private static RemoteViews rooms(Context c, SharedPreferences p, Theme t) {
        RemoteViews v = list(c, t, "Rooms", 1);
        List<Rooms.Room> all = Rooms.sorted(p);
        boolean calm = Rooms.showCalm(p);
        PendingIntent open = openApp(c, 1);
        int rows = 0;
        for (Rooms.Room r : all) {
            if (rows >= maxRows(p)) break;
            String s = r.status == null ? "" : r.status;
            if (s.isEmpty()) continue;
            boolean urgent = Rooms.urgent(p, r);
            if (!calm && !urgent && (Rooms.LONG_TERM.equals(s) || Rooms.OCCUPIED.equals(s))) continue;
            v.addView(R.id.l_rows, styled(c, p, t, s, Rooms.tag(s), Rooms.widgetLine(r), urgent, open, null));
            rows++;
        }
        if (rows == 0) {
            empty(v, t, all.isEmpty() ? "Tap the mic and tell me about your rooms"
                    : "Nothing needs you right now · tap the mic to update");
        }
        return v;
    }

    // ---- One row in its alert style ----

    /** A list row drawn in this kind's colour and effect (when highlighted), else a plain row with a coloured tag. */
    static RemoteViews styled(Context c, SharedPreferences p, Theme t, String kind, String tag, String text,
                              boolean highlight, PendingIntent click, PendingIntent check) {
        int color = Alerts.color(p, kind);
        int eff = highlight ? Alerts.effect(p, kind) : Alerts.TAG;
        boolean exact = android.os.Build.VERSION.SDK_INT >= 31; // exact colours need Android 12+
        if (eff == Alerts.TAG || eff == Alerts.STEADY) {
            RemoteViews r = row(c, t, tag, fallbackTag(kind), text, check);
            if (eff == Alerts.STEADY) {
                int on = Look.onAccent(color);
                r.setInt(R.id.r_row, "setBackgroundResource", exact ? R.drawable.row_white : fallbackA(kind));
                if (exact) r.setColorStateList(R.id.r_row, "setBackgroundTintList",
                        android.content.res.ColorStateList.valueOf(color));
                r.setInt(R.id.r_tag, "setBackgroundResource", R.drawable.tag_glass);
                r.setTextColor(R.id.r_text, exact ? on : 0xFFFFFFFF);
                r.setTextColor(R.id.r_check, exact ? on : 0xFFFFFFFF);
            } else if (exact) {
                r.setInt(R.id.r_tag, "setBackgroundResource", R.drawable.tag_white);
                r.setColorStateList(R.id.r_tag, "setBackgroundTintList",
                        android.content.res.ColorStateList.valueOf(color));
                r.setTextColor(R.id.r_tag, Look.onAccent(color));
            }
            if (click != null) r.setOnClickPendingIntent(R.id.r_row, click);
            return r;
        }
        int layout = eff == Alerts.PULSE ? R.layout.widget_row_pulse
                : eff == Alerts.FAST ? R.layout.widget_row_fast : R.layout.widget_row_flash;
        RemoteViews r = flashRow(c, layout, tag, text, fallbackA(kind), fallbackB(kind), check);
        if (exact) {
            int second = Alerts.second(color, eff);
            int[][] ids = {
                    {R.id.r_a, R.id.r_text_a, R.id.r_check_a, color},
                    {R.id.r_b, R.id.r_text_b, R.id.r_check_b, second}
            };
            for (int[] x : ids) {
                r.setInt(x[0], "setBackgroundResource", R.drawable.row_white);
                r.setColorStateList(x[0], "setBackgroundTintList", android.content.res.ColorStateList.valueOf(x[3]));
                int on = Look.onAccent(x[3]);
                r.setTextColor(x[1], on);
                r.setTextColor(x[2], on);
            }
        }
        if (click != null) {
            r.setOnClickPendingIntent(R.id.r_a, click);
            r.setOnClickPendingIntent(R.id.r_b, click);
        }
        return r;
    }

    private static int fallbackTag(String k) {
        switch (k) {
            case Rooms.WAITING: return R.drawable.tag_wait;
            case Rooms.SHOWING: return R.drawable.tag_show;
            case Rooms.OCCUPIED: return R.drawable.tag_occ;
            case Rooms.LONG_TERM: return R.drawable.tag_long;
            case Alerts.CHECKIN: return R.drawable.tag_in;
            case Alerts.CHECKOUT: return R.drawable.tag_out;
            default: return R.drawable.tag_vac;
        }
    }

    private static int fallbackA(String k) {
        switch (k) {
            case Rooms.WAITING: return R.drawable.flash_wait_a;
            case Rooms.SHOWING: return R.drawable.pulse_show_a;
            case Rooms.OCCUPIED: return R.drawable.flash_out_a;
            case Rooms.LONG_TERM: return R.drawable.flash_long_a;
            case Alerts.CHECKIN: return R.drawable.flash_in_a;
            case Alerts.CHECKOUT: return R.drawable.flash_out_a;
            default: return R.drawable.flash_vac_a;
        }
    }

    private static int fallbackB(String k) {
        switch (k) {
            case Rooms.WAITING: return R.drawable.flash_wait_b;
            case Rooms.SHOWING: return R.drawable.pulse_show_b;
            case Rooms.OCCUPIED: return R.drawable.flash_out_b;
            case Rooms.LONG_TERM: return R.drawable.flash_long_b;
            case Alerts.CHECKIN: return R.drawable.flash_in_b;
            case Alerts.CHECKOUT: return R.drawable.flash_out_b;
            default: return R.drawable.flash_vac_b;
        }
    }

    // ---- Row builders ----

    private static RemoteViews list(Context c, Theme t, String head, int tab) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_list);
        v.setTextViewText(R.id.l_head, head);
        v.setTextColor(R.id.l_head, t.mute);
        v.setOnClickPendingIntent(R.id.l_head, openApp(c, tab));
        v.removeAllViews(R.id.l_rows);
        return v;
    }

    private static void empty(RemoteViews v, Theme t, String msg) {
        v.setViewVisibility(R.id.l_empty, View.VISIBLE);
        v.setTextViewText(R.id.l_empty, msg);
        v.setTextColor(R.id.l_empty, t.mute);
    }

    private static RemoteViews row(Context c, Theme t, String tag, int tagBg, String text, PendingIntent check) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.widget_row);
        r.setInt(R.id.r_row, "setBackgroundResource", t.row);
        r.setTextViewText(R.id.r_tag, tag);
        r.setInt(R.id.r_tag, "setBackgroundResource", tagBg);
        r.setTextViewText(R.id.r_text, text);
        r.setTextColor(R.id.r_text, t.ink);
        r.setTextColor(R.id.r_check, t.ink);
        if (check != null) r.setOnClickPendingIntent(R.id.r_check, check);
        else r.setViewVisibility(R.id.r_check, View.GONE);
        return r;
    }

    private static RemoteViews flashRow(Context c, String tag, String text, int bgA, int bgB, PendingIntent check) {
        return flashRow(c, R.layout.widget_row_flash, tag, text, bgA, bgB, check);
    }

    private static RemoteViews flashRow(Context c, int layout, String tag, String text, int bgA, int bgB, PendingIntent check) {
        RemoteViews r = new RemoteViews(c.getPackageName(), layout);
        int[][] ids = {
                {R.id.r_a, R.id.r_tag_a, R.id.r_text_a, R.id.r_check_a},
                {R.id.r_b, R.id.r_tag_b, R.id.r_text_b, R.id.r_check_b}
        };
        for (int k = 0; k < 2; k++) {
            r.setInt(ids[k][0], "setBackgroundResource", k == 0 ? bgA : bgB);
            r.setTextViewText(ids[k][1], tag);
            r.setInt(ids[k][1], "setBackgroundResource", R.drawable.tag_glass);
            r.setTextViewText(ids[k][2], text);
            r.setTextColor(ids[k][2], 0xFFFFFFFF);
            r.setTextColor(ids[k][3], 0xFFFFFFFF);
            if (check != null) r.setOnClickPendingIntent(ids[k][3], check);
            else r.setViewVisibility(ids[k][3], View.GONE);
        }
        return r;
    }

    // ---- Intents ----

    static PendingIntent openApp(Context c, int tab) {
        Intent i = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 100 + tab, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent editor(Context c, String focus, int code) {
        if (OverlayEditor.allowed(c)) {
            // Floating panel instead of a screen, so the phone's sidebar can stay open.
            Intent b = new Intent(c, PayoutWidget.class).setAction(ACTION_EDIT).putExtra(EXTRA_FOCUS, focus);
            return PendingIntent.getBroadcast(c, code, b,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }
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
