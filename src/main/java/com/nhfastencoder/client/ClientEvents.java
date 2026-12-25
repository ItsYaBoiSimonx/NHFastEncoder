package com.nhfastencoder.client;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import appeng.client.gui.AEBaseScreen;
import appeng.menu.me.common.MEStorageMenu;
import dev.emi.emi.api.EmiApi;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Adds the panels to the terminals, handles the keys and drives the runners. */
public class ClientEvents {

    private static final String CATEGORY = "key.categories.nhfastencoder";
    public static final KeyMapping PICK = new KeyMapping(
        "key.nhfastencoder.pick",
        KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_Y),
        CATEGORY);
    public static final KeyMapping BIND = new KeyMapping(
        "key.nhfastencoder.bind",
        KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_B),
        CATEGORY);

    private static final int ENCODE_H = 92, UPLOAD_H = 142;

    /** The terminal the panels below belong to. */
    private static Screen owner;
    private static final List<TerminalPanel> panels = new ArrayList<>();
    /** False if there is no room for the panels, so only their buttons show, above or below the terminal. */
    private static boolean roomy;
    private static FlatButton encode, edit, machine, bind, upload, auto;
    /** The provider clicked in the terminal's list; Bind binds it. */
    private static ProviderRef selected;
    private static int scanTimer;

    /** The panels on this screen, for EMI to keep clear of. */
    public static List<TerminalPanel> panels(Screen screen) {
        return screen == owner && roomy ? panels : List.of();
    }

    private static boolean encodes(Screen s) {
        return s instanceof AbstractContainerScreen<?> c && EncodeTerminal.isTerminal(c.getMenu());
    }

    // ---------------------------------------------------------------- ticks

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        EncodeRunner.tick();
        UploadRunner.tick();
        Minecraft mc = Minecraft.getInstance();
        // Keep what the network can already craft up to date while a terminal shows it.
        if (mc.player == null || scanTimer++ % 20 != 0) return;
        if (mc.player.containerMenu instanceof MEStorageMenu m) KnownPatterns.update(m.getClientRepo());
        else if (encodes(mc.screen)) {
            EncodeTerminal t = EncodeTerminal.of(mc.player.containerMenu);
            if (t != null) KnownPatterns.update(t.repo());
        }
    }

    // ---------------------------------------------------------------- panels

    @SubscribeEvent
    public void onOpening(ScreenEvent.Opening event) {
        ModData.ensureLoaded();
        // Our own screens return to the same terminal, so keep the selection while they are open.
        if (!(event.getNewScreen() instanceof UiScreen) && !(event.getCurrentScreen() instanceof UiScreen)) selected = null;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> gui)) return;
        boolean enc = encodes(gui), acc = ProviderAccess.isTerminal(gui);
        if (!enc && !acc) return;
        owner = gui;
        panels.clear();
        encode = edit = machine = bind = upload = auto = null;
        List<GuiEventListener> add = new ArrayList<>();
        if (enc) {
            panels.add(new TerminalPanel(ENCODE_H, 61, false));
            encode = button(FlatButton.Kind.PRIMARY, ClientEvents::toggleEncode);
            edit = button(FlatButton.Kind.NORMAL, () -> openEditor(gui));
            add.addAll(List.of(encode, edit));
        }
        if (acc) {
            panels.add(new TerminalPanel(UPLOAD_H, 111, true));
            machine = new TerminalPanel.MachineButton(0, 0, 0, 0, () -> openBindings(gui));
            bind = button(FlatButton.Kind.NORMAL, () -> bindSelected(gui));
            upload = button(FlatButton.Kind.PRIMARY, () -> startUpload(gui));
            auto = button(FlatButton.Kind.NORMAL, () -> autoBind(gui));
            add.addAll(List.of(machine, bind, upload, auto));
        }
        layout(gui);
        add.addAll(0, panels);
        for (TerminalPanel panel : panels) add.add(new TerminalPanel.Backstop(panel));
        for (GuiEventListener l : add) event.addListener(l);
        EmiHooks.ensureRegistered();
    }

    private static FlatButton button(FlatButton.Kind kind, Runnable action) {
        return new FlatButton(0, 0, 0, 0, "", kind, action);
    }

    private static void put(AbstractWidget w, int x, int y, int width, int height) {
        w.setX(x);
        w.setY(y);
        w.setWidth(width);
        w.setHeight(height);
    }

    private static void layout(AbstractContainerScreen<?> gui) {
        int[] p = place(gui, encode != null, upload != null);
        roomy = p != null;
        for (TerminalPanel panel : panels) panel.visible = roomy;
        if (roomy) layoutPanels(p);
        else layoutRows(gui);
    }

    /** Puts the panels, one below the other, and their buttons at {x, y, width}. */
    private static void layoutPanels(int[] p) {
        int x = p[0] + 5, y = p[1], w = p[2] - 10;
        for (TerminalPanel panel : panels) {
            put(panel, p[0], y, p[2], panel.getHeight());
            if (panel.upload) {
                put(machine, x, y + 21, w, 26);
                put(bind, x, y + 50, w, 16);
                put(upload, x, y + 69, w, 17);
                put(auto, x, y + 89, w, 16);
            } else {
                put(encode, x, y + 21, w, 17);
                put(edit, x, y + 41, w, 16);
            }
            y += panel.getHeight() + 4;
        }
    }

    /** Not enough room on the left: rows above or below the terminal. */
    private static void layoutRows(AbstractContainerScreen<?> gui) {
        if (encode != null) {
            int[] p = placeRow(gui, true);
            put(encode, p[0], p[1], 110, 16);
            put(edit, p[0] + 112, p[1], 72, 16);
        }
        if (upload != null) {
            int[] p = placeRow(gui, false);
            put(machine, p[0], p[1], 124, 16);
            put(bind, p[0] + 126, p[1], 60, 16);
            put(upload, p[0] + 188, p[1], 64, 16);
            put(auto, p[0] + 254, p[1], 60, 16);
        }
    }

    /**
     * What the panels must not cover, as {x, y, width, height}: parts of the terminal outside its window, such as the
     * movable windows of the 2-in-1 terminal, and buttons of the terminal and of other mods.
     */
    private static List<int[]> obstacles(AbstractContainerScreen<?> gui) {
        List<int[]> out = new ArrayList<>();
        int left = gui.getGuiLeft();
        if (gui instanceof AEBaseScreen<?> s) for (Rect2i z : s.getExclusionZones())
            if (z.getX() < left) out.add(new int[] { z.getX(), z.getY(), z.getWidth(), z.getHeight() });
        for (GuiEventListener c : gui.children()) {
            if (!(c instanceof AbstractWidget w) || !w.visible || w.getX() >= left || w.getWidth() <= 0 || w.getHeight() <= 0) continue;
            if (w instanceof FlatButton || w instanceof TerminalPanel) continue;
            // Very large widgets are backgrounds.
            if (w.getWidth() * w.getHeight() < gui.width * gui.height / 6)
                out.add(new int[] { w.getX(), w.getY(), w.getWidth(), w.getHeight() });
        }
        return out;
    }

    /**
     * To the left of the terminal, as far away as the settings say and level with its top, or the nearest place to that
     * where nothing is in the way. If there is none, the panel gets narrower. Returns {x, y, width}, or null if even
     * that won't fit.
     */
    private static int[] place(AbstractContainerScreen<?> gui, boolean enc, boolean acc) {
        int height = (enc ? ENCODE_H : 0) + (acc ? UPLOAD_H : 0) + (enc && acc ? 4 : 0);
        int left = gui.getGuiLeft(), gap = Settings.BUTTON_GAP.get();
        List<int[]> taken = obstacles(gui);
        for (int width : new int[] { TerminalPanel.W, 134, TerminalPanel.MIN_W }) {
            int wantX = Math.max(2, left - gap - width), wantY = Math.max(0, Math.min(gui.getGuiTop(), gui.height - height));
            int[] best = null;
            int bestCost = Integer.MAX_VALUE;
            for (int x = 0; x <= left - 2 - width; x += x < wantX ? Math.min(4, wantX - x) : 4) {
                for (int y = 0; y <= gui.height - height; y += y < wantY ? Math.min(4, wantY - y) : 4) {
                    int cost = Math.abs(x - wantX) + Math.abs(y - wantY);
                    if (cost < bestCost && free(taken, x, y, width, height)) {
                        best = new int[] { x, y, width };
                        bestCost = cost;
                    }
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    private static boolean free(List<int[]> taken, int x, int y, int w, int h) {
        for (int[] t : taken) if (x < t[0] + t[2] + 2 && t[0] < x + w + 2 && y < t[1] + t[3] + 2 && t[1] < y + h + 2) return false;
        return true;
    }

    /** Below or above the terminal if there is room, otherwise at the top of the screen. */
    private static int[] placeRow(AbstractContainerScreen<?> gui, boolean preferBelow) {
        int top = gui.getGuiTop(), bottom = top + gui.getYSize();
        boolean above = top >= 18, below = bottom + 18 <= gui.height;
        int y = (preferBelow ? below : !above && below) ? bottom + 1 : above ? top - 17 : 1;
        return new int[] { Math.max(0, gui.getGuiLeft()), y };
    }

    /**
     * Makes way when something gets under the panels, once the mouse button is up. The 2-in-1 terminal puts its windows
     * in place only after it opened, and some mods size their buttons when they first draw them.
     */
    private static void makeWay() {
        if (Minecraft.getInstance().mouseHandler.isLeftPressed()) return;
        AbstractContainerScreen<?> gui = (AbstractContainerScreen<?>) owner;
        boolean fine = true;
        if (roomy) {
            List<int[]> taken = obstacles(gui);
            for (TerminalPanel p : panels) fine &= free(taken, p.getX(), p.getY(), p.getWidth(), p.getHeight());
        }
        boolean wide = roomy && panels.get(0)
            .getWidth() == TerminalPanel.W;
        // If the panels are squeezed, see now and then whether there is more room.
        if (fine && (wide || scanTimer % 10 != 0)) return;
        layout(gui);
    }

    @SubscribeEvent
    public void onRenderPre(ScreenEvent.Render.Pre event) {
        if (event.getScreen() != owner) return;
        EmiHooks.ensureRegistered();
        makeWay();
        for (TerminalPanel p : panels) {
            String s = p.upload ? UploadRunner.status : EncodeRunner.status;
            p.status = !s.isEmpty() ? s : p.upload ? uploadHint() : encodeHint();
            p.statusColor = s.isEmpty() ? Ui.MUTED : Ui.TEXT;
        }
        if (encode != null) {
            int n = ModData.queue.size();
            encode.text(EncodeRunner.running() ? "Stop encoding" : "Encode " + Ui.plural(n, "recipe"));
            encode.active = n > 0 || EncodeRunner.running();
            edit.text("Edit queue");
            edit.active = !EncodeRunner.running();
        }
        if (upload != null) {
            Target m = Selection.orDefault();
            boolean narrow = bind.getWidth() < 100;
            String name = selected == null || narrow ? "" : selected.name.isEmpty() ? " provider" : " " + selected.name;
            boolean bound = m != null && selected != null
                && (ModData.isBoundTo(m, selected) || ModData.isBoundTo(AutoBind.meant(m, selected), selected));
            bind.text(
                selected == null && !narrow ? "Click a provider" : bound ? "Unbind" + name : narrow ? "Bind" : "Bind to" + name);
            bind.active = m != null && selected != null;
            int n = ModData.pending.size();
            upload.text(narrow ? "Upload (" + n + ")" : "Upload " + Ui.plural(n, "pattern"));
            upload.active = n > 0 && !UploadRunner.running();
            auto.text("Auto-bind");
            auto.active = machine.active = !UploadRunner.running();
        }
    }

    private static String encodeHint() {
        if (ModData.queue.isEmpty()) return "Hover an EMI favourite and press " + PICK.getTranslatedKeyMessage()
            .getString() + " to queue its recipe.";
        return "Edit the queue to drop outputs or multiply recipes.";
    }

    /** What to do next in the Pattern Access Terminal. */
    private static String uploadHint() {
        int unbound = 0;
        for (Target t : ModData.knownTargets()) if (ModData.routes(t)
            .isEmpty()) unbound++;
        if (unbound > 0) return Ui.plural(unbound, "machine") + " to bind. Click the machine above to choose.";
        return ModData.pending.isEmpty() ? "Nothing waiting to upload." : "Everything is bound and ready to upload.";
    }

    @SubscribeEvent
    public void onRenderPost(ScreenEvent.Render.Post event) {
        if (event.getScreen() != owner) return;
        var g = event.getGuiGraphics();
        Ui.begin(g);
        if (upload != null) {
            Ui.raise();
            for (int[] b : ProviderAccess.bounds((AbstractContainerScreen<?>) owner, selected)) {
                Ui.rect(b[0], b[1], b[2], b[3], 0x304FC27B);
                Ui.rect(b[0], b[1], 1, b[3], Ui.GREEN);
                Ui.rect(b[0] + b[2] - 1, b[1], 1, b[3], Ui.GREEN);
                Ui.rect(b[0], b[1], b[2], 1, Ui.GREEN);
                Ui.rect(b[0], b[1] + b[3] - 1, b[2], 1, Ui.GREEN);
            }
            Ui.lower();
        }
        // The panels show the status; without them (no room beside the terminal) it goes to the bottom of the screen.
        if (roomy) return;
        String line = upload == null || encode != null && EncodeRunner.running() ? EncodeRunner.status : UploadRunner.status;
        if (!line.isEmpty()) Ui.text(line, 2, owner.height - 10, 0xFFFFFFFF);
    }

    // ---------------------------------------------------------------- buttons

    private static void toggleEncode() {
        if (EncodeRunner.running()) EncodeRunner.stop("cancelled.");
        else EncodeRunner.start();
    }

    private static void startUpload(Screen gui) {
        if (!UploadRunner.running()) UploadRunner.start(gui);
    }

    /** Says why binding isn't possible right now, if so. */
    private static boolean busy(Screen gui) {
        if (UploadRunner.running()) Chat.warn("Wait for the upload to finish first.");
        else if (!ProviderAccess.available(gui)) Chat.warn("This terminal isn't supported, so binding is disabled.");
        else return false;
        return true;
    }

    private static void openBindings(Screen gui) {
        if (!busy(gui)) Minecraft.getInstance()
            .setScreen(new GuiBindings(gui, ProviderAccess.entries(gui), selected));
    }

    private static void autoBind(Screen gui) {
        if (Screen.hasShiftDown()) {
            int n = ModData.clearDenied();
            ModData.save();
            Chat.info("Auto-bind: forgot " + n + " denied guess(es) for this world.");
        } else if (!busy(gui)) {
            Minecraft.getInstance()
                .setScreen(new GuiAutoBind(gui, AutoBind.suggest(ProviderAccess.entries(gui))));
        }
    }

    private static void bindSelected(Screen gui) {
        if (selected == null) {
            Chat.warn("Click the provider you want in the list first.");
            return;
        }
        bind(selected);
    }

    private static void bind(ProviderRef ref) {
        Target m = Selection.orDefault();
        if (m == null) {
            Chat.warn("No machines known yet. Queue some recipes first.");
            return;
        }
        // A machine can have several providers: binding adds this one, and binding a bound one again removes it.
        boolean bound = ModData.isBoundTo(m, ref);
        Target meant = bound ? m : AutoBind.meant(m, ref);
        if (!meant.equals(m)) {
            // "Assembler -- all" takes every circuit, whichever one is selected.
            m = meant;
            Selection.set(m);
            bound = ModData.isBoundTo(m, ref);
        }
        if (bound) ModData.unbind(m, ref);
        else ModData.bind(m, ref);
        int n = ModData.getBindings(m)
            .size();
        Chat.info(
            (bound ? "Removed " + ref.describe() + " from " + m.longName() : "Bound " + m.longName() + " to " + ref.describe())
                + (n == 1 ? "" : " (" + n + " providers now)")
                + ".");
    }

    public static void openEditor(Screen from) {
        Minecraft.getInstance()
            .setScreen(new GuiQueueEditor(from));
    }

    // ---------------------------------------------------------------- mouse and keys

    /** Selects the provider under the mouse. The click still does whatever the terminal does with it. */
    @SubscribeEvent
    public void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != 0 || event.getScreen() != owner || upload == null) return;
        ProviderRef ref = ProviderAccess
            .at((AbstractContainerScreen<?>) owner, event.getMouseX(), event.getMouseY());
        if (ref == null) return;
        selected = ref;
        // Leave the search field, so the bind key works.
        owner.setFocused(null);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onKey(ScreenEvent.KeyPressed.Pre event) {
        Screen s = event.getScreen();
        if (s instanceof UiScreen || Minecraft.getInstance().player == null) return;
        int key = event.getKeyCode(), scan = event.getScanCode();
        // Ctrl+Y is EMI's own.
        if (Screen.hasControlDown() || Screen.hasAltDown()) return;
        if (PICK.matches(key, scan)) {
            if (typing(s)) return;
            if (pick(s)) event.setCanceled(true);
        } else if (BIND.matches(key, scan) && s == owner && upload != null && !typing(s)) {
            ProviderRef ref = ProviderAccess.at((AbstractContainerScreen<?>) s, mouseX(), mouseY());
            if (ref == null) ref = selected;
            if (ref == null) return;
            bind(ref);
            event.setCanceled(true);
        }
    }

    private static double mouseX() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.xpos() * mc.getWindow()
            .getGuiScaledWidth()
            / mc.getWindow()
                .getScreenWidth();
    }

    private static double mouseY() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.ypos() * mc.getWindow()
            .getGuiScaledHeight()
            / mc.getWindow()
                .getScreenHeight();
    }

    /**
     * True while a text field takes the keys. Terminals can focus their search field when they open, so an empty one
     * doesn't count while the mouse is over something in EMI.
     */
    private static boolean typing(Screen s) {
        if (EmiApi.isSearchFocused()) return true;
        GuiEventListener f = s.getFocused();
        for (int i = 0; i < 10 && f instanceof ContainerEventHandler c && c.getFocused() != null; i++) f = c.getFocused();
        if (!(f instanceof EditBox e) || !e.canConsumeInput()) return false;
        return !e.getValue()
            .isEmpty()
            || EmiApi.getHoveredStack((int) mouseX(), (int) mouseY(), false)
                .isEmpty();
    }

    /** Returns true if there was something to pick. */
    private static boolean pick(Screen s) {
        RecipePicker.Result res = RecipePicker.pick(s, mouseX(), mouseY(), Screen.hasShiftDown());
        // With nothing under the mouse the key just opens the queue.
        if (res.found) {
            int added = ModData.addAll(res.recipes), dupes = res.recipes.size() - added, made = 0;
            for (QueuedRecipe r : res.recipes) if (KnownPatterns.alreadyMadeBy(r) != null) made++;
            Chat.info(
                "Queued " + Ui.plural(added, "recipe")
                    + (dupes > 0 ? ", " + dupes + " already queued" : "")
                    + (made > 0 ? ", " + made + " already craftable (will be skipped)" : "")
                    + (res.unusable > 0 ? ", " + res.unusable + " without a recipe" : "")
                    + ".");
            if (res.recipes.isEmpty()) {
                if (res.unusable > 0) Chat.warn("Favourite an item from its recipe page in EMI, so it remembers the recipe.");
                return true;
            }
        }
        openEditor(s);
        return true;
    }
}
