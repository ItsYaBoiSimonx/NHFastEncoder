package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;

import appeng.api.stacks.AEItemKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;

/**
 * Machines on the left, providers on the right: pick a machine, then click the providers its patterns go to. Opened
 * from the Pattern Access Terminal and returns to it; AE2 supports reopening its terminal like this (NEI does it).
 */
public class GuiBindings extends UiScreen {

    private static final int ROW_H = 24;
    private static final int TO_BIND = 0, IN_USE = 1, ALL = 2;
    private static final String[] FILTERS = { "To bind", "In use", "All" };

    /** An provider in the right-hand list. */
    private static final class Prov {

        ProviderRef ref;
        AEItemKey icon;
        int free, slots;
        /** False for a provider that is bound but not in this terminal. */
        boolean present = true;
        int circuit;
        String sortName;
        /** 0-2, see {@link AutoBind#fits}. */
        int fit;
        boolean wasBound;
        List<Target> uses;
    }

    private final Screen parent;
    private final List<ProviderAccess.Entry> entries;
    private final ProviderRef highlighted;
    private final List<Prov> provs = new ArrayList<>();

    private final ScrollList machineList = new ScrollList(ROW_H), provList = new ScrollList(ROW_H);
    private final SearchBox machineSearch = new SearchBox("Search machines, circuits, molds");
    private final SearchBox provSearch = new SearchBox("Search providers");

    private int filter = -1;
    private final int[] counts = new int[3];
    private List<Target> machines = new ArrayList<>();
    private List<Prov> shown = new ArrayList<>();
    private int leftX, leftW, rightX, rightW, listY, listH;
    private FlatButton unbindAll;

    /**
     * @param highlighted the provider selected in the terminal, or null
     */
    public GuiBindings(Screen parent, List<ProviderAccess.Entry> entries, ProviderRef highlighted) {
        super("Bind machines to providers");
        this.parent = parent;
        this.entries = entries;
        this.highlighted = highlighted;
        for (ProviderAccess.Entry e : entries) {
            Prov i = new Prov();
            i.ref = e.ref;
            i.icon = e.icon;
            i.slots = e.slots();
            i.free = e.free();
            provs.add(i);
        }
        for (Prov i : provs) {
            AutoBind.Parsed p = AutoBind.parse(i.ref.name);
            i.circuit = p.circuit;
            i.sortName = p.name;
        }
        lists.add(machineList);
        lists.add(provList);
        searches.add(machineSearch);
        searches.add(provSearch);
    }

    @Override
    protected void init() {
        layout(580, 420);
        AutoBind.forgetMachines();
        leftX = px + PAD;
        leftW = (pw - PAD * 3) * 46 / 100;
        rightX = leftX + leftW + PAD;
        rightW = px + pw - PAD - rightX;
        int top = py + HEADER + 6;
        machineSearch.place(leftX, top, leftW);
        provSearch.place(rightX, top, rightW);
        listY = top + 36;
        listH = py + ph - FOOTER - 2 - listY;
        machineList.place(leftX, listY, leftW, listH);
        provList.place(rightX, listY, rightW, listH);

        button(1, leftX, footerY(), 80, "Auto-bind", FlatButton.Kind.NORMAL);
        unbindAll = button(2, rightX, footerY(), 80, "Unbind all", FlatButton.Kind.DANGER);
        button(0, px + pw - PAD - 60, footerY(), 60, "Done", FlatButton.Kind.PRIMARY);

        if (filter < 0) {
            countFilters();
            filter = counts[TO_BIND] > 0 ? TO_BIND : counts[IN_USE] > 0 ? IN_USE : ALL;
            rebuildMachines();
            // Start on something in the list; the terminal's machine may not need binding.
            if (filter == TO_BIND && Selection.get() != null && !needsBinding(Selection.get())) Selection.set(null);
            rebuildMachines();
            for (Target t : machines) if (Selection.get() == null && passes(t)) Selection.set(t);
        }
        rebuildMachines();
        rebuildInterfaces(true); // also after Auto-bind, which returns here
        machineList.reveal(machines.indexOf(Selection.get()));
    }

    // ---------------------------------------------------------------- lists

