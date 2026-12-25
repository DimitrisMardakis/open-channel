package dev.openchannel.radio;

import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.rack.CarriedLink;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Surplus;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.RadioPanel;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

public final class HandheldFront {
    public static final int NOTHING = -1;
    public static final double WIDE = 8;
    public static final double TALL = 13;
    public static final double DEEP = 4.6;
    public static final double LEFT = 8 + WIDE / 2;
    public static final double FRONT = 8 - DEEP / 2;
    public static final float TILT = 20;
    public static final int LISTEN_DIAL = 0;
    public static final int SEND_DIAL = 1;
    public static final float DIAL_SIZE = 0.7f;
    public static final float DIAL_U = 3.45f;
    public static final float SIGN_U = 7f;
    public static final float LISTEN_V = 1.75f;
    public static final float SEND_V = 3.75f;
    public static final float PRESET_LAMP_V = 7.4f;
    private static final float SMALL_V = 5.75f;
    private static final float SPLIT_V = 5.65f;
    private static final float PRESET_V = 8.3f;
    private static final float FIRST_PRESET = 1.25f;
    private static final float PRESET_SPACING = 1.83f;
    private static final float KNOB_DEPTH = 1.9f;
    private static final float KNOB_SIZE = 0.75f;
    private static final float VOLUME_SIZE = 0.65f;
    private static final int KNOB_SLICES = 4;
    private static final double DIAL_HALF_WIDE = 3.8 * DIAL_SIZE;
    private static final double DIAL_HALF_TALL = 1.25 * DIAL_SIZE;

    public static final List<Control> CONTROLS;
    private static final int ON_TOP;
    private static final int PRESETS;

    @FunctionalInterface
    private interface Turn {
        boolean turn(ItemStack stack, int steps);
    }

    private record Link(ToDoubleFunction<ItemStack> value, Function<ItemStack, String> text, Turn turned) implements CarriedLink {
        @Override
        public double read(ItemStack stack) {
            return value.applyAsDouble(stack);
        }

        @Override
        public String show(ItemStack stack) {
            return text.apply(stack);
        }

        @Override
        public boolean turn(ItemStack stack, int steps) {
            return turned.turn(stack, steps);
        }
    }

    static {
        List<Control> all = new ArrayList<>();
        all.add(Control.linked(Control.Kind.KNOB, "Tune", 3f, KNOB_DEPTH, new Link(
                stack -> (double) hundredths(stack) / coarse(stack), HandheldFront::shown,
                (stack, steps) -> tune(stack, steps, coarse(stack)))).sized(KNOB_SIZE));
        all.add(Control.linked(Control.Kind.KNOB, "Fine", 5f, KNOB_DEPTH, new Link(HandheldFront::hundredths,
                HandheldFront::shown, (stack, steps) -> tune(stack, steps, 1))).sized(KNOB_SIZE));
        all.add(Control.steppedKnob("Volume", 7f, KNOB_DEPTH, CarriedRadio.VOLUME_STEPS, new Link(CarriedRadio::volumeSteps,
                stack -> CarriedRadio.volumeSteps(stack) * 100 / CarriedRadio.VOLUME_STEPS + "%",
                (stack, steps) -> CarriedRadio.setVolumeSteps(stack, (int) Math.clamp((long) CarriedRadio.volumeSteps(stack) + steps,
                        0, CarriedRadio.VOLUME_STEPS)))).sized(VOLUME_SIZE));
        ON_TOP = all.size();
        all.add(Surplus.fitted(Control.linked(Control.Kind.SWITCH, "Power", 6.8f, SMALL_V, new Link(
                stack -> HandheldRadioItem.isOn(stack) ? 1 : 0, stack -> "", (stack, steps) -> {
            stack.set(ModDataComponents.RADIO_ON.get(), !HandheldRadioItem.isOn(stack));
            return true;
        }))));
        all.add(Surplus.fitted(Control.linked(Control.Kind.BUTTON, "Band", 1.2f, SMALL_V, new Link(stack -> 0,
                stack -> BandPlan.DEFAULT.band(HandheldRadioItem.tunedFrequency(stack)).name(), (stack, steps) -> {
            Frequency next = ModuleRadio.nextBand(HandheldRadioItem.tunedFrequency(stack));
            if (next == null) return false;
            CarriedRadio.tune(stack, next);
            return true;
        }))));
        all.add(Control.selector("Split", 4f, SPLIT_V, new Link(stack -> HandheldRadioItem.split(stack).side().ordinal(),
                stack -> switch (HandheldRadioItem.split(stack).side()) {
                    case LISTEN -> "RX, tuning what you hear";
                    case BOTH -> "BOTH, one frequency";
                    case SEND -> "TX, tuning what you talk on";
                }, CarriedRadio::turnSplit)));
        PRESETS = all.size();
        for (int i = 0; i < RadioPresets.SLOTS; i++) {
            int slot = i;
            all.add(Surplus.fitted(Control.linked(Control.Kind.BUTTON, "Preset " + (slot + 1), presetU(slot), PRESET_V,
                    new Link(stack -> 0, stack -> presetShown(stack, slot),
                            (stack, steps) -> CarriedRadio.choosePreset(stack, slot)))));
        }
        CONTROLS = List.copyOf(all);
    }

