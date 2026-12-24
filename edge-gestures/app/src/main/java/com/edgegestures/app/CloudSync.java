package com.edgegestures.app;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Keeps a Notes or To-do panel copied to a plain text file the user picked (e.g. in Google Drive),
 * so it's backed up, survives a new phone, and can be read or edited on a laptop.
 * To-dos are written one per line as "[ ] task" / "[x] task".
 */
final class CloudSync {
    private CloudSync() { }

    static boolean linked(Panel p) {
        return p.cloudUri != null && !p.cloudUri.isEmpty() && (p.type == Panel.NOTES || p.type == Panel.TODO);
    }

    static String render(Panel p) {
        if (p.type == Panel.NOTES) return p.notes;
        StringBuilder sb = new StringBuilder();
        for (String[] t : p.todos) sb.append("1".equals(t[1]) ? "[x] " : "[ ] ").append(t[0]).append('\n');
        return sb.toString();
    }

    static void parseInto(Panel p, String text) {
        if (p.type == Panel.NOTES) {
            p.notes = text;
            return;
        }
        p.todos.clear();
        for (String line : text.split("\n")) {
            String l = line.trim();
            if (l.isEmpty()) continue;
            boolean done = false;
            if (l.startsWith("- ") || l.startsWith("* ")) l = l.substring(2).trim();
            if (l.startsWith("[x]") || l.startsWith("[X]")) { done = true; l = l.substring(3).trim(); }
            else if (l.startsWith("[ ]")) l = l.substring(3).trim();
            if (!l.isEmpty()) p.todos.add(new String[]{l, done ? "1" : "0"});
        }
    }

    /** Writes the panel to its file. Blocking: call off the main thread. Returns what was written, or null. */
    static String push(Context c, Panel p) {
        if (!linked(p)) return null;
        String content = render(p);
        try (OutputStream out = c.getContentResolver().openOutputStream(Uri.parse(p.cloudUri), "wt")) {
            if (out == null) return null;
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
            return content;
        } catch (Exception e) {
            return null;
        }
    }

    /** Reads the file. Blocking: call off the main thread. */
    static String pull(Context c, String uri) {
        try (InputStream in = c.getContentResolver().openInputStream(Uri.parse(uri))) {
            if (in == null) return null;
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    static String fileName(Context c, String uri) {
        try (Cursor cur = c.getContentResolver().query(Uri.parse(uri), new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) { }
        return "your file";
    }
}
