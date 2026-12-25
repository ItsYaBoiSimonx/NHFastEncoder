package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import appeng.api.stacks.GenericStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * A recipe snapshot taken when it is picked, plus the edits made in the queue editor (multiplier, disabled outputs,
 * machine). When it is encoded the recipe is looked up in EMI again, to choose between the items an ingredient accepts.
 */
public class QueuedRecipe {

    public enum Kind {
        PROCESSING,
        CRAFTING,
        STONECUTTING,
        SMITHING
    }

    /** EMI's id of the recipe, "" if it has none. */
    public String recipeId = "";
    /** Id of the EMI category, i.e. the recipe type. */
    public String handlerName = "";
    public String recipeName = "";
    public Kind kind = Kind.PROCESSING;
    /** One stack per ingredient; the first choice where it accepts several. */
    public final List<GenericStack> inputs = new ArrayList<>();
    public final List<GenericStack> outputs = new ArrayList<>();
    /** Chance of each output, 1 = always. */
    public final List<Float> outputChances = new ArrayList<>();
    public final List<Boolean> outputEnabled = new ArrayList<>();
    public int multiplier = 1;
    public String machine = "";
    /** Programmed circuit the recipe needs (0 when it has none). Picks the provider; only put in the pattern as {@link SetupItems}. */
    public int circuit;
    /** Mold, extruder shape etc. the recipe needs but doesn't use up; see {@link Molds}. Picks the provider too. */
    public String mold = "";
    /** Set in the editor to encode this recipe even though the network can already craft its output. */
    public boolean forceEncode;

    public void addOutput(GenericStack s, float chance) {
        outputs.add(s);
        outputChances.add(chance);
        outputEnabled.add(true);
    }

    public boolean crafting() {
        return kind != Kind.PROCESSING;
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
        return crafting() ? 1 : multiplier;
    }

    /** The first output that wasn't dropped. */
    public GenericStack mainOutput() {
        for (int i = 0; i < outputs.size(); i++) if (outputEnabled.get(i)) return outputs.get(i);
        return outputs.isEmpty() ? null : outputs.get(0);
    }

    public String mainKey() {
        GenericStack s = mainOutput();
        return s == null ? "" : Keys.id(s.what());
    }

    /** Identity used to avoid queueing the same recipe twice. Ignores edits. */
    public String identity() {
        if (!recipeId.isEmpty()) return recipeId;
        StringBuilder sb = new StringBuilder(handlerName).append("|c")
            .append(circuit)
            .append("|m")
            .append(mold);
        for (GenericStack s : inputs) sb.append('|')
            .append(Keys.id(s.what()))
            .append('x')
            .append(s.amount());
        sb.append("->");
        for (GenericStack s : outputs) sb.append('|')
            .append(Keys.id(s.what()))
            .append('x')
            .append(s.amount());
        return sb.toString();
    }

    public CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", recipeId);
        tag.putString("handler", handlerName);
        tag.putString("name", recipeName);
        tag.putString("kind", kind.name());
        tag.putInt("mult", multiplier);
        tag.putString("machine", machine);
        tag.putInt("circuit", circuit);
        tag.putString("mold", mold);
        tag.putBoolean("force", forceEncode);
        ListTag in = new ListTag();
        for (GenericStack s : inputs) in.add(GenericStack.writeTag(s));
        tag.put("in", in);
        ListTag out = new ListTag();
        for (int i = 0; i < outputs.size(); i++) {
            CompoundTag t = new CompoundTag();
            t.put("stack", GenericStack.writeTag(outputs.get(i)));
            t.putFloat("chance", outputChances.get(i));
            t.putBoolean("on", outputEnabled.get(i));
            out.add(t);
        }
        tag.put("out", out);
        return tag;
    }

    /** Returns null if an item in the recipe no longer exists (e.g. a mod was removed). */
    public static QueuedRecipe read(CompoundTag tag) {
        QueuedRecipe r = new QueuedRecipe();
        r.recipeId = tag.getString("id");
        r.handlerName = tag.getString("handler");
        r.recipeName = tag.getString("name");
        try {
            r.kind = Kind.valueOf(tag.getString("kind"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        r.multiplier = Math.max(1, tag.getInt("mult"));
        r.machine = tag.getString("machine");
        r.circuit = tag.getInt("circuit");
        r.mold = tag.getString("mold");
        r.forceEncode = tag.getBoolean("force");
        for (Tag t : tag.getList("in", Tag.TAG_COMPOUND)) {
            GenericStack s = GenericStack.readTag((CompoundTag) t);
            if (s == null) return null;
            r.inputs.add(s);
        }
        for (Tag t : tag.getList("out", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            GenericStack s = GenericStack.readTag(c.getCompound("stack"));
            if (s == null) return null;
            r.addOutput(s, c.getFloat("chance"));
            r.outputEnabled.set(r.outputEnabled.size() - 1, c.getBoolean("on"));
        }
        return r.outputs.isEmpty() ? null : r;
    }
}
