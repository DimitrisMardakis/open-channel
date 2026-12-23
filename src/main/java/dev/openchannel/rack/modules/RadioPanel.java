package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.ControlLink;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioPresets;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

public final class RadioPanel {
    public static final int GOOD = 2;
    public static final int FAULT = 4;
    public static final float SOCKET_LEFT = 3f;
    public static final float SOCKET_RIGHT = 13f;
    public static final float SOCKET_V = 4f;
    private static final float FIRST_PRESET = 3.5f;
    private static final float PRESET_SPACING = 3f;
    private static final int MOST_STEPS = 1000;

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

    public static ModuleBehaviour.Builder on(ModuleBehaviour.Builder panel, String goodLamp) {
        panel.display(5.1f, 1.45f, stack -> BandPlan.DEFAULT.display(ModuleRadio.frequencyOf(stack)))
                .lamp(goodLamp, Lamp.Color.GREEN, 10.2f, 1.45f, (stack, status) -> (status & GOOD) != 0)
                .toggle("Power", 13.2f, 2.2f, new Link(stack -> ModuleRadio.isOn(stack) ? 1.0 : 0.0, stack -> "",
                        (rack, bay, steps) -> {
                            ModuleRadio.stateOf(rack, bay).setOn(!ModuleRadio.isOn(rack.moduleAt(bay)));
                            return true;
                        }))
                .button("Band", 3f, 3.5f, bandButton())
                .knob("Tune", 6.3f, 3.8f, tuneKnob())
                .knob("Fine", 9.7f, 3.8f, fineKnob());
        for (int i = 0; i < RadioPresets.SLOTS; i++) {
            int slot = i;
            float u = FIRST_PRESET + slot * PRESET_SPACING;
            panel.button("Preset " + (slot + 1), u, 6.6f, new Link(stack -> 0.0, stack -> presetShown(stack, slot),
                            (rack, bay, steps) -> ModuleRadio.choosePreset(rack, bay, slot)))
                    .lamp("Preset " + (slot + 1), Lamp.Color.AMBER, u, 5.4f,
                            (stack, status) -> Lamp.working(status) && ModuleRadio.activePreset(stack) == slot);
        }
        return panel;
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
        return BandPlan.AM_BROADCAST.contains(ModuleRadio.frequencyOf(stack)) ? 10 : 100;
    }

    private static boolean tune(RackBlockEntity rack, int bay, int steps, int each) {
        Frequency was = ModuleRadio.frequencyOf(rack.moduleAt(bay));
        Frequency now = OpenChannelConfig.bandOrDefault().step(was, Math.clamp(steps, -MOST_STEPS, MOST_STEPS) * each);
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
