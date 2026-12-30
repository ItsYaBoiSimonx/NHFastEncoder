package com.nhfastencoder.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.nhfastencoder.NHFastEncoder;

import appeng.client.gui.AEBaseGui;
import appeng.client.gui.implementations.GuiInterfaceTerminal;
import appeng.client.gui.widgets.GuiScrollbar;
import appeng.client.gui.widgets.MEGuiTextField;
import cpw.mods.fml.relauncher.ReflectionHelper;

/**
 * Reads the Interface Terminal's client-side entry list. AE2 keeps it in private inner classes, so this uses
 * reflection; AE2 is not obfuscated, so the names are stable for a given AE2 version.
 */
public final class InterfaceTerminalAccess {

    public static class Entry {

        public long id;
        public int x, y, z, dim, side, numSlots;
        /** Top of the entry in the terminal's scrolling view, or {@link #OFF_SCREEN} if it wasn't drawn. */
        public int dispY, rows;
        public String name;
        public boolean online;
        /** The far end of a pattern P2P tunnel, which shows the patterns of its input. */
        public boolean p2pOutput;
        /** Slots per row, 0 if unknown. */
        public int rowSize;
        public IInventory inv;
        /** The block the interface feeds, or the interface itself; null if AE2 sent neither. */
        public ItemStack icon;

        public InterfaceRef toRef() {
            return new InterfaceRef(x, y, z, dim, side, name);
        }

        /** {@link #toRef()} with the colour codes taken out of the name. */
        public InterfaceRef toCleanRef() {
            return new InterfaceRef(x, y, z, dim, side, EnumChatFormatting.getTextWithoutFormattingCodes(name));
        }

        public boolean holds(net.minecraft.nbt.NBTTagCompound tag) {
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (s != null && s.getTagCompound() != null
                    && s.getTagCompound()
                        .equals(tag))
                    return true;
            }
            return false;
        }

        public int freeSlots(java.util.Set<Integer> reserved) {
            int n = 0;
            for (int i = 0; i < numSlots && i < inv.getSizeInventory(); i++) {
                if (!reserved.contains(i) && inv.getStackInSlot(i) == null) n++;
            }
            return n;
        }

