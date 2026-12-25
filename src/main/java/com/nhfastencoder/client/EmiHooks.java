package com.nhfastencoder.client;

import dev.emi.emi.api.EmiExclusionArea;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.registry.EmiExclusionAreas;
import dev.emi.emi.runtime.EmiReloadManager;
import net.minecraft.client.gui.screens.Screen;

/**
 * Keeps EMI's item lists clear of the panel beside the terminals. Added directly instead of through an EMI plugin,
 * because GregTech Odyssey only loads the plugins listed in its config.
 */
public class EmiHooks {

    private static final EmiExclusionArea<Screen> AREA = (screen, out) -> {
        for (TerminalPanel p : ClientEvents.panels(screen)) {
            out.accept(new Bounds(p.getX() - 2, p.getY() - 2, p.getWidth() + 4, p.getHeight() + 4));
        }
    };

    /** EMI forgets the area whenever it reloads, so this is called while a terminal is open. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static void ensureRegistered() {
        if (!EmiReloadManager.isLoaded() || EmiExclusionAreas.generic.contains(AREA)) return;
        ((java.util.List) EmiExclusionAreas.generic).add(AREA);
        AutoBind.forgetMachines(); // the machine list came from EMI's previous recipes
    }
}
