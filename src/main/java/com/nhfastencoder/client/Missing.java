package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;

/**
 * Ingredients of queued recipes that nothing makes: no pattern the Interface Terminal showed, none waiting for upload,
 * and no other queued recipe.
 */
public final class Missing {

    public static final class Item {

        public final String key;
        public final ItemStack stack;
        /** Main outputs of the queued recipes that need it. */
        public final List<String> neededBy = new ArrayList<>();
        /** The player said they supply it themselves. */
        public boolean hidden;

        Item(String key, ItemStack stack) {
            this.key = key;
            this.stack = stack;
        }
    }

    private static List<Item> cached = new ArrayList<>();
    private static int cachedRevision = -1;
    private static String cachedWorld;

    private Missing() {}

    /** Every missing ingredient, hidden ones last. */
    public static List<Item> all() {
        String world = ModData.worldKey();
        if (cachedRevision != ModData.revision || !world.equals(cachedWorld)) {
            cached = find();
            cachedRevision = ModData.revision;
            cachedWorld = world;
        }
        return cached;
    }

    /** How many aren't hidden. */
    public static int count() {
        int n = 0;
        for (Item i : all()) if (!i.hidden) n++;
        return n;
    }

    private static List<Item> find() {
        Set<String> made = new HashSet<>();
        for (ModData.PendingPattern p : ModData.pending) made.addAll(p.outputKeys);
        for (QueuedRecipe r : ModData.queue) made.addAll(r.enabledOutputKeys());

        Map<String, Item> found = new LinkedHashMap<>();
        for (QueuedRecipe r : ModData.queue) {
            // Skipped recipes aren't encoded, so what they need doesn't matter.
            if (KnownPatterns.alreadyMadeBy(r) != null) continue;
            ItemStack main = r.displayStack();
            for (ItemStack s : r.inputs) {
                String k = KnownPatterns.key(s);
                if (k.isEmpty() || made.contains(k) || KnownPatterns.makes(k)) continue;
                Item item = found.computeIfAbsent(k, x -> new Item(k, s));
                String by = main == null ? "?" : main.getDisplayName();
                if (!item.neededBy.contains(by)) item.neededBy.add(by);
            }
        }
        List<Item> out = new ArrayList<>(), hidden = new ArrayList<>();
        for (Item i : found.values()) {
            i.hidden = ModData.isHidden(hideKey(i.key));
            (i.hidden ? hidden : out).add(i);
        }
        out.addAll(hidden);
        return out;
    }

    /** What {@link ModData#hide} remembers for "I supply this myself"; shared with the pattern check. */
    public static String hideKey(String itemKey) {
        return "src|" + itemKey;
    }
}