        public int firstFreeSlot(java.util.Set<Integer> reserved) {
            for (int i = 0; i < numSlots && i < inv.getSizeInventory(); i++) {
                if (reserved.contains(i)) continue;
                ItemStack s = inv.getStackInSlot(i);
                if (s == null) return i;
            }
            return -1;
        }
    }

    /** What AE2 sets an entry's dispY to when it isn't drawn. */
    public static final int OFF_SCREEN = -9999;

    private static boolean ready, failed, layoutReady;
    private static Field fMasterList, fList, fHovered;
    private static Field fId, fX, fY, fZ, fDim, fSide, fNumSlots, fName, fOnline, fInv;
    private static Field fDispY, fRows, fViewHeight;
    private static Field fSelfRep, fDispRep, fP2p, fRowSize;

    private InterfaceTerminalAccess() {}

    private static boolean init() {
        if (ready) return true;
        if (failed) return false;
        try {
            fMasterList = field(GuiInterfaceTerminal.class, "masterList");
            Class<?> listCls = fMasterList.getType();
            fList = field(listCls, "list");
            fHovered = field(listCls, "hoveredEntry");
            Class<?> e = fHovered.getType();
            fId = field(e, "id");
            fX = field(e, "x");
            fY = field(e, "y");
            fZ = field(e, "z");
            fDim = field(e, "dim");
            fSide = field(e, "side");
            fNumSlots = field(e, "numSlots");
            fName = field(e, "dispName");
            fOnline = field(e, "online");
            fInv = field(e, "inv");
            ready = true;
            try {
                fSelfRep = field(e, "selfRep");
                fDispRep = field(e, "dispRep");
            } catch (Exception ex) {
                fSelfRep = null; // no icons then
            }
            try {
                fP2p = field(e, "p2pOutput");
                fRowSize = field(e, "rowSize");
            } catch (Exception ex) {
                NHFastEncoder.LOG.warn("Interface Terminal has no P2P or row size fields", ex);
            }
            try {
                // Only needed to click / highlight interfaces in the list; the rest works without them.
                fDispY = field(e, "dispY");
                fRows = field(e, "rows");
                fViewHeight = field(GuiInterfaceTerminal.class, "viewHeight");
                layoutReady = true;
            } catch (Exception ex) {
                NHFastEncoder.LOG
                    .warn("Interface Terminal layout fields not found; clicking to select is disabled", ex);
            }
        } catch (Exception ex) {
            failed = true;
            NHFastEncoder.LOG.error("Interface Terminal layout not recognised; binding and upload are disabled", ex);
        }
        return ready;
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    public static boolean available() {
        return init();
    }

    public static List<Entry> entries(GuiInterfaceTerminal gui) {
        if (!init()) return Collections.emptyList();
        List<Entry> out = new ArrayList<>();
        try {
            Map<?, ?> map = (Map<?, ?>) fList.get(fMasterList.get(gui));
            for (Object o : map.values()) out.add(read(o));
        } catch (Exception ex) {
            NHFastEncoder.LOG.error("Could not read Interface Terminal entries", ex);
        }
        return out;
    }

    /** The interface whose pattern slot the mouse was over during the last frame, or null. */
    public static Entry hovered(GuiInterfaceTerminal gui) {
        if (!init()) return null;
        try {
            Object o = fHovered.get(fMasterList.get(gui));
            return o == null ? null : read(o);
        } catch (Exception ex) {
            return null;
        }
    }

    public static Entry find(GuiInterfaceTerminal gui, InterfaceRef ref) {
        if (ref == null) return null;
        for (Entry e : entries(gui)) if (ref.matches(e)) return e;
        return null;
    }

    /**
     * Marks every entry as not drawn. Call before the terminal draws: AE2 only updates the position of entries it
     * draws, so afterwards exactly the entries on screen have one (scrolled-away or filtered ones would keep a stale
     * position otherwise).
     */
    public static void resetPositions(GuiInterfaceTerminal gui) {
        if (!init() || !layoutReady) return;
        try {
            Map<?, ?> map = (Map<?, ?>) fList.get(fMasterList.get(gui));
            for (Object o : map.values()) fDispY.setInt(o, OFF_SCREEN);
        } catch (Exception ignored) {}
    }

    /**
     * Screen rectangle {x0, y0, x1, y1} of an entry's rows as drawn this frame, cut to the visible part of the list,
     * or null if it isn't on screen.
     */
    public static int[] bounds(GuiInterfaceTerminal gui, Entry e) {
        if (!layoutReady || e == null || e.dispY == OFF_SCREEN) return null;
        try {
            int left = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiLeft", "field_147003_i");
            int top = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiTop", "field_147009_r");
            int viewHeight = fViewHeight.getInt(gui);
            int viewTop = top + GuiInterfaceTerminal.HEADER_HEIGHT;
            int y0 = viewTop + Math.max(0, e.dispY);
            int y1 = viewTop + Math.min(viewHeight, e.dispY + e.rows * 18 + 1);
            if (y1 <= y0) return null;
            int x0 = left + GuiInterfaceTerminal.VIEW_LEFT;
            return new int[] { x0, y0, x0 + GuiInterfaceTerminal.VIEW_WIDTH, y1 };
        } catch (Exception ex) {
            return null;
        }
    }

    /** Screen rectangle of one pattern slot, or null if it isn't (fully) on screen. */
    public static int[] slotBounds(GuiInterfaceTerminal gui, Entry e, int slot) {
        int[] b = bounds(gui, e);
        if (b == null || slot < 0 || e.rowSize <= 0) return null;
        try {
            int top = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiTop", "field_147009_r");
            int x = b[2] - e.rowSize * 18 + slot % e.rowSize * 18;
            int y = top + GuiInterfaceTerminal.HEADER_HEIGHT + e.dispY + slot / e.rowSize * 18;
            return y < b[1] || y + 18 > b[3] ? null : new int[] { x, y, x + 18, y + 18 };
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * Scrolls the list so an interface is on screen, clearing the terminal's search boxes if they hide it. Returns
     * false if it can't be shown.
     */
    public static boolean scrollTo(GuiInterfaceTerminal gui, InterfaceRef ref) {
        if (!init() || !layoutReady) return false;
        try {
            if (scroll(gui, ref)) return true;
            for (String f : new String[] { "searchFieldInputs", "searchFieldOutputs", "searchFieldNames" }) {
                ((MEGuiTextField) field(GuiInterfaceTerminal.class, f).get(gui)).setText("");
            }
            Object list = fMasterList.get(gui);
            method(list.getClass(), "markDirty").invoke(list);
            return scroll(gui, ref);
        } catch (Exception ex) {
            NHFastEncoder.LOG.warn("Could not scroll the Interface Terminal", ex);
            return false;
        }
    }

    private static boolean scroll(GuiInterfaceTerminal gui, InterfaceRef ref) throws Exception {
        Object list = fMasterList.get(gui);
        int y = 0;
        for (Object section : (List<?>) method(list.getClass(), "getVisibleSections").invoke(list)) {
            int height = (Integer) method(section.getClass(), "getHeight").invoke(section);
            int entries = (Integer) method(section.getClass(), "getEntriesHeight").invoke(section);
            int entryY = y + height - entries;
            for (Object o : (Iterable<?>) field(section.getClass(), "visibleEntries").get(section)) {
                int h = field(o.getClass(), "guiHeight").getInt(o);
                if (ref.matches(read(o))) {
                    GuiScrollbar bar = (GuiScrollbar) method(AEBaseGui.class, "getScrollBar").invoke(gui);
                    // Leave the section's title and some context above it.
                    bar.setCurrentScroll(Math.max(0, entryY - Math.max(14, (fViewHeight.getInt(gui) - h) / 3)));
                    return true;
                }
                entryY += h;
            }
            y += height;
        }
        return false;
    }

    private static Method method(Class<?> c, String name) throws NoSuchMethodException {
        Method m = c.getDeclaredMethod(name);
        m.setAccessible(true);
        return m;
    }

    /** The interface drawn under this screen position, or null. */
    public static Entry at(GuiInterfaceTerminal gui, int mx, int my) {
        if (!layoutReady) return null;
        for (Entry e : entries(gui)) {
            int[] b = bounds(gui, e);
            if (b != null && mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3]) return e;
        }
        return null;
    }

    private static Entry read(Object o) throws IllegalAccessException {
        Entry e = new Entry();
        e.id = fId.getLong(o);
        e.x = fX.getInt(o);
        e.y = fY.getInt(o);
        e.z = fZ.getInt(o);
        e.dim = fDim.getInt(o);
        e.side = fSide.getInt(o);
        e.numSlots = fNumSlots.getInt(o);
        Object n = fName.get(o);
        e.name = n == null ? "" : n.toString();
        e.online = fOnline.getBoolean(o);
        e.inv = (IInventory) fInv.get(o);
        if (fSelfRep != null) {
            Object icon = fDispRep.get(o);
            if (icon == null) icon = fSelfRep.get(o);
            e.icon = (ItemStack) icon;
        }
        if (fP2p != null) e.p2pOutput = fP2p.getBoolean(o);
        if (fRowSize != null) e.rowSize = fRowSize.getInt(o);
        if (layoutReady) {
            e.dispY = fDispY.getInt(o);
            e.rows = fRows.getInt(o);
        } else {
            e.dispY = OFF_SCREEN;
        }
        return e;
    }
}
