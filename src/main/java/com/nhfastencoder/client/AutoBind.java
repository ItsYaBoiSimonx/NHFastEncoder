package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.util.EnumChatFormatting;

import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.ICraftingHandler;

/**
 * Guesses machine + circuit bindings from interface names, e.g. "LCR [3]" -> Large Chemical Reactor, circuit 3, and
 * "Mixing [2]" -> Mixer, circuit 2. A name without a circuit means circuit 0. Words in brackets can name a mold or
 * extruder shape: "Extruder (Gear)" -> Extruder with the Gear shape. Guesses are only suggestions: the player confirms
 * or denies each one in {@link GuiAutoBind}.
 */
public final class AutoBind {

    public enum State {
        UNDECIDED,
        ACCEPT,
        DENY
    }

    public static final class Suggestion {

        public final InterfaceRef ref;
        /** The interface's name as shown. */
        public final String interfaceName;
        public final List<Target> options;
        public int choice;
        public State state = State.UNDECIDED;

        public Suggestion(InterfaceRef ref, String interfaceName, List<Target> options) {
            this.ref = ref;
            this.interfaceName = interfaceName;
            this.options = options;
        }

        public Target target() {
            return options.get(choice);
        }
    }

    /** An interface name taken apart. */
    public static final class Parsed {

        /** The name without its circuit, e.g. "Extruder (Gear)". */
        public String name;
        /** The words before the brackets and in them ("Extruder", "Gear"), or null if there are none. */
        public String label, inBrackets;
        public int circuit;
    }

    public static final class Result {

        public final List<Suggestion> suggestions = new ArrayList<>();
        public int alreadyBound, unrecognised, denied;
    }

    /** Lowest score still offered. Exact name = 100, initials = 90, word matches up to 90. */
    private static final int THRESHOLD = 50;
    private static final int MAX_OPTIONS = 4;

    /** "LCR [3]", "LCR (3)", "LCR {3}", "LCR #3", "LCR [c3]" */
    private static final Pattern BRACKETED = Pattern
        .compile("^(.*?)\\s*(?:[\\[({]\\s*(?:c(?:ircuit)?\\s*)?(\\d{1,2})\\s*[\\])}]|#\\s*(\\d{1,2}))\\s*$");
    /** "LCR c3", "LCR circuit 3", "LCR 3" */
    private static final Pattern SUFFIXED = Pattern.compile("^(.*?)\\s+(c(?:ircuit)?\\s*)?(\\d{1,2})\\s*$");

    /** "Extruder (Gear)", "Extruder [Small Gear]" */
    private static final Pattern WORDS_IN_BRACKETS = Pattern
        .compile("^(.*?)\\s*[\\[({]\\s*([^\\])}]*\\p{L}[^\\])}]*?)\\s*[\\])}]\\s*$");

    private AutoBind() {}

    // ---------------------------------------------------------------- parsing

    public static Parsed parse(String name) {
        Parsed p = new Parsed();
        p.name = EnumChatFormatting.getTextWithoutFormattingCodes(name == null ? "" : name)
            .trim();
        Matcher m = BRACKETED.matcher(p.name);
        if (m.matches()) {
            p.name = m.group(1)
                .trim();
            p.circuit = clampCircuit(m.group(2) != null ? m.group(2) : m.group(3));
        } else {
            m = SUFFIXED.matcher(p.name);
            // A bare trailing number is the circuit too ("EBF 2"), but only if it can be one (0-24).
            if (m.matches() && (m.group(2) != null || Integer.parseInt(m.group(3)) <= 24)) {
                p.name = m.group(1)
                    .trim();
                p.circuit = clampCircuit(m.group(3));
            }
        }
        m = WORDS_IN_BRACKETS.matcher(p.name);
        if (m.matches()) {
            p.label = m.group(1)
                .trim();
            p.inBrackets = m.group(2)
                .trim();
        }
        return p;
    }

    private static int clampCircuit(String s) {
        int c = Integer.parseInt(s);
        return c >= 0 && c <= 24 ? c : 0;
    }

    // ---------------------------------------------------------------- matching

    /** How well an interface label names a machine, 0 (not at all) to 100 (same name). */
    public static int score(String label, String machine) {
        String[] lt = words(label), mt = words(machine);
        if (lt.length == 0 || mt.length == 0) return 0;
        if (String.join(" ", lt)
            .equals(String.join(" ", mt))) return 100;

        // "LCR" -> Large Chemical Reactor, "EBF" -> Electric Blast Furnace
        if (lt.length == 1 && lt[0].length() >= 2) {
            StringBuilder ini = new StringBuilder();
            for (String w : mt) ini.append(w.charAt(0));
            if (lt[0].equals(ini.toString())) return 90;
        }

        // Every word of the label must match its own word of the machine name: "Chem Reactor", "Mixing" -> Mixer.
        boolean[] used = new boolean[mt.length];
        int quality = 0;
        for (String w : lt) {
            int best = -1, bestQ = 0;
            for (int j = 0; j < mt.length; j++) {
                if (used[j]) continue;
                int q = wordMatch(w, mt[j]);
                if (q > bestQ) {
                    bestQ = q;
                    best = j;
                }
            }
            if (best < 0) return 0;
            used[best] = true;
            quality += bestQ;
        }
        // Prefer machines whose name the label covers best ("Mixing" -> "Mixer" over "Large Mixing Vessel").
        return 40 + 30 * lt.length / mt.length + quality / lt.length / 5;
    }

