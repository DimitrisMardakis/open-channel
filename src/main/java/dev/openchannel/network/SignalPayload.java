package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.signal.SignalReports.Update;
import dev.openchannel.signal.SignalStrength;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record SignalPayload(List<Update> updates) implements CustomPacketPayload {
    public static final int MAX_UPDATES = 256;

    public static final Type<SignalPayload> TYPE = new Type<>(OpenChannel.id("signal"));
    private static final StreamCodec<ByteBuf, Update> UPDATE_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Update::channel,
            ByteBufCodecs.VAR_INT, Update::percent,
            ByteBufCodecs.VAR_INT, Update::spareTenths,
            ByteBufCodecs.VAR_INT, Update::volume,
            Update::new);
    public static final StreamCodec<ByteBuf, SignalPayload> STREAM_CODEC =
            UPDATE_CODEC.apply(ByteBufCodecs.list(MAX_UPDATES)).map(SignalPayload::new, SignalPayload::updates);

    @Override
    public Type<SignalPayload> type() {
        return TYPE;
    }

    static void handle(SignalPayload payload, IPayloadContext context) {
        for (Update update : payload.updates()) {
            SignalStrength.set(update.channel(), Math.clamp(update.percent(), 1, 100) / 100f,
                    update.spareDb());
            SignalStrength.setVolume(update.channel(), Math.clamp(update.volume(), 0, 100) / 100f);
        }
    }
}
