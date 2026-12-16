package com.nhfastencoder.client;

/**
 * Where a pattern goes: a machine plus the programmed circuit that machine is set to. Interfaces are bound per target,
 * so "LCR, circuit 1" and "LCR, circuit 2" can feed different machines. Recipes without a circuit count as circuit 0.
 * The circuit itself is never put in the pattern; it is expected to sit in the machine already.
 */
public final class Target implements Comparable<Target> {

    public final String machine;
    public final int circuit;

    public Target(String machine, int circuit) {
        this.machine = machine == null ? "" : machine;
        this.circuit = circuit;
    }

    public String shortName() {
        return machine + " c" + circuit;
    }

    public String longName() {
        return machine + ", circuit " + circuit;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Target t && t.circuit == circuit && t.machine.equals(machine);
    }

    @Override
    public int hashCode() {
        return machine.hashCode() * 31 + circuit;
    }

    @Override
    public int compareTo(Target o) {
        int c = String.CASE_INSENSITIVE_ORDER.compare(machine, o.machine);
        if (c == 0) c = machine.compareTo(o.machine);
        return c != 0 ? c : Integer.compare(circuit, o.circuit);
    }

    @Override
    public String toString() {
        return shortName();
    }
}
