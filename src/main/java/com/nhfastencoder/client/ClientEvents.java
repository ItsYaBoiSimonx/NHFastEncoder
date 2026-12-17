package com.nhfastencoder.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.GuiScreenEvent;

import org.lwjgl.input.Keyboard;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import appeng.client.gui.implementations.GuiPatternTerm;
import codechicken.nei.guihook.IContainerInputHandler;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;

/**
 * Hooks into GUIs: adds buttons to the Pattern Terminal and Interface Terminal, runs the encode/upload runners every
 * tick, and handles the Pick and Bind keys.
 */
public class ClientEvents implements IContainerInputHandler {

    public static final KeyBinding PICK = new KeyBinding("key.nhfastencoder.pick", Keyboard.KEY_Y, "NHFastEncoder");
    public static final KeyBinding BIND = new KeyBinding("key.nhfastencoder.bind", Keyboard.KEY_B, "NHFastEncoder");

    private static final int BTN_ENCODE = 0x5BA0;
    private static final int BTN_PREV = 0x5BA1;
    private static final int BTN_MACHINE = 0x5BA2;
    private static final int BTN_NEXT = 0x5BA3;
    private static final int BTN_BIND = 0x5BA4;
    private static final int BTN_UPLOAD = 0x5BA5;
    private static final int BTN_AUTO = 0x5BA6;

    private static int selectedMachine;
    private static InterfaceTerminalAccess.Entry lastHovered;
    private static boolean bindWasDown;
    private static int scanTimer;

    public static void registerKeys() {
        ClientRegistry.registerKeyBinding(PICK);
        ClientRegistry.registerKeyBinding(BIND);
    }

