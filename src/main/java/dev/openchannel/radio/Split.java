package dev.openchannel.radio;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record Split(Side side, Optional<Frequency> send) {
    public enum Side {
        LISTEN, BOTH, SEND;

        private static final List<Side> ALL = List.of(values());

        static Side of(long position) {
            return ALL.get((int) Math.clamp(position, 0L, ALL.size() - 1L));
        }
    }

    public static final Split OFF = new Split(Side.BOTH, Optional.empty());

    private static final Codec<Side> SIDE = Codec.INT.xmap(Side::of, Side::ordinal);
    public static final Codec<Split> CODEC = RecordCodecBuilder.create(fields -> fields.group(
            SIDE.fieldOf("side").forGetter(Split::side),
            Frequency.CODEC.optionalFieldOf("send").forGetter(Split::send)).apply(fields, Split::new));
    public static final StreamCodec<ByteBuf, Split> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(Side::of, Side::ordinal), Split::side,
            ByteBufCodecs.optional(Frequency.STREAM_CODEC), Split::send,
            Split::new);

    public boolean on() {
        return side != Side.BOTH && send.isPresent();
    }

    public boolean tunesSend() {
        return on() && side == Side.SEND;
    }

    public Split withSend(Frequency frequency) {
        return new Split(side, Optional.of(frequency));
    }

    public Split turned(int steps, Frequency listen) {
        return new Split(Side.of((long) side.ordinal() + steps), Optional.of(send.orElse(listen)));
    }

    public String shown(Frequency listen) {
        String heard = BandPlan.DEFAULT.display(listen);
        return on() ? "RX " + heard + ", TX " + BandPlan.DEFAULT.display(send.get()) : heard;
    }

    public record Presets(List<Split> slots) {
        public static final Presets EMPTY = new Presets(List.of());
        public static final Codec<Presets> CODEC = Split.CODEC.listOf().xmap(Presets::new, Presets::slots);
        public static final StreamCodec<ByteBuf, Presets> STREAM_CODEC = Split.STREAM_CODEC
                .apply(ByteBufCodecs.list(RadioPresets.SLOTS)).map(Presets::new, Presets::slots);

        public Presets {
            List<Split> normalized = new ArrayList<>(slots.subList(0, Math.min(RadioPresets.SLOTS, slots.size())));
            while (normalized.size() < RadioPresets.SLOTS) normalized.add(OFF);
            slots = List.copyOf(normalized);
        }

        public Split get(int slot) {
            return slots.get(slot);
        }

        public Presets with(int slot, Split split) {
            List<Split> copy = new ArrayList<>(slots);
            copy.set(slot, split);
            return new Presets(copy);
        }
    }
}
