package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.radio.ScrambleCode;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record WheelsPayload(BlockPos rack, int bay, ScrambleCode code) implements CustomPacketPayload {
    public static final Type<WheelsPayload> TYPE = new Type<>(OpenChannel.id("rack_wheels"));
    public static final StreamCodec<ByteBuf, WheelsPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, WheelsPayload::rack,
            ByteBufCodecs.VAR_INT, WheelsPayload::bay,
            ScrambleCode.STREAM_CODEC, WheelsPayload::code,
            WheelsPayload::new);

    @Override
    public Type<WheelsPayload> type() { return TYPE; }

    static void handle(WheelsPayload payload, IPayloadContext context) {
        switch (context.player().level().getBlockEntity(payload.rack())) {
            case RackBlockEntity rack -> rack.showWheels(payload.bay(), payload.code());
            case RadioBlockEntity radio -> radio.showCode(payload.code());
            case null, default -> {}
        }
    }
}
