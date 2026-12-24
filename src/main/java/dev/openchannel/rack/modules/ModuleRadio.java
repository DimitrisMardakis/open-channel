package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioState;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class ModuleRadio {
    private static final String ACTIVE_PRESET = "active_preset";

    private ModuleRadio() {}

    public static boolean tunable(ItemStack stack) {
        return Receiver.isReceiver(stack) || Transmitter.isTransmitter(stack);
    }

    public static Frequency frequencyOf(ItemStack stack) {
        Frequency set = stack.get(ModDataComponents.FREQUENCY.get());
        Frequency lowest = OpenChannelConfig.bandOrDefault().minimum();
        return set == null || set.compareTo(lowest) < 0 ? lowest : set;
    }

    public static boolean isOn(ItemStack stack) {
        return !Boolean.FALSE.equals(stack.get(ModDataComponents.RADIO_ON.get()));
    }

    public static RadioPresets presetsOf(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.PRESETS.get(), RadioPresets.EMPTY);
    }

    public static int activePreset(ItemStack stack) {
        CustomData values = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (values.contains(ACTIVE_PRESET)) {
            return Math.clamp(values.copyTag().getInt(ACTIVE_PRESET), 0, RadioPresets.SLOTS - 1);
        }
        return Math.max(0, presetsOf(stack).indexOf(frequencyOf(stack)));
    }

    public static boolean choosePreset(RackBlockEntity rack, int bay, int slot) {
        ItemStack stack = rack.moduleAt(bay);
        int active = activePreset(stack);
        if (slot == active || !RadioPresets.isValidSlot(slot)) return slot == active;
        Frequency was = frequencyOf(stack);
        Frequency now = presetsOf(stack).get(slot).map(OpenChannelConfig.bandOrDefault()::clamp).orElse(was);
        stack.set(ModDataComponents.PRESETS.get(), presetsOf(stack).with(active, was).with(slot, now));
        stack.set(ModDataComponents.FREQUENCY.get(), now);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(ACTIVE_PRESET, slot));
        rack.moduleChanged();
        return true;
    }

    public static boolean nextBand(RackBlockEntity rack, int bay) {
        Frequency next = nextBand(frequencyOf(rack.moduleAt(bay)));
        if (next == null) return false;
        stateOf(rack, bay).setFrequency(next);
        return true;
    }

    @Nullable
    public static Frequency nextBand(Frequency was) {
        FrequencyBand allowed = OpenChannelConfig.bandOrDefault();
        BandPlan.Band here = BandPlan.DEFAULT.band(was);
        List<BandPlan.Band> others = BandPlan.DEFAULT.bands().stream()
                .filter(band -> band != here && band.contains(allowed.clamp(band.minimum()))).toList();
        if (others.isEmpty()) return null;
        BandPlan.Band next = others.stream().filter(band -> band.minimum().compareTo(was) > 0).findFirst()
                .orElse(others.getFirst());
        return allowed.clamp(next.minimum());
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
                int active = ModuleRadio.activePreset(stack);
                stack.set(ModDataComponents.FREQUENCY.get(), frequency);
                if (tunable(stack)) {
                    stack.set(ModDataComponents.PRESETS.get(), presetsOf(stack).with(active, frequency));
                }
                changed.run();
            }

            @Override
            public RadioPresets presets() {
                return presetsOf(stack);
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
