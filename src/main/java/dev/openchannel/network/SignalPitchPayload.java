package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.signal.SignalPitch;
import dev.openchannel.signal.SignalReports.PitchUpdate;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record SignalPitchPayload(List<PitchUpdate> updates) implements CustomPacketPayload {
    public static final int MAX_UPDATES = 256;
    public static final Type<SignalPitchPayload> TYPE = new Type<>(OpenChannel.id("signal_pitch"));
    private static final StreamCodec<ByteBuf, PitchUpdate> UPDATE_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PitchUpdate::channel,
            ByteBufCodecs.VAR_INT, PitchUpdate::permille,
            PitchUpdate::new);
    public static final StreamCodec<ByteBuf, SignalPitchPayload> STREAM_CODEC =
            UPDATE_CODEC.apply(ByteBufCodecs.list(MAX_UPDATES)).map(SignalPitchPayload::new, SignalPitchPayload::updates);

    @Override
    public Type<SignalPitchPayload> type() {
        return TYPE;
    }

    static void handle(SignalPitchPayload payload, IPayloadContext context) {
        for (PitchUpdate update : payload.updates()) {
            SignalPitch.set(update.channel(), update.permille() / 1000f);
        }
    }
}
