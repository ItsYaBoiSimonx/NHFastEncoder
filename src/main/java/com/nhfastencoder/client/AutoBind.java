package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.util.EnumChatFormatting;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.ICraftingHandler;

/**
 * Guesses machine + circuit bindings from interface names, e.g. "LCR [3]" -> Large Chemical Reactor, circuit 3, and
 * "Mixing [2]" -> Mixer, circuit 2. A name without a circuit means circuit 0. Guesses are only suggestions: the player
 * confirms or denies each one in {@link GuiAutoBind}.
 */
public final class AutoBind {

    public enum State {
        UNDECIDED,
        ACCEPT,
        DENY
    }

    public static final class Suggestion {

        public final InterfaceRef ref;
        /** The interface's name as shown, and the part of it used as the machine name. */
        public final String interfaceName, label;
        public final int circuit;
        public final List<String> machines;
        public int choice;
        public State state = State.UNDECIDED;

        Suggestion(InterfaceRef ref, String interfaceName, String label, int circuit, List<String> machines) {
            this.ref = ref;
            this.interfaceName = interfaceName;
            this.label = label;
            this.circuit = circuit;
            this.machines = machines;
        }

        public Target target() {
            return new Target(machines.get(choice), circuit);
        }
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

    private AutoBind() {}

    // ---------------------------------------------------------------- parsing

    /** Returns {label, circuit} for an interface name. */
    public static Object[] parse(String name) {
        String n = EnumChatFormatting.getTextWithoutFormattingCodes(name == null ? "" : name)
            .trim();
        Matcher m = BRACKETED.matcher(n);
        if (m.matches()) {
            String num = m.group(2) != null ? m.group(2) : m.group(3);
            return new Object[] { m.group(1)
                .trim(), clampCircuit(num) };
        }
        m = SUFFIXED.matcher(n);
        // A bare trailing number is the circuit too ("EBF 2"), but only if it can be one (0-24).
        if (m.matches() && (m.group(2) != null || Integer.parseInt(m.group(3)) <= 24)) {
            return new Object[] { m.group(1)
                .trim(), clampCircuit(m.group(3)) };
        }
        return new Object[] { n, 0 };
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

    /**
     * Every machine name a pattern could be bound under: each NEI recipe type (under the name you gave it, if you
     * renamed it) plus every machine already in use.
     */
    public static List<String> machineNames() {
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        List<ICraftingHandler> handlers = new ArrayList<>(GuiCraftingRecipe.craftinghandlers);
        handlers.addAll(GuiCraftingRecipe.serialCraftingHandlers);
        for (ICraftingHandler h : handlers) {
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

    public static Result suggest(GuiInterfaceTerminal gui) {
        Result res = new Result();
        List<String> machines = machineNames();
        List<InterfaceRef> seen = new ArrayList<>();
        for (InterfaceTerminalAccess.Entry e : InterfaceTerminalAccess.entries(gui)) {
            InterfaceRef ref = e.toRef();
            if (seen.stream()
                .anyMatch(r -> same(r, ref))) continue;
            seen.add(ref);

            String shown = EnumChatFormatting.getTextWithoutFormattingCodes(e.name == null ? "" : e.name);
            Object[] parsed = parse(shown);
            String label = (String) parsed[0];
            int circuit = (Integer) parsed[1];

            List<String> ranked = new ArrayList<>();
            List<Integer> scores = new ArrayList<>();
            for (String m : machines) {
                int s = score(label, m);
                if (s >= THRESHOLD) {
                    ranked.add(m);
                    scores.add(s);
                }
            }
            if (ranked.isEmpty()) {
                res.unrecognised++;
                continue;
            }
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < ranked.size(); i++) order.add(i);
            order.sort(
                Comparator.comparingInt((Integer i) -> -scores.get(i))
                    .thenComparingInt(
                        i -> ranked.get(i)
                            .length()));
            List<String> options = new ArrayList<>();
            for (int i : order) {
                if (ModData.isDenied(ref, new Target(ranked.get(i), circuit))) continue;
                options.add(ranked.get(i));
                if (options.size() >= MAX_OPTIONS) break;
            }
            if (options.isEmpty()) {
                res.denied++;
                continue;
            }
            InterfaceRef bound = ModData.getBinding(new Target(options.get(0), circuit));
            if (bound != null && same(bound, ref)) {
                res.alreadyBound++;
                continue;
            }
            InterfaceRef clean = new InterfaceRef(ref.x, ref.y, ref.z, ref.dim, ref.side, shown);
            res.suggestions.add(new Suggestion(clean, shown, label, circuit, options));
        }
        return res;
    }

    public static boolean same(InterfaceRef a, InterfaceRef b) {
        return a.x == b.x && a.y == b.y && a.z == b.z && a.dim == b.dim && a.side == b.side;
    }
}
