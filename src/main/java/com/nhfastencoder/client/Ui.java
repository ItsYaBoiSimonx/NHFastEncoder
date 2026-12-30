package com.nhfastencoder.client;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import codechicken.nei.item.ItemFluidDisplay;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.ICraftingHandler;
import codechicken.nei.recipe.StackInfo;

/** The look shared by every NHFastEncoder screen: colours, panels, icons and text helpers. */
public final class Ui {

    public static final int PANEL = 0xF5171B22, HEADER = 0xFF202732, BORDER = 0xFF3A4454, INSET = 0xFF10141A;
    public static final int ROW = 0xFF1C222B, ROW_ALT = 0xFF20262F, ROW_HOVER = 0xFF2B3441, ROW_SELECTED = 0xFF223D5C;
    public static final int CONTROL = 0xFF2C3542, CONTROL_HOVER = 0xFF3A4657;
    public static final int ACCENT = 0xFF4C9FF0, GREEN = 0xFF4FC27B, AMBER = 0xFFE9B44C, RED = 0xFFE0645C;
    public static final int TEXT = 0xFFE8ECF2, MUTED = 0xFF8E9AAB, FAINT = 0xFF5E6A7A;

    private static final RenderItem ITEMS = new RenderItem();
    private static Map<String, ItemStack> machineIcons;

    private static final String[] CHECK = { "......#", ".....##", "#...##.", "##.##..", ".###...", "..#...." };
    private static final String[] CROSS = { "#...#", "##.##", ".###.", "##.##", "#...#" };
    private static final String[] SEARCH = { ".###...", "#...#..", "#...#..", "#...#..", ".###...", "....##.",
        ".....##" };
    private static final String[] CHEVRON = { "#....", "##...", ".##..", "..##.", ".##..", "##...", "#...." };
    private static final String[] DOWN = { "#.....#", "##...##", ".##.##.", "..###..", "...#..." };
    private static final String[] QUEUE = { "#####...", "........", "#####...", "......#.", "###..###", "......#." };
    private static final String[] ARROW = { "....#..", "....##.", "#######", "....##.", "....#.." };

    private Ui() {}

    private static FontRenderer font() {
        return Minecraft.getMinecraft().fontRenderer;
    }

    // ---------------------------------------------------------------- shapes

    public static void rect(int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) Gui.drawRect(x, y, x + w, y + h, color);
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
        font().drawString(s, x, y, color);
    }

    public static int width(String s) {
        return font().getStringWidth(s);
    }

    /** Cuts text that doesn't fit and ends it with dots. */
    public static String fit(String s, int w) {
        if (width(s) <= w) return s;
        return font().trimStringToWidth(s, Math.max(0, w - width("..")))
            .trim() + "..";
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

    public static void down(int x, int y, int color) {
        glyph(DOWN, x, y, color);
    }

    /** A list with a plus. */
    public static void queue(int x, int y, int color) {
        glyph(QUEUE, x, y, color);
    }

    public static void arrow(int x, int y, int color) {
        glyph(ARROW, x, y, color);
    }

    /** A 16x16 item with optional overlay text (its amount). Leaves lighting and depth testing off. */
    public static void item(ItemStack s, int x, int y, String overlay) {
        Minecraft mc = Minecraft.getMinecraft();
        ItemStack one = s.copy();
        one.stackSize = 1;
        if (StackInfo.isFluidDisplayItem(s)) {
            // Without an amount, or the icon would show it as well.
            FluidStack fs = StackInfo.getFluid(s);
            if (fs != null) one = ItemFluidDisplay.createStack(fs.getFluid(), 0);
        }
        GL11.glPushMatrix();
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        RenderHelper.enableGUIStandardItemLighting();
        try {
            ITEMS.zLevel = 100f;
            ITEMS.renderItemAndEffectIntoGUI(mc.fontRenderer, mc.getTextureManager(), one, x, y);
            ITEMS.renderItemOverlayIntoGUI(mc.fontRenderer, mc.getTextureManager(), one, x, y, overlay);
        } finally {
            ITEMS.zLevel = 0f;
            RenderHelper.disableStandardItemLighting();
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL12.GL_RESCALE_NORMAL);
            GL11.glColor4f(1f, 1f, 1f, 1f);
            GL11.glPopMatrix();
        }
    }

    /** The machine's icon from NEI's recipe tabs, or a tile with its first letter. */
    public static void machine(String machine, int x, int y) {
        ItemStack s = machineIcon(machine);
        if (s != null) {
            item(s, x, y, "");
            return;
        }
        round(x, y, 16, 16, CONTROL);
        String c = machine.isEmpty() ? "?"
            : machine.substring(0, 1)
                .toUpperCase(Locale.ROOT);
        textCenter(c, x + 8, y + 4, MUTED);
    }

    private static ItemStack machineIcon(String machine) {
        if (machineIcons == null) loadMachineIcons();
        return machineIcons.get(machine.toLowerCase(Locale.ROOT));
    }

    /** Rereads the icons; call when a screen opens, since machines can be renamed. */
    public static void loadMachineIcons() {
        Map<String, ItemStack> map = new HashMap<>();
        for (ICraftingHandler h : AutoBind.handlers()) {
            try {
                String recipeName = h.getRecipeName();
                ItemStack s = GuiRecipeTab.getHandlerInfo(h)
                    .getItemStack();
                if (recipeName == null || s == null) continue;
                String m = ModData.defaultMachine(
                    GuiRecipeTab.getHandlerInfo(h)
                        .getHandlerName(),
                    recipeName.trim());
                map.putIfAbsent(m.toLowerCase(Locale.ROOT), s);
            } catch (Throwable ignored) {}
        }
        machineIcons = map;
    }

    // ---------------------------------------------------------------- clipping

    public static void clip(int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen == null) return;
        double sx = (double) mc.displayWidth / mc.currentScreen.width;
        double sy = (double) mc.displayHeight / mc.currentScreen.height;
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(
            (int) Math.round(x * sx),
            (int) Math.round(mc.displayHeight - (y + h) * sy),
            (int) Math.round(Math.max(0, w) * sx),
            (int) Math.round(Math.max(0, h) * sy));
    }

    public static void unclip() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    public static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static String plural(int n, String one) {
        return n + " " + one + (n == 1 ? "" : "s");
    }
}
