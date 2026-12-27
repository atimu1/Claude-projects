package com.edgegestures.app;

import java.util.HashSet;
import java.util.Set;

/**
 * Turns raw volume-button presses into double presses, triple presses, holds and combos.
 * Plain Java with no Android in it, so it can be tested on a computer.
 *
 * Patterns: "D" / "U" are taps of volume down / up, "_" is a hold.
 * DD, DDD, UU, UUU, UD, DU, D_, U_ and B_ (both held together).
 */
final class KeyLogic {
    static final char DOWN = 'D', UP = 'U';

    interface Host {
        /** Is something set for this pattern right now? */
        boolean mapped(String pattern);
        void fire(String pattern);
        /** An ordinary press nothing is set for: change the volume as usual. */
        void plain(char key);
        void later(Runnable r, long ms);
        void cancel(Runnable r);
    }

    private static final String[] TAPS = {"DD", "DDD", "UU", "UUU", "UD", "DU"};

    private final Host host;
    long holdMs = 900;
    long gapMs = 350;

    private final Set<Character> held = new HashSet<>();
    private final StringBuilder taps = new StringBuilder();
    /** This press already did something (a hold or a combo), so letting go is not a tap. */
    private boolean used;
    private char holdKey;

    private final Runnable resolve = this::resolve;
    private final Runnable hold = this::holdReached;
    private final Runnable both = this::bothReached;
    private final Runnable repeat = this::repeat;

    KeyLogic(Host host) { this.host = host; }

    /** Should presses of this button come here at all? If not, the phone handles them untouched. */
    boolean wants(char key) {
        for (String p : TAPS) if (p.indexOf(key) >= 0 && host.mapped(p)) return true;
        return host.mapped(key + "_") || host.mapped("B_");
    }

    void down(char key) {
        if (!held.add(key)) return;   // a repeat of a button that is already down
        host.cancel(resolve);
        if (held.size() == 2) {
            host.cancel(hold);
            host.cancel(repeat);
            taps.setLength(0);
            if (!used && host.mapped("B_")) host.later(both, holdMs);
            used = true;
            return;
        }
        used = false;
        holdKey = key;
        host.later(hold, holdMs);
    }

    void up(char key) {
        if (!held.remove(key)) return;
        host.cancel(hold);
        host.cancel(both);
        host.cancel(repeat);
        if (used) return;
        taps.append(key);
        if (couldGrow()) host.later(resolve, gapMs);
        else resolve();
    }

    void reset() {
        host.cancel(resolve);
        host.cancel(hold);
        host.cancel(both);
        host.cancel(repeat);
        held.clear();
        taps.setLength(0);
        used = false;
    }

    /** Could one more press still turn this into something that is set? */
    private boolean couldGrow() {
        String t = taps.toString();
        for (String p : TAPS) if (p.length() > t.length() && p.startsWith(t) && host.mapped(p)) return true;
        return false;
    }

    private void resolve() {
        String t = taps.toString();
        taps.setLength(0);
        if (t.isEmpty()) return;
        if (host.mapped(t)) { host.fire(t); return; }
        for (int i = 0; i < t.length(); i++) host.plain(t.charAt(i));
    }

    private void holdReached() {
        flushTaps();
        used = true;
        if (host.mapped(holdKey + "_")) host.fire(holdKey + "_");
        else repeat();
    }

    private void bothReached() { host.fire("B_"); }

    /** Holding a button with no hold action keeps moving the volume, like it normally does. */
    private void repeat() {
        host.plain(holdKey);
        host.later(repeat, 90);
    }

    /** Taps just before a hold were ordinary presses. */
    private void flushTaps() {
        for (int i = 0; i < taps.length(); i++) host.plain(taps.charAt(i));
        taps.setLength(0);
    }
}
