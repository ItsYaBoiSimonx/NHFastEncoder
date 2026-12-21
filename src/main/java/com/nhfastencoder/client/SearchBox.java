package com.nhfastencoder.client;

import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;

import org.lwjgl.input.Keyboard;

/** A search field with a magnifier, a hint while it is empty, and a cross to clear it. */
public class SearchBox {

    private final String hint;
    private GuiTextField field;
    private int x, y, w;
    private static final int H = 16;

    public SearchBox(String hint) {
        this.hint = hint;
    }

    public void place(int x, int y, int w) {
        String old = field == null ? "" : field.getText();
        boolean focused = field != null && field.isFocused();
        this.x = x;
        this.y = y;
        this.w = w;
        field = new GuiTextField(Minecraft.getMinecraft().fontRenderer, x + 15, y + 4, w - 28, 9);
        field.setEnableBackgroundDrawing(false);
        field.setMaxStringLength(60);
        field.setTextColor(Ui.TEXT & 0xFFFFFF);
        field.setText(old);
        field.setFocused(focused);
    }

    public void draw(int mx, int my) {
        Ui.box(x, y, w, H, Ui.INSET, field.isFocused() ? Ui.ACCENT : 0xFF323C4A);
        Ui.magnifier(x + 5, y + 5, Ui.MUTED);
        if (field.getText()
            .isEmpty() && !field.isFocused()) Ui.text(Ui.fit(hint, w - 20), x + 15, y + 4, Ui.FAINT);
        field.drawTextBox();
        if (!field.getText()
            .isEmpty()) Ui.cross(x + w - 10, y + 6, Ui.in(mx, my, x + w - 14, y, 14, H) ? Ui.TEXT : Ui.MUTED);
    }

    /** Returns true if the text was cleared. */
    public boolean click(int mx, int my, int button) {
        boolean inside = Ui.in(mx, my, x, y, w, H);
        boolean clear = inside && (button == 1 || mx >= x + w - 14)
            && !field.getText()
                .isEmpty();
        if (clear) field.setText("");
        else if (inside) field.mouseClicked(Math.max(mx, x + 15), y + 5, button);
        field.setFocused(inside);
        return clear;
    }

    /** Returns true if the field took the key. */
    public boolean type(char c, int key) {
        if (!field.isFocused()) return false;
        if (key == Keyboard.KEY_ESCAPE || key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            field.setFocused(false);
            return true;
        }
        field.textboxKeyTyped(c, key);
        return true;
    }

    public void tick() {
        if (field != null) field.updateCursorCounter();
    }

    public void set(String s) {
        field.setText(s);
    }

    /** True if every word typed appears in the text. */
    public boolean matches(String text) {
        String q = field == null ? ""
            : field.getText()
                .trim()
                .toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return true;
        String t = text.toLowerCase(Locale.ROOT);
        for (String word : q.split("\\s+")) if (!t.contains(word)) return false;
        return true;
    }
}
