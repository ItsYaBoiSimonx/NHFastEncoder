package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.IClientRepo;
import appeng.menu.slot.FakeSlot;
import appeng.util.CraftingRecipeUtil;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;

/**
 * Works through the queue while a pattern encoding terminal is open. For each recipe it sends what AE2 sends when you
 * fill the terminal from EMI, click the encode arrow and shift-click the pattern out. The server handles a player's
 * packets one after another in the order they were sent, so several recipes can be on their way at once. Each pattern
 * that comes back is matched to its recipe by reading it, so it remembers the right machine.
 */
public final class EncodeRunner {

    private static final class InFlight {

        final QueuedRecipe recipe;
        /** What the pattern should contain; inputs are null for crafting recipes, where AE2 works them out. */
        final List<GenericStack> inputs, outputs;
        final boolean carriesSetup;
        final int sentTick;

        InFlight(QueuedRecipe recipe, List<GenericStack> inputs, List<GenericStack> outputs, boolean carriesSetup,
            int sentTick) {
            this.carriesSetup = carriesSetup;
            this.recipe = recipe;
            this.inputs = inputs;
            this.outputs = outputs;
            this.sentTick = sentTick;
        }
    }

    private static boolean running, draining;
    private static String drainReason;
    private static final List<QueuedRecipe> work = new ArrayList<>();
    private static final List<InFlight> inFlight = new ArrayList<>();
    /** Encoded patterns in the inventory last tick, one entry per item. */
    private static List<ItemStack> seen = new ArrayList<>();
    private static int next, ticks, encoded, skipped, alreadyMade;

    private static int menuId;
    /** What the server has in the terminal's slots, so only changes are sent; null where unknown. */
    private static ItemStack[] sentIn, sentOut;
    private static QueuedRecipe.Kind mode;
    /** The stonecutting recipe picked last, and when. */
    private static ResourceLocation cutting;
    private static int cuttingSince;
    private static int waitingSince;
    /** An encoded pattern was in the terminal at the start and is being moved to the inventory first. */
    private static boolean clearing;
    private static Map<AEKey, Integer> priorities = Map.of();
    /** The circuit items put in patterns so far, with their names. */
    private static final Map<AEKey, String> setupItems = new LinkedHashMap<>();
    /** Machines without a provider that the player has been told about. */
    private static Set<String> warnedUnbound = Set.of();
    public static String status = "";

    private EncodeRunner() {}

    public static boolean running() {
        return running;
    }

    public static void start() {
        Minecraft mc = Minecraft.getInstance();
        EncodeTerminal t = mc.player == null ? null : EncodeTerminal.of(mc.player.containerMenu);
        if (t == null) {
            Chat.warn("Open a Pattern Encoding Terminal first.");
            return;
        }
        if (ModData.queue.isEmpty()) {
            Chat.warn("The queue is empty. Hover a favourite in EMI and press the queue key.");
            return;
        }
        if (t.inputs().length == 0 || t.outputs().length == 0) {
            Chat.warn("This terminal isn't supported.");
            return;
        }
        KnownPatterns.update(t.repo());
        if (SetupItems.available()) {
            Set<String> unbound = new TreeSet<>();
            for (QueuedRecipe r : ModData.queue) if (!r.crafting() && !alreadyMade(r) && ModData.routes(r.target())
                .isEmpty()) unbound.add(r.machine);
            if (!warnedUnbound.containsAll(unbound)) {
                warnedUnbound = unbound;
                status = "Bind " + String.join(", ", unbound) + " first, or click again to encode anyway.";
                Chat.warn(
                    "Not bound to a provider yet: " + String.join(", ", unbound)
                        + ". A provider for all circuits needs the circuit in the pattern, so bind them before encoding"
                        + " (Pattern Access Terminal, Auto-bind). Click Encode again to go ahead without circuits.");
                return;
            }
        }
        setupItems.clear();
        work.clear();
        work.addAll(ModData.queue);
        inFlight.clear();
        menuId = t.menu.containerId;
        next = ticks = encoded = skipped = alreadyMade = 0;
        waitingSince = 0;
        mode = null;
        draining = false;
        running = true;
        clearing = false;
        for (Slot s : t.encoded()) {
            if (s.hasItem() && emptySlots(mc.player.getInventory()) > 0) {
                takeOut(mc, t, s);
                clearing = true;
            }
        }
        seen = patterns(mc.player.getInventory());
        priorities = priorities(t.repo());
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
        String summary = "Encoded " + Ui.plural(encoded, "pattern")
            + (skipped > 0 ? ", skipped " + skipped : "")
            + (alreadyMade > 0 ? ", " + alreadyMade + " already craftable (removed from the queue)" : "")
            + ".";
        inFlight.clear();
        warnedUnbound = Set.of();
        warnMissingSetupItems();
        status = summary;
        String hint = encoded > 0 ? " Open a Pattern Access Terminal and click Upload to send them to their machines."
            : "";
        if (reason == null) Chat.info(summary + hint);
        else Chat.warn("Stopped: " + reason + " " + summary + hint);
    }

