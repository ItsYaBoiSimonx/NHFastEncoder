package com.nhfastencoder.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import com.nhfastencoder.client.KnownPatterns.Decoded;
import com.nhfastencoder.client.KnownPatterns.Part;

import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.ICraftingHandler;

/**
 * Looks through every pattern the Interface Terminal shows for things that are probably mistakes. Duplicates,
 * ingredients nothing makes and loops are found straight away. Whether a pattern is in the right machine means looking
 * its recipe up in NEI, so that is done bit by bit by {@link #work}.
 */
public final class Checkup {

    public enum Kind {

        DUPLICATE("Duplicates"),
        MACHINE("Wrong machine"),
        SOURCE("No source"),
        LOOP("Loops");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /** One pattern or item in a problem's details. */
    public static final class Line {

        public final ItemStack icon;
        public final String text, sub;
        /** Where the pattern is, or null if this is an item to look up in NEI. */
        public final InterfaceRef ref;
        public final int slot;

        Line(ItemStack icon, String text, String sub, InterfaceRef ref, int slot) {
            this.icon = icon;
            this.text = text;
            this.sub = sub;
            this.ref = ref;
            this.slot = slot;
        }
    }

    public static final class Problem {

        public final Kind kind;
        /** Stays the same between checks, to remember that it was hidden. */
        public final String id;
        public final ItemStack icon;
        public String title, sub, explanation;
        /** Often done on purpose. */
        public boolean minor;
        public final List<Line> lines = new ArrayList<>();

        Problem(Kind kind, String id, ItemStack icon, String title) {
            this.kind = kind;
            this.id = id;
            this.icon = icon;
            this.title = title;
        }
    }

    /** A pattern in an interface. */
    private static final class Placed {

        final Decoded pattern;
        final InterfaceRef ref;
        final int slot;

        Placed(Decoded pattern, InterfaceRef ref, int slot) {
            this.pattern = pattern;
            this.ref = ref;
            this.slot = slot;
        }

        Part main() {
            return pattern.outputs.get(0);
        }

        Line line(String sub) {
            return new Line(main().stack, where(ref), sub, ref, slot);
        }
    }

    private final Map<Kind, List<Problem>> problems = new HashMap<>();
    private final List<Placed> placed = new ArrayList<>();
    /** output key -> patterns making it, as main output or byproduct */
    private final Map<String, List<Placed>> makers = new HashMap<>();
    /** Patterns in interfaces no machine is bound to, whose machine can't be checked. */
    public int unbound;
    /** Patterns whose recipe NEI doesn't have. */
    public int unknown;

    private final Deque<Runnable> todo = new ArrayDeque<>();
    private int toCheck, checked;
    private final Map<String, List<Target>> lookups = new HashMap<>();
    private Map<String, List<ICraftingHandler>> handlers;

    public Checkup(List<InterfaceTerminalAccess.Entry> entries) {
        for (Kind k : Kind.values()) problems.put(k, new ArrayList<>());
        List<InterfaceRef> seen = new ArrayList<>();
        for (InterfaceTerminalAccess.Entry e : entries) {
            // The outputs of a P2P tunnel show the same patterns as its input.
            if (e.inv == null || e.p2pOutput) continue;
            InterfaceRef ref = e.toCleanRef();
            if (seen.stream()
                .anyMatch(r -> AutoBind.same(r, ref))) continue;
            seen.add(ref);
            for (int i = 0; i < e.inv.getSizeInventory(); i++) {
                ItemStack s = e.inv.getStackInSlot(i);
                if (!EncodeRunner.isEncodedPattern(s) || s.getTagCompound() == null) continue;
                Decoded d = KnownPatterns.decode(s);
                if (d.outputs.isEmpty() || d.inputs.isEmpty()) continue;
                Placed p = new Placed(d, ref, i);
                placed.add(p);
                for (Part o : d.outputs) {
                    List<Placed> l = makers.computeIfAbsent(o.key, k -> new ArrayList<>());
                    if (!l.contains(p)) l.add(p);
                }
            }
        }
        findDuplicates();
        findNoSource();
        findLoops();
        planMachines();
    }

    public int patterns() {
        return placed.size();
    }

    public List<Problem> of(Kind kind) {
        return problems.get(kind);
    }

    private static String where(InterfaceRef ref) {
        return ref.name.isEmpty() ? "Unnamed interface" : ref.name;
    }

    private static String at(InterfaceRef ref) {
        return ref.x + ", " + ref.y + ", " + ref.z;
    }

