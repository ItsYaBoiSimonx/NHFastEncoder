package com.nhfastencoder.client;

import java.io.File;
import java.util.ArrayList;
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
        public final String machine;
        public final int circuit;
        public final String label;
        /** Key of the recipe's main output (see {@link KnownPatterns#key}), to spot recipes already encoded. */
        public final String outputKey;

        public PendingPattern(NBTTagCompound patternTag, String machine, int circuit, String label, String outputKey) {
            this.patternTag = patternTag;
            this.machine = machine;
            this.circuit = circuit;
            this.label = label;
            this.outputKey = outputKey == null ? "" : outputKey;
        }

        public Target target() {
            return new Target(machine, circuit);
        }
    }

    public static final List<QueuedRecipe> queue = new ArrayList<>();
    public static final Map<String, String> machineByHandler = new HashMap<>();
    /** world key -> (machine + circuit -> interface) */
    private static final Map<String, Map<Target, InterfaceRef>> bindings = new HashMap<>();
    public static final List<PendingPattern> pending = new ArrayList<>();
    /** world key -> auto-bind guesses the player denied ("x,y,z,dim,side|machine|circuit") */
    private static final Map<String, java.util.Set<String>> denied = new HashMap<>();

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
        for (QueuedRecipe r : recipes) {
            String id = r.identity();
            boolean dupe = false;
            for (QueuedRecipe q : queue) {
                if (q.identity()
                    .equals(id)) {
                    dupe = true;
                    break;
                }
            }
            if (!dupe) {
                queue.add(r);
                added++;
            }
        }
        if (added > 0) save();
        return added;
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

    private static Map<Target, InterfaceRef> worldBindings() {
        return bindings.computeIfAbsent(worldKey(), k -> new LinkedHashMap<>());
    }

    public static InterfaceRef getBinding(Target target) {
        return worldBindings().get(target);
    }

    public static void bind(Target target, InterfaceRef ref) {
        worldBindings().put(target, ref);
        save();
    }

    public static void unbind(Target target) {
        worldBindings().remove(target);
        save();
    }

    // ---- denied auto-bind guesses ----

    private static String denyKey(InterfaceRef ref, Target t) {
        return ref.x + "," + ref.y + "," + ref.z + "," + ref.dim + "," + ref.side + "|" + t.machine + "|" + t.circuit;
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
        for (PendingPattern p : pending) if (!p.machine.isEmpty()) set.add(p.target());
        set.addAll(worldBindings().keySet());
        return new ArrayList<>(set);
    }

    // ---- persistence ----

    public static void save() {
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
            for (Map.Entry<String, Map<Target, InterfaceRef>> w : bindings.entrySet()) {
                NBTTagCompound wt = new NBTTagCompound();
                wt.setString("world", w.getKey());
                NBTTagList list = new NBTTagList();
                for (Map.Entry<Target, InterfaceRef> b : w.getValue()
                    .entrySet()) {
                    NBTTagCompound bt = b.getValue()
                        .writeNBT();
                    bt.setString("machine", b.getKey().machine);
                    bt.setInteger("circuit", b.getKey().circuit);
                    list.appendTag(bt);
                }
                wt.setTag("bindings", list);
                worlds.appendTag(wt);
            }
            root.setTag("worlds", worlds);

            NBTTagList pend = new NBTTagList();
            for (PendingPattern p : pending) {
                NBTTagCompound pt = new NBTTagCompound();
                pt.setTag("pattern", p.patternTag);
                pt.setString("machine", p.machine);
                pt.setInteger("circuit", p.circuit);
                pt.setString("label", p.label);
                pt.setString("outputKey", p.outputKey);
                pend.appendTag(pt);
            }
            root.setTag("pending", pend);
            root.setTag("known", KnownPatterns.writeNBT());
            NBTTagCompound den = new NBTTagCompound();
            for (Map.Entry<String, java.util.Set<String>> w : denied.entrySet()) {
                NBTTagList l = new NBTTagList();
                for (String k : w.getValue()) l.appendTag(new net.minecraft.nbt.NBTTagString(k));
                den.setTag(w.getKey(), l);
            }
            root.setTag("denied", den);

            File tmp = new File(file.getPath() + ".tmp");
            CompressedStreamTools.write(root, tmp);
            if (file.exists() && !file.delete()) NHFastEncoder.LOG.warn("Could not replace {}", file);
            if (!tmp.renameTo(file)) NHFastEncoder.LOG.warn("Could not save {}", file);
        } catch (Exception e) {
            NHFastEncoder.LOG.error("Failed to save NHFastEncoder data", e);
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
                Map<Target, InterfaceRef> map = new LinkedHashMap<>();
                NBTTagList list = wt.getTagList("bindings", 10);
                for (int j = 0; j < list.tagCount(); j++) {
                    NBTTagCompound bt = list.getCompoundTagAt(j);
                    // Bindings from before circuits were tracked have no "circuit" and load as circuit 0.
                    map.put(new Target(bt.getString("machine"), bt.getInteger("circuit")), InterfaceRef.readNBT(bt));
                }
                bindings.put(wt.getString("world"), map);
            }

            KnownPatterns.readNBT(root.getCompoundTag("known"));
            NBTTagCompound den = root.getCompoundTag("denied");
            for (Object o : den.func_150296_c()) {
                NBTTagList l = den.getTagList((String) o, 8);
                java.util.Set<String> s = new java.util.HashSet<>();
                for (int i = 0; i < l.tagCount(); i++) s.add(l.getStringTagAt(i));
                denied.put((String) o, s);
            }

            NBTTagList pend = root.getTagList("pending", 10);
            for (int i = 0; i < pend.tagCount(); i++) {
                NBTTagCompound pt = pend.getCompoundTagAt(i);
                pending.add(
                    new PendingPattern(
                        pt.getCompoundTag("pattern"),
                        pt.getString("machine"),
                        pt.getInteger("circuit"),
                        pt.getString("label"),
                        pt.getString("outputKey")));
            }
        } catch (Exception e) {
            NHFastEncoder.LOG.error("Failed to load NHFastEncoder data", e);
        }
    }
}
