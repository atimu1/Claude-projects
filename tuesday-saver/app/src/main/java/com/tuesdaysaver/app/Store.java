package com.tuesdaysaver.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What was saved each week, what's coming, and how the last run went. Stays on the phone. */
final class Store {
    private static final int WEEKS = 12;
    private final SharedPreferences p;

    Store(Context c) { p = c.getSharedPreferences("store", Context.MODE_PRIVATE); }

    static LocalDate week() { return Rules.tuesday(System.currentTimeMillis()); }

    private static JSONArray write(Collection<Perk> l) {
        JSONArray a = new JSONArray();
        try {
            for (Perk k : l) a.put(new JSONObject().put("n", k.name).put("d", k.detail).put("e", k.ends).put("s", k.state)
                    .put("b", k.brand).put("o", k.offer).put("m", k.more).put("by", k.by).put("k", k.kind).put("c", k.cents).put("i", k.id));
        } catch (JSONException ignored) { }
        return a;
    }

    private static List<Perk> read(String s) {
        List<Perk> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Perk k = new Perk(o.optString("n"), o.optString("d"), o.optString("e"), o.optString("s"));
                k.brand = o.optString("b");
                k.offer = o.optString("o");
                k.more = o.optString("m");
                k.by = o.optString("by");
                k.kind = o.optInt("k", -1);
                k.cents = o.optInt("c");
                k.id = o.optString("i");
                out.add(k);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    List<Perk> perks(LocalDate tuesday) { return read(p.getString("w:" + tuesday, "[]")); }

    /** What you need to know after a run, or "" if there's nothing. Choices are asked separately. */
    private static String alert(Brain b, List<Perk> all) {
        if (b.problem.equals("Stopped")) return "";
        List<String> out = new ArrayList<>(), unsure = new ArrayList<>();
        if (!b.problem.isEmpty()) out.add(b.problem + ".");
        for (Perk k : all) {
            if (Perk.RETRY.equals(k.more)) out.add("Shell gas discount didn't go through" + (b.shellNote.isEmpty() ? "." : ": " + b.shellNote + "."));
            if (Perk.UNSURE.equals(k.state)) unsure.add(k.title());
            if (Perk.TODAY.equals(k.more) && !Perk.PASSED.equals(k.state) && LocalDate.now(Rules.NY).toString().compareTo(k.by) <= 0)
                out.add(k.title() + " has to be used by " + Lines.day(LocalDate.parse(k.by)) + ".");
        }
        if (!unsure.isEmpty()) out.add("Couldn't confirm these were saved: " + String.join(", ", unsure) + ".");
        return String.join(" ", out);
    }

    /** What this week's runs have settled, so the next one goes only for the rest. */
    Brain.Known known(LocalDate t) {
        Brain.Known k = new Brain.Known();
        k.loaded = loaded(t);
        k.gas = gas();
        k.shellLeft = shellLeft(t);
        k.choices.addAll(choices());
        for (Perk x : perks(t)) {
            boolean shellToDo = x.kind() == Perk.GAS && k.gas && !k.loaded && k.shellLeft > 0;
            boolean saved = Perk.SAVED.equals(x.state) && !shellToDo && (!x.brand.isEmpty() || !x.offer.isEmpty() || !x.by.isEmpty());
            if (saved || Perk.PASSED.equals(x.state) || (Perk.YOU.equals(x.state) && Perk.READY.equals(x.more) && !shellToDo)) k.have.add(x.id());
            if (Perk.SAVED.equals(x.state) && x.kind() == Perk.SNACK) k.sevenSaved = true;
        }
        return k;
    }

    // ---- choices

    List<Choice> choices() {
        List<Choice> out = choices(p.getString("choices", "[]"));
        for (Choice c : out) if (c.key().equals(Choice.stores().key())) return out;
        out.add(0, Choice.stores());
        return out;
    }

    static List<Choice> choices(String json) {
        List<Choice> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Choice c = new Choice();
                c.question = o.optString("q");
                c.from = o.optString("f");
                c.shot = o.optString("shot");
                c.pick = o.optString("pick");
                c.waiting = o.optBoolean("w");
                c.perks = o.optBoolean("p");
                JSONArray l = o.getJSONArray("o");
                for (int k = 0; k < l.length(); k++) c.options.add(l.getString(k));
                out.add(c);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    private static JSONArray json(List<Choice> l) {
        JSONArray a = new JSONArray();
        try {
            for (Choice c : l) a.put(new JSONObject().put("q", c.question).put("f", c.from).put("shot", c.shot).put("pick", c.pick)
                    .put("w", c.waiting).put("p", c.perks).put("o", new JSONArray(c.options)));
        } catch (JSONException ignored) { }
        return a;
    }

    /** New questions join the list; one that's known just waits for its answer again. */
    private void ask(List<Choice> asks, boolean whole) {
        List<Choice> all = choices();
        if (whole) for (Choice c : all) c.waiting = false;   // a run cut short may not have got to it
        for (Choice a : asks) {
            all.removeIf(c -> c.key().equals(a.key()));
            all.add(0, a);
        }
        while (all.size() > 30) all.remove(all.size() - 1);
        p.edit().putString("choices", json(all).toString()).apply();
    }

    /** Your answer; pick = "" goes back to asking. True if that means there's something to go back and save. */
    boolean pick(String id, String pick) {
        List<Choice> all = choices();
        boolean again = false;
        for (Choice c : all) if (c.id().equals(id) && (pick.isEmpty() || c.options.contains(pick))) {
            again = c.waiting && !pick.isEmpty();
            c.pick = pick;
            if (!pick.isEmpty()) c.waiting = false;
        }
        SharedPreferences.Editor e = p.edit().putString("choices", json(all).toString());
        if (again) {
            LocalDate t = week();
            List<Perk> l = perks(t);
            l.removeIf(k -> Perk.PASSED.equals(k.state) || Perk.CHOOSE.equals(k.more));
            e.putString("w:" + t, write(l).toString()).remove("done").remove("snooze").remove("tries:" + t).putBoolean("answered", true);
        }
        e.commit();
        return again;
    }

    /** You answered something, so a run is wanted even if the automatic one is off or done. */
    boolean answered() { return p.getBoolean("answered", false); }
    void answered(boolean v) { p.edit().putBoolean("answered", v).commit(); }

    boolean gas() { return p.getBoolean("gas", true); }
    void gas(boolean v) { p.edit().putBoolean("gas", v).apply(); }

    Set<String> told() { return new java.util.HashSet<>(p.getStringSet("told", new java.util.HashSet<>())); }
    void told(Set<String> s) { p.edit().putStringSet("told", s).apply(); }

    String alert() { return p.getString("alert", ""); }

    int shellLeft(LocalDate t) { return Brain.SHELL_TRIES - p.getInt("shell:" + t, 0); }
    void shellTried(LocalDate t) { p.edit().putInt("shell:" + t, p.getInt("shell:" + t, 0) + 1).commit(); }
    void shellAgain(LocalDate t) { p.edit().remove("shell:" + t).apply(); }

    // ---- two phones

    boolean shared() { return p.getBoolean("shared", false); }
    void shared(boolean v) { p.edit().putBoolean("shared", v).apply(); }
    String key() {
        String k = p.getString("key", "");
        if (k.isEmpty()) { k = Link.newKey(); p.edit().putString("key", k).commit(); }
        return k;
    }
    String status() {
        try {
            return new JSONObject().put("ran", ran()).put("alert", alert()).put("done", done(week())).put("week", week().toString())
                    .put("perks", write(perks(week()))).put("choices", json(choices())).toString();
        } catch (JSONException e) { return "{}"; }
    }

    String spareCode() { return p.getString("spare", ""); }
    void spareCode(String s) { p.edit().putString("spare", s).remove("spareSaid").remove("spareSeen").remove("spareTold").apply(); }
    void spareSaw(String s) { p.edit().putString("spareSaid", s).putLong("spareSeen", System.currentTimeMillis()).apply(); }
    long spareSeen() { return p.getLong("spareSeen", 0); }
    long spareTold() { return p.getLong("spareTold", 0); }
    void spareTold(long v) { p.edit().putLong("spareTold", v).apply(); }
    JSONObject spare() {
        try { return new JSONObject(p.getString("spareSaid", "{}")); } catch (JSONException e) { return new JSONObject(); }
    }

    boolean loaded(LocalDate t) {
        for (Perk k : perks(t)) if (Perk.LOADED.equals(k.more)) return true;
        return false;
    }

    /** What you can still use, most important first: food, gas, 7-Eleven, the rest; soonest to run out first. */
    List<Perk> live() {
        LocalDate now = week(), today = LocalDate.now(Rules.NY);
        List<Perk> out = new ArrayList<>();
        for (LocalDate t : weeks()) for (Perk k : perks(t)) {
            if (Perk.DRAWING.equals(k.state) || Perk.PASSED.equals(k.state) || (k.by.isEmpty() ? !t.equals(now) : today.toString().compareTo(k.by) > 0)) continue;
            out.add(k);
        }
        java.util.Set<String> mine = new java.util.HashSet<>();
        for (Perk k : out) mine.add(k.id());
        if (!spareCode().isEmpty()) for (Perk k : read(String.valueOf(spare().optJSONArray("perks")))) {
            if (mine.contains(k.id()) || Perk.DRAWING.equals(k.state) || Perk.PASSED.equals(k.state)) continue;
            if (k.by.isEmpty() ? !now.toString().equals(spare().optString("week")) : today.toString().compareTo(k.by) > 0) continue;
            k.far = true;
            out.add(k);
        }
        return sort(out);
    }

    static List<Perk> sort(List<Perk> l) {
        l.sort((a, b) -> a.kind() != b.kind() ? a.kind() - b.kind() : (a.by.isEmpty() ? "9" : a.by).compareTo(b.by.isEmpty() ? "9" : b.by));
        return l;
    }

    /** Next Tuesday's lineup from the repo's next.json, once somebody has posted it. */
    List<Perk> next() { return week().plusWeeks(1).toString().equals(p.getString("nextFor", "")) ? sort(read(p.getString("next", "[]"))) : new ArrayList<>(); }
    String nextFrom() { return p.getString("nextFrom", ""); }
    void next(String tuesday, String from, List<Perk> l) {
        p.edit().putString("nextFor", tuesday).putString("nextFrom", from).putString("next", write(l).toString()).apply();
    }

    static int count(List<Perk> l, String state) {
        int n = 0;
        for (Perk k : l) if (state.equals(k.state)) n++;
        return n;
    }

    /** Weeks with something in them, newest first. */
    List<LocalDate> weeks() {
        TreeSet<LocalDate> t = new TreeSet<>();
        for (String k : p.getAll().keySet()) if (k.startsWith("w:")) t.add(LocalDate.parse(k.substring(2)));
        return new ArrayList<>(t.descendingSet());
    }

    /** Adds a run's results to that Tuesday; a perk once seen as saved stays saved. */
    void finish(LocalDate tuesday, Brain b) {
        List<Perk> all = perks(tuesday);
        for (Perk o : all) if (o.detail.isEmpty() && o.id.isEmpty()) {   // from before cards were split into name and offer
            String[] n = Rules.split(o.name);
            o.name = n[0];
            o.detail = n[1];
        }
        for (Perk k : b.perks.values()) {
            Perk old = null;
            for (Perk o : all) if (o.id().equals(k.id())) old = o;
            if (old == null && !k.brand.isEmpty()) for (Perk o : all) if (o.title().equals(k.title()) && o.what().equals(k.what())) old = o;
            if (old != null) {   // the newer look knows more, but never forgets that it was saved or loaded
                if (Perk.SAVED.equals(old.state)) { k.state = old.state; if (Perk.READY.equals(k.more)) k.more = old.more; }
                if (Perk.LOADED.equals(old.more)) k.more = old.more;
                if (k.by.isEmpty()) k.by = old.by;
                if (k.ends.isEmpty()) k.ends = old.ends;
                if (k.brand.isEmpty()) { k.brand = old.brand; k.offer = old.offer; k.kind = old.kind; k.cents = old.cents; }
                all.set(all.indexOf(old), k);
            } else all.add(k);
        }
        ask(b.asks, b.problem.isEmpty());
        SharedPreferences.Editor e = p.edit().putBoolean("answered", false);
        if (!all.isEmpty()) e.putString("w:" + tuesday, write(all).toString());
        if (!b.soon.isEmpty()) e.putString("soon", write(b.soon.values()).toString()).putString("soonWeek", tuesday.toString());
        e.putLong("ran", System.currentTimeMillis()).putString("problem", b.problem).putString("alert", alert(b, all)).putString("log", b.log.toString());
        if (b.problem.isEmpty()) e.putString("done", tuesday.toString());
        else e.putInt("tries:" + tuesday, tries(tuesday) + 1).putLong("snooze", System.currentTimeMillis() + 45 * 60000);
        e.apply();
        List<LocalDate> w = weeks();
        for (int i = WEEKS; i < w.size(); i++) p.edit().remove("w:" + w.get(i)).remove("tries:" + w.get(i)).remove("shell:" + w.get(i)).apply();
    }

    List<Perk> soon() { return week().toString().equals(p.getString("soonWeek", "")) ? read(p.getString("soon", "[]")) : new ArrayList<>(); }

    boolean done(LocalDate t) { return t.toString().equals(p.getString("done", "")); }
    int tries(LocalDate t) { return p.getInt("tries:" + t, 0); }
    long ran() { return p.getLong("ran", 0); }
    String problem() { return p.getString("problem", ""); }
    String log() { return p.getString("log", ""); }
    long snooze() { return p.getLong("snooze", 0); }
    void snooze(long until) { p.edit().putLong("snooze", until).apply(); }

    /** Headlines: name = title, detail = link. */
    List<Perk> news() { return read(p.getString("news", "[]")); }
    long newsAt() { return p.getLong("newsAt", 0); }
    void newsTried() { p.edit().putLong("newsAt", System.currentTimeMillis()).apply(); }
    void news(List<Perk> l) { p.edit().putString("news", write(l).toString()).apply(); }

    boolean auto() { return p.getBoolean("auto", true); }
    void auto(boolean v) { p.edit().putBoolean("auto", v).apply(); }
    boolean wake() { return p.getBoolean("wake", false); }
    void wake(boolean v) { p.edit().putBoolean("wake", v).apply(); }
    /** 5 to 22, New York time. */
    int hour() { return p.getInt("hour", 9); }
    void hour(int h) { p.edit().putInt("hour", h).apply(); }
}
