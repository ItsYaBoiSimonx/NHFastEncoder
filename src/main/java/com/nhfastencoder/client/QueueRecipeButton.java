package com.nhfastencoder.client;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;

import codechicken.nei.NEICPH;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiRecipeButton;
import codechicken.nei.recipe.RecipeHandlerRef;

/** The small button NHFastEncoder adds beside every recipe in NEI, to queue it without bookmarking it first. */
public class QueueRecipeButton extends GuiRecipeButton {

    private static final int ID = 0x5BB0;

    private QueuedRecipe recipe;
    private String identity;
    private boolean read;

    public QueueRecipeButton(RecipeHandlerRef ref, int x, int y) {
        super(ref, x, y, ID + ref.recipeIndex, "");
    }

    /** Reads the recipe the first time it's needed; most recipes on a page never are. */
    private QueuedRecipe recipe() {
        if (!read) {
            read = true;
            try {
                recipe = RecipeCapture.capture(handlerRef.handler, handlerRef.recipeIndex);
                if (recipe != null) identity = recipe.identity();
            } catch (Throwable t) {
                recipe = null;
            }
        }
        return recipe;
    }

    private boolean queued() {
        return recipe() != null && ModData.isQueued(identity);
    }

    @Override
    protected void drawContent(Minecraft mc, int y, int x, boolean over) {
        enabled = recipe() != null;
        int px = xPosition + 2, py = yPosition + 3;
        if (queued()) Ui.check(px + 1, py, Ui.GREEN);
        else Ui.queue(px, py, !enabled ? 0xFF707070 : over ? 0xFFFFFFA0 : 0xFFE0E0E0);
    }

    @Override
    public void mouseReleased(int mx, int my) {
        QueuedRecipe r = recipe();
        if (r == null) return;
        if (queued()) {
            ModData.unqueue(identity);
            return;
        }
        ModData.addAll(Collections.singletonList(r));
        // The queue remembers its own copy, so read it again if it's queued a second time.
        read = false;
        // Opened from the queue to find something missing: go back there, now that it's found.
        Minecraft mc = Minecraft.getMinecraft();
        if (GuiScreen.isShiftKeyDown() || !(mc.currentScreen instanceof GuiRecipe<?>gui)) return;
        if (gui.getFirstScreenGeneral() instanceof GuiQueueEditor editor) {
            mc.displayGuiScreen(editor);
            NEICPH.sendRequestContainer();
        }
    }

    @Override
    public List<String> handleTooltip(List<String> tip) {
        QueuedRecipe r = recipe();
        if (r == null) {
            tip.add("NHFastEncoder can't read this recipe");
            return tip;
        }
        if (queued()) {
            tip.add("Queued in NHFastEncoder");
            tip.add(EnumChatFormatting.GRAY + "Click to take it out again");
            return tip;
        }
        tip.add("Queue for NHFastEncoder");
        String made = KnownPatterns.alreadyMadeBy(r);
        if (made != null) tip.add(EnumChatFormatting.GRAY + "Would be skipped: " + made);
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen instanceof GuiRecipe<?>gui && gui.getFirstScreenGeneral() instanceof GuiQueueEditor)
            tip.add(EnumChatFormatting.GRAY + "Goes back to the queue. Hold Shift to stay here");
        return tip;
    }

    @Override
    public Map<String, String> handleHotkeys(int mx, int my, Map<String, String> hotkeys) {
        return hotkeys;
    }

    @Override
    public void lastKeyTyped(char c, int key) {}

    @Override
    public void drawItemOverlay() {}
}
