package com.nhfastencoder.client;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.nhfastencoder.NHFastEncoder;

/**
 * Everything the addon remembers: the recipe queue, which machine each NEI recipe type goes to, which interface each
 * machine is bound to (per world/server), and encoded patterns still waiting to be uploaded.
 */
public final class ModData {

    /** An encoded pattern sitting in the player's inventory, waiting to go into its machine's interface. */
    public static class PendingPattern {

        public final NBTTagCompound patternTag;
        public Target target;
        public final String label;
        /** Key of the recipe's main output (see {@link KnownPatterns#key}), to spot recipes already encoded. */
        public final String outputKey;

        /** Keys of everything the pattern makes, the main output included. */
        public final List<String> outputKeys = new ArrayList<>();

        /** Encoded by 0.3.5 or earlier, which didn't record molds. */
        public boolean moldUnknown;

        public PendingPattern(NBTTagCompound patternTag, Target target, String label, String outputKey) {
            this.patternTag = patternTag;
            this.target = target;
            this.label = label;
            this.outputKey = outputKey == null ? "" : outputKey;
            outputKeys.add(this.outputKey);
        }

        public Target target() {
            return target;
        }
    }

    public static final List<QueuedRecipe> queue = new ArrayList<>();
    public static final Map<String, String> machineByHandler = new HashMap<>();
    /** world key -> (machine + circuit -> interfaces; a machine can be fed by several) */
    private static final Map<String, Map<Target, List<InterfaceRef>>> bindings = new HashMap<>();
    public static final List<PendingPattern> pending = new ArrayList<>();
    /** world key -> auto-bind guesses the player denied ("x,y,z,dim,side|machine|circuit") */
    private static final Map<String, java.util.Set<String>> denied = new HashMap<>();

    /** world key -> things the player doesn't want to be warned about, see {@link #hide} */
    private static final Map<String, java.util.Set<String>> hidden = new HashMap<>();
    /** Goes up with every change, so screens know when to work something out again. */
    public static int revision;
    private static java.util.Set<String> queuedIds = new java.util.HashSet<>();
    private static int queuedIdsRevision = -1;

    private static File file;

    private ModData() {}

    public static void init(File configDir) {
        file = new File(configDir, "nhfastencoder-data.dat");
        load();
    }

    // ---- queue ----

    /** Adds recipes that are not already queued. Returns how many were added. */
    public static int addAll(List<QueuedRecipe> recipes) {
        int added = 0;
        boolean changed = false;
        for (QueuedRecipe r : recipes) {
            String id = r.identity(), contents = r.contents();
            boolean dupe = false;
            QueuedRecipe older = null;
            for (QueuedRecipe q : queue) {
                if (q.identity()
                    .equals(id)) {
                    dupe = true;
                    break;
                }
                // Queued by an older version that missed circuits (0.3.3) or molds (0.3.5): same recipe, less known.
                if ((q.circuit == 0 || q.circuit == r.circuit) && (q.mold.isEmpty() || q.mold.equals(r.mold))
                    && q.contents()
                        .equals(contents))
                    older = q;
            }
            if (!dupe && older != null) {
                older.circuit = r.circuit;
                older.mold = r.mold;
                changed = true;
                dupe = true;
            }
            if (!r.mold.isEmpty()) {
                String out = KnownPatterns.key(r.displayStack());
                for (PendingPattern p : pending) {
                    if (p.moldUnknown && p.outputKey.equals(out)
                        && p.target.equals(
                            r.target()
                                .anyMold())) {
                        p.target = r.target();
                        p.moldUnknown = false;
                        changed = true;
                    }
                }
            }
            if (!dupe) {
                queue.add(r);
                added++;
            }
        }
        if (added > 0 || changed) save();
        return added;
    }

    /** Whether this exact recipe is queued; see {@link QueuedRecipe#identity}. */
    public static boolean isQueued(String identity) {
        if (queuedIdsRevision != revision) {
            queuedIds = new java.util.HashSet<>();
            for (QueuedRecipe q : queue) queuedIds.add(q.identity());
            queuedIdsRevision = revision;
        }
        return queuedIds.contains(identity);
    }

    public static void unqueue(String identity) {
        queue.removeIf(
            q -> q.identity()
                .equals(identity));
        save();
    }

    /** Names the machine of a recipe type. Queued recipes of it that still have the default name follow. */
    public static void nameMachine(String handlerName, String machine) {
        machineByHandler.put(handlerName, machine);
        for (QueuedRecipe q : queue) {
            if (q.handlerName.equals(handlerName) && q.machine.equals(q.recipeName)) q.machine = machine;
        }
    }

    // ---- things the player doesn't want to hear about ----

    public static boolean isHidden(String key) {
        java.util.Set<String> s = hidden.get(worldKey());
        return s != null && s.contains(key);
    }

    /** Stops (or resumes) showing something: a missing ingredient, or a problem found by the pattern check. */
    public static void hide(String key, boolean hide) {
        java.util.Set<String> s = hidden.computeIfAbsent(worldKey(), k -> new java.util.HashSet<>());
        if (hide ? s.add(key) : s.remove(key)) save();
    }

