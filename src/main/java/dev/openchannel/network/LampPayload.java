package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record LampPayload(BlockPos rack, int lamps) implements CustomPacketPayload {
    public static final Type<LampPayload> TYPE = new Type<>(OpenChannel.id("rack_lamps"));
    public static final StreamCodec<ByteBuf, LampPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, LampPayload::rack,
            ByteBufCodecs.INT, LampPayload::lamps,
            LampPayload::new);

    @Override
    public Type<LampPayload> type() { return TYPE; }

    static void handle(LampPayload payload, IPayloadContext context) {
        if (context.player().level().getBlockEntity(payload.rack()) instanceof RackBlockEntity rack) {
            rack.showLamps(payload.lamps());
        }
    }
}
