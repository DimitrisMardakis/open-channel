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
        if (HandheldRadioItem.split(stack).tunesSend()) sendOn(stack, frequency);
        else listenOn(stack, frequency);
    }

    public static void listenOn(ItemStack stack, Frequency frequency) {
        remember(stack, frequency, HandheldRadioItem.split(stack));
    }

    public static void sendOn(ItemStack stack, Frequency frequency) {
        remember(stack, HandheldRadioItem.frequency(stack), HandheldRadioItem.split(stack).withSend(frequency));
    }

    public static boolean turnSplit(ItemStack stack, int steps) {
        Split was = HandheldRadioItem.split(stack), now = was.turned(steps, HandheldRadioItem.frequency(stack));
        if (now.side() == was.side()) return false;
        remember(stack, HandheldRadioItem.frequency(stack), now);
        return true;
    }

    private static void remember(ItemStack stack, Frequency listen, Split split) {
        int active = activePreset(stack);
        stack.set(ModDataComponents.FREQUENCY.get(), listen);
        stack.set(ModDataComponents.SPLIT.get(), split);
        stack.set(ModDataComponents.PRESETS.get(), HandheldRadioItem.presets(stack).with(active, listen));
        stack.set(ModDataComponents.SPLIT_PRESETS.get(), HandheldRadioItem.splitPresets(stack).with(active, split));
        stack.set(ModDataComponents.ACTIVE_PRESET.get(), active);
    }

    public static boolean choosePreset(ItemStack stack, int slot) {
        if (!RadioPresets.isValidSlot(slot)) return false;
        int active = activePreset(stack);
        Frequency was = HandheldRadioItem.frequency(stack);
        RadioPresets presets = HandheldRadioItem.presets(stack);
        Split split = HandheldRadioItem.split(stack);
        Split.Presets splits = HandheldRadioItem.splitPresets(stack);
        if (presets.get(active).isEmpty()) {
            presets = presets.with(active, was);
            splits = splits.with(active, split);
        }
        if (presets.get(slot).isPresent()) split = splits.get(slot);
        Frequency now = presets.get(slot).map(OpenChannelConfig.bandOrDefault()::clamp).orElse(was);
        stack.set(ModDataComponents.PRESETS.get(), presets.with(slot, now));
        stack.set(ModDataComponents.ACTIVE_PRESET.get(), slot);
        stack.set(ModDataComponents.FREQUENCY.get(), now);
        stack.set(ModDataComponents.SPLIT.get(), split);
        stack.set(ModDataComponents.SPLIT_PRESETS.get(), splits.with(slot, split));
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
