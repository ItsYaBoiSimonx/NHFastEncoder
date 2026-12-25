package com.nhfastencoder.client;

import net.minecraft.nbt.CompoundTag;

/**
 * A pattern provider as the terminal knows it. Its id in the terminal changes every time, so it is remembered by the
 * number AE2 sorts it by, which is made from its position, and its name. Some blocks (GregTech's pattern hatches) all
 * report 0; then every one with the same name counts as the same provider.
 */
public class ProviderRef {

    public final long order;
    public final String name;
    /** Where it is, if the terminal says (the extended one does), otherwise "". Only for display. */
    public final String where;

    public ProviderRef(long order, String name, String where) {
        this.order = order;
        this.name = name == null ? "" : name;
        this.where = where == null ? "" : where;
    }

    public static boolean same(ProviderRef a, ProviderRef b) {
        return a.order == b.order && a.name.equals(b.name);
    }

    public String describe() {
        String n = name.isEmpty() ? "Unnamed provider" : name;
        return where.isEmpty() ? n : n + " @ " + where;
    }

    /** Text for the second line of a list. */
    public String place() {
        return where.isEmpty() ? "pattern provider" : where;
    }

    public CompoundTag write() {
        CompoundTag t = new CompoundTag();
        t.putLong("order", order);
        t.putString("name", name);
        t.putString("where", where);
        return t;
    }

    public static ProviderRef read(CompoundTag t) {
        return new ProviderRef(t.getLong("order"), t.getString("name"), t.getString("where"));
    }
}
