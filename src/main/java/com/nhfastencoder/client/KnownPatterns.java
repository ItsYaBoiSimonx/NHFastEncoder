package com.nhfastencoder.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import appeng.api.stacks.AEKey;
import appeng.menu.me.common.IClientRepo;

/**
 * What the network can already craft, so recipes with a pattern can be skipped. AE2 tells every terminal that shows the
 * network's contents; the last answer is kept for when none is open.
 */
public final class KnownPatterns {

    private static final Map<String, Set<AEKey>> byWorld = new HashMap<>();

    private KnownPatterns() {}

    public static void update(IClientRepo repo) {
        if (repo == null || repo.getAllEntries()
            .isEmpty()) return; // not filled in yet
        byWorld.put(ModData.worldKey(), new HashSet<>(repo.getCraftableKeys()));
    }

    /** Records a pattern just placed into a provider, before a terminal says so. */
    public static void add(AEKey output) {
        if (output != null) byWorld.computeIfAbsent(ModData.worldKey(), k -> new HashSet<>())
            .add(output);
    }

    /**
     * Why this recipe needn't be encoded: its main output is already made by a pattern in the network, or by one
     * encoded and waiting for upload. Null if it should be encoded (also when skipping is off or it is forced).
     */
    public static String alreadyMadeBy(QueuedRecipe r) {
        return !Settings.SKIP_EXISTING.get() || r.forceEncode ? null : madeBy(r);
    }

    /** Like {@link #alreadyMadeBy}, but ignores the setting and the recipe's "encode anyway" flag. */
    public static String madeBy(QueuedRecipe r) {
        var out = r.mainOutput();
        if (out == null) return null;
        Set<AEKey> known = byWorld.get(ModData.worldKey());
        if (known != null && known.contains(out.what())) return "already craftable in your network";
        String k = null;
        for (ModData.PendingPattern p : ModData.pending) {
            if (k == null) k = r.mainKey();
            if (k.equals(p.outputKey)) return "already encoded, waiting for upload";
        }
        return null;
    }
}
