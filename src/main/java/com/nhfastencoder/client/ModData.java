package com.nhfastencoder.client;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.nhfastencoder.NHFastEncoder;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Everything the addon remembers: the recipe queue, which machine each recipe type goes to, which providers each
 * machine is bound to (per world/server), and encoded patterns still waiting to be uploaded.
 */
public final class ModData {

    /** An encoded pattern sitting in the player's inventory, waiting to go into its machine's provider. */
    public static class PendingPattern {

        public final ItemStack pattern;
        public final Target target;
        public final String label;
        /** {@link Keys#id} of the recipe's main output, to spot recipes already encoded. */
        public final String outputKey;
        /** The recipe it was made from, to encode it again if its machine's binding changes; may be null. */
        public final QueuedRecipe recipe;
        /** Whether the pattern itself sets the machine's circuit, see {@link SetupItems}. */
        public final boolean carriesSetup;

        public PendingPattern(ItemStack pattern, Target target, String label, String outputKey, QueuedRecipe recipe,
            boolean carriesSetup) {
            this.recipe = recipe;
            this.carriesSetup = carriesSetup;
            this.pattern = pattern;
            this.target = target;
            this.label = label;
            this.outputKey = outputKey;
        }
    }

    public static final List<QueuedRecipe> queue = new ArrayList<>();
    public static final Map<String, String> machineByHandler = new HashMap<>();
    public static final List<PendingPattern> pending = new ArrayList<>();
    /** world key -> (machine + circuit -> providers; a machine can be fed by several) */
    private static final Map<String, Map<Target, List<ProviderRef>>> bindings = new HashMap<>();
    /** world key -> auto-bind guesses the player denied */
    private static final Map<String, Set<String>> denied = new HashMap<>();

    private static File file;
    /** The queue holds items, so it is only read once the game has them all. */
    private static boolean loaded;

    private ModData() {}

    public static void init(File configDir) {
        file = new File(configDir, "nhfastencoder-data.dat");
    }