    private static boolean inUse(Target t) {
        return ModData.waiting(t) > 0 || ModData.queued(t) > 0;
    }

    private static boolean needsBinding(Target t) {
        return inUse(t) && ModData.routes(t)
            .isEmpty();
    }

    private static List<Target> allTargets() {
        TreeSet<Target> set = new TreeSet<>(ModData.knownTargets());
        // One provider can also take every mold, so offer that next to the single molds.
        for (Target t : new ArrayList<>(set)) {
            set.add(t.anyMold());
            if (AutoBind.takesAll(t.machine)) set.add(t.all());
        }
        // Unbinding a machine nothing is queued for would otherwise make it vanish before it can be bound again.
        if (Selection.get() != null) set.add(Selection.get());
        return new ArrayList<>(set);
    }

    private void countFilters() {
        counts[0] = counts[1] = counts[2] = 0;
        for (Target t : allTargets()) {
            counts[ALL]++;
            if (inUse(t)) counts[IN_USE]++;
            if (needsBinding(t)) counts[TO_BIND]++;
        }
    }

    private void rebuildMachines() {
        countFilters();
        machines = new ArrayList<>();
        List<Target> all = allTargets();
        TreeSet<String> shownMachines = new TreeSet<>();
        for (Target t : all) if (passes(t)) {
            shownMachines.add(t.machine + "|" + t.circuit);
            shownMachines.add(t.machine + "|" + Target.ALL);
        }
        for (Target t : all) {
            // Keep the "all circuits" and "any mold" rows beside the rest, and the selected row in place after binding it.
            boolean any = (t.isAll() || t.mold.isEmpty() && hasMolds(all, t)) && shownMachines.contains(t.machine + "|" + t.circuit);
            if (!passes(t) && !any && !t.equals(Selection.get())) continue;
            if (machineSearch.matches(t.longName() + " " + t.setup() + " " + String.join(" ", Molds.fullNames(t.mold))))
                machines.add(t);
        }
        machineList.setCount(machines.size());
    }

    private boolean passes(Target t) {
        return filter == ALL || (filter == IN_USE ? inUse(t) : needsBinding(t));
    }

    private static boolean hasMolds(List<Target> all, Target t) {
        for (Target o : all) {
            if (!o.mold.isEmpty() && o.circuit == t.circuit && o.machine.equals(t.machine)) return true;
        }
        return false;
    }

    /** Refilters the providers, and with {@code sort} puts the bound and best-fitting ones first. */
    private void rebuildInterfaces(boolean sort) {
        Target t = Selection.get();
        if (sort) {
            provs.removeIf(i -> !i.present);
            if (t != null) {
                for (ProviderRef ref : ModData.getBindings(t)) {
                    boolean found = false;
                    for (Prov i : provs) found |= ProviderRef.same(i.ref, ref);
                    if (found) continue;
                    Prov i = new Prov();
                    i.ref = ref;
                    i.present = false;
                    i.sortName = ref.name;
                    provs.add(i);
                }
            }
            for (Prov i : provs) {
                i.fit = t == null || !i.present ? 0 : AutoBind.fits(i.ref.name, t);
                i.wasBound = t != null && ModData.isBoundTo(t, i.ref);
            }
            provs.sort((a, b) -> {
                if (a.wasBound != b.wasBound) return a.wasBound ? -1 : 1;
                if (a.fit != b.fit) return b.fit - a.fit;
                int c = String.CASE_INSENSITIVE_ORDER.compare(a.sortName, b.sortName);
                return c != 0 ? c : a.circuit - b.circuit;
            });
        }
        shown = new ArrayList<>();
        for (Prov i : provs) {
            i.uses = ModData.boundTo(i.ref);
            StringBuilder uses = new StringBuilder(i.ref.name);
            for (Target u : i.uses) uses.append(' ')
                .append(u.longName());
            if (provSearch.matches(uses.toString())) shown.add(i);
        }
        provList.setCount(shown.size());
        if (sort) {
            provList.top();
            if (highlighted != null) {
                for (int k = 0; k < shown.size(); k++) if (ProviderRef.same(shown.get(k).ref, highlighted)) {
                    provList.reveal(k);
                }
            }
        }
    }

