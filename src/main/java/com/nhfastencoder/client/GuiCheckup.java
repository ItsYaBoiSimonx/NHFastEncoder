package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;

import com.nhfastencoder.client.Checkup.Kind;
import com.nhfastencoder.client.Checkup.Line;
import com.nhfastencoder.client.Checkup.Problem;

import codechicken.nei.recipe.GuiCraftingRecipe;

/**
 * What {@link Checkup} found: problems on the left, one tab per kind, and the patterns involved on the right. Clicking
 * a pattern goes back to the Interface Terminal and shows where it is.
 */
public class GuiCheckup extends UiScreen {

    private static final int ROW_H = 24;

    /** Reopening the check goes on where it was left. */
    private static Kind tab;
    private static String selectedId;
    private static boolean showHidden;

    private final GuiScreen parent;
    private final Checkup checkup;
    private final ScrollList list = new ScrollList(ROW_H), details = new ScrollList(ROW_H);
    private final SearchBox search = new SearchBox("Search problems");
    private List<Problem> shown = new ArrayList<>();
    private int hidden, leftX, leftW, rightX, rightW, listY, listH;
    private FlatButton hide, hiddenToggle;
    private String note = "";
    private long noteUntil;

    public GuiCheckup(GuiScreen parent, Checkup checkup) {
        this.parent = parent;
        this.checkup = checkup;
        lists.add(list);
        lists.add(details);
        searches.add(search);
        if (tab == null || visible(tab) == 0) {
            tab = Kind.DUPLICATE;
            for (Kind k : Kind.values()) if (visible(k) > 0) {
                tab = k;
                break;
            }
        }
    }

    @Override
    public void initGui() {
        layout(580, 420);
        leftX = px + PAD;
        leftW = (pw - PAD * 3) * 46 / 100;
        rightX = leftX + leftW + PAD;
        rightW = px + pw - PAD - rightX;
        listY = py + HEADER + 24;
        listH = py + ph - FOOTER - 2 - listY - 19;
        list.place(leftX, listY, leftW, listH);
        search.place(leftX, listY + listH + 3, leftW);
        hiddenToggle = button(1, leftX, footerY(), 90, "", FlatButton.Kind.NORMAL);
        hide = button(2, rightX, footerY(), 60, "", FlatButton.Kind.NORMAL);
        button(0, px + pw - PAD - 60, footerY(), 60, "Done", FlatButton.Kind.PRIMARY);
        rebuild();
        list.reveal(shown.indexOf(selected()));
    }

    private int visible(Kind k) {
        int n = 0;
        for (Problem p : checkup.of(k)) if (!ModData.isHidden(p.id)) n++;
        return n;
    }

    private void rebuild() {
        shown = new ArrayList<>();
        hidden = 0;
        for (Problem p : checkup.of(tab)) {
            boolean h = ModData.isHidden(p.id);
            if (h) hidden++;
            if ((!h || showHidden) && search.matches(p.title + " " + p.sub)) shown.add(p);
        }
        if (showHidden && hidden == 0) showHidden = false;
        if (selected() == null) selectedId = shown.isEmpty() ? null : shown.get(0).id;
        list.setCount(shown.size());
    }

    private Problem selected() {
        for (Problem p : shown) if (p.id.equals(selectedId)) return p;
        return null;
    }

