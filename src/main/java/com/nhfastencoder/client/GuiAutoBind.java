package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import appeng.client.gui.implementations.GuiInterfaceTerminal;

/**
 * Lists the bindings {@link AutoBind} guessed from interface names, for the player to confirm or deny one by one.
 * Opened from the Interface Terminal and returns to it; AE2 supports reopening its terminal like this (NEI does it).
 */
public class GuiAutoBind extends GuiScreen {

    private static final int ROW_H = 22;
    private static final int YES_W = 24, NO_W = 22;
    private static final int NAME_W = 150;
    private static final int TARGET_W = 150;

    private final GuiInterfaceTerminal parent;
    private final AutoBind.Result result;
    private int left, top, w, visibleRows, scroll;
    private List<String> tooltip;
    private int tipX, tipY;

    public GuiAutoBind(GuiInterfaceTerminal parent, AutoBind.Result result) {
        this.parent = parent;
        this.result = result;
    }

    @Override
    public void initGui() {
        w = Math.min(width - 20, 470);
        left = (width - w) / 2;
        top = 44;
        visibleRows = Math.max(1, (height - top - 32) / ROW_H);
        buttonList.clear();
        buttonList.add(new GuiButton(0, left, height - 24, 80, 20, "Accept all"));
        buttonList.add(new GuiButton(1, left + w - 160, height - 24, 76, 20, "Cancel"));
        buttonList.add(new GuiButton(2, left + w - 80, height - 24, 80, 20, "Apply"));
        clampScroll();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private List<AutoBind.Suggestion> rows() {
        return result.suggestions;
    }

    private int yesX() {
        return left;
    }

    private int noX() {
        return left + YES_W + 2;
    }

    private int nameX() {
        return noX() + NO_W + 6;
    }

    private int targetX() {
        return nameX() + NAME_W + 18;
    }

    private int noteX() {
        return targetX() + TARGET_W + 6;
    }

    private int rowAt(int my) {
        if (my < top || my >= top + visibleRows * ROW_H) return -1;
        int i = scroll + (my - top) / ROW_H;
        return i < rows().size() ? i : -1;
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, rows().size() - visibleRows));
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        tooltip = null;
        drawCenteredString(
            fontRendererObj,
            "Auto-bind - " + rows().size() + " guess(es) from interface names",
            width / 2,
            8,
            0xFFFFFF);
        List<String> notes = new ArrayList<>();
        if (result.alreadyBound > 0) notes.add(result.alreadyBound + " already bound");
        if (result.denied > 0) notes.add(result.denied + " denied before");
        if (result.unrecognised > 0) notes.add(result.unrecognised + " names not recognised");
        drawCenteredString(
            fontRendererObj,
            EnumChatFormatting.GRAY + "Yes / No each guess, then Apply. Click a machine to try the next guess."
                + (notes.isEmpty() ? "" : " (" + String.join(", ", notes) + ")"),
            width / 2,
            20,
            0xFFFFFF);
        drawString(fontRendererObj, EnumChatFormatting.GRAY + "Interface", nameX(), 32, 0xFFFFFF);
        drawString(fontRendererObj, EnumChatFormatting.GRAY + "Machine + circuit", targetX(), 32, 0xFFFFFF);