    @Override
    protected void searchChanged() {
        rebuildMachines();
        rebuildInterfaces(false);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected String summary() {
        return counts[TO_BIND] == 0 ? "Everything in use is bound" : counts[TO_BIND] + " still to bind";
    }

    @Override
    protected void drawContents(int mx, int my) {
        machineSearch.draw(graphics, mx, my);
        provSearch.draw(graphics, mx, my);

        int fx = leftX;
        for (int i = 0; i < 3; i++) {
            int w = filterW(i);
            boolean on = i == filter, over = Ui.in(mx, my, fx, listY - 17, w, 14);
            Ui.round(fx, listY - 17, w, 14, on ? Ui.ROW_SELECTED : over ? Ui.CONTROL_HOVER : Ui.ROW);
            String n = " " + counts[i];
            int color = on ? Ui.TEXT : Ui.MUTED;
            Ui.text(FILTERS[i], fx + 5, listY - 14, color);
            Ui.text(
                n,
                fx + 5 + Ui.width(FILTERS[i]),
                listY - 14,
                i == TO_BIND && counts[i] > 0 ? Ui.AMBER : on ? Ui.ACCENT : Ui.FAINT);
            fx += w + 3;
        }

        Target t = Selection.get();
        String head = t == null ? "Pick a machine on the left" : "Patterns for " + label(t) + " go to:";
        Ui.text(Ui.fit(head, rightW), rightX, listY - 14, t == null ? Ui.MUTED : Ui.TEXT);

        Ui.round(leftX - 1, listY - 1, leftW + 2, listH + 2, Ui.INSET);
        Ui.round(rightX - 1, listY - 1, rightW + 2, listH + 2, Ui.INSET);
        drawMachines(mx, my);
        drawInterfaces(mx, my);
        unbindAll.active = t != null && !ModData.getBindings(t)
            .isEmpty();
    }

    private int filterW(int i) {
        return Ui.width(FILTERS[i] + " " + counts[i]) + 10;
    }

    private String label(Target t) {
        return t.mold.isEmpty() && hasMolds(allTargets(), t) ? t.machine + ", any mold" : t.longName();
    }

    private void drawMachines(int mx, int my) {
        if (machines.isEmpty()) {
            empty(
                leftX,
                leftW,
                counts[ALL] == 0 ? "No machines yet. Queue some recipes from your EMI favourites first."
                    : filter == TO_BIND ? "Nothing left to bind." : "Nothing matches.");
            return;
        }
        List<Target> all = allTargets();
        machineList.advance();
        int over = machineList.at(mx, my), w = machineList.rowW();
        Ui.clip(leftX, listY, leftW, listH);
        for (int i = machineList.first(); i < machineList.end(); i++) {
            Target t = machines.get(i);
            int y = machineList.rowY(i);
            boolean sel = t.equals(Selection.get());
            Ui.rect(leftX, y, w, ROW_H - 1, sel ? Ui.ROW_SELECTED : i == over ? Ui.ROW_HOVER : Ui.ROW);
            if (sel) Ui.rect(leftX, y, 2, ROW_H - 1, Ui.ACCENT);
            Ui.machine(t.machine, leftX + 5, y + 3);

            int right = leftX + w - 5;
            int bound = ModData.getBindings(t)
                .size();
            boolean viaAny = bound == 0 && !ModData.routes(t)
                .isEmpty();
            if (bound > 0) {
                Ui.check(right - 7, y + 4, Ui.GREEN);
                if (bound > 1) Ui.textRight(Integer.toString(bound), right - 10, y + 4, Ui.GREEN);
            } else if (viaAny) {
                Ui.check(right - 7, y + 4, Ui.FAINT);
            } else if (inUse(t)) {
                Ui.round(right - 6, y + 5, 5, 5, Ui.AMBER);
            }
            int waiting = ModData.waiting(t), queued = ModData.queued(t);
            String use = waiting > 0 ? waiting + " to upload" : queued > 0 ? queued + " queued" : "";
            Ui.textRight(use, right, y + 14, waiting > 0 ? Ui.AMBER : Ui.FAINT);

            int tx = leftX + 26;
            Ui.text(Ui.fit(t.machine, right - tx - (bound > 1 ? 24 : 12)), tx, y + 3, Ui.TEXT);
            boolean any = t.mold.isEmpty() && hasMolds(all, t);
            String setup = any ? "any mold" + (t.circuit == 0 ? "" : ", circuit " + t.circuit)
                : t.setupText();
            int sx = tx;
            AEItemKey mold = Molds.icon(t.mold);
            if (mold != null) {
                Ui.key(mold, sx, y + 12, 0.625f);
                sx += 13;
            }
            Ui.text(
                Ui.fit(setup, right - sx - Ui.width(use) - 6),
                sx,
                y + 13,
                t.mold.isEmpty() && t.circuit == 0 && !any ? Ui.FAINT : 0xFF9CC7F5);
        }
        Ui.unclip();
        machineList.drawBar(mx, my);
        if (over >= 0) machineTip(machines.get(over), mx, my);
    }

    private void machineTip(Target t, int mx, int my) {
        List<String> l = new ArrayList<>();
        l.add(label(t));
        if (t.isAll()) l.add(gray("Its patterns set the circuit, so one machine does every recipe"));
        for (String s : Molds.fullNames(t.mold)) l.add(gray("Needs " + s + " in the machine"));
        List<ProviderRef> refs = ModData.getBindings(t);
        if (!refs.isEmpty()) {
            l.add(ChatFormatting.GREEN + "Uploads to:");
            for (int i = 0; i < Math.min(8, refs.size()); i++) l.add(
                gray(
                    "  " + refs.get(i)
                        .describe()));
            if (refs.size() > 8) l.add(gray("  and " + (refs.size() - 8) + " more"));
        } else if (!ModData.routes(t)
            .isEmpty()) l.add(
                gray(
                    "Uses the providers bound to " + t.machine
                        + (ModData.needsSetupItems(t) ? " with all circuits" : " with any mold")));
        else l.add(ChatFormatting.YELLOW + "Not bound to a provider yet");
        tip(mx, my, l);
    }

    private void drawInterfaces(int mx, int my) {
        Target t = Selection.get();
        if (shown.isEmpty()) {
            empty(rightX, rightW, provs.isEmpty() ? "This terminal shows no providers." : "Nothing matches.");
            return;
        }
        provList.advance();
        int over = provList.at(mx, my), w = provList.rowW();
        List<ProviderRef> routes = t == null ? List.of() : ModData.routes(t);
        Ui.clip(rightX, listY, rightW, listH);
        for (int k = provList.first(); k < provList.end(); k++) {
            Prov i = shown.get(k);
            int y = provList.rowY(k);
            boolean bound = t != null && ModData.isBoundTo(t, i.ref);
            Ui.rect(rightX, y, w, ROW_H - 1, bound ? 0xFF1D3A2C : k == over ? Ui.ROW_HOVER : Ui.ROW);
            if (highlighted != null && ProviderRef.same(highlighted, i.ref)) {
                Ui.rect(rightX, y, 2, ROW_H - 1, Ui.GREEN);
            }

            // checkbox
            Ui.box(rightX + 6, y + 5, 13, 13, bound ? Ui.GREEN : Ui.INSET, bound ? Ui.GREEN : 0xFF566375);
            if (bound) Ui.check(rightX + 9, y + 8, 0xFF10221A);
            else if (uses(routes, i.ref)) Ui.check(rightX + 9, y + 8, Ui.MUTED); // through "all circuits" or "any mold"
            if (i.icon != null) Ui.key(i.icon, rightX + 24, y + 3);
            else Ui.round(rightX + 24, y + 3, 16, 16, Ui.CONTROL);

            int tx = rightX + 45, right = rightX + w - 5;
            int pill = i.fit == 2 && !bound ? Ui.pillRight("match", right, y + 1, Ui.ACCENT) + 4 : 0;
            String name = i.ref.name.isEmpty() ? "Unnamed provider" : i.ref.name;
            Ui.text(Ui.fit(name, right - tx - pill), tx, y + 3, i.present ? Ui.TEXT : Ui.MUTED);

            String slots = i.present ? i.free + " free" : "not in this terminal";
            Ui.textRight(slots, right, y + 13, i.present && i.free == 0 ? Ui.RED : i.present ? Ui.FAINT : Ui.AMBER);
            List<Target> others = new ArrayList<>(i.uses);
            others.remove(t);
            String sub = others.isEmpty() ? i.ref.place()
                : "for " + others.get(0)
                    .shortName() + (others.size() > 1 ? " +" + (others.size() - 1) : "");
            Ui.text(Ui.fit(sub, right - tx - Ui.width(slots) - 6), tx, y + 13, others.isEmpty() ? Ui.FAINT : Ui.MUTED);
        }
        Ui.unclip();
        provList.drawBar(mx, my);
        if (over >= 0) interfaceTip(shown.get(over), t, mx, my);
    }

    private static boolean uses(List<ProviderRef> routes, ProviderRef ref) {
        for (ProviderRef r : routes) if (ProviderRef.same(r, ref)) return true;
        return false;
    }

    private void interfaceTip(Prov i, Target t, int mx, int my) {
        List<String> l = new ArrayList<>();
        l.add(i.ref.name.isEmpty() ? "Unnamed provider" : i.ref.name);
        l.add(gray(i.ref.place()));
        l.add(gray(i.present ? i.free + " of " + i.slots + " pattern slots free" : "Not in this terminal's network"));
        for (int k = 0; k < Math.min(8, i.uses.size()); k++) l.add(
            gray(
                "Bound to " + i.uses.get(k)
                    .longName()));
        if (i.uses.size() > 8) l.add(gray("and " + (i.uses.size() - 8) + " more"));
        Target meant = t == null ? null : AutoBind.meant(t, i.ref);
        if (t != null && !ModData.isBoundTo(t, i.ref) && !meant.equals(t)) l.add(
            ChatFormatting.AQUA + (ModData.isBoundTo(meant, i.ref) ? "Already takes all circuits; click to show that row"
                : "Click to bind it to " + label(meant)));
        else if (t != null) l.add(
            ChatFormatting.AQUA
                + (ModData.isBoundTo(t, i.ref) ? "Click to unbind it from " : "Click to bind it to ")
                + label(t));
        tip(mx, my, l);
    }

    private void empty(int x, int w, String text) {
        int y = listY + 14;
        for (String line : Ui.wrap(text, w - 20)) {
            Ui.textCenter(line, x + w / 2, y, Ui.MUTED);
            y += 11;
        }
    }

    // ---------------------------------------------------------------- input

    @Override
    protected void clicked(int mx, int my, int button) {
        if (button != 0) return;
        int fx = leftX;
        for (int i = 0; i < 3; i++) {
            int w = filterW(i);
            if (Ui.in(mx, my, fx, listY - 17, w, 14)) {
                filter = i;
                rebuildMachines();
                machineList.top();
                return;
            }
            fx += w + 3;
        }
        int m = machineList.at(mx, my);
        if (m >= 0) {
            Selection.set(machines.get(m));
            Target t = Selection.get();
            rebuildMachines();
            if (t != null) rebuildInterfaces(true);
            return;
        }
        int k = provList.at(mx, my);
        Target t = Selection.get();
        if (k < 0 || t == null) return;
        ProviderRef ref = shown.get(k).ref;
        Target meant = AutoBind.meant(t, ref);
        if (!ModData.isBoundTo(t, ref) && !meant.equals(t)) {
            // "Assembler -- all": the name says which row this belongs to.
            Selection.set(meant);
            ModData.bind(meant, ref);
        } else if (ModData.isBoundTo(t, ref)) ModData.unbind(t, ref);
        else ModData.bind(t, ref);
        rebuildMachines();
        rebuildInterfaces(false);
    }

    @Override
    protected void action(int id) {
        switch (id) {
            case 0 -> back();
            case 1 -> minecraft.setScreen(new GuiAutoBind(this, AutoBind.suggest(entries)));
            case 2 -> {
                if (Selection.get() == null) return;
                ModData.unbind(Selection.get());
                rebuildMachines();
                rebuildInterfaces(false);
            }
            default -> {}
        }
    }

    @Override
    protected void back() {
        minecraft.setScreen(parent);
    }
}
