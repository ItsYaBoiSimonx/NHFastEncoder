package com.nhfastencoder.client;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;

import codechicken.nei.recipe.StackInfo;

/**
 * Turns the recipe queue and the player's machine names into text that can be pasted to someone else, and back. Items
 * and fluids are written by name, because their numbers differ between worlds. Interfaces are left out: they only mean
 * something in one world, and would give away where a base is.
 */
public final class Share {

    private static final String PREFIX = "NHFE1:";
    private static final Pattern TEXT = Pattern.compile("NHFE(\\d+):([A-Za-z0-9+/=\\s]+)");
    /** Limits for pasted text, so a broken or hostile one can't fill the memory. */
    private static final int MAX_TEXT = 4_000_000, MAX_NBT_BITS = 64 * 1024 * 1024 * 8, MAX_RECIPES = 5000,
        MAX_STACKS = 256;

    public static final class Result {

        public final List<QueuedRecipe> recipes = new ArrayList<>();
        /** Recipe types whose machine name was taken over. */
        public int names;
        public int added, alreadyQueued, unknownItems;
        NBTTagCompound namesTag = new NBTTagCompound();
        /** What went wrong, or null. */
        public String error;

        /** What happened, short enough for a title bar. */
        public String summary() {
            if (error != null) return error;
            List<String> l = new ArrayList<>();
            l.add("Added " + Ui.plural(added, "recipe"));
            if (alreadyQueued > 0) l.add(alreadyQueued + " already queued");
            if (unknownItems > 0) l.add(unknownItems + " with items you don't have");
            if (names > 0) l.add(Ui.plural(names, "machine name"));
            return String.join(", ", l);
        }
    }

    private Share() {}

    // ---------------------------------------------------------------- writing

    /** The queue and machine names as text; null if that failed. */
    public static String write(List<QueuedRecipe> recipes, Map<String, String> machineByHandler) {
        try {
            NBTTagCompound root = new NBTTagCompound();
            NBTTagList q = new NBTTagList();
            for (QueuedRecipe r : recipes) {
                NBTTagCompound t = writeRecipe(r);
                if (t != null) q.appendTag(t);
            }
            root.setTag("queue", q);
            NBTTagCompound names = new NBTTagCompound();
            for (Map.Entry<String, String> e : machineByHandler.entrySet()) names.setString(e.getKey(), e.getValue());
            root.setTag("names", names);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            CompressedStreamTools.writeCompressed(root, out);
            return PREFIX + Base64.getEncoder()
                .encodeToString(out.toByteArray());
        } catch (Exception e) {
            com.nhfastencoder.NHFastEncoder.LOG.error("Could not export the queue", e);
            return null;
        }
    }

    private static NBTTagCompound writeRecipe(QueuedRecipe r) {
        NBTTagCompound tag = new NBTTagCompound();
        r.writeSettings(tag);
        NBTTagList in = new NBTTagList(), out = new NBTTagList();
        for (int i = 0; i < r.inputs.size(); i++) {
            NBTTagCompound t = writeStack(r.inputs.get(i), r.inputAmounts.get(i));
            if (t == null) return null;
            t.setInteger("slot", r.inputSlots.get(i));
            in.appendTag(t);
        }
        for (int i = 0; i < r.outputs.size(); i++) {
            NBTTagCompound t = writeStack(r.outputs.get(i), r.outputAmounts.get(i));
            if (t == null) return null;
            t.setInteger("chance", r.outputChances.get(i));
            t.setBoolean("on", r.outputEnabled.get(i));
            out.appendTag(t);
        }
        tag.setTag("in", in);
        tag.setTag("out", out);
        return tag;
    }

    /** NEI's portable form (registry name, or fluid name), which is also what its bookmarks are saved as. */
    private static NBTTagCompound writeStack(ItemStack s, long amount) {
        NBTTagCompound t = StackInfo.itemStackToNBT(s, false);
        if (t != null) t.setLong("BPAmount", amount);
        return t;
    }

    // ---------------------------------------------------------------- reading