    /** "4x Iron Dust + 1000x Oxygen", the first few parts. */
    private static String list(List<Part> parts) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < Math.min(3, parts.size()); i++) l.add(
            parts.get(i).amount + "x "
                + parts.get(i)
                    .name());
        return String.join(" + ", l) + (parts.size() > 3 ? " + " + (parts.size() - 3) + " more" : "");
    }

    // ---------------------------------------------------------------- duplicates

    /** What a pattern uses and makes, with or without the amounts. */
    private static String signature(Decoded d, boolean amounts) {
        TreeSet<String> in = new TreeSet<>(), out = new TreeSet<>();
        for (Part p : d.inputs) in.add(p.exactKey() + (amounts ? "x" + p.amount : ""));
        for (Part p : d.outputs) out.add(p.exactKey() + (amounts ? "x" + p.amount : ""));
        return d.crafting + "|" + in + "->" + out;
    }

    private void findDuplicates() {
        Map<String, List<Placed>> byMain = new LinkedHashMap<>();
        for (Placed p : placed) byMain.computeIfAbsent(
            p.main()
                .exactKey(),
            k -> new ArrayList<>())
            .add(p);
        for (Map.Entry<String, List<Placed>> e : byMain.entrySet()) {
            List<Placed> l = e.getValue();
            if (l.size() < 2) continue;
            Set<String> exact = new HashSet<>(), loose = new HashSet<>();
            for (Placed p : l) {
                exact.add(signature(p.pattern, true));
                loose.add(signature(p.pattern, false));
            }
            Part main = l.get(0)
                .main();
            Problem b = new Problem(Kind.DUPLICATE, "dup|" + e.getKey(), main.stack, main.name());
            if (exact.size() == 1) {
                b.minor = true;
                b.sub = "same pattern " + l.size() + " times";
                b.explanation = "The same pattern is in " + l.size()
                    + " places. That's fine if these machines should share the work.";
            } else if (loose.size() == 1) {
                b.sub = exact.size() + " sizes of one recipe";
                b.explanation = "One recipe was encoded with different multipliers. Keep the size you want.";
            } else {
                b.sub = loose.size() + " different recipes";
                b.explanation = "Different recipes make this. AE2 chooses one by interface priority, so it may not use the one you want.";
            }
            for (Placed p : l) b.lines.add(p.line("from " + list(p.pattern.inputs)));
            of(Kind.DUPLICATE).add(b);
        }
        sort(Kind.DUPLICATE);
    }

    private void sort(Kind kind) {
        of(kind).sort(
            Comparator.comparing((Problem p) -> p.minor)
                .thenComparing(p -> kind == Kind.SOURCE ? -p.lines.size() : 0)
                .thenComparing(p -> p.title, String.CASE_INSENSITIVE_ORDER));
    }

    // ---------------------------------------------------------------- ingredients nothing makes

    private static List<Integer> ores(Part p) {
        List<Integer> l = new ArrayList<>();
        if (p.key.startsWith("i:")) for (int id : OreDictionary.getOreIDs(p.stack)) l.add(id);
        return l;
    }

    private void findNoSource() {
        Set<Integer> madeOres = new HashSet<>();
        for (Placed p : placed) for (Part o : p.pattern.outputs) madeOres.addAll(ores(o));
        Map<String, Problem> found = new LinkedHashMap<>();
        for (Placed p : placed) {
            Set<String> once = new HashSet<>();
            for (Part in : p.pattern.inputs) {
                if (makers.containsKey(in.key) || !once.add(in.key)) continue;
                // A crafting pattern with substitutions on takes anything of the same kind.
                if (p.pattern.crafting && p.pattern.substitute && !Collections.disjoint(ores(in), madeOres)) continue;
                found.computeIfAbsent(
                    in.key,
                    k -> new Problem(Kind.SOURCE, Missing.hideKey(k), in.stack, in.name())).lines.add(
                        new Line(
                            p.main().stack,
                            "For " + p.main()
                                .name(),
                            "in " + where(p.ref),
                            p.ref,
                            p.slot));
            }
        }
        for (Problem b : found.values()) {
            b.sub = "needed by " + Ui.plural(b.lines.size(), "pattern");
            b.explanation = "No pattern makes this, so crafting stops when your stock runs out. Hide it if you supply it another way.";
            b.lines.add(0, new Line(b.icon, "Show its recipes", "in NEI", null, -1));
            of(Kind.SOURCE).add(b);
        }
        sort(Kind.SOURCE);
    }

    // ---------------------------------------------------------------- loops

    /**
     * Finds items that can only be made from themselves, however long the way round. Two items that make each other
     * while one of them also has another source (blocks and ingots) are listed as minor.
     */
    private void findLoops() {
        // An item can be started from nothing if no pattern makes it (it's supplied), or some pattern for it only
        // needs items that can.
        Set<String> can = new HashSet<>();
        List<Placed> rest = new ArrayList<>(placed);
        for (boolean changed = true; changed;) {
            changed = false;
            List<Placed> later = new ArrayList<>();
            for (Placed p : rest) {
                boolean ok = true;
                for (Part in : p.pattern.inputs) if (makers.containsKey(in.key) && !can.contains(in.key)) {
                    ok = false;
                    break;
                }
                if (!ok) {
                    later.add(p);
                    continue;
                }
                for (Part o : p.pattern.outputs) can.add(o.key);
                changed = true;
            }
            rest = later;
        }

        Set<String> done = new HashSet<>();
        // Among the rest, follow what each item needs until it comes back to itself.
        Map<String, List<Placed>> stuck = new LinkedHashMap<>();
        for (Placed p : rest) for (Part o : p.pattern.outputs) {
            if (!can.contains(o.key)) stuck.computeIfAbsent(o.key, k -> new ArrayList<>())
                .add(p);
        }
        for (String start : stuck.keySet()) {
            if (done.contains(start)) continue;
            List<String> keys = new ArrayList<>();
            List<Placed> loop = shortestLoop(start, stuck, can, keys);
            if (loop == null) continue;
            done.addAll(keys);
            Problem b = loop(loop, keys);
            if (b == null) continue;
            b.sub = keys.size() == 1 ? "needs itself" : "loop of " + keys.size();
            b.explanation = keys.size() == 1
                ? "The only pattern for this uses it up as well. AE2 can't start without some in stock."
                : "These are only made from each other. AE2 can't start without some in stock, or another pattern for one of them.";
        }

        // A makes B and B makes A, with another way in.
        for (Placed p : placed) {
            String a = p.main().key;
            for (Part in : p.pattern.inputs) {
                if (in.key.equals(a) || done.contains(a) && done.contains(in.key)) continue;
                if (a.compareTo(in.key) > 0) continue; // the other direction finds it
                for (Placed q : makers.getOrDefault(in.key, Collections.emptyList())) {
                    if (!q.main().key.equals(in.key) || !uses(q, a)) continue;
                    List<Placed> two = new ArrayList<>();
                    two.add(p);
                    two.add(q);
                    List<String> keys = new ArrayList<>();
                    keys.add(a);
                    keys.add(in.key);
                    Problem b = loop(two, keys);
                    if (b != null) {
                        b.minor = true;
                        b.sub = "make each other";
                        b.explanation = "Each is made from the other, but there is another way to get them. Usually fine, like blocks and ingots.";
                    }
                    break;
                }
            }
        }
        sort(Kind.LOOP);
    }

    private static boolean uses(Placed p, String key) {
        for (Part in : p.pattern.inputs) if (in.key.equals(key)) return true;
        return false;
    }

    /** Adds a loop, unless the same items are already listed (then null). */
    private Problem loop(List<Placed> loop, List<String> keys) {
        String id = "loop|" + new TreeSet<>(keys);
        for (Problem o : of(Kind.LOOP)) if (o.id.equals(id)) return null;
        List<String> names = new ArrayList<>();
        ItemStack icon = null;
        for (int i = 0; i < keys.size(); i++) {
            for (Part o : loop.get(i).pattern.outputs) if (o.key.equals(keys.get(i))) {
                names.add(o.name());
                if (icon == null) icon = o.stack;
                break;
            }
        }
        Problem b = new Problem(Kind.LOOP, id, icon, String.join(" > ", names));
        for (int i = 0; i < loop.size(); i++) {
            Placed p = loop.get(i);
            Part made = p.main();
            for (Part o : p.pattern.outputs) if (o.key.equals(keys.get(i))) made = o;
            String needs = names.get(i) + " needs " + names.get((i + 1) % names.size());
            b.lines.add(new Line(made.stack, needs, "in " + where(p.ref), p.ref, p.slot));
        }
        of(Kind.LOOP).add(b);
        return b;
    }

    /**
     * Breadth first from an item back to itself, through what its patterns need. Returns the patterns on the way and
     * fills in what each one makes; null if the item isn't in a loop.
     */
    private static List<Placed> shortestLoop(String start, Map<String, List<Placed>> stuck, Set<String> can,
        List<String> keys) {
        Map<String, Placed> via = new HashMap<>();
        Map<String, String> from = new HashMap<>();
        Deque<String> next = new ArrayDeque<>();
        next.add(start);
        while (!next.isEmpty()) {
            String item = next.poll();
            for (Placed p : stuck.getOrDefault(item, Collections.emptyList())) {
                for (Part in : p.pattern.inputs) {
                    if (can.contains(in.key) || !stuck.containsKey(in.key)) continue;
                    if (in.key.equals(start)) {
                        List<Placed> loop = new ArrayList<>();
                        loop.add(p);
                        keys.add(item);
                        for (String k = item; !k.equals(start); k = from.get(k)) {
                            loop.add(0, via.get(k));
                            keys.add(0, from.get(k));
                        }
                        return loop;
                    }
                    if (from.containsKey(in.key)) continue;
                    from.put(in.key, item);
                    via.put(in.key, p);
                    next.add(in.key);
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- wrong machine

    private void planMachines() {
        for (Placed p : placed) {
            List<Target> bound = ModData.boundTo(p.ref);
            if (bound.isEmpty()) {
                unbound++;
                continue;
            }
            toCheck++;
            todo.add(() -> checkMachine(p, bound));
        }
    }

    public boolean working() {
        return !todo.isEmpty();
    }

    /** Part of the patterns whose machine has been checked, 0-100. */
    public int percent() {
        return toCheck == 0 ? 100 : checked * 100 / toCheck;
    }

    /** Goes on looking up recipes for about this long. */
    public void work(int millis) {
        long end = System.nanoTime() + millis * 1_000_000L;
        while (!todo.isEmpty() && System.nanoTime() < end) {
            todo.poll()
                .run();
        }
    }

    private Map<String, List<ICraftingHandler>> handlers() {
        if (handlers == null) {
            handlers = new LinkedHashMap<>();
            for (ICraftingHandler h : AutoBind.handlers()) {
                try {
                    String name = h.getRecipeName();
                    if (name == null || name.trim()
                        .isEmpty()) continue;
                    String m = ModData.defaultMachine(
                        GuiRecipeTab.getHandlerInfo(h)
                            .getHandlerName(),
                        name.trim());
                    handlers.computeIfAbsent(m, k -> new ArrayList<>())
                        .add(h);
                } catch (Throwable ignored) {}
            }
        }
        return handlers;
    }

    /** Every setup of this machine that the pattern's recipe runs in. */
    private List<Target> find(Decoded d, String machine, boolean strict) {
        return lookups.computeIfAbsent(machine + "|" + strict + "|" + signature(d, false), k -> {
            Set<Target> found = new LinkedHashSet<>();
            for (ICraftingHandler h : handlers().getOrDefault(machine, Collections.emptyList())) {
                found.addAll(RecipeCapture.targets(h, machine, d, strict));
            }
            return new ArrayList<>(found);
        });
    }

    private static boolean fits(Collection<Target> found, List<Target> bound) {
        for (Target f : found) for (Target b : bound) {
            if (b.equals(f) || b.equals(f.anyMold())) return true;
        }
        return false;
    }

    private void checkMachine(Placed p, List<Target> bound) {
        Set<Target> found = new LinkedHashSet<>();
        Set<String> machines = new LinkedHashSet<>();
        for (Target b : bound) machines.add(b.machine);
        for (String m : machines) found.addAll(find(p.pattern, m, false));
        if (fits(found, bound)) {
            checked++;
        } else if (!found.isEmpty()) {
            checked++;
            wrong(p, bound, new ArrayList<>(found));
        } else {
            // Not made in this machine at all: see where it is made, one machine at a time.
            List<String> others = new ArrayList<>(handlers().keySet());
            others.removeAll(machines);
            todo.addFirst(() -> searchElsewhere(p, bound, others, 0, new ArrayList<>()));
        }
    }

    private void searchElsewhere(Placed p, List<Target> bound, List<String> machines, int next, List<Target> found) {
        if (next < machines.size()) {
            found.addAll(find(p.pattern, machines.get(next), true));
            todo.addFirst(() -> searchElsewhere(p, bound, machines, next + 1, found));
            return;
        }
        checked++;
        if (found.isEmpty()) unknown++;
        else wrong(p, bound, found);
    }

    private void wrong(Placed p, List<Target> bound, List<Target> found) {
        Part main = p.main();
        Problem b = new Problem(
            Kind.MACHINE,
            "machine|" + p.ref.x
                + ","
                + p.ref.y
                + ","
                + p.ref.z
                + ","
                + p.ref.dim
                + ","
                + p.ref.side
                + "|"
                + signature(p.pattern, false).hashCode(),
            main.stack,
            main.name());
        b.sub = "in " + where(p.ref);
        List<String> is = new ArrayList<>(), needs = new ArrayList<>();
        for (Target t : bound) if (is.size() < 3) is.add(t.longName());
        for (Target t : found) if (needs.size() < 4) needs.add(t.longName());
        b.explanation = "This interface feeds " + String.join(" and ", is)
            + ". The recipe runs in "
            + String.join(", or ", needs)
            + (found.size() > 4 ? ", and others" : "")
            + ".";
        b.lines.add(p.line(at(p.ref)));
        for (Target t : found) for (InterfaceRef r : ModData.routes(t)) {
            boolean listed = false;
            for (Line l : b.lines) listed |= AutoBind.same(l.ref, r);
            if (!listed && b.lines.size() < 12)
                b.lines.add(new Line(main.stack, "Should be in " + where(r), at(r) + ", for " + t.shortName(), r, -1));
        }
        of(Kind.MACHINE).add(b);
        sort(Kind.MACHINE);
    }
}
