package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;

import codechicken.nei.recipe.GuiCraftingRecipe;

/**
 * The "picking stage" editor: one row per queued recipe. Click an output to drop it (byproducts), click the multiplier
 * to type one, and click the machine name to change which machine that recipe type goes to. Below the list are the
 * ingredients nothing makes yet.
 */
public class GuiQueueEditor extends UiScreen {

    private static final int ROW_H = 24, ICON = 20, REMOVE_W = 14, MULT_W = 76, MAX_OUTPUTS = 6;
    private static final int CHIP_H = 20, CHIP_W = 124, BAR_H = 15;

    /** What is being typed. */
    private enum Edit {
        NONE,
        MACHINE,
        MULTIPLIER,
        /** One multiplier for every recipe. */
        ALL
    }

    private static boolean missingOpen = true, showHidden;

    /** The terminal this was opened from, or null. */
    private final GuiScreen parent;
    private final boolean backToInventory;
    private final ScrollList list = new ScrollList(ROW_H);

    private final ScrollList missingList = new ScrollList(CHIP_H);

    private Edit edit = Edit.NONE;
    private GuiTextField field;
    private QueuedRecipe editing;
    /** The multiplier before typing, to go back to with Esc. */
    private int multBefore;
    private FlatButton clear, export;
    private String note = "";
    private long noteUntil;
    private long clearAsked;

    public GuiQueueEditor(GuiScreen parent, boolean backToInventory) {
        this.parent = parent;
        this.backToInventory = backToInventory;
        lists.add(list);
        lists.add(missingList);
    }

    @Override
    public void initGui() {
        layout(580, 420);
        Ui.loadMachineIcons();
        commitEdit();
        arrange();
        clear = button(1, px + PAD, footerY(), 74, "Clear queue", FlatButton.Kind.DANGER);
        export = button(2, px + PAD + 80, footerY(), 50, "Export", FlatButton.Kind.NORMAL);
        button(3, px + PAD + 134, footerY(), 50, "Import", FlatButton.Kind.NORMAL);
        button(0, px + pw - PAD - 60, footerY(), 60, "Done", FlatButton.Kind.PRIMARY);
    }

    // ---------------------------------------------------------------- layout

    /** Divides the window between the queue and the missing ingredients. */
    private void arrange() {
        int top = py + HEADER + 20, bottom = py + ph - FOOTER - 2;
        int rows = !missingOpen || ModData.queue.isEmpty() ? 0 : (chips().size() + columns() - 1) / columns();
        int visible = Math.min(rows, ph < 260 ? 1 : ph < 340 ? 2 : 3);
        int below = ModData.queue.isEmpty() ? 0 : BAR_H + visible * CHIP_H + (visible > 0 ? 3 : 0);
        list.place(px + PAD, top, pw - PAD * 2, bottom - top - below);
        list.setCount(ModData.queue.size());
        missingList.place(px + PAD, bottom - visible * CHIP_H, pw - PAD * 2, visible * CHIP_H);
        missingList.setCount(rows);
    }

    private int columns() {
        return Math.max(1, (pw - PAD * 2 - 8) / CHIP_W);
    }

    private List<Missing.Item> chips() {
        List<Missing.Item> l = new ArrayList<>();
        for (Missing.Item i : Missing.all()) if (showHidden || !i.hidden) l.add(i);
        return l;
    }

    private int barY() {
        return list.y + list.h + 3;
    }

    private int machineX() {
        return list.x + REMOVE_W + 2;
    }

    private int machineW() {
        return Math.max(90, Math.min(150, list.w * 26 / 100));
    }

    private int inputsX() {
        return machineX() + machineW() + 8;
    }

    private int multX() {
        return list.x + list.rowW() - MULT_W - 2;
    }

    private static int outputsCount(QueuedRecipe r) {
        return Math.min(r.outputs.size(), MAX_OUTPUTS);
    }

    private int outputsX(QueuedRecipe r) {
        return multX() - 8 - outputsCount(r) * ICON;
    }