    /** Patterns with a circuit in them only run if the network has that circuit's item. */
    private static void warnMissingSetupItems() {
        Minecraft mc = Minecraft.getInstance();
        EncodeTerminal t = setupItems.isEmpty() || mc.player == null ? null : EncodeTerminal.of(mc.player.containerMenu);
        IClientRepo repo = t == null ? null : t.repo();
        if (repo == null || repo.getAllEntries()
            .isEmpty()) return;
        Map<AEKey, String> missing = new LinkedHashMap<>(setupItems);
        for (GridInventoryEntry e : repo.getAllEntries()) if (e.getStoredAmount() > 0 || e.isCraftable()) missing
            .remove(e.getWhat());
        if (!missing.isEmpty()) Chat.warn(
            "Your network doesn't have these Virtual Item Providers yet: " + String.join(", ", missing.values())
                + ". Put them in a Virtual Item Supply Machine, or the crafts that need them can't start.");
    }

    public static void tick() {
        if (!running) return;
        ticks++;
        Minecraft mc = Minecraft.getInstance();
        EncodeTerminal t = mc.player == null ? null : EncodeTerminal.of(mc.player.containerMenu);
        if (t == null || t.menu.containerId != menuId) {
            finish("the terminal was closed.");
            return;
        }
        Inventory inv = mc.player.getInventory();

        if (clearing) {
            boolean busy = false;
            for (Slot s : t.encoded()) busy |= s.hasItem();
            if (busy && ticks < Settings.ENCODE_TIMEOUT.get()) return;
            if (busy) {
                finish("take the pattern out of the terminal's encoded pattern slot first.");
                return;
            }
            clearing = false;
            seen = patterns(inv);
        }

        collectArrivals(mc, inv);

        if (!inFlight.isEmpty() && ticks - inFlight.get(0).sentTick > Settings.ENCODE_TIMEOUT.get()) {
            finish(
                "no encoded pattern came back for " + Chat.label(inFlight.get(0).recipe)
                    + ". Is your network out of blank patterns?");
            return;
        }
        if (draining) {
            if (inFlight.isEmpty()) finish(drainReason);
            return;
        }

        int free = emptySlots(inv) - inFlight.size();
        while (inFlight.size() < Settings.ENCODE_IN_FLIGHT.get() && next < work.size()) {
            QueuedRecipe r = work.get(next);
            if (alreadyMade(r)) {
                ModData.queue.remove(r);
                alreadyMade++;
                next++;
                continue;
            }
            if (free <= 0) {
                if (inFlight.isEmpty()) finish("your inventory is full.");
                return;
            }
            if (r.kind != mode) {
                // The patterns on their way have to be done before the terminal changes to another kind.
                if (!inFlight.isEmpty()) return;
                t.prepare(r.kind);
                mode = r.kind;
                cutting = null;
                waitingSince = ticks;
                sentIn = new ItemStack[t.inputs().length];
                sentOut = new ItemStack[t.outputs().length];
                return;
            }
            if (waitingSince > 0) {
                if (!t.ready(r.kind)) {
                    if (ticks - waitingSince > Settings.ENCODE_TIMEOUT.get())
                        finish("the terminal didn't switch to " + r.kind.name().toLowerCase() + " patterns.");
                    return;
                }
                waitingSince = 0;
            }
            ResourceLocation id = r.kind == QueuedRecipe.Kind.STONECUTTING ? ResourceLocation.tryParse(r.recipeId) : null;
            if (id != null && !id.equals(cutting)) {
                // The server only takes a recipe that fits the stone in the slot, and encodes with it a tick later.
                if (!inFlight.isEmpty()) return;
                ItemStack[] grid = grid(r);
                if (grid != null) {
                    t.inputs()[0].setFilterTo(sentIn[0] = grid[0]);
                    t.selectStonecutting(id);
                    cuttingSince = ticks;
                }
                cutting = id;
                return;
            }
            if (id != null) {
                int waited = ticks - cuttingSince;
                if (waited < 2 || waited < 20 && !t.stonecuttingSelected(id)) return;
            }
            String problem = send(mc, t, r);
            if (problem != null) {
                Chat.warn("Skipped " + Chat.label(r) + ": " + problem);
                skipped++;
                next++;
                continue;
            }
            next++;
            free--;
        }

        if (next >= work.size() && inFlight.isEmpty()) {
            finish(null);
            return;
        }
        status = "Encoding: " + encoded + "/" + (work.size() - skipped - alreadyMade) + " done";
    }

