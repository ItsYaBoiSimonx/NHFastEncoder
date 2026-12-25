package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import appeng.api.stacks.AEItemKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The things a recipe needs in the machine but doesn't use up, other than the programmed circuit: extruder and casting
 * molds, lenses and so on. They pick the provider, like the circuit does, and are never put in the pattern.
 * <p>
 * A mold is kept as a key, its registry name, so it can be compared and saved. A recipe that needs several has them
 * joined with " + ". An empty key means none.
 */
public final class Molds {

    private static final String JOIN = " + ";
    /** "Extruder Mold (Gear)" -> "Gear" */
    private static final Pattern IN_BRACKETS = Pattern.compile("^.*\\(([^()]+)\\)\\s*$");

    private static final Map<String, List<Item>> items = new ConcurrentHashMap<>();
    private static List<String> shapeKeys;

    private Molds() {}

    public static String key(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id == null ? "" : id.toString();
    }

    public static String join(Collection<String> keys) {
        return String.join(JOIN, keys);
    }

    // ---------------------------------------------------------------- showing them

    /** The items behind a key, skipping any that no longer exist. */
    static List<Item> items(String key) {
        if (key.isEmpty()) return List.of();
        return items.computeIfAbsent(key, k -> {
            List<Item> out = new ArrayList<>();
            for (String one : k.split(Pattern.quote(JOIN))) {
                ResourceLocation id = ResourceLocation.tryParse(one);
                Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != Items.AIR) out.add(item);
            }
            return out;
        });
    }

    public static AEItemKey icon(String key) {
        List<Item> l = key.isEmpty() ? List.of() : items(key);
        return l.isEmpty() ? null : AEItemKey.of(l.get(0));
    }

    /** Short name: "Gear" for "Extruder Mold (Gear)", otherwise the item's own name. */
    public static String label(String key) {
        if (key.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        for (Item i : items(key)) names.add(shortName(name(i)));
        return names.isEmpty() ? key : String.join(JOIN, names);
    }

    /** Full item names, one per item. */
    public static List<String> fullNames(String key) {
        List<String> names = new ArrayList<>();
        if (key.isEmpty()) return names;
        for (Item i : items(key)) names.add(name(i));
        if (names.isEmpty()) names.add(key);
        return names;
    }

    private static String shortName(String itemName) {
        Matcher m = IN_BRACKETS.matcher(itemName);
        return m.matches() ? m.group(1)
            .trim() : itemName;
    }

    private static String name(Item i) {
        return Keys.plain(
            new ItemStack(i).getHoverName()
                .getString());
    }

    // ---------------------------------------------------------------- finding them by name

    /**
     * The mold a provider name like "Extruder (Gear)" means, or "" if there is none. Extruders only take extruder
     * molds; every other machine only takes casting molds and what its queued recipes use.
     */
    public static String byName(String machine, String text) {
        boolean extruder = machine.toLowerCase(Locale.ROOT)
            .contains("extru");
        List<String> candidates = new ArrayList<>();
        for (Target t : ModData.knownTargets()) {
            if (!t.mold.isEmpty() && t.machine.equals(machine)) candidates.add(t.mold);
        }
        for (String k : shapes()) if (isExtruderMold(k) == extruder) candidates.add(k);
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

    private static boolean isExtruderMold(String key) {
        return key.endsWith("_extruder_mold");
    }

    private static List<String> shapes() {
        if (shapeKeys == null) {
            shapeKeys = new ArrayList<>();
            for (ResourceLocation id : ForgeRegistries.ITEMS.getKeys()) {
                String k = id.toString();
                if (isExtruderMold(k) || k.endsWith("_casting_mold")) shapeKeys.add(k);
            }
        }
        return shapeKeys;
    }
}
