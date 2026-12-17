package dev.openchannel.radio;

import dev.openchannel.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;

public interface RadioState {
    Frequency storedFrequency();

    void setFrequency(Frequency frequency);

    RadioPresets presets();

    void setPresets(RadioPresets presets);

    boolean isOn();

    void setOn(boolean on);

    static RadioState of(ItemStack stack) {
        return new RadioState() {
            @Override
            public Frequency storedFrequency() {
                return stack.getOrDefault(ModDataComponents.FREQUENCY.get(), Frequency.ofHundredths(0));
            }

            @Override
            public void setFrequency(Frequency frequency) {
                stack.set(ModDataComponents.FREQUENCY.get(), frequency);
            }

            @Override
            public RadioPresets presets() {
                return stack.getOrDefault(ModDataComponents.PRESETS.get(), RadioPresets.EMPTY);
            }

            @Override
            public void setPresets(RadioPresets presets) {
                stack.set(ModDataComponents.PRESETS.get(), presets);
            }

            @Override
            public boolean isOn() {
                return Boolean.TRUE.equals(stack.get(ModDataComponents.RADIO_ON.get()));
            }

            @Override
            public void setOn(boolean on) {
                stack.set(ModDataComponents.RADIO_ON.get(), on);
            }
        };
    }
}
