package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/** Base of NHFastEncoder's own screens: a centred window with a title bar, scroll lists, search boxes and tooltips. */
public abstract class UiScreen extends Screen {

    protected static final int HEADER = 20, FOOTER = 26, PAD = 8;

    /** The window. */
    protected int px, py, pw, ph;
    protected final List<ScrollList> lists = new ArrayList<>();
    protected final List<SearchBox> searches = new ArrayList<>();
    /** What this frame is drawn on. */
    protected GuiGraphics graphics;
    private List<String> tooltip;
    private int tipX, tipY;

    protected UiScreen(String title) {
        super(Component.literal(title));
    }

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
    }

    protected int footerY() {
        return py + ph - 21;
    }

    /** Adds a button; clicking it calls {@link #action} with its id. */
    protected FlatButton button(int id, int x, int y, int w, String text, FlatButton.Kind kind) {
        return addRenderableWidget(new FlatButton(x, y, w, 16, text, kind, () -> action(id)));
    }

    protected abstract void action(int id);

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        Ui.begin(g);
        renderBackground(g);
        graphics = g;
        tooltip = null;
        Ui.window(px, py, pw, ph, HEADER);
        Ui.text(getTitle().getString(), px + 9, py + 7, Ui.TEXT);
        boolean overClose = overClose(mx, my);
        if (overClose) Ui.round(px + pw - 17, py + 3, 14, 14, 0xFF7A2F2C);
        Ui.cross(px + pw - 12, py + 8, overClose ? Ui.TEXT : Ui.MUTED);
        int room = pw - 40 - Ui.width(getTitle().getString());
        Ui.textRight(Ui.fit(summary(), room), px + pw - 24, py + 7, Ui.MUTED);
        drawContents(mx, my);
        super.render(g, mx, my, partial);
        if (tooltip == null) return;
        List<Component> lines = new ArrayList<>();
        for (String l : tooltip) lines.add(Component.literal(l));
        g.renderComponentTooltip(font, lines, tipX, tipY);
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

    protected void keyTip(int mx, int my, AEKey k, String... extra) {
        List<String> t = new ArrayList<>();
        try {
            for (Component c : AEKeyRendering.getTooltip(k)) t.add(legacy(c));
        } catch (RuntimeException e) {
            t.add(Keys.name(k));
        }
        for (String l : extra) if (l != null) t.add(l);
        tip(mx, my, t);
    }

    /** A component as text with formatting codes, to keep its colours. */
    private static String legacy(Component c) {
        StringBuilder sb = new StringBuilder();
        c.visit((style, text) -> {
            if (style.getColor() != null) {
                ChatFormatting f = ChatFormatting.getByName(
                    style.getColor()
                        .serialize());
                if (f != null) sb.append(f);
            }
            sb.append(text)
                .append(ChatFormatting.RESET);
            return Optional.empty();
        }, Style.EMPTY);
        return sb.toString();
    }

    protected static String gray(String s) {
        return ChatFormatting.GRAY + s;
    }

    // ---------------------------------------------------------------- input

    /** A click inside the window that no button, search box or scrollbar took. */
    protected void clicked(int mx, int my, int button) {}

    /** The wheel moved; return true if used, otherwise the list under the mouse scrolls. */
    protected boolean wheel(int mx, int my, int notches) {
        return false;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int mx = (int) x, my = (int) y;
        if (button == 0 && overClose(mx, my)) {
            back();
            return true;
        }
        boolean changed = false;
        for (SearchBox s : searches) changed |= s.click(mx, my, button);
        if (changed) searchChanged();
        if (button == 0) for (ScrollList l : lists) if (l.press(mx, my)) return true;
        if (super.mouseClicked(x, y, button)) return true;
        clicked(mx, my, button);
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        for (ScrollList l : lists) l.drag((int) y);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        for (ScrollList l : lists) l.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        int mx = (int) x, my = (int) y, notches = delta > 0 ? 1 : -1;
        if (wheel(mx, my, notches)) return true;
        for (ScrollList l : lists) if (l.over(mx, my)) l.wheel(notches);
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        for (SearchBox s : searches) {
            if (s.type(c, modifiers)) {
                searchChanged();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        for (SearchBox s : searches) {
            if (s.key(key, scan, modifiers)) {
                searchChanged();
                return true;
            }
        }
        if (minecraft.options.keyInventory.matches(key, scan)) {
            back();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /** Escape. */
    @Override
    public void onClose() {
        back();
    }

    @Override
    public void tick() {
        for (SearchBox s : searches) s.tick();
    }
}
