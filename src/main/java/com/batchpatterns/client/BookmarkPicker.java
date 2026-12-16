package com.batchpatterns.client;

import java.awt.Point;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.BookmarkPanel;
import codechicken.nei.ItemPanels;
import codechicken.nei.bookmark.BookmarkGrid;
import codechicken.nei.bookmark.BookmarkItem;
import codechicken.nei.bookmark.BookmarksGridSlot;
import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.recipe.RecipeHandlerRef;

/**
 * Reads recipes out of NEI's bookmark panel. Hovering a bookmark in a group picks the whole group; hovering one in the
 * ungrouped area picks just that recipe; "all" picks every bookmarked recipe on the current bookmark page set.
 */
public final class BookmarkPicker {

    public static class Result {

        public final List<QueuedRecipe> recipes = new ArrayList<>();
        public int unresolved;
        public boolean hoveredSomething;
    }

    private BookmarkPicker() {}

    public static Result pick(boolean all) {
        Result result = new Result();
        BookmarkPanel panel = ItemPanels.bookmarkPanel;
        BookmarkGrid grid = panel.getGrid();
        if (grid == null) return result;

        Integer group = null;
        RecipeId single = null;

        if (!all) {
            Point m = GuiDraw.getMousePosition();
            BookmarksGridSlot slot = panel.getSlotMouseOver(m.x, m.y);
            if (slot != null && slot.getRecipeId() != null) {
                if (slot.getGroupId() != BookmarkGrid.DEFAULT_GROUP_ID) group = slot.getGroupId();
                else single = slot.getRecipeId();
            } else {
                int hoveredGroup = panel.getHoveredGroupId(true);
                if (hoveredGroup > 0) group = hoveredGroup;
            }
            if (group == null && single == null) return result;
        }
        result.hoveredSomething = true;

        // Each recipe appears once per bookmarked item (results and ingredients); keep the largest multiplier.
        Map<RecipeId, Long> recipes = new LinkedHashMap<>();
        for (int i = 0; i < grid.size(); i++) {
            BookmarkItem item = grid.getBookmarkItem(i);
            if (item == null || item.recipeId == null) continue;
            if (single != null && !single.equals(item.recipeId)) continue;
            if (group != null && item.groupId != group) continue;
            recipes.merge(item.recipeId, Math.max(1L, item.multiplier), Math::max);
        }

        for (Map.Entry<RecipeId, Long> e : recipes.entrySet()) {
            RecipeHandlerRef ref = RecipeHandlerRef.of(e.getKey());
            QueuedRecipe r = ref == null ? null : RecipeCapture.capture(ref.handler, ref.recipeIndex);
            if (r == null) {
                result.unresolved++;
                continue;
            }
            if (!r.crafting) r.multiplier = (int) Math.min(e.getValue(), 1_000_000L);
            result.recipes.add(r);
        }
        return result;
    }
}
