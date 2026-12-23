package dev.openchannel.radio;

import dev.openchannel.block.RadioBlock;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RadioLink;
import dev.openchannel.rack.Surplus;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.RadioPanel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

public final class RadioFront {
    public static final double OUT = -4 * RackFace.PIXEL;
    public static final int VOLUME_STEPS = 20;
    public static final float DIAL_U = 6.05f;
    public static final float DIAL_V = 10.75f;
    public static final float RX_U = 10.3f;
    public static final float RX_V = 10.75f;
    public static final float PRESET_LAMP_V = 14.1f;
    public static final float WHEEL_V = 12.5f;
    private static final float FIRST_PRESET = 3.4f;
    private static final float PRESET_SPACING = 1.67f;
    private static final float FIRST_WHEEL = 5.45f;
    private static final float WHEEL_SPACING = 1.7f;

    public static final List<Control> CONTROLS;
    private static final int IN_FRONT;

    @FunctionalInterface
    private interface Turn {
        boolean turn(RadioBlockEntity radio, int steps);
    }

    private record Link(ToDoubleFunction<RadioBlockEntity> value, Function<RadioBlockEntity, String> text,
                        Turn turned) implements RadioLink {
        @Override
        public double read(RadioBlockEntity radio) {
            return value.applyAsDouble(radio);
        }

        @Override
        public String show(RadioBlockEntity radio) {
            return text.apply(radio);
        }

        @Override
        public boolean turn(RadioBlockEntity radio, int steps) {
            return turned.turn(radio, steps);
        }
    }

    static {
        List<Control> all = new ArrayList<>();
        all.add(Control.linked(Control.Kind.SWITCH, "Power", 12.2f, 10.75f, new Link(radio -> radio.isOn() ? 1 : 0,
                radio -> "", (radio, steps) -> {
            radio.setOn(!radio.isOn());
            return true;
        })));
        all.add(Control.linked(Control.Kind.BUTTON, "Band", 3.4f, 12.95f, new Link(radio -> 0,
                radio -> BandPlan.DEFAULT.band(radio.frequency()).name(), (radio, steps) -> {
            Frequency next = ModuleRadio.nextBand(radio.frequency());
            if (next == null) return false;
            radio.setFrequency(next);
            return true;
        })));
        all.add(Control.linked(Control.Kind.KNOB, "Tune", 5.9f, 12.95f, new Link(
                radio -> (double) radio.frequency().hundredths() / RadioPanel.coarse(radio.frequency()), RadioFront::shown,
                (radio, steps) -> tune(radio, steps, RadioPanel.coarse(radio.frequency())))));
        all.add(Control.linked(Control.Kind.KNOB, "Fine", 8.4f, 12.95f, new Link(
                radio -> radio.frequency().hundredths(), RadioFront::shown, (radio, steps) -> tune(radio, steps, 1))));
        all.add(Control.slider("Volume", 12.2f, 13.75f, VOLUME_STEPS, new Link(RadioBlockEntity::volumeSteps,
                radio -> radio.volumeSteps() * 100 / VOLUME_STEPS + "%",
                (radio, steps) -> radio.setVolumeSteps((int) Math.clamp((long) radio.volumeSteps() + steps, 0, VOLUME_STEPS)))));
        for (int i = 0; i < RadioPresets.SLOTS; i++) {
            int slot = i;
            all.add(Control.linked(Control.Kind.BUTTON, "Preset " + (slot + 1), presetU(slot), 14.9f, new Link(radio -> 0,
                    radio -> presetShown(radio, slot), (radio, steps) -> radio.choosePreset(slot))));
        }
        IN_FRONT = all.size();
        for (int i = 0; i < ScrambleCode.WHEELS; i++) {
            int wheel = i;
            all.add(Control.linked(Control.Kind.WHEEL, "Code " + (wheel + 1), FIRST_WHEEL + wheel * WHEEL_SPACING, WHEEL_V,
                    new Link(radio -> radio.shownCode().digit(wheel),
                            radio -> Integer.toString(radio.shownCode().digit(wheel)),
                            (radio, steps) -> radio.turnWheel(wheel, steps))));
        }
        CONTROLS = all.stream().map(Surplus::fitted).toList();
    }

    private RadioFront() {}

    public static float presetU(int slot) {
        return FIRST_PRESET + slot * PRESET_SPACING;
    }

    public static RadioLink linkOf(Control control) {
        return (RadioLink) control.link();
    }

    public static Direction sideOf(RadioBlockEntity radio, int control) {
        Direction facing = radio.getBlockState().getValue(RadioBlock.FACING);
        return control < IN_FRONT ? facing : facing.getOpposite();
    }

    public static int at(RadioBlockEntity radio, BlockPos pos, Direction face, Vec3 hit) {
        if (face.getAxis().isVertical()) return -1;
        float u = (float) RackFace.u(pos, face, hit), v = (float) RackFace.fromTop(pos, hit);
        int best = -1;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < CONTROLS.size(); i++) {
            Control control = CONTROLS.get(i);
            float distance = control.distanceTo(u, v);
            if (sideOf(radio, i) != face || distance > control.reach() || distance >= nearest) continue;
            nearest = distance;
            best = i;
        }
        return best;
    }

    public static double inBand(Frequency frequency) {
        BandPlan.Band band = BandPlan.DEFAULT.band(frequency);
        FrequencyBand allowed = OpenChannelConfig.bandOrDefault();
        double low = allowed.clamp(band.minimum()).hundredths(), high = allowed.clamp(band.maximum()).hundredths();
        return high <= low ? 0 : Math.clamp((frequency.hundredths() - low) / (high - low), 0.0, 1.0);
    }

    private static boolean tune(RadioBlockEntity radio, int steps, int each) {
        Frequency was = radio.frequency(), now = RadioPanel.tuned(was, steps, each);
        if (now.equals(was)) return false;
        radio.setFrequency(now);
        return true;
    }

    private static String shown(RadioBlockEntity radio) {
        return BandPlan.DEFAULT.display(radio.frequency());
    }

    private static String presetShown(RadioBlockEntity radio, int slot) {
        if (radio.activePreset() == slot) return shown(radio);
        return radio.presets().get(slot).map(BandPlan.DEFAULT::display).orElse("empty");
    }
}