    public static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        load();
    }

    // ---- queue ----

    /** Adds recipes that are not already queued. Returns how many were added. */
    public static int addAll(List<QueuedRecipe> recipes) {
        Set<String> have = new HashSet<>();
        for (QueuedRecipe q : queue) have.add(q.identity());
        int added = 0;
        for (QueuedRecipe r : recipes) {
            if (!have.add(r.identity())) continue;
            queue.add(r);
            added++;
        }
        if (added > 0) save();
        return added;
    }

    /** Sets the machine for a recipe, remembers it for that recipe type, and applies it to queued siblings. */
    public static void setMachine(QueuedRecipe recipe, String machine) {
        machine = machine.trim();
        machineByHandler.put(recipe.handlerName, machine);
        for (QueuedRecipe q : queue) if (q.handlerName.equals(recipe.handlerName)) q.machine = machine;
        recipe.machine = machine;
        save();
    }

    public static String defaultMachine(String handlerName, String recipeName) {
        String m = machineByHandler.get(handlerName);
        return m != null ? m : recipeName;
    }

    // ---- bindings ----

    public static String worldKey() {
        Minecraft mc = Minecraft.getInstance();
        var local = mc.getSingleplayerServer();
        if (local != null) return "sp:" + local.getWorldPath(LevelResource.ROOT)
            .toAbsolutePath()
            .normalize()
            .getFileName();
        var server = mc.getCurrentServer();
        return server != null ? "mp:" + server.ip : "unknown";
    }

    private static Map<Target, List<ProviderRef>> worldBindings() {
        return bindings.computeIfAbsent(worldKey(), k -> new LinkedHashMap<>());
    }

    /** Every provider bound to this machine + circuit, in the order they were bound; empty if none. */
    public static List<ProviderRef> getBindings(Target target) {
        List<ProviderRef> l = worldBindings().get(target);
        return l == null ? Collections.emptyList() : Collections.unmodifiableList(l);
    }

    /**
     * The providers a pattern for this target goes to: the ones bound to exactly it, or else the ones bound to the
     * machine and circuit with any mold, or else the ones bound to the machine with all circuits.
     */
    public static List<ProviderRef> routes(Target target) {
        List<ProviderRef> l = routes(target, false);
        return l.isEmpty() ? routes(target, true) : l;
    }

    /** Like {@link #routes(Target)}, only for patterns that do or don't set the machine's circuit themselves. */
    public static List<ProviderRef> routes(Target target, boolean carriesSetup) {
        if (carriesSetup) return getBindings(target.all());
        List<ProviderRef> l = target.isAll() ? Collections.emptyList() : getBindings(target);
        return l.isEmpty() && !target.mold.isEmpty() ? getBindings(target.anyMold()) : l;
    }

    /** Whether patterns for this target have to set the machine's circuit, because its providers take every one. */
    public static boolean needsSetupItems(Target target) {
        return SetupItems.available() && routes(target, false).isEmpty() && !routes(target, true).isEmpty();
    }

    /** What this provider is bound to, by machine name. */
    public static List<Target> boundTo(ProviderRef ref) {
        List<Target> out = new ArrayList<>();
        for (Map.Entry<Target, List<ProviderRef>> e : worldBindings().entrySet()) {
            for (ProviderRef r : e.getValue()) {
                if (ProviderRef.same(r, ref)) {
                    out.add(e.getKey());
                    break;
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    /** How many encoded patterns are waiting to go to this target. */
    public static int waiting(Target target) {
        int n = 0;
        for (PendingPattern p : pending) if (p.target.equals(target)) n++;
        return n;
    }

    /** How many queued recipes are for this target. */
    public static int queued(Target target) {
        int n = 0;
        for (QueuedRecipe q : queue) if (q.target()
            .equals(target)) n++;
        return n;
    }

    public static boolean isBoundTo(Target target, ProviderRef ref) {
        for (ProviderRef r : getBindings(target)) if (ProviderRef.same(r, ref)) return true;
        return false;
    }

    /** Adds a provider to this machine + circuit, if it isn't bound to it yet. */
    public static void bind(Target target, ProviderRef ref) {
        if (isBoundTo(target, ref)) return;
        worldBindings().computeIfAbsent(target, k -> new ArrayList<>())
            .add(ref);
        save();
    }

    /** Removes every provider bound to this machine + circuit. */
    public static void unbind(Target target) {
        worldBindings().remove(target);
        save();
    }

    /** Removes one provider from this machine + circuit. */
    public static void unbind(Target target, ProviderRef ref) {
        List<ProviderRef> l = worldBindings().get(target);
        if (l == null) return;
        l.removeIf(r -> ProviderRef.same(r, ref));
        if (l.isEmpty()) worldBindings().remove(target);
        save();
    }

    // ---- denied auto-bind guesses ----

    private static String denyKey(ProviderRef ref, Target t) {
        return ref.order + "|" + ref.name + "|" + t.machine + "|" + t.circuit + "|" + t.mold;
    }

    public static boolean isDenied(ProviderRef ref, Target t) {
        Set<String> s = denied.get(worldKey());
        return s != null && s.contains(denyKey(ref, t));
    }

    public static void deny(ProviderRef ref, Target t) {
        denied.computeIfAbsent(worldKey(), k -> new HashSet<>())
            .add(denyKey(ref, t));
    }

    /** Forgets every denied guess for this world. Returns how many there were. */
    public static int clearDenied() {
        Set<String> s = denied.remove(worldKey());
        return s == null ? 0 : s.size();
    }

    /** Every machine + circuit worth offering when binding: from the queue, pending patterns and existing bindings. */
    public static List<Target> knownTargets() {
        TreeSet<Target> set = new TreeSet<>();
        for (QueuedRecipe q : queue) if (!q.machine.isEmpty()) set.add(q.target());
        for (PendingPattern p : pending) if (!p.target.machine.isEmpty()) set.add(p.target);
        set.addAll(worldBindings().keySet());
        return new ArrayList<>(set);
    }

    // ---- persistence ----

    private static void write(CompoundTag t, Target target) {
        t.putString("machine", target.machine);
        t.putInt("circuit", target.circuit);
        t.putString("mold", target.mold);
    }

    private static Target readTarget(CompoundTag t) {
        return new Target(t.getString("machine"), t.getInt("circuit"), t.getString("mold"));
    }

    public static void save() {
        if (file == null || !loaded) return;
        CompoundTag root = new CompoundTag();
        ListTag q = new ListTag();
        for (QueuedRecipe r : queue) q.add(r.write());
        root.put("queue", q);

        CompoundTag mh = new CompoundTag();
        machineByHandler.forEach(mh::putString);
        root.put("machineByHandler", mh);

        CompoundTag worlds = new CompoundTag();
        bindings.forEach((world, map) -> {
            // One entry per provider: a machine with several providers appears several times.
            ListTag list = new ListTag();
            map.forEach((target, refs) -> {
                for (ProviderRef ref : refs) {
                    CompoundTag t = ref.write();
                    write(t, target);
                    list.add(t);
                }
            });
            worlds.put(world, list);
        });
        root.put("bindings", worlds);

        ListTag pend = new ListTag();
        for (PendingPattern p : pending) {
            CompoundTag t = new CompoundTag();
            t.put("pattern", p.pattern.save(new CompoundTag()));
            write(t, p.target);
            t.putString("label", p.label);
            t.putString("outputKey", p.outputKey);
            t.putBoolean("carriesSetup", p.carriesSetup);
            if (p.recipe != null) t.put("recipe", p.recipe.write());
            pend.add(t);
        }
        root.put("pending", pend);

        CompoundTag den = new CompoundTag();
        denied.forEach((world, set) -> {
            ListTag l = new ListTag();
            for (String k : set) l.add(StringTag.valueOf(k));
            den.put(world, l);
        });
        root.put("denied", den);

        try {
            File tmp = new File(file.getPath() + ".tmp");
            NbtIo.writeCompressed(root, tmp);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            NHFastEncoder.LOG.error("Failed to save NHFastEncoder data", e);
        }
    }

    private static void load() {
        if (file == null || !file.exists()) return;
        try {
            CompoundTag root = NbtIo.readCompressed(file);
            for (Tag t : root.getList("queue", Tag.TAG_COMPOUND)) {
                QueuedRecipe r = QueuedRecipe.read((CompoundTag) t);
                if (r != null) queue.add(r);
            }
            CompoundTag mh = root.getCompound("machineByHandler");
            for (String k : mh.getAllKeys()) machineByHandler.put(k, mh.getString(k));

            CompoundTag worlds = root.getCompound("bindings");
            for (String w : worlds.getAllKeys()) {
                Map<Target, List<ProviderRef>> map = new LinkedHashMap<>();
                for (Tag t : worlds.getList(w, Tag.TAG_COMPOUND)) {
                    CompoundTag c = (CompoundTag) t;
                    map.computeIfAbsent(readTarget(c), k -> new ArrayList<>())
                        .add(ProviderRef.read(c));
                }
                bindings.put(w, map);
            }
            for (Tag t : root.getList("pending", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                ItemStack s = ItemStack.of(c.getCompound("pattern"));
                if (s.isEmpty()) continue;
                pending.add(
                    new PendingPattern(
                        s,
                        readTarget(c),
                        c.getString("label"),
                        c.getString("outputKey"),
                        c.contains("recipe") ? QueuedRecipe.read(c.getCompound("recipe")) : null,
                        c.getBoolean("carriesSetup")));
            }
            CompoundTag den = root.getCompound("denied");
            for (String w : den.getAllKeys()) {
                Set<String> s = new HashSet<>();
                for (Tag t : den.getList(w, Tag.TAG_STRING)) s.add(t.getAsString());
                denied.put(w, s);
            }
        } catch (IOException | RuntimeException e) {
            NHFastEncoder.LOG.error("Failed to load NHFastEncoder data", e);
            // Don't let the next save wipe a file that might still be readable.
            try {
                Files.copy(file.toPath(), new File(file.getPath() + ".bad").toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {}
        }
    }
}
