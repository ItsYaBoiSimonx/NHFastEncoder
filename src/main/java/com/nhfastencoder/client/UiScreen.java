package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Base of NHFastEncoder's own screens: a centred window with a title bar, scroll lists, search boxes and tooltips. */
public abstract class UiScreen extends GuiScreen {

    protected static final int HEADER = 20, FOOTER = 26, PAD = 8;

    /** The window. */
    protected int px, py, pw, ph;
    protected final List<ScrollList> lists = new ArrayList<>();
    protected final List<SearchBox> searches = new ArrayList<>();
    private List<String> tooltip;
    private int tipX, tipY;

    protected abstract String title();

    /** Short text at the right of the title bar. */
    protected abstract String summary();

    protected abstract void drawContents(int mx, int my);

    /** Leaves the screen (Esc, the inventory key, or the cross). */
    protected abstract void back();

    /** Called when text in a search box changed. */
    protected void searchChanged() {}

    protected void layout(int maxW, int maxH) {
        pw = Math.min(width - 16, maxW);
        ph = Math.min(height - 12, maxH);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        buttonList.clear();
        Keyboard.enableRepeatEvents(true);
    }

    protected int footerY() {
        return py + ph - 21;
    }

    @SuppressWarnings("unchecked")
    protected FlatButton button(int id, int x, int y, int w, String text, FlatButton.Kind kind) {
        FlatButton b = new FlatButton(id, x, y, w, 16, text, kind);
        buttonList.add(b);
        return b;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        tooltip = null;
        Ui.window(px, py, pw, ph, HEADER);
        Ui.text(title(), px + 9, py + 7, Ui.TEXT);
        boolean overClose = overClose(mx, my);
        if (overClose) Ui.round(px + pw - 17, py + 3, 14, 14, 0xFF7A2F2C);
        Ui.cross(px + pw - 12, py + 8, overClose ? Ui.TEXT : Ui.MUTED);
        int room = pw - 40 - Ui.width(title());
        Ui.textRight(Ui.fit(summary(), room), px + pw - 24, py + 7, Ui.MUTED);
        drawContents(mx, my);
        super.drawScreen(mx, my, partial);
        if (tooltip != null) drawHoveringText(tooltip, tipX, tipY, fontRendererObj);
    }

    private boolean overClose(int mx, int my) {
        return Ui.in(mx, my, px + pw - 17, py + 3, 14, 14);
    }

    protected void tip(int mx, int my, String... lines) {
        tip(mx, my, new ArrayList<>(Arrays.asList(lines)));
    }

    protected void tip(int mx, int my, List<String> lines) {
        tooltip = lines;
        tipX = mx;
        tipY = my;
    }

    @SuppressWarnings("unchecked")
    protected void itemTip(int mx, int my, ItemStack s, String... extra) {
        List<String> t = new ArrayList<>();
        try {
            t.addAll(s.getTooltip(mc.thePlayer, mc.gameSettings.advancedItemTooltips));
        } catch (Exception e) {
            t.add(s.getDisplayName());
        }
        for (String l : extra) if (l != null) t.add(l);
        tip(mx, my, t);
    }

    protected static String gray(String s) {
        return EnumChatFormatting.GRAY + s;
    }

    // ---------------------------------------------------------------- input

    /** A click inside the window that no button, search box or scrollbar took. */
    protected void clicked(int mx, int my, int button) {}

    /** The wheel moved; return true if used, otherwise the list under the mouse scrolls. */
    protected boolean wheel(int mx, int my, int notches) {
        return false;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (button == 0 && overClose(mx, my)) {
            back();
            return;
        }
        boolean changed = false;
        for (SearchBox s : searches) changed |= s.click(mx, my, button);
        if (changed) searchChanged();
        if (button == 0) for (ScrollList l : lists) if (l.press(mx, my)) return;
        super.mouseClicked(mx, my, button);
        if (mc.currentScreen == this) clicked(mx, my, button);
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long held) {
        for (ScrollList l : lists) l.drag(my);
    }

    @Override
    protected void mouseMovedOrUp(int mx, int my, int button) {
        super.mouseMovedOrUp(mx, my, button);
        if (button >= 0) for (ScrollList l : lists) l.release();
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int d = Mouse.getEventDWheel();
        if (d == 0) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        int notches = d > 0 ? 1 : -1;
        if (wheel(mx, my, notches)) return;
        for (ScrollList l : lists) if (l.over(mx, my)) l.wheel(notches);
    }

    @Override
    protected void keyTyped(char c, int key) {
        for (SearchBox s : searches) {
            if (s.type(c, key)) {
                searchChanged();
                return;
            }
        }
        if (key == Keyboard.KEY_ESCAPE || key == mc.gameSettings.keyBindInventory.getKeyCode()) back();
    }

    @Override
    public void updateScreen() {
        for (SearchBox s : searches) s.tick();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }
}
