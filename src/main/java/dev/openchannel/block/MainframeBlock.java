package dev.openchannel.block;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class MainframeBlock extends Block {
    public MainframeBlock(Properties properties) {
        super(properties);
    }

    public static UUID siteIdAt(ResourceKey<Level> dimension, BlockPos at) {
        return new UUID(at.asLong(), dimension.location().hashCode());
    }

    public static BlockPos positionOf(UUID siteId) {
        return BlockPos.of(siteId.getMostSignificantBits());
    }

    public static final int MOST_RACKS = 16;

    public static int capacityAt(LevelReader level, BlockPos mainframe) {
        if (!(level.getBlockState(mainframe).getBlock() instanceof MainframeBlock)) return 0;
        Set<BlockPos> racks = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(mainframe);
        while (!queue.isEmpty() && racks.size() < MOST_RACKS) {
            BlockPos at = queue.poll();
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (!(level.getBlockState(next).getBlock() instanceof RackBlock)) continue;
                if (!racks.add(next)) continue;
                queue.add(next);
            }
        }
        return racks.size();
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState was, boolean moving) {
        super.onPlace(state, level, pos, was, moving);
        if (!was.is(state.getBlock())) Landline.networkChangedAt(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        if (!now.is(state.getBlock())) Landline.networkChangedAt(level, pos);
    }
}
