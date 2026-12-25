package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import appeng.api.stacks.AEItemKey;
import dev.emi.emi.api.recipe.EmiRecipe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * GTMThings' Virtual Item Provider: an item that stands for a programmed circuit (or a mold). A programmable machine
 * that is handed one puts what it stands for in its circuit slot, so patterns that contain it can share one machine
 * whatever circuit they need. Used for machines bound as {@link Target#all()}.
 */
public final class SetupItems {

    private static final ResourceLocation PROVIDER = new ResourceLocation("gtmthings", "virtual_item_provider");
    private static final ResourceLocation CIRCUIT = new ResourceLocation("gtceu", "programmed_circuit");

    private SetupItems() {}

    private static Item item(ResourceLocation id) {
        Item i = ForgeRegistries.ITEMS.getValue(id);
        return i == null || i == Items.AIR ? null : i;
    }

    /** Whether the game has the item at all. */
    public static boolean available() {
        return item(PROVIDER) != null;
    }

    public static ItemStack circuit(int number) {
        Item i = item(CIRCUIT);
        if (i == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(i);
        s.getOrCreateTag()
            .putInt("Configuration", number);
        return s;
    }

    /**
     * The item standing for this one, or for an empty slot. The same as GregTech Odyssey's Ctrl+click makes and its
     * Virtual Item Supply Machine supplies; "marked" is what tells the network it is one of those.
     */
    private static AEItemKey standIn(ItemStack content) {
        ItemStack s = new ItemStack(item(PROVIDER));
        CompoundTag tag = s.getOrCreateTag();
        ResourceLocation id = content.isEmpty() ? null : ForgeRegistries.ITEMS.getKey(content.getItem());
        if (id == null) tag.putString("n", "air");
        else {
            tag.putString("m", id.getNamespace());
            tag.putString("n", id.getPath());
            if (content.getTag() != null) tag.put(
                "t",
                content.getTag()
                    .copy());
        }
        tag.putBoolean("marked", true);
        return AEItemKey.of(s);
    }

    /**
     * What sets the machine up for this recipe, with a name for each. A recipe that needs nothing gets the empty one,
     * which clears whatever circuit the last recipe left behind.
     */
    public static Map<AEItemKey, String> of(QueuedRecipe r) {
        EmiRecipe recipe = RecipeCapture.find(r);
        List<ItemStack> contents = recipe == null ? saved(r) : RecipeCapture.setupStacks(recipe);
        Map<AEItemKey, String> out = new LinkedHashMap<>();
        for (ItemStack s : contents) out.put(standIn(s), name(s));
        if (out.isEmpty()) out.put(standIn(ItemStack.EMPTY), "empty (no circuit)");
        return out;
    }

    /** From what the queue remembers, for recipes EMI doesn't know any more. */
    private static List<ItemStack> saved(QueuedRecipe r) {
        List<ItemStack> out = new ArrayList<>();
        if (r.circuit > 0) out.add(circuit(r.circuit));
        for (Item i : Molds.items(r.mold)) out.add(new ItemStack(i));
        out.removeIf(ItemStack::isEmpty);
        return out;
    }

    private static String name(ItemStack s) {
        if (CIRCUIT.equals(ForgeRegistries.ITEMS.getKey(s.getItem()))) return "circuit " + (s.getTag() == null ? 0
            : s.getTag()
                .getInt("Configuration"));
        return Keys.plain(
            s.getHoverName()
                .getString());
    }
}
