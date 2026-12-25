package com.nhfastencoder.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class Chat {

    private Chat() {}

    public static void info(String s) {
        send(s, ChatFormatting.GRAY);
    }

    public static void warn(String s) {
        send(s, ChatFormatting.YELLOW);
    }

    private static void send(String s, ChatFormatting color) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(
            Component.literal("[NHFastEncoder] ")
                .withStyle(ChatFormatting.AQUA)
                .append(
                    Component.literal(s)
                        .withStyle(color)),
            false);
    }

    /** What to call a recipe in messages: its main output. */
    public static String label(QueuedRecipe r) {
        var out = r.mainOutput();
        return out == null ? r.recipeName : Keys.name(out.what());
    }
}
