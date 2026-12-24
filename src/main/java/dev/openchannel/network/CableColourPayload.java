package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.CableColours;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record CableColourPayload(CableColours.Click click) implements CustomPacketPayload {
    public static final Type<CableColourPayload> TYPE = new Type<>(OpenChannel.id("colour_cable"));
    public static final StreamCodec<FriendlyByteBuf, CableColourPayload> STREAM_CODEC =
            StreamCodec.of(CableColourPayload::write, CableColourPayload::read);

    @Override
    public Type<CableColourPayload> type() { return TYPE; }

    private static void write(FriendlyByteBuf buffer, CableColourPayload payload) {
        CableColours.Click click = payload.click();
        buffer.writeBlockPos(click.rack());
        buffer.writeVarInt(click.bay());
        buffer.writeVarInt(click.port());
        buffer.writeBoolean(click.leaving());
        buffer.writeVec3(click.at());
        buffer.writeBoolean(click.bare());
    }

    private static CableColourPayload read(FriendlyByteBuf buffer) {
        return new CableColourPayload(new CableColours.Click(buffer.readBlockPos(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readBoolean(), buffer.readVec3(), buffer.readBoolean()));
    }

    static void handle(CableColourPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!ControlPayload.RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return;
        CableColours.use(player.serverLevel(), player, payload.click());
    }
}
