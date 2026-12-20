package dev.openchannel.block;

import dev.openchannel.config.OpenChannelConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

public record RackGroup(Set<BlockPos> racks, BlockPos lead, @Nullable BlockPos mainframe) {
    public static RackGroup around(LevelReader level, BlockPos rack) {
        int mostSearched = OpenChannelConfig.rackCapacity() * 4;
        Set<BlockPos> racks = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        BlockPos lead = rack.immutable();
        BlockPos mainframe = null;
        racks.add(lead);
        queue.add(lead);
        while (!queue.isEmpty() && racks.size() < mostSearched) {
            BlockPos at = queue.poll();
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (level.getBlockState(next).getBlock() instanceof MainframeBlock) {
                    if (mainframe == null || next.compareTo(mainframe) < 0) mainframe = next.immutable();
                    continue;
                }
                if (!(level.getBlockState(next).getBlock() instanceof RackBlock) || !racks.add(next)) continue;
                if (next.compareTo(lead) < 0) lead = next;
                queue.add(next);
            }
        }
        return new RackGroup(Set.copyOf(racks), lead, mainframe);
    }

    public int size() {
        return racks.size();
    }

    public int billed() {
        return Math.min(size(), OpenChannelConfig.rackCapacity());
    }
}
