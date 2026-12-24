package dev.openchannel.radio;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class CarriedRadio {
    public static final int VOLUME_STEPS = RadioFront.VOLUME_STEPS;

    private CarriedRadio() {}

    public static int activePreset(ItemStack stack) {
        Integer chosen = stack.get(ModDataComponents.ACTIVE_PRESET.get());
        if (chosen != null && RadioPresets.isValidSlot(chosen)) return chosen;
        RadioPresets presets = HandheldRadioItem.presets(stack);
        int tunedHere = presets.indexOf(HandheldRadioItem.storedFrequency(stack));
        if (tunedHere >= 0) return tunedHere;
        for (int slot = 0; slot < RadioPresets.SLOTS; slot++) {
            if (presets.get(slot).isEmpty()) return slot;
        }
        return 0;
    }

    public static void tune(ItemStack stack, Frequency frequency) {
        int active = activePreset(stack);
        stack.set(ModDataComponents.FREQUENCY.get(), frequency);
        stack.set(ModDataComponents.PRESETS.get(), HandheldRadioItem.presets(stack).with(active, frequency));
        stack.set(ModDataComponents.ACTIVE_PRESET.get(), active);
    }

    public static boolean choosePreset(ItemStack stack, int slot) {
        if (!RadioPresets.isValidSlot(slot)) return false;
        int active = activePreset(stack);
        Frequency was = HandheldRadioItem.frequency(stack);
        RadioPresets presets = HandheldRadioItem.presets(stack);
        if (presets.get(active).isEmpty()) presets = presets.with(active, was);
        Frequency now = presets.get(slot).map(OpenChannelConfig.bandOrDefault()::clamp).orElse(was);
        stack.set(ModDataComponents.PRESETS.get(), presets.with(slot, now));
        stack.set(ModDataComponents.ACTIVE_PRESET.get(), slot);
        stack.set(ModDataComponents.FREQUENCY.get(), now);
        return true;
    }

    public static int volumeSteps(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(ModDataComponents.VOLUME.get(), VOLUME_STEPS), 0, VOLUME_STEPS);
    }

    public static boolean setVolumeSteps(ItemStack stack, int steps) {
        int now = Math.clamp(steps, 0, VOLUME_STEPS);
        if (now == volumeSteps(stack)) return false;
        stack.set(ModDataComponents.VOLUME.get(), now);
        return true;
    }

    public static float quietest(Player player) {
        float[] volume = {1f};
        RadioIdentity.forEachRadio(player, stack -> {
            if (HandheldRadioItem.isOn(stack)) volume[0] = Math.min(volume[0], volume(stack));
        });
        return volume[0];
    }

    public static float volume(ItemStack stack) {
        return (float) volumeSteps(stack) / VOLUME_STEPS;
    }
}