    // ---------------------------------------------------------------- sending

    /** Fills the terminal, encodes and takes the pattern out. Returns why it can't, or null if it was sent. */
    private static String send(Minecraft mc, EncodeTerminal t, QueuedRecipe r) {
        ItemStack[] in = new ItemStack[sentIn.length], out = new ItemStack[sentOut.length];
        Arrays.fill(in, ItemStack.EMPTY);
        Arrays.fill(out, ItemStack.EMPTY);
        List<GenericStack> inputs = null, outputs = new ArrayList<>();
        boolean carriesSetup = !r.crafting() && ModData.needsSetupItems(r.target());
        if (r.crafting()) {
            ItemStack[] grid = grid(r);
            if (grid == null) return "EMI doesn't know this recipe any more.";
            System.arraycopy(grid, 0, in, 0, grid.length);
            // Slots a crafting pattern doesn't use don't matter, so leave them alone.
            for (int i = grid.length; i < in.length; i++) in[i] = null;
            out = null;
            outputs.add(r.outputs.get(0));
        } else {
            if (r.enabledOutputCount() == 0) return "every output was removed.";
            inputs = resolve(r);
            for (int i = 0; i < r.outputs.size(); i++) {
                if (!r.outputEnabled.get(i)) continue;
                GenericStack s = r.outputs.get(i);
                merge(outputs, s.what(), Keys.times(s.amount(), r.multiplier));
            }
            if (inputs.isEmpty()) return "it has no ingredients a pattern can hold.";
            if (carriesSetup) {
                // First, like the pack does it: the machine gets its circuit before the ingredients.
                Map<AEItemKey, String> setup = SetupItems.of(r);
                int at = 0;
                for (AEItemKey k : setup.keySet()) inputs.add(at++, new GenericStack(k, 1));
                setupItems.putAll(setup);
            }
            if (inputs.size() > in.length) return inputs.size() + " ingredients, a pattern holds " + in.length + ".";
            if (outputs.size() > out.length) return outputs.size() + " outputs, a pattern holds " + out.length + ".";
            for (int i = 0; i < inputs.size(); i++) in[i] = GenericStack.wrapInItemStack(inputs.get(i));
            for (int i = 0; i < outputs.size(); i++) out[i] = GenericStack.wrapInItemStack(outputs.get(i));
        }
        fill(t.inputs(), in, sentIn);
        if (out != null) fill(t.outputs(), out, sentOut);
        t.encode();
        for (Slot s : t.encoded()) takeOut(mc, t, s);
        inFlight.add(new InFlight(r, inputs, outputs, carriesSetup, ticks));
        return null;
    }

    private static void fill(FakeSlot[] slots, ItemStack[] want, ItemStack[] sent) {
        for (int i = 0; i < slots.length; i++) {
            if (want[i] == null || sent[i] != null && ItemStack.matches(want[i], sent[i])) continue;
            slots[i].setFilterTo(want[i]);
            sent[i] = want[i];
        }
    }

