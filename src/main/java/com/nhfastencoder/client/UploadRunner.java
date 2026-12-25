package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import appeng.api.stacks.AEKey;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.client.gui.me.patternaccess.PatternContainerRecord;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.InventoryActionPacket;
import appeng.helpers.InventoryAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Moves encoded patterns from the player's inventory into the providers bound to their machines, using the same clicks
 * the terminal sends when you place a pattern by hand: pick the pattern up, then set it down in a free pattern slot.
 */
public final class UploadRunner {

    private enum State {
        IDLE,
        PICK,
        CONFIRM
    }

    private static State state = State.IDLE;
    private static final List<ModData.PendingPattern> jobs = new ArrayList<>();
    private static final Map<Long, Set<Integer>> usedSlots = new HashMap<>();
    private static final Set<String> warnedMissing = new HashSet<>();
    private static ModData.PendingPattern current;
    private static int fromSlot, timer, uploaded, failed;
    public static String status = "";

    private UploadRunner() {}

    public static boolean running() {
        return state != State.IDLE;
    }

    public static void start(Screen terminal) {
        if (!ProviderAccess.available(terminal)) {
            Chat.warn("This terminal isn't supported, so uploading is disabled.");
            return;
        }
        jobs.clear();
        usedSlots.clear();
        warnedMissing.clear();
        uploaded = failed = 0;
        Set<String> unbound = new TreeSet<>();
        List<ModData.PendingPattern> outdated = new ArrayList<>();
        for (ModData.PendingPattern p : ModData.pending) {
            if (!routes(p).isEmpty()) jobs.add(p);
            else if (ModData.routes(p.target)
                .isEmpty()) unbound.add(p.target.shortName());
            else outdated.add(p);
        }
        encodeAgain(outdated);
        if (!unbound.isEmpty()) {
            Chat.warn("No provider bound for: " + String.join(", ", unbound) + ". Those patterns stay in your inventory.");
        }
        if (jobs.isEmpty()) {
            if (outdated.isEmpty()) Chat.warn("Nothing to upload.");
            return;
        }
        state = State.PICK;
        status = "Uploading...";
    }

    /** Providers that work with this very pattern: the circuit has to be in the pattern or in the machine. */
    private static List<ProviderRef> routes(ModData.PendingPattern p) {
        return p.recipe == null || p.recipe.crafting() ? ModData.routes(p.target)
            : ModData.routes(p.target, p.carriesSetup);
    }

    /** Puts recipes back in the queue whose machine was bound differently after they were encoded. */
    private static void encodeAgain(List<ModData.PendingPattern> outdated) {
        if (outdated.isEmpty()) return;
        Set<String> machines = new TreeSet<>();
        List<QueuedRecipe> back = new ArrayList<>();
        for (ModData.PendingPattern p : outdated) {
            machines.add(p.target.machine);
            back.add(p.recipe);
        }
        ModData.pending.removeAll(outdated);
        ModData.addAll(back);
        ModData.save();
        status = Ui.plural(outdated.size(), "recipe") + " back in the queue, encode again.";
        Chat.warn(
            "The binding of " + String.join(", ", machines)
                + " changed between \"all circuits\" and a single circuit, so "
                + Ui.plural(outdated.size(), "pattern")
                + " in your inventory won't work there. The recipes are back in the queue: encode them again."
                + " Shift-right-click with an old pattern in your hand to blank it.");
    }

    private static void finish(String reason) {
        state = State.IDLE;
        current = null;
        ModData.save();
        String summary = "Uploaded " + Ui.plural(uploaded, "pattern") + (failed > 0 ? ", " + failed + " failed" : "") + ".";
        status = summary;
        if (reason == null) Chat.info(summary);
        else Chat.warn("Stopped: " + reason + " " + summary);
    }

