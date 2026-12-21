package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioState;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;

public final class ModuleRadio {
    private ModuleRadio() {}

    public static boolean tunable(ItemStack stack) {
        return Receiver.isReceiver(stack) || Transmitter.isTransmitter(stack);
    }

    public static Frequency frequencyOf(ItemStack stack) {
        Frequency set = stack.get(ModDataComponents.FREQUENCY.get());
        return set != null ? set : OpenChannelConfig.bandOrDefault().minimum();
    }

    public static boolean isOn(ItemStack stack) {
        return !Boolean.FALSE.equals(stack.get(ModDataComponents.RADIO_ON.get()));
    }

    public static RadioState stateOf(ItemStack stack) {
        return stateOf(stack, () -> {});
    }

    public static RadioState stateOf(RackBlockEntity rack, int bay) {
        return stateOf(rack.moduleAt(bay), rack::moduleChanged);
    }

    private static RadioState stateOf(ItemStack stack, Runnable changed) {
        return new RadioState() {
            @Override
            public Frequency storedFrequency() {
                return frequencyOf(stack);
            }

            @Override
            public void setFrequency(Frequency frequency) {
                stack.set(ModDataComponents.FREQUENCY.get(), frequency);
                changed.run();
            }

            @Override
            public RadioPresets presets() {
                return stack.getOrDefault(ModDataComponents.PRESETS.get(), RadioPresets.EMPTY);
            }

            @Override
            public void setPresets(RadioPresets presets) {
                stack.set(ModDataComponents.PRESETS.get(), presets);
                changed.run();
            }

            @Override
            public boolean isOn() {
                return ModuleRadio.isOn(stack);
            }

            @Override
            public void setOn(boolean on) {
                stack.set(ModDataComponents.RADIO_ON.get(), on);
                changed.run();
            }
        };
    }
}
