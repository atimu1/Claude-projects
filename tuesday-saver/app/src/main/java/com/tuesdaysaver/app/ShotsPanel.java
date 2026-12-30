package com.tuesdaysaver.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The Screenshots tab: what went wrong, in words, then this week's pictures in order. */
final class ShotsPanel {
    private static final int SHARE = 12;
    private final Activity a;
    private final List<File> files;
    private int snag;

    private ShotsPanel(Activity a) { this.a = a; files = Shots.list(a); }

    static View view(Activity a, int ink, int muted, int accent, Runnable changed) { return new ShotsPanel(a).build(ink, muted, accent, changed); }

    private View build(int ink, int muted, int accent, Runnable changed) {
        snag = -1;
        for (int i = 0; i < files.size(); i++) if (Shots.snag(files.get(i))) snag = i;

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(0, dp(8), 0, dp(10));
        Store s = new Store(a);
        List<String> bad = Shots.snags(a);
        String alert = s.alert();
        boolean fine = bad.isEmpty() && alert.isEmpty();
        top.addView(text(files.isEmpty() ? "No screenshots yet" : fine ? "No problems this week" : "What went wrong", 17, fine ? ink : RED, true));
        StringBuilder b = new StringBuilder();
        if (!alert.isEmpty()) b.append(alert).append("\n\n");
        for (int i = Math.max(0, bad.size() - 8); i < bad.size(); i++) b.append(bad.get(i)).append("\n");
        if (files.isEmpty()) b.append("They're taken during a run and kept until next week's first one.");
        else b.append(files.size()).append(" screenshots, oldest first. The ones with a problem are red.");
        top.addView(text(b.toString().trim(), 14, ink, false));
        if (!files.isEmpty()) {
            LinearLayout row = new LinearLayout(a);
            row.setPadding(0, dp(8), 0, 0);
            int last = snag < 0 ? files.size() - 1 : snag;
            row.addView(button(snag < 0 ? "Share the last " + Math.min(SHARE, last + 1) : "Share the " + Math.min(SHARE, last + 1) + " up to the last problem", ink, v -> share(last)), new LinearLayout.LayoutParams(0, dp(52), 2));
            row.addView(button("Delete all", ink, v -> { Shots.clear(a); changed.run(); }), new LinearLayout.LayoutParams(0, dp(52), 1));
            top.addView(row);
        }
        ListView list = new ListView(a);
        list.setDivider(null);
        list.setPadding(dp(18), 0, dp(18), dp(30));
        list.setClipToPadding(false);
        list.addHeaderView(top, null, false);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return files.size(); }
            @Override public Object getItem(int i) { return files.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup up) {
                LinearLayout r = (LinearLayout) old;
                if (r == null) {
                    r = new LinearLayout(a);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setPadding(dp(8), dp(6), dp(8), dp(6));
                    r.addView(new ImageView(a), new LinearLayout.LayoutParams(dp(90), dp(180)));
                    TextView x = new TextView(a);
                    x.setTextSize(15);
                    x.setPadding(dp(14), 0, 0, 0);
                    r.addView(x, new LinearLayout.LayoutParams(0, -2, 1));
                }
                File f = files.get(i);
                ((ImageView) r.getChildAt(0)).setImageBitmap(read(f, 4));
                TextView x = (TextView) r.getChildAt(1);
                x.setText(Shots.caption(f));
                x.setTextColor(Shots.snag(f) ? RED : ink);
                r.setBackgroundColor(Shots.snag(f) ? 0x40FF4040 : 0);
                return r;
            }
        });
        list.setOnItemClickListener((p, v, i, id) -> { if (id >= 0 && id < files.size()) big(files.get((int) id)); });
        return list;
    }

    private static final int RED = 0xFFFF7B72;

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(4), 0, 0);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private static Bitmap read(File f, int less) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = less;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    private void big(File f) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        ImageView v = new ImageView(a);
        v.setImageBitmap(read(f, 1));
        v.setContentDescription(Shots.caption(f));
        v.setOnClickListener(x -> d.dismiss());
        d.setContentView(v);
        d.show();
    }

    private void share(int last) {
        ArrayList<Uri> l = new ArrayList<>();
        for (int i = Math.max(0, last - SHARE + 1); i <= last; i++) l.add(ShotFiles.uri(files.get(i)));
        Intent s = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, l)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData c = ClipData.newRawUri("", l.get(0));
        for (int i = 1; i < l.size(); i++) c.addItem(new ClipData.Item(l.get(i)));
        s.setClipData(c);
        try { a.startActivity(Intent.createChooser(s, "Share screenshots")); } catch (RuntimeException e) { Toast.makeText(a, "Couldn't share them", Toast.LENGTH_SHORT).show(); }
    }

    private Button button(String s, int ink, View.OnClickListener l) {
        Button b = new Button(a);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(ink);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Look.alpha(ink, 0.15f)));
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }
}
