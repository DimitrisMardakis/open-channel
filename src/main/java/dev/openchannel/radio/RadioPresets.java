package dev.openchannel.radio;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public record RadioPresets(List<Optional<Frequency>> slots) {
    public static final int SLOTS = 4;
    private static final int EMPTY_MARKER = -1;

    public static final RadioPresets EMPTY = new RadioPresets(Collections.nCopies(SLOTS, Optional.empty()));

    public static final Codec<RadioPresets> CODEC =
            Codec.INT.listOf().xmap(RadioPresets::fromInts, RadioPresets::toInts);
    public static final StreamCodec<ByteBuf, RadioPresets> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(SLOTS)).map(RadioPresets::fromInts, RadioPresets::toInts);

    public RadioPresets {
        List<Optional<Frequency>> normalized = new ArrayList<>(slots.subList(0, Math.min(SLOTS, slots.size())));
        while (normalized.size() < SLOTS) normalized.add(Optional.empty());
        slots = List.copyOf(normalized);
    }

    private static RadioPresets fromInts(List<Integer> values) {
        List<Optional<Frequency>> slots = new ArrayList<>();
        for (int value : values) {
            slots.add(value < 0 ? Optional.empty() : Optional.of(Frequency.ofHundredths(value)));
        }
        return new RadioPresets(slots);
    }

    private static List<Integer> toInts(RadioPresets presets) {
        List<Integer> values = new ArrayList<>();
        for (Optional<Frequency> slot : presets.slots) values.add(slot.map(Frequency::hundredths).orElse(EMPTY_MARKER));
        return values;
    }

    public static boolean isValidSlot(int slot) {
        return slot >= 0 && slot < SLOTS;
    }

    public Optional<Frequency> get(int slot) {
        return slots.get(slot);
    }

    public RadioPresets with(int slot, Frequency frequency) {
        List<Optional<Frequency>> copy = new ArrayList<>(slots);
        copy.set(slot, Optional.of(frequency));
        return new RadioPresets(copy);
    }

    public RadioPresets cleared(int slot) {
        List<Optional<Frequency>> copy = new ArrayList<>(slots);
        copy.set(slot, Optional.empty());
        return new RadioPresets(copy);
    }

    public boolean isEmpty() {
        return slots.stream().noneMatch(Optional::isPresent);
    }

    public int indexOf(Frequency frequency) {
        for (int slot = 0; slot < SLOTS; slot++) {
            if (slots.get(slot).filter(frequency::equals).isPresent()) return slot;
        }
        return -1;
    }

    public int nextFrom(Frequency current) {
        return nextAfter(indexOf(current));
    }

    public int nextAfter(int start) {
        for (int offset = 1; offset <= SLOTS; offset++) {
            int slot = Math.floorMod(start + offset, SLOTS);
            if (slots.get(slot).isPresent()) return slot;
        }
        return -1;
    }
}
