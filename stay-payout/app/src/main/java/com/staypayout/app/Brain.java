package com.staypayout.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Turns what you said into room updates. A Groq chat model reads the transcript with the
 * list of rooms and today's date, and answers with JSON that is applied here.
 */
final class Brain {
    private static final String URL_CHAT = "https://api.groq.com/openai/v1/chat/completions";
    /** Tried in order; Groq retires models now and then, so there are backups. */
    private static final String[] MODELS = {"openai/gpt-oss-120b", "openai/gpt-oss-20b", "llama-3.3-70b-versatile"};

    static final class Result {
        String transcript = "";
        String reply = "";
        List<String> changes = new ArrayList<>();
        String undo; // the rooms store before this update
    }

    private Brain() {}

    static String key(SharedPreferences p) { return p.getString("groqKey", "").trim(); }
    static void setKey(SharedPreferences p, String k) { p.edit().putString("groqKey", k == null ? "" : k.trim()).apply(); }

    /** Blocking. Reads the transcript, updates the rooms, and says what changed. */
    static Result apply(SharedPreferences p, String transcript) throws IOException {
        List<Rooms.Room> rooms = Rooms.all(p);
        Result res = new Result();
        res.transcript = transcript;
        res.undo = p.getString("rooms", "[]");

        String answer = ask(system(rooms), "Dictation:\n" + transcript, key(p));
        JSONObject j;
        try {
            int a = answer.indexOf('{'), b = answer.lastIndexOf('}');
            j = new JSONObject(answer.substring(a, b + 1));
        } catch (Exception e) {
            throw new IOException("The AI's answer couldn't be read. Try saying it again.");
        }
        res.reply = j.optString("reply", "");
        JSONArray ups = j.optJSONArray("updates");
        if (ups == null) ups = new JSONArray();

        for (int i = 0; i < ups.length(); i++) {
            JSONObject u = ups.optJSONObject(i);
            if (u == null) continue;
            Rooms.Room r = null;
            String rid = str(u, "room_id");
            if (rid != null) r = Rooms.find(rooms, rid);
            String newName = str(u, "new_room");
            if (r == null && newName != null) {
                for (Rooms.Room x : rooms) if (x.name.equalsIgnoreCase(newName)) r = x;
                if (r == null) {
                    r = Rooms.add(rooms, newName);
                    res.changes.add("Added room " + newName);
                }
            }
            if (r == null) continue;

            List<String> what = new ArrayList<>();
            String status = str(u, "status");
            if (status != null && Arrays.asList(Rooms.ALL).contains(status) && !status.equals(r.status)) {
                r.status = status;
                what.add(Rooms.label(status));
                if (Rooms.WAITING.equals(status)) r.remind = true;
            }
            String date = str(u, "date");
            if ("clear".equalsIgnoreCase(date)) {
                if (r.date != null) what.add("date cleared");
                r.date = null;
            } else if (date != null) {
                try {
                    r.date = LocalDate.parse(date);
                    what.add(Rooms.dateLabel(r.status).toLowerCase(Locale.US) + " " + Cal.day(r.date));
                } catch (Exception ignored) {
                    // not a date: leave it
                }
            }
            if (u.has("remind") && !u.isNull("remind")) {
                boolean rem = u.optBoolean("remind", r.remind);
                if (rem != r.remind) what.add(rem ? "reminders on" : "reminders off");
                r.remind = rem;
            }
            String note = str(u, "note");
            if (note != null) r.note = note;
            String log = str(u, "log");
            Rooms.log(r, log != null ? log : transcript);
            res.changes.add(r.name + (what.isEmpty() ? " · note added" : " · " + String.join(", ", what)));
        }
        Rooms.save(p, rooms);
        return res;
    }

    static void undo(SharedPreferences p, Result r) {
        if (r != null && r.undo != null) p.edit().putString("rooms", r.undo).apply();
    }

    private static String str(JSONObject o, String k) {
        if (!o.has(k) || o.isNull(k)) return null;
        String s = o.optString(k, "").trim();
        return s.isEmpty() || s.equalsIgnoreCase("null") ? null : s;
    }

