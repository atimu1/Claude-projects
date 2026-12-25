package com.chinesereader.wear;

import android.app.AlarmManager;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.wear.tiles.TileService;

/** Reminders, voice, look (sliders only), Gemini status, tile help and the Update button. */
public class SettingsActivity extends Base {
    private LinearLayout list;
    private TextView updStatus, voiceStatus;
    private Button updBtn;
    private boolean busy;
    private int latest = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 22);
        list.setPadding(pad, Ui.dp(this, 28), pad, Ui.dp(this, 48));
        sv.addView(list);
        setContentView(sv);
        bezelScroll(sv);
        build();
    }

    private void build() {
        list.removeAllViews();
        list.addView(Ui.text(this, "Settings", 18, Ui.INK, true));

        head("Word reminders");
        toggle("Buzz with a word", st.remindersOn(), on -> { st.put("rem", on); Reminders.schedule(this); });
        slider("Every %d min", 1, 12, st.intervalMin() / 5, v -> v * 5, v -> { st.put("every", v); Reminders.schedule(this); });
        slider("Quiet from %d:00", 0, 23, st.quietFrom(), v -> v, v -> { st.put("qfrom", v); Reminders.schedule(this); });
        slider("Quiet until %d:00", 0, 23, st.quietTo(), v -> v, v -> { st.put("qto", v); Reminders.schedule(this); });
        toggle("Light up the screen", st.wakeScreen(), on -> st.put("wake", on));
        AlarmManager am = getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            button("Allow exact timing", Ui.CARD, () -> {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    note("This watch doesn't offer that setting; reminders may drift by a few minutes.");
                }
            });
        }
        button("Test a reminder now", Ui.CARD, () -> Reminders.fire(this));

        head("Talking");
        toggle("Listen as soon as I open the app", st.listenOnOpen(), on -> st.put("autolisten", on));
        slider("HSK level %d", 1, 6, st.level(), v -> v, v -> st.put("level", v));
        slider("Speaking speed %d%%", 5, 12, st.speed() / 10, v -> v * 10, v -> st.put("speed", v));
        voiceStatus = Ui.text(this, "", 12, Ui.MUT, false);
        button("🔊 Test voice", Ui.CARD, () -> {
            boolean ok = Voice.say(this, "你好！我们一起学中文吧。");
            int s = Voice.state();
            voiceStatus.setText(ok && s != -1 && s != -2 ? "If you heard Chinese, you're set."
                    : "No Chinese voice found. Tap below and install a Chinese (Mandarin) voice, or use earbuds with your phone.");
        });
        list.addView(voiceStatus);
        button("Voice settings", Ui.CARD, () -> {
            try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
            catch (Exception e) { note("Open Settings → General → Text-to-speech on the watch."); }
        });

        head("Look");
        list.addView(label("Accent color"));
        list.addView(ColorSlider.make(this, st.accent(), c -> st.put("accent", c), this::refreshTile), Ui.wrap(this, 4));
        slider("Card see-through %d%%", 0, 100, 100 - st.cardOpacity(), v -> v, v -> st.put("cardop", 100 - v));
        slider("Text size %d%%", 8, 14, st.textSize() / 10, v -> v * 10, v -> st.put("size", v));

        head("Gemini");
        list.addView(Ui.text(this, st.key().isEmpty()
                ? "No key yet. Add it in the phone app: Chinese Reader → Galaxy Watch → Send to watch."
                : "Key set ✓  ·  model " + st.model(), 12, Ui.MUT, false));
        list.addView(Ui.text(this, st.learning().size() + " words learning, " + (st.words().size() - st.learning().size())
                + " known", 12, Ui.MUT, false), Ui.wrap(this, 4));

        head("Add to watch face");
        button("➕ Add the word tile", st.accent(), () -> note(
                "Press the Home key to go to the watch face, swipe left past your tiles, tap +, then pick “Chinese word”."));
        button("⌚ Open with a gesture", Ui.CARD, () -> note(
                "Watch Settings → Advanced features → Knock Knock (or Customize keys → Double press): choose Chinese Reader."));

        head("Update");
        updStatus = Ui.text(this, "Installed: build " + Updater.currentVersion(this), 12, Ui.MUT, false);
        list.addView(updStatus);
        updBtn = button("Check for updates", st.accent(), this::check);

        TextView credit = Ui.text(this, "Dictionary: CC-CEDICT (MDBG), CC BY-SA 4.0", 10, Ui.MUT, false);
        list.addView(credit, Ui.wrap(this, 16));
    }

    private interface IntMap { int map(int v); }
    private interface IntSet { void set(int v); }
    private interface BoolSet { void set(boolean v); }

    private void head(String s) { list.addView(Ui.text(this, s, 14, st.accent(), true), Ui.wrap(this, 16)); }

    private TextView label(String s) {
        TextView t = Ui.text(this, s, 12, Ui.INK, false);
        t.setGravity(Gravity.START);
        return t;
    }

    private void note(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); }

    private void toggle(String s, boolean on, BoolSet set) {
        Switch sw = new Switch(this);
        sw.setText(s);
        sw.setTextColor(Ui.INK);
        sw.setTextSize(13);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((v, c) -> set.set(c));
        list.addView(sw, Ui.wrap(this, 6));
    }

    private void slider(String fmt, int min, int max, int pos, IntMap map, IntSet set) {
        TextView l = label(String.format(fmt, map.map(pos)));
        list.addView(l, Ui.wrap(this, 8));
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, pos - min)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { l.setText(String.format(fmt, map.map(v + min))); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { set.set(map.map(s.getProgress() + min)); refreshTile(); }
        });
        list.addView(sb, Ui.wrap(this, 2));
    }

    private Button button(String s, int bg, Runnable r) {
        Button b = Ui.button(this, s, bg, 13);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = Ui.wrap(this, 6);
        lp.height = Ui.dp(this, 44);
        list.addView(b, lp);
        return b;
    }

    private void refreshTile() {
        try { TileService.getUpdater(this).requestUpdate(WordTile.class); } catch (Exception ignored) { }
    }

    private void check() {
        if (busy) return;
        if (latest > Updater.currentVersion(this)) { install(); return; }
        busy = true;
        updStatus.setText("Checking…");
        new Thread(() -> {
            int l = Updater.latestVersion();
            runOnUiThread(() -> {
                busy = false;
                latest = l;
                int mine = Updater.currentVersion(this);
                if (l < 0) updStatus.setText("Couldn't reach the update server.");
                else if (l > mine) {
                    updStatus.setText("Build " + l + " is ready (you have " + mine + ").");
                    updBtn.setText("Update the watch app");
                } else updStatus.setText("You have the latest version (build " + mine + ").");
            });
        }).start();
    }

    private void install() {
        if (!Updater.ensurePermission(this)) {
            updStatus.setText("Allow Chinese Reader to install updates, then tap Update again. If the watch has no such"
                    + " setting, update with Wear Installer from the phone.");
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, m -> runOnUiThread(() -> updStatus.setText(m)));
            } catch (Exception e) {
                runOnUiThread(() -> { busy = false; updStatus.setText("Download failed. Tap Update to try again."); });
            }
        }).start();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!Updater.ACTION_STATUS.equals(i.getAction())) return;
        int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @SuppressWarnings("deprecation")
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (s != PackageInstaller.STATUS_SUCCESS) {
            busy = false;
            if (updStatus != null) updStatus.setText("Update didn't install. Tap Update to try again.");
        }
    }

    @Override
    void onHeard(String text, String lang) { }
}
