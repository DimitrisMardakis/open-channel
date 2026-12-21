package dev.openchannel.radio;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public sealed interface RadioTarget {
    UUID radioId();

    record Carried(UUID radioId) implements RadioTarget {}

    record Placed(BlockPos pos, UUID radioId) implements RadioTarget {}

    record Module(BlockPos rack, int bay) implements RadioTarget {
        public Module {
            rack = rack.immutable();
        }

        @Override
        public UUID radioId() {
            return UUID.nameUUIDFromBytes(("rack_module:" + rack.asLong() + ":" + bay).getBytes(StandardCharsets.UTF_8));
        }
    }

    StreamCodec<ByteBuf, RadioTarget> STREAM_CODEC = StreamCodec.of((buffer, target) -> {
        switch (target) {
            case Carried carried -> {
                ByteBufCodecs.VAR_INT.encode(buffer, 0);
                UUIDUtil.STREAM_CODEC.encode(buffer, carried.radioId());
            }
            case Placed placed -> {
                ByteBufCodecs.VAR_INT.encode(buffer, 1);
                UUIDUtil.STREAM_CODEC.encode(buffer, placed.radioId());
                BlockPos.STREAM_CODEC.encode(buffer, placed.pos());
            }
            case Module module -> {
                ByteBufCodecs.VAR_INT.encode(buffer, 2);
                BlockPos.STREAM_CODEC.encode(buffer, module.rack());
                ByteBufCodecs.VAR_INT.encode(buffer, module.bay());
            }
        }
    }, buffer -> switch (ByteBufCodecs.VAR_INT.decode(buffer)) {
        case 0 -> new Carried(UUIDUtil.STREAM_CODEC.decode(buffer));
        case 1 -> {
            UUID id = UUIDUtil.STREAM_CODEC.decode(buffer);
            yield new Placed(BlockPos.STREAM_CODEC.decode(buffer), id);
        }
        default -> new Module(BlockPos.STREAM_CODEC.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer));
    });
}