    private static int wordMatch(String a, String b) {
        if (a.equals(b)) return 100;
        int min = Math.min(a.length(), b.length());
        if (min >= 3 && (a.startsWith(b) || b.startsWith(a))) return 80;
        int p = 0;
        while (p < min && a.charAt(p) == b.charAt(p)) p++;
        return p >= 3 && p * 10 >= min * 6 ? 60 : 0; // "mixing" / "mixer"
    }

    /** Lower-case words. Numbers count: a number left in the name has to be in the machine's name too. */
    private static String[] words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.toLowerCase(Locale.ROOT)
            .split("[^a-z0-9]+")) {
            if (!w.isEmpty()) out.add(w);
        }
        return out.toArray(new String[0]);
    }

    /** Every recipe type NEI knows. */
    public static List<ICraftingHandler> handlers() {
        List<ICraftingHandler> handlers = new ArrayList<>(GuiCraftingRecipe.craftinghandlers);
        handlers.addAll(GuiCraftingRecipe.serialCraftingHandlers);
        return handlers;
    }

    /**
     * Every machine name a pattern could be bound under: each NEI recipe type (under the name you gave it, if you
     * renamed it) plus every machine already in use.
     */
    public static List<String> machineNames() {
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (ICraftingHandler h : handlers()) {
            try {
                String recipeName = h.getRecipeName();
                if (recipeName == null || recipeName.trim()
                    .isEmpty()) continue;
                String handlerName = GuiRecipeTab.getHandlerInfo(h)
                    .getHandlerName();
                set.add(ModData.defaultMachine(handlerName, recipeName.trim()));
            } catch (Throwable ignored) {}
        }
        set.addAll(ModData.machineByHandler.values());
        for (Target t : ModData.knownTargets()) set.add(t.machine);
        set.remove("");
        return new ArrayList<>(set);
    }

    // ---------------------------------------------------------------- suggestions

    /** What an interface name could mean, best first. */
    public static List<Target> guesses(String interfaceName, List<String> machines) {
        Parsed p = parse(interfaceName);
        Map<Target, Integer> scores = new LinkedHashMap<>();
        for (String m : machines) {
            if (p.label != null) {
                int s = score(p.label, m);
                String mold = s >= THRESHOLD ? Molds.byName(m, p.inBrackets) : "";
                // Both halves of the name fit, so this beats a machine that only fits the whole.
                if (!mold.isEmpty()) scores.put(new Target(m, p.circuit, mold), s + 10);
            }
            int s = score(p.name, m);
            if (s >= THRESHOLD) scores.put(new Target(m, p.circuit, ""), s);
        }
        if (scores.isEmpty() && p.label != null) {
            // The brackets hold something else, like the tier in "LCR (EV)".
            for (String m : machines) {
                int s = score(p.label, m);
                if (s >= THRESHOLD) scores.put(new Target(m, p.circuit, ""), s);
            }
        }
        List<Target> out = new ArrayList<>(scores.keySet());
        out.sort(
            Comparator.comparingInt((Target t) -> -scores.get(t))
                .thenComparingInt(t -> t.machine.length()));
        return out;
    }

    /**
     * How well an interface's name fits a target: 2 = names it, 1 = right machine without saying which mold, 0 = no.
     */
    public static int fits(String interfaceName, Target t) {
        Parsed p = parse(interfaceName);
        if (p.circuit != t.circuit) return 0;
        boolean whole = score(p.name, t.machine) >= THRESHOLD;
        if (p.label == null) return !whole ? 0 : t.mold.isEmpty() ? 2 : 1;
        if (score(p.label, t.machine) < THRESHOLD) return whole && t.mold.isEmpty() ? 2 : 0;
        String mold = Molds.byName(t.machine, p.inBrackets);
        if (mold.isEmpty()) return t.mold.isEmpty() ? 2 : 1;
        return mold.equals(t.mold) ? 2 : 0;
    }

    public static Result suggest(List<InterfaceTerminalAccess.Entry> entries) {
        Result res = new Result();
        List<String> machines = machineNames();
        List<InterfaceRef> seen = new ArrayList<>();
        for (InterfaceTerminalAccess.Entry e : entries) {
            InterfaceRef ref = e.toCleanRef();
            if (seen.stream()
                .anyMatch(r -> same(r, ref))) continue;
            seen.add(ref);

            List<Target> all = guesses(ref.name, machines);
            if (all.isEmpty()) {
                res.unrecognised++;
                continue;
            }
            List<Target> options = new ArrayList<>();
            for (Target t : all) {
                if (!ModData.isDenied(ref, t)) options.add(t);
                if (options.size() >= MAX_OPTIONS) break;
            }
            if (options.isEmpty()) res.denied++;
            else if (ModData.isBoundTo(options.get(0), ref)) res.alreadyBound++;
            else res.suggestions.add(new Suggestion(ref, ref.name, options));
        }
        return res;
    }

    public static boolean same(InterfaceRef a, InterfaceRef b) {
        return a.x == b.x && a.y == b.y && a.z == b.z && a.dim == b.dim && a.side == b.side;
    }
}
