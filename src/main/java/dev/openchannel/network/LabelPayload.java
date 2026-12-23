package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.Controls;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record LabelPayload(BlockPos rack, int bay, int control, String text) implements CustomPacketPayload {
    private static final int LONGEST = 64;

    public static final Type<LabelPayload> TYPE = new Type<>(OpenChannel.id("write_label"));
    public static final StreamCodec<ByteBuf, LabelPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, LabelPayload::rack,
            ByteBufCodecs.VAR_INT, LabelPayload::bay,
            ByteBufCodecs.VAR_INT, LabelPayload::control,
            ByteBufCodecs.stringUtf8(LONGEST), LabelPayload::text,
            LabelPayload::new);

    public LabelPayload(Controls.Place place, String text) {
        this(place.rack(), place.bay(), place.control(), text);
    }

    @Override
    public Type<LabelPayload> type() { return TYPE; }

    static void handle(LabelPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !ControlPayload.allowed(player, payload.rack())) return;
        Controls.write(player.serverLevel(), new Controls.Place(payload.rack(), payload.bay(), payload.control()),
                payload.text(), player);
    }
}
