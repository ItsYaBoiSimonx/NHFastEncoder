package com.nhfastencoder.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** Timing and filtering settings, stored in config/nhfastencoder-client.toml. */
public final class Settings {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue ENCODE_IN_FLIGHT, ENCODE_TIMEOUT, UPLOAD_TIMEOUT, BUTTON_GAP;
    public static final ForgeConfigSpec.BooleanValue SKIP_EXISTING;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("timing");
        ENCODE_IN_FLIGHT = b
            .comment("How many recipes can be encoding at once. Higher is faster; 1 does them strictly one at a time.")
            .defineInRange("encodeInFlight", 8, 1, 32);
        ENCODE_TIMEOUT = b.comment("Ticks to wait for an encoded pattern to arrive in your inventory before stopping.")
            .defineInRange("encodeTimeoutTicks", 60, 5, 600);
        UPLOAD_TIMEOUT = b.comment("Ticks to wait for the server to accept a pattern into a provider.")
            .defineInRange("uploadTimeoutTicks", 40, 5, 600);
        b.pop();
        b.push("recipes");
        SKIP_EXISTING = b.comment(
            "Skip recipes whose main output your network can already craft, or that are encoded and waiting for upload. You can still force single recipes in the queue editor.")
            .define("skipExisting", true);
        b.pop();
        b.push("gui");
        BUTTON_GAP = b.comment(
            "Space between the terminal's left edge and the NHFastEncoder panel, in GUI pixels. If the screen is too narrow the gap shrinks, and if there's still no room the buttons go above or below the terminal.")
            .defineInRange("buttonGap", 100, 0, 400);
        b.pop();
        SPEC = b.build();
    }

    private Settings() {}
}