    /** Shift-clicks the pattern into the inventory. */
    private static void takeOut(Minecraft mc, EncodeTerminal t, Slot s) {
        mc.gameMode.handleInventoryMouseClick(t.menu.containerId, s.index, 0, ClickType.QUICK_MOVE, mc.player);
    }

    /** The ingredients with the multiplier applied; where one accepts several items, the best one. */
    private static List<GenericStack> resolve(QueuedRecipe r) {
        List<GenericStack> out = new ArrayList<>();
        EmiRecipe recipe = RecipeCapture.find(r);
        List<List<GenericStack>> choices = new ArrayList<>();
        if (recipe != null) {
            for (EmiIngredient i : recipe.getInputs()) {
                if (RecipeCapture.staysInMachine(i)) continue;
                List<GenericStack> c = RecipeCapture.candidates(i);
                if (!c.isEmpty()) choices.add(c);
            }
        } else for (GenericStack s : r.inputs) choices.add(List.of(s));
        for (List<GenericStack> c : choices) {
            GenericStack best = best(c);
            merge(out, best.what(), Keys.times(best.amount(), r.multiplier));
        }
        return out;
    }

    private static GenericStack best(List<GenericStack> choices) {
        GenericStack best = choices.get(0);
        int score = priorities.getOrDefault(best.what(), -1);
        for (GenericStack s : choices) {
            int p = priorities.getOrDefault(s.what(), -1);
            if (p > score) {
                best = s;
                score = p;
            }
        }
        return best;
    }

    /** The items for the crafting grid (or the slots a stonecutting or smithing pattern uses). */
    private static ItemStack[] grid(QueuedRecipe r) {
        Recipe<?> recipe = RecipeCapture.backing(RecipeCapture.find(r));
        if (recipe == null) return null;
        List<Ingredient> ingredients = CraftingRecipeUtil.ensure3by3CraftingMatrix(recipe);
        ItemStack[] out = new ItemStack[9];
        Arrays.fill(out, ItemStack.EMPTY);
        for (int i = 0; i < Math.min(9, ingredients.size()); i++) {
            ItemStack[] items = ingredients.get(i)
                .getItems();
            if (items.length == 0) continue;
            int score = Integer.MIN_VALUE;
            for (ItemStack s : items) {
                AEItemKey k = AEItemKey.of(s);
                int p = k == null ? -2 : priorities.getOrDefault(k, -1);
                if (p > score) {
                    score = p;
                    out[i] = s.copyWithCount(1);
                }
            }
        }
        return out;
    }

    private static void merge(List<GenericStack> list, AEKey what, long amount) {
        for (int i = 0; i < list.size(); i++) {
            GenericStack s = list.get(i);
            if (!s.what()
                .equals(what)) continue;
            long sum = s.amount() + amount;
            list.set(i, new GenericStack(what, sum < 0 ? Long.MAX_VALUE : sum));
            return;
        }
        list.add(new GenericStack(what, amount));
    }

    /**
     * Which of several accepted items to use: like AE2, one the network can craft, then the one it has most of. Items
     * other queued recipes make count as craftable.
     */
    private static Map<AEKey, Integer> priorities(IClientRepo repo) {
        Map<AEKey, Integer> out = new HashMap<>();
        if (repo != null) {
            List<GridInventoryEntry> all = new ArrayList<>(repo.getAllEntries());
            all.sort(
                Comparator.comparing(GridInventoryEntry::isCraftable)
                    .thenComparing(GridInventoryEntry::getStoredAmount));
            for (int i = 0; i < all.size(); i++) if (all.get(i)
                .getWhat() != null) out.put(
                    all.get(i)
                        .getWhat(),
                    i);
        }
        int top = out.size();
        for (QueuedRecipe q : work) if (q.mainOutput() != null) out.put(q.mainOutput()
            .what(), top);
        return out;
    }

    // ---------------------------------------------------------------- receiving

