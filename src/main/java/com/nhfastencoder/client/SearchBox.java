package com.nhfastencoder.client;

import java.util.Locale;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A search field with a magnifier, a hint while it is empty, and a cross to clear it. */
public class SearchBox {

    private static final int H = 16;

    private final String hint;
    private EditBox field;
    private int x, y, w;

    public SearchBox(String hint) {
        this.hint = hint;
    }

    public static EditBox field(int x, int y, int w, int maxLength, String text) {
        EditBox f = new EditBox(Minecraft.getInstance().font, x, y, w, 9, Component.empty());
        f.setBordered(false);
        f.setMaxLength(maxLength);
        f.setTextColor(Ui.TEXT & 0xFFFFFF);
        f.setValue(text);
        return f;
    }

    public void place(int x, int y, int w) {
        String old = field == null ? "" : field.getValue();
        boolean focused = focused();
        this.x = x;
        this.y = y;
        this.w = w;
        field = field(x + 15, y + 4, w - 28, 60, old);
        field.setFocused(focused);
    }

    public boolean focused() {
        return field != null && field.isFocused();
    }

    public void draw(GuiGraphics g, int mx, int my) {
        Ui.box(x, y, w, H, Ui.INSET, field.isFocused() ? Ui.ACCENT : 0xFF323C4A);
        Ui.magnifier(x + 5, y + 5, Ui.MUTED);
        boolean empty = field.getValue()
            .isEmpty();
        if (empty && !field.isFocused()) Ui.text(Ui.fit(hint, w - 20), x + 15, y + 4, Ui.FAINT);
        field.render(g, mx, my, 0);
        if (!empty) Ui.cross(x + w - 10, y + 6, Ui.in(mx, my, x + w - 14, y, 14, H) ? Ui.TEXT : Ui.MUTED);
    }

    /** Returns true if the text was cleared. */
    public boolean click(int mx, int my, int button) {
        boolean inside = Ui.in(mx, my, x, y, w, H);
        boolean clear = inside && (button == 1 || mx >= x + w - 14)
            && !field.getValue()
                .isEmpty();
        if (clear) field.setValue("");
        else if (inside) field.mouseClicked(Math.max(mx, x + 15), y + 5, button);
        field.setFocused(inside);
        return clear;
    }

    public boolean type(char c, int modifiers) {
        return focused() && field.charTyped(c, modifiers);
    }

    /** Returns true if the field took the key. */
    public boolean key(int key, int scan, int modifiers) {
        if (!focused()) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            field.setFocused(false);
            return true;
        }
        field.keyPressed(key, scan, modifiers);
        return true;
    }

    public void tick() {
        if (field != null) field.tick();
    }

    /** True if every word typed appears in the text. */
    public boolean matches(String text) {
        String q = field == null ? ""
            : field.getValue()
                .trim()
                .toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return true;
        String t = text.toLowerCase(Locale.ROOT);
        for (String word : q.split("\\s+")) if (!t.contains(word)) return false;
        return true;
    }
}
