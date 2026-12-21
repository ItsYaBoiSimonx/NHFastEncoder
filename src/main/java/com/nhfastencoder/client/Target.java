package com.nhfastencoder.client;

/**
 * Where a pattern goes: a machine plus what that machine is set up with, i.e. the programmed circuit and the mold or
 * extruder shape (see {@link Molds}). Interfaces are bound per target, so "LCR, circuit 1" and "LCR, circuit 2", or
 * "Extruder, Gear" and "Extruder, Rod", can feed different machines. Recipes without a circuit count as circuit 0.
 * Neither the circuit nor the mold is put in the pattern; both are expected to sit in the machine already.
 */
public final class Target implements Comparable<Target> {

    public final String machine;
    public final int circuit;
    /** Key of the mold or shape, "" for none. */
    public final String mold;

    public Target(String machine, int circuit, String mold) {
        this.machine = machine == null ? "" : machine;
        this.circuit = circuit;
        this.mold = mold == null ? "" : mold;
    }

    /** The same machine and circuit with any mold: what a recipe falls back to when its own mold isn't bound. */
    public Target anyMold() {
        return mold.isEmpty() ? this : new Target(machine, circuit, "");
    }

    /** What the machine is set up with: "c3", "Gear", "Gear c3". */
    public String setup() {
        if (mold.isEmpty()) return "c" + circuit;
        return Molds.label(mold) + (circuit == 0 ? "" : " c" + circuit);
    }

    public String shortName() {
        return machine + " " + setup();
    }

    public String longName() {
        StringBuilder sb = new StringBuilder(machine);
        if (!mold.isEmpty()) sb.append(", ")
            .append(Molds.label(mold));
        if (mold.isEmpty() || circuit != 0) sb.append(", circuit ")
            .append(circuit);
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Target t && t.circuit == circuit && t.machine.equals(machine) && t.mold.equals(mold);
    }

    @Override
    public int hashCode() {
        return (machine.hashCode() * 31 + circuit) * 31 + mold.hashCode();
    }

    @Override
    public int compareTo(Target o) {
        int c = String.CASE_INSENSITIVE_ORDER.compare(machine, o.machine);
        if (c == 0) c = machine.compareTo(o.machine);
        if (c == 0) c = Integer.compare(circuit, o.circuit);
        if (c == 0) c = String.CASE_INSENSITIVE_ORDER.compare(Molds.label(mold), Molds.label(o.mold));
        return c != 0 ? c : mold.compareTo(o.mold);
    }

    @Override
    public String toString() {
        return shortName();
    }
}
