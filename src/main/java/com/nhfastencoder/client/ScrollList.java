package com.nhfastencoder.client;

import net.minecraft.client.Minecraft;

/** Position and scrolling of a list of equally tall rows: mouse wheel, draggable scrollbar, smooth movement. */
public class ScrollList {

    private static final int BAR = 6;

    public final int rowH;
    public int x, y, w, h;
    private int count;
    private double shown, target;
    private long last;
    private boolean dragging;
    private int grab;

    public ScrollList(int rowH) {
        this.rowH = rowH;
    }

    public void place(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        clamp();
    }

    public void setCount(int n) {
        count = n;
        clamp();
    }

    private int max() {
        return Math.max(0, count * rowH - h);
    }

    private void clamp() {
        target = Math.max(0, Math.min(target, max()));
        shown = Math.max(0, Math.min(shown, max()));
    }

    public boolean scrolls() {
        return max() > 0;
    }

    /** Width left for a row, beside the scrollbar. */
    public int rowW() {
        return scrolls() ? w - BAR - 2 : w;
    }

    /** Moves towards the scroll position; call once per frame before drawing rows. */
    public void advance() {
        long now = Minecraft.getSystemTime();
        double dt = Math.min(100, now - last);
        last = now;
        shown += (target - shown) * (1 - Math.exp(-dt / 45.0));
        if (Math.abs(target - shown) < 0.5) shown = target;
    }

    public int first() {
        return Math.max(0, (int) (shown / rowH));
    }

    public int end() {
        return Math.min(count, (int) ((shown + h + rowH - 1) / rowH));
    }

    public int rowY(int i) {
        return y + i * rowH - (int) Math.round(shown);
    }

    /** The row under the mouse, or -1. */
    public int at(int mx, int my) {
        if (!Ui.in(mx, my, x, y, rowW(), h)) return -1;
        int i = (int) ((my - y + Math.round(shown)) / rowH);
        return i >= 0 && i < count ? i : -1;
    }

    public boolean over(int mx, int my) {
        return Ui.in(mx, my, x, y, w, h);
    }

    public void wheel(int notches) {
        target -= notches * rowH * 2;
        clamp();
    }

    /** Scrolls just far enough to show a row. */
    public void reveal(int i) {
        if (i < 0) return;
        if (i * rowH < target) target = i * rowH;
        if ((i + 1) * rowH > target + h) target = (i + 1) * rowH - h;
        clamp();
        shown = target;
    }

    public void top() {
        target = shown = 0;
    }

    private int thumbH() {
        return Math.max(16, (int) ((long) h * h / Math.max(1, count * rowH)));
    }

    private int thumbY() {
        return y + (int) Math.round((h - thumbH()) * (shown / Math.max(1, max())));
    }

    public void drawBar(int mx, int my) {
        if (!scrolls()) return;
        int bx = x + w - BAR;
        Ui.round(bx, y, BAR, h, Ui.INSET);
        boolean over = dragging || Ui.in(mx, my, bx, thumbY(), BAR, thumbH());
        Ui.round(bx + 1, thumbY(), BAR - 2, thumbH(), over ? 0xFF8FA3BD : 0xFF566375);
    }

    /** Returns true if the click was on the scrollbar. */
    public boolean press(int mx, int my) {
        if (!scrolls() || !Ui.in(mx, my, x + w - BAR - 1, y, BAR + 1, h)) return false;
        grab = Ui.in(mx, my, x, thumbY(), w, thumbH()) ? my - thumbY() : thumbH() / 2;
        dragging = true;
        drag(my);
        return true;
    }

    public void drag(int my) {
        if (!dragging) return;
        target = shown = (double) (my - grab - y) / Math.max(1, h - thumbH()) * max();
        clamp();
    }

    public void release() {
        dragging = false;
    }
}
