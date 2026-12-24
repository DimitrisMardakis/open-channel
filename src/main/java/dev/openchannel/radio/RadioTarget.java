package dev.openchannel.radio;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

public sealed interface RadioTarget {
    UUID radioId();

    record Carried(UUID radioId) implements RadioTarget {}

    StreamCodec<ByteBuf, RadioTarget> STREAM_CODEC =
            UUIDUtil.STREAM_CODEC.map(Carried::new, RadioTarget::radioId);
}