    /** Finds encoded patterns that showed up since last tick and hands each to the recipe it belongs to. */
    private static void collectArrivals(Minecraft mc, Inventory inv) {
        List<ItemStack> now = patterns(inv), arrivals = new ArrayList<>(now);
        for (ItemStack s : seen) {
            for (int i = 0; i < arrivals.size(); i++) {
                if (!ItemStack.isSameItemSameTags(arrivals.get(i), s)) continue;
                arrivals.remove(i);
                break;
            }
        }
        seen = now;
        if (arrivals.isEmpty() || inFlight.isEmpty()) return;

        int last = -1;
        List<InFlight> sent = new ArrayList<>(inFlight);
        for (ItemStack a : arrivals) {
            IPatternDetails d = decode(mc, a);
            InFlight hit = null;
            int best = 0;
            for (InFlight f : inFlight) {
                int m = d == null ? 0 : match(f, d);
                if (m > best) {
                    best = m;
                    hit = f;
                }
            }
            // A pattern this mod can't read belongs to the recipe that was sent first.
            if (d == null && !inFlight.isEmpty()) hit = inFlight.get(0);
            if (hit == null) continue;
            last = Math.max(last, sent.indexOf(hit));
            accept(hit, a);
        }
        // The server works in order, so recipes sent before one that arrived were refused.
        for (int i = 0; i < last; i++) {
            InFlight f = sent.get(i);
            if (!inFlight.remove(f)) continue;
            Chat.warn("Skipped " + Chat.label(f.recipe) + ": the terminal didn't make a pattern from it.");
            skipped++;
        }
        ModData.save();
    }

    private static void accept(InFlight f, ItemStack pattern) {
        inFlight.remove(f);
        ModData.queue.remove(f.recipe);
        ModData.pending.add(
            new ModData.PendingPattern(
                pattern.copyWithCount(1),
                f.recipe.target(),
                Chat.label(f.recipe),
                f.recipe.mainKey(),
                f.recipe,
                f.carriesSetup));
        encoded++;
    }

    private static IPatternDetails decode(Minecraft mc, ItemStack pattern) {
        try {
            return PatternDetailsHelper.decodePattern(pattern, mc.level);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 0 = another recipe's pattern, 1 = the outputs fit, 2 = the ingredients too. */
    private static int match(InFlight f, IPatternDetails d) {
        if (f.recipe.crafting()) {
            // Tools and the like can get NBT when crafted, so compare the item only.
            return d.getPrimaryOutput()
                .what()
                .getPrimaryKey() == f.outputs.get(0)
                    .what()
                    .getPrimaryKey() ? 1 : 0;
        }
        if (!equal(f.outputs, Arrays.asList(d.getOutputs()))) return 0;
        List<GenericStack> got = new ArrayList<>();
        for (IPatternDetails.IInput i : d.getInputs()) {
            GenericStack s = i.getPossibleInputs()[0];
            merge(got, s.what(), Keys.times(s.amount(), i.getMultiplier()));
        }
        return equal(f.inputs, got) ? 2 : 1;
    }

    private static boolean equal(List<GenericStack> want, List<GenericStack> got) {
        Map<AEKey, Long> rest = new HashMap<>();
        for (GenericStack s : got) if (s != null) rest.merge(s.what(), s.amount(), Long::sum);
        if (rest.size() != want.size()) return false;
        for (GenericStack s : want) if (!Long.valueOf(s.amount())
            .equals(rest.get(s.what()))) return false;
        return true;
    }

    /** True if the network can already make this recipe's main output, or another recipe for it is on its way. */
    private static boolean alreadyMade(QueuedRecipe r) {
        if (KnownPatterns.alreadyMadeBy(r) != null) return true;
        if (!Settings.SKIP_EXISTING.get() || r.forceEncode) return false;
        Set<AEKey> onTheWay = new HashSet<>();
        for (InFlight f : inFlight) onTheWay.add(
            f.recipe.mainOutput()
                .what());
        return onTheWay.contains(
            r.mainOutput()
                .what());
    }

    // ---------------------------------------------------------------- inventory

    private static int emptySlots(Inventory inv) {
        int n = 0;
        for (ItemStack s : inv.items) if (s.isEmpty()) n++;
        return n;
    }

    private static List<ItemStack> patterns(Inventory inv) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : inv.items) {
            if (!PatternDetailsHelper.isEncodedPattern(s)) continue;
            for (int i = 0; i < s.getCount(); i++) out.add(s.copyWithCount(1));
        }
        return out;
    }
}