    /** Sets the machine for a recipe, remembers it for that NEI recipe type, and applies it to queued siblings. */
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
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.isSingleplayer() && mc.getIntegratedServer() != null) {
            return "sp:" + mc.getIntegratedServer()
                .getFolderName();
        }
        ServerData sd = mc.func_147104_D();
        return sd != null ? "mp:" + sd.serverIP : "unknown";
    }

    private static Map<Target, List<InterfaceRef>> worldBindings() {
        return bindings.computeIfAbsent(worldKey(), k -> new LinkedHashMap<>());
    }

    /** Every interface bound to this machine + circuit, in the order they were bound; empty if none. */
    public static List<InterfaceRef> getBindings(Target target) {
        List<InterfaceRef> l = worldBindings().get(target);
        return l == null ? Collections.emptyList() : Collections.unmodifiableList(l);
    }

    /**
     * The interfaces a pattern for this target goes to: the ones bound to exactly it, or else the ones bound to the
     * machine and circuit with any mold.
     */
    public static List<InterfaceRef> routes(Target target) {
        List<InterfaceRef> l = getBindings(target);
        return l.isEmpty() && !target.mold.isEmpty() ? getBindings(target.anyMold()) : l;
    }

    /** What else this interface is bound to, by machine name. */
    public static List<Target> boundTo(InterfaceRef ref) {
        List<Target> out = new ArrayList<>();
        for (Map.Entry<Target, List<InterfaceRef>> e : worldBindings().entrySet()) {
            for (InterfaceRef r : e.getValue()) {
                if (AutoBind.same(r, ref)) {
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

    public static boolean isBoundTo(Target target, InterfaceRef ref) {
        for (InterfaceRef r : getBindings(target)) if (AutoBind.same(r, ref)) return true;
        return false;
    }

    /** Adds an interface to this machine + circuit. Returns false if it was already bound (its name is refreshed). */
    public static boolean bind(Target target, InterfaceRef ref) {
        List<InterfaceRef> l = worldBindings().computeIfAbsent(target, k -> new ArrayList<>());
        boolean added = true;
        for (int i = 0; i < l.size(); i++) {
            if (AutoBind.same(l.get(i), ref)) {
                l.set(i, ref);
                added = false;
            }
        }
        if (added) l.add(ref);
        save();
        return added;
    }

    /** Removes every interface bound to this machine + circuit. */
    public static void unbind(Target target) {
        worldBindings().remove(target);
        save();
    }

    /** Removes one interface from this machine + circuit. */
    public static void unbind(Target target, InterfaceRef ref) {
        List<InterfaceRef> l = worldBindings().get(target);
        if (l == null) return;
        l.removeIf(r -> AutoBind.same(r, ref));
        if (l.isEmpty()) worldBindings().remove(target);
        save();
    }

    // ---- denied auto-bind guesses ----

    private static String denyKey(InterfaceRef ref, Target t) {
        return ref.x + ","
            + ref.y
            + ","
            + ref.z
            + ","
            + ref.dim
            + ","
            + ref.side
            + "|"
            + t.machine
            + "|"
            + t.circuit
            + (t.mold.isEmpty() ? "" : "|" + t.mold);
    }

    public static boolean isDenied(InterfaceRef ref, Target t) {
        java.util.Set<String> s = denied.get(worldKey());
        return s != null && s.contains(denyKey(ref, t));
    }

    public static void deny(InterfaceRef ref, Target t) {
        denied.computeIfAbsent(worldKey(), k -> new java.util.HashSet<>())
            .add(denyKey(ref, t));
    }

    /** Forgets every denied guess for this world. Returns how many there were. */
    public static int clearDenied() {
        java.util.Set<String> s = denied.remove(worldKey());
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

    public static void save() {
        revision++;
        if (file == null) return;
        try {
            NBTTagCompound root = new NBTTagCompound();
            NBTTagList q = new NBTTagList();
            for (QueuedRecipe r : queue) q.appendTag(r.writeNBT());
            root.setTag("queue", q);

            NBTTagCompound mh = new NBTTagCompound();
            for (Map.Entry<String, String> e : machineByHandler.entrySet()) mh.setString(e.getKey(), e.getValue());
            root.setTag("machineByHandler", mh);

            NBTTagList worlds = new NBTTagList();
            for (Map.Entry<String, Map<Target, List<InterfaceRef>>> w : bindings.entrySet()) {
                NBTTagCompound wt = new NBTTagCompound();
                wt.setString("world", w.getKey());
                NBTTagList list = new NBTTagList();
                // One entry per interface: a machine with several interfaces appears several times.
                for (Map.Entry<Target, List<InterfaceRef>> b : w.getValue()
                    .entrySet()) {
                    for (InterfaceRef ref : b.getValue()) {
                        NBTTagCompound bt = ref.writeNBT();
                        bt.setString("machine", b.getKey().machine);
                        bt.setInteger("circuit", b.getKey().circuit);
                        bt.setString("mold", b.getKey().mold);
                        list.appendTag(bt);
                    }
                }
                wt.setTag("bindings", list);
                worlds.appendTag(wt);
            }
            root.setTag("worlds", worlds);

            NBTTagList pend = new NBTTagList();
            for (PendingPattern p : pending) {
                NBTTagCompound pt = new NBTTagCompound();
                pt.setTag("pattern", p.patternTag);
                pt.setString("machine", p.target.machine);
                pt.setInteger("circuit", p.target.circuit);
                if (!p.moldUnknown) pt.setString("mold", p.target.mold);
                pt.setString("label", p.label);
                pt.setString("outputKey", p.outputKey);
                pt.setTag("outputKeys", strings(p.outputKeys));
                pend.appendTag(pt);
            }
            root.setTag("pending", pend);
            root.setTag("known", KnownPatterns.writeNBT());
            root.setTag("denied", writeSets(denied));
            root.setTag("hidden", writeSets(hidden));

            File tmp = new File(file.getPath() + ".tmp");
            CompressedStreamTools.write(root, tmp);
            if (file.exists() && !file.delete()) NHFastEncoder.LOG.warn("Could not replace {}", file);
            if (!tmp.renameTo(file)) NHFastEncoder.LOG.warn("Could not save {}", file);
        } catch (Exception e) {
            NHFastEncoder.LOG.error("Failed to save NHFastEncoder data", e);
        }
    }

    private static NBTTagList strings(java.util.Collection<String> all) {
        NBTTagList l = new NBTTagList();
        for (String s : all) l.appendTag(new net.minecraft.nbt.NBTTagString(s));
        return l;
    }

    private static NBTTagCompound writeSets(Map<String, java.util.Set<String>> byWorld) {
        NBTTagCompound t = new NBTTagCompound();
        for (Map.Entry<String, java.util.Set<String>> w : byWorld.entrySet())
            t.setTag(w.getKey(), strings(w.getValue()));
        return t;
    }

    private static void readSets(NBTTagCompound t, Map<String, java.util.Set<String>> byWorld) {
        for (Object o : t.func_150296_c()) {
            NBTTagList l = t.getTagList((String) o, 8);
            java.util.Set<String> s = new java.util.HashSet<>();
            for (int i = 0; i < l.tagCount(); i++) s.add(l.getStringTagAt(i));
            byWorld.put((String) o, s);
        }
    }

    private static void load() {
        if (file == null || !file.exists()) return;
        try {
            NBTTagCompound root = CompressedStreamTools.read(file);
            if (root == null) return;
            NBTTagList q = root.getTagList("queue", 10);
            for (int i = 0; i < q.tagCount(); i++) {
                QueuedRecipe r = QueuedRecipe.readNBT(q.getCompoundTagAt(i));
                if (r != null) queue.add(r);
            }
            NBTTagCompound mh = root.getCompoundTag("machineByHandler");
            for (Object k : mh.func_150296_c()) machineByHandler.put((String) k, mh.getString((String) k));

            NBTTagList worlds = root.getTagList("worlds", 10);
            for (int i = 0; i < worlds.tagCount(); i++) {
                NBTTagCompound wt = worlds.getCompoundTagAt(i);
                Map<Target, List<InterfaceRef>> map = new LinkedHashMap<>();
                NBTTagList list = wt.getTagList("bindings", 10);
                for (int j = 0; j < list.tagCount(); j++) {
                    NBTTagCompound bt = list.getCompoundTagAt(j);
                    // Bindings from before circuits were tracked have no "circuit" and load as circuit 0.
                    map.computeIfAbsent(
                        new Target(bt.getString("machine"), bt.getInteger("circuit"), bt.getString("mold")),
                        k -> new ArrayList<>())
                        .add(InterfaceRef.readNBT(bt));
                }
                bindings.put(wt.getString("world"), map);
            }

            KnownPatterns.readNBT(root.getCompoundTag("known"));
            readSets(root.getCompoundTag("denied"), denied);
            readSets(root.getCompoundTag("hidden"), hidden);

            NBTTagList pend = root.getTagList("pending", 10);
            for (int i = 0; i < pend.tagCount(); i++) {
                NBTTagCompound pt = pend.getCompoundTagAt(i);
                PendingPattern p = new PendingPattern(
                    pt.getCompoundTag("pattern"),
                    new Target(pt.getString("machine"), pt.getInteger("circuit"), pt.getString("mold")),
                    pt.getString("label"),
                    pt.getString("outputKey"));
                p.moldUnknown = !pt.hasKey("mold");
                NBTTagList keys = pt.getTagList("outputKeys", 8);
                for (int k = 0; k < keys.tagCount(); k++) {
                    if (!p.outputKeys.contains(keys.getStringTagAt(k))) p.outputKeys.add(keys.getStringTagAt(k));
                }
                pending.add(p);
            }
        } catch (Exception e) {
            NHFastEncoder.LOG.error("Failed to load NHFastEncoder data", e);
        }
    }
}