    // ---------------------------------------------------------------- ticks

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        EncodeRunner.tick();
        UploadRunner.tick();

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen instanceof GuiInterfaceTerminal gui) {
            // Keep the list of what the system can already craft up to date while the terminal is open.
            if (scanTimer++ % 20 == 5 && KnownPatterns.scan(gui)) ModData.save();
            InterfaceTerminalAccess.Entry h = InterfaceTerminalAccess.hovered(gui);
            if (h != null) lastHovered = h;
            // Polled rather than typed, because AE2's terminal does not pass every key on.
            boolean down = BIND.getKeyCode() > 0 && Keyboard.isKeyDown(BIND.getKeyCode());
            if (down && !bindWasDown && h != null) bindSelected(h);
            bindWasDown = down;
        } else {
            lastHovered = null;
            bindWasDown = false;
            scanTimer = 0;
        }
    }

    // ---------------------------------------------------------------- buttons

    @SubscribeEvent
    public void onInitGui(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.gui instanceof GuiContainer gui)) return;
        if (gui instanceof GuiPatternTerm) {
            int[] p = placeLeft(gui, 120, 16);
            if (p == null) p = place(gui, 120, true);
            event.buttonList.add(new GuiButton(BTN_ENCODE, p[0], p[1], 120, 16, ""));
        } else if (gui instanceof GuiInterfaceTerminal) {
            int[] p = placeLeft(gui, 142, 16 + 18 * 3);
            if (p != null) {
                // A column left of the terminal.
                int x = p[0], y = p[1];
                event.buttonList.add(new GuiButton(BTN_PREV, x, y, 16, 16, "<"));
                event.buttonList.add(new GuiButton(BTN_MACHINE, x + 16, y, 110, 16, ""));
                event.buttonList.add(new GuiButton(BTN_NEXT, x + 126, y, 16, 16, ">"));
                event.buttonList.add(new GuiButton(BTN_BIND, x, y + 18, 142, 16, "Bind"));
                event.buttonList.add(new GuiButton(BTN_UPLOAD, x, y + 36, 142, 16, ""));
                event.buttonList.add(new GuiButton(BTN_AUTO, x, y + 54, 142, 16, "Auto-bind"));
            } else {
                // Not enough room on the left: one row above (or below) the terminal.
                p = place(gui, 16 + 110 + 16 + 46 + 64 + 60, false);
                int x = p[0], y = p[1];
                event.buttonList.add(new GuiButton(BTN_PREV, x, y, 16, 16, "<"));
                event.buttonList.add(new GuiButton(BTN_MACHINE, x + 16, y, 110, 16, ""));
                event.buttonList.add(new GuiButton(BTN_NEXT, x + 126, y, 16, 16, ">"));
                event.buttonList.add(new GuiButton(BTN_BIND, x + 142, y, 46, 16, "Bind"));
                event.buttonList.add(new GuiButton(BTN_UPLOAD, x + 188, y, 64, 16, ""));
                event.buttonList.add(new GuiButton(BTN_AUTO, x + 252, y, 60, 16, "Auto-bind"));
            }
        }
    }

    /**
     * To the left of the GUI, {@link ModConfig#buttonGap} pixels away from it and level with its top. The gap shrinks
     * on narrow screens, but not below 20 pixels, so AE2's own side buttons stay clear; null if it won't fit.
     */
    private static int[] placeLeft(GuiContainer gui, int width, int height) {
        int left = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiLeft", "field_147003_i");
        int top = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiTop", "field_147009_r");
        int gap = ModConfig.buttonGap;
        int x = left - gap - width;
        if (x < 2) {
            x = 2;
            if (left - width - x < Math.min(gap, 20)) return null;
        }
        int y = Math.max(0, Math.min(top, gui.height - height));
        return new int[] { x, y };
    }

    /**
     * Below (or above) the GUI if there is room, otherwise on the other side, otherwise at the top of the screen.
     */
    private static int[] place(GuiContainer gui, int width, boolean preferBelow) {
        int left = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiLeft", "field_147003_i");
        int top = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiTop", "field_147009_r");
        int ySize = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "ySize", "field_147000_g");
        boolean roomAbove = top >= 18;
        boolean roomBelow = top + ySize + 18 <= gui.height;
        int y;
        if (preferBelow ? roomBelow : !roomAbove && roomBelow) y = top + ySize + 1;
        else if (roomAbove) y = top - 17;
        else y = 1;
        return new int[] { Math.max(0, left), y };
    }

    @SubscribeEvent
    public void onAction(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        int id = event.button.id;
        if (id < BTN_ENCODE || id > BTN_AUTO) return;
        event.setCanceled(true);
        List<Target> machines = ModData.knownTargets();
        switch (id) {
            case BTN_ENCODE -> {
                if (EncodeRunner.running()) EncodeRunner.stop("cancelled.");
                else EncodeRunner.start();
            }
            case BTN_PREV -> selectedMachine--;
            case BTN_NEXT -> selectedMachine++;
            case BTN_MACHINE -> {
                Target m = selected(machines);
                if (m != null && GuiScreen.isShiftKeyDown()) {
                    int n = ModData.getBindings(m)
                        .size();
                    ModData.unbind(m);
                    Chat.info("Unbound " + m.longName() + " from " + n + " interface(s).");
                }
            }
            case BTN_BIND -> {
                if (lastHovered == null) Chat.warn("Hover over a pattern slot of the interface you want first.");
                else bindSelected(lastHovered);
            }
            case BTN_UPLOAD -> {
                if (event.gui instanceof GuiInterfaceTerminal gui) {
                    if (!UploadRunner.running()) UploadRunner.start(gui);
                }
            }
            case BTN_AUTO -> {
                if (!(event.gui instanceof GuiInterfaceTerminal gui)) return;
                if (GuiScreen.isShiftKeyDown()) {
                    int n = ModData.clearDenied();
                    ModData.save();
                    Chat.info("Auto-bind: forgot " + n + " denied guess(es) for this world.");
                } else if (UploadRunner.running()) {
                    Chat.warn("Wait for the upload to finish first.");
                } else if (!InterfaceTerminalAccess.available()) {
                    Chat.warn("This AE2 version's Interface Terminal isn't supported, so auto-bind is disabled.");
                } else {
                    Minecraft.getMinecraft()
                        .displayGuiScreen(new GuiAutoBind(gui, AutoBind.suggest(gui)));
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    public void onDraw(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (!(event.gui instanceof GuiContainer)) return;
        List<?> buttons = ReflectionHelper.getPrivateValue(GuiScreen.class, event.gui, "buttonList", "field_146292_n");
        Target m = selected(ModData.knownTargets());
        for (Object o : buttons) {
            GuiButton b = (GuiButton) o;
            switch (b.id) {
                case BTN_ENCODE -> b.displayString = EncodeRunner.running() ? "Stop encoding"
                    : "Encode queue (" + ModData.queue.size() + ")";
                case BTN_MACHINE -> b.displayString = m == null ? "(no machines)"
                    : (ModData.isBound(m) ? EnumChatFormatting.GREEN : EnumChatFormatting.YELLOW) + trim(m.machine, 12)
                        + EnumChatFormatting.GRAY
                        + " c"
                        + m.circuit;
                case BTN_UPLOAD -> b.displayString = "Upload (" + ModData.pending.size() + ")";
                case BTN_PREV, BTN_NEXT, BTN_BIND -> b.enabled = m != null;
                case BTN_AUTO -> b.enabled = !UploadRunner.running();
                default -> {}
            }
        }
    }

    @SubscribeEvent
    public void onDrawPost(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!(event.gui instanceof GuiContainer gui)) return;
        Minecraft mc = Minecraft.getMinecraft();
        String line = null;
        if (gui instanceof GuiPatternTerm) {
            // Next to the Encode button, so it never runs underneath it.
            List<?> buttons = ReflectionHelper.getPrivateValue(GuiScreen.class, gui, "buttonList", "field_146292_n");
            int guiLeft = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiLeft", "field_147003_i");
            for (Object o : buttons) {
                GuiButton b = (GuiButton) o;
                if (b.id == BTN_ENCODE && !EncodeRunner.status.isEmpty()) {
                    if (b.xPosition + b.width <= guiLeft) {
                        // Button is left of the terminal: wrap the status underneath it, within the gap.
                        int w = Math.max(b.width, guiLeft - b.xPosition - 4);
                        int ty = b.yPosition + b.height + 3;
                        for (Object s : mc.fontRenderer.listFormattedStringToWidth(EncodeRunner.status, w)) {
                            mc.fontRenderer.drawStringWithShadow((String) s, b.xPosition, ty, 0xFFFFFF);
                            ty += 10;
                        }
                        return;
                    }
                    mc.fontRenderer.drawStringWithShadow(
                        EncodeRunner.status,
                        b.xPosition + b.width + 4,
                        b.yPosition + 4,
                        0xFFFFFF);
                    return;
                }
            }
            line = EncodeRunner.status;
        } else if (gui instanceof GuiInterfaceTerminal) {
            Target m = selected(ModData.knownTargets());
            if (UploadRunner.running() || !UploadRunner.status.isEmpty()) line = UploadRunner.status;
            if (m != null) {
                String bound = ModData.describeBindings(m);
                String bindText = bound == null
                    ? "not bound - hover an interface's pattern slot and press "
                        + Keyboard.getKeyName(BIND.getKeyCode())
                        + " (or click Bind)"
                    : "-> " + bound
                        + " ("
                        + Keyboard.getKeyName(BIND.getKeyCode())
                        + " on another interface adds it, on a bound one removes it)";
                String hover = lastHovered == null ? "" : "   [last hovered: " + trim(lastHovered.name, 24) + "]";
                String l2 = EnumChatFormatting.GRAY + m.longName() + " " + bindText + hover;
                mc.fontRenderer.drawStringWithShadow(l2, 2, gui.height - 10, 0xFFFFFF);
                if (line == null || line.isEmpty()) return;
                mc.fontRenderer.drawStringWithShadow(line, 2, gui.height - 20, 0xFFFFFF);
                return;
            }
        }
        if (line != null && !line.isEmpty()) mc.fontRenderer.drawStringWithShadow(line, 2, gui.height - 10, 0xFFFFFF);
    }

    private static Target selected(List<Target> machines) {
        if (machines.isEmpty()) return null;
        selectedMachine = Math.floorMod(selectedMachine, machines.size());
        return machines.get(selectedMachine);
    }

    private static void bindSelected(InterfaceTerminalAccess.Entry entry) {
        Target m = selected(ModData.knownTargets());
        if (m == null) {
            Chat.warn("No machines known yet. Queue some recipes first.");
            return;
        }
        InterfaceRef ref = entry.toRef();
        ref = new InterfaceRef(
            ref.x,
            ref.y,
            ref.z,
            ref.dim,
            ref.side,
            EnumChatFormatting.getTextWithoutFormattingCodes(ref.name));
        // A machine can have several interfaces: binding adds this one, and binding a bound one again removes it.
        if (ModData.isBoundTo(m, ref)) {
            ModData.unbind(m, ref);
            Chat.info("Removed " + ref.describe() + " from " + m.longName() + count(m) + ".");
        } else {
            ModData.bind(m, ref);
            Chat.info("Bound " + m.longName() + " to " + ref.describe() + count(m) + ".");
        }
    }

    private static String count(Target m) {
        int n = ModData.getBindings(m)
            .size();
        return n == 1 ? "" : " (" + n + " interfaces now)";
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        s = EnumChatFormatting.getTextWithoutFormattingCodes(s);
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    // ---------------------------------------------------------------- NEI key hook (Pick key)

    @Override
    public boolean lastKeyTyped(GuiContainer gui, char keyChar, int keyID) {
        if (keyID != PICK.getKeyCode() || keyID <= 0) return false;
        BookmarkPicker.Result res = BookmarkPicker.pick(GuiScreen.isShiftKeyDown());
        if (res.hoveredSomething) {
            int added = ModData.addAll(res.recipes);
            int dupes = res.recipes.size() - added;
            int made = 0;
            for (QueuedRecipe r : res.recipes) if (KnownPatterns.alreadyMadeBy(r) != null) made++;
            Chat.info(
                "Queued " + added
                    + " recipe(s)"
                    + (dupes > 0 ? ", " + dupes + " already queued" : "")
                    + (made > 0 ? ", " + made + " already craftable (will be skipped)" : "")
                    + (res.unresolved > 0 ? ", " + res.unresolved + " couldn't be found in NEI" : "")
                    + ".");
        }
        openEditor(gui);
        return true;
    }

    public static void openEditor(GuiContainer from) {
        boolean backToInventory = from instanceof GuiInventory || from instanceof GuiContainerCreative;
        Minecraft.getMinecraft()
            .displayGuiScreen(new GuiQueueEditor(backToInventory));
    }

    @Override
    public boolean keyTyped(GuiContainer gui, char keyChar, int keyCode) {
        return false;
    }

    @Override
    public void onKeyTyped(GuiContainer gui, char keyChar, int keyID) {}

    @Override
    public boolean mouseClicked(GuiContainer gui, int mousex, int mousey, int button) {
        return false;
    }

    @Override
    public void onMouseClicked(GuiContainer gui, int mousex, int mousey, int button) {}

    @Override
    public void onMouseUp(GuiContainer gui, int mousex, int mousey, int button) {}

    @Override
    public boolean mouseScrolled(GuiContainer gui, int mousex, int mousey, int scrolled) {
        return false;
    }

    @Override
    public void onMouseScrolled(GuiContainer gui, int mousex, int mousey, int scrolled) {}

    @Override
    public void onMouseDragged(GuiContainer gui, int mousex, int mousey, int button, long heldTime) {}
}
