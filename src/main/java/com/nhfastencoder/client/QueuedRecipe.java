package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import codechicken.nei.recipe.StackInfo;

/**
 * A recipe snapshot taken when it is picked, plus the edits made in the queue editor (multiplier, disabled outputs,
 * machine).
 * <p>
 * Amounts are kept apart from the stacks: GT fluid display items carry their mB amount in NBT rather than in
 * stackSize, so {@link StackInfo#getAmount} / {@link StackInfo#withAmount} are the only reliable way to read and scale
 * them.
 */
public class QueuedRecipe {

    public String handlerName = "";
    public String recipeName = "";
    public boolean crafting;
    public final List<ItemStack> inputs = new ArrayList<>();
    public final List<Long> inputAmounts = new ArrayList<>();
    /** Crafting-grid slot (0-8) of each input; only used for crafting recipes. */
    public final List<Integer> inputSlots = new ArrayList<>();
    public final List<ItemStack> outputs = new ArrayList<>();
    public final List<Long> outputAmounts = new ArrayList<>();
    /** Chance of each output, in NEI units (10000 = 100%). */
    public final List<Integer> outputChances = new ArrayList<>();
    public final List<Boolean> outputEnabled = new ArrayList<>();
    public int multiplier = 1;
    public String machine = "";
    /**
     * Programmed circuit the recipe needs (0 when it has none). Used to pick the interface; never put in the pattern.
     */
    public int circuit;
    /** Mold, extruder shape etc. the recipe needs but doesn't use up; see {@link Molds}. Picks the interface too. */
    public String mold = "";
    /** Set in the editor to encode this recipe even though the system can already craft its output. */
    public boolean forceEncode;

    public void addInput(ItemStack s, long amount, int slot) {
        inputs.add(s);
        inputAmounts.add(amount);
        inputSlots.add(slot);
    }

    public void addOutput(ItemStack s, long amount, int chance) {
        outputs.add(s);
        outputAmounts.add(amount);
        outputChances.add(chance);
        outputEnabled.add(true);
    }

    public Target target() {
        return new Target(machine, circuit, mold);
    }

    public int enabledOutputCount() {
        int n = 0;
        for (Boolean b : outputEnabled) if (b) n++;
        return n;
    }

    public long effectiveMultiplier() {
        return crafting ? 1 : multiplier;
    }

    /** The stack to put into the pattern grid, with the multiplier applied. */
    public static ItemStack scaled(ItemStack s, long amount) {
        ItemStack r = StackInfo.withAmount(s, Math.min(amount, Integer.MAX_VALUE));
        return r != null ? r : s.copy();
    }

    public ItemStack displayStack() {
        for (int i = 0; i < outputs.size(); i++) if (outputEnabled.get(i)) return outputs.get(i);
        return outputs.isEmpty() ? null : outputs.get(0);
    }

    /** Keys (see {@link KnownPatterns#key}) of the outputs that go into the pattern. */
    public List<String> enabledOutputKeys() {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < outputs.size(); i++) {
            if (outputEnabled.get(i)) keys.add(KnownPatterns.key(outputs.get(i)));
        }
        return keys;
    }

    /** Identity used to avoid queueing the same recipe twice. Ignores edits. */
    public String identity() {
        return "c" + circuit + "|m" + mold + "|" + contents();
    }

    /** The recipe type, inputs and outputs, without the circuit and mold. */
    public String contents() {
        StringBuilder sb = new StringBuilder(handlerName).append('|');
        for (int i = 0; i < inputs.size(); i++) appendStack(sb, inputs.get(i), inputAmounts.get(i));
        sb.append("->");
        for (int i = 0; i < outputs.size(); i++) appendStack(sb, outputs.get(i), outputAmounts.get(i));
        return sb.toString();
    }

    private static void appendStack(StringBuilder sb, ItemStack s, long amount) {
        // The same fluid can be shown by GregTech's or NEI's display item.
        if (StackInfo.isFluidDisplayItem(s)) {
            sb.append(KnownPatterns.key(s))
                .append('x')
                .append(amount)
                .append(',');
            return;
        }
        sb.append(Item.getIdFromItem(s.getItem()))
            .append(':')
            .append(s.getItemDamage())
            .append('x')
            .append(amount);
        if (s.hasTagCompound()) sb.append('#')
            .append(
                s.getTagCompound()
                    .hashCode());
        sb.append(',');
    }

    private static NBTTagCompound writeStack(ItemStack s, long amount) {
        NBTTagCompound tag = s.writeToNBT(new NBTTagCompound());
        tag.setLong("BPAmount", amount);
        return tag;
    }

    public NBTTagCompound writeNBT() {
        NBTTagCompound tag = new NBTTagCompound();
        writeSettings(tag);
        NBTTagList in = new NBTTagList();
        for (int i = 0; i < inputs.size(); i++) {
            NBTTagCompound t = writeStack(inputs.get(i), inputAmounts.get(i));
            t.setInteger("slot", inputSlots.get(i));
            in.appendTag(t);
        }
        tag.setTag("in", in);
        NBTTagList out = new NBTTagList();
        for (int i = 0; i < outputs.size(); i++) {
            NBTTagCompound t = writeStack(outputs.get(i), outputAmounts.get(i));
            t.setInteger("chance", outputChances.get(i));
            t.setBoolean("on", outputEnabled.get(i));
            out.appendTag(t);
        }
        tag.setTag("out", out);
        return tag;
    }

    /** Writes everything but the inputs and outputs. */
    void writeSettings(NBTTagCompound tag) {
        tag.setString("handler", handlerName);
        tag.setString("name", recipeName);
        tag.setBoolean("crafting", crafting);
        tag.setInteger("mult", multiplier);
        tag.setString("machine", machine);
        tag.setInteger("circuit", circuit);
        tag.setString("mold", mold);
        tag.setBoolean("force", forceEncode);
    }

    void readSettings(NBTTagCompound tag) {
        handlerName = tag.getString("handler");
        recipeName = tag.getString("name");
        crafting = tag.getBoolean("crafting");
        multiplier = Math.max(1, tag.getInteger("mult"));
        machine = tag.getString("machine");
        circuit = tag.getInteger("circuit");
        mold = tag.getString("mold");
        forceEncode = tag.getBoolean("force");
    }

    /** Returns null if an item in the recipe no longer exists (e.g. a mod was removed). */
    public static QueuedRecipe readNBT(NBTTagCompound tag) {
        QueuedRecipe r = new QueuedRecipe();
        r.readSettings(tag);
        NBTTagList in = tag.getTagList("in", 10);
        for (int i = 0; i < in.tagCount(); i++) {
            NBTTagCompound t = in.getCompoundTagAt(i);
            ItemStack s = ItemStack.loadItemStackFromNBT(t);
            if (s == null) return null;
            r.addInput(s, t.getLong("BPAmount"), t.getInteger("slot"));
        }
        NBTTagList out = tag.getTagList("out", 10);
        for (int i = 0; i < out.tagCount(); i++) {
            NBTTagCompound t = out.getCompoundTagAt(i);
            ItemStack s = ItemStack.loadItemStackFromNBT(t);
            if (s == null) return null;
            r.addOutput(s, t.getLong("BPAmount"), t.getInteger("chance"));
            r.outputEnabled.set(r.outputEnabled.size() - 1, t.getBoolean("on"));
        }
        return r.outputs.isEmpty() ? null : r;
    }
}
