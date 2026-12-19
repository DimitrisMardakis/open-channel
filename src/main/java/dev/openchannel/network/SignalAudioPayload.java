package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.signal.SignalReports.AudioUpdate;
import dev.openchannel.voice.ChannelAudio;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record SignalAudioPayload(List<AudioUpdate> updates) implements CustomPacketPayload {
    public static final int MAX_UPDATES = 64;
    public static final int MAX_STEPS = 64;
    public static final Type<SignalAudioPayload> TYPE = new Type<>(OpenChannel.id("signal_audio"));
    private static final StreamCodec<ByteBuf, AudioUpdate> UPDATE_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, AudioUpdate::channel,
            AudioStep.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_STEPS)), AudioUpdate::steps,
            AudioUpdate::new);
    public static final StreamCodec<ByteBuf, SignalAudioPayload> STREAM_CODEC =
            UPDATE_CODEC.apply(ByteBufCodecs.list(MAX_UPDATES)).map(SignalAudioPayload::new, SignalAudioPayload::updates);

    @Override
    public Type<SignalAudioPayload> type() {
        return TYPE;
    }

    static void handle(SignalAudioPayload payload, IPayloadContext context) {
        for (AudioUpdate update : payload.updates()) ChannelAudio.set(update.channel(), update.steps());
    }
}
