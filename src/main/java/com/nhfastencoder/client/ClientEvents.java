package com.nhfastencoder.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.GuiScreenEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import appeng.client.gui.implementations.GuiPatternTerm;
import codechicken.nei.NEICPH;
import codechicken.nei.guihook.IContainerInputHandler;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiRecipeButton;
import codechicken.nei.recipe.Recipe;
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
    private static final int BTN_EDIT = 0x5BA1;
    private static final int BTN_MACHINE = 0x5BA2;
    private static final int BTN_BIND = 0x5BA3;
    private static final int BTN_UPLOAD = 0x5BA4;
    private static final int BTN_AUTO = 0x5BA5;
    private static final int BTN_CHECK = 0x5BA6;
    private static final int PANEL = 0x5BA7;

    /** The interface clicked in the Interface Terminal's list; Bind binds it. */
    private static InterfaceRef selectedIface;
    /** One of its pattern slots to point out, or -1. */
    private static int selectedSlot = -1;
    /** Set to scroll to the selected interface once the terminal is open again. */
    private static boolean scrollToSelected;
    private static boolean bindWasDown, clickWasDown;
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
            if (scrollToSelected) {
                scrollToSelected = false;
                if (!InterfaceTerminalAccess.scrollTo(gui, selectedIface))
                    Chat.info("The terminal is hiding that interface: " + selectedIface.describe() + ".");
            }
            // Keep the list of what the system can already craft up to date while the terminal is open.
            if (scanTimer++ % 20 == 5 && KnownPatterns.scan(gui)) ModData.save();
            // Polled rather than typed, because AE2's terminal does not pass every key on.
            boolean down = BIND.getKeyCode() > 0 && Keyboard.isKeyDown(BIND.getKeyCode());
            if (down && !bindWasDown) {
                // The interface under the mouse, otherwise the selected one.
                InterfaceTerminalAccess.Entry h = InterfaceTerminalAccess.hovered(gui);
                if (h == null) h = InterfaceTerminalAccess.find(gui, selectedIface);
                if (h != null) bindSelected(h);
            }
            bindWasDown = down;
        } else {
            // These return to the same terminal, so keep the selection while they are open.
            if (!(mc.currentScreen instanceof UiScreen) && !(mc.currentScreen instanceof GuiRecipe)) {
                selectedIface = null;
                selectedSlot = -1;
                scrollToSelected = false;
            }
            bindWasDown = false;
            clickWasDown = false;
            scanTimer = 0;
        }
    }

    // ---------------------------------------------------------------- buttons

    @SubscribeEvent
    public void onInitGui(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.gui instanceof GuiContainer gui)) return;
        if (gui instanceof GuiPatternTerm) {
            int[] p = placeLeft(gui, 92);
            if (p != null) {
                int x = p[0] + 5, y = p[1], w = p[2] - 10;
                event.buttonList.add(new TerminalPanel(PANEL, p[0], y, p[2], 92, 61));
                event.buttonList.add(new FlatButton(BTN_ENCODE, x, y + 21, w, 17, "", FlatButton.Kind.PRIMARY));
                event.buttonList.add(new FlatButton(BTN_EDIT, x, y + 41, w, 16, "", FlatButton.Kind.NORMAL));
            } else {
                p = place(gui, 184, true);
                event.buttonList.add(new FlatButton(BTN_ENCODE, p[0], p[1], 110, 16, "", FlatButton.Kind.PRIMARY));
                event.buttonList.add(new FlatButton(BTN_EDIT, p[0] + 112, p[1], 72, 16, "", FlatButton.Kind.NORMAL));
            }
        } else if (gui instanceof GuiInterfaceTerminal) {
            int[] p = placeLeft(gui, 161);
            if (p != null) {
                int x = p[0] + 5, y = p[1], w = p[2] - 10;
                event.buttonList.add(new TerminalPanel(PANEL, p[0], y, p[2], 161, 130));
                event.buttonList.add(new TerminalPanel.MachineButton(BTN_MACHINE, x, y + 21, w, 26));
                event.buttonList.add(new FlatButton(BTN_BIND, x, y + 50, w, 16, "", FlatButton.Kind.NORMAL));
                event.buttonList.add(new FlatButton(BTN_UPLOAD, x, y + 69, w, 17, "", FlatButton.Kind.PRIMARY));
                event.buttonList.add(new FlatButton(BTN_AUTO, x, y + 89, w, 16, "Auto-bind", FlatButton.Kind.NORMAL));
                event.buttonList
                    .add(new FlatButton(BTN_CHECK, x, y + 108, w, 16, "Check patterns", FlatButton.Kind.NORMAL));
            } else {
                // Not enough room on the left: one row above (or below) the terminal.
                p = place(gui, 318, false);
                int x = p[0], y = p[1];
                event.buttonList.add(new TerminalPanel.MachineButton(BTN_MACHINE, x, y, 102, 16));
                event.buttonList.add(new FlatButton(BTN_BIND, x + 104, y, 50, 16, "", FlatButton.Kind.NORMAL));
                event.buttonList.add(new FlatButton(BTN_UPLOAD, x + 156, y, 64, 16, "", FlatButton.Kind.PRIMARY));
                event.buttonList.add(new FlatButton(BTN_AUTO, x + 222, y, 54, 16, "Auto-bind", FlatButton.Kind.NORMAL));
                event.buttonList.add(new FlatButton(BTN_CHECK, x + 278, y, 40, 16, "Check", FlatButton.Kind.NORMAL));
            }
        }
    }

    /**
     * To the left of the GUI, {@link ModConfig#buttonGap} pixels away from it and level with its top. The gap shrinks
     * on narrow screens, but not below 20 pixels, so AE2's own side buttons stay clear; then the panel itself gets
     * narrower. Returns {x, y, width}, or null if even that won't fit.
     */
    private static int[] placeLeft(GuiContainer gui, int height) {
        int left = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiLeft", "field_147003_i");
        int top = ReflectionHelper.getPrivateValue(GuiContainer.class, gui, "guiTop", "field_147009_r");
        int gap = ModConfig.buttonGap;
        int width = Math.min(TerminalPanel.W, left - Math.min(gap, 20) - 2);
        if (width < TerminalPanel.MIN_W) return null;
        int x = Math.max(2, left - gap - width);
        int y = Math.max(0, Math.min(top, gui.height - height));
        return new int[] { x, y, width };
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
        return new int[] { Math.max(0, Math.min(left, gui.width - width)), y };
    }

    @SubscribeEvent
    public void onAction(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        int id = event.button.id;
        if (id < BTN_ENCODE || id > BTN_CHECK) return;
        event.setCanceled(true);
        switch (id) {
            case BTN_ENCODE -> {
                if (EncodeRunner.running()) EncodeRunner.stop("cancelled.");
                else EncodeRunner.start();
            }
            case BTN_EDIT -> openEditor((GuiContainer) event.gui);
            case BTN_MACHINE -> {
                if (!(event.gui instanceof GuiInterfaceTerminal gui)) return;
                if (UploadRunner.running()) {
                    Chat.warn("Wait for the upload to finish first.");
                } else if (!InterfaceTerminalAccess.available()) {
                    Chat.warn("This AE2 version's Interface Terminal isn't supported, so binding is disabled.");
                } else {
                    Minecraft.getMinecraft()
                        .displayGuiScreen(new GuiBindings(gui, InterfaceTerminalAccess.entries(gui), selectedIface));
                }
            }
            case BTN_BIND -> {
                InterfaceTerminalAccess.Entry e = event.gui instanceof GuiInterfaceTerminal gui
                    ? InterfaceTerminalAccess.find(gui, selectedIface)
                    : null;
                if (e == null) Chat.warn("Click the interface you want in the list first.");
                else bindSelected(e);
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
                        .displayGuiScreen(new GuiAutoBind(gui, AutoBind.suggest(InterfaceTerminalAccess.entries(gui))));
                }
            }
            case BTN_CHECK -> {
                if (!(event.gui instanceof GuiInterfaceTerminal gui)) return;
                if (!InterfaceTerminalAccess.available()) {
                    Chat.warn("This AE2 version's Interface Terminal isn't supported, so patterns can't be checked.");
                } else {
                    Minecraft.getMinecraft()
                        .displayGuiScreen(new GuiCheckup(gui, new Checkup(InterfaceTerminalAccess.entries(gui))));
                }
            }
            default -> {}
        }
    }

    /** Selects an interface (and one of its slots, unless -1) and scrolls to it when the terminal is back. */
    public static void show(InterfaceRef ref, int slot) {
        selectedIface = ref;
        selectedSlot = slot;
        scrollToSelected = true;
    }

    /** Adds the queue button to each recipe NEI shows, above its own buttons. */
    @SubscribeEvent
    public void onRecipeButtons(GuiRecipeButton.UpdateRecipeButtonsEvent.Post event) {
        int x = Math.min(166, event.recipeWidget.w) - GuiRecipeButton.BUTTON_WIDTH;
        int y = event.recipeWidget.h - 6;
        for (GuiRecipeButton b : event.buttonList) {
            if (b.xPosition + b.width > x && b.xPosition < x + GuiRecipeButton.BUTTON_WIDTH)
                y = Math.min(y, b.yPosition - 1);
        }
        y -= GuiRecipeButton.BUTTON_HEIGHT;
        if (y < 0) {
            // A low recipe with no room above them: to the left of the lowest one.
            y = event.recipeWidget.h - 6 - GuiRecipeButton.BUTTON_HEIGHT;
            x -= GuiRecipeButton.BUTTON_WIDTH + 1;
        }
        event.buttonList.add(new QueueRecipeButton(event.recipeWidget.getRecipeHandlerRef(), x, y));
    }

    @SubscribeEvent
    public void onDraw(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (!(event.gui instanceof GuiContainer)) return;
        if (event.gui instanceof GuiInterfaceTerminal gui) InterfaceTerminalAccess.resetPositions(gui);
        if (!(event.gui instanceof GuiPatternTerm) && !(event.gui instanceof GuiInterfaceTerminal)) return;
        for (Object o : buttons(event.gui)) {
            if (o instanceof TerminalPanel p) {
                boolean upload = event.gui instanceof GuiInterfaceTerminal;
                String s = upload ? UploadRunner.status : EncodeRunner.status;
                p.status = !s.isEmpty() ? s : upload ? uploadHint() : encodeHint();
                p.statusColor = s.isEmpty() ? Ui.MUTED : Ui.TEXT;
                continue;
            }
            GuiButton b = (GuiButton) o;
            switch (b.id) {
                case BTN_ENCODE -> {
                    int n = ModData.queue.size();
                    b.displayString = EncodeRunner.running() ? "Stop encoding" : "Encode " + Ui.plural(n, "recipe");
                    b.enabled = n > 0 || EncodeRunner.running();
                }
                case BTN_EDIT -> {
                    b.displayString = "Edit queue";
                    b.enabled = !EncodeRunner.running();
                }
                case BTN_BIND -> {
                    Target m = Selection.orDefault();
                    boolean narrow = b.width < 100;
                    String name = selectedIface == null || narrow ? ""
                        : selectedIface.name.isEmpty() ? " interface" : " " + selectedIface.name;
                    boolean bound = m != null && selectedIface != null && ModData.isBoundTo(m, selectedIface);
                    b.displayString = selectedIface == null && !narrow ? "Click an interface"
                        : bound ? "Unbind" + name : narrow ? "Bind" : "Bind to" + name;
                    b.enabled = m != null && selectedIface != null;
                }
                case BTN_UPLOAD -> {
                    int n = ModData.pending.size();
                    b.displayString = b.width < 100 ? "Upload (" + n + ")" : "Upload " + Ui.plural(n, "pattern");
                    b.enabled = n > 0 && !UploadRunner.running();
                }
                case BTN_AUTO, BTN_CHECK -> b.enabled = !UploadRunner.running();
                default -> {}
            }
        }
    }

    private static List<?> buttons(GuiScreen gui) {
        return ReflectionHelper.getPrivateValue(GuiScreen.class, gui, "buttonList", "field_146292_n");
    }

    private static String encodeHint() {
        if (ModData.queue.isEmpty()) return "Pick recipes from your NEI bookmarks to queue them.";
        int missing = Missing.count();
        if (missing > 0) return Ui.plural(missing, "ingredient") + " without a pattern. Edit the queue to see them.";
        return "Edit the queue to drop outputs or multiply recipes.";
    }

    /** What to do next in the Interface Terminal. */
    private static String uploadHint() {
        int unbound = 0;
        for (Target t : ModData.knownTargets()) if (ModData.routes(t)
            .isEmpty()) unbound++;
        if (unbound > 0) return Ui.plural(unbound, "machine") + " to bind. Click the machine above to choose.";
        return ModData.pending.isEmpty() ? "Nothing waiting to upload." : "Everything is bound and ready to upload.";
    }

    @SubscribeEvent
    public void onDrawPost(GuiScreenEvent.DrawScreenEvent.Post event) {
        GuiScreen gui = event.gui;
        String line;
        if (gui instanceof GuiPatternTerm) {
            line = EncodeRunner.status;
        } else if (gui instanceof GuiInterfaceTerminal term) {
            selectAndHighlight(term, event.mouseX, event.mouseY);
            line = UploadRunner.status;
        } else return;
        // The panel shows the status; without it (no room beside the terminal) it goes to the bottom of the screen.
        for (Object o : buttons(gui)) if (o instanceof TerminalPanel) return;
        if (!line.isEmpty())
            Minecraft.getMinecraft().fontRenderer.drawStringWithShadow(line, 2, gui.height - 10, 0xFFFFFF);
    }

    /**
     * Selects the interface under the mouse when the left button goes down over the list, and outlines the selected
     * one. Polled rather than hooked: AE2 handles clicks on pattern slots itself and passes nothing on, and the click
     * still does whatever AE2 does with it.
     */
    private static void selectAndHighlight(GuiInterfaceTerminal gui, int mx, int my) {
        boolean down = Mouse.isButtonDown(0);
        if (down && !clickWasDown) {
            InterfaceTerminalAccess.Entry e = InterfaceTerminalAccess.at(gui, mx, my);
            if (e != null) {
                selectedIface = e.toCleanRef();
                selectedSlot = -1;
            }
        }
        clickWasDown = down;

        InterfaceTerminalAccess.Entry selected = InterfaceTerminalAccess.find(gui, selectedIface);
        int[] b = InterfaceTerminalAccess.bounds(gui, selected);
        if (b == null) return;
        // Items are drawn at a raised z with depth testing on; switch it off so the outline sits on top.
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        int fill = 0x304FC27B, edge = Ui.GREEN;
        outline(b, fill, edge);
        int[] s = InterfaceTerminalAccess.slotBounds(gui, selected, selectedSlot);
        if (s != null) outline(s, 0x40E9B44C, Ui.AMBER);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1f, 1f, 1f, 1f);
    }

    private static void outline(int[] b, int fill, int edge) {
        Gui.drawRect(b[0], b[1], b[2], b[3], fill);
        Gui.drawRect(b[0], b[1], b[0] + 1, b[3], edge);
        Gui.drawRect(b[2] - 1, b[1], b[2], b[3], edge);
        Gui.drawRect(b[0], b[1], b[2], b[1] + 1, edge);
        Gui.drawRect(b[0], b[3] - 1, b[2], b[3], edge);
    }

    private static void bindSelected(InterfaceTerminalAccess.Entry entry) {
        Target m = Selection.orDefault();
        if (m == null) {
            Chat.warn("No machines known yet. Queue some recipes first.");
            return;
        }
        InterfaceRef ref = entry.toCleanRef();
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

    // ---------------------------------------------------------------- NEI key hook (Pick key)

    @Override
    public boolean lastKeyTyped(GuiContainer gui, char keyChar, int keyID) {
        if (keyID != PICK.getKeyCode() || keyID <= 0) return false;
        BookmarkPicker.Result res = BookmarkPicker.pick(GuiScreen.isShiftKeyDown());
        if (!res.hoveredSomething && gui instanceof GuiRecipe<?>recipes) {
            QueuedRecipe r = hoveredRecipe(recipes);
            if (r != null) {
                res.hoveredSomething = true;
                res.recipes.add(r);
            }
        }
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
                    + (Missing.count() > 0 ? ", " + Ui.plural(Missing.count(), "ingredient") + " without a pattern"
                        : "")
                    + (res.unresolved > 0 ? ", " + res.unresolved + " couldn't be found in NEI" : "")
                    + ".");
        }
        openEditor(gui);
        return true;
    }

    /** The recipe in NEI's recipe window whose result is under the mouse. */
    private static QueuedRecipe hoveredRecipe(GuiRecipe<?> gui) {
        Recipe focused = gui.getFocusedRecipe();
        if (focused == null) return null;
        for (int i : gui.getRecipeIndices()) {
            if (Recipe.of(gui.getHandler(), i)
                .getRecipeId()
                .equals(focused.getRecipeId())) return RecipeCapture.capture(gui.getHandler(), i);
        }
        return null;
    }

    public static void openEditor(GuiContainer from) {
        if (from instanceof GuiRecipe<?>recipes) {
            // Go by the screen NEI was opened from.
            if (recipes.getFirstScreenGeneral() instanceof GuiQueueEditor editor) {
                Minecraft.getMinecraft()
                    .displayGuiScreen(editor);
                NEICPH.sendRequestContainer();
                return;
            }
            from = recipes.getFirstScreen();
        }
        boolean backToInventory = from instanceof GuiInventory || from instanceof GuiContainerCreative;
        boolean terminal = from instanceof GuiPatternTerm || from instanceof GuiInterfaceTerminal;
        Minecraft.getMinecraft()
            .displayGuiScreen(new GuiQueueEditor(terminal ? from : null, backToInventory));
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
