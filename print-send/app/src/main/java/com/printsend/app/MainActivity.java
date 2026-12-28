package com.printsend.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Print Send: send a sliced print file from the phone straight to a Flashforge AD5X on the same
 * Wi-Fi (printer in LAN mode). No Flashforge app or account.
 */
public class MainActivity extends Activity {
    private static final int PICK = 41;
    private static final String ACTION_PICK = "com.printsend.app.PICK";
    private static final int GREEN = 0xFF3FA36B, RED = 0xFFD9534F;

    private Look look;
    private Printer pr;
    private int ink, muted, card, accent;
    private LinearLayout col, foundBox, filesBox, jobRow;
    private TextView statusBig, statusSmall, fileText, sendNote, setupNote, updateText;
    private EditText ipEdit, serialEdit, codeEdit;
    private Button sendButton, pauseButton;
    private ProgressBar bar;
    private Uri fileUri;
    private String fileName;
    private long fileSize = -1;
    private boolean busy, updating, paused;
    private LinearLayout spoolBox;
    private Button lightButton;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override public void run() { refreshStatus(); ui.postDelayed(this, 5000); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        look = new Look(this);
        pr = new Printer(this);
        int bg = look.appBg();
        boolean seeThrough = look.appOpacity() < 70;
        ink = seeThrough ? 0xFFFFFFFF : Look.ink(bg);
        muted = seeThrough ? 0xFFE6E9EC : Look.muted(bg);
        card = (ink & 0x00FFFFFF) | 0x22000000;
        accent = look.accent();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(look.appBgWithAlpha());
        getWindow().setStatusBarColor(look.appBgWithAlpha());
        getWindow().setNavigationBarColor(look.appBgWithAlpha());
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(36), dp(20), dp(40));
        scroll.addView(col);
        setContentView(scroll);

        col.addView(text("Print Send", 26, ink, true));
        TextView sub = text("Send a print file from your phone straight to your Flashforge printer "
                + "over Wi-Fi. No Flashforge app or account.", 14, muted, false);
        sub.setPadding(0, dp(6), 0, dp(14));
        col.addView(sub);
        col.addView(printersRow());

        // ---- status
        LinearLayout statusCard = box();
        statusBig = text("…", 22, accent, true);
        statusSmall = text("", 14, muted, false);
        statusSmall.setPadding(0, dp(4), 0, 0);
        statusCard.addView(statusBig);
        statusCard.addView(statusSmall);
        jobRow = new LinearLayout(this);
        jobRow.setOrientation(LinearLayout.HORIZONTAL);
        jobRow.setPadding(0, dp(8), 0, 0);
        pauseButton = small("Pause", v -> pauseResume());
        jobRow.addView(pauseButton, weight());
        jobRow.addView(small("Cancel", v -> confirm("Cancel the print?", () -> job("cancel"))), weight());
        statusCard.addView(jobRow);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(small("Refresh", v -> refreshStatus()), weight());
        lightButton = small(pr.lightOn() ? "Light: on" : "Light: off", v -> toggleLight());
        row2.addView(lightButton, weight());
        statusCard.addView(row2);
        col.addView(statusCard);

