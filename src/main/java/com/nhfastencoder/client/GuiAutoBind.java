package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

/**
 * Lists the bindings {@link AutoBind} guessed from interface names, for the player to confirm or deny one by one.
 * Returns to the screen it was opened from: the Interface Terminal or {@link GuiBindings}.
 */
public class GuiAutoBind extends UiScreen {

    private static final int ROW_H = 24;
    private static final int YES_W = 26, NO_W = 24;

    private final GuiScreen parent;
    private final AutoBind.Result result;
    private final ScrollList list = new ScrollList(ROW_H);
    private FlatButton apply;

    public GuiAutoBind(GuiScreen parent, AutoBind.Result result) {
        this.parent = parent;
        this.result = result;
        lists.add(list);
    }

    @Override
    public void initGui() {
        layout(520, 400);
        Ui.loadMachineIcons();
        int top = py + HEADER + 20;
        list.place(px + PAD, top, pw - PAD * 2, py + ph - FOOTER - 2 - top);
        list.setCount(rows().size());
        button(0, px + PAD, footerY(), 70, "Accept all", FlatButton.Kind.NORMAL);
        button(1, px + pw - PAD - 134, footerY(), 60, "Cancel", FlatButton.Kind.NORMAL);
        apply = button(2, px + pw - PAD - 70, footerY(), 70, "Apply", FlatButton.Kind.PRIMARY);
    }

    private List<AutoBind.Suggestion> rows() {
        return result.suggestions;
    }

    private int nameX() {
        return list.x + 4 + YES_W + 2 + NO_W + 8;
    }

    private int nameW() {
        return (list.x + list.rowW() - nameX() - 20) * 42 / 100;
    }

    private int targetX() {
        return nameX() + nameW() + 16;
    }