    private int maxInputIcons(QueuedRecipe r) {
        return Math.max(1, (outputsX(r) - 18 - inputsX()) / ICON);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected String title() {
        return "Recipe queue";
    }

    @Override
    protected String summary() {
        if (System.currentTimeMillis() < noteUntil) return note;
        int skipped = 0;
        for (QueuedRecipe r : ModData.queue) if (KnownPatterns.alreadyMadeBy(r) != null) skipped++;
        return Ui.plural(ModData.queue.size(), "recipe") + (skipped > 0 ? ", " + skipped + " skipped" : "");
    }

    @Override
    protected void drawContents(int mx, int my) {
        int cy = py + HEADER + 8;
        List<QueuedRecipe> q = ModData.queue;
        arrange();
        Ui.round(list.x - 1, list.y - 1, list.w + 2, list.h + 2, Ui.INSET);
        clear.enabled = !q.isEmpty();
        export.enabled = !q.isEmpty() || !ModData.machineByHandler.isEmpty();
        clear.displayString = System.currentTimeMillis() - clearAsked < 3000 ? "Click again" : "Clear queue";
        if (q.isEmpty()) {
            int y = list.y + 20;
            Ui.textCenter("Nothing queued", list.x + list.w / 2, y, Ui.TEXT);
            String hint = "In any inventory screen, hover a bookmark group in NEI and press "
                + Keyboard.getKeyName(ClientEvents.PICK.getKeyCode())
                + ".";
            for (Object l : fontRendererObj.listFormattedStringToWidth(hint, list.w - 30)) {
                y += 12;
                Ui.textCenter((String) l, list.x + list.w / 2, y, Ui.MUTED);
            }
            buttonTips(mx, my);
            return;
        }
        Ui.text("Machine", machineX() + 3, cy, Ui.MUTED);
        Ui.text("Inputs", inputsX(), cy, Ui.MUTED);
        Ui.textRight("Outputs", multX() - 10, cy, Ui.MUTED);
        if (edit == Edit.ALL) {
            drawField(multX(), cy - 4, MULT_W);
        } else {
            boolean over = overAll(mx, my);
            Ui.round(multX(), cy - 3, MULT_W, 13, over ? Ui.CONTROL_HOVER : Ui.ROW);
            Ui.textCenter("Set all", multX() + MULT_W / 2, cy, over ? Ui.TEXT : Ui.MUTED);
            if (over) tip(mx, my, multiplierHelp("Click to set every multiplier at once"));
        }

        list.advance();
        int hmy = list.over(mx, my) ? my : -1;
        Ui.clip(list.x, list.y, list.w, list.h);
        for (int i = list.first(); i < list.end(); i++) drawRow(q.get(i), list.rowY(i), i, mx, hmy);
        Ui.unclip();
        list.drawBar(mx, my);
        drawMissing(mx, my);
        buttonTips(mx, my);
    }

    private void buttonTips(int mx, int my) {
        int y = footerY();
        if (Ui.in(mx, my, px + PAD + 80, y, 50, 16)) tip(
            mx,
            my,
            "Copy the queue as text",
            gray("Holds the recipes, multipliers and machine names."),
            gray("Paste it to a friend, or import it in another world."));
        else if (Ui.in(mx, my, px + PAD + 134, y, 50, 16)) tip(
            mx,
            my,
            "Add the export you copied",
            gray("Recipes already queued are left alone, and so are"),
            gray("machines you have named yourself."));
    }

    private boolean overAll(int mx, int my) {
        return Ui.in(mx, my, multX(), py + HEADER + 5, MULT_W, 13);
    }

    private void drawMissing(int mx, int my) {
        List<Missing.Item> chips = chips();
        int n = Missing.count(), hidden = Missing.all()
            .size() - n;
        int y = barY(), x = list.x;
        if (n + hidden == 0) {
            Ui.check(x + 2, y + 1, Ui.GREEN);
            Ui.text("Every ingredient has a pattern or is queued", x + 13, y, Ui.MUTED);
            return;
        }
        boolean over = Ui.in(mx, my, x, y - 3, list.w - (hidden > 0 ? 74 : 0), BAR_H - 1);
        if (missingOpen) Ui.down(x + 1, y + 2, over ? Ui.TEXT : Ui.MUTED);
        else Ui.chevron(x + 2, y, over ? Ui.TEXT : Ui.MUTED);
        int tx = x + 13, right = x + list.w;
        if (hidden > 0) {
            String s = showHidden ? "hide " + hidden : hidden + " hidden";
            boolean overHidden = Ui.in(mx, my, right - 74, y - 3, 74, BAR_H - 1);
            Ui.textRight(s, right - 2, y, overHidden ? Ui.TEXT : Ui.FAINT);
            right -= 74;
        }
        String head = "Missing: " + n;
        Ui.text(head, tx, y, n > 0 ? Ui.AMBER : Ui.MUTED);
        tx += Ui.width(head) + 8;
        String why = KnownPatterns.seenAny() ? "no pattern makes them and they aren't queued"
            : "open the Interface Terminal once, so your patterns count";
        Ui.text(Ui.fit(why, right - tx - 4), tx, y, KnownPatterns.seenAny() ? Ui.FAINT : Ui.MUTED);
        if (!missingOpen || chips.isEmpty()) return;

        missingList.advance();
        int cols = columns(), w = missingList.rowW() / cols;
        boolean inside = missingList.over(mx, my);
        Ui.clip(missingList.x, missingList.y, missingList.w, missingList.h);
        for (int row = missingList.first(); row < missingList.end(); row++) {
            for (int c = 0; c < cols && row * cols + c < chips.size(); c++) {
                Missing.Item i = chips.get(row * cols + c);
                int cx = missingList.x + c * w, cy = missingList.rowY(row);
                boolean on = inside && Ui.in(mx, my, cx, cy, w - 3, CHIP_H - 2);
                Ui.round(cx, cy, w - 3, CHIP_H - 2, on ? Ui.CONTROL_HOVER : i.hidden ? Ui.ROW : Ui.CONTROL);
                Ui.item(i.stack, cx + 2, cy + 1, "");
                Ui.text(Ui.fit(i.stack.getDisplayName(), w - 26), cx + 21, cy + 5, i.hidden ? Ui.FAINT : Ui.TEXT);
                if (!on) continue;
                String by = String.join(", ", i.neededBy.subList(0, Math.min(3, i.neededBy.size())));
                itemTip(
                    mx,
                    my,
                    i.stack,
                    gray(
                        "Needed by " + by + (i.neededBy.size() > 3 ? " and " + (i.neededBy.size() - 3) + " more" : "")),
                    EnumChatFormatting.AQUA + "Click for its recipes, then queue the one you want",
                    EnumChatFormatting.AQUA
                        + (i.hidden ? "Right-click to list it again" : "Right-click if you supply it yourself"));
            }
        }
        Ui.unclip();
        missingList.drawBar(mx, my);
    }

    private void drawRow(QueuedRecipe r, int y, int index, int mx, int my) {
        Ui.rect(list.x, y, list.rowW(), ROW_H - 1, index % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
        int cy = y + 4;

        boolean overRemove = Ui.in(mx, my, list.x, y, REMOVE_W, ROW_H - 1);
        Ui.cross(list.x + 5, y + 9, overRemove ? Ui.RED : Ui.FAINT);
        if (overRemove) tip(mx, my, "Remove from queue");

        drawMachine(r, y, mx, my);

        long mult = r.effectiveMultiplier();
        int ix = inputsX();
        int max = maxInputIcons(r);
        int shown = r.inputs.size() > max ? max - 1 : r.inputs.size();
        for (int i = 0; i < shown; i++) {
            long amt = r.inputAmounts.get(i) * mult;
            Ui.item(r.inputs.get(i), ix + i * ICON, cy, amt == 1 ? "" : compact(amt));
            if (Ui.in(mx, my, ix + i * ICON, cy, 16, 16)) {
                itemTip(mx, my, r.inputs.get(i), gray("Amount in pattern: " + amt));
            }
        }
        if (shown < r.inputs.size()) {
            int mx0 = ix + shown * ICON;
            Ui.text("+" + (r.inputs.size() - shown), mx0 + 2, cy + 4, Ui.MUTED);
            if (Ui.in(mx, my, mx0, cy, 16, 16)) {
                List<String> l = new ArrayList<>();
                for (int i = shown; i < r.inputs.size(); i++) l.add(
                    compact(r.inputAmounts.get(i) * mult) + " x "
                        + r.inputs.get(i)
                            .getDisplayName());
                tip(mx, my, l);
            }
        }

        int ox = outputsX(r);
        boolean forced = isForced(r);
        Ui.arrow(ox - 13, cy + 6, forced ? Ui.AMBER : Ui.MUTED);

        for (int i = 0; i < outputsCount(r); i++) {
            int x = ox + i * ICON;
            long amt = r.outputAmounts.get(i) * mult;
            boolean on = r.outputEnabled.get(i);
            Ui.item(r.outputs.get(i), x, cy, amt == 1 ? "" : compact(amt));
            if (!on) {
                Ui.round(x - 1, cy - 1, 18, 18, 0xC0301518);
                Ui.cross(x + 6, cy + 6, Ui.RED);
            }
            if (Ui.in(mx, my, x, cy, 16, 16)) {
                int chance = r.outputChances.get(i);
                itemTip(
                    mx,
                    my,
                    r.outputs.get(i),
                    gray("Amount in pattern: " + amt),
                    chance < 10000 ? EnumChatFormatting.AQUA + "Chance: " + (chance / 100.0) + "%" : null,
                    EnumChatFormatting.AQUA + (on ? "Click to drop this output" : "Dropped. Click to keep it"));
            }
        }
        if (r.outputs.size() > outputsCount(r)) Ui.text("+", multX() - 7, cy + 4, Ui.MUTED);

        String made = KnownPatterns.alreadyMadeBy(r);
        int rx = inputsX() - 3, rw = multX() - 5 - rx;
        if (made != null) {
            Ui.rect(rx, y, rw, ROW_H - 1, 0xE0181D25);
            int pw = Ui.pill("Skipped", rx + 4, y + 6, Ui.GREEN);
            Ui.text(Ui.fit(made, rw - pw - 14), rx + pw + 10, y + 8, Ui.MUTED);
            if (Ui.in(mx, my, rx, y, rw, ROW_H - 1)) tip(
                mx,
                my,
                "Skipped: " + made,
                gray("Encode leaves this recipe out and removes it from the queue."),
                EnumChatFormatting.AQUA + "Click to encode it anyway.");
        } else if (forced && Ui.in(mx, my, ox - 15, cy, 13, 16)) {
            tip(
                mx,
                my,
                "Encoding anyway, though it's " + KnownPatterns.madeBy(r) + ".",
                gray("Click to skip it again."));
        }

        int m = multX();
        if (r.crafting) {
            Ui.textCenter("crafting", m + MULT_W / 2, y + 8, Ui.FAINT);
        } else {
            step(m, y + 4, "-", mx, my);
            step(m + MULT_W - 14, y + 4, "+", mx, my);
            int fx = m + 16, fw = MULT_W - 32;
            if (edit == Edit.MULTIPLIER && editing == r) {
                drawField(fx, y + 3, fw);
            } else {
                boolean over = Ui.in(mx, my, fx, y + 3, fw, 17);
                Ui.round(fx, y + 4, fw, 15, over ? Ui.CONTROL_HOVER : Ui.INSET);
                Ui.textCenter("x" + r.multiplier, fx + fw / 2, y + 8, r.multiplier > 1 ? 0xFF9CC7F5 : Ui.TEXT);
                if (over) tip(mx, my, multiplierHelp("Click to type a multiplier"));
                else if (Ui.in(mx, my, m, y, MULT_W, ROW_H - 1)) tip(
                    mx,
                    my,
                    Ui.in(mx, my, m, y, 15, ROW_H - 1) ? "One less" : "One more",
                    gray("Shift-click for 10, right-click to " + (mx < fx ? "halve" : "double")));
            }
        }
    }

    private static boolean isForced(QueuedRecipe r) {
        return r.forceEncode && ModConfig.skipExisting && KnownPatterns.madeBy(r) != null;
    }

    private List<String> multiplierHelp(String first) {
        List<String> l = new ArrayList<>();
        l.add(first);
        l.add(gray("64 or 1.5k: that many times"));
        l.add(gray("9*64: works it out"));
        l.add(gray("=1000: enough for 1000 of the main output"));
        if (edit != Edit.ALL) l.add(gray("Tab goes to the next recipe. Scrolling works too."));
        return l;
    }

    private void drawField(int x, int y, int w) {
        boolean bad = edit != Edit.MACHINE && !field.getText()
            .trim()
            .isEmpty() && !valid();
        Ui.box(x, y, w, 17, Ui.INSET, bad ? Ui.RED : Ui.ACCENT);
        field.xPosition = x + 4;
        field.yPosition = y + 5;
        field.width = w - 6;
        field.drawTextBox();
    }

    /** Whether the multiplier typed so far means something. */
    private boolean valid() {
        QueuedRecipe r = edit == Edit.ALL ? firstProcessing() : editing;
        return r != null && Multiplier.parse(field.getText(), r) > 0;
    }

    private static QueuedRecipe firstProcessing() {
        for (QueuedRecipe r : ModData.queue) if (!r.crafting) return r;
        return null;
    }

    private void step(int x, int y, String s, int mx, int my) {
        boolean over = Ui.in(mx, my, x, y, 14, 15);
        Ui.round(x, y, 14, 15, over ? Ui.CONTROL_HOVER : Ui.CONTROL);
        Ui.textCenter(s, x + 7, y + 4, over ? Ui.TEXT : Ui.MUTED);
    }

    private void drawMachine(QueuedRecipe r, int y, int mx, int my) {
        int x = machineX(), w = machineW();
        if (edit == Edit.MACHINE && editing == r) {
            drawField(x, y + 3, w);
            return;
        }
        Target t = r.target();
        List<InterfaceRef> refs = ModData.routes(t);
        boolean over = Ui.in(mx, my, x, y + 1, w, ROW_H - 3);
        Ui.round(x, y + 1, w, ROW_H - 3, over ? Ui.CONTROL_HOVER : Ui.CONTROL);
        Ui.machine(r.machine, x + 3, y + 3);
        Ui.text(Ui.fit(r.machine.isEmpty() ? "(none)" : r.machine, w - 34), x + 22, y + 3, Ui.TEXT);
        Ui.text(
            Ui.fit(r.mold.isEmpty() ? "circuit " + r.circuit : t.setup(), w - 34),
            x + 22,
            y + 12,
            r.mold.isEmpty() && r.circuit == 0 ? Ui.FAINT : 0xFF9CC7F5);
        if (refs.isEmpty()) Ui.round(x + w - 9, y + 9, 5, 5, Ui.AMBER);
        else Ui.check(x + w - 11, y + 8, Ui.GREEN);
        if (!over) return;

        List<String> l = new ArrayList<>();
        l.add(r.machine);
        l.add(gray("Circuit " + r.circuit + (r.circuit == 0 ? ", also used when the recipe has none" : "")));
        for (String s : Molds.fullNames(r.mold)) l.add(gray(s));
        l.add(
            gray(
                "These pick the interface and stay in the machine."
                    + (r.recipeName.equals(r.machine) ? "" : " NEI calls it " + r.recipeName + ".")));
        if (refs.isEmpty()) l.add(EnumChatFormatting.YELLOW + "Not bound to an interface yet");
        else {
            l.add(EnumChatFormatting.GREEN + (refs.size() == 1 ? "Uploads to:" : "Uploads to one of:"));
            for (int i = 0; i < Math.min(6, refs.size()); i++) l.add(
                gray(
                    "  " + refs.get(i)
                        .describe()));
            if (refs.size() > 6) l.add(gray("  and " + (refs.size() - 6) + " more"));
        }
        l.add(EnumChatFormatting.AQUA + "Click to rename it for every recipe of this type");
        tip(mx, my, l);
    }

    private static String compact(long n) {
        if (n < 1000) return Long.toString(n);
        if (n < 10_000) return String.format("%.1fk", n / 1000.0)
            .replace(".0k", "k");
        if (n < 1_000_000) return (n / 1000) + "k";
        if (n < 10_000_000) return String.format("%.1fM", n / 1_000_000.0)
            .replace(".0M", "M");
        return (n / 1_000_000) + "M";
    }

    // ---------------------------------------------------------------- input

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (edit != Edit.NONE) {
            if (Ui.in(mx, my, field.xPosition - 4, field.yPosition - 5, field.width + 6, 17)) {
                field.mouseClicked(mx, field.yPosition + 1, button);
                return;
            }
            commitEdit();
        }
        super.mouseClicked(mx, my, button);
    }

    @Override
    protected void clicked(int mx, int my, int button) {
        if (ModData.queue.isEmpty()) return;
        if (button == 0 && overAll(mx, my)) {
            if (firstProcessing() != null) startEdit(Edit.ALL, null, "");
            return;
        }
        if (clickedMissing(mx, my, button)) return;
        int row = list.at(mx, my);
        if (row < 0 || row >= ModData.queue.size()) return;
        QueuedRecipe r = ModData.queue.get(row);
        int y = list.rowY(row), cy = y + 4;
        if (!r.crafting && Ui.in(mx, my, multX(), y, MULT_W, ROW_H - 1)) {
            int step = isShiftKeyDown() ? 10 : 1;
            if (mx < multX() + 15) setMult(r, button == 1 ? r.multiplier / 2 : r.multiplier - step);
            else if (mx >= multX() + MULT_W - 15) setMult(r, button == 1 ? r.multiplier * 2L : r.multiplier + step);
            else editMultiplier(row);
            return;
        }
        if (button != 0) return;

        if (Ui.in(mx, my, list.x, y, REMOVE_W, ROW_H - 1)) {
            ModData.queue.remove(row);
            list.setCount(ModData.queue.size());
            ModData.save();
            return;
        }
        if (Ui.in(mx, my, machineX(), y + 1, machineW(), ROW_H - 3)) {
            startEdit(Edit.MACHINE, r, r.machine);
            return;
        }
        int rx = inputsX() - 3;
        if (KnownPatterns.alreadyMadeBy(r) != null && Ui.in(mx, my, rx, y, multX() - 5 - rx, ROW_H - 1)) {
            r.forceEncode = true;
            ModData.save();
            return;
        }
        int ox = outputsX(r);
        if (isForced(r) && Ui.in(mx, my, ox - 15, cy, 13, 16)) {
            r.forceEncode = false;
            ModData.save();
            return;
        }
        for (int i = 0; i < outputsCount(r); i++) {
            if (Ui.in(mx, my, ox + i * ICON, cy, 16, 16)) {
                r.outputEnabled.set(i, !r.outputEnabled.get(i));
                ModData.save();
                return;
            }
        }
    }

    /** Clicks on the missing ingredients and the line above them. */
    private boolean clickedMissing(int mx, int my, int button) {
        int hidden = Missing.all()
            .size() - Missing.count();
        int y = barY(), right = list.x + list.w;
        if (hidden > 0 && Ui.in(mx, my, right - 74, y - 3, 74, BAR_H - 1)) {
            showHidden = !showHidden;
            missingOpen |= showHidden;
            return true;
        }
        if (Missing.all()
            .isEmpty()) return false;
        if (Ui.in(mx, my, list.x, y - 3, list.w, BAR_H - 1)) {
            missingOpen = !missingOpen;
            return true;
        }
        int row = missingOpen ? missingList.at(mx, my) : -1;
        if (row < 0) return false;
        int cols = columns(), w = missingList.rowW() / cols, c = (mx - missingList.x) / w;
        List<Missing.Item> chips = chips();
        if (c >= cols || row * cols + c >= chips.size()) return true;
        Missing.Item i = chips.get(row * cols + c);
        if (button == 1) {
            ModData.hide(Missing.hideKey(i.key), !i.hidden);
        } else if (button == 0 && !GuiCraftingRecipe.openRecipeGui("item", i.stack.copy())) {
            note("NEI has no recipe for that");
        }
        return true;
    }

    private void note(String s) {
        note = s;
        noteUntil = System.currentTimeMillis() + 6000;
    }

    private void setMult(QueuedRecipe r, long value) {
        r.multiplier = Multiplier.clamp(value, r);
        ModData.save();
    }

    @Override
    protected boolean wheel(int mx, int my, int notches) {
        int row = list.at(mx, my);
        if (row < 0 || mx < multX() || ModData.queue.get(row).crafting) return false;
        commitEdit();
        QueuedRecipe r = ModData.queue.get(row);
        setMult(r, r.multiplier + notches * (isShiftKeyDown() ? 10 : 1));
        return true;
    }

    private void startEdit(Edit what, QueuedRecipe r, String text) {
        edit = what;
        editing = r;
        field = new GuiTextField(fontRendererObj, 0, 0, 10, 9);
        field.setEnableBackgroundDrawing(false);
        field.setMaxStringLength(what == Edit.MACHINE ? 48 : 16);
        // The box only gets its size when it's drawn; without one the text would start scrolled to its end.
        field.width = (what == Edit.MACHINE ? machineW() : MULT_W - 32) - 6;
        field.setText(text);
        field.setFocused(true);
        field.setCursorPositionEnd();
    }

    /** Opens the multiplier of a row for typing, with the old number selected so that typing replaces it. */
    private void editMultiplier(int row) {
        QueuedRecipe r = ModData.queue.get(row);
        multBefore = r.multiplier;
        startEdit(Edit.MULTIPLIER, r, Integer.toString(r.multiplier));
        field.setSelectionPos(0);
        list.reveal(row);
    }

    /** Goes on to the next (or previous) recipe that has a multiplier. */
    private void editNext(int dir) {
        int row = ModData.queue.indexOf(editing);
        commitEdit();
        for (int i = row + dir; row >= 0 && i >= 0 && i < ModData.queue.size(); i += dir) {
            if (ModData.queue.get(i).crafting) continue;
            editMultiplier(i);
            return;
        }
    }

    /**
     * Takes characters that can't be part of a multiplier out of the box again. Checking the typed character first
     * isn't enough: lwjgl3ify hands the text to the box by itself, and what one key leaves behind comes with the next.
     */
    private void dropLetters() {
        String t = field.getText();
        StringBuilder kept = new StringBuilder();
        int cursor = field.getCursorPosition();
        for (int i = 0; i < t.length(); i++) {
            if (Multiplier.accepts(t.charAt(i))) kept.append(t.charAt(i));
            else if (i < field.getCursorPosition()) cursor--;
        }
        if (kept.length() == t.length()) return;
        field.setText(kept.toString());
        field.setCursorPosition(cursor);
    }

    private void endEdit() {
        // Also tells lwjgl3ify that nothing is being typed any more.
        if (edit != Edit.NONE) field.setFocused(false);
        edit = Edit.NONE;
        editing = null;
    }

    private void commitEdit() {
        Edit was = edit;
        QueuedRecipe r = editing;
        endEdit();
        if (was == Edit.NONE) return;
        String t = field.getText()
            .trim();
        if (was == Edit.MACHINE) {
            if (!t.isEmpty() && !t.equals(r.machine)) {
                ModData.setMachine(r, t);
                Ui.loadMachineIcons();
            }
        } else if (was == Edit.MULTIPLIER) {
            int m = Multiplier.parse(t, r);
            setMult(r, m > 0 ? m : multBefore);
        } else {
            int n = 0;
            for (QueuedRecipe q : ModData.queue) {
                int m = q.crafting ? -1 : Multiplier.parse(t, q);
                if (m <= 0) continue;
                q.multiplier = m;
                n++;
            }
            if (n > 0) {
                ModData.save();
                note("Set " + Ui.plural(n, "multiplier"));
            }
        }
    }

    private void cancelEdit() {
        if (edit == Edit.MULTIPLIER) editing.multiplier = multBefore;
        endEdit();
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (edit == Edit.NONE) {
            super.keyTyped(c, key);
            return;
        }
        boolean mult = edit == Edit.MULTIPLIER;
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) commitEdit();
        else if (key == Keyboard.KEY_ESCAPE) cancelEdit();
        else if (mult && (key == Keyboard.KEY_TAB || key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN))
            editNext(key == Keyboard.KEY_UP || key == Keyboard.KEY_TAB && isShiftKeyDown() ? -1 : 1);
        else {
            field.textboxKeyTyped(c, key);
            if (edit != Edit.MACHINE) dropLetters();
            // Show the amounts while typing.
            if (mult) {
                int m = Multiplier.parse(field.getText(), editing);
                editing.multiplier = m > 0 ? m : multBefore;
            }
        }
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (edit != Edit.NONE) field.updateCursorCounter();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        commitEdit();
        if (b.id == 0) {
            back();
        } else if (b.id == 1) {
            if (System.currentTimeMillis() - clearAsked < 3000) {
                ModData.queue.clear();
                ModData.save();
                clearAsked = 0;
            } else clearAsked = System.currentTimeMillis();
        } else if (b.id == 2) {
            String text = Share.write(ModData.queue, ModData.machineByHandler);
            if (text != null) setClipboardString(text);
            note(
                text == null ? "Couldn't export, see the log"
                    : "Copied " + Ui.plural(ModData.queue.size(), "recipe")
                        + " and "
                        + Ui.plural(ModData.machineByHandler.size(), "machine name"));
        } else if (b.id == 3) {
            Share.Result res = Share.importText(getClipboardString());
            Ui.loadMachineIcons();
            note(res.summary());
        }
    }

    @Override
    protected void back() {
        commitEdit();
        if (parent != null) mc.displayGuiScreen(parent);
        else if (mc.thePlayer == null) mc.displayGuiScreen(null);
        // Also closes a chest or the like on the server; NEI may have replaced the open container meanwhile.
        else if (!backToInventory) mc.thePlayer.closeScreen();
        else if (mc.playerController.isInCreativeMode()) mc.displayGuiScreen(new GuiContainerCreative(mc.thePlayer));
        else mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
        commitEdit();
        ModData.save();
    }
}