        if (rows().isEmpty()) {
            drawCenteredString(
                fontRendererObj,
                "Nothing to suggest. Name interfaces like \"LCR [3]\" or \"Mixing [2]\".",
                width / 2,
                top + 20,
                0xAAAAAA);
        }
        for (int i = scroll; i < Math.min(rows().size(), scroll + visibleRows); i++) {
            drawRow(rows().get(i), top + (i - scroll) * ROW_H, mx, my);
        }
        if (rows().size() > visibleRows) {
            String s = (scroll + 1) + "-" + Math.min(rows().size(), scroll + visibleRows) + " of " + rows().size();
            drawCenteredString(fontRendererObj, s, width / 2, height - 18, 0xAAAAAA);
        }
        super.drawScreen(mx, my, partial);
        if (tooltip != null) drawHoveringText(tooltip, tipX, tipY, fontRendererObj);
    }

    private void drawRow(AutoBind.Suggestion s, int y, int mx, int my) {
        int bg = switch (s.state) {
            case ACCEPT -> 0x6020A020;
            case DENY -> 0x60A02020;
            default -> 0x50000000;
        };
        drawRect(left, y, left + w, y + ROW_H - 2, bg);
        int cy = y + 2;

        box(yesX(), cy, YES_W, "Yes", s.state == AutoBind.State.ACCEPT, 0xFF2E7D32, mx, my);
        box(noX(), cy, NO_W, "No", s.state == AutoBind.State.DENY, 0xFF8E2424, mx, my);

        String name = fontRendererObj.trimStringToWidth(s.interfaceName, NAME_W);
        drawString(fontRendererObj, name, nameX(), cy + 4, 0xFFFFFF);
        if (in(mx, my, nameX(), cy, NAME_W, 16)) {
            tip(
                mx,
                my,
                s.interfaceName,
                EnumChatFormatting.GRAY + "" + s.ref.x + ", " + s.ref.y + ", " + s.ref.z + " (dim " + s.ref.dim + ")",
                EnumChatFormatting.GRAY + "Read as: \"" + s.label + "\", circuit " + s.circuit);
        }
        drawString(fontRendererObj, "->", targetX() - 14, cy + 4, 0xAAAAAA);

        Target t = s.target();
        boolean over = in(mx, my, targetX(), cy, TARGET_W, 16);
        drawRect(targetX(), cy, targetX() + TARGET_W, cy + 16, over ? 0xFF555555 : 0xFF333333);
        String c = "c" + t.circuit;
        int cw = fontRendererObj.getStringWidth(c);
        String more = s.machines.size() > 1 ? " (" + (s.choice + 1) + "/" + s.machines.size() + ")" : "";
        int mw = fontRendererObj.getStringWidth(more);
        String m = fontRendererObj.trimStringToWidth(t.machine, TARGET_W - 12 - cw - mw);
        drawString(fontRendererObj, m + EnumChatFormatting.DARK_GRAY + more, targetX() + 3, cy + 4, 0xFFFFFF);
        drawString(fontRendererObj, c, targetX() + TARGET_W - 3 - cw, cy + 4, 0xAAAAAA);
        if (over) {
            List<String> lines = new ArrayList<>();
            lines.add(t.longName());
            if (s.machines.size() > 1) {
                lines.add(EnumChatFormatting.GRAY + "Other guesses (click / right-click to switch):");
                for (int i = 0; i < s.machines.size(); i++) {
                    lines.add(
                        (i == s.choice ? EnumChatFormatting.WHITE + "> " : EnumChatFormatting.GRAY + "  ")
                            + s.machines.get(i));
                }
            }
            tip(mx, my, lines);
        }

        String note = note(s);
        if (note != null) {
            int nw = left + w - noteX() - 2;
            drawString(fontRendererObj, fontRendererObj.trimStringToWidth(note, nw), noteX(), cy + 4, 0xAAAAAA);
            if (in(mx, my, noteX(), cy, nw, 16)) tip(
                mx,
                my,
                t.longName() + " " + note,
                EnumChatFormatting.GRAY + "A machine can have several interfaces;",
                EnumChatFormatting.GRAY + "uploads go to whichever has the most free slots.");
        }
    }

    /**
     * How many other interfaces this machine + circuit would share patterns with (already bound, or accepted in another
     * row), or null if none. A machine may have any number of interfaces; uploads spread across them.
     */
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
        if (others == 0) return null;
        return "+ " + others + " other interface" + (others == 1 ? "" : "s");
    }

    private void box(int x, int y, int bw, String text, boolean on, int onColor, int mx, int my) {
        boolean over = in(mx, my, x, y, bw, 16);
        drawRect(x, y, x + bw, y + 16, on ? onColor : over ? 0xFF555555 : 0xFF333333);
        drawCenteredString(fontRendererObj, text, x + bw / 2, y + 4, on ? 0xFFFFFF : 0xBBBBBB);
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void tip(int mx, int my, String... lines) {
        List<String> l = new ArrayList<>();
        for (String s : lines) l.add(s);
        tip(mx, my, l);
    }

    private void tip(int mx, int my, List<String> lines) {
        tooltip = lines;
        tipX = mx;
        tipY = my;
    }

    // ------------------------------------------------------------------ input

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        super.mouseClicked(mx, my, button);
        int row = rowAt(my);
        if (row < 0) return;
        AutoBind.Suggestion s = rows().get(row);
        int cy = top + (row - scroll) * ROW_H + 2;
        if (button == 0 && in(mx, my, yesX(), cy, YES_W, 16)) {
            setState(s, s.state == AutoBind.State.ACCEPT ? AutoBind.State.UNDECIDED : AutoBind.State.ACCEPT);
        } else if (button == 0 && in(mx, my, noX(), cy, NO_W, 16)) {
            setState(s, s.state == AutoBind.State.DENY ? AutoBind.State.UNDECIDED : AutoBind.State.DENY);
        } else if (in(mx, my, targetX(), cy, TARGET_W, 16) && s.machines.size() > 1) {
            int n = s.machines.size();
            s.choice = Math.floorMod(s.choice + (button == 1 ? -1 : 1), n);
            if (s.state == AutoBind.State.ACCEPT) setState(s, AutoBind.State.ACCEPT);
        }
    }

    private void setState(AutoBind.Suggestion s, AutoBind.State state) {
        s.state = state;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        scroll += wheel > 0 ? -1 : 1;
        clampScroll();
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE || key == mc.gameSettings.keyBindInventory.getKeyCode()) back();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        switch (b.id) {
            case 0 -> {
                for (AutoBind.Suggestion s : rows()) {
                    if (s.state == AutoBind.State.UNDECIDED) setState(s, AutoBind.State.ACCEPT);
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

    private void back() {
        mc.displayGuiScreen(parent);
    }
}