        // ---- send
        section("Print a file");
        Button choose = button("Choose print file", v -> pick());
        col.addView(choose);
        fileText = text("No file chosen. You can also share a file to Print Send from any app.", 14, muted, false);
        fileText.setPadding(0, dp(8), 0, dp(4));
        col.addView(fileText);
        Switch level = toggle("Level the bed first (slower)", pr.levelFirst(), on -> pr.save("level", on));
        col.addView(level);
        col.addView(text("Filament", 14, ink, true));
        spoolBox = new LinearLayout(this);
        spoolBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(spoolBox);
        drawSpools();
        sendButton = new Button(this);
        sendButton.setText("Send and print");
        sendButton.setAllCaps(false);
        sendButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        sendButton.setTextColor(Look.ink(accent));
        sendButton.setBackground(round(accent, 14));
        sendButton.setOnClickListener(v -> send(true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(58));
        lp.topMargin = dp(12);
        col.addView(sendButton, lp);
        col.addView(button("Send only (save on printer)", v -> send(false)));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        col.addView(bar, new LinearLayout.LayoutParams(-1, dp(18)));
        sendNote = text("", 14, muted, false);
        sendNote.setTextIsSelectable(true);
        col.addView(sendNote);

        section("Files on the printer");
        col.addView(button("Show files", v -> loadFiles()));
        filesBox = new LinearLayout(this);
        filesBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(filesBox);

        // ---- setup
        section("Printer setup: " + pr.label());
        col.addView(text("1. On the printer screen: Settings (gear) → Network → turn on LAN mode "
                + "and note the check code.\n2. Make sure your phone is on the same Wi-Fi.\n"
                + "3. Tap Find my printer, then type the check code.", 14, muted, false));
        col.addView(button("Find my printer", v -> find()));
        foundBox = new LinearLayout(this);
        foundBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(foundBox);
        codeEdit = field("Check code (from the printer screen)", pr.code(), InputType.TYPE_CLASS_TEXT);
        col.addView(codeEdit);
        ipEdit = field("Printer IP address (filled in by Find)", pr.ip(), InputType.TYPE_CLASS_TEXT);
        col.addView(ipEdit);
        serialEdit = field("Serial number (filled in by Find)", pr.serial(), InputType.TYPE_CLASS_TEXT);
        col.addView(serialEdit);
        col.addView(button("Save and test connection", v -> saveAndTest()));
        col.addView(text("If the router gives the printer a new address, Print Send finds it again by itself "
                + "using the serial number.", 13, muted, false));
        setupNote = text(pr.ready() ? "Saved: " + pr.label() : "", 14, muted, false);
        setupNote.setTextIsSelectable(true);
        col.addView(setupNote);
        if (Printer.count(this) > 1) {
            col.addView(button("Remove " + pr.label() + " from this app",
                    v -> confirm("Remove " + pr.label() + "?", () -> { Printer.remove(this, pr.idx); recreate(); })));
        }

        // ---- away from home
        section("Printing when you're out");
        col.addView(text("The printer only answers inside your home network. To print from anywhere, "
                + "connect your phone to your home network with a VPN (Tailscale, or your router's own "
                + "VPN). Once it's on, this app works exactly like at home, using the saved address "
                + pr.ip() + ".", 14, muted, false));

        // ---- colors
        section("Colors");
        col.addView(text("App background", 14, ink, true));
        col.addView(colorSlider("app_bg", look.appBg()));
        col.addView(slider("App see-through", "app_opacity", look.appOpacity(), true));
        col.addView(text("Accent", 14, ink, true));
        col.addView(colorSlider("accent", look.accent()));
        col.addView(text("Widget background", 14, ink, true));
        col.addView(colorSlider("widget_bg", look.widgetBg()));
        col.addView(slider("Widget see-through", "widget_opacity", look.widgetOpacity(), false));

        // ---- home screen
        section("Add to Home screen");
        col.addView(button("Add printer status widget", v -> pinWidget()));
        col.addView(button("Add \"Send a file\" shortcut", v -> pinShortcut()));

        // ---- updates
        section("Updates");
        col.addView(text("Installed: version " + Updater.versionName(this)
                + " (build " + Updater.currentVersion(this) + ")", 13, muted, false));
        updateText = text("Check for update", 15, accent, true);
        updateText.setPadding(0, dp(10), 0, dp(10));
        updateText.setOnClickListener(v -> check(true));
        col.addView(updateText);

        handle(getIntent());
        check(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(poll);
        ui.post(poll);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(poll);
        super.onPause();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i != null && Updater.ACTION_STATUS.equals(i.getAction())) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) startActivity(confirm);
            } else if (st != PackageInstaller.STATUS_SUCCESS) {
                updating = false;
                updateText.setText("Install didn't finish · tap to try again");
            }
            return;
        }
        handle(i);
    }

    /** A file shared to us, opened with us, or the "Send a file" shortcut. */
    @SuppressWarnings("deprecation")
    private void handle(Intent i) {
        if (i == null) return;
        Uri u = null;
        if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        else if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        else if (ACTION_PICK.equals(i.getAction())) { pick(); return; }
        if (u != null) setFile(u);
    }

    // ---------------------------------------------------------------- choosing the file

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK && res == RESULT_OK && data != null && data.getData() != null) setFile(data.getData());
    }

    private void setFile(Uri u) {
        fileUri = u;
        fileName = "print.gcode";
        fileSize = -1;
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int s = c.getColumnIndex(OpenableColumns.SIZE);
                if (n >= 0 && !c.isNull(n)) fileName = c.getString(n);
                if (s >= 0 && !c.isNull(s)) fileSize = c.getLong(s);
            }
        } catch (RuntimeException ignored) { }
        if (fileSize < 0) fileSize = measure(u);
        String lower = fileName.toLowerCase(Locale.US);
        String problem = null;
        if (lower.endsWith(".stl") || lower.endsWith(".obj") || lower.endsWith(".step") || lower.endsWith(".stp")) {
            problem = "This is a 3D model, not a print file. It has to be sliced into .gcode first.";
        } else if (lower.endsWith(".3mf") && !hasGcodeInside(u)) {
            problem = "This .3mf isn't sliced (no print instructions inside). Use the sliced .gcode file.";
        }
        fileText.setText(fileName + "  ·  " + size(fileSize) + (problem == null ? "" : "\n⚠ " + problem));
        fileText.setTextColor(problem == null ? ink : RED);
        sendNote.setText("");
    }

    private long measure(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            long t = 0;
            byte[] buf = new byte[65536];
            int n;
            while (in != null && (n = in.read(buf)) > 0) t += n;
            return t;
        } catch (Exception e) {
            return -1;
        }
    }

    private boolean hasGcodeInside(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u);
             ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (e.getName().toLowerCase(Locale.US).endsWith(".gcode")) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    // ---------------------------------------------------------------- sending

    private void send(boolean printNow) {
        if (busy) return;
        if (!pr.ready()) { toast("Set up the printer first (bottom of this page)"); return; }
        if (fileUri == null) { pick(); return; }
        if (fileSize <= 0) { toast("Couldn't read that file"); return; }
        busy = true;
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        sendNote.setTextColor(muted);
        sendNote.setText("Sending to the printer…");
        sendButton.setEnabled(false);
        new Thread(() -> {
            Printer.Reply r = pr.reach();
            if (!r.ok()) {
                Printer.Reply fail = r;
                ui.post(() -> {
                    busy = false;
                    sendButton.setEnabled(true);
                    bar.setVisibility(View.GONE);
                    sendNote.setTextColor(RED);
                    sendNote.setText("Didn't send: " + fail.why());
                });
                return;
            }
            ui.post(() -> ipEdit.setText(pr.ip()));
            try (InputStream in = getContentResolver().openInputStream(fileUri)) {
                r = pr.upload(in, fileSize, fileName, printNow,
                        pct -> ui.post(() -> { bar.setProgress(pct); sendNote.setText("Sending… " + pct + "%"); }));
            } catch (Exception e) {
                r = new Printer.Reply(-99, e.getMessage(), null);
            }
            Printer.Reply fr = r;
            ui.post(() -> {
                busy = false;
                sendButton.setEnabled(true);
                bar.setVisibility(View.GONE);
                if (fr.ok()) {
                    sendNote.setTextColor(GREEN);
                    sendNote.setText(printNow ? "✓ Sent. The printer is starting." : "✓ Saved on the printer.");
                    refreshStatus();
                } else {
                    sendNote.setTextColor(RED);
                    sendNote.setText("Didn't send: " + fr.why());
                }
            });
        }).start();
    }

    private void loadFiles() {
        if (!pr.ready()) { toast("Set up the printer first"); return; }
        filesBox.removeAllViews();
        filesBox.addView(text("Loading…", 14, muted, false));
        new Thread(() -> {
            Printer.Reply r = pr.files();
            ui.post(() -> {
                filesBox.removeAllViews();
                if (!r.ok() || r.json == null) { filesBox.addView(text(r.why(), 14, RED, false)); return; }
                JSONArray list = r.json.optJSONArray("gcodeList");
                if (list == null || list.length() == 0) { filesBox.addView(text("No files", 14, muted, false)); return; }
                for (int i = 0; i < Math.min(list.length(), 30); i++) {
                    String name = list.optString(i);
                    filesBox.addView(button(name, v -> confirm("Print " + name + "?", () -> printStored(name))));
                }
            });
        }).start();
    }

    private void printStored(String name) {
        new Thread(() -> {
            Printer.Reply r = pr.printStored(name);
            ui.post(() -> { toast(r.ok() ? "Starting " + name : "Didn't start: " + r.why()); refreshStatus(); });
        }).start();
    }

    // ---------------------------------------------------------------- status and control

    private void refreshStatus() {
        if (!pr.ready()) {
            statusBig.setText("Not set up yet");
            statusSmall.setText("Use Printer setup below.");
            jobRow.setVisibility(View.GONE);
            return;
        }
        new Thread(() -> {
            Printer.Reply r = pr.detail();
            ui.post(() -> {
                if (r.ok() && r.json != null) {
                    JSONObject d = r.json.optJSONObject("detail");
                    String st = d == null ? "" : d.optString("status");
                    String big = Printer.statusLine(d);
                    String small = Printer.detailLines(d);
                    statusBig.setText(big);
                    statusBig.setTextColor(accent);
                    statusSmall.setText(small);
                    paused = "pause".equals(st);
                    pauseButton.setText(paused ? "Resume" : "Pause");
                    jobRow.setVisibility("printing".equals(st) || paused ? View.VISIBLE : View.GONE);
                    pr.remember(big, small.replace('\n', ' '));
                    StatusWidget.draw(this, big, pr.label() + " · " + small.replace('\n', ' '));
                    drawSpools();
                    lightButton.setText(pr.lightOn() ? "Light: on" : "Light: off");
                } else {
                    statusBig.setText("Can't reach printer");
                    statusBig.setTextColor(RED);
                    statusSmall.setText(r.why());
                    jobRow.setVisibility(View.GONE);
                }
            });
        }).start();
    }

    private void pauseResume() { job(paused ? "continue" : "pause"); }

    private void job(String action) {
        new Thread(() -> {
            Printer.Reply r = pr.job(action);
            ui.post(() -> { if (!r.ok()) toast(r.why()); ui.postDelayed(this::refreshStatus, 1500); });
        }).start();
    }

    /** Turns the printer's built-in LED light on or off. */
    private void toggleLight() {
        boolean on = !pr.lightOn();
        new Thread(() -> {
            Printer.Reply r = pr.light(on);
            ui.post(() -> {
                if (r.ok()) { pr.setLight(on); lightButton.setText(on ? "Light: on" : "Light: off"); }
                else toast(r.why());
            });
        }).start();
    }

    // ---------------------------------------------------------------- setup

    private void find() {
        foundBox.removeAllViews();
        foundBox.addView(text("Searching this Wi-Fi…", 14, muted, false));
        new Thread(() -> {
            List<Printer.Found> list = Printer.discover(this);
            ui.post(() -> {
                foundBox.removeAllViews();
                if (list.isEmpty()) {
                    foundBox.addView(text("No printer answered. Check it's on and on the same Wi-Fi, "
                            + "or type its IP address and serial number below (both are on the printer's "
                            + "Settings screens).", 14, RED, false));
                    return;
                }
                for (Printer.Found f : list) {
                    int saved = Printer.indexOfSerial(this, f.serial);
                    String label = (f.name.isEmpty() ? f.model() : f.name) + "  ·  " + f.ip
                            + (saved >= 0 && saved != pr.idx ? "  (saved: tap to switch)" : saved == pr.idx ? "  (this one)" : "");
                    foundBox.addView(button(label, v -> {
                        if (saved >= 0 && saved != pr.idx) { Printer.setActive(this, saved); recreate(); return; }
                        ipEdit.setText(f.ip);
                        serialEdit.setText(f.serial);
                        pr.save("name", f.name.isEmpty() ? f.model() : f.name);
                        setupNote.setTextColor(muted);
                        setupNote.setText("Picked " + label + (f.lanOnly ? "" : "\nLAN mode may be off. Turn it on "
                                + "on the printer if the test fails.") + "\nNow type the check code and tap Save and test.");
                    }));
                }
            });
        }).start();
    }

    private void saveAndTest() {
        pr.save("ip", ipEdit.getText().toString());
        pr.save("serial", serialEdit.getText().toString());
        pr.save("code", codeEdit.getText().toString());
        if (!pr.ready()) { setupNote.setTextColor(RED); setupNote.setText("Fill in all three boxes."); return; }
        setupNote.setTextColor(muted);
        setupNote.setText("Testing…");
        new Thread(() -> {
            Printer.Reply r = pr.detail();
            ui.post(() -> {
                if (r.ok()) {
                    JSONObject d = r.json == null ? null : r.json.optJSONObject("detail");
                    String nm = d == null ? "" : d.optString("name", "");
                    if (!nm.isEmpty()) pr.save("name", nm);
                    setupNote.setTextColor(GREEN);
                    setupNote.setText("✓ Connected" + (nm.isEmpty() ? "" : " to " + nm));
                    refreshStatus();
                } else {
                    setupNote.setTextColor(RED);
                    setupNote.setText("Didn't connect: " + r.why());
                }
            });
        }).start();
    }

    /** The 4 spools of the box as tap-to-pick buttons in their real colors, plus "No box". */
    private void drawSpools() {
        spoolBox.removeAllViews();
        if (!pr.hasStation()) {
            spoolBox.addView(text("This printer has no 4-color box, so it prints from the spool on the printer.",
                    13, muted, false));
            return;
        }
        List<Printer.Spool> list = pr.spools();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 1; i <= 4; i++) {
            Printer.Spool s = null;
            for (Printer.Spool x : list) if (x.slot == i) s = x;
            boolean loaded = s == null || s.loaded;
            String mat = s == null ? "" : (s.material.isEmpty() || "?".equals(s.material) ? "" : s.material);
            String lbl = i + (s == null ? "" : !loaded ? "\nempty" : mat.isEmpty() ? "" : "\n" + mat);
            int fill = s != null && loaded && !s.color.isEmpty() ? s.argb() : card;
            int slot = i;
            Button b = new Button(this);
            b.setText(lbl);
            b.setAllCaps(false);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            b.setTextColor(fill == card ? ink : Look.ink(fill));
            GradientDrawable g = round(fill, 12);
            if (pr.slot() == slot) g.setStroke(dp(3), accent);
            b.setBackground(g);
            b.setAlpha(loaded ? 1f : 0.5f);
            b.setOnClickListener(v -> { pr.save("slot", slot); drawSpools(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(64), 1f);
            lp.setMargins(dp(4), dp(6), dp(4), dp(4));
            row.addView(b, lp);
        }
        spoolBox.addView(row);
        String which = pr.slot() > 0 ? "Printing from slot " + pr.slot() : "Printing from the spool on the printer (not the box)";
        spoolBox.addView(text(which + (list.isEmpty() ? "  ·  spool colors show after the printer answers" : ""),
                13, muted, false));
        Button direct = button(pr.slot() == 0 ? "✓ Not using the box" : "Don't use the box (spool on the printer)",
                v -> { pr.save("slot", 0); drawSpools(); });
        spoolBox.addView(direct);
    }

    /** One button per saved printer (tap to switch) and "+ Add printer". */
    private View printersRow() {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Printer.count(this); i++) {
            Printer x = new Printer(this, i);
            int idx = i;
            Button b = small(x.label(), v -> { Printer.setActive(this, idx); recreate(); });
            GradientDrawable g = round(i == pr.idx ? accent : card, 18);
            b.setBackground(g);
            b.setTextColor(i == pr.idx ? Look.ink(accent) : ink);
            b.setPadding(dp(16), 0, dp(16), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
            lp.setMargins(0, 0, dp(8), dp(6));
            row.addView(b, lp);
        }
        Button add = small("+ Add printer", v -> { Printer.add(this); recreate(); });
        add.setPadding(dp(16), 0, dp(16), 0);
        row.addView(add, new LinearLayout.LayoutParams(-2, dp(40)));
        hs.addView(row);
        return hs;
    }

    // ---------------------------------------------------------------- home screen

    private void pinWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (!m.isRequestPinAppWidgetSupported()
                || !m.requestPinAppWidget(new ComponentName(this, StatusWidget.class), null, null)) {
            toast("Your Home screen doesn't allow this. Long-press the Home screen → Widgets → Print Send");
        }
    }

    private void pinShortcut() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        Intent i = new Intent(this, MainActivity.class).setAction(ACTION_PICK);
        ShortcutInfo s = new ShortcutInfo.Builder(this, "send-pinned")
                .setShortLabel("Send print")
                .setLongLabel("Send a print file")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(i)
                .build();
        if (sm == null || !sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(s, null)) {
            toast("Your Home screen doesn't allow this. Long-press the app icon → Send a file");
        }
    }

    // ---------------------------------------------------------------- colors

    private View colorSlider(String key, int current) {
        int[] picked = {current};
        SeekBar sb = ColorSlider.make(this, current, c -> picked[0] = c, () -> {
            look.set(key, picked[0]);
            StatusWidget.redraw(this);
            recreate();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(32));
        lp.setMargins(0, dp(8), 0, dp(14));
        sb.setLayoutParams(lp);
        return sb;
    }

    private View slider(String label, String key, int value, boolean app) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, dp(14));
        TextView t = text("", 14, ink, false);
        box.addView(t);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(100 - value);
        t.setText(label + ": " + (100 - value) + "%");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { t.setText(label + ": " + v + "%"); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                look.set(key, Math.max(app ? 15 : 0, 100 - s.getProgress()));
                StatusWidget.redraw(MainActivity.this);
                if (app) recreate();
            }
        });
        box.addView(sb);
        return box;
    }

    // ---------------------------------------------------------------- updates

    private void check(boolean userAsked) {
        if (updating) return;
        if (userAsked) updateText.setText("Checking…");
        new Thread(() -> {
            int latest = Updater.latestVersion();
            int mine = Updater.currentVersion(this);
            ui.post(() -> {
                if (latest > mine) {
                    updateText.setText("Update available · install now");
                    updateText.setOnClickListener(v -> install());
                } else if (userAsked) {
                    updateText.setText(latest < 0 ? "Couldn't reach GitHub · try again" : "You're up to date · check again");
                }
            });
        }).start();
    }

    private void install() {
        if (updating) return;
        if (!Updater.ensurePermission(this)) {
            updateText.setText("Allow Print Send to install updates, then tap again");
            return;
        }
        updating = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, msg -> ui.post(() -> updateText.setText(msg)));
            } catch (Exception e) {
                ui.post(() -> { updating = false; updateText.setText("Download failed · tap to try again"); });
            }
        }).start();
    }

    // ---------------------------------------------------------------- small helpers

    interface OnToggle { void on(boolean v); }

    private Switch toggle(String label, boolean value, OnToggle l) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(ink);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        s.setChecked(value);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((b, on) -> l.on(on));
        return s;
    }

    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextColor(ink);
        e.setHintTextColor(muted);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        e.setLayoutParams(lp);
        return e;
    }

    private LinearLayout box() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setBackground(round(card, 16));
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lp.setMargins(dp(4), dp(4), dp(4), 0);
        return lp;
    }

    private Button small(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(ink);
        b.setBackground(round(card, 10));
        b.setOnClickListener(l);
        return b;
    }

    private void confirm(String q, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(q)
                .setPositiveButton("Yes", (d, w) -> yes.run())
                .setNegativeButton("No", null).show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private static String size(long b) {
        if (b < 0) return "size unknown";
        if (b < 1024 * 1024) return Math.max(1, b / 1024) + " KB";
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }

    private void section(String title) {
        TextView t = text(title, 13, accent, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(28), 0, dp(8));
        col.addView(t);
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(ink);
        b.setBackground(round(card, 12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.START);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        if (look.appOpacity() < 70) t.setShadowLayer(4, 0, 1, 0xAA000000);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
