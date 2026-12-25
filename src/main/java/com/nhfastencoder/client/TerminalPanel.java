package com.nhfastencoder.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** The window behind NHFastEncoder's buttons beside a terminal, with a status text under them. */
public class TerminalPanel extends AbstractWidget {

    public static final int W = 150, MIN_W = 112, HEADER = 16;

    /** Where the status text starts, from the top of the panel. */
    private final int textY;
    public final boolean upload;
    public String status = "";
    public int statusColor = Ui.MUTED;

    public TerminalPanel(int h, int textY, boolean upload) {
        super(0, 0, W, h, Component.literal("NHFastEncoder"));
        this.textY = textY;
        this.upload = upload;
        this.active = false; // the buttons on it take the clicks, see Backstop
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        Ui.begin(g);
        Ui.window(getX(), getY(), width, height, HEADER);
        Ui.text("NHFastEncoder", getX() + 7, getY() + 5, Ui.TEXT);
        int y = getY() + textY;
        for (String line : Ui.wrap(status, width - 12)) {
            if (y + 9 > getY() + height) break;
            Ui.text(line, getX() + 6, y, statusColor);
            y += 10;
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {}

    /**
     * Swallows clicks on the panel that hit none of its buttons. Otherwise the terminal would take them for clicks
     * outside its window and drop the item on the cursor. Has to be added after the buttons.
     */
    public static class Backstop implements GuiEventListener {

        private final TerminalPanel panel;

        public Backstop(TerminalPanel panel) {
            this.panel = panel;
        }

        @Override
        public boolean isMouseOver(double mx, double my) {
            return panel.visible && Ui.in((int) mx, (int) my, panel.getX(), panel.getY(), panel.getWidth(), panel.getHeight());
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            return isMouseOver(mx, my);
        }

        @Override
        public void setFocused(boolean focused) {}

        @Override
        public boolean isFocused() {
            return false;
        }
    }

    /** The machine being bound; clicking it opens {@link GuiBindings}. */
    public static class MachineButton extends FlatButton {

        public MachineButton(int x, int y, int w, int h, Runnable action) {
            super(x, y, w, h, "Bind machines", Kind.NORMAL, action);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            Ui.begin(g);
            int x = getX(), y = getY();
            boolean over = Ui.in(mx, my, x, y, width, height);
            Ui.box(x, y, width, height, over ? Ui.CONTROL_HOVER : Ui.CONTROL, over ? Ui.ACCENT : 0xFF45505F);
            int right = x + width - 6;
            Ui.chevron(right - 4, y + height / 2 - 3, over ? Ui.TEXT : Ui.MUTED);
            Target t = Selection.orDefault();
            boolean tall = height >= 24;
            if (t == null) {
                Ui.text("Bind machines", x + 6, y + (height - 8) / 2, Ui.TEXT);
                return;
            }
            int bound = ModData.routes(t)
                .size();
            if (!tall) {
                String s = Ui.fit(t.shortName(), width - 22);
                Ui.text(s, x + 5, y + (height - 8) / 2, bound > 0 ? Ui.GREEN : Ui.AMBER);
                return;
            }
            int tx = x + 26, tw = right - 8 - tx;
            Ui.machine(t.machine, x + 5, y + (height - 16) / 2);
            Ui.text(Ui.fit(t.machine, tw), tx, y + 4, Ui.TEXT);
            String n = bound == 0 ? "unbound" : bound == 1 ? "bound" : width < 120 ? "x" + bound : bound + " bound";
            Ui.textRight(n, right - 8, y + 14, bound > 0 ? Ui.GREEN : Ui.AMBER);
            Ui.text(Ui.fit(t.setup(), tw - Ui.width(n) - 5), tx, y + 14, 0xFF9CC7F5);
        }
    }
}
