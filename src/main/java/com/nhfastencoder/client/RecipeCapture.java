package com.nhfastencoder.client;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import com.nhfastencoder.NHFastEncoder;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiResolutionRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.bom.BoM;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.registries.ForgeRegistries;

/** Turns an EMI recipe into a {@link QueuedRecipe}. */
public final class RecipeCapture {

    private static final ResourceLocation CIRCUIT = new ResourceLocation("gtceu", "programmed_circuit");
    private static Method gtoConvert;
    private static boolean gtoLooked;

    private RecipeCapture() {}

    /** Returns null if the recipe makes nothing AE2 can store. */
    public static QueuedRecipe capture(EmiRecipe recipe) {
        if (recipe == null || recipe instanceof EmiResolutionRecipe) return null;
        QueuedRecipe q = new QueuedRecipe();
        // GregTech's recipes only fill in their catalysts and outputs once the inputs were asked for.
        List<EmiIngredient> inputs = recipe.getInputs();
        if (recipe.getId() != null) q.recipeId = recipe.getId()
            .toString();
        q.handlerName = recipe.getCategory()
            .getId()
            .toString();
        q.recipeName = Keys.plain(
            recipe.getCategory()
                .getName()
                .getString());
        q.machine = ModData.defaultMachine(q.handlerName, q.recipeName);
        q.kind = kind(recipe);

        TreeSet<String> molds = new TreeSet<>();
        for (EmiIngredient i : inputs) {
            if (staysInMachine(i)) {
                setup(q, i, molds);
                continue;
            }
            List<GenericStack> c = candidates(i);
            if (!c.isEmpty()) q.inputs.add(c.get(0));
        }
        for (EmiIngredient i : recipe.getCatalysts()) setup(q, i, molds);
        q.mold = q.crafting() ? "" : Molds.join(molds);
        for (EmiStack s : recipe.getOutputs()) {
            GenericStack g = convert(s, s.getAmount());
            if (g != null) q.addOutput(g, s.getChance());
        }
        return q.outputs.isEmpty() ? null : q;
    }

    private static QueuedRecipe.Kind kind(EmiRecipe recipe) {
        Recipe<?> r = backing(recipe);
        if (r == null) return QueuedRecipe.Kind.PROCESSING;
        if (r.getType() == RecipeType.CRAFTING) return QueuedRecipe.Kind.CRAFTING;
        if (r.getType() == RecipeType.STONECUTTING) return QueuedRecipe.Kind.STONECUTTING;
        if (r.getType() == RecipeType.SMITHING) return QueuedRecipe.Kind.SMITHING;
        return QueuedRecipe.Kind.PROCESSING;
    }

    public static Recipe<?> backing(EmiRecipe recipe) {
        try {
            return recipe == null || recipe.getId() == null ? null : recipe.getBackingRecipe();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The recipe as EMI has it now, or null if it is gone. */
    public static EmiRecipe find(QueuedRecipe q) {
        ResourceLocation id = q.recipeId.isEmpty() ? null : ResourceLocation.tryParse(q.recipeId);
        return id == null ? null
            : EmiApi.getRecipeManager()
                .getRecipe(id);
    }

    // ---------------------------------------------------------------- what stays in the machine

    static boolean staysInMachine(EmiIngredient i) {
        return !i.isEmpty() && (i.getChance() <= 0 || circuit(i) >= 0);
    }

    /** The circuit and molds of a recipe, as items. */
    static List<ItemStack> setupStacks(EmiRecipe recipe) {
        List<ItemStack> out = new ArrayList<>();
        List<EmiIngredient> all = new ArrayList<>();
        for (EmiIngredient i : recipe.getInputs()) if (staysInMachine(i)) all.add(i);
        all.addAll(recipe.getCatalysts());
        for (EmiIngredient i : all) {
            if (i.isEmpty() || !(i.getEmiStacks()
                .get(0)
                .getKey() instanceof Item item)) continue;
            int c = circuit(i);
            ItemStack s = c >= 0 ? SetupItems.circuit(c) : new ItemStack(item);
            CompoundTag nbt = i.getEmiStacks()
                .get(0)
                .getNbt();
            if (c < 0 && nbt != null) s.setTag(nbt.copy());
            out.add(s);
        }
        return out;
    }

    /** Notes a circuit or mold the machine has to be set up with. */
    private static void setup(QueuedRecipe q, EmiIngredient i, TreeSet<String> molds) {
        if (i.isEmpty()) return;
        int c = circuit(i);
        if (c >= 0) {
            q.circuit = c;
            return;
        }
        if (i.getEmiStacks()
            .get(0)
            .getKey() instanceof Item item) molds.add(Molds.key(item));
    }

    /** The number on a programmed circuit, or -1 if this isn't one. */
    private static int circuit(EmiIngredient i) {
        for (EmiStack s : i.getEmiStacks()) {
            if (!(s.getKey() instanceof Item item) || !CIRCUIT.equals(ForgeRegistries.ITEMS.getKey(item))) continue;
            CompoundTag nbt = s.getNbt();
            return nbt == null ? 0 : nbt.getInt("Configuration");
        }
        return -1;
    }

    // ---------------------------------------------------------------- ingredients

    /** Everything a recipe takes for this ingredient, best choice first as far as EMI and the pack say. */
    public static List<GenericStack> candidates(EmiIngredient i) {
        List<GenericStack> out = new ArrayList<>();
        if (i.isEmpty()) return out;
        List<EmiStack> stacks = i.getEmiStacks();
        if (stacks.size() > 1) {
            GenericStack chosen = chosen(i);
            if (chosen != null) return List.of(chosen);
            // GregTech Odyssey offers only its universal circuits where a recipe takes any circuit of a tier.
            out = packChoice(i);
            if (!out.isEmpty()) return out;
        }
        for (EmiStack s : stacks) {
            GenericStack g = convert(s, i.getAmount());
            if (g != null) out.add(g);
        }
        return out;
    }

    /** The item the player picked for a tag in EMI's recipe tree. */
    private static GenericStack chosen(EmiIngredient i) {
        try {
            return BoM.getRecipe(i) instanceof EmiResolutionRecipe r ? convert(r.stack, i.getAmount()) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<GenericStack> packChoice(EmiIngredient i) {
        List<GenericStack> out = new ArrayList<>();
        if (!gtoLooked) {
            gtoLooked = true;
            try {
                gtoConvert = Class.forName("com.gtocore.integration.emi.GTEmiEncodingHelper")
                    .getMethod("intoGenericStack", EmiIngredient.class);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
        }
        if (gtoConvert == null) return out;
        try {
            for (Object o : (List<?>) gtoConvert.invoke(null, i)) {
                if (o instanceof GenericStack g && g.what() != null && g.amount() > 0) out.add(g);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            NHFastEncoder.LOG.warn("The pack's ingredient conversion failed; not using it", e);
            gtoConvert = null;
            out.clear();
        }
        return out;
    }

    private static GenericStack convert(EmiStack s, long amount) {
        if (s.isEmpty()) return null;
        amount = Math.max(1, amount);
        if (s.getKey() instanceof Item item) {
            ItemStack stack = new ItemStack(item);
            if (s.getNbt() != null) stack.setTag(
                s.getNbt()
                    .copy());
            AEItemKey k = AEItemKey.of(stack);
            return k == null ? null : new GenericStack(k, amount);
        }
        if (s.getKey() instanceof Fluid f) return new GenericStack(AEFluidKey.of(f, s.getNbt()), amount);
        return null;
    }
}
