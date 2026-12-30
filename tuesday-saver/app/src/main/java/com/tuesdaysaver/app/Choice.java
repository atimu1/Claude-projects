package com.tuesdaysaver.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Something T-Life makes you pick, and what you want picked. */
final class Choice {
    static final String SEVEN = "7-Eleven", SPEEDWAY = "Speedway";
    String question = "", from = "", shot = "";
    List<String> options = new ArrayList<>();
    /** One of the options, or "" to ask. */
    String pick = "";
    /** Waiting for an answer this week. */
    boolean waiting;
    /** Between whole perks (T-Life keeps only one), not between options inside one. */
    boolean perks;

    /** The same question next time: the same options, in any order. */
    String key() {
        List<String> l = new ArrayList<>();
        for (String o : options) l.add(Rules.norm(o));
        l.sort(null);
        return String.join("|", l);
    }

    String id() { return Integer.toHexString(key().hashCode()); }

    static Choice stores() {
        Choice c = new Choice();
        c.question = "7-Eleven or Speedway";
        c.options = new ArrayList<>(Arrays.asList(SEVEN, SPEEDWAY));
        c.pick = SEVEN;
        c.perks = true;
        return c;
    }
}
