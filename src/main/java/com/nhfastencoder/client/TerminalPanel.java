package com.nhfastencoder.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

/**
 * The window behind NHFastEncoder's buttons beside a terminal, with a status text under them. It is a button only so
 * that the terminal draws it, before the real buttons; it can't be clicked.
 */
public class TerminalPanel extends GuiButton {

    public static final int W = 150, MIN_W = 112, HEADER = 16;

    /** Where the status text starts, from the top of the panel. */
    private final int textY;
    public String status = "";
    public int statusColor = Ui.MUTED;

    public TerminalPanel(int id, int x, int y, int w, int h, int textY) {
        super(id, x, y, w, h, "");
        this.textY = textY;
    }

    @Override
    public void drawButton(Minecraft mc, int mx, int my) {
        Ui.window(xPosition, yPosition, width, height, HEADER);
        Ui.text("NHFastEncoder", xPosition + 7, yPosition + 5, Ui.TEXT);
        int y = yPosition + textY;
        for (Object line : mc.fontRenderer.listFormattedStringToWidth(status, width - 12)) {
            if (y + 9 > yPosition + height) break;
            Ui.text((String) line, xPosition + 6, y, statusColor);
            y += 10;
        }
    }

    @Override
    public boolean mousePressed(Minecraft mc, int mx, int my) {
        return false;
    }

    /** The machine being bound; clicking it opens {@link GuiBindings}. */
    public static class MachineButton extends FlatButton {

        public MachineButton(int id, int x, int y, int w, int h) {
            super(id, x, y, w, h, "", Kind.NORMAL);
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            boolean over = Ui.in(mx, my, xPosition, yPosition, width, height);
            Ui.box(
                xPosition,
                yPosition,
                width,
                height,
                over ? Ui.CONTROL_HOVER : Ui.CONTROL,
                over ? Ui.ACCENT : 0xFF45505F);
            int right = xPosition + width - 6;
            Ui.chevron(right - 4, yPosition + height / 2 - 3, over ? Ui.TEXT : Ui.MUTED);
            Target t = Selection.orDefault();
            boolean tall = height >= 24;
            if (t == null) {
                Ui.text("Bind machines", xPosition + 6, yPosition + (height - 8) / 2, Ui.TEXT);
                return;
            }
            int bound = ModData.routes(t)
                .size();
            if (!tall) {
                String s = Ui.fit(t.shortName(), width - 22);
                Ui.text(s, xPosition + 5, yPosition + (height - 8) / 2, bound > 0 ? Ui.GREEN : Ui.AMBER);
                return;
            }
            int tx = xPosition + 26, tw = right - 8 - tx;
            Ui.machine(t.machine, xPosition + 5, yPosition + (height - 16) / 2);
            Ui.text(Ui.fit(t.machine, tw), tx, yPosition + 4, Ui.TEXT);
            String n = bound == 0 ? "unbound" : bound == 1 ? "bound" : width < 120 ? "x" + bound : bound + " bound";
            Ui.textRight(n, right - 8, yPosition + 14, bound > 0 ? Ui.GREEN : Ui.AMBER);
            Ui.text(Ui.fit(t.setup(), tw - Ui.width(n) - 5), tx, yPosition + 14, 0xFF9CC7F5);
        }
    }
}
