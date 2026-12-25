package com.nhfastencoder.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A button in NHFastEncoder's style. */
public class FlatButton extends Button {

    public enum Kind {
        NORMAL,
        PRIMARY,
        DANGER
    }

    public final Kind kind;

    public FlatButton(int x, int y, int w, int h, String text, Kind kind, Runnable action) {
        super(x, y, w, h, Component.literal(text), b -> action.run(), DEFAULT_NARRATION);
        this.kind = kind;
    }

    public void text(String s) {
        setMessage(Component.literal(s));
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        Ui.begin(g);
        boolean over = Ui.in(mx, my, getX(), getY(), width, height);
        int fill, border, text = Ui.TEXT;
        if (!active) {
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
        Ui.box(getX(), getY(), width, height, fill, border);
        String s = getMessage().getString();
        Ui.textCenter(Ui.fit(s, width - 6), getX() + width / 2, getY() + (height - 8) / 2, text);
    }
}
