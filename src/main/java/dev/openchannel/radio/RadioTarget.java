package dev.openchannel.radio;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;
import java.util.UUID;

public sealed interface RadioTarget {
    UUID radioId();

    record Carried(UUID radioId) implements RadioTarget {}

    record Placed(BlockPos pos, UUID radioId) implements RadioTarget {}

    StreamCodec<ByteBuf, RadioTarget> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RadioTarget::radioId,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC), target -> target instanceof Placed placed
                    ? Optional.of(placed.pos()) : Optional.empty(),
            (id, pos) -> pos.<RadioTarget>map(p -> new Placed(p, id)).orElseGet(() -> new Carried(id)));
}
