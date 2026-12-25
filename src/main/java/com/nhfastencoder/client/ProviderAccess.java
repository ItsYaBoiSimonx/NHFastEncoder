package com.nhfastencoder.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nhfastencoder.NHFastEncoder;

import appeng.api.stacks.AEItemKey;
import appeng.client.gui.me.patternaccess.PatternContainerRecord;
import appeng.client.gui.me.patternaccess.PatternSlot;
import appeng.menu.implementations.PatternAccessTermMenu;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Reads the list of pattern providers out of an open pattern access terminal: AE2's own, the wireless one, and the
 * extended ones built on ExtendedAE. They all keep it in a private map called {@code byId}.
 */
public final class ProviderAccess {

    /** One provider, or several that can't be told apart (see {@link ProviderRef}). */
    public static final class Entry {

        public final ProviderRef ref;
        public final AEItemKey icon;
        public final List<PatternContainerRecord> records = new ArrayList<>();

        Entry(ProviderRef ref, AEItemKey icon) {
            this.ref = ref;
            this.icon = icon;
        }

        public int slots() {
            int n = 0;
            for (PatternContainerRecord r : records) n += r.getInventory()
                .size();
            return n;
        }

        public int free() {
            int n = 0;
            for (PatternContainerRecord r : records) n += freeSlots(r, Set.of());
            return n;
        }

        public boolean holds(ItemStack pattern) {
            for (PatternContainerRecord r : records) {
                for (int i = 0; i < r.getInventory()
                    .size(); i++) {
                    if (ItemStack.isSameItemSameTags(
                        r.getInventory()
                            .getStackInSlot(i),
                        pattern)) return true;
                }
            }
            return false;
        }
    }

    private static final Map<Class<?>, Field> BY_ID = new HashMap<>(), INFO = new HashMap<>(), ORDER = new HashMap<>();
    private static boolean warned;

    private ProviderAccess() {}

    public static int freeSlots(PatternContainerRecord r, Set<Integer> reserved) {
        int n = 0;
        for (int i = 0; i < r.getInventory()
            .size(); i++) if (isFree(r, i, reserved)) n++;
        return n;
    }

    public static int firstFree(PatternContainerRecord r, Set<Integer> reserved) {
        for (int i = 0; i < r.getInventory()
            .size(); i++) if (isFree(r, i, reserved)) return i;
        return -1;
    }

    private static boolean isFree(PatternContainerRecord r, int slot, Set<Integer> reserved) {
        return !reserved.contains(slot) && r.getInventory()
            .getStackInSlot(slot)
            .isEmpty();
    }

    /** True for every terminal that lists pattern providers. */
    public static boolean isTerminal(Screen s) {
        return s instanceof AbstractContainerScreen<?> c && c.getMenu() instanceof PatternAccessTermMenu;
    }

    /** False if this terminal keeps its list in a way this mod doesn't know. */
    public static boolean available(Screen s) {
        return field(BY_ID, s.getClass(), "byId") != null;
    }

    public static List<Entry> entries(Screen s) {
        List<Entry> out = new ArrayList<>();
        Map<?, ?> byId = map(BY_ID, s, "byId");
        if (byId == null) return out;
        Map<?, ?> info = map(INFO, s, "infoMap");
        List<PatternContainerRecord> records = new ArrayList<>();
        for (Object o : (Collection<?>) byId.values()) if (o instanceof PatternContainerRecord r) records.add(r);
        records.sort(null);
        for (PatternContainerRecord r : records) {
            ProviderRef ref = ref(r, info);
            Entry e = null;
            for (Entry o : out) if (ProviderRef.same(o.ref, ref)) e = o;
            if (e == null) out.add(
                e = new Entry(
                    ref,
                    r.getGroup()
                        .icon()));
            e.records.add(r);
        }
        return out;
    }

