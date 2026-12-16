package com.nhfastencoder.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidStack;

import com.github.vfyjxf.nee.utils.ItemUtils;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.client.gui.implementations.GuiInterfaceTerminal;

/**
 * What the player's AE system can already craft, per world: every output of every pattern seen in the Interface
 * Terminal. Refreshed while the Interface Terminal is open and remembered between sessions, so recipes whose main
 * output
 * is already craftable can be skipped when encoding. Items are compared by item and damage (NBT ignored), fluids by
 * fluid.
 */
public final class KnownPatterns {

    /** world key -> (output key -> name of a pattern that makes it) */
    private static final Map<String, Map<String, String>> byWorld = new HashMap<>();
    /** pattern NBT -> {key, pattern name} per output; decoding a pattern is too slow to redo every scan. */
    private static final Map<NBTTagCompound, String[][]> decoded = new HashMap<>();

    private KnownPatterns() {}

    private static Map<String, String> world() {
        return byWorld.computeIfAbsent(ModData.worldKey(), k -> new HashMap<>());
    }

    // ---------------------------------------------------------------- keys

    public static String key(ItemStack s) {
        if (s == null || s.getItem() == null) return "";
        FluidStack fs = ItemUtils.getFluidFromDisplayStack(s);
        if (fs != null && fs.getFluid() != null) return "f:" + fs.getFluid()
            .getName();
        Object name = Item.itemRegistry.getNameForObject(s.getItem());
        return "i:" + name + "@" + s.getItemDamage();
    }

    private static String key(IAEStack<?> a) {
        if (a instanceof IAEFluidStack f) {
            FluidStack fs = f.getFluidStack();
            return fs != null && fs.getFluid() != null ? "f:" + fs.getFluid()
                .getName() : "";
        }
        if (a instanceof IAEItemStack i) return key(i.getItemStack());
        return "";
    }

    private static String name(IAEStack<?> a) {
        try {
            if (a instanceof IAEFluidStack f) return f.getFluidStack()
                .getLocalizedName();
            if (a instanceof IAEItemStack i) return i.getItemStack()
                .getDisplayName();
        } catch (Throwable ignored) {}
        return "?";
    }

    // ---------------------------------------------------------------- queries

    /**
     * Why this recipe needn't be encoded: its main output is already made by a pattern in the system, or by one encoded
     * and waiting for upload. Null if it should be encoded (also when skipping is off or the recipe is forced).
     */
    public static String alreadyMadeBy(QueuedRecipe r) {
        if (!ModConfig.skipExisting || r.forceEncode) return null;
        return madeBy(r);
    }

    /** Like {@link #alreadyMadeBy}, but ignores the setting and the recipe's "encode anyway" flag. */
    public static String madeBy(QueuedRecipe r) {
        String k = key(r.displayStack());
        if (k.isEmpty()) return null;
        String by = world().get(k);
        if (by != null) return "already craftable (pattern for " + by + ")";
        for (ModData.PendingPattern p : ModData.pending) {
            if (k.equals(p.outputKey)) return "already encoded, waiting for upload";
        }
        return null;
    }

    /** Records a pattern just placed into an interface, before the next scan would see it. */
    public static void add(String outputKey, String label) {
        if (outputKey != null && !outputKey.isEmpty()) world().putIfAbsent(outputKey, label);
    }

    // ---------------------------------------------------------------- scanning

    /**
     * Rebuilds this world's list from every pattern the Interface Terminal currently shows. Returns true if changed.
     */
    public static boolean scan(GuiInterfaceTerminal gui) {
        List<InterfaceTerminalAccess.Entry> entries = InterfaceTerminalAccess.entries(gui);
        if (entries.isEmpty()) return false; // nothing received from the server yet
        Minecraft mc = Minecraft.getMinecraft();
        Map<String, String> fresh = new HashMap<>();
        for (InterfaceTerminalAccess.Entry e : entries) {
            if (e.inv == null) continue;
            for (int i = 0; i < e.inv.getSizeInventory(); i++) {
                ItemStack s = e.inv.getStackInSlot(i);
                if (!EncodeRunner.isEncodedPattern(s) || s.getTagCompound() == null) continue;
                for (String[] kn : decode(mc, s)) fresh.putIfAbsent(kn[0], kn[1]);
            }
        }
        Map<String, String> old = world();
        if (fresh.equals(old)) return false;
        byWorld.put(ModData.worldKey(), fresh);
        return true;
    }

    private static String[][] decode(Minecraft mc, ItemStack pattern) {
        String[][] cached = decoded.get(pattern.getTagCompound());
        if (cached != null) return cached;
        String[][] result = new String[0][];
        try {
            ICraftingPatternDetails d = ((ICraftingPatternItem) pattern.getItem())
                .getPatternForItem(pattern, mc.theWorld);
            if (d != null && d.getAEOutputs() != null) {
                IAEStack<?>[] outs = d.getAEOutputs();
                String patternName = null;
                java.util.List<String[]> list = new java.util.ArrayList<>();
                for (IAEStack<?> o : outs) {
                    if (o == null) continue;
                    if (patternName == null) patternName = name(o);
                    String k = key(o);
                    if (!k.isEmpty()) list.add(new String[] { k, patternName });
                }
                result = list.toArray(new String[0][]);
            }
        } catch (Throwable ignored) {
            // A pattern this AE2 version can't read on the client: treat it as making nothing.
        }
        if (decoded.size() > 20000) decoded.clear();
        decoded.put(
            (NBTTagCompound) pattern.getTagCompound()
                .copy(),
            result);
        return result;
    }

    // ---------------------------------------------------------------- persistence

    public static NBTTagCompound writeNBT() {
        NBTTagCompound root = new NBTTagCompound();
        for (Map.Entry<String, Map<String, String>> w : byWorld.entrySet()) {
            NBTTagList list = new NBTTagList();
            for (Map.Entry<String, String> e : w.getValue()
                .entrySet()) {
                NBTTagCompound t = new NBTTagCompound();
                t.setString("k", e.getKey());
                t.setString("n", e.getValue());
                list.appendTag(t);
            }
            root.setTag(w.getKey(), list);
        }
        return root;
    }

    public static void readNBT(NBTTagCompound root) {
        byWorld.clear();
        for (Object o : root.func_150296_c()) {
            String world = (String) o;
            Map<String, String> map = new HashMap<>();
            NBTTagList list = root.getTagList(world, 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound t = list.getCompoundTagAt(i);
                map.put(t.getString("k"), t.getString("n"));
            }
            byWorld.put(world, map);
        }
    }
}