    private int targetW() {
        return list.x + list.rowW() - 4 - targetX();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected String title() {
        return "Auto-bind";
    }

    @Override
    protected String summary() {
        List<String> notes = new ArrayList<>();
        notes.add(rows().size() + (rows().size() == 1 ? " guess" : " guesses"));
        if (result.alreadyBound > 0) notes.add(result.alreadyBound + " already bound");
        if (result.denied > 0) notes.add(result.denied + " denied before");
        if (result.unrecognised > 0) notes.add(result.unrecognised + " not recognised");
        return String.join(", ", notes);
    }

    @Override
    protected void drawContents(int mx, int my) {
        int cy = py + HEADER + 8;
        Ui.text("Interface", nameX(), cy, Ui.MUTED);
        Ui.text("Guess", targetX(), cy, Ui.MUTED);
        Ui.round(list.x - 1, list.y - 1, list.w + 2, list.h + 2, Ui.INSET);

        int accepted = 0;
        for (AutoBind.Suggestion s : rows()) if (s.state != AutoBind.State.UNDECIDED) accepted++;
        apply.displayString = accepted == 0 ? "Apply" : "Apply (" + accepted + ")";
        apply.enabled = accepted > 0;

        if (rows().isEmpty()) {
            Ui.textCenter("Nothing to suggest.", list.x + list.w / 2, list.y + 20, Ui.TEXT);
            Ui.textCenter(
                Ui.fit("Name interfaces like \"LCR [3]\", \"Mixing [2]\" or \"Extruder (Gear)\".", list.w - 10),
                list.x + list.w / 2,
                list.y + 34,
                Ui.MUTED);
            return;
        }
        list.advance();
        boolean inside = list.over(mx, my);
        int hmy = inside ? my : -1;
        Ui.clip(list.x, list.y, list.w, list.h);
        for (int i = list.first(); i < list.end(); i++) drawRow(rows().get(i), list.rowY(i), mx, hmy);
        Ui.unclip();
        list.drawBar(mx, my);
    }

    private void drawRow(AutoBind.Suggestion s, int y, int mx, int my) {
        int w = list.rowW();
        boolean yes = s.state == AutoBind.State.ACCEPT, no = s.state == AutoBind.State.DENY;
        Ui.rect(list.x, y, w, ROW_H - 1, yes ? 0xFF1D3A2C : no ? 0xFF3A2224 : Ui.ROW);
        choice(list.x + 4, y + 4, YES_W, "Yes", yes, Ui.GREEN, mx, my);
        choice(list.x + 6 + YES_W, y + 4, NO_W, "No", no, Ui.RED, mx, my);

        Ui.text(Ui.fit(s.interfaceName, nameW()), nameX(), y + 3, no ? Ui.MUTED : Ui.TEXT);
        Ui.text(Ui.fit(s.ref.x + ", " + s.ref.y + ", " + s.ref.z, nameW()), nameX(), y + 13, Ui.FAINT);
        if (Ui.in(mx, my, nameX(), y, nameW(), ROW_H - 1)) {
            AutoBind.Parsed p = AutoBind.parse(s.interfaceName);
            tip(
                mx,
                my,
                s.interfaceName,
                gray("Dimension " + s.ref.dim),
                gray("Read as \"" + p.name + "\", circuit " + p.circuit));
        }
        Ui.arrow(targetX() - 12, y + 9, Ui.FAINT);

        Target t = s.target();
        int x = targetX(), tw = targetW();
        boolean many = s.options.size() > 1, over = Ui.in(mx, my, x, y + 1, tw, ROW_H - 3);
        Ui.round(x, y + 1, tw, ROW_H - 3, over && many ? Ui.CONTROL_HOVER : Ui.CONTROL);
        Ui.machine(t.machine, x + 3, y + 3);
        String more = many ? (s.choice + 1) + "/" + s.options.size() : "";
        Ui.textRight(more, x + tw - 4, y + 3, Ui.MUTED);
        Ui.text(Ui.fit(t.machine, tw - 30 - Ui.width(more)), x + 23, y + 3, no ? Ui.MUTED : Ui.TEXT);
        String note = note(s);
        if (note != null) Ui.textRight(note, x + tw - 4, y + 12, Ui.MUTED);
        int sx = x + 23;
        ItemStack mold = Molds.icon(t.mold);
        String setup = mold == null ? "circuit " + t.circuit : t.setup();
        Ui.text(Ui.fit(setup, tw - 30 - (note == null ? 0 : Ui.width(note))), sx, y + 12, 0xFF9CC7F5);
        if (over) {
            List<String> lines = new ArrayList<>();
            lines.add(t.longName());
            for (String n : Molds.fullNames(t.mold)) lines.add(gray("Needs " + n + " in the machine"));
            if (note != null) lines.add(gray("Patterns are shared with " + note.substring(2) + " for this machine"));
            if (many) {
                lines.add(EnumChatFormatting.AQUA + "Click or right-click for another guess:");
                for (int i = 0; i < s.options.size(); i++) lines.add(
                    (i == s.choice ? EnumChatFormatting.WHITE + "> " : EnumChatFormatting.GRAY + "  ")
                        + s.options.get(i)
                            .longName());
            }
            tip(mx, my, lines);
        }
    }

    private void choice(int x, int y, int w, String text, boolean on, int color, int mx, int my) {
        boolean over = Ui.in(mx, my, x, y, w, 15);
        Ui.round(x, y, w, 15, on ? color : over ? Ui.CONTROL_HOVER : Ui.CONTROL);
        Ui.textCenter(text, x + w / 2, y + 4, on ? 0xFF11161C : over ? Ui.TEXT : Ui.MUTED);
    }

    /** "+ 3 others": interfaces already bound to this target or accepted in other rows; null if none. */
    private String note(AutoBind.Suggestion s) {
        Target t = s.target();
        int others = ModData.getBindings(t)
            .size();
        for (AutoBind.Suggestion o : rows()) {
            if (o != s && o.state == AutoBind.State.ACCEPT
                && o.target()
                    .equals(t)
                && !ModData.isBoundTo(t, o.ref)) others++;
        }
        return others == 0 ? null : "+ " + Ui.plural(others, "other");
    }

    // ---------------------------------------------------------------- input

    @Override
    protected void clicked(int mx, int my, int button) {
        int i = list.at(mx, my);
        if (i < 0) return;
        AutoBind.Suggestion s = rows().get(i);
        int y = list.rowY(i);
        if (button == 0 && Ui.in(mx, my, list.x + 4, y + 4, YES_W, 15)) {
            s.state = s.state == AutoBind.State.ACCEPT ? AutoBind.State.UNDECIDED : AutoBind.State.ACCEPT;
        } else if (button == 0 && Ui.in(mx, my, list.x + 6 + YES_W, y + 4, NO_W, 15)) {
            s.state = s.state == AutoBind.State.DENY ? AutoBind.State.UNDECIDED : AutoBind.State.DENY;
        } else if (Ui.in(mx, my, targetX(), y + 1, targetW(), ROW_H - 3)) {
            s.choice = Math.floorMod(s.choice + (button == 1 ? -1 : 1), s.options.size());
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        switch (b.id) {
            case 0 -> {
                for (AutoBind.Suggestion s : rows()) {
                    if (s.state == AutoBind.State.UNDECIDED) s.state = AutoBind.State.ACCEPT;
                }
            }
            case 1 -> back();
            case 2 -> apply();
            default -> {}
        }
    }

    private void apply() {
        int bound = 0, denied = 0;
        for (AutoBind.Suggestion s : rows()) {
            if (s.state == AutoBind.State.ACCEPT) {
                ModData.bind(s.target(), s.ref);
                bound++;
            } else if (s.state == AutoBind.State.DENY) {
                ModData.deny(s.ref, s.target());
                denied++;
            }
        }
        ModData.save();
        int undecided = rows().size() - bound - denied;
        Chat.info(
            "Auto-bind: bound " + bound
                + ", denied "
                + denied
                + (undecided > 0 ? ", " + undecided + " left undecided (suggested again next time)" : "")
                + ".");
        back();
    }

    @Override
    protected void back() {
        mc.displayGuiScreen(parent);
    }
}
