package dev.openchannel.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class BlockAnchors {
    private static volatile BlockAnchor current = BlockAnchor.FIXED;

    private BlockAnchors() {}

    public static BlockAnchor current() {
        return current;
    }

    public static void install(BlockAnchor anchor) {
        current = anchor;
    }

    public static boolean within(ServerPlayer player, BlockPos at, double reach) {
        return within(player.serverLevel(), player.position(), at, reach);
    }

    public static boolean within(net.minecraft.server.level.ServerLevel level, Vec3 from, BlockPos at,
                                 double reach) {
        Vec3 where = current.worldPosition(level, at);
        return where != null && from.distanceToSqr(where) <= reach * reach;
    }

    public static void reset() {
        current = BlockAnchor.FIXED;
    }
}
