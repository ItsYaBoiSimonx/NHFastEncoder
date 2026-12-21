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

/**
 * The "picking stage" editor: one row per queued recipe. Click an output to drop it (byproducts), use - / + or the
 * mouse wheel on the multiplier, and click the machine name to change which machine that recipe type goes to.
 */
public class GuiQueueEditor extends UiScreen {

    private static final int ROW_H = 24, ICON = 20, REMOVE_W = 14, MULT_W = 62, MAX_OUTPUTS = 6;

    /** The terminal this was opened from, or null. */
    private final GuiScreen parent;
    private final boolean backToInventory;
    private final ScrollList list = new ScrollList(ROW_H);

    private GuiTextField machineField;
    private QueuedRecipe editing;
    private FlatButton clear;
    private long clearAsked;

    public GuiQueueEditor(GuiScreen parent, boolean backToInventory) {
        this.parent = parent;
        this.backToInventory = backToInventory;
        lists.add(list);
    }

    @Override
    public void initGui() {
        layout(580, 420);
        Ui.loadMachineIcons();
        commitEdit();
        int top = py + HEADER + 20;
        list.place(px + PAD, top, pw - PAD * 2, py + ph - FOOTER - 2 - top);
        list.setCount(ModData.queue.size());
        clear = button(1, px + PAD, footerY(), 90, "Clear queue", FlatButton.Kind.DANGER);
        button(0, px + pw - PAD - 60, footerY(), 60, "Done", FlatButton.Kind.PRIMARY);
    }

    // ---------------------------------------------------------------- layout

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
        int skipped = 0;
        for (QueuedRecipe r : ModData.queue) if (KnownPatterns.alreadyMadeBy(r) != null) skipped++;
        return Ui.plural(ModData.queue.size(), "recipe") + (skipped > 0 ? ", " + skipped + " skipped" : "");
    }

    @Override
    protected void drawContents(int mx, int my) {
        int cy = py + HEADER + 8;
        List<QueuedRecipe> q = ModData.queue;
        list.setCount(q.size());
        Ui.round(list.x - 1, list.y - 1, list.w + 2, list.h + 2, Ui.INSET);
        clear.enabled = !q.isEmpty();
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
            return;
        }
        Ui.text("Machine", machineX() + 3, cy, Ui.MUTED);
        Ui.text("Inputs", inputsX(), cy, Ui.MUTED);
        Ui.textRight("Outputs", multX() - 10, cy, Ui.MUTED);
        Ui.textCenter("Multiplier", multX() + MULT_W / 2, cy, Ui.MUTED);

        list.advance();
        int hmy = list.over(mx, my) ? my : -1;
        Ui.clip(list.x, list.y, list.w, list.h);
        for (int i = list.first(); i < list.end(); i++) drawRow(q.get(i), list.rowY(i), i, mx, hmy);
        Ui.unclip();
        list.drawBar(mx, my);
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
            Ui.textCenter("x" + r.multiplier, m + MULT_W / 2, y + 8, r.multiplier > 1 ? 0xFF9CC7F5 : Ui.TEXT);
            if (Ui.in(mx, my, m, y, MULT_W, ROW_H - 1)) {
                tip(mx, my, "Multiplier", gray("Scroll, or click - and +. Hold Shift for steps of 10."));
            }
        }
    }

    private static boolean isForced(QueuedRecipe r) {
        return r.forceEncode && ModConfig.skipExisting && KnownPatterns.madeBy(r) != null;
    }

    private void step(int x, int y, String s, int mx, int my) {
        boolean over = Ui.in(mx, my, x, y, 14, 15);
        Ui.round(x, y, 14, 15, over ? Ui.CONTROL_HOVER : Ui.CONTROL);
        Ui.textCenter(s, x + 7, y + 4, over ? Ui.TEXT : Ui.MUTED);
    }

    private void drawMachine(QueuedRecipe r, int y, int mx, int my) {
        int x = machineX(), w = machineW();
        if (editing == r && machineField != null) {
            Ui.box(x, y + 3, w, 17, Ui.INSET, Ui.ACCENT);
            machineField.yPosition = y + 7;
            machineField.drawTextBox();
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
        if (machineField != null) {
            if (Ui.in(mx, my, machineX(), machineField.yPosition - 4, machineW(), 17)) {
                machineField.mouseClicked(mx, machineField.yPosition + 1, button);
                return;
            }
            commitEdit();
        }
        super.mouseClicked(mx, my, button);
    }

    @Override
    protected void clicked(int mx, int my, int button) {
        int row = list.at(mx, my);
        if (row < 0 || row >= ModData.queue.size() || button != 0) return;
        QueuedRecipe r = ModData.queue.get(row);
        int y = list.rowY(row), cy = y + 4;

        if (Ui.in(mx, my, list.x, y, REMOVE_W, ROW_H - 1)) {
            ModData.queue.remove(row);
            list.setCount(ModData.queue.size());
            ModData.save();
            return;
        }
        if (Ui.in(mx, my, machineX(), y + 1, machineW(), ROW_H - 3)) {
            startEdit(r, y);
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
        if (!r.crafting) {
            int step = isShiftKeyDown() ? 10 : 1;
            if (Ui.in(mx, my, multX(), y + 4, 14, 15)) changeMult(r, -step);
            else if (Ui.in(mx, my, multX() + MULT_W - 14, y + 4, 14, 15)) changeMult(r, step);
        }
    }

    private void changeMult(QueuedRecipe r, int delta) {
        r.multiplier = Math.max(1, Math.min(1_000_000, r.multiplier + delta));
        ModData.save();
    }

    @Override
    protected boolean wheel(int mx, int my, int notches) {
        int row = list.at(mx, my);
        if (row < 0 || mx < multX() || ModData.queue.get(row).crafting) return false;
        changeMult(ModData.queue.get(row), notches * (isShiftKeyDown() ? 10 : 1));
        return true;
    }

    private void startEdit(QueuedRecipe r, int y) {
        editing = r;
        machineField = new GuiTextField(fontRendererObj, machineX() + 4, y + 7, machineW() - 8, 9);
        machineField.setEnableBackgroundDrawing(false);
        machineField.setMaxStringLength(48);
        machineField.setText(r.machine);
        machineField.setFocused(true);
    }

    private void commitEdit() {
        if (editing != null && machineField != null) {
            String t = machineField.getText()
                .trim();
            if (!t.isEmpty() && !t.equals(editing.machine)) {
                ModData.setMachine(editing, t);
                Ui.loadMachineIcons();
            }
        }
        editing = null;
        machineField = null;
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (machineField == null) {
            super.keyTyped(c, key);
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            commitEdit();
        } else if (key == Keyboard.KEY_ESCAPE) {
            editing = null;
            machineField = null;
        } else {
            machineField.textboxKeyTyped(c, key);
        }
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (machineField != null) machineField.updateCursorCounter();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 0) {
            back();
        } else if (b.id == 1) {
            if (System.currentTimeMillis() - clearAsked < 3000) {
                ModData.queue.clear();
                ModData.save();
                clearAsked = 0;
            } else clearAsked = System.currentTimeMillis();
        }
    }

    @Override
    protected void back() {
        commitEdit();
        if (parent != null) mc.displayGuiScreen(parent);
        else if (!backToInventory || mc.thePlayer == null) mc.displayGuiScreen(null);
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
