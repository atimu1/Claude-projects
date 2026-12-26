package com.staypayout.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.List;

public class MainActivity extends Activity {
    static final String EXTRA_TAB = "tab";
    private RoomsPage roomsPage;
    private String lastOfferedClip;
    private AlertsPage alertsPage;

    private SharedPreferences p;
    private View root;
    private TextView[] tabs;
    private View[] pages;
    private int tab;
    private boolean loading;

    // Calculator
    private EditText rate, nights, fee, clean;
    private TextView net, detail;
    private TextView[] chips;
    private float lastRecorded;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Counts the rate as "used" once you stop typing for a moment. */
    private final Runnable recordRate = () -> {
        float r = Calc.rate(p);
        if (r > 0 && r != lastRecorded) {
            lastRecorded = r;
            Rates.use(this, r);
            refresh();
            PayoutWidget.updateAll(this);
        }
    };

    // Stays / vacancies
    private TextView syncStatus, vacStatus, syncNow;
    private LinearLayout stayList, listingList, vacList;
    private EditText stayDays, vacDays, vacFlash, newName, newUrl, maxRows;
    private boolean syncing;
    private String removeArmed;
    private String editingId; // listing whose edit boxes are open on the Stays tab

    // Widget + look
    private LinearLayout sectionList, accentRow, bgRow, radiusRow, appAccentRow, appBgRow;
    private FrameLayout previewBox;
    private SeekBar opacity, appOpacity;
    private TextView opacityVal, appOpacityVal;

    // Updates
    private TextView updateBar, versionText, checkUpdate;
    private boolean checkedThisOpen, busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        p = Calc.prefs(this);
        root = findViewById(R.id.root);

        // Tabs: 0 Calc, 1 Rooms, 2 Stays, 3 Vacant, 4 Widget
        tabs = new TextView[]{findViewById(R.id.tab_0), findViewById(R.id.tab_r), findViewById(R.id.tab_1),
                findViewById(R.id.tab_2), findViewById(R.id.tab_3)};
        pages = new View[]{findViewById(R.id.page_0), findViewById(R.id.page_r), findViewById(R.id.page_1),
                findViewById(R.id.page_2), findViewById(R.id.page_3)};
        roomsPage = new RoomsPage(this, p, findViewById(R.id.rooms_root));
        alertsPage = new AlertsPage(this, p, findViewById(R.id.alerts_root), () -> {
            updatePreview();
            roomsPage.render();
        });
        for (int i = 0; i < tabs.length; i++) {
            final int k = i;
            tabs[i].setOnClickListener(v -> showTab(k));
        }

        setupCalculator();
        setupStays();
        setupWidgetTab();
        setupLook();

        updateBar = findViewById(R.id.update_bar);
        versionText = findViewById(R.id.version_text);
        checkUpdate = findViewById(R.id.check_update);
        versionText.setText("Installed: version " + Updater.versionName(this)
                + " (build " + Updater.currentVersion(this) + ")");
        updateBar.setOnClickListener(v -> install());
        checkUpdate.setOnClickListener(v -> check(true));

