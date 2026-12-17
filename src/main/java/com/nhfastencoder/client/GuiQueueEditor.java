package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * The "picking stage" editor: one row per queued recipe. Click an output to drop it (byproducts), use - / + or the
 * mouse wheel on the multiplier, and click the machine name to change which machine that recipe type goes to.
 */
public class GuiQueueEditor extends GuiScreen {

    private static final int ROW_H = 22;
    private static final int REMOVE_W = 12;
    private static final int MACHINE_W = 96;
    private static final int MULT_W = 66;
    private static final int ICON = 18;

    private final boolean backToInventory;
    private int left, top, w, visibleRows, scroll;

    private GuiTextField machineField;
    private QueuedRecipe editing;

    private List<String> tooltip;
    private int tooltipX, tooltipY;

    public GuiQueueEditor(boolean backToInventory) {
        this.backToInventory = backToInventory;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        w = Math.min(width - 20, 520);
        left = (width - w) / 2;
        top = 36;
        visibleRows = Math.max(1, (height - top - 32) / ROW_H);
        buttonList.clear();
        buttonList.add(new GuiButton(1, left, height - 24, 90, 20, "Clear queue"));
        buttonList.add(new GuiButton(0, left + w - 90, height - 24, 90, 20, "Done"));
        clampScroll();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    // ------------------------------------------------------------------ layout helpers

    private int machineX() {
        return left + REMOVE_W + 4;
    }

    private int inputsX() {
        return machineX() + MACHINE_W + 6;
    }

    private int multX() {
        return left + w - MULT_W;
    }

    private int outputsCount(QueuedRecipe r) {
        return Math.min(r.outputs.size(), 6);
    }

    private int outputsX(QueuedRecipe r) {
        return multX() - 6 - outputsCount(r) * ICON;
    }

    private int maxInputIcons(QueuedRecipe r) {
        int space = outputsX(r) - 16 - inputsX();
        return Math.max(1, space / ICON);
    }

    private int rowAt(int my) {
        if (my < top || my >= top + visibleRows * ROW_H) return -1;
        int i = scroll + (my - top) / ROW_H;
        return i < ModData.queue.size() ? i : -1;
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, ModData.queue.size() - visibleRows));
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        tooltip = null;
        List<QueuedRecipe> q = ModData.queue;

        drawCenteredString(
            fontRendererObj,
            "NHFastEncoder - " + q.size() + " recipe(s) queued",
            width / 2,
            8,
            0xFFFFFF);
        drawCenteredString(
            fontRendererObj,
            EnumChatFormatting.GRAY + "Click an output to drop it. Wheel or -/+ changes the multiplier (Shift = x10). "
                + "Click a machine name to change it.",
            width / 2,
            20,
            0xFFFFFF);

        if (q.isEmpty()) {
            drawCenteredString(
                fontRendererObj,
                "Nothing queued. In any inventory screen, hover a bookmark group in NEI and press "
                    + Keyboard.getKeyName(ClientEvents.PICK.getKeyCode())
                    + ".",
                width / 2,
                top + 20,
                0xAAAAAA);
        }

        for (int i = scroll; i < Math.min(q.size(), scroll + visibleRows); i++) {
            drawRow(q.get(i), top + (i - scroll) * ROW_H, i, mx, my);
        }

        if (q.size() > visibleRows) {
            String s = (scroll + 1) + "-" + Math.min(q.size(), scroll + visibleRows) + " of " + q.size();
            drawCenteredString(fontRendererObj, s, width / 2, height - 18, 0xAAAAAA);
        }

