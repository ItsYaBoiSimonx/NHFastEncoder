package com.nhfastencoder.client;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/** Timing and filtering settings, stored in config/nhfastencoder.cfg. */
public final class ModConfig {

    public static int encodeInFlight = 8;
    public static int encodeTimeoutTicks = 40;
    public static int uploadTimeoutTicks = 40;
    public static boolean dropNonConsumables = true;
    public static boolean skipExisting = true;
    public static int buttonGap = 100;

    private ModConfig() {}

    public static void load(File file) {
        Configuration cfg = new Configuration(file);
        // Settings from 0.1.x that are no longer used.
        boolean stale = cfg.getCategory("timing")
            .remove("fillDelayTicks") != null
            | cfg.getCategory("timing")
                .remove("uploadStepTicks") != null;
        encodeInFlight = cfg.getInt(
            "encodeInFlight",
            "timing",
            encodeInFlight,
            1,
            64,
            "How many recipes can be encoding at once. Higher is faster; 1 does them strictly one at a time.");
        encodeTimeoutTicks = cfg.getInt(
            "encodeTimeoutTicks",
            "timing",
            encodeTimeoutTicks,
            5,
            600,
            "Ticks to wait for an encoded pattern to arrive in your inventory before stopping.");
        uploadTimeoutTicks = cfg.getInt(
            "uploadTimeoutTicks",
            "timing",
            uploadTimeoutTicks,
            5,
            600,
            "Ticks to wait for the server to accept a pattern into an interface.");
        dropNonConsumables = cfg.getBoolean(
            "dropNonConsumables",
            "recipes",
            dropNonConsumables,
            "Leave non-consumed items (molds, lenses, shapes) out of patterns. Programmed circuits are always left out.");
        skipExisting = cfg.getBoolean(
            "skipExisting",
            "recipes",
            skipExisting,
            "Skip recipes whose main output your system can already craft (as seen in the Interface Terminal), or that are encoded and waiting for upload. You can still force single recipes in the queue editor.");
        buttonGap = cfg.getInt(
            "buttonGap",
            "gui",
            buttonGap,
            0,
            400,
            "Space between the terminal's left edge and the column of NHFastEncoder buttons, in GUI pixels. If the screen is too narrow the gap shrinks, and if there's still no room the buttons go below/above the terminal.");
        if (stale || cfg.hasChanged()) cfg.save();
    }
}
