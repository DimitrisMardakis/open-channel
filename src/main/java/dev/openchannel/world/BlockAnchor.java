package dev.openchannel.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface BlockAnchor {
    BlockAnchor FIXED = (level, at) -> at.getCenter();

    @Nullable
    Vec3 worldPosition(ServerLevel level, BlockPos at);
}
