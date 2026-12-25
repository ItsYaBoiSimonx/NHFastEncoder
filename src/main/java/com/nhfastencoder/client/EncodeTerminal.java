package com.nhfastencoder.client;

import java.util.List;

import com.nhfastencoder.NHFastEncoder;

import appeng.menu.SlotSemantics;
import appeng.menu.me.common.IClientRepo;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.menu.slot.FakeSlot;
import appeng.parts.encoding.EncodingMode;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

/** An open terminal that can encode patterns: AE2's own (and its wireless version), or GregTech Odyssey's 2-in-1. */
public abstract class EncodeTerminal {

    public final AbstractContainerMenu menu;

    protected EncodeTerminal(AbstractContainerMenu menu) {
        this.menu = menu;
    }

    /** The terminal behind this menu, or null if it can't encode. */
    public static EncodeTerminal of(AbstractContainerMenu menu) {
        if (menu instanceof PatternEncodingTermMenu m) return new AE2(m);
        return TwoInOne.open(menu);
    }

    public static boolean isTerminal(AbstractContainerMenu menu) {
        return menu instanceof PatternEncodingTermMenu || TwoInOne.matches(menu);
    }

    /** Slots for the ingredients; the first ones double as the crafting grid. */
    public abstract FakeSlot[] inputs();

    public abstract FakeSlot[] outputs();

    /** Slots that receive the finished pattern. */
    public abstract List<Slot> encoded();

    /** What the network holds, as this terminal shows it; may be null. */
    public abstract IClientRepo repo();

    /** Asks the server to switch to this kind of pattern. {@link #ready} says when it has. */
    public abstract void prepare(QueuedRecipe.Kind kind);

    public abstract boolean ready(QueuedRecipe.Kind kind);

    /** Picks what to cut the stone in the first input slot into. The server refuses recipes that don't fit it. */
    public abstract void selectStonecutting(ResourceLocation recipe);

    public abstract boolean stonecuttingSelected(ResourceLocation recipe);

    public abstract void encode();

    protected static String modeName(QueuedRecipe.Kind kind) {
        return switch (kind) {
            case PROCESSING -> "PROCESSING";
            case CRAFTING -> "CRAFTING";
            case STONECUTTING -> "STONECUTTING";
            case SMITHING -> "SMITHING_TABLE";
        };
    }

    // ---------------------------------------------------------------- AE2

    private static final class AE2 extends EncodeTerminal {

        private final PatternEncodingTermMenu m;

        AE2(PatternEncodingTermMenu m) {
            super(m);
            this.m = m;
        }

        @Override
        public FakeSlot[] inputs() {
            return m.getProcessingInputSlots();
        }

        @Override
        public FakeSlot[] outputs() {
            return m.getProcessingOutputSlots();
        }

        @Override
        public List<Slot> encoded() {
            return m.getSlots(SlotSemantics.ENCODED_PATTERN);
        }

        @Override
        public IClientRepo repo() {
            return m.getClientRepo();
        }

        @Override
        public void prepare(QueuedRecipe.Kind kind) {
            m.setMode(EncodingMode.valueOf(modeName(kind)));
        }

        @Override
        public boolean ready(QueuedRecipe.Kind kind) {
            return m.mode == EncodingMode.valueOf(modeName(kind));
        }

        @Override
        public void selectStonecutting(ResourceLocation recipe) {
            m.setStonecuttingRecipeId(recipe);
        }

        @Override
        public boolean stonecuttingSelected(ResourceLocation recipe) {
            return recipe.equals(m.getStonecuttingRecipeId());
        }

        @Override
        public void encode() {
            m.encode();
        }
    }

    // ---------------------------------------------------------------- GregTech Odyssey's 2-in-1 terminal

    /** Reached through its public methods by name, so the mod also runs without that pack. */
    private static final class TwoInOne extends EncodeTerminal {

        private static Class<?> menuClass;
        private static boolean looked;

        /** The encoding half of the terminal. */
        private final Object enc;

        private TwoInOne(AbstractContainerMenu menu, Object enc) {
            super(menu);
            this.enc = enc;
        }

        static boolean matches(AbstractContainerMenu menu) {
            if (!looked) {
                looked = true;
                try {
                    menuClass = Class.forName("com.gtolib.api.ae2.me2in1.Me2in1Menu");
                } catch (ClassNotFoundException | LinkageError ignored) {}
            }
            return menuClass != null && menuClass.isInstance(menu);
        }

        static EncodeTerminal open(AbstractContainerMenu menu) {
            if (!matches(menu)) return null;
            Object enc = call(menu, "getEncoding");
            return enc == null ? null : new TwoInOne(menu, enc);
        }

        private static Object call(Object on, String method, Object... args) {
            try {
                for (var m : on.getClass()
                    .getMethods()) {
                    if (!m.getName()
                        .equals(method) || m.getParameterCount() != args.length || m.isBridge()) continue;
                    return m.invoke(on, args);
                }
                NHFastEncoder.LOG.warn("{} has no method {}", on.getClass(), method);
            } catch (ReflectiveOperationException | RuntimeException e) {
                NHFastEncoder.LOG.warn("Calling {} on {} failed", method, on.getClass(), e);
            }
            return null;
        }

        private static FakeSlot[] slots(Object o) {
            return o instanceof FakeSlot[] s ? s : new FakeSlot[0];
        }

        @Override
        public FakeSlot[] inputs() {
            return slots(call(enc, "getProcessingInputSlots"));
        }

        @Override
        public FakeSlot[] outputs() {
            return slots(call(enc, "getProcessingOutputSlots"));
        }

        @Override
        public List<Slot> encoded() {
            return call(enc, "getEncodedPatternSlots") instanceof Slot[] s ? List.of(s) : List.of();
        }

        @Override
        public IClientRepo repo() {
            return enc instanceof MEStorageMenu m ? m.getClientRepo() : null;
        }

        @Override
        @SuppressWarnings({ "unchecked", "rawtypes" })
        public void prepare(QueuedRecipe.Kind kind) {
            Enum<?> mode = mode();
            if (mode != null) call(enc, "setMode", Enum.valueOf((Class) mode.getDeclaringClass(), modeName(kind)));
        }

        private Enum<?> mode() {
            try {
                return (Enum<?>) menuClass.getField("mode")
                    .get(menu);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }

        @Override
        public boolean ready(QueuedRecipe.Kind kind) {
            Enum<?> mode = mode();
            return mode != null && mode.name()
                .equals(modeName(kind));
        }

        @Override
        public void selectStonecutting(ResourceLocation recipe) {
            call(enc, "setStonecuttingRecipeId", recipe);
        }

        @Override
        public boolean stonecuttingSelected(ResourceLocation recipe) {
            try {
                return recipe.equals(
                    menuClass.getField("stonecuttingRecipeId")
                        .get(menu));
            } catch (ReflectiveOperationException e) {
                return false;
            }
        }

        @Override
        public void encode() {
            call(enc, "encode", false);
        }
    }
}
