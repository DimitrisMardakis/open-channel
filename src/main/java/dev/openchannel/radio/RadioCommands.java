package dev.openchannel.radio;

import dev.openchannel.item.RsaKeyCardItem;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.UUID;

public final class RadioCommands {
    public static final int MAX_STEPS = 10_000;
    public static final double PLACED_REACH_ALLOWANCE = 4.0;

    public enum Result { OK, RADIO_NOT_FOUND, OUT_OF_BAND, INVALID, NO_PRESETS, NO_RSA_KEY }

    private record Lookup(Optional<RadioState> radio, Result failure) {
        static Lookup found(RadioState radio) {
            return new Lookup(Optional.of(radio), Result.OK);
        }

        static Lookup failed(Result failure) {
            return new Lookup(Optional.empty(), failure);
        }
    }

    private RadioCommands() {}

    public static ItemStack findCarried(Player player, UUID radioId) {
        ItemStack[] found = {ItemStack.EMPTY};
        RadioIdentity.forEachRadio(player, stack -> {
            if (found[0].isEmpty() && radioId.equals(stack.get(ModDataComponents.RADIO_ID.get()))) found[0] = stack;
        });
        return found[0];
    }

    private static Lookup find(Player player, RadioTarget target) {
        return switch (target) {
            case RadioTarget.Carried carried -> {
                ItemStack stack = findCarried(player, carried.radioId());
                yield stack.isEmpty() ? Lookup.failed(Result.RADIO_NOT_FOUND) : Lookup.found(RadioState.of(stack));
            }
        };
    }

    public static Result setFrequency(Player player, RadioTarget target, Frequency frequency, FrequencyBand band) {
        return setFrequency(player, target, false, frequency, band);
    }

    public static Result setFrequency(Player player, RadioTarget target, boolean sending, Frequency frequency,
                                      FrequencyBand band) {
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        if (!band.contains(frequency)) return Result.OUT_OF_BAND;
        RadioState radio = lookup.radio().get();
        if (sending && !radio.split().on()) return Result.INVALID;
        if (sending) radio.setSendFrequency(frequency);
        else radio.setFrequency(frequency);
        return Result.OK;
    }

    public static Result step(Player player, RadioTarget target, int steps, FrequencyBand band) {
        if (steps == 0 || Math.abs(steps) > MAX_STEPS) return Result.INVALID;
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        RadioState radio = lookup.radio().get();
        radio.tune(band.step(radio.tunedFrequency(), steps));
        return Result.OK;
    }

    public static Result setPreset(Player player, RadioTarget target, int slot, Optional<Frequency> frequency,
                                   FrequencyBand band) {
        return setPreset(player, target, slot, frequency, Optional.empty(), band);
    }

    public static Result setPreset(Player player, RadioTarget target, int slot, Optional<Frequency> frequency,
                                   Optional<Frequency> send, FrequencyBand band) {
        if (!RadioPresets.isValidSlot(slot)) return Result.INVALID;
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        if (frequency.isPresent() && !band.contains(frequency.get())) return Result.OUT_OF_BAND;
        if (send.isPresent() && !band.contains(send.get())) return Result.OUT_OF_BAND;

        RadioState radio = lookup.radio().get();
        RadioPresets presets = radio.presets();
        radio.setPresets(frequency.map(f -> presets.with(slot, f)).orElse(presets.cleared(slot)));
        radio.setSplitPreset(slot, frequency.isEmpty() ? Split.OFF
                : send.map(radio.split()::withSend).orElse(radio.split()));
        return Result.OK;
    }

    public static Result nextPreset(Player player, RadioTarget target, FrequencyBand band) {
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();

        RadioState radio = lookup.radio().get();
        RadioPresets presets = radio.presets();
        int active = radio.activePreset();
        boolean tunedHere = RadioPresets.isValidSlot(active) && presets.get(active).filter(radio.storedFrequency()::equals).isPresent();
        int slot = tunedHere ? presets.nextAfter(active) : presets.nextFrom(radio.storedFrequency());
        if (slot < 0) return Result.NO_PRESETS;
        radio.setActivePreset(slot);
        radio.setSplit(radio.splitPreset(slot));
        radio.setFrequency(band.clamp(presets.get(slot).orElseThrow()));
        return Result.OK;
    }

    public static Result useControl(Player player, RadioTarget target, int control, int steps) {
        if (Math.abs((long) steps) > MAX_STEPS) return Result.INVALID;
        ItemStack stack = findCarried(player, target.radioId());
        if (stack.isEmpty()) return Result.RADIO_NOT_FOUND;
        return HandheldFront.turn(stack, control, steps) ? Result.OK : Result.INVALID;
    }

    public static Result setCode(Player player, RadioTarget target, ScrambleCode code) {
        MinecraftServer server = player.level().getServer();
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        if (server == null || code.isChain()) return Result.INVALID;
        lookup.radio().get().setSealedCode(ScrambleSeal.of(server).close(code));
        return Result.OK;
    }

    public static Optional<ScrambleCode> codeOf(Player player, RadioTarget target) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return Optional.empty();
        return find(player, target).radio().map(radio -> ScrambleSeal.of(server).open(radio.sealedCode()));
    }

    public static Result loadRsaKey(Player player, RadioTarget target) {
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        ItemStack carried = player.containerMenu.getCarried();
        if (carried.getItem() instanceof RsaKeyCardItem && RsaKeyCardItem.hasKey(carried)) {
            lookup.radio().get().setSealedCode(RsaKeyCardItem.keyOf(carried));
            return Result.OK;
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.getItem() instanceof RsaKeyCardItem && RsaKeyCardItem.hasKey(offhand)) {
            lookup.radio().get().setSealedCode(RsaKeyCardItem.keyOf(offhand));
            return Result.OK;
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() instanceof RsaKeyCardItem && RsaKeyCardItem.hasKey(stack)) {
                lookup.radio().get().setSealedCode(RsaKeyCardItem.keyOf(stack));
                return Result.OK;
            }
        }
        return Result.NO_RSA_KEY;
    }

    public static Result setPower(Player player, RadioTarget target, boolean on) {
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        lookup.radio().get().setOn(on);
        return Result.OK;
    }
}
