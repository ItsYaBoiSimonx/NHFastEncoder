package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import com.github.vfyjxf.nee.network.NEENetworkHandler;
import com.github.vfyjxf.nee.network.packet.PacketNEIPatternRecipe;
import com.github.vfyjxf.nee.utils.ItemUtils;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;

/**
 * Works through the queue while a Pattern Terminal is open. For each recipe it sends Not Enough Energistics' "fill the
 * grid" packet followed straight away by AE2's "encode and move to inventory" action. The server handles a player's
 * packets one after another in the order they were sent, so the encode always sees the grid it was meant for, and
 * several recipes can be on their way at once. Each pattern that comes back is matched to its recipe by reading the
 * pattern's outputs (crafting: inputs), so it remembers the right machine.
 */
public final class EncodeRunner {

    private static final class InFlight {

        final QueuedRecipe recipe;
        final List<IAEStack<?>> expect;
        final int sentTick;

        InFlight(QueuedRecipe recipe, List<IAEStack<?>> expect, int sentTick) {
            this.recipe = recipe;
            this.expect = expect;
            this.sentTick = sentTick;
        }
    }

    /** One kind of encoded pattern in the inventory and how many of it there are. */
    private static final class Kind {

        final ItemStack stack;
        int count;

        Kind(ItemStack stack, int count) {
            this.stack = stack;
            this.count = count;
        }
    }

    private static boolean running, draining;
    private static String drainReason;
    private static final List<QueuedRecipe> work = new ArrayList<>();
    private static final List<InFlight> inFlight = new ArrayList<>();
    private static List<Kind> seen = new ArrayList<>();
    private static int next, ticks, encoded, skipped, alreadyMade;
    public static String status = "";

    private EncodeRunner() {}

    public static boolean running() {
        return running;
    }

    public static void start() {
        Minecraft mc = Minecraft.getMinecraft();
        if (!(mc.thePlayer.openContainer instanceof ContainerPatternTerm)) {
            Chat.warn("Open a Pattern Terminal first.");
            return;
        }
        if (ModData.queue.isEmpty()) {
            Chat.warn("The queue is empty. Hover a bookmark group and press the Pick key (default Y).");
            return;
        }
        work.clear();
        work.addAll(ModData.queue);
        inFlight.clear();
        seen = patternKinds(mc.thePlayer.inventory);
        next = 0;
        ticks = 0;
        encoded = 0;
        skipped = 0;
        alreadyMade = 0;
        draining = false;
        running = true;
        status = "Encoding...";
    }

    /** Stops sending new recipes; patterns already on their way are still collected before it reports. */
    public static void stop(String reason) {
        if (!running) return;
        if (inFlight.isEmpty()) {
            finish(reason);
        } else {
            draining = true;
            drainReason = reason;
            status = "Stopping...";
        }
    }

    private static void finish(String reason) {
        running = false;
        draining = false;
        ModData.save();
        String summary = "Encoded " + encoded
            + " pattern(s)"
            + (skipped > 0 ? ", skipped " + skipped : "")
            + (alreadyMade > 0 ? ", " + alreadyMade + " already craftable (removed from the queue)" : "")
            + ".";
        if (!inFlight.isEmpty()) {
            summary += " " + inFlight.size() + " more may still arrive without a machine attached.";
            inFlight.clear();
        }
        status = summary;
        if (reason == null) Chat.info(summary + uploadHint());
        else Chat.warn("Stopped: " + reason + " " + summary + uploadHint());
    }

    private static String uploadHint() {
        return encoded > 0 ? " Open an Interface Terminal and click Upload to send them to their machines." : "";
    }

    public static void tick() {
        if (!running) return;
        ticks++;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || !(mc.thePlayer.openContainer instanceof ContainerPatternTerm)) {
            finish("the Pattern Terminal was closed.");
            return;
        }
        ContainerPatternTerm c = (ContainerPatternTerm) mc.thePlayer.openContainer;
        InventoryPlayer inv = mc.thePlayer.inventory;

        collectArrivals(mc, inv);

        if (!inFlight.isEmpty() && ticks - inFlight.get(0).sentTick > ModConfig.encodeTimeoutTicks) {
            finish(
                "no encoded pattern came back for " + Chat.label(inFlight.get(0).recipe)
                    + ". Are you out of blank patterns?");
            return;
        }
        if (draining) {
            if (inFlight.isEmpty()) finish(drainReason);
            return;
        }

