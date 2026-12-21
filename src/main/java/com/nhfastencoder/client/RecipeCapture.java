package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import com.github.vfyjxf.nee.processor.IRecipeProcessor;
import com.github.vfyjxf.nee.processor.RecipeProcessor;

import appeng.util.Platform;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.StackInfo;
import codechicken.nei.recipe.TemplateRecipeHandler;

/**
 * Turns an NEI recipe into a {@link QueuedRecipe}. Uses Not Enough Energistics' recipe processors (the same code
 * NEI's "+" button uses in a Pattern Terminal), so GT, Avaritia, Botania etc. behave as they do there.
 */
public final class RecipeCapture {

    private static final String ASSEMBLY_LINE = "gt.recipe.fakeAssemblylineProcess";

    private RecipeCapture() {}

    public static QueuedRecipe capture(IRecipeHandler handler, int recipeIndex) {
        QueuedRecipe r = new QueuedRecipe();
        r.handlerName = GuiRecipeTab.getHandlerInfo(handler)
            .getHandlerName();
        r.recipeName = safeName(handler);

        String ident = handler instanceof TemplateRecipeHandler ? handler.getOverlayIdentifier() : null;
        r.crafting = "crafting".equals(ident) || "crafting2x2".equals(ident);

        if (r.crafting) {
            captureCrafting(r, handler, recipeIndex);
        } else {
            captureProcessing(r, handler, recipeIndex, ident);
        }

        if (r.outputs.isEmpty() || r.inputs.isEmpty()) return null;
        r.machine = ModData.defaultMachine(r.handlerName, r.recipeName);
        return r;
    }

    private static String safeName(IRecipeHandler handler) {
        try {
            String n = handler.getRecipeName();
            return n == null ? "" : n.trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static void captureCrafting(QueuedRecipe r, IRecipeHandler handler, int idx) {
        for (PositionedStack ps : handler.getIngredientStacks(idx)) {
            if (ps == null || ps.items == null || ps.items.length == 0) continue;
            int col = (ps.relx - 25) / 18;
            int row = (ps.rely - 6) / 18;
            r.addInput(choose(ps), 1, col + row * 3);
        }
        PositionedStack res = handler.getResultStack(idx);
        if (res != null && res.item != null) {
            ItemStack out = res.item.copy();
            fixDamage(out);
            r.addOutput(out, Math.max(1, StackInfo.getAmount(out)), PositionedStack.CHANCE_FULL);
        }
    }

    private static void captureProcessing(QueuedRecipe r, IRecipeHandler handler, int idx, String ident) {
        List<PositionedStack> ins = null, outs = null;
        boolean merge = true;
        String key = ident == null ? RecipeProcessor.NULL_IDENTIFIER : ident;

        // Read the circuit and mold from what NEI shows, before NEE sees the recipe: NEE's GregTech processor drops
        // every non-consumed ingredient (stack size 0), so they never reach the loop below.
        List<PositionedStack> shown = ingredients(handler, idx);
        r.circuit = findCircuit(shown);
        // When non-consumed items are kept, the mold is in the pattern and the machine doesn't need its own.
        if (ModConfig.dropNonConsumables) r.mold = Molds.find(shown);

        for (IRecipeProcessor p : RecipeProcessor.recipeProcessors) {
            if (!p.getAllOverlayIdentifier()
                .contains(key)) continue;
            List<PositionedStack> i = p.getRecipeInput(handler, idx, key);
            List<PositionedStack> o = p.getRecipeOutput(handler, idx, key);
            if (!i.isEmpty() && !o.isEmpty()) {
                ins = i;
                outs = o;
                merge = p.mergeStacks(handler, idx, key);
                break;
            }
        }

        if (ins == null) {
            // No NEE processor knows this recipe type: fall back to what NEI shows.
            ins = new ArrayList<>(handler.getIngredientStacks(idx));
            outs = new ArrayList<>();
            PositionedStack res = handler.getResultStack(idx);
            if (res != null) outs.add(res);
            else outs.addAll(handler.getOtherStacks(idx));
        }
        merge &= !ASSEMBLY_LINE.equals(key);

        for (PositionedStack ps : ins) {
            if (ps == null || ps.items == null || ps.items.length == 0) continue;
            ItemStack s = choose(ps);
            if (isCircuit(s)) {
                // Never put in the pattern; findCircuit already took its number.
                continue;
            }
            long amount = StackInfo.getAmount(ps.item != null ? ps.item : s);
            if (amount <= 0) {
                if (ModConfig.dropNonConsumables) continue;
                amount = 1;
            }
            if (merge && mergeInto(r, s, amount)) continue;
            r.addInput(s, amount, r.inputs.size());
        }

        for (PositionedStack ps : outs) {
            if (ps == null || ps.item == null) continue;
            ItemStack s = ps.item.copy();
            fixDamage(s);
            r.addOutput(s, Math.max(1, StackInfo.getAmount(s)), ps.getChance());
        }
    }

    /** Picks which variant of an ingredient to use, the same way Not Enough Energistics does. */
    private static ItemStack choose(PositionedStack ps) {
        List<ItemStack> perms = ps.getFilteredPermutations();
        ItemStack chosen = (perms.isEmpty() ? ps.items[0] : perms.get(0)).copy();
        for (ItemStack s : ps.items) {
            if (Platform.isRecipePrioritized(s)) {
                chosen = s.copy();
                break;
            }
        }
        fixDamage(chosen);
        return chosen;
    }

    private static void fixDamage(ItemStack s) {
        if (s.getItemDamage() == OreDictionary.WILDCARD_VALUE) s.setItemDamage(0);
    }

    private static boolean mergeInto(QueuedRecipe r, ItemStack s, long amount) {
        for (int i = 0; i < r.inputs.size(); i++) {
            if (StackInfo.equalItemAndNBT(r.inputs.get(i), s, true)) {
                r.inputAmounts.set(i, r.inputAmounts.get(i) + amount);
                return true;
            }
        }
        return false;
    }

    private static List<PositionedStack> ingredients(IRecipeHandler handler, int idx) {
        try {
            List<PositionedStack> l = handler.getIngredientStacks(idx);
            return l == null ? new ArrayList<>() : l;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** The programmed circuit number NEI shows for this recipe, or 0 if it has none. */
    private static int findCircuit(List<PositionedStack> stacks) {
        for (PositionedStack ps : stacks) {
            if (ps == null) continue;
            if (isCircuit(ps.item)) return ps.item.getItemDamage();
            if (ps.items != null) for (ItemStack s : ps.items) if (isCircuit(s)) return s.getItemDamage();
        }
        return 0;
    }

    /** GT programmed circuits never go into patterns; they sit in the machine's input bus. */
    public static boolean isCircuit(ItemStack s) {
        if (s == null || s.getItem() == null) return false;
        Object name = Item.itemRegistry.getNameForObject(s.getItem());
        return name != null && name.toString()
            .endsWith("integrated_circuit");
    }
}
