package com.batchpatterns.client;

import net.minecraft.nbt.NBTTagCompound;

/** Where an interface is, as the Interface Terminal reports it. Entry ids change between sessions; this does not. */
public class InterfaceRef {

    public final int x, y, z, dim, side;
    public final String name;

    public InterfaceRef(int x, int y, int z, int dim, int side, String name) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.dim = dim;
        this.side = side;
        this.name = name == null ? "" : name;
    }

    public boolean matches(InterfaceTerminalAccess.Entry e) {
        return e.x == x && e.y == y && e.z == z && e.dim == dim && e.side == side;
    }

    public String describe() {
        String where = x + ", " + y + ", " + z + " (dim " + dim + ")";
        return name.isEmpty() ? where : name + " @ " + where;
    }

    public NBTTagCompound writeNBT() {
        NBTTagCompound t = new NBTTagCompound();
        t.setInteger("x", x);
        t.setInteger("y", y);
        t.setInteger("z", z);
        t.setInteger("dim", dim);
        t.setInteger("side", side);
        t.setString("name", name);
        return t;
    }

    public static InterfaceRef readNBT(NBTTagCompound t) {
        return new InterfaceRef(
            t.getInteger("x"),
            t.getInteger("y"),
            t.getInteger("z"),
            t.getInteger("dim"),
            t.getInteger("side"),
            t.getString("name"));
    }
}
