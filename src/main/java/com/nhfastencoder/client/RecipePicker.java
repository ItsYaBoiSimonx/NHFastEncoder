package com.nhfastencoder.client;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.nhfastencoder.NHFastEncoder;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiResolutionRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.bom.BoM;
import dev.emi.emi.bom.MaterialNode;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiFavorites;
import dev.emi.emi.screen.BoMScreen;
import dev.emi.emi.screen.RecipeScreen;
import dev.emi.emi.screen.WidgetGroup;
import net.minecraft.client.gui.screens.Screen;

/** Finds the recipes the pick key means: under the mouse, all favourites, or everything in EMI's recipe tree. */
public final class RecipePicker {

    public static final class Result {

        public final List<QueuedRecipe> recipes = new ArrayList<>();
        /** Favourites without a recipe, or with one a pattern can't hold. */
        public int unusable;
        /** False if the mouse wasn't over anything to pick. */
        public boolean found;
    }

    private static Field currentPage;
    private static boolean looked;

    private RecipePicker() {}

    public static Result pick(Screen screen, double mx, double my, boolean all) {
        Result res = new Result();
        if (screen instanceof BoMScreen) {
            res.found = true;
            Map<EmiRecipe, Boolean> seen = new IdentityHashMap<>();
            if (BoM.tree != null) tree(BoM.tree.goal, seen, res);
        } else if (all) {
            res.found = true;
            for (EmiFavorite f : EmiFavorites.favorites) {
                if (f.getRecipe() != null) add(res, f.getRecipe());
                else res.unusable++;
            }
        } else {
            EmiRecipe r = screen instanceof RecipeScreen s ? shown(s, mx, my) : null;
            if (r == null) {
                EmiIngredient stack = EmiApi.getHoveredStack((int) mx, (int) my, true)
                    .getStack();
                if (stack.isEmpty()) return res;
                r = EmiApi.getRecipeContext(stack);
                // Not a favourite made from a recipe, but EMI may have a default recipe for it.
                if (r == null) r = BoM.getRecipe(stack);
                res.found = true;
            }
            res.found = true;
            if (r == null) res.unusable++;
            else add(res, r);
        }
        return res;
    }

    private static void add(Result res, EmiRecipe r) {
        try {
            QueuedRecipe q = RecipeCapture.capture(r);
            if (q != null) res.recipes.add(q);
            else res.unusable++;
        } catch (RuntimeException e) {
            NHFastEncoder.LOG.error("Couldn't read recipe {}", r.getId(), e);
            res.unusable++;
        }
    }

    /** Every recipe in the tree, ingredients after what they make. */
    private static void tree(MaterialNode node, Map<EmiRecipe, Boolean> seen, Result res) {
        if (node == null) return;
        if (node.recipe != null && !(node.recipe instanceof EmiResolutionRecipe) && seen.put(node.recipe, true) == null)
            add(res, node.recipe);
        if (node.children != null) for (Object c : node.children) tree((MaterialNode) c, seen, res);
    }

    /** The recipe under the mouse in EMI's recipe screen. */
    private static EmiRecipe shown(RecipeScreen s, double mx, double my) {
        if (!looked) {
            looked = true;
            try {
                currentPage = RecipeScreen.class.getDeclaredField("currentPage");
                currentPage.setAccessible(true);
            } catch (NoSuchFieldException | RuntimeException e) {
                NHFastEncoder.LOG.warn("EMI's recipe screen changed; only favourites can be picked", e);
            }
        }
        if (currentPage == null) return null;
        try {
            for (Object o : (List<?>) currentPage.get(s)) {
                if (o instanceof WidgetGroup g && g.recipe != null
                    && Ui.in((int) mx, (int) my, g.x - 4, g.y - 4, g.width + 8, g.height + 8)) return g.recipe;
            }
        } catch (IllegalAccessException ignored) {}
        return null;
    }
}