    public static void tick() {
        if (state == State.IDLE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ProviderAccess.isTerminal(mc.screen)) {
            if (mc.player != null && !mc.player.containerMenu.getCarried()
                .isEmpty()) {
                Chat.warn("The terminal closed while a pattern was on your cursor; it will drop or return to you.");
            }
            finish("the Pattern Access Terminal was closed.");
            return;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        if (state == State.PICK) pick(mc, menu);
        else confirm(mc, menu);
    }

    private static void pick(Minecraft mc, AbstractContainerMenu menu) {
        if (!menu.getCarried()
            .isEmpty()) {
            finish("something is already on your cursor.");
            return;
        }
        if (jobs.isEmpty()) {
            finish(null);
            return;
        }
        current = jobs.remove(0);
        Slot from = findPattern(menu, mc.player.getInventory(), current.pattern);
        if (from == null) {
            // Used or moved elsewhere already; forget it.
            ModData.pending.remove(current);
            return;
        }
        List<ProviderAccess.Entry> all = ProviderAccess.entries(mc.screen), entries = new ArrayList<>();
        for (ProviderRef ref : routes(current)) {
            ProviderAccess.Entry e = ProviderAccess.find(all, ref);
            if (e != null) entries.add(e);
            else if (warnedMissing.add(ref.describe())) Chat.warn(
                "Provider " + ref.describe()
                    + " (bound to "
                    + current.target.shortName()
                    + ") isn't in this terminal.");
        }
        if (entries.isEmpty()) {
            failed++;
            return;
        }
        // A machine can have several providers: the pattern goes into the one with the most free slots, so they fill
        // up evenly.
        PatternContainerRecord to = null;
        int most = 0, count = 0;
        for (ProviderAccess.Entry e : entries) {
            if (e.holds(current.pattern)) {
                Chat.warn(current.label + " is already in " + e.ref.describe() + "; left in your inventory.");
                ModData.pending.remove(current);
                failed++;
                return;
            }
            for (PatternContainerRecord r : e.records) {
                count++;
                int n = ProviderAccess.freeSlots(r, usedSlots.getOrDefault(r.getServerId(), Set.of()));
                if (n > most) {
                    most = n;
                    to = r;
                }
            }
        }
        if (to == null) {
            Chat.warn(
                (count == 1 ? "The provider for " : "All " + count + " providers for ") + current.target.shortName()
                    + (count == 1 ? " is" : " are")
                    + " full; "
                    + current.label
                    + " stays in your inventory.");
            failed++;
            return;
        }
        Set<Integer> reserved = usedSlots.computeIfAbsent(to.getServerId(), k -> new HashSet<>());
        int slot = ProviderAccess.firstFree(to, reserved);
        reserved.add(slot);
        fromSlot = from.index;
        // Both go out in the same tick: the server handles them in order, pick-up first.
        click(mc, menu);
        NetworkHandler.instance()
            .sendToServer(new InventoryActionPacket(InventoryAction.PICKUP_OR_SET_DOWN, slot, to.getServerId()));
        timer = Settings.UPLOAD_TIMEOUT.get();
        state = State.CONFIRM;
        status = "Uploading " + current.label;
    }

    private static void confirm(Minecraft mc, AbstractContainerMenu menu) {
        if (menu.getCarried()
            .isEmpty()) {
            ModData.pending.remove(current);
            KnownPatterns.add(output(mc, current.pattern));
            uploaded++;
            state = State.PICK;
        } else if (--timer <= 0) {
            click(mc, menu);
            Chat.warn(current.label + " was refused by its provider. Left in your inventory.");
            failed++;
            state = State.PICK;
        }
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, fromSlot, 0, ClickType.PICKUP, mc.player);
    }

    private static AEKey output(Minecraft mc, ItemStack pattern) {
        try {
            var d = PatternDetailsHelper.decodePattern(pattern, mc.level);
            return d == null ? null
                : d.getPrimaryOutput()
                    .what();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Slot findPattern(AbstractContainerMenu menu, Inventory inv, ItemStack pattern) {
        for (Slot s : menu.slots) {
            if (s.container == inv && ItemStack.isSameItemSameTags(s.getItem(), pattern)) return s;
        }
        return null;
    }
}
