package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.ControlLink;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioFront;
import dev.openchannel.radio.RadioPresets;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

public final class RadioPanel {
    public static final int GOOD = 2;
    public static final int FAULT = 4;
    public static final int SIGNAL_LEVELS = 20;
    private static final int SIGNAL_SHIFT = 3;
    public static final float SOCKET_LEFT = 3f;
    public static final float SOCKET_RIGHT = 13f;
    public static final float SOCKET_V = 4f;
    private static final float TOP_V = 1.75f;
    private static final float DIAL_U = 5.05f;
    private static final float FIRST_PRESET = 2.35f;
    private static final int MOST_STEPS = 1000;

    public record Spot(float u, float v) {}

    public record Layout(Spot goodLamp, Spot power, Spot band, Spot tune, Spot fine, float presetSpacing, float presetV,
                         float presetLampV) {}

    public static final Layout TRANSMITTER = new Layout(new Spot(2.35f, 3.6f), new Spot(9.55f, TOP_V),
            new Spot(6.55f, 3.75f), new Spot(8.15f, 4.95f), new Spot(9.85f, 4.95f), 1.4f, 5.75f, 4.9f);
    public static final Layout RECEIVER = new Layout(new Spot(12.4f, 3.6f), new Spot(13.5f, TOP_V),
            new Spot(9.6f, 4.95f), new Spot(11.45f, 4.95f), new Spot(13.45f, 4.95f), 1.8f, 4.95f, 3.95f);

    @FunctionalInterface
    private interface Turn {
        boolean turn(RackBlockEntity rack, int bay, int steps);
    }

    private record Link(Function<ItemStack, Double> value, Function<ItemStack, String> text,
                        Turn turned) implements ControlLink {
        @Override
        public double read(ItemStack stack) {
            return value.apply(stack);
        }

        @Override
        public String show(ItemStack stack) {
            return text.apply(stack);
        }

        @Override
        public boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
            return turned.turn(rack, bay, steps);
        }
    }

    private RadioPanel() {}

    public static ModuleBehaviour.Builder on(ModuleBehaviour.Builder panel, String goodLamp, Layout at) {
        panel.dial(DIAL_U, TOP_V, RadioPanel::shown, stack -> RadioFront.inBand(ModuleRadio.frequencyOf(stack)))
                .lamp(goodLamp, Lamp.Color.GREEN, at.goodLamp().u(), at.goodLamp().v(), (stack, status) -> (status & GOOD) != 0)
                .toggle("Power", at.power().u(), at.power().v(), powerSwitch())
                .button("Band", at.band().u(), at.band().v(), bandButton())
                .knob("Tune", at.tune().u(), at.tune().v(), tuneKnob())
                .knob("Fine", at.fine().u(), at.fine().v(), fineKnob());
        for (int i = 0; i < RadioPresets.SLOTS; i++) {
            preset(panel, i, FIRST_PRESET + i * at.presetSpacing(), at.presetV(), at.presetLampV());
        }
        return panel;
    }

    public static int signalBits(float quality) {
        return Math.clamp(Math.round(quality * SIGNAL_LEVELS), 1, SIGNAL_LEVELS) << SIGNAL_SHIFT;
    }

    public static int signalLevel(int status) {
        return status >> SIGNAL_SHIFT;
    }

    private static void preset(ModuleBehaviour.Builder panel, int slot, float u, float v, float lampV) {
        panel.button("Preset " + (slot + 1), u, v, new Link(stack -> 0.0, stack -> presetShown(stack, slot),
                        (rack, bay, steps) -> ModuleRadio.choosePreset(rack, bay, slot)))
                .lamp("Preset " + (slot + 1), Lamp.Color.AMBER, u, lampV,
                        (stack, status) -> Lamp.working(status) && ModuleRadio.activePreset(stack) == slot);
    }

    private static ControlLink powerSwitch() {
        return new Link(stack -> ModuleRadio.isOn(stack) ? 1.0 : 0.0, stack -> "", (rack, bay, steps) -> {
            ModuleRadio.stateOf(rack, bay).setOn(!ModuleRadio.isOn(rack.moduleAt(bay)));
            return true;
        });
    }

    static ControlLink bandButton() {
        return new Link(stack -> 0.0, stack -> BandPlan.DEFAULT.band(ModuleRadio.frequencyOf(stack)).name(),
                (rack, bay, steps) -> ModuleRadio.nextBand(rack, bay));
    }

    static ControlLink tuneKnob() {
        return new Link(stack -> (double) ModuleRadio.frequencyOf(stack).hundredths() / coarse(stack),
                RadioPanel::shown, (rack, bay, steps) -> tune(rack, bay, steps, coarse(rack.moduleAt(bay))));
    }

    static ControlLink fineKnob() {
        return new Link(stack -> (double) ModuleRadio.frequencyOf(stack).hundredths(),
                RadioPanel::shown, (rack, bay, steps) -> tune(rack, bay, steps, 1));
    }

    public static int coarse(ItemStack stack) {
        return coarse(ModuleRadio.frequencyOf(stack));
    }

    public static int coarse(Frequency frequency) {
        return BandPlan.AM_BROADCAST.contains(frequency) ? 10 : 100;
    }

    public static Frequency tuned(Frequency was, int steps, int each) {
        return OpenChannelConfig.bandOrDefault().step(was, Math.clamp(steps, -MOST_STEPS, MOST_STEPS) * each);
    }

    private static boolean tune(RackBlockEntity rack, int bay, int steps, int each) {
        Frequency was = ModuleRadio.frequencyOf(rack.moduleAt(bay));
        Frequency now = tuned(was, steps, each);
        if (now.equals(was)) return false;
        ModuleRadio.stateOf(rack, bay).setFrequency(now);
        return true;
    }

    private static String shown(ItemStack stack) {
        return BandPlan.DEFAULT.display(ModuleRadio.frequencyOf(stack));
    }

    private static String presetShown(ItemStack stack, int slot) {
        if (ModuleRadio.activePreset(stack) == slot) return shown(stack);
        return ModuleRadio.presetsOf(stack).get(slot).map(BandPlan.DEFAULT::display).orElse("empty");
    }
}