    @Override
    protected void searchChanged() {
        rebuild();
        list.top();
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (!checkup.working()) return;
        int before = checkup.of(Kind.MACHINE)
            .size();
        checkup.work(20);
        if (tab == Kind.MACHINE && before != checkup.of(Kind.MACHINE)
            .size()) rebuild();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected String title() {
        return "Pattern check";
    }

    @Override
    protected String summary() {
        if (System.currentTimeMillis() < noteUntil) return note;
        String s = Ui.plural(checkup.patterns(), "pattern");
        return checkup.working() ? s + ", looking up machines " + checkup.percent() + "%" : s + " checked";
    }

    private int tabW(Kind k) {
        return Ui.width(k.label + " " + visible(k)) + 10;
    }

    @Override
    protected void drawContents(int mx, int my) {
        int x = leftX;
        for (Kind k : Kind.values()) {
            int w = tabW(k), n = visible(k);
            boolean on = k == tab, over = Ui.in(mx, my, x, py + HEADER + 5, w, 14);
            Ui.round(x, py + HEADER + 5, w, 14, on ? Ui.ROW_SELECTED : over ? Ui.CONTROL_HOVER : Ui.ROW);
            Ui.text(k.label, x + 5, py + HEADER + 8, on ? Ui.TEXT : Ui.MUTED);
            Ui.text(" " + n, x + 5 + Ui.width(k.label), py + HEADER + 8, n > 0 ? Ui.AMBER : Ui.FAINT);
            x += w + 3;
        }
        Ui.round(leftX - 1, listY - 1, leftW + 2, listH + 2, Ui.INSET);
        Ui.round(rightX - 1, listY - 1, rightW + 2, listH + 21, Ui.INSET);
        search.draw(mx, my);
        drawList(mx, my);
        Problem p = selected();
        hide.visible = p != null;
        hide.displayString = p != null && ModData.isHidden(p.id) ? "Unhide" : "Hide";
        hiddenToggle.visible = hidden > 0;
        hiddenToggle.displayString = (showHidden ? "Without " : "Show ") + hidden + " hidden";
        if (p != null) drawDetails(p, mx, my);
        else if (tab == Kind.MACHINE) paragraph(machineNote(), rightX + 8, listY + 10, rightW - 16, Ui.MUTED);
    }

    /** What the machine check leaves out. */
    private String machineNote() {
        List<String> l = new ArrayList<>();
        if (checkup.unbound > 0) l.add(
            Ui.plural(checkup.unbound, "pattern")
                + " can't be checked, because no machine is bound to the interface. Bind or Auto-bind it first.");
        if (checkup.unknown > 0) l.add(Ui.plural(checkup.unknown, "pattern") + " match no recipe in NEI.");
        return String.join(" ", l);
    }

    private int paragraph(String text, int x, int y, int w, int color) {
        for (Object line : fontRendererObj.listFormattedStringToWidth(text, w)) {
            Ui.text((String) line, x, y, color);
            y += 10;
        }
        return y;
    }

    private void drawList(int mx, int my) {
        if (shown.isEmpty()) {
            String s = tab == Kind.MACHINE && checkup.working() ? "Looking up recipes..."
                : checkup.patterns() == 0 ? "This terminal shows no patterns."
                    : hidden > 0 && !showHidden && search.matches("") ? "Nothing new here." : "Nothing found.";
            Ui.textCenter(Ui.fit(s, leftW - 8), leftX + leftW / 2, listY + 14, Ui.MUTED);
            return;
        }
        list.advance();
        int over = list.at(mx, my), w = list.rowW();
        Ui.clip(leftX, listY, leftW, listH);
        for (int i = list.first(); i < list.end(); i++) {
            Problem p = shown.get(i);
            int y = list.rowY(i);
            boolean sel = p.id.equals(selectedId), off = ModData.isHidden(p.id);
            Ui.rect(leftX, y, w, ROW_H - 1, sel ? Ui.ROW_SELECTED : i == over ? Ui.ROW_HOVER : Ui.ROW);
            if (sel) Ui.rect(leftX, y, 2, ROW_H - 1, Ui.ACCENT);
            if (p.icon != null) Ui.item(p.icon, leftX + 5, y + 3, "");
            int tx = leftX + 26, tw = leftX + w - 5 - tx;
            Ui.text(Ui.fit(p.title, tw), tx, y + 3, off ? Ui.FAINT : Ui.TEXT);
            Ui.text(Ui.fit(off ? "hidden" : p.sub, tw), tx, y + 13, off || p.minor ? Ui.FAINT : Ui.AMBER);
        }
        Ui.unclip();
        list.drawBar(mx, my);
        if (over >= 0) {
            Problem p = shown.get(over);
            if (Ui.width(p.title) > list.rowW() - 32) tip(mx, my, p.title, gray(p.sub));
        }
    }

    private void drawDetails(Problem p, int mx, int my) {
        int y = paragraph(p.explanation, rightX + 6, listY + 5, rightW - 12, Ui.MUTED) + 4;
        details.place(rightX, y, rightW, listY + listH + 19 - y);
        details.setCount(p.lines.size());
        details.advance();
        int over = details.at(mx, my), w = details.rowW();
        Ui.clip(rightX, details.y, rightW, details.h);
        for (int i = details.first(); i < details.end(); i++) {
            Line l = p.lines.get(i);
            int ry = details.rowY(i);
            Ui.rect(rightX, ry, w, ROW_H - 1, i == over ? Ui.ROW_HOVER : Ui.ROW);
            if (l.icon != null) Ui.item(l.icon, rightX + 5, ry + 3, "");
            int tx = rightX + 26, tw = rightX + w - 14 - tx;
            Ui.text(Ui.fit(l.text, tw), tx, ry + 3, Ui.TEXT);
            Ui.text(Ui.fit(l.sub, tw), tx, ry + 13, Ui.FAINT);
            Ui.chevron(rightX + w - 10, ry + 8, i == over ? Ui.TEXT : Ui.FAINT);
        }
        Ui.unclip();
        details.drawBar(mx, my);
        if (over < 0) return;
        Line l = p.lines.get(over);
        List<String> t = new ArrayList<>();
        t.add(l.text);
        t.add(gray(l.sub));
        if (l.ref != null) t.add(gray(l.ref.describe()));
        t.add(EnumChatFormatting.AQUA + (l.ref == null ? "Click to open NEI" : "Click to show it in the terminal"));
        tip(mx, my, t);
    }

    // ---------------------------------------------------------------- input

    @Override
    protected void clicked(int mx, int my, int button) {
        if (button != 0) return;
        int x = leftX;
        for (Kind k : Kind.values()) {
            int w = tabW(k);
            if (Ui.in(mx, my, x, py + HEADER + 5, w, 14)) {
                tab = k;
                rebuild();
                list.top();
                details.top();
                return;
            }
            x += w + 3;
        }
        int i = list.at(mx, my);
        if (i >= 0) {
            selectedId = shown.get(i).id;
            details.top();
            return;
        }
        Problem p = selected();
        int d = p == null ? -1 : details.at(mx, my);
        if (d < 0) return;
        Line l = p.lines.get(d);
        if (l.ref != null) {
            ClientEvents.show(l.ref, l.slot);
            back();
        } else if (!GuiCraftingRecipe.openRecipeGui("item", l.icon.copy())) {
            note = "NEI has no recipe for that";
            noteUntil = System.currentTimeMillis() + 4000;
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        switch (b.id) {
            case 0 -> back();
            case 1 -> {
                showHidden = !showHidden;
                rebuild();
            }
            case 2 -> {
                Problem p = selected();
                if (p == null) return;
                int i = shown.indexOf(p);
                ModData.hide(p.id, !ModData.isHidden(p.id));
                rebuild();
                // Go on with the next one.
                if (selected() == null || !shown.contains(p))
                    selectedId = shown.isEmpty() ? null : shown.get(Math.min(i, shown.size() - 1)).id;
            }
            default -> {}
        }
    }

    @Override
    protected void back() {
        mc.displayGuiScreen(parent);
    }
}
