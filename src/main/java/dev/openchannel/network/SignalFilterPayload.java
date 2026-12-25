package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.SoundMode;
import dev.openchannel.signal.SignalFilter;
import dev.openchannel.signal.SignalReports;
import dev.openchannel.signal.SignalReports.FilterUpdate;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record SignalFilterPayload(List<FilterUpdate> updates) implements CustomPacketPayload {
    public static final int MAX_UPDATES = 256;
    public static final Type<SignalFilterPayload> TYPE = new Type<>(OpenChannel.id("signal_filter"));
    private static final StreamCodec<ByteBuf, FilterUpdate> UPDATE_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, FilterUpdate::channel,
            ByteBufCodecs.VAR_INT, FilterUpdate::sound,
            ByteBufCodecs.VAR_INT, FilterUpdate::feedback,
            FilterUpdate::new);
    public static final StreamCodec<ByteBuf, SignalFilterPayload> STREAM_CODEC =
            UPDATE_CODEC.apply(ByteBufCodecs.list(MAX_UPDATES)).map(SignalFilterPayload::new,
                    SignalFilterPayload::updates);

    @Override
    public Type<SignalFilterPayload> type() {
        return TYPE;
    }

    static void handle(SignalFilterPayload payload, IPayloadContext context) {
        SoundMode[] modes = SoundMode.values();
        for (FilterUpdate update : payload.updates()) {
            int index = Math.clamp(update.sound(), 0, modes.length - 1);
            SignalFilter.set(update.channel(), modes[index],
                    Math.clamp(update.feedback() / (float) SignalReports.FEEDBACK_STEPS, 0f, 1f));
        }
    }
}
