package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

/** The look shared by every NHFastEncoder screen: colours, panels, icons and text helpers. */
public final class Ui {

    public static final int PANEL = 0xF5171B22, HEADER = 0xFF202732, BORDER = 0xFF3A4454, INSET = 0xFF10141A;
    public static final int ROW = 0xFF1C222B, ROW_ALT = 0xFF20262F, ROW_HOVER = 0xFF2B3441, ROW_SELECTED = 0xFF223D5C;
    public static final int CONTROL = 0xFF2C3542, CONTROL_HOVER = 0xFF3A4657;
    public static final int ACCENT = 0xFF4C9FF0, GREEN = 0xFF4FC27B, AMBER = 0xFFE9B44C, RED = 0xFFE0645C;
    public static final int TEXT = 0xFFE8ECF2, MUTED = 0xFF8E9AAB, FAINT = 0xFF5E6A7A;

    /** What is being drawn on; set by {@link #begin}. */
    private static GuiGraphics g;

    private static final String[] CHECK = { "......#", ".....##", "#...##.", "##.##..", ".###...", "..#...." };
    private static final String[] CROSS = { "#...#", "##.##", ".###.", "##.##", "#...#" };
    private static final String[] SEARCH = { ".###...", "#...#..", "#...#..", "#...#..", ".###...", "....##.",
        ".....##" };
    private static final String[] CHEVRON = { "#....", "##...", ".##..", "..##.", ".##..", "##...", "#...." };
    private static final String[] ARROW = { "....#..", "....##.", "#######", "....##.", "....#.." };

    private Ui() {}

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    /** Every render method calls this first, so the helpers don't need the graphics passed along. */
    public static void begin(GuiGraphics graphics) {
        g = graphics;
    }

    // ---------------------------------------------------------------- shapes

    public static void rect(int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) g.fill(x, y, x + w, y + h, color);
    }

    /** A filled box with its corner pixels cut off. */
    public static void round(int x, int y, int w, int h, int color) {
        rect(x + 1, y, w - 2, 1, color);
        rect(x, y + 1, w, h - 2, color);
        rect(x + 1, y + h - 1, w - 2, 1, color);
    }

    public static void box(int x, int y, int w, int h, int fill, int border) {
        round(x, y, w, h, border);
        round(x + 1, y + 1, w - 2, h - 2, fill);
    }

    /** A window: soft shadow, border and title bar. */
    public static void window(int x, int y, int w, int h, int headerH) {
        round(x - 1, y - 1, w + 2, h + 3, 0x50000000);
        round(x, y, w, h, BORDER);
        round(x + 1, y + 1, w - 2, h - 2, PANEL);
        if (headerH <= 0) return;
        rect(x + 2, y + 1, w - 4, 1, HEADER);
        rect(x + 1, y + 2, w - 2, headerH - 2, HEADER);
        rect(x + 1, y + headerH, w - 2, 1, BORDER);
        rect(x + 1, y + 4, 2, headerH - 6, ACCENT);
    }

    // ---------------------------------------------------------------- text

    public static void text(String s, int x, int y, int color) {
        g.drawString(font(), s, x, y, color, false);
    }

    public static int width(String s) {
        return font().width(s);
    }

    /** Cuts text that doesn't fit and ends it with dots. */
    public static String fit(String s, int w) {
        if (width(s) <= w) return s;
        return font().plainSubstrByWidth(s, Math.max(0, w - width("..")))
            .trim() + "..";
    }

    /** Breaks text into lines no wider than this. */
    public static List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        for (FormattedText t : font().getSplitter()
            .splitLines(s, Math.max(20, w), Style.EMPTY)) out.add(t.getString());
        return out;
    }

    public static void textRight(String s, int right, int y, int color) {
        text(s, right - width(s), y, color);
    }

    public static void textCenter(String s, int cx, int y, int color) {
        text(s, cx - width(s) / 2, y, color);
    }

    /** A small coloured tag. Returns its width. */
    public static int pill(String s, int x, int y, int color) {
        int w = width(s) + 7;
        round(x, y, w, 11, color & 0xFFFFFF | 0x38000000);
        text(s, x + 4, y + 2, color);
        return w;
    }

    public static int pillRight(String s, int right, int y, int color) {
        int w = width(s) + 7;
        pill(s, right - w, y, color);
        return w;
    }

    // ---------------------------------------------------------------- icons

    private static void glyph(String[] rows, int x, int y, int color) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            int start = -1;
            for (int c = 0; c <= row.length(); c++) {
                boolean on = c < row.length() && row.charAt(c) == '#';
                if (on && start < 0) start = c;
                if (!on && start >= 0) {
                    rect(x + start, y + r, c - start, 1, color);
                    start = -1;
                }
            }
        }
    }

    public static void check(int x, int y, int color) {
        glyph(CHECK, x, y, color);
    }

    public static void cross(int x, int y, int color) {
        glyph(CROSS, x, y, color);
    }

    public static void magnifier(int x, int y, int color) {
        glyph(SEARCH, x, y, color);
    }

    public static void chevron(int x, int y, int color) {
        glyph(CHEVRON, x, y, color);
    }

    public static void arrow(int x, int y, int color) {
        glyph(ARROW, x, y, color);
    }

    /** Raises what is drawn until {@link #lower}, so it shows on top of items. */
    public static void raise() {
        g.pose()
            .pushPose();
        g.pose()
            .translate(0, 0, 250);
    }

    public static void lower() {
        g.pose()
            .popPose();
    }

    /** A 16x16 item or fluid. */
    public static void key(AEKey k, int x, int y) {
        AEKeyRendering.drawInGui(Minecraft.getInstance(), g, x, y, k);
    }

    /** The same at another size. */
    public static void key(AEKey k, int x, int y, float scale) {
        g.pose()
            .pushPose();
        g.pose()
            .translate(x, y, 0);
        g.pose()
            .scale(scale, scale, 1);
        key(k, 0, 0);
        g.pose()
            .popPose();
    }

    /** A 16x16 item or fluid with its amount in the corner. */
    public static void stack(AEKey k, String amount, int x, int y) {
        key(k, x, y);
        if (amount.isEmpty()) return;
        float scale = amount.length() < 3 ? 1f : 0.7f;
        raise();
        g.pose()
            .translate(x + 17, y + 17, 0);
        g.pose()
            .scale(scale, scale, 1);
        g.drawString(font(), amount, -width(amount), -8, 0xFFFFFFFF, true);
        lower();
    }

    /** The machine's icon from its EMI category, or a tile with its first letter. */
    public static void machine(String machine, int x, int y) {
        EmiRecipeCategory c = AutoBind.category(machine);
        if (c != null) {
            try {
                c.render(g, x, y, 0);
                return;
            } catch (RuntimeException ignored) {}
        }
        round(x, y, 16, 16, CONTROL);
        String first = machine.isEmpty() ? "?"
            : machine.substring(0, 1)
                .toUpperCase(Locale.ROOT);
        textCenter(first, x + 8, y + 4, MUTED);
    }

    // ---------------------------------------------------------------- clipping

    public static void clip(int x, int y, int w, int h) {
        g.enableScissor(x, y, x + Math.max(0, w), y + Math.max(0, h));
    }

    public static void unclip() {
        g.disableScissor();
    }

    public static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static String plural(int n, String one) {
        return n + " " + one + (n == 1 ? "" : "s");
    }
}
