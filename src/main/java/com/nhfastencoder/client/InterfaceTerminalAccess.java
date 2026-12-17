package com.nhfastencoder.client;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import com.nhfastencoder.NHFastEncoder;

import appeng.client.gui.implementations.GuiInterfaceTerminal;

/**
 * Reads the Interface Terminal's client-side entry list. AE2 keeps it in private inner classes, so this uses
 * reflection; AE2 is not obfuscated, so the names are stable for a given AE2 version.
 */
public final class InterfaceTerminalAccess {

    public static class Entry {

        public long id;
        public int x, y, z, dim, side, numSlots;
        public String name;
        public boolean online;
        public IInventory inv;

        public InterfaceRef toRef() {
            return new InterfaceRef(x, y, z, dim, side, name);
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

    private static boolean ready, failed;
    private static Field fMasterList, fList, fHovered;
    private static Field fId, fX, fY, fZ, fDim, fSide, fNumSlots, fName, fOnline, fInv;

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
        for (Entry e : entries(gui)) if (ref.matches(e)) return e;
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
        return e;
    }
}
