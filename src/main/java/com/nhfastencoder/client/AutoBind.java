package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import appeng.api.stacks.AEItemKey;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;

/**
 * Guesses machine + circuit bindings from provider names, e.g. "LCR [3]" -> Large Chemical Reactor, circuit 3, and
 * "Mixing [2]" -> Mixer, circuit 2. A name without a circuit means circuit 0. Words in brackets can name a mold or
 * extruder shape: "Extruder (Gear)" -> Extruder with the Gear shape. "All" instead of a circuit, as in "Assembler --
 * all", means a machine that gets its circuit from the patterns, see {@link SetupItems}. Guesses are only suggestions: the player confirms
 * or denies each one in {@link GuiAutoBind}.
 */
public final class AutoBind {

    public enum State {
        UNDECIDED,
        ACCEPT,
        DENY
    }

    public static final class Suggestion {

        public final ProviderRef ref;
        /** The provider's name as shown. */
        public final String providerName;
        public final List<Target> options;
        public int choice;
        public State state = State.UNDECIDED;

        public Suggestion(ProviderRef ref, String providerName, List<Target> options) {
            this.ref = ref;
            this.providerName = providerName;
            this.options = options;
        }

        public Target target() {
            return options.get(choice);
        }
    }

    /** An provider name taken apart. */
    public static final class Parsed {

        /** The name without its circuit, e.g. "Extruder (Gear)". */
        public String name;
        /** The words before the brackets and in them ("Extruder", "Gear"), or null if there are none. */
        public String label, inBrackets;
        /** 0 if the name has none, {@link Target#ALL} if it says all circuits. */
        public int circuit;

        public boolean all() {
            return circuit == Target.ALL;
        }
    }

    public static final class Result {

        public final List<Suggestion> suggestions = new ArrayList<>();
        public int alreadyBound, unrecognised, denied;
    }

    /** Lowest score still offered. Exact name = 100, initials = 90, word matches up to 90. */
    private static final int THRESHOLD = 50;
    private static final int MAX_OPTIONS = 4;
    /** GregTech's circuits go up to this on 1.20.1. */
    private static final int MAX_CIRCUIT = 32;

    /** "LCR [3]", "LCR (3)", "LCR {3}", "LCR #3", "LCR [c3]" */
    private static final Pattern BRACKETED = Pattern
        .compile("^(.*?)\\s*(?:[\\[({]\\s*(?:c(?:ircuit)?\\s*)?(\\d{1,2})\\s*[\\])}]|#\\s*(\\d{1,2}))\\s*$");
    /** "LCR c3", "LCR circuit 3", "LCR 3" */
    private static final Pattern SUFFIXED = Pattern.compile("^(.*?)\\s+(c(?:ircuit)?\\s*)?(\\d{1,2})\\s*$");

    /** "Assembler -- all", "Assembler [any]", "Assembler: all circuits", "Assembler *" */
    private static final Pattern ALL = Pattern.compile(
        "^(.*?[\\p{L}\\p{N})\\]}])(?:\\s*[^\\p{L}\\p{N}\\s)\\]}*]+\\s*|\\s+)"
            + "(?:(?:c|circuits?)\\s*)?(?:all|any|every|\\*)(?:\\s*(?:c|circuits?))?\\s*[\\])}]?\\s*$",
        Pattern.CASE_INSENSITIVE);

    /** "Extruder (Gear)", "Extruder [Small Gear]" */
    private static final Pattern WORDS_IN_BRACKETS = Pattern
        .compile("^(.*?)\\s*[\\[({]\\s*([^\\])}]*\\p{L}[^\\])}]*?)\\s*[\\])}]\\s*$");

    private AutoBind() {}

    // ---------------------------------------------------------------- parsing

