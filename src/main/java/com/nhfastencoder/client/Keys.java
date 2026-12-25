package com.nhfastencoder.client;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import net.minecraft.ChatFormatting;

/** Small helpers for AE2 keys. */
public final class Keys {

    private Keys() {}

    /** Text that identifies a key, NBT included; "" for null. */
    public static String id(AEKey k) {
        return k == null ? ""
            : k.toTagGeneric()
                .toString();
    }

    public static String name(AEKey k) {
        return plain(
            k.getDisplayName()
                .getString());
    }

    /** Text without formatting codes; GregTech puts them in machine names. */
    public static String plain(String s) {
        String p = ChatFormatting.stripFormatting(s == null ? "" : s);
        return p == null ? "" : p.trim();
    }

    /** Short amount for a slot, "" for a single item. */
    public static String slotAmount(GenericStack s, long mult) {
        long n = times(s.amount(), mult);
        if (!(s.what() instanceof AEFluidKey) && n == 1) return "";
        return s.what()
            .formatAmount(n, AmountFormat.SLOT);
    }

    public static String fullAmount(GenericStack s, long mult) {
        long n = times(s.amount(), mult);
        return s.what() instanceof AEFluidKey ? String.format("%,d mB", n) : String.format("%,d", n);
    }

    public static long times(long a, long b) {
        try {
            return Math.multiplyExact(a, b);
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }
}
