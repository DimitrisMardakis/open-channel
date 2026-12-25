package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AimedAntennaBlock;
import dev.openchannel.block.AimedAntennaBlockEntity;
import dev.openchannel.block.AntennaAim;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public record AimPayload(BlockPos antenna, int swingHalves, int tiltHalves) implements CustomPacketPayload {
    private static final Map<UUID, BlockPos> GRABBED = new HashMap<>();

    public static final Type<AimPayload> TYPE = new Type<>(OpenChannel.id("aim_antenna"));
    public static final StreamCodec<ByteBuf, AimPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, AimPayload::antenna,
            ByteBufCodecs.VAR_INT, AimPayload::swingHalves,
            ByteBufCodecs.VAR_INT, AimPayload::tiltHalves,
            AimPayload::new);

    public AimPayload(BlockPos antenna, AntennaAim aim) {
        this(antenna, aim.swingHalves(), aim.tiltHalves());
    }

    @Override
    public Type<AimPayload> type() { return TYPE; }

    public static void grabbed(Player player, BlockPos antenna) {
        GRABBED.put(player.getUUID(), antenna.immutable());
    }

    static void forget(UUID player) {
        GRABBED.remove(player);
    }

    static void clear() {
        GRABBED.clear();
    }

    static void handle(AimPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) payload.applyFor(player);
    }

    public boolean applyFor(ServerPlayer player) {
        if (!antenna.equals(GRABBED.get(player.getUUID())) || !ControlPayload.allowed(player, antenna)) return false;
        if (!(player.serverLevel().getBlockEntity(antenna) instanceof AimedAntennaBlockEntity found)
                || !(found.getBlockState().getBlock() instanceof AimedAntennaBlock block)) return false;
        GRABBED.remove(player.getUUID());
        found.setAim(AntennaAim.ofHalves(swingHalves, tiltHalves));
        block.tell(player.serverLevel(), antenna, player);
        return true;
    }
}