        super.drawScreen(mx, my, partial);
        if (tooltip != null) drawHoveringText(tooltip, tooltipX, tooltipY, fontRendererObj);
    }

    private void drawRow(QueuedRecipe r, int y, int index, int mx, int my) {
        drawRect(left, y, left + w, y + ROW_H - 2, index % 2 == 0 ? 0x40000000 : 0x60000000);
        int cy = y + 2;

        // remove
        boolean overRemove = in(mx, my, left, y, REMOVE_W, ROW_H - 2);
        fontRendererObj.drawString("x", left + 3, cy + 4, overRemove ? 0xFF5555 : 0xAA4444);
        if (overRemove) tip(mx, my, "Remove from queue");

        // machine
        int bx = machineX();
        if (editing == r && machineField != null) {
            machineField.drawTextBox();
        } else {
            boolean bound = ModData.isBound(r.target());
            boolean over = in(mx, my, bx, cy, MACHINE_W, 16);
            drawRect(bx, cy, bx + MACHINE_W, cy + 16, over ? 0xFF555555 : 0xFF333333);
            String c = "c" + r.circuit;
            int cw = fontRendererObj.getStringWidth(c);
            String m = fontRendererObj
                .trimStringToWidth(r.machine.isEmpty() ? "(none)" : r.machine, MACHINE_W - 10 - cw);
            fontRendererObj.drawString(m, bx + 3, cy + 4, bound ? 0x55FF55 : 0xFFFF55);
            fontRendererObj.drawString(c, bx + MACHINE_W - 3 - cw, cy + 4, 0xAAAAAA);
            if (over) {
                List<String> t = new ArrayList<>();
                t.add("Machine: " + r.machine);
                t.add(
                    "Circuit: " + r.circuit
                        + EnumChatFormatting.GRAY
                        + (r.circuit == 0 ? " (also used when the recipe has none)" : ""));
                t.add(EnumChatFormatting.GRAY + "The circuit picks the interface; it isn't put in the pattern.");
                t.add(EnumChatFormatting.GRAY + "NEI recipe type: " + r.recipeName);
                List<InterfaceRef> refs = ModData.getBindings(r.target());
                if (refs.isEmpty()) t.add(EnumChatFormatting.YELLOW + "Not bound to an interface yet");
                else if (refs.size() == 1) t.add(
                    EnumChatFormatting.GREEN + "Uploads to "
                        + refs.get(0)
                            .describe());
                else {
                    t.add(EnumChatFormatting.GREEN + "Uploads to one of " + refs.size() + " interfaces:");
                    for (InterfaceRef ref : refs) t.add(EnumChatFormatting.GRAY + "  " + ref.describe());
                }
                t.add(EnumChatFormatting.GRAY + "Click to rename. Applies to every recipe of this type.");
                tip(mx, my, t);
            }
        }

        long mult = r.effectiveMultiplier();

        // inputs
        int ix = inputsX();
        int max = maxInputIcons(r);
        int shown = r.inputs.size() > max ? max - 1 : r.inputs.size();
        for (int i = 0; i < shown; i++) {
            long amt = r.inputAmounts.get(i) * mult;
            drawStack(r.inputs.get(i), ix + i * ICON, cy, amt);
            if (in(mx, my, ix + i * ICON, cy, 16, 16)) itemTip(mx, my, r.inputs.get(i), amt, null);
        }
        if (shown < r.inputs.size()) {
            fontRendererObj.drawString("+" + (r.inputs.size() - shown), ix + shown * ICON + 2, cy + 4, 0xAAAAAA);
        }

        // arrow
        int ox = outputsX(r);
        boolean forced = r.forceEncode && ModConfig.skipExisting && KnownPatterns.madeBy(r) != null;
        fontRendererObj.drawString(forced ? "=>" : "->", ox - 14, cy + 4, forced ? 0xFFAA00 : 0xAAAAAA);

        // outputs
        for (int i = 0; i < outputsCount(r); i++) {
            int x = ox + i * ICON;
            long amt = r.outputAmounts.get(i) * mult;
            drawStack(r.outputs.get(i), x, cy, amt);
            boolean on = r.outputEnabled.get(i);
            if (!on) {
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                drawRect(x - 1, cy - 1, x + 17, cy + 17, 0xB0200000);
                fontRendererObj.drawStringWithShadow("x", x + 5, cy + 4, 0xFF4444);
            }
            if (in(mx, my, x, cy, 16, 16)) {
                String extra = (r.outputChances.get(i) < 10000 ? "Chance: " + (r.outputChances.get(i) / 100.0) + "%\n"
                    : "") + (on ? "Click to drop this output" : "Dropped - click to keep it");
                itemTip(mx, my, r.outputs.get(i), amt, extra);
            }
        }
        if (r.outputs.size() > outputsCount(r)) {
            fontRendererObj.drawString("+", multX() - 6, cy + 4, 0xAAAAAA);
        }

        String made = KnownPatterns.alreadyMadeBy(r);
        int rx = inputsX() - 2, rw = multX() - 4 - rx;
        if (made != null) {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            drawRect(rx, y, rx + rw, y + ROW_H - 2, 0xD0101010);
            String t = fontRendererObj.trimStringToWidth("Skipped: " + made, rw - 6);
            fontRendererObj.drawStringWithShadow(t, rx + 4, cy + 4, 0x88CC88);
            if (in(mx, my, rx, y, rw, ROW_H - 2)) {
                List<String> tt = new ArrayList<>();
                tt.add("Skipped: " + made);
                tt.add(EnumChatFormatting.GRAY + "Encode leaves this recipe out and removes it from the queue.");
                tt.add(EnumChatFormatting.AQUA + "Click to encode it anyway.");
                tip(mx, my, tt);
            }
        } else if (forced && in(mx, my, ox - 14, cy, 12, 16)) {
            tip(mx, my, "Encoding anyway, though it's " + KnownPatterns.madeBy(r) + ". Click to skip it again.");
        }

        // multiplier
        int mxl = multX();
        if (r.crafting) {
            fontRendererObj.drawString("crafting", mxl + 10, cy + 4, 0x888888);
        } else {
            boolean overMinus = in(mx, my, mxl, cy, 12, 16);
            boolean overPlus = in(mx, my, mxl + MULT_W - 12, cy, 12, 16);
            fontRendererObj.drawString("-", mxl + 3, cy + 4, overMinus ? 0xFFFFFF : 0xAAAAAA);
            fontRendererObj.drawString("+", mxl + MULT_W - 9, cy + 4, overPlus ? 0xFFFFFF : 0xAAAAAA);
            String ms = "x" + r.multiplier;
            fontRendererObj.drawString(ms, mxl + (MULT_W - fontRendererObj.getStringWidth(ms)) / 2, cy + 4, 0xFFFFFF);
        }
    }

    private void drawStack(ItemStack s, int x, int y, long amount) {
        GL11.glPushMatrix();
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        RenderHelper.enableGUIStandardItemLighting();
        itemRender.zLevel = 100.0F;
        ItemStack one = s.copy();
        one.stackSize = 1;
        itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), one, x, y);
        itemRender.renderItemOverlayIntoGUI(
            fontRendererObj,
            mc.getTextureManager(),
            one,
            x,
            y,
            amount == 1 ? "" : compact(amount));
        itemRender.zLevel = 0.0F;
        RenderHelper.disableStandardItemLighting();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        GL11.glPopMatrix();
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

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void tip(int mx, int my, String line) {
        List<String> t = new ArrayList<>();
        t.add(line);
        tip(mx, my, t);
    }

    private void tip(int mx, int my, List<String> lines) {
        tooltip = lines;
        tooltipX = mx;
        tooltipY = my;
    }

    @SuppressWarnings("unchecked")
    private void itemTip(int mx, int my, ItemStack s, long amount, String extra) {
        List<String> t = new ArrayList<>();
        try {
            t.addAll(s.getTooltip(mc.thePlayer, mc.gameSettings.advancedItemTooltips));
        } catch (Exception e) {
            t.add(s.getDisplayName());
        }
        t.add(EnumChatFormatting.GRAY + "Amount in pattern: " + amount);
        if (extra != null) for (String l : extra.split("\n")) t.add(EnumChatFormatting.AQUA + l);
        tip(mx, my, t);
    }

    // ------------------------------------------------------------------ input

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (machineField != null) {
            if (in(mx, my, machineField.xPosition, machineField.yPosition, machineField.width, machineField.height)) {
                machineField.mouseClicked(mx, my, button);
                return;
            }
            commitEdit();
        }
        super.mouseClicked(mx, my, button);

        int row = rowAt(my);
        if (row < 0 || button != 0) return;
        QueuedRecipe r = ModData.queue.get(row);
        int y = top + (row - scroll) * ROW_H;
        int cy = y + 2;

        if (in(mx, my, left, y, REMOVE_W, ROW_H - 2)) {
            ModData.queue.remove(row);
            clampScroll();
            ModData.save();
            return;
        }
        int rx = inputsX() - 2;
        if (KnownPatterns.alreadyMadeBy(r) != null && in(mx, my, rx, y, multX() - 4 - rx, ROW_H - 2)) {
            r.forceEncode = true;
            ModData.save();
            return;
        }
        if (r.forceEncode && in(mx, my, outputsX(r) - 14, cy, 12, 16)) {
            r.forceEncode = false;
            ModData.save();
            return;
        }
        if (in(mx, my, machineX(), cy, MACHINE_W, 16)) {
            startEdit(r, cy);
            return;
        }
        int ox = outputsX(r);
        for (int i = 0; i < outputsCount(r); i++) {
            if (in(mx, my, ox + i * ICON, cy, 16, 16)) {
                r.outputEnabled.set(i, !r.outputEnabled.get(i));
                ModData.save();
                return;
            }
        }
        if (!r.crafting) {
            int step = isShiftKeyDown() ? 10 : 1;
            if (in(mx, my, multX(), cy, 12, 16)) changeMult(r, -step);
            else if (in(mx, my, multX() + MULT_W - 12, cy, 12, 16)) changeMult(r, step);
        }
    }

    private void changeMult(QueuedRecipe r, int delta) {
        r.multiplier = Math.max(1, Math.min(1_000_000, r.multiplier + delta));
        ModData.save();
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        int row = rowAt(my);
        if (row >= 0 && mx >= multX() && !ModData.queue.get(row).crafting) {
            changeMult(ModData.queue.get(row), (wheel > 0 ? 1 : -1) * (isShiftKeyDown() ? 10 : 1));
        } else {
            scroll += wheel > 0 ? -1 : 1;
            clampScroll();
        }
    }

    private void startEdit(QueuedRecipe r, int y) {
        editing = r;
        machineField = new GuiTextField(fontRendererObj, machineX(), y, MACHINE_W, 16);
        machineField.setMaxStringLength(48);
        machineField.setText(r.machine);
        machineField.setFocused(true);
    }

    private void commitEdit() {
        if (editing != null && machineField != null) {
            String t = machineField.getText()
                .trim();
            if (!t.isEmpty() && !t.equals(editing.machine)) ModData.setMachine(editing, t);
        }
        editing = null;
        machineField = null;
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (machineField != null) {
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
                commitEdit();
            } else if (key == Keyboard.KEY_ESCAPE) {
                editing = null;
                machineField = null;
            } else {
                machineField.textboxKeyTyped(c, key);
            }
            return;
        }
        if (key == Keyboard.KEY_ESCAPE || key == mc.gameSettings.keyBindInventory.getKeyCode()) {
            close();
        }
    }

    @Override
    public void updateScreen() {
        if (machineField != null) machineField.updateCursorCounter();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 0) {
            close();
        } else if (b.id == 1) {
            if (isShiftKeyDown()) {
                ModData.queue.clear();
                ModData.save();
                scroll = 0;
            } else {
                b.displayString = "Shift-click to clear";
            }
        }
    }

    private void close() {
        commitEdit();
        if (!backToInventory || mc.thePlayer == null) {
            mc.displayGuiScreen(null);
        } else if (mc.playerController.isInCreativeMode()) {
            mc.displayGuiScreen(new GuiContainerCreative(mc.thePlayer));
        } else {
            mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        commitEdit();
        ModData.save();
    }
}