    private static ProviderRef ref(PatternContainerRecord r, Map<?, ?> info) {
        String where = "";
        Object i = info == null ? null : info.get(r.getServerId());
        if (i != null) try {
            Method pos = i.getClass()
                .getMethod("pos"), world = i.getClass()
                    .getMethod("world");
            pos.setAccessible(true);
            world.setAccessible(true);
            if (pos.invoke(i) instanceof BlockPos p) {
                where = p.getX() + ", " + p.getY() + ", " + p.getZ();
                if (world.invoke(i) instanceof ResourceKey<?> k && !k.location()
                    .getPath()
                    .equals("overworld")) where += " (" + k.location()
                        .getPath() + ")";
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return new ProviderRef(
            order(r),
            Keys.plain(
                r.getGroup()
                    .name()
                    .getString()),
            where);
    }

    /** The provider a binding means. If it was renamed since, the only one in the same place. */
    public static Entry find(List<Entry> entries, ProviderRef ref) {
        if (ref == null) return null;
        Entry moved = null;
        int same = 0;
        for (Entry e : entries) {
            if (ProviderRef.same(e.ref, ref)) return e;
            if (ref.order != 0 && e.ref.order == ref.order) {
                moved = e;
                same++;
            }
        }
        return same == 1 ? moved : null;
    }

    // ---------------------------------------------------------------- on screen

    /** The provider whose slots or name are under the mouse, or null. */
    public static ProviderRef at(AbstractContainerScreen<?> s, double mx, double my) {
        double x = mx - s.getGuiLeft(), y = my - s.getGuiTop();
        PatternSlot header = null;
        for (Slot slot : s.getMenu().slots) {
            if (!(slot instanceof PatternSlot p)) continue;
            // A row is nine slots wide whether or not it is full.
            if (x < 7 || x >= 7 + 9 * 18) continue;
            if (y >= p.y - 1 && y < p.y + 17) return ref(p.getMachineInv(), map(INFO, s, "infoMap"));
            // The name is in the row above a provider's first slots.
            if (p.getSlotIndex() == 0 && y >= p.y - 19 && y < p.y - 1 && y >= 17) header = p;
        }
        return header == null ? null : ref(header.getMachineInv(), map(INFO, s, "infoMap"));
    }

    /** The boxes {x, y, w, h} around the visible rows of a provider. */
    public static List<int[]> bounds(AbstractContainerScreen<?> s, ProviderRef ref) {
        Map<Long, int[]> boxes = new HashMap<>();
        if (ref == null) return List.of();
        for (Slot slot : s.getMenu().slots) {
            if (!(slot instanceof PatternSlot p)) continue;
            PatternContainerRecord r = p.getMachineInv();
            if (order(r) != ref.order || !Keys.plain(
                r.getGroup()
                    .name()
                    .getString())
                .equals(ref.name)) continue;
            int x = s.getGuiLeft() + p.x - 1, y = s.getGuiTop() + p.y - 1;
            int[] b = boxes.computeIfAbsent(r.getServerId(), k -> new int[] { x, y, x + 18, y + 18 });
            b[0] = Math.min(b[0], x);
            b[1] = Math.min(b[1], y);
            b[2] = Math.max(b[2], x + 18);
            b[3] = Math.max(b[3], y + 18);
        }
        List<int[]> out = new ArrayList<>();
        for (int[] b : boxes.values()) out.add(new int[] { b[0], b[1], b[2] - b[0], b[3] - b[1] });
        return out;
    }

    // ---------------------------------------------------------------- private fields

    private static long order(PatternContainerRecord r) {
        Field f = field(ORDER, r.getClass(), "order");
        try {
            return f == null ? 0 : f.getLong(r);
        } catch (IllegalAccessException e) {
            return 0;
        }
    }

    private static Map<?, ?> map(Map<Class<?>, Field> cache, Object o, String name) {
        Field f = field(cache, o.getClass(), name);
        try {
            return f != null && f.get(o) instanceof Map<?, ?> m ? m : null;
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    private static Field field(Map<Class<?>, Field> cache, Class<?> type, String name) {
        if (cache.containsKey(type)) return cache.get(type);
        Field found = null;
        for (Class<?> c = type; c != null && found == null; c = c.getSuperclass()) {
            try {
                found = c.getDeclaredField(name);
                found.setAccessible(true);
            } catch (NoSuchFieldException e) {
                // look in the class it extends
            } catch (RuntimeException e) {
                found = null;
                break;
            }
        }
        if (found == null && !name.equals("infoMap") && !warned) {
            warned = true;
            NHFastEncoder.LOG.warn("No field {} in {}", name, type);
        }
        cache.put(type, found);
        return found;
    }
}
