package com.nhfastencoder.client;

import java.util.List;

/** The machine being bound, shared by the Pattern Access Terminal's panel, the Bind key and {@link GuiBindings}. */
public final class Selection {

    private static Target current;

    private Selection() {}

    public static Target get() {
        return current;
    }

    public static void set(Target t) {
        current = t;
    }

    /** The selected machine; if there is none or it's gone, one that needs a provider, or else any. */
    public static Target orDefault() {
        List<Target> known = ModData.knownTargets();
        if (current != null) {
            for (Target t : known) if (t.equals(current) || t.anyMold()
                .equals(current) || t.all()
                    .equals(current)) return current;
        }
        current = null;
        for (Target t : known) {
            if (ModData.routes(t)
                .isEmpty()) {
                current = t;
                break;
            }
        }
        if (current == null && !known.isEmpty()) current = known.get(0);
        return current;
    }
}