    private HandheldFront() {}

    public static float presetU(int slot) {
        return FIRST_PRESET + slot * PRESET_SPACING;
    }

    public static int presetControl(int slot) {
        return PRESETS + slot;
    }

    public static boolean onTop(int control) {
        return control < ON_TOP;
    }

    public static Vec3 where(int control) {
        Control one = CONTROLS.get(control);
        return onTop(control) ? new Vec3(LEFT - one.u(), TALL, FRONT + one.v()) : inFront(one.u(), one.v());
    }

    public static Vec3 inFront(double u, double v) {
        return new Vec3(LEFT - u, TALL - v, FRONT);
    }

    public static boolean turn(ItemStack stack, int control, int steps) {
        if (control < 0 || control >= CONTROLS.size() || steps == 0 || !HandheldRadioItem.isRadio(stack)) return false;
        return ((CarriedLink) CONTROLS.get(control).link()).turn(stack, steps);
    }

    public static int at(Vec3 from, Vec3 to) {
        Vec3 front = crossing(from, to, from.z, to.z, FRONT);
        int best = NOTHING;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < CONTROLS.size(); i++) {
            Control control = CONTROLS.get(i);
            float distance = Float.MAX_VALUE;
            if (!onTop(i)) {
                if (front != null) distance = control.distanceTo((float) (LEFT - front.x), (float) (TALL - front.y));
            } else {
                for (int slice = 0; slice <= KNOB_SLICES; slice++) {
                    Vec3 hit = crossing(from, to, from.y, to.y, TALL + control.size() * slice / KNOB_SLICES);
                    if (hit == null) continue;
                    distance = Math.min(distance, control.distanceTo((float) (LEFT - hit.x), (float) (hit.z - FRONT)));
                }
            }
            if (distance > control.reach() || distance >= nearest) continue;
            nearest = distance;
            best = i;
        }
        return best;
    }

    public static int dialAt(Vec3 from, Vec3 to) {
        Vec3 hit = crossing(from, to, from.z, to.z, FRONT);
        if (hit == null || Math.abs(LEFT - hit.x - DIAL_U) > DIAL_HALF_WIDE) return NOTHING;
        if (Math.abs(TALL - hit.y - LISTEN_V) <= DIAL_HALF_TALL) return LISTEN_DIAL;
        return Math.abs(TALL - hit.y - SEND_V) <= DIAL_HALF_TALL ? SEND_DIAL : NOTHING;
    }

    public static int positionAt(int control, Vec3 from, Vec3 to) {
        Vec3 hit = crossing(from, to, from.z, to.z, FRONT);
        return hit == null ? NOTHING : CONTROLS.get(control).positionAt((float) (LEFT - hit.x));
    }

    private static Vec3 crossing(Vec3 from, Vec3 to, double start, double end, double plane) {
        return Math.abs(end - start) < 1.0e-6 ? null : from.lerp(to, (plane - start) / (end - start));
    }

    private static int hundredths(ItemStack stack) {
        return HandheldRadioItem.tunedFrequency(stack).hundredths();
    }

    private static int coarse(ItemStack stack) {
        return RadioPanel.coarse(HandheldRadioItem.tunedFrequency(stack));
    }

    private static boolean tune(ItemStack stack, int steps, int each) {
        Frequency was = HandheldRadioItem.tunedFrequency(stack), now = RadioPanel.tuned(was, steps, each);
        if (now.equals(was)) return false;
        CarriedRadio.tune(stack, now);
        return true;
    }

    private static String shown(ItemStack stack) {
        return BandPlan.DEFAULT.display(HandheldRadioItem.tunedFrequency(stack));
    }

    private static String presetShown(ItemStack stack, int slot) {
        if (CarriedRadio.activePreset(stack) == slot) return HandheldRadioItem.shown(stack);
        return HandheldRadioItem.presetShown(stack, slot, "empty");
    }
}