    /** Reads exported text without changing anything yet. The text may have other words around it. */
    public static Result read(String text) {
        Result res = new Result();
        Matcher m = TEXT.matcher(text == null || text.length() > MAX_TEXT ? "" : text);
        if (!m.find()) {
            res.error = "Copy an NHFastEncoder export first";
            return res;
        }
        if (!m.group(1)
            .equals("1")) {
            res.error = "Made by a newer NHFastEncoder";
            return res;
        }
        NBTTagCompound root;
        try {
            byte[] raw = Base64.getDecoder()
                .decode(
                    m.group(2)
                        .replaceAll("\\s", ""));
            root = CompressedStreamTools.func_152457_a(raw, new NBTSizeTracker(MAX_NBT_BITS));
        } catch (Throwable e) {
            res.error = "That export is damaged or cut off";
            return res;
        }
        NBTTagList q = root.getTagList("queue", 10);
        for (int i = 0; i < Math.min(q.tagCount(), MAX_RECIPES); i++) {
            QueuedRecipe r = null;
            try {
                r = readRecipe(q.getCompoundTagAt(i));
            } catch (Throwable ignored) {}
            if (r == null) res.unknownItems++;
            else res.recipes.add(r);
        }
        res.namesTag = root.getCompoundTag("names");
        return res;
    }

    /** Null if one of its items doesn't exist here, or it makes no sense. */
    private static QueuedRecipe readRecipe(NBTTagCompound tag) {
        QueuedRecipe r = new QueuedRecipe();
        r.readSettings(tag);
        r.machine = clean(r.machine);
        NBTTagList in = tag.getTagList("in", 10), out = tag.getTagList("out", 10);
        if (in.tagCount() == 0 || out.tagCount() == 0 || in.tagCount() > MAX_STACKS || out.tagCount() > MAX_STACKS)
            return null;
        for (int i = 0; i < in.tagCount(); i++) {
            NBTTagCompound t = in.getCompoundTagAt(i);
            ItemStack s = readStack(t);
            int slot = t.getInteger("slot");
            if (s == null || r.crafting && (slot < 0 || slot > 8)) return null;
            r.addInput(s, amount(t), slot);
        }
        for (int i = 0; i < out.tagCount(); i++) {
            NBTTagCompound t = out.getCompoundTagAt(i);
            ItemStack s = readStack(t);
            if (s == null) return null;
            r.addOutput(s, amount(t), t.getInteger("chance"));
            r.outputEnabled.set(i, t.getBoolean("on"));
        }
        r.multiplier = Multiplier.clamp(r.multiplier, r);
        return r;
    }

    private static long amount(NBTTagCompound t) {
        return Math.max(1, Math.min(Integer.MAX_VALUE, t.getLong("BPAmount")));
    }

    private static ItemStack readStack(NBTTagCompound t) {
        ItemStack s = StackInfo.loadFromNBT(t, amount(t));
        return s == null || s.getItem() == null ? null : s;
    }

    private static String clean(String name) {
        String s = EnumChatFormatting.getTextWithoutFormattingCodes(name)
            .trim();
        return s.length() > 48 ? s.substring(0, 48) : s;
    }

    /**
     * Reads the text and adds what's in it to the queue. Machine names are only taken for recipe types the player
     * hasn't named; where they have, imported recipes get the player's own name, since that is what is bound.
     */
    public static Result importText(String text) {
        Result res = read(text);
        if (res.error != null) return res;
        for (Object k : res.namesTag.func_150296_c()) {
            String handler = (String) k, name = clean(res.namesTag.getString(handler));
            if (name.isEmpty() || ModData.machineByHandler.containsKey(handler)) continue;
            ModData.nameMachine(handler, name);
            res.names++;
        }
        for (QueuedRecipe r : res.recipes) {
            String mine = ModData.machineByHandler.get(r.handlerName);
            if (mine != null) r.machine = mine;
        }
        res.added = ModData.addAll(res.recipes);
        res.alreadyQueued = res.recipes.size() - res.added;
        ModData.save();
        return res;
    }
}
