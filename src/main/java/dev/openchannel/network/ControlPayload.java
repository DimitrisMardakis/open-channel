package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.Controls;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.world.BlockAnchors;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ControlPayload(BlockPos rack, int bay, int control, int steps) implements CustomPacketPayload {
    static final CommandRateLimiter RATE_LIMITER = new CommandRateLimiter(20, 0.5);
    private static final double REACH = 8.0;

    public static final Type<ControlPayload> TYPE = new Type<>(OpenChannel.id("use_control"));
    public static final StreamCodec<ByteBuf, ControlPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ControlPayload::rack,
            ByteBufCodecs.VAR_INT, ControlPayload::bay,
            ByteBufCodecs.VAR_INT, ControlPayload::control,
            ByteBufCodecs.VAR_INT, ControlPayload::steps,
            ControlPayload::new);

    public ControlPayload(Controls.Place place, int steps) {
        this(place.rack(), place.bay(), place.control(), steps);
    }

    @Override
    public Type<ControlPayload> type() { return TYPE; }

    static boolean allowed(ServerPlayer player, BlockPos rack) {
        return !player.isSpectator() && RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())
                && BlockAnchors.within(player, rack, REACH);
    }

    static void handle(ControlPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !allowed(player, payload.rack())) return;
        Controls.use(player.serverLevel(), new Controls.Place(payload.rack(), payload.bay(), payload.control()),
                payload.steps(), player);
    }
}