    public static Parsed parse(String name) {
        Parsed p = new Parsed();
        p.name = Keys.plain(name);
        Matcher m = ALL.matcher(p.name);
        if (m.matches() && SetupItems.available()) {
            p.name = m.group(1)
                .trim();
            p.circuit = Target.ALL;
        } else if ((m = BRACKETED.matcher(p.name)).matches()) {
            p.name = m.group(1)
                .trim();
            p.circuit = clampCircuit(m.group(2) != null ? m.group(2) : m.group(3));
        } else {
            m = SUFFIXED.matcher(p.name);
            // A bare trailing number is the circuit too ("EBF 2"), but only if it can be one (0-32).
            if (m.matches() && (m.group(2) != null || Integer.parseInt(m.group(3)) <= MAX_CIRCUIT)) {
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
        return c >= 0 && c <= MAX_CIRCUIT ? c : 0;
    }

    // ---------------------------------------------------------------- matching

    /** How well a provider label names a machine, 0 (not at all) to 100 (same name). */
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

    // ---------------------------------------------------------------- machines

    /** Lower-case machine name -> its EMI category; and item id -> the machines it works as. */
    private static Map<String, EmiRecipeCategory> categories;
    private static Map<String, List<String>> byItem;

    /** Called when EMI reloads, and when a machine was renamed. */
    public static void forgetMachines() {
        categories = null;
        byItem = null;
    }

    private static void loadMachines() {
        if (categories != null && !categories.isEmpty()) return;
        Map<String, EmiRecipeCategory> cats = new HashMap<>();
        Map<String, List<String>> items = new HashMap<>();
        for (EmiRecipeCategory c : EmiApi.getRecipeManager()
            .getCategories()) {
            try {
                String name = machine(c);
                if (name.isEmpty()) continue;
                cats.putIfAbsent(name.toLowerCase(Locale.ROOT), c);
                for (EmiIngredient i : EmiApi.getRecipeManager()
                    .getWorkstations(c)) {
                    for (EmiStack s : i.getEmiStacks()) {
                        List<String> l = items.computeIfAbsent(
                            s.getId()
                                .toString(),
                            k -> new ArrayList<>());
                        if (!l.contains(name)) l.add(name);
                    }
                }
            } catch (RuntimeException ignored) {}
        }
        categories = cats;
        byItem = items;
    }

    private static String machine(EmiRecipeCategory c) {
        return ModData.defaultMachine(
            c.getId()
                .toString(),
            Keys.plain(
                c.getName()
                    .getString()));
    }

    /** The recipe type behind a machine name, or null. */
    public static EmiRecipeCategory category(String machine) {
        loadMachines();
        return categories.get(machine.toLowerCase(Locale.ROOT));
    }

    /**
     * Every machine name a pattern could be bound under: each EMI recipe type (under the name you gave it, if you
     * renamed it) plus every machine already in use.
     */
    public static List<String> machineNames() {
        loadMachines();
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (EmiRecipeCategory c : categories.values()) set.add(machine(c));
        for (Target t : ModData.knownTargets()) set.add(t.machine);
        set.remove("");
        return new ArrayList<>(set);
    }

    /**
     * What a provider's machine can do, going by its icon: AE2 shows the machine next to a provider that has no name
     * of its own. Setups that queued recipes need come first.
     */
    private static List<Target> byIcon(AEItemKey icon) {
        loadMachines();
        List<String> names = icon == null ? null
            : byItem.get(
                icon.getId()
                    .toString());
        if (names == null) return List.of();
        List<Target> known = ModData.knownTargets(), out = new ArrayList<>(), rest = new ArrayList<>();
        for (String m : names) {
            for (Target t : known) if (t.machine.equalsIgnoreCase(m)) out.add(t);
            rest.add(new Target(m, 0, ""));
        }
        out.sort(
            Comparator.comparing(
                (Target t) -> !ModData.routes(t)
                    .isEmpty()));
        for (Target t : rest) if (!out.contains(t)) out.add(t);
        return out;
    }

    // ---------------------------------------------------------------- suggestions

    /** What a provider name could mean, best first. */
    public static List<Target> guesses(String providerName, List<String> machines) {
        Parsed p = parse(providerName);
        Map<Target, Integer> scores = new LinkedHashMap<>();
        for (String m : machines) {
            if (p.all() && !takesAll(m)) continue;
            if (p.label != null && !p.all()) {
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
                if (p.all() && !takesAll(m)) continue;
                int s = score(p.label, m);
                if (s >= THRESHOLD) scores.put(new Target(m, p.circuit, ""), s);
            }
        }
        List<Target> out = new ArrayList<>(scores.keySet());
        out.sort(
            Comparator.comparingInt((Target t) -> -scores.get(t))
                .thenComparingInt(t -> t.machine.length()));
        // Nothing said about circuits could also mean all of them.
        if (!out.isEmpty() && p.circuit == 0 && p.label == null && !p.name.matches(".*\\d") && takesAll(out.get(0).machine))
            out.add(1, out.get(0)
                .all());
        return out;
    }

    /**
     * How well a provider's name fits a target: 2 = names it, 1 = right machine without saying which mold, 0 = no.
     */
    public static int fits(String providerName, Target t) {
        Parsed p = parse(providerName);
        if (p.all() || t.isAll()) {
            boolean machine = score(p.name, t.machine) >= THRESHOLD
                || p.label != null && score(p.label, t.machine) >= THRESHOLD;
            return !machine || !p.all() && p.circuit > 0 ? 0 : p.all() && t.isAll() ? 2 : 1;
        }
        if (p.circuit != t.circuit) return 0;
        boolean whole = score(p.name, t.machine) >= THRESHOLD;
        if (p.label == null) return !whole ? 0 : t.mold.isEmpty() ? 2 : 1;
        if (score(p.label, t.machine) < THRESHOLD) return whole && t.mold.isEmpty() ? 2 : 0;
        String mold = Molds.byName(t.machine, p.inBrackets);
        if (mold.isEmpty()) return t.mold.isEmpty() ? 2 : 1;
        return mold.equals(t.mold) ? 2 : 0;
    }

    /** Whether this machine can be bound with all circuits: not for AE2's crafting patterns, which carry no circuit. */
    public static boolean takesAll(String machine) {
        if (!SetupItems.available()) return false;
        EmiRecipeCategory c = category(machine);
        return c == null || !c.getId()
            .getNamespace()
            .equals("minecraft");
    }

    /**
     * What clicking this provider binds when a machine is selected: the machine itself, but with all circuits if the
     * provider's name says so.
     */
    public static Target meant(Target t, ProviderRef ref) {
        return !t.isAll() && parse(ref.name).all() && takesAll(t.machine) && fits(ref.name, t) > 0 ? t.all() : t;
    }

    public static Result suggest(List<ProviderAccess.Entry> entries) {
        Result res = new Result();
        List<String> machines = machineNames();
        for (ProviderAccess.Entry e : entries) {
            ProviderRef ref = e.ref;

            List<Target> all = guesses(ref.name, machines);
            for (Target t : byIcon(e.icon)) if (!all.contains(t)) all.add(t);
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
}