        SyncJob.schedule(this);
        applyLook();
        showTab(getIntent().getIntExtra(EXTRA_TAB, 0));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The widget may have changed things while the app was away.
        loading = true;
        rate.setText(Calc.plain(Calc.rate(p)));
        nights.setText(String.valueOf(Calc.nights(p)));
        fee.setText(Calc.plain(Calc.fee(p)));
        clean.setText(Calc.plain(Calc.clean(p)));
        stayDays.setText(String.valueOf(Cal.stayDays(p)));
        vacDays.setText(String.valueOf(Cal.vacDays(p)));
        vacFlash.setText(String.valueOf(Cal.vacFlashDays(p)));
        maxRows.setText(String.valueOf(PayoutWidget.maxRows(p)));
        loading = false;
        lastRecorded = Calc.rate(p);
        refresh();
        renderCalendars();
        updatePreview();
        if (!checkedThisOpen) { checkedThisOpen = true; check(false); }
        roomsPage.render();
        Notifier.check(this, false);
        TextView ov = findViewById(R.id.overlay_perm);
        ov.setText(OverlayEditor.allowed(this)
                ? "Widget editing floats over the sidebar ✓ (tap to try it)"
                : "Edit from the widget without leaving the sidebar (allow \"display over other apps\")");
        PayoutWidget.updateAll(this); // so the widget's buttons use the floating editor if allowed
        if (!Cal.listings(p).isEmpty()
                && System.currentTimeMillis() - Cal.lastSync(p) > 10 * 60 * 1000L) sync();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Leaving mid-typing still counts the rate.
        handler.removeCallbacks(recordRate);
        recordRate.run();
    }

    private void showTab(int k) {
        tab = Math.max(0, Math.min(pages.length - 1, k));
        for (int i = 0; i < pages.length; i++) pages[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
        styleTabs();
        if (tab == 4) updatePreview();
        if (tab == 1) roomsPage.render();
    }

    // ================= Calculator =================

    private void setupCalculator() {
        rate = findViewById(R.id.rate);
        nights = findViewById(R.id.nights);
        fee = findViewById(R.id.fee);
        clean = findViewById(R.id.clean);
        net = findViewById(R.id.net);
        detail = findViewById(R.id.detail);
        chips = new TextView[]{
                findViewById(R.id.a0), findViewById(R.id.a1), findViewById(R.id.a2),
                findViewById(R.id.a3), findViewById(R.id.a4), findViewById(R.id.a5)
        };
        TextWatcher w = watcher(this::saveCalc);
        rate.addTextChangedListener(w);
        nights.addTextChangedListener(w);
        fee.addTextChangedListener(w);
        clean.addTextChangedListener(w);
        rate.addTextChangedListener(watcher(() -> {
            handler.removeCallbacks(recordRate);
            handler.postDelayed(recordRate, 1200);
        }));
        findViewById(R.id.reset_fee).setOnClickListener(v -> fee.setText(Calc.plain(Calc.DEFAULT_FEE)));

        View pin = findViewById(R.id.pin);
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (m.isRequestPinAppWidgetSupported()) {
            pin.setOnClickListener(v -> m.requestPinAppWidget(
                    new ComponentName(this, PayoutWidget.class), null, null));
        } else {
            pin.setVisibility(View.GONE);
        }
        TextView overlay = findViewById(R.id.overlay_perm);
        overlay.setOnClickListener(v -> {
            if (OverlayEditor.allowed(this)) {
                OverlayEditor.show(this, "rate"); // let you see it
                return;
            }
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException ignored) { }
        });
        View talk = findViewById(R.id.pin_talk);
        android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
        if (sm != null && sm.isRequestPinShortcutSupported()) {
            talk.setOnClickListener(v -> {
                Intent i = new Intent(this, RecordActivity.class).setAction(Intent.ACTION_VIEW)
                        .putExtra(RecordActivity.EXTRA_AUTO, true);
                android.content.pm.ShortcutInfo s = new android.content.pm.ShortcutInfo.Builder(this, "talk")
                        .setShortLabel("Talk rooms")
                        .setLongLabel("Tell Stay Payout about your rooms")
                        .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_launcher))
                        .setIntent(i)
                        .build();
                sm.requestPinShortcut(s, null);
            });
        } else {
            talk.setVisibility(View.GONE);
        }
    }

    private void saveCalc() {
        p.edit()
                .putFloat("rate", Calc.parse(rate.getText().toString(), 0))
                .putInt("nights", (int) Calc.parse(nights.getText().toString(), 0))
                .putFloat("fee", Math.min(100f, Calc.parse(fee.getText().toString(), 0)))
                .putFloat("clean", Calc.parse(clean.getText().toString(), 0))
                .apply();
        refresh();
        PayoutWidget.updateAll(this);
    }

    private void refresh() {
        int n = Calc.nights(p);
        net.setText(Calc.money(Calc.net(p)));
        detail.setText("Guest pays " + Calc.money(Calc.gross(p))
                + "  ·  Airbnb fee −" + Calc.money(Calc.feeAmount(p))
                + "\n" + n + (n == 1 ? " night" : " nights"));
        Ui.rateChips(chips, this, p, Calc.rate(p), picked -> rate.setText(Calc.plain(picked)));
    }

    // ================= Stays + vacancies =================

    private void setupStays() {
        syncStatus = findViewById(R.id.sync_status);
        vacStatus = findViewById(R.id.vac_status);
        syncNow = findViewById(R.id.sync_now);
        stayList = findViewById(R.id.stay_list);
        listingList = findViewById(R.id.listing_list);
        vacList = findViewById(R.id.vac_list);
        stayDays = findViewById(R.id.stay_days);
        vacDays = findViewById(R.id.vac_days);
        vacFlash = findViewById(R.id.vac_flash);
        newName = findViewById(R.id.new_name);
        newUrl = findViewById(R.id.new_url);

        syncNow.setOnClickListener(v -> sync());
        findViewById(R.id.link_custom_use).setOnClickListener(v -> {
            String f = ((EditText) findViewById(R.id.link_custom)).getText().toString().trim();
            if (!f.contains("{id}")) {
                ((TextView) findViewById(R.id.tester_note)).setText("Put {id} where the listing ID goes, e.g. airbnb://something/{id}");
                return;
            }
            Cal.setLinkPattern(p, f);
            renderCalendars();
            PayoutWidget.updateAll(this);
        });
        findViewById(R.id.open_browser).setOnClickListener(v -> { OpenActivity.setInBrowser(p, true); styleOpenIn(); });
        findViewById(R.id.open_app).setOnClickListener(v -> { OpenActivity.setInBrowser(p, false); styleOpenIn(); });
        stayDays.addTextChangedListener(watcher(() -> saveInt(stayDays, "stayDays", 0, 60)));
        vacDays.addTextChangedListener(watcher(() -> saveInt(vacDays, "vacDays", 0, 365)));
        vacFlash.addTextChangedListener(watcher(() -> saveInt(vacFlash, "vacFlashDays", 0, 365)));

        EditText bulk = findViewById(R.id.bulk);
        findViewById(R.id.bulk_paste).setOnClickListener(v -> {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                syncStatus.setText("Clipboard is empty");
                return;
            }
            CharSequence t = clip.getItemAt(0).coerceToText(this);
            String cur = bulk.getText().toString();
            bulk.setText(cur.isEmpty() ? t : cur + "\n" + t);
        });
        findViewById(R.id.bulk_add).setOnClickListener(v -> {
            int[] r = Cal.addMany(p, bulk.getText().toString());
            int n = r[0], linked = r[1];
            if (n == 0 && linked == 0) {
                syncStatus.setText("Nothing new found. Calendar links contain /ical/; calendar-page links need the listing's name before them.");
                return;
            }
            bulk.setText("");
            renderCalendars();
            String msg = "";
            if (n > 0) msg += "Added " + n + (n == 1 ? " calendar" : " calendars");
            if (linked > 0) msg += (msg.isEmpty() ? "" : " · ") + "Updated " + linked;
            syncStatus.setText(msg + " · tap a listing to edit it");
            PayoutWidget.updateAll(this);
            if (n > 0) sync();
        });

        findViewById(R.id.add_listing).setOnClickListener(v -> {
            String name = newName.getText().toString().trim();
            String url = newUrl.getText().toString().trim();
            if (url.startsWith("webcal://")) url = "https://" + url.substring(9);
            if (name.isEmpty() || !url.startsWith("http")) {
                syncStatus.setText("Enter a name and the calendar link (it starts with https://)");
                return;
            }
            Cal.addListing(p, name, url);
            newName.setText("");
            newUrl.setText("");
            renderCalendars();
            sync();
        });
    }

    private void saveInt(EditText f, String key, int min, int max) {
        int v = (int) Calc.parse(f.getText().toString(), -1);
        if (v < min) return;
        p.edit().putInt(key, Math.min(max, v)).apply();
        renderCalendars();
        updatePreview();
        PayoutWidget.updateAll(this);
    }

    private void sync() {
        if (syncing) return;
        syncing = true;
        syncNow.setText("Refreshing…");
        new Thread(() -> {
            try {
                Cal.sync(this);
            } catch (RuntimeException ignored) {
                // shown as a per-listing error instead
            }
            runOnUiThread(() -> {
                syncing = false;
                syncNow.setText("Refresh now");
                renderCalendars();
                updatePreview();
                PayoutWidget.updateAll(this);
            });
        }).start();
    }

    private void renderCalendars() {
        if (stayList == null) return;
        int bg = Look.appBg(p);
        int ink = Look.ink(bg), mute = Look.mute(bg);
        List<Cal.Listing> ls = Cal.listings(p);
        syncStatus.setText(ls.isEmpty() ? "Add an Airbnb calendar below to get started" : Cal.syncText(p));
        vacStatus.setText(ls.isEmpty() ? "Add an Airbnb calendar on the Stays tab" : Cal.syncText(p));

        // Upcoming check-ins / check-outs (next 30 days in the app)
        stayList.removeAllViews();
        if (!ls.isEmpty()) {
            List<Cal.Event> events = Cal.upcoming(p, 30);
            if (events.isEmpty()) stayList.addView(text("Nothing in the next 30 days", mute, 14));
            LocalDate today = LocalDate.now();
            for (Cal.Event e : events) {
                final boolean done = Cal.isDone(p, e.key());
                String sub = (e.checkIn ? "Check-in" : "Check-out")
                        + (e.b.code.isEmpty() ? "" : " · " + e.b.code)
                        + (e.b.phone.isEmpty() ? "" : " · phone …" + e.b.phone);
                int tagColor = e.checkIn ? 0xFF16A34A : 0xFFEA580C;
                View row = eventRow(e.checkIn ? "IN" : "OUT", tagColor,
                        Cal.day(e.date) + " · " + e.listingName, sub, done, ink, mute,
                        v -> {
                            Cal.setDone(p, e.key(), !done);
                            renderCalendars();
                            updatePreview();
                            PayoutWidget.updateAll(this);
                        });
                if (e.date.equals(today) && !done) {
                    row.setBackground(Ui.round(this, tagColor & 0x33FFFFFF, 12, tagColor));
                }
                stayList.addView(row);
            }
        }

        // Listings
        listingList.removeAllViews();
        if (ls.isEmpty()) listingList.addView(text("No calendars yet", mute, 14));
        for (Cal.Listing l : ls) {
            String sub = (l.error != null ? l.error + "\n" : "") + l.url
                    + "\n" + (Cal.calendarUrl(p, l) != null
                            ? "Calendar page: " + Cal.calendarUrl(p, l).replace("https://www.", "")
                            : "Tap the name to add its calendar page link");
            boolean armed = l.id.equals(removeArmed);
            LinearLayout row = (LinearLayout) eventRow(null, 0, l.name, sub, false, ink,
                    l.error != null ? 0xFFE11D48 : mute, null);
            row.getChildAt(0).setOnClickListener(v -> {
                editingId = l.id.equals(editingId) ? null : l.id;
                renderCalendars();
            });
            TextView sw = text(l.off ? "Off" : "On", l.off ? ink : Look.onAccent(Look.accentOn(Look.appAccent(p), bg)), 13);
            sw.setGravity(Gravity.CENTER);
            sw.setTypeface(null, Typeface.BOLD);
            sw.setBackground(Ui.round(this, l.off ? Look.chip(bg) : Look.accentOn(Look.appAccent(p), bg), 16, 0));
            LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 32));
            swl.setMarginStart(Ui.dp(this, 6));
            row.addView(sw, swl);
            sw.setOnClickListener(v -> {
                Cal.setOff(p, l.id, !l.off);
                renderCalendars();
                updatePreview();
                roomsPage.render();
                PayoutWidget.updateAll(this);
            });
            if (l.off) row.setAlpha(0.55f);
            TextView rm = text(armed ? "Tap again" : "Remove", armed ? 0xFFE11D48 : ink, 13);
            rm.setGravity(Gravity.CENTER);
            rm.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
            rm.setOnClickListener(v -> {
                if (l.id.equals(removeArmed)) {
                    Cal.removeListing(p, l.id);
                    removeArmed = null;
                    PayoutWidget.updateAll(this);
                } else {
                    removeArmed = l.id;
                }
                renderCalendars();
            });
            row.addView(rm, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
            listingList.addView(row);
            if (l.id.equals(editingId)) listingList.addView(editPanel(l, ink, mute));
        }

        renderTester();

        // Vacancies
        vacList.removeAllViews();
        if (!ls.isEmpty()) {
            int days = Cal.vacDays(p);
            List<Cal.Vacancy> vs = Cal.vacancies(p, days);
            if (vs.isEmpty()) vacList.addView(text("All booked for the next " + days + " days", mute, 14));
            LocalDate flashBy = LocalDate.now().plusDays(Cal.vacFlashDays(p));
            for (Cal.Vacancy v : vs) {
                String sub = (v.until == null ? "No booking after this yet"
                        : "Next booked night: " + Cal.day(v.until))
                        + (v.hasPage ? "\nTap to open its calendar"
                                : "\nTap opens all calendars · add this listing's page link on Stays");
                View row = eventRow("VACANT", 0xFFE11D48, (v.now ? "Now · " : Cal.day(v.from) + " · ")
                        + v.listingName, sub, false, ink, mute, null);
                if (!v.from.isAfter(flashBy)) row.setBackground(Ui.round(this, 0x33E11D48, 12, 0xFFE11D48));
                final String cal = v.calendarUrl;
                row.setOnClickListener(x -> openUrl(cal));
                final String lid = v.listingId;
                TextView offB = text("Turn off", ink, 12);
                offB.setGravity(Gravity.CENTER);
                offB.setBackground(Ui.round(this, Look.chip(bg), 14, 0));
                offB.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
                ((LinearLayout) row).addView(offB, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 30)));
                offB.setOnClickListener(x -> {
                    Cal.setOff(p, lid, true);
                    renderCalendars();
                    updatePreview();
                    roomsPage.render();
                    PayoutWidget.updateAll(this);
                    vacStatus.setText("Turned off " + v.listingName + " · switch it back on in the Stays tab");
                });
                vacList.addView(row);
            }
        }
    }

    /** Boxes under a listing to change its name and its calendar page link, with Save. */
    private View editPanel(Cal.Listing l, int ink, int mute) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 12);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(Ui.round(this, Look.field(Look.appBg(p)), 12, Look.line(Look.appBg(p))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 4);
        box.setLayoutParams(lp);

        box.addView(text("Name", mute, 13));
        EditText name = field(l.name, "Name", ink, mute);
        box.addView(name);
        TextView hint = text("Calendar page link or listing ID. In Chrome, open airbnb.com/multicalendar, "
                + "tap this listing, and copy the address.", mute, 13);
        hint.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(hint);
        EditText page = field(l.pageId == null ? "" : l.pageId, "https://www.airbnb.com/multicalendar/…", ink, mute);
        box.addView(page);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = text("Cancel", ink, 15);
        TextView save = text("Save", ink, 15);
        for (TextView b : new TextView[]{cancel, save}) {
            b.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
            bl.topMargin = Ui.dp(this, 12);
            if (b == save) bl.setMarginStart(Ui.dp(this, 8));
            buttons.addView(b, bl);
        }
        int acc = Look.accentOn(Look.appAccent(p), Look.appBg(p));
        cancel.setBackground(Ui.round(this, Look.chip(Look.appBg(p)), 23, 0));
        save.setBackground(Ui.round(this, acc, 23, 0));
        save.setTextColor(Look.onAccent(acc));
        save.setTypeface(null, Typeface.BOLD);
        box.addView(buttons);

        cancel.setOnClickListener(v -> { editingId = null; renderCalendars(); });
        save.setOnClickListener(v -> {
            String typed = page.getText().toString().trim();
            String pid = typed.isEmpty() ? "" : Cal.extractId(typed);
            if (pid == null) {
                hint.setText("Couldn't find a listing ID in that. Paste the whole airbnb.com/multicalendar/… address or just the number.");
                hint.setTextColor(0xFFE11D48);
                return;
            }
            Cal.editListing(p, l.id, name.getText().toString().trim(), pid);
            editingId = null;
            renderCalendars();
            updatePreview();
            PayoutWidget.updateAll(this);
            syncStatus.setText("Saved " + name.getText().toString().trim());
        });
        return box;
    }

    private EditText field(String value, String hint, int ink, int mute) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine();
        e.setTextColor(ink);
        e.setHintTextColor(mute);
        e.setTextSize(16);
        return e;
    }

    /** Edit a listing's name and the link to its own Airbnb calendar page. */
    private void rename(Cal.Listing l) {
        int pad = Ui.dp(this, 20);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        EditText name = new EditText(this);
        name.setText(l.name);
        name.setSingleLine();
        name.setHint("Name");
        TextView hint = new TextView(this);
        hint.setText("Calendar page link or listing ID. In Chrome, open airbnb.com/multicalendar, tap this listing, and copy the address.");
        hint.setTextSize(13);
        hint.setPadding(0, Ui.dp(this, 14), 0, 0);
        EditText page = new EditText(this);
        page.setText(l.pageId == null ? "" : l.pageId);
        page.setSingleLine();
        page.setHint("https://www.airbnb.com/multicalendar/…");
        box.addView(name);
        box.addView(hint);
        box.addView(page);
        new AlertDialog.Builder(this)
                .setTitle("Edit listing")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String typed = page.getText().toString().trim();
                    String pid = typed.isEmpty() ? "" : Cal.extractId(typed);
                    if (pid == null) {
                        syncStatus.setText("Couldn't find a listing ID in that link");
                        pid = l.pageId;
                    }
                    Cal.editListing(p, l.id, name.getText().toString().trim(), pid);
                    renderCalendars();
                    updatePreview();
                    PayoutWidget.updateAll(this);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Rows of candidate link formats for the first listing, each with Try and Use. */
    private void renderTester() {
        LinearLayout box = findViewById(R.id.link_tester);
        box.removeAllViews();
        int bg = Look.appBg(p);
        int ink = Look.ink(bg), mute = Look.mute(bg);
        Cal.Listing sample = null;
        String id = null;
        for (Cal.Listing l : Cal.listings(p)) {
            id = Cal.listingId(l);
            if (id != null) { sample = l; break; }
        }
        if (sample == null) {
            box.addView(text(Cal.listings(p).isEmpty() ? "Add a calendar on the Stays tab first"
                    : "Tap a listing on the Stays tab and add its calendar page link first", mute, 14));
            return;
        }
        box.addView(text("Testing with " + sample.name + " (ID " + id + ")", ink, 14));
        String current = Cal.linkPattern(p);
        for (String pattern : Cal.LINK_CANDIDATES) {
            final String url = pattern.replace("{id}", id);
            boolean chosen = pattern.equals(current);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(this, 8);
            row.setPadding(pad + 4, pad, pad, pad);
            int acc = Look.accentOn(Look.appAccent(p), bg);
            row.setBackground(Ui.round(this, Look.chip(bg), 12, chosen ? acc : 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 6);
            TextView t = text((chosen ? "✓ " : "") + pattern.replace("https://www.", ""), chosen ? ink : mute, 12);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView tryB = text("Try", ink, 14);
            TextView useB = text("Use", ink, 14);
            for (TextView btn : new TextView[]{tryB, useB}) {
                btn.setGravity(Gravity.CENTER);
                btn.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
                bl.setMarginStart(Ui.dp(this, 6));
                row.addView(btn, bl);
            }
            Ui.chip(tryB, this, p, false);
            Ui.chip(useB, this, p, chosen);
            tryB.setOnClickListener(v -> startActivity(
                    OpenActivity.intent(this, url).putExtra(OpenActivity.EXTRA_APP, true)));
            useB.setOnClickListener(v -> {
                Cal.setLinkPattern(p, pattern);
                OpenActivity.setInBrowser(p, false);
                renderCalendars();
                styleOpenIn();
                PayoutWidget.updateAll(this);
            });
            box.addView(row, lp);
        }
    }

    private void styleOpenIn() {
        boolean b = OpenActivity.inBrowser(p);
        Ui.chip(findViewById(R.id.open_browser), this, p, b);
        Ui.chip(findViewById(R.id.open_app), this, p, !b);
    }

    private void openUrl(String url) {
        try {
            startActivity(OpenActivity.intent(this, url));
        } catch (RuntimeException e) {
            vacStatus.setText("Couldn't open " + url);
        }
    }

    private static String shortUrl(String u) {
        String s = u.replaceFirst("^https?://(www\\.)?", "");
        return s.length() > 42 ? s.substring(0, 42) + "…" : s;
    }

    /** A rounded row: optional coloured tag, two lines of text, optional ✓ toggle. */
    private View eventRow(String tag, int tagColor, String line1, String line2, boolean done,
                          int ink, int mute, View.OnClickListener onCheck) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 10);
        row.setPadding(pad, pad, pad / 2, pad);
        row.setBackground(Ui.round(this, Look.chip(Look.appBg(p)), 12, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        row.setLayoutParams(lp);

        if (tag != null) {
            TextView t = text(tag, 0xFFFFFFFF, 11);
            t.setTypeface(null, Typeface.BOLD);
            t.setBackground(Ui.round(this, tagColor, 6, 0));
            t.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 2));
            row.addView(t);
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cl.setMarginStart(Ui.dp(this, tag != null ? 10 : 2));
        TextView a = text(line1, ink, 15);
        a.setTypeface(null, Typeface.BOLD);
        col.addView(a);
        if (line2 != null && !line2.isEmpty()) col.addView(text(line2, mute, 12));
        row.addView(col, cl);

        if (onCheck != null) {
            int acc = Look.accentOn(Look.appAccent(p), Look.appBg(p));
            TextView c = text("✓", done ? Look.onAccent(acc) : ink, 18);
            c.setGravity(Gravity.CENTER);
            c.setBackground(done ? Ui.round(this, acc, 20, 0) : Ui.round(this, 0, 20, mute));
            c.setOnClickListener(onCheck);
            int s = Ui.dp(this, 40);
            LinearLayout.LayoutParams ck = new LinearLayout.LayoutParams(s, s);
            ck.setMarginStart(Ui.dp(this, 8));
            ck.setMarginEnd(Ui.dp(this, 4));
            row.addView(c, ck);
            if (done) col.setAlpha(0.5f);
        }
        return row;
    }

    private TextView text(String s, int color, float sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        return t;
    }

    // ================= Widget tab =================

    private void setupWidgetTab() {
        sectionList = findViewById(R.id.section_list);
        previewBox = findViewById(R.id.preview_box);
        maxRows = findViewById(R.id.max_rows);
        accentRow = findViewById(R.id.accent_row);
        bgRow = findViewById(R.id.bg_row);
        radiusRow = findViewById(R.id.radius_row);
        opacity = findViewById(R.id.opacity);
        opacityVal = findViewById(R.id.opacity_val);
        maxRows.addTextChangedListener(watcher(() -> saveInt(maxRows, "maxRows", 1, 8)));

        accentRow.addView(colorSlider(Look.accent(p), "w_accent", true));
        bgRow.addView(colorSlider(Look.bg(p), "w_bg", true));
        for (int i = 0; i < Look.RADIUS_NAMES.length; i++) {
            final int idx = i;
            TextView t = text(Look.RADIUS_NAMES[i], 0xFF000000, 14);
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 6));
            t.setOnClickListener(v -> { p.edit().putInt("radiusIdx", idx).apply(); lookChanged(); });
            radiusRow.addView(t, lp);
        }

        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF4C2A85, 0xFF1E3A8A, 0xFF0F172A});
        wall.setCornerRadius(Ui.dp(this, 16));
        previewBox.setBackground(wall);

        opacity.setProgress(Look.opacity(p));
        opacity.setOnSeekBarChangeListener(seekListener(v -> {
            opacityVal.setText(v + "%");
            p.edit().putInt("opacity", v).apply();
            updatePreview();
            PayoutWidget.updateAll(this);
        }));
        findViewById(R.id.reset_look).setOnClickListener(v -> {
            Look.reset(p);
            opacity.setProgress(Look.opacity(p));
            resetSlider(accentRow, Look.accent(p));
            resetSlider(bgRow, Look.bg(p));
            lookChanged();
        });
    }

    private void renderSections() {
        sectionList.removeAllViews();
        int bg = Look.appBg(p);
        int ink = Look.ink(bg), mute = Look.mute(bg);
        List<String> order = PayoutWidget.order(p);
        for (int i = 0; i < order.size(); i++) {
            final String id = order.get(i);
            final int pos = i;
            final boolean on = PayoutWidget.shown(p, id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.round(this, Look.chip(bg), 12, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52));
            lp.topMargin = Ui.dp(this, 8);

            TextView name = text((on ? "☑  " : "☐  ") + PayoutWidget.title(id), on ? ink : mute, 15);
            name.setPadding(Ui.dp(this, 14), 0, 0, 0);
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setOnClickListener(v -> { PayoutWidget.setShown(p, id, !on); sectionsChanged(); });
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            for (int dir : new int[]{-1, 1}) {
                TextView arrow = text(dir < 0 ? "↑" : "↓", ink, 20);
                arrow.setGravity(Gravity.CENTER);
                final int target = pos + dir;
                boolean ok = target >= 0 && target < order.size();
                arrow.setAlpha(ok ? 1f : 0.25f);
                if (ok) {
                    arrow.setOnClickListener(v -> {
                        List<String> o = PayoutWidget.order(p);
                        String tmp = o.get(target);
                        o.set(target, o.get(pos));
                        o.set(pos, tmp);
                        PayoutWidget.saveOrder(p, o);
                        sectionsChanged();
                    });
                }
                row.addView(arrow, new LinearLayout.LayoutParams(Ui.dp(this, 48), ViewGroup.LayoutParams.MATCH_PARENT));
            }
            sectionList.addView(row, lp);
        }
    }

    private void sectionsChanged() {
        renderSections();
        updatePreview();
        PayoutWidget.updateAll(this);
    }

    private void updatePreview() {
        if (previewBox == null) return;
        previewBox.removeAllViews();
        try {
            View w = PayoutWidget.build(this).apply(this, previewBox);
            previewBox.addView(w, new FrameLayout.LayoutParams(
                    Ui.dp(this, 240), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            View shield = new View(this); // the preview is for looking, not tapping
            shield.setClickable(true);
            previewBox.addView(shield, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (RuntimeException e) {
            // A preview problem must never take the app down.
        }
    }

    // ================= App colours (bottom of the Widget tab) =================

    private void setupLook() {
        appAccentRow = findViewById(R.id.app_accent_row);
        appBgRow = findViewById(R.id.app_bg_row);
        appOpacity = findViewById(R.id.app_opacity);
        appOpacityVal = findViewById(R.id.app_opacity_val);
        appAccentRow.addView(colorSlider(Look.appAccent(p), "app_accent", false));
        appBgRow.addView(colorSlider(Look.appBg(p), "app_bg", false));
        appOpacity.setProgress(Look.appOpacity(p));
        appOpacity.setOnSeekBarChangeListener(seekListener(v -> {
            appOpacityVal.setText(v + "%");
            p.edit().putInt("app_opacity", v).apply();
            Ui.window(this, p, root);
        }));
        findViewById(R.id.reset_app_look).setOnClickListener(v -> {
            Look.resetApp(p);
            appOpacity.setProgress(Look.appOpacity(p));
            resetSlider(appAccentRow, Look.appAccent(p));
            resetSlider(appBgRow, Look.appBg(p));
            applyLook();
        });
    }

    private void lookChanged() {
        applyLook();
        PayoutWidget.updateAll(this);
    }

    private void applyLook() {
        int bg = Look.appBg(p);
        int ink = Look.ink(bg);
        int acc = Look.accentOn(Look.appAccent(p), bg);
        Ui.window(this, p, root);
        Ui.style(root, this, p);
        styleTabs();

        for (int i = 0; i < radiusRow.getChildCount(); i++) {
            Ui.chip((TextView) radiusRow.getChildAt(i), this, p, i == Look.radiusIdx(p));
        }
        ColorStateList tint = ColorStateList.valueOf(acc);
        for (SeekBar s : new SeekBar[]{opacity, appOpacity}) {
            s.setProgressTintList(tint);
            s.setThumbTintList(tint);
        }
        opacityVal.setText(Look.opacity(p) + "%");
        appOpacityVal.setText(Look.appOpacity(p) + "%");

        refresh();
        renderCalendars();
        renderSections();
        styleOpenIn();
        updatePreview();
        if (roomsPage != null) roomsPage.render();
        if (alertsPage != null) alertsPage.render();
    }

    private void styleTabs() {
        int bg = Look.appBg(p);
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == tab;
            tabs[i].setBackground(on ? Ui.round(this, Look.chip(bg), 20, 0) : null);
            tabs[i].setTextColor(on ? Look.ink(bg) : Look.mute(bg));
            tabs[i].setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    /**
     * One slider for the whole color range (no color circles). The color is saved as you drag;
     * the screen (and the widget, for widget colors) redraws when the finger lifts.
     */
    private View colorSlider(int current, String key, boolean widget) {
        SeekBar sb = ColorSlider.make(this, current,
                c -> p.edit().putInt(key, c).apply(),
                widget ? this::lookChanged : this::applyLook);
        sb.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 36)));
        return sb;
    }

    private static void resetSlider(LinearLayout row, int color) {
        if (row.getChildCount() > 0) ((SeekBar) row.getChildAt(0)).setProgress(ColorSlider.toPos(color));
    }

    // ================= Updates =================

    /** Look for a newer build. Quietly shows the banner, or reports on the button when asked. */
    private void check(boolean userAsked) {
        if (busy) return;
        busy = true;
        if (userAsked) checkUpdate.setText("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            runOnUiThread(() -> {
                busy = false;
                if (latest > mine) {
                    updateBar.setVisibility(View.VISIBLE);
                    checkUpdate.setText("Update available · install now");
                    checkUpdate.setOnClickListener(v -> install());
                } else {
                    updateBar.setVisibility(View.GONE);
                    if (userAsked) {
                        checkUpdate.setText(latest < 0 ? "Couldn't reach GitHub · try again"
                                : "You're up to date · check again");
                    }
                }
            });
        }).start();
    }

    private void install() {
        if (busy) return;
        if (!Updater.ensurePermission(this)) {
            say("Allow Stay Payout to install updates, then come back and tap again");
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> runOnUiThread(() -> say(msg)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; say("Download failed · tap to try again"); });
            }
        }).start();
    }

    private void say(String msg) {
        updateBar.setVisibility(View.VISIBLE);
        updateBar.setText(msg);
        checkUpdate.setText(msg);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.hasExtra(EXTRA_TAB)) showTab(i.getIntExtra(EXTRA_TAB, 0));
        if (!Updater.ACTION_STATUS.equals(i.getAction())) return;
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            busy = false;
            say("Install didn't finish · tap to try again");
        }
    }

    /**
     * When the app comes to the front with Airbnb calendar links on the clipboard that aren't
     * in the app yet, offer to add them all with one tap. (Android only lets an app read the
     * clipboard while it's in front, so this runs when the window gets focus.)
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        try {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return;
            CharSequence cs = clip.getItemAt(0).coerceToText(this);
            String text = cs == null ? "" : cs.toString();
            if (!text.contains("/calendar/ical/") || text.equals(lastOfferedClip)) return;
            lastOfferedClip = text;
            int[] preview = Cal.previewMany(p, text);
            if (preview[0] == 0 && preview[1] == 0) return;
            String msg = (preview[0] > 0 ? "Add " + preview[0] + (preview[0] == 1 ? " calendar" : " calendars") : "")
                    + (preview[0] > 0 && preview[1] > 0 ? " and " : "")
                    + (preview[1] > 0 ? "update " + preview[1] : "")
                    + " from what you copied?";
            new AlertDialog.Builder(this)
                    .setTitle("Airbnb calendars found")
                    .setMessage(msg)
                    .setPositiveButton("Add", (d, w) -> {
                        int[] r = Cal.addMany(p, text);
                        showTab(2);
                        syncStatus.setText("Added " + r[0] + " · updated " + r[1] + " · syncing…");
                        renderCalendars();
                        PayoutWidget.updateAll(this);
                        sync();
                    })
                    .setNegativeButton("Not now", null)
                    .show();
        } catch (RuntimeException ignored) {
            // clipboard not readable right now
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (alertsPage != null) alertsPage.onResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        roomsPage.render();
        Notifier.check(this, false);
    }

    // ================= Helpers =================

    private TextWatcher watcher(Runnable after) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable s) { if (!loading) after.run(); }
        };
    }

    private interface IntChange { void changed(int v); }

    private static SeekBar.OnSeekBarChangeListener seekListener(IntChange c) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) { if (fromUser) c.changed(v); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        };
    }
}
