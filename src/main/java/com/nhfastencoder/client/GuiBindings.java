package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.opengl.GL11;

/**
 * Machines on the left, interfaces on the right: pick a machine, then click the interfaces its patterns go to. Opened
 * from the Interface Terminal and returns to it; AE2 supports reopening its terminal like this (NEI does it).
 */
public class GuiBindings extends UiScreen {

    private static final int ROW_H = 24;
    private static final int TO_BIND = 0, IN_USE = 1, ALL = 2;
    private static final String[] FILTERS = { "To bind", "In use", "All" };

    /** An interface in the right-hand list. */
    private static final class Iface {

        InterfaceRef ref;
        ItemStack icon;
        int free, slots;
        /** False for an interface that is bound but not in this terminal. */
        boolean present = true;
        int circuit;
        String sortName;
        /** 0-2, see {@link AutoBind#fits}. */
        int fit;
        boolean wasBound;
        List<Target> uses;
    }

    private final GuiScreen parent;
    private final List<InterfaceTerminalAccess.Entry> entries;
    private final InterfaceRef highlighted;
    private final List<Iface> ifaces = new ArrayList<>();

    private final ScrollList machineList = new ScrollList(ROW_H), ifaceList = new ScrollList(ROW_H);
    private final SearchBox machineSearch = new SearchBox("Search machines, circuits, molds");
    private final SearchBox ifaceSearch = new SearchBox("Search interfaces");

    private int filter = -1;
    private final int[] counts = new int[3];
    private List<Target> machines = new ArrayList<>();
    private List<Iface> shown = new ArrayList<>();
    private int leftX, leftW, rightX, rightW, listY, listH;
    private FlatButton unbindAll;

    /**
     * @param highlighted the interface selected in the terminal, or null
     */
    public GuiBindings(GuiScreen parent, List<InterfaceTerminalAccess.Entry> entries, InterfaceRef highlighted) {
        this.parent = parent;
        this.entries = entries;
        this.highlighted = highlighted;
        for (InterfaceTerminalAccess.Entry e : entries) {
            InterfaceRef ref = e.toCleanRef();
            boolean dupe = false;
            for (Iface o : ifaces) dupe |= AutoBind.same(o.ref, ref);
            if (dupe) continue;
            Iface i = new Iface();
            i.ref = ref;
            i.icon = e.icon;
            i.slots = e.numSlots;
            i.free = e.inv == null ? 0 : e.freeSlots(new HashSet<>());
            ifaces.add(i);
        }
        for (Iface i : ifaces) {
            AutoBind.Parsed p = AutoBind.parse(i.ref.name);
            i.circuit = p.circuit;
            i.sortName = p.name;
        }
        lists.add(machineList);
        lists.add(ifaceList);
        searches.add(machineSearch);
        searches.add(ifaceSearch);
    }

