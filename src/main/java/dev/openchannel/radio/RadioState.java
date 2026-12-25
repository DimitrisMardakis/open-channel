package dev.openchannel.radio;

import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public interface RadioState {
    Frequency storedFrequency();

    void setFrequency(Frequency frequency);

    RadioPresets presets();

    void setPresets(RadioPresets presets);

    boolean isOn();

    void setOn(boolean on);

    default Split split() {
        return Split.OFF;
    }

    default void setSplit(Split split) {}

    default Split splitPreset(int slot) {
        return Split.OFF;
    }

    default void setSplitPreset(int slot, Split split) {}

    default Frequency tunedFrequency() {
        return split().tunesSend() ? split().send().get() : storedFrequency();
    }

    default void tune(Frequency frequency) {
        if (split().tunesSend()) setSendFrequency(frequency);
        else setFrequency(frequency);
    }

    default void setSendFrequency(Frequency frequency) {}

    default int activePreset() {
        return -1;
    }

    default void setActivePreset(int slot) {}

    @Nullable
    default UUID sealedCode() {
        return null;
    }

    default void setSealedCode(@Nullable UUID sealed) {}

    static RadioState of(ItemStack stack) {
        return new RadioState() {
            @Override
            public Frequency storedFrequency() {
                return stack.getOrDefault(ModDataComponents.FREQUENCY.get(), Frequency.ofHundredths(0));
            }

            @Override
            public void setFrequency(Frequency frequency) {
                CarriedRadio.listenOn(stack, frequency);
            }

            @Override
            public void setSendFrequency(Frequency frequency) {
                CarriedRadio.sendOn(stack, frequency);
            }

            @Override
            public Split split() {
                return HandheldRadioItem.split(stack);
            }

            @Override
            public void setSplit(Split split) {
                stack.set(ModDataComponents.SPLIT.get(), split);
            }

            @Override
            public Split splitPreset(int slot) {
                return HandheldRadioItem.splitPresets(stack).get(slot);
            }

            @Override
            public void setSplitPreset(int slot, Split split) {
                stack.set(ModDataComponents.SPLIT_PRESETS.get(), HandheldRadioItem.splitPresets(stack).with(slot, split));
            }

            @Override
            public int activePreset() {
                return CarriedRadio.activePreset(stack);
            }

            @Override
            public void setActivePreset(int slot) {
                stack.set(ModDataComponents.ACTIVE_PRESET.get(), slot);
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

            @Override
            public UUID sealedCode() {
                return stack.get(ModDataComponents.SCRAMBLER_CODE.get());
            }

            @Override
            public void setSealedCode(@Nullable UUID sealed) {
                stack.set(ModDataComponents.SCRAMBLER_CODE.get(), sealed);
            }
        };
    }
}
