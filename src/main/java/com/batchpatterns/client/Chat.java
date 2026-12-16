package com.batchpatterns.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

public final class Chat {

    private Chat() {}

    public static void info(String msg) {
        send(EnumChatFormatting.AQUA + "[Batch Patterns] " + EnumChatFormatting.RESET + msg);
    }

    public static void warn(String msg) {
        send(EnumChatFormatting.GOLD + "[Batch Patterns] " + EnumChatFormatting.YELLOW + msg);
    }

    private static void send(String msg) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new ChatComponentText(msg));
    }

    public static String label(QueuedRecipe r) {
        net.minecraft.item.ItemStack s = r.displayStack();
        String name = s == null ? "?" : s.getDisplayName();
        return name + " ("
            + r.target()
                .shortName()
            + ")";
    }
}
