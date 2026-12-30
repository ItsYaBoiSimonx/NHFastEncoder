package com.nhfastencoder.client;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads what is typed into a multiplier box: a number ("64", "x64", "1.5k"), a product ("9*64") or the amount wanted of
 * the main output ("=1000"), rounded up to whole recipe runs.
 */
public final class Multiplier {

    public static final int MAX = 1_000_000;
    private static final Pattern FACTOR = Pattern.compile("(\\d{1,10}(?:\\.\\d{1,3})?)([km]?)");

    private Multiplier() {}

    /** The multiplier the text means for this recipe, or -1 if it isn't one. */
    public static int parse(String text, QueuedRecipe r) {
        String s = text.toLowerCase(Locale.ROOT)
            .replaceAll("[\\s,_]", "");
        boolean amount = s.startsWith("=");
        if (amount || s.startsWith("x")) s = s.substring(1);
        if (s.isEmpty()) return -1;
        double value = 1;
        for (String f : s.split("[x*]", -1)) {
            Matcher m = FACTOR.matcher(f);
            if (!m.matches()) return -1;
            double n = Double.parseDouble(m.group(1));
            value *= m.group(2)
                .equals("k") ? n * 1000
                    : m.group(2)
                        .equals("m") ? n * 1_000_000 : n;
        }
        if (value <= 0) return -1;
        if (amount) value = Math.ceil(value / mainAmount(r));
        return clamp(Math.round(value), r);
    }

    /** Keeps a multiplier in range: at least 1, and no amount in the pattern larger than AE2 can hold. */
    public static int clamp(long value, QueuedRecipe r) {
        long largest = 1;
        for (long a : r.inputAmounts) largest = Math.max(largest, a);
        for (long a : r.outputAmounts) largest = Math.max(largest, a);
        return (int) Math.max(1, Math.min(value, Math.min(MAX, Integer.MAX_VALUE / largest)));
    }

    /** How much of the main output one run makes. */
    public static long mainAmount(QueuedRecipe r) {
        for (int i = 0; i < r.outputs.size(); i++)
            if (r.outputEnabled.get(i)) return Math.max(1, r.outputAmounts.get(i));
        return r.outputAmounts.isEmpty() ? 1 : Math.max(1, r.outputAmounts.get(0));
    }

    /** Characters worth typing into the box. */
    public static boolean accepts(char c) {
        return Character.isDigit(c) || "xX*=kKmM. ".indexOf(c) >= 0;
    }
}
