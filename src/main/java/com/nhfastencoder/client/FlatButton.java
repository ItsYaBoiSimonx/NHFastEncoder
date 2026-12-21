package com.nhfastencoder.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

/** A button in NHFastEncoder's style. */
public class FlatButton extends GuiButton {

    public enum Kind {
        NORMAL,
        PRIMARY,
        DANGER
    }

    public final Kind kind;

    public FlatButton(int id, int x, int y, int w, int h, String text, Kind kind) {
        super(id, x, y, w, h, text);
        this.kind = kind;
    }

    @Override
    public void drawButton(Minecraft mc, int mx, int my) {
        if (!visible) return;
        boolean over = Ui.in(mx, my, xPosition, yPosition, width, height);
        field_146123_n = over;
        int fill, border, text = Ui.TEXT;
        if (!enabled) {
            fill = 0xFF1D232C;
            border = 0xFF2A323E;
            text = Ui.FAINT;
        } else if (kind == Kind.PRIMARY) {
            fill = over ? 0xFF3E8FE0 : 0xFF2F76C0;
            border = over ? 0xFF8CC4FF : 0xFF4C9FF0;
            text = 0xFFFFFFFF;
        } else if (kind == Kind.DANGER) {
            fill = over ? 0xFF7A2F2C : Ui.CONTROL;
            border = over ? Ui.RED : 0xFF45505F;
        } else {
            fill = over ? Ui.CONTROL_HOVER : Ui.CONTROL;
            border = over ? 0xFF7C8CA2 : 0xFF45505F;
        }
        Ui.box(xPosition, yPosition, width, height, fill, border);
        Ui.textCenter(Ui.fit(displayString, width - 6), xPosition + width / 2, yPosition + (height - 8) / 2, text);
        mouseDragged(mc, mx, my);
    }
}
