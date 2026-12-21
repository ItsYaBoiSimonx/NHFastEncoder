package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.oredict.OreDictionary;

import codechicken.nei.ItemList;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.StackInfo;

/**
 * The things a recipe needs in the machine but doesn't use up, other than the programmed circuit: extruder shapes,
 * molds, lenses and so on. They pick the interface, like the circuit does, and are never put in the pattern.
 * <p>
 * A mold is kept as a key, "registry name@damage", so it can be compared and saved. A recipe that needs several has
 * them joined with " + ". An empty key means none.
 */
public final class Molds {

    private static final String JOIN = " + ";
    /** "Extruder Shape (Gear)" -> "Gear" */
    private static final Pattern IN_BRACKETS = Pattern.compile("^.*\\(([^()]+)\\)\\s*$");

    private static final Map<String, List<ItemStack>> stacks = new HashMap<>();
    private static final Map<String, String> labels = new HashMap<>();
    private static List<ItemStack> scanned;
    private static final List<String> shapeKeys = new ArrayList<>();

    private Molds() {}

    // ---------------------------------------------------------------- reading recipes

    /** Key of everything in these ingredients that isn't used up, leaving out programmed circuits and fluids. */
    public static String find(List<PositionedStack> ingredients) {
        if (ingredients == null) return "";
        TreeSet<String> keys = new TreeSet<>();
        for (PositionedStack ps : ingredients) {
            if (ps == null || ps.item == null || ps.item.stackSize > 0) continue;
            // Take the first variant, not the one NEI is showing at the moment, so the key doesn't change.
            ItemStack s = ps.items != null && ps.items.length > 0 ? ps.items[0] : ps.item;
            if (RecipeCapture.isCircuit(s) || StackInfo.isFluidDisplayItem(s)) continue;
            String k = key(s);
            if (!k.isEmpty()) keys.add(k);
        }
        return String.join(JOIN, keys);
    }

    public static String key(ItemStack s) {
        if (s == null || s.getItem() == null) return "";
        Object name = Item.itemRegistry.getNameForObject(s.getItem());
        if (name == null) return "";
        int d = s.getItemDamage();
        return name + "@" + (d == OreDictionary.WILDCARD_VALUE ? 0 : d);
    }

    // ---------------------------------------------------------------- showing them

    /** The items behind a key, skipping any that no longer exist. */
    public static List<ItemStack> stacks(String key) {
        return stacks.computeIfAbsent(key, k -> {
            List<ItemStack> out = new ArrayList<>();
            for (String one : k.split(Pattern.quote(JOIN))) {
                int at = one.lastIndexOf('@');
                if (at < 0) continue;
                try {
                    Item item = (Item) Item.itemRegistry.getObject(one.substring(0, at));
                    if (item != null) out.add(new ItemStack(item, 1, Integer.parseInt(one.substring(at + 1))));
                } catch (NumberFormatException ignored) {}
            }
            return out;
        });
    }

    public static ItemStack icon(String key) {
        List<ItemStack> l = stacks(key);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Short name: "Gear" for "Extruder Shape (Gear)", otherwise the item's own name. */
    public static String label(String key) {
        if (key.isEmpty()) return "";
        return labels.computeIfAbsent(key, k -> {
            List<String> names = new ArrayList<>();
            for (ItemStack s : stacks(k)) names.add(shortName(name(s)));
            return names.isEmpty() ? k : String.join(JOIN, names);
        });
    }

    /** Full item names, one per item. */
    public static List<String> fullNames(String key) {
        List<String> names = new ArrayList<>();
        if (key.isEmpty()) return names;
        for (ItemStack s : stacks(key)) names.add(name(s));
        if (names.isEmpty()) names.add(key);
        return names;
    }

    public static String shortName(String itemName) {
        Matcher m = IN_BRACKETS.matcher(itemName);
        return m.matches() ? m.group(1)
            .trim() : itemName;
    }

    private static String name(ItemStack s) {
        try {
            return EnumChatFormatting.getTextWithoutFormattingCodes(s.getDisplayName());
        } catch (Exception e) {
            return key(s);
        }
    }

    // ---------------------------------------------------------------- finding them by name

    /**
     * The shape or mold an interface name like "Extruder (Gear)" means, or "" if there is none. Extruders only take
     * extruder shapes; every other machine only takes molds and what its queued recipes use.
     */
    public static String byName(String machine, String text) {
        boolean extruder = isExtruder(machine);
        List<String> candidates = new ArrayList<>();
        for (Target t : ModData.knownTargets()) {
            if (!t.mold.isEmpty() && t.machine.equals(machine)) candidates.add(t.mold);
        }
        for (String k : shapes()) {
            ItemStack s = icon(k);
            if (s != null && isExtruderShape(s) == extruder) candidates.add(k);
        }
        String best = "";
        int bestScore = 69; // every word has to match, and most of the name
        for (String k : candidates) {
            int score = AutoBind.score(text, label(k));
            if (score > bestScore) {
                bestScore = score;
                best = k;
            }
        }
        return best;
    }

    public static boolean isExtruder(String machine) {
        return machine.toLowerCase(Locale.ROOT)
            .contains("extru");
    }

    private static boolean isExtruderShape(ItemStack s) {
        return id(s).contains("shape_extruder") || name(s).startsWith("Extruder Shape");
    }

    private static boolean isMold(ItemStack s) {
        return id(s).contains("shape_mold") || name(s).startsWith("Mold (");
    }

    private static String id(ItemStack s) {
        try {
            String n = s.getUnlocalizedName();
            return n == null ? "" : n.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }

    /** Every extruder shape and mold in NEI's item list. */
    public static List<String> shapes() {
        List<ItemStack> all = ItemList.items;
        if (all == scanned) return shapeKeys;
        scanned = all;
        shapeKeys.clear();
        for (ItemStack s : all) {
            if (s == null || s.getItem() == null) continue;
            if (isExtruderShape(s) || isMold(s)) shapeKeys.add(key(s));
        }
        return shapeKeys;
    }
}
