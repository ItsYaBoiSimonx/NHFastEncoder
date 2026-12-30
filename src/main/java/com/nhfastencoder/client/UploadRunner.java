package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketInventoryAction;
import appeng.helpers.InventoryAction;

/**
 * Moves encoded patterns from the player's inventory into the interfaces bound to their machines, using the same
 * click the Interface Terminal sends when you place a pattern by hand: pick the pattern up, then "set down" into a
 * free pattern slot of the interface.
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
    private static int currentSlotNumber, targetSlot, timer, uploaded, failed;
    private static long targetEntry;
    public static String status = "";

    private UploadRunner() {}

    public static boolean running() {
        return state != State.IDLE;
    }

    public static void start(GuiInterfaceTerminal gui) {
        if (!InterfaceTerminalAccess.available()) {
            Chat.warn("This AE2 version's Interface Terminal isn't supported, so uploading is disabled.");
            return;
        }
        jobs.clear();
        usedSlots.clear();
        warnedMissing.clear();
        uploaded = 0;
        failed = 0;
        Set<String> unbound = new java.util.TreeSet<>();
        for (ModData.PendingPattern p : ModData.pending) {
            if (ModData.routes(p.target())
                .isEmpty())
                unbound.add(
                    p.target()
                        .shortName());
            else jobs.add(p);
        }
        if (!unbound.isEmpty()) {
            Chat.warn(
                "No interface bound for: " + String.join(", ", unbound) + ". Those patterns stay in your inventory.");
        }
        if (jobs.isEmpty()) {
            Chat.warn("Nothing to upload.");
            return;
        }
        state = State.PICK;
        status = "Uploading...";
    }

    private static void finish(String reason) {
        state = State.IDLE;
        current = null;
        ModData.save();
        String summary = "Uploaded " + uploaded + " pattern(s)" + (failed > 0 ? ", " + failed + " failed" : "") + ".";
        status = summary;
        if (reason == null) Chat.info(summary);
        else Chat.warn("Stopped: " + reason + " " + summary);
    }

    public static void tick() {
        if (state == State.IDLE) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!(mc.currentScreen instanceof GuiInterfaceTerminal gui)) {
            if (mc.thePlayer != null && mc.thePlayer.inventory.getItemStack() != null) {
                Chat.warn("The terminal closed while a pattern was on your cursor; it will drop or return to you.");
            }
            finish("the Interface Terminal was closed.");
            return;
        }
        Container c = mc.thePlayer.openContainer;
        InventoryPlayer inv = mc.thePlayer.inventory;

        switch (state) {
            case PICK -> {
                if (inv.getItemStack() != null) {
                    finish("something is already on your cursor.");
                    return;
                }
                if (jobs.isEmpty()) {
                    finish(null);
                    return;
                }
                current = jobs.remove(0);
                int invIndex = findPattern(inv, current);
                if (invIndex < 0) {
                    // Used or moved elsewhere already; forget it.
                    ModData.pending.remove(current);
                    return;
                }
                // A machine can have several interfaces: the pattern goes into the one with the most free slots, so
                // they fill up evenly.
                List<InterfaceTerminalAccess.Entry> entries = new ArrayList<>();
                for (InterfaceRef ref : ModData.routes(current.target())) {
                    InterfaceTerminalAccess.Entry e = InterfaceTerminalAccess.find(gui, ref);
                    if (e != null) entries.add(e);
                    else if (warnedMissing.add(ref.describe())) Chat.warn(
                        "Interface " + ref.describe()
                            + " (bound to "
                            + current.target()
                                .shortName()
                            + ") isn't in this terminal.");
                }
                if (entries.isEmpty()) {
                    failed++;
                    return;
                }
                InterfaceTerminalAccess.Entry entry = null;
                int most = 0;
                for (InterfaceTerminalAccess.Entry e : entries) {
                    if (e.holds(current.patternTag)) {
                        // AE2 refuses a pattern an interface already has; skip it now instead of waiting.
                        Chat.warn(
                            current.label + " is already in "
                                + e.toRef()
                                    .describe()
                                + "; left in your inventory.");
                        ModData.pending.remove(current);
                        failed++;
                        return;
                    }
                    int n = e.freeSlots(usedSlots.computeIfAbsent(e.id, k -> new HashSet<>()));
                    if (n > most) {
                        most = n;
                        entry = e;
                    }
                }
                if (entry == null) {
                    Chat.warn(
                        (entries.size() == 1 ? "The interface" : "All " + entries.size() + " interfaces") + " for "
                            + current.target()
                                .shortName()
                            + (entries.size() == 1 ? " is" : " are")
                            + " full; "
                            + current.label
                            + " stays in your inventory.");
                    failed++;
                    return;
                }
                Set<Integer> reserved = usedSlots.get(entry.id);
                int free = entry.firstFreeSlot(reserved);
                Slot slot = playerSlot(c, inv, invIndex);
                if (slot == null) {
                    finish("couldn't find your inventory in this terminal.");
                    return;
                }
                reserved.add(free);
                targetEntry = entry.id;
                targetSlot = free;
                currentSlotNumber = slot.slotNumber;
                // Both go out in the same tick: the server handles them in order, pick-up first.
                mc.playerController.windowClick(c.windowId, currentSlotNumber, 0, 0, mc.thePlayer);
                NetworkHandler.instance.sendToServer(
                    new PacketInventoryAction(InventoryAction.PICKUP_OR_SET_DOWN, targetSlot, targetEntry));
                timer = ModConfig.uploadTimeoutTicks;
                state = State.CONFIRM;
                status = "Uploading " + current.label;
            }
            case CONFIRM -> {
                if (inv.getItemStack() == null) {
                    ModData.pending.remove(current);
                    for (String k : current.outputKeys) KnownPatterns.add(k, current.label);
                    uploaded++;
                    state = State.PICK;
                } else if (--timer <= 0) {
                    // The interface refused it (usually: the same pattern is already in it). Put it back.
                    mc.playerController.windowClick(c.windowId, currentSlotNumber, 0, 0, mc.thePlayer);
                    Chat.warn(
                        current.label + " was refused by its interface (already there?). Left in your inventory.");
                    failed++;
                    state = State.PICK;
                }
            }
            default -> {}
        }
    }

    private static int findPattern(InventoryPlayer inv, ModData.PendingPattern p) {
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack s = inv.mainInventory[i];
            if (EncodeRunner.isEncodedPattern(s) && s.getTagCompound() != null
                && s.getTagCompound()
                    .equals(p.patternTag))
                return i;
        }
        return -1;
    }

    private static Slot playerSlot(Container c, InventoryPlayer inv, int invIndex) {
        for (Object o : c.inventorySlots) {
            Slot s = (Slot) o;
            if (s.inventory == inv && s.getSlotIndex() == invIndex) return s;
        }
        return null;
    }
}