    private static String system(List<Rooms.Room> rooms) {
        LocalDate today = LocalDate.now();
        StringBuilder list = new StringBuilder();
        for (Rooms.Room r : rooms) {
            list.append(r.id).append(" | ").append(r.name)
                    .append(" | ").append(r.status == null || r.status.isEmpty() ? "none" : r.status)
                    .append(" | ").append(r.date == null ? "-" : r.date.toString())
                    .append(" | ").append(r.note == null ? "" : r.note)
                    .append(r.listingId != null ? " | on Airbnb" : "")
                    .append('\n');
        }
        return "You keep a landlord's room tracker up to date from what he dictates.\n"
                + "Today is " + today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.US) + " " + today + ".\n\n"
                + "Rooms (id | name | status | date | note):\n" + (list.length() == 0 ? "(none yet)\n" : list)
                + "\nStatuses:\n"
                + "- waiting: waiting to hear back from a tenant or guest by a date (they may leave). date = the deadline.\n"
                + "- vacant: empty and needs filling. date = when it becomes free, if said.\n"
                + "- showing: vacant but being shown to people (SpareRoom, Facebook, etc.).\n"
                + "- occupied: short-term guest staying. date = when they leave, if said.\n"
                + "- longterm: long-term tenant, nothing to worry about. date = lease end, if said.\n"
                + "- (empty string) for no status.\n\n"
                + "Reply with ONLY this JSON, no other text:\n"
                + "{\"updates\":[{\"room_id\":\"id from the list, or null\",\"new_room\":\"name if the room is not in the list, else null\","
                + "\"status\":\"one of the statuses, or null to keep it\",\"date\":\"YYYY-MM-DD, or null to keep it, or \\\"clear\\\"\","
                + "\"remind\":true/false/null,\"note\":\"short note under 80 characters, or null to keep it\","
                + "\"log\":\"one sentence saying what he said about this room\"}],"
                + "\"reply\":\"one short sentence confirming what you updated\"}\n\n"
                + "Rules:\n"
                + "- Match rooms by name, code or description. He says codes aloud: \"225 room 2\" is 225R2, \"927 R three\" is 927R3. "
                + "The number is the building, R1/R2 the room. Ignore spaces and case when matching.\n"
                + "- If no listed room matches, use room_id null and new_room with the name he used (use a code like 225R2 when he says one).\n"
                + "- Turn relative dates (\"January 1st\", \"next Friday\", \"in two weeks\") into YYYY-MM-DD after today.\n"
                + "- \"Still waiting\" or \"remind me\" means remind true; \"stop reminding\", \"heard back\", \"resolved\" means remind false "
                + "and usually a new status (e.g. they're staying: longterm or occupied; they're leaving: vacant with the date).\n"
                + "- One update per room mentioned. Leave fields null when he didn't say anything about them.\n";
    }

    private static String ask(String system, String user, String apiKey) throws IOException {
        if (apiKey == null || apiKey.isEmpty()) throw new IOException("Add your free Groq key on the Rooms tab first.");
        IOException last = null;
        for (String model : MODELS) {
            try {
                return call(model, system, user, apiKey);
            } catch (ModelGone e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("No AI model available");
    }

    private static final class ModelGone extends IOException {
        ModelGone(String m) { super(m); }
    }

    private static String call(String model, String system, String user, String apiKey) throws IOException {
        JSONObject body = new JSONObject();
        try {
            JSONArray msgs = new JSONArray();
            msgs.put(new JSONObject().put("role", "system").put("content", system));
            msgs.put(new JSONObject().put("role", "user").put("content", user));
            body.put("model", model);
            body.put("messages", msgs);
            body.put("temperature", 0.1);
            body.put("max_completion_tokens", 2048);
            if (model.startsWith("openai/")) body.put("reasoning_effort", "low");
        } catch (Exception e) {
            throw new IOException("Couldn't build request");
        }
        HttpURLConnection h = (HttpURLConnection) new URL(URL_CHAT).openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(60000);
        h.setRequestProperty("Authorization", "Bearer " + apiKey);
        h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream out = h.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = h.getResponseCode();
        String resp = read(code >= 400 ? h.getErrorStream() : h.getInputStream());
        h.disconnect();
        if (code >= 400) {
            String msg = resp;
            try { msg = new JSONObject(resp).getJSONObject("error").getString("message"); }
            catch (Exception ignored) { }
            if (code == 404 || msg.contains("decommissioned") || msg.contains("does not exist")) throw new ModelGone(msg);
            if (code == 401) throw new IOException("Groq key was rejected. Check it on the Rooms tab.");
            if (code == 429) throw new IOException("Groq free limit reached. Try again in a bit.");
            throw new IOException("AI error " + code + ": " + msg);
        }
        try {
            return new JSONObject(resp).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").optString("content", "").trim();
        } catch (Exception e) {
            throw new IOException("Unexpected reply from Groq");
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream i = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