    @Override
    public void initGui() {
        layout(580, 420);
        Ui.loadMachineIcons();
        leftX = px + PAD;
        leftW = (pw - PAD * 3) * 46 / 100;
        rightX = leftX + leftW + PAD;
        rightW = px + pw - PAD - rightX;
        int top = py + HEADER + 6;
        machineSearch.place(leftX, top, leftW);
        ifaceSearch.place(rightX, top, rightW);
        listY = top + 36;
        listH = py + ph - FOOTER - 2 - listY;
        machineList.place(leftX, listY, leftW, listH);
        ifaceList.place(rightX, listY, rightW, listH);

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
            if (Selection.get() == null && !machines.isEmpty()) Selection.set(machines.get(0));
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
        // One interface can also take every mold, so offer that next to the single molds.
        for (Target t : new ArrayList<>(set)) set.add(t.anyMold());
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
        for (Target t : all) if (passes(t)) shownMachines.add(t.machine + "|" + t.circuit);
        for (Target t : all) {
            // Keep the "any mold" row beside its molds, and the selected row in place after binding it.
            boolean any = t.mold.isEmpty() && hasMolds(all, t) && shownMachines.contains(t.machine + "|" + t.circuit);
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

    /** Refilters the interfaces, and with {@code sort} puts the bound and best-fitting ones first. */
    private void rebuildInterfaces(boolean sort) {
        Target t = Selection.get();
        if (sort) {
            ifaces.removeIf(i -> !i.present);
            if (t != null) {
                for (InterfaceRef ref : ModData.getBindings(t)) {
                    boolean found = false;
                    for (Iface i : ifaces) found |= AutoBind.same(i.ref, ref);
                    if (found) continue;
                    Iface i = new Iface();
                    i.ref = ref;
                    i.present = false;
                    i.sortName = ref.name;
                    ifaces.add(i);
                }
            }
            for (Iface i : ifaces) {
                i.fit = t == null || !i.present ? 0 : AutoBind.fits(i.ref.name, t);
                i.wasBound = t != null && ModData.isBoundTo(t, i.ref);
            }
            ifaces.sort((a, b) -> {
                if (a.wasBound != b.wasBound) return a.wasBound ? -1 : 1;
                if (a.fit != b.fit) return b.fit - a.fit;
                int c = String.CASE_INSENSITIVE_ORDER.compare(a.sortName, b.sortName);
                return c != 0 ? c : a.circuit - b.circuit;
            });
        }
        shown = new ArrayList<>();
        for (Iface i : ifaces) {
            i.uses = ModData.boundTo(i.ref);
            StringBuilder uses = new StringBuilder(i.ref.name);
            for (Target u : i.uses) uses.append(' ')
                .append(u.longName());
            if (ifaceSearch.matches(uses.toString())) shown.add(i);
        }
        ifaceList.setCount(shown.size());
        if (sort) {
            ifaceList.top();
            if (highlighted != null) {
                for (int k = 0; k < shown.size(); k++) if (AutoBind.same(shown.get(k).ref, highlighted)) {
                    ifaceList.reveal(k);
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
    protected String title() {
        return "Bind machines to interfaces";
    }

    @Override
    protected String summary() {
        return counts[TO_BIND] == 0 ? "Everything in use is bound" : counts[TO_BIND] + " still to bind";
    }

    @Override
    protected void drawContents(int mx, int my) {
        machineSearch.draw(mx, my);
        ifaceSearch.draw(mx, my);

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
        unbindAll.enabled = t != null && !ModData.getBindings(t)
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
                counts[ALL] == 0 ? "No machines yet. Queue some recipes from your NEI bookmarks first."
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
                : t.mold.isEmpty() ? "circuit " + t.circuit : t.setup();
            int sx = tx;
            ItemStack mold = Molds.icon(t.mold);
            if (mold != null) {
                GL11.glPushMatrix();
                GL11.glTranslatef(sx, y + 12, 0);
                GL11.glScalef(0.625f, 0.625f, 1f);
                Ui.item(mold, 0, 0, "");
                GL11.glPopMatrix();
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
        for (String s : Molds.fullNames(t.mold)) l.add(gray("Needs " + s + " in the machine"));
        List<InterfaceRef> refs = ModData.getBindings(t);
        if (!refs.isEmpty()) {
            l.add(EnumChatFormatting.GREEN + "Uploads to:");
            for (int i = 0; i < Math.min(8, refs.size()); i++) l.add(
                gray(
                    "  " + refs.get(i)
                        .describe()));
            if (refs.size() > 8) l.add(gray("  and " + (refs.size() - 8) + " more"));
        } else if (!ModData.routes(t)
            .isEmpty()) l.add(gray("Uses the interfaces bound to " + t.machine + " with any mold"));
        else l.add(EnumChatFormatting.YELLOW + "Not bound to an interface yet");
        tip(mx, my, l);
    }

    private void drawInterfaces(int mx, int my) {
        Target t = Selection.get();
        if (shown.isEmpty()) {
            empty(rightX, rightW, ifaces.isEmpty() ? "This terminal shows no interfaces." : "Nothing matches.");
            return;
        }
        ifaceList.advance();
        int over = ifaceList.at(mx, my), w = ifaceList.rowW();
        Ui.clip(rightX, listY, rightW, listH);
        for (int k = ifaceList.first(); k < ifaceList.end(); k++) {
            Iface i = shown.get(k);
            int y = ifaceList.rowY(k);
            boolean bound = t != null && ModData.isBoundTo(t, i.ref);
            Ui.rect(rightX, y, w, ROW_H - 1, bound ? 0xFF1D3A2C : k == over ? Ui.ROW_HOVER : Ui.ROW);
            if (highlighted != null && AutoBind.same(highlighted, i.ref)) {
                Ui.rect(rightX, y, 2, ROW_H - 1, Ui.GREEN);
            }

            // checkbox
            Ui.box(rightX + 6, y + 5, 13, 13, bound ? Ui.GREEN : Ui.INSET, bound ? Ui.GREEN : 0xFF566375);
            if (bound) Ui.check(rightX + 9, y + 8, 0xFF10221A);
            if (i.icon != null) Ui.item(i.icon, rightX + 24, y + 3, "");
            else Ui.round(rightX + 24, y + 3, 16, 16, Ui.CONTROL);

            int tx = rightX + 45, right = rightX + w - 5;
            int pill = i.fit == 2 && !bound ? Ui.pillRight("match", right, y + 1, Ui.ACCENT) + 4 : 0;
            String name = i.ref.name.isEmpty() ? "Unnamed interface" : i.ref.name;
            Ui.text(Ui.fit(name, right - tx - pill), tx, y + 3, i.present ? Ui.TEXT : Ui.MUTED);

            String slots = i.present ? i.free + " free" : "not in this terminal";
            Ui.textRight(slots, right, y + 13, i.present && i.free == 0 ? Ui.RED : i.present ? Ui.FAINT : Ui.AMBER);
            List<Target> others = new ArrayList<>(i.uses);
            others.remove(t);
            String sub = others.isEmpty() ? i.ref.x + ", " + i.ref.y + ", " + i.ref.z
                : "for " + others.get(0)
                    .shortName() + (others.size() > 1 ? " +" + (others.size() - 1) : "");
            Ui.text(Ui.fit(sub, right - tx - Ui.width(slots) - 6), tx, y + 13, others.isEmpty() ? Ui.FAINT : Ui.MUTED);
        }
        Ui.unclip();
        ifaceList.drawBar(mx, my);
        if (over >= 0) interfaceTip(shown.get(over), t, mx, my);
    }

    private void interfaceTip(Iface i, Target t, int mx, int my) {
        List<String> l = new ArrayList<>();
        l.add(i.ref.name.isEmpty() ? "Unnamed interface" : i.ref.name);
        l.add(gray(i.ref.x + ", " + i.ref.y + ", " + i.ref.z + " (dimension " + i.ref.dim + ")"));
        l.add(gray(i.present ? i.free + " of " + i.slots + " pattern slots free" : "Not in this terminal's network"));
        for (int k = 0; k < Math.min(8, i.uses.size()); k++) l.add(
            gray(
                "Bound to " + i.uses.get(k)
                    .longName()));
        if (i.uses.size() > 8) l.add(gray("and " + (i.uses.size() - 8) + " more"));
        if (t != null) l.add(
            EnumChatFormatting.AQUA
                + (ModData.isBoundTo(t, i.ref) ? "Click to unbind it from " : "Click to bind it to ")
                + label(t));
        tip(mx, my, l);
    }

    private void empty(int x, int w, String text) {
        int y = listY + 14;
        for (Object line : fontRendererObj.listFormattedStringToWidth(text, w - 20)) {
            Ui.textCenter((String) line, x + w / 2, y, Ui.MUTED);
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
        int k = ifaceList.at(mx, my);
        Target t = Selection.get();
        if (k < 0 || t == null) return;
        InterfaceRef ref = shown.get(k).ref;
        if (ModData.isBoundTo(t, ref)) ModData.unbind(t, ref);
        else ModData.bind(t, ref);
        rebuildMachines();
        rebuildInterfaces(false);
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        switch (b.id) {
            case 0 -> back();
            case 1 -> mc.displayGuiScreen(new GuiAutoBind(this, AutoBind.suggest(entries)));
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
        mc.displayGuiScreen(parent);
    }
}