        int free = emptySlots(inv) - inFlight.size();
        while (inFlight.size() < ModConfig.encodeInFlight && next < work.size()) {
            QueuedRecipe r = work.get(next);
            if (alreadyMade(r)) {
                ModData.queue.remove(r);
                alreadyMade++;
                next++;
                continue;
            }
            String problem = check(c, r);
            if (problem != null) {
                Chat.warn("Skipped " + Chat.label(r) + ": " + problem);
                skipped++;
                next++;
                continue;
            }
            if (free <= 0) {
                // AE2 drops the pattern on the floor when the inventory is full, so never send more than fits.
                if (inFlight.isEmpty()) finish("your inventory is full.");
                return;
            }
            inFlight.add(send(r));
            next++;
            free--;
        }

        if (next >= work.size() && inFlight.isEmpty()) {
            finish(null);
            return;
        }
        status = "Encoding: " + encoded + "/" + (work.size() - skipped - alreadyMade) + " done";
    }

    /** Sends the fill and the encode for one recipe, and works out what its pattern should contain. */
    private static InFlight send(QueuedRecipe r) {
        long mult = r.effectiveMultiplier();
        NBTTagCompound in = new NBTTagCompound();
        List<NBTTagCompound> expectTags = new ArrayList<>();
        for (int i = 0; i < r.inputs.size(); i++) {
            int slot = r.crafting ? r.inputSlots.get(i) : i;
            NBTTagCompound t = stackTag(r.inputs.get(i), r.crafting ? 1 : r.inputAmounts.get(i) * mult);
            in.setTag("#" + slot, t);
            if (r.crafting) expectTags.add(t);
        }
        NBTTagCompound out = null;
        if (!r.crafting) {
            out = new NBTTagCompound();
            int o = 0;
            for (int i = 0; i < r.outputs.size(); i++) {
                if (!r.outputEnabled.get(i)) continue;
                NBTTagCompound t = stackTag(r.outputs.get(i), r.outputAmounts.get(i) * mult);
                out.setTag("Outputs" + o++, t);
                expectTags.add(t);
            }
        }
        NEENetworkHandler.getInstance()
            .sendToServer(new PacketNEIPatternRecipe(in, out));
        ((ContainerPatternTerm) Minecraft.getMinecraft().thePlayer.openContainer).encodeAndMoveToInventoryAction
            .send(false);

        List<IAEStack<?>> expect = new ArrayList<>();
        for (NBTTagCompound t : expectTags) {
            IAEStack<?> a = toAE(t, r.crafting);
            if (a != null) expect.add(a);
        }
        return new InFlight(r, expect, ticks);
    }

    /** Builds the AE stack the server will build from this tag, the same way Not Enough Energistics does. */
    private static IAEStack<?> toAE(NBTTagCompound tag, boolean crafting) {
        try {
            ItemStack s = ItemUtils.loadItemStackFromNBT(tag);
            if (s == null) return null;
            FluidStack fs = ItemUtils.getFluidFromDisplayStack(s);
            IAEStack<?> a = fs != null ? AEFluidStack.create(fs) : AEItemStack.create(s);
            if (a != null && crafting) a.setStackSize(1);
            return a;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Finds encoded patterns that showed up since last tick and hands each to the recipe it belongs to. */
    private static void collectArrivals(Minecraft mc, InventoryPlayer inv) {
        List<Kind> now = patternKinds(inv);
        List<ItemStack> arrivals = new ArrayList<>();
        for (Kind k : now) {
            Kind before = findKind(seen, k.stack);
            int delta = k.count - (before == null ? 0 : before.count);
            for (int i = 0; i < delta; i++) arrivals.add(k.stack);
        }
        seen = now;
        if (arrivals.isEmpty()) return;

        // First by content, then any left over (a pattern this mod can't read back) in the order they were sent.
        List<ItemStack> unmatched = new ArrayList<>();
        for (ItemStack a : arrivals) {
            ICraftingPatternDetails d = details(mc, a);
            InFlight hit = null;
            if (d != null) {
                for (InFlight f : inFlight) {
                    if (matches(f, d)) {
                        hit = f;
                        break;
                    }
                }
            }
            if (hit != null) accept(hit, a);
            else unmatched.add(a);
        }
        for (ItemStack a : unmatched) {
            if (inFlight.isEmpty()) break;
            accept(inFlight.get(0), a);
        }
        ModData.save();
    }

    private static void accept(InFlight f, ItemStack pattern) {
        inFlight.remove(f);
        ModData.queue.remove(f.recipe);
        NBTTagCompound tag = pattern.getTagCompound() == null ? new NBTTagCompound()
            : (NBTTagCompound) pattern.getTagCompound()
                .copy();
        ModData.PendingPattern p = new ModData.PendingPattern(
            tag,
            f.recipe.target(),
            Chat.label(f.recipe),
            KnownPatterns.key(f.recipe.displayStack()));
        for (String k : f.recipe.enabledOutputKeys()) if (!p.outputKeys.contains(k)) p.outputKeys.add(k);
        ModData.pending.add(p);
        encoded++;
    }

    private static ICraftingPatternDetails details(Minecraft mc, ItemStack pattern) {
        try {
            return ((ICraftingPatternItem) pattern.getItem()).getPatternForItem(pattern, mc.theWorld);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean matches(InFlight f, ICraftingPatternDetails d) {
        if (f.expect.isEmpty() || d.isCraftable() != f.recipe.crafting) return false;
        IAEStack<?>[] got = f.recipe.crafting ? d.getAEInputs() : d.getAEOutputs();
        if (got == null) return false;
        List<IAEStack<?>> rest = new ArrayList<>();
        for (IAEStack<?> g : got) if (g != null) rest.add(g);
        if (rest.size() != f.expect.size()) return false;
        outer: for (IAEStack<?> w : f.expect) {
            for (Iterator<IAEStack<?>> it = rest.iterator(); it.hasNext();) {
                IAEStack<?> g = it.next();
                if (g.getStackSize() == w.getStackSize() && g.isSameType((Object) w)) {
                    it.remove();
                    continue outer;
                }
            }
            return false;
        }
        return true;
    }

    /** True if the system can already make this recipe's main output, or another recipe for it is on its way. */
    private static boolean alreadyMade(QueuedRecipe r) {
        if (KnownPatterns.alreadyMadeBy(r) != null) return true;
        if (!ModConfig.skipExisting || r.forceEncode) return false;
        String k = KnownPatterns.key(r.displayStack());
        for (InFlight f : inFlight) {
            if (k.equals(KnownPatterns.key(f.recipe.displayStack()))) return true;
        }
        return false;
    }

    /** Returns why a recipe can't be encoded in this terminal, or null if it can. */
    private static String check(ContainerPatternTerm c, QueuedRecipe r) {
        if (r.inputs.isEmpty()) return "it has no inputs left.";
        if (r.crafting) {
            if (!c.getCraftingModeSupport()) return "this terminal can't encode crafting patterns.";
            return null;
        }
        if (r.enabledOutputCount() == 0) return "every output was removed.";
        int maxIn = c.getPatternInputsWidth() * c.getPatternInputsHeigh() * c.getPatternInputPages();
        int maxOut = c.getPatternOutputsWidth() * c.getPatternOutputsHeigh() * c.getPatternOutputPages();
        if (r.inputs.size() > maxIn) return r.inputs.size() + " inputs, this terminal holds " + maxIn + ".";
        if (r.enabledOutputCount() > maxOut)
            return r.enabledOutputCount() + " outputs, this terminal holds " + maxOut + ".";
        return null;
    }

    private static NBTTagCompound stackTag(ItemStack s, long amount) {
        ItemStack scaled = QueuedRecipe.scaled(s, amount);
        NBTTagCompound tag = scaled.writeToNBT(new NBTTagCompound());
        // NEE reads Count as an int; GT fluid amounts live in the display item's own NBT, set by scaled().
        tag.setInteger("Count", (int) Math.max(1, Math.min(amount, Integer.MAX_VALUE)));
        return tag;
    }

    private static int emptySlots(InventoryPlayer inv) {
        int n = 0;
        for (ItemStack s : inv.mainInventory) if (s == null) n++;
        return n;
    }

    private static List<Kind> patternKinds(InventoryPlayer inv) {
        List<Kind> kinds = new ArrayList<>();
        for (ItemStack s : inv.mainInventory) {
            if (!isEncodedPattern(s)) continue;
            Kind k = findKind(kinds, s);
            if (k != null) k.count += s.stackSize;
            else {
                ItemStack one = s.copy();
                one.stackSize = 1;
                kinds.add(new Kind(one, s.stackSize));
            }
        }
        return kinds;
    }

    private static Kind findKind(List<Kind> kinds, ItemStack s) {
        for (Kind k : kinds) {
            if (k.stack.getItem() == s.getItem() && k.stack.getItemDamage() == s.getItemDamage()
                && ItemStack.areItemStackTagsEqual(k.stack, s)) return k;
        }
        return null;
    }

    public static boolean isEncodedPattern(ItemStack s) {
        // Crafting, processing ("ultimate"), tunnel and ae2fc fluid patterns are all different items sharing this
        // interface.
        return s != null && s.getItem() instanceof ICraftingPatternItem;
    }
}
