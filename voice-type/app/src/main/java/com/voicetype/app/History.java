package com.voicetype.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Everything you've dictated, kept on the phone only. */
final class History extends SQLiteOpenHelper {
    static final class Entry {
        final long id, time;
        final String text, app, mode, raw, audio;
        final long duration;
        Entry(long id, long time, String text, String app, String mode, String raw, String audio,
              long duration) {
            this.id = id; this.time = time; this.text = text; this.app = app;
            this.mode = mode == null ? "plain" : mode; this.raw = raw; this.audio = audio;
            this.duration = duration;
        }
        boolean isMemo() { return "memo".equals(mode); }
    }

    History(Context c) {
        super(c.getApplicationContext(), "history.db", null, 2);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE said (id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "time INTEGER NOT NULL, text TEXT NOT NULL, app TEXT)");
        db.execSQL("CREATE INDEX said_time ON said(time)");
        onUpgrade(db, 1, 2);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if (from < 2) {
            db.execSQL("ALTER TABLE said ADD COLUMN mode TEXT");
            db.execSQL("ALTER TABLE said ADD COLUMN raw TEXT");
            db.execSQL("ALTER TABLE said ADD COLUMN audio TEXT");
            db.execSQL("ALTER TABLE said ADD COLUMN duration INTEGER");
        }
    }

    void add(String text, String app) { add(text, app, "plain", null, null, 0); }

    /** raw = the words as spoken when the text was cleaned up; audio = a voice memo's file. */
    long add(String text, String app, String mode, String raw, String audio, long duration) {
        ContentValues v = new ContentValues();
        v.put("time", System.currentTimeMillis());
        v.put("text", text);
        v.put("app", app);
        v.put("mode", mode);
        v.put("raw", raw);
        v.put("audio", audio);
        v.put("duration", duration);
        return getWritableDatabase().insert("said", null, v);
    }

    void setText(long id, String text) {
        ContentValues v = new ContentValues();
        v.put("text", text);
        getWritableDatabase().update("said", v, "id = ?", new String[]{String.valueOf(id)});
    }

    /** Newest first. Every word in the query must appear (in the text, the words as spoken, the app or the mode). */
    List<Entry> search(String query, int limit) {
        StringBuilder where = new StringBuilder();
        List<String> args = new ArrayList<>();
        if (query != null) {
            for (String w : query.trim().split("\\s+")) {
                if (w.isEmpty()) continue;
                if (where.length() > 0) where.append(" AND ");
                where.append("(text LIKE ? ESCAPE '\\' OR app LIKE ? ESCAPE '\\' OR raw LIKE ? ESCAPE '\\' OR mode LIKE ? ESCAPE '\\')");
                String like = "%" + w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                for (int k = 0; k < 4; k++) args.add(like);
            }
        }
        List<Entry> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("said", new String[]{"id", "time", "text", "app", "mode", "raw", "audio", "duration"},
                where.length() == 0 ? null : where.toString(), args.toArray(new String[0]),
                null, null, "time DESC", String.valueOf(limit))) {
            while (c.moveToNext()) {
                out.add(new Entry(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
                        c.getString(4), c.getString(5), c.getString(6), c.isNull(7) ? 0 : c.getLong(7)));
            }
        }
        return out;
    }

    int count() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM said", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    void delete(long id) {
        getWritableDatabase().delete("said", "id = ?", new String[]{String.valueOf(id)});
    }

    void clear() {
        getWritableDatabase().delete("said", null, null);
    }
}
