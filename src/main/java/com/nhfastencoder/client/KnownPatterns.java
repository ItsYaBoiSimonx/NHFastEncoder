package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fluids.FluidStack;

import com.github.vfyjxf.nee.utils.ItemUtils;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.client.gui.implementations.GuiInterfaceTerminal;
import codechicken.nei.item.ItemFluidDisplay;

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
    /** pattern NBT -> what's in it; decoding a pattern is too slow to redo every scan. */
    private static final Map<NBTTagCompound, Decoded> decoded = new HashMap<>();

    /** An input or output of a pattern. */
    public static final class Part {

        public final String key;
        /** The item, or an item showing the fluid. */
        public final ItemStack stack;
        public final long amount;

        Part(String key, ItemStack stack, long amount) {
            this.key = key;
            this.stack = stack;
            this.amount = amount;
        }

        public String name() {
            try {
                FluidStack fs = ItemUtils.getFluidFromDisplayStack(stack);
                return EnumChatFormatting
                    .getTextWithoutFormattingCodes(fs != null ? fs.getLocalizedName() : stack.getDisplayName());
            } catch (Throwable t) {
                return key;
            }
        }

        /** The key, telling apart items that only differ in NBT. */
        public String exactKey() {
            return key.startsWith("i:") && stack.hasTagCompound() ? key + "#" + stack.getTagCompound() : key;
        }
    }

    /** A pattern read back. Equal parts are added together; the first output is the main one. */
    public static final class Decoded {

        public boolean crafting, substitute;
        public final List<Part> inputs = new ArrayList<>(), outputs = new ArrayList<>();
    }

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

    // ---------------------------------------------------------------- queries

    /** Whether a pattern in the system makes this. */
    public static boolean makes(String key) {
        return world().containsKey(key);
    }

    /** False until the Interface Terminal has shown at least one pattern in this world. */
    public static boolean seenAny() {
        return !world().isEmpty();
    }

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
        Map<String, String> fresh = new HashMap<>();
        for (InterfaceTerminalAccess.Entry e : entries) {
            if (e.inv == null) continue;
            for (int i = 0; i < e.inv.getSizeInventory(); i++) {
                ItemStack s = e.inv.getStackInSlot(i);
                if (!EncodeRunner.isEncodedPattern(s) || s.getTagCompound() == null) continue;
                Decoded d = decode(s);
                if (d.outputs.isEmpty()) continue;
                String name = null;
                for (Part o : d.outputs) {
                    if (fresh.containsKey(o.key)) continue;
                    if (name == null) name = d.outputs.get(0)
                        .name();
                    fresh.put(o.key, name);
                }
            }
        }
        Map<String, String> old = world();
        if (fresh.equals(old)) return false;
        byWorld.put(ModData.worldKey(), fresh);
        return true;
    }

    /** What's in an encoded pattern. Both lists are empty if it can't be read. */
    public static Decoded decode(ItemStack pattern) {
        Decoded cached = decoded.get(pattern.getTagCompound());
        if (cached != null) return cached;
        Decoded result = new Decoded();
        try {
            ICraftingPatternDetails d = ((ICraftingPatternItem) pattern.getItem())
                .getPatternForItem(pattern, Minecraft.getMinecraft().theWorld);
            if (d != null) {
                result.crafting = d.isCraftable();
                result.substitute = d.canSubstitute();
                read(d.getAEInputs(), result.inputs);
                read(d.getAEOutputs(), result.outputs);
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

    private static void read(IAEStack<?>[] stacks, List<Part> into) {
        if (stacks == null) return;
        outer: for (IAEStack<?> a : stacks) {
            if (a == null) continue;
            String k = key(a);
            ItemStack shown = a instanceof IAEFluidStack f ? ItemFluidDisplay.createStack(f.getFluidStack())
                : a instanceof IAEItemStack i ? i.getItemStack() : null;
            if (k.isEmpty() || shown == null) continue;
            Part p = new Part(k, shown, a.getStackSize());
            for (int i = 0; i < into.size(); i++) {
                Part o = into.get(i);
                if (o.exactKey()
                    .equals(p.exactKey())) {
                    into.set(i, new Part(k, o.stack, o.amount + p.amount));
                    continue outer;
                }
            }
            into.add(p);
        }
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
