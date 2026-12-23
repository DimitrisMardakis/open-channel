package dev.openchannel.radio;

import dev.openchannel.block.RadioBlockEntity;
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

    public enum Result { OK, RADIO_NOT_FOUND, TOO_FAR, OUT_OF_BAND, INVALID, NO_PRESETS, NO_RSA_KEY }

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
            case RadioTarget.Placed placed -> {
                if (!(player.level().getBlockEntity(placed.pos()) instanceof RadioBlockEntity radio)
                        || !placed.radioId().equals(radio.radioId())) {
                    yield Lookup.failed(Result.RADIO_NOT_FOUND);
                }
                yield player.canInteractWithBlock(placed.pos(), PLACED_REACH_ALLOWANCE)
                        ? Lookup.found(radio) : Lookup.failed(Result.TOO_FAR);
            }
        };
    }

    public static Result setFrequency(Player player, RadioTarget target, Frequency frequency, FrequencyBand band) {
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        if (!band.contains(frequency)) return Result.OUT_OF_BAND;
        lookup.radio().get().setFrequency(frequency);
        return Result.OK;
    }

    public static Result step(Player player, RadioTarget target, int steps, FrequencyBand band) {
        if (steps == 0 || Math.abs(steps) > MAX_STEPS) return Result.INVALID;
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        RadioState radio = lookup.radio().get();
        radio.setFrequency(band.step(radio.storedFrequency(), steps));
        return Result.OK;
    }

    public static Result setPreset(Player player, RadioTarget target, int slot, Optional<Frequency> frequency,
                                   FrequencyBand band) {
        if (!RadioPresets.isValidSlot(slot)) return Result.INVALID;
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        if (frequency.isPresent() && !band.contains(frequency.get())) return Result.OUT_OF_BAND;

        RadioState radio = lookup.radio().get();
        RadioPresets presets = radio.presets();
        radio.setPresets(frequency.map(f -> presets.with(slot, f)).orElse(presets.cleared(slot)));
        return Result.OK;
    }

    public static Result nextPreset(Player player, RadioTarget target, FrequencyBand band) {
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();

        RadioState radio = lookup.radio().get();
        int slot = radio.presets().nextFrom(radio.storedFrequency());
        if (slot < 0) return Result.NO_PRESETS;
        radio.setFrequency(band.clamp(radio.presets().get(slot).orElseThrow()));
        return Result.OK;
    }

    public static Result setCode(Player player, RadioTarget target, ScrambleCode code) {
        MinecraftServer server = player.level().getServer();
        Lookup lookup = find(player, target);
        if (lookup.radio().isEmpty()) return lookup.failure();
        if (server == null) return Result.INVALID;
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
