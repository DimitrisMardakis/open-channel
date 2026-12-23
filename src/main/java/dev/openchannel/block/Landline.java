package dev.openchannel.block;

import java.util.function.Predicate;
import dev.openchannel.compat.PowerGridSupport;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class Landline {
    private Landline() {}

    public record Reach(BlockPos at, Feeder worst, int run) {}

    @Nullable
    public static Antenna.Cabled traceFrom(LevelReader level, ResourceKey<Level> dimension, BlockPos from) {
        Reach found = reach(level, from, at -> level.getBlockState(at).getBlock() instanceof MainframeBlock);
        if (found == null) return overCable(level, dimension, from);
        return new Antenna.Cabled(MainframeBlock.siteIdAt(dimension, found.at()), found.worst(), found.run());
    }

    @Nullable
    public static Reach reach(LevelReader level, BlockPos from, Predicate<BlockPos> wanted) {
        for (Direction side : Direction.values()) {
            BlockPos beside = from.relative(side);
            if (wanted.test(beside)) return new Reach(beside, Feeder.NONE, 0);
        }

        Map<BlockPos, Step> seen = new HashMap<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        for (Direction side : Direction.values()) {
            BlockPos beside = from.relative(side);
            if (level.getBlockState(beside).getBlock() instanceof LandlineBlock cable) {
                seen.putIfAbsent(beside, new Step(1, cable.cable()));
                queue.add(beside);
            }
        }

        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            Step step = seen.get(at);
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (wanted.test(next)) return new Reach(next, step.worst(), step.run());
                if (step.run() >= Antenna.Cabled.MOST_RUN_BLOCKS) continue;
                if (!(level.getBlockState(next).getBlock() instanceof LandlineBlock cable)) continue;
                Step onward = new Step(step.run() + 1, step.worst().orWorse(cable.cable()));
                Step had = seen.get(next);
                if (had != null && (had.run() < onward.run()
                        || (had.run() == onward.run() && had.worst().dbPerBlock() <= onward.worst().dbPerBlock()))) {
                    continue;
                }
                seen.put(next, onward);
                queue.add(next);
            }
        }
        return null;
    }

    @Nullable
    private static Antenna.Cabled overCable(LevelReader level, ResourceKey<Level> dimension, BlockPos from) {
        if (!(level instanceof ServerLevel server) || !PowerGridSupport.isEnabled()) return null;
        BlockPos best = null;
        for (BlockPos at : PowerGridSupport.wiredTo(server, Set.of(from))) {
            BlockPos mainframe = level.getBlockState(at).getBlock() instanceof MainframeBlock ? at
                    : level.getBlockEntity(at) instanceof RackBlockEntity rack ? rack.siteMainframe()
                    : null;
            if (mainframe != null && (best == null || mainframe.compareTo(best) < 0)) best = mainframe;
        }
        return best == null ? null : new Antenna.Cabled(MainframeBlock.siteIdAt(dimension, best), Feeder.NONE, 0);
    }

    public static void networkChangedAt(LevelAccessor level, BlockPos changed) {
        if (level.isClientSide()) return;
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            dev.openchannel.radio.AntennaStore.of(server).siteChanged();
        }
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        seen.add(changed);
        queue.add(changed);
        int steps = 0;
        while (!queue.isEmpty() && steps++ <= Antenna.Cabled.MOST_RUN_BLOCKS * 8) {
            BlockPos at = queue.poll();
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (level.getBlockEntity(next) instanceof AntennaBaseBlockEntity base) base.remeasureIfMoved();
                if (level.getBlockEntity(next) instanceof dev.openchannel.station.StationBlockEntity station) {
                    station.remeasure();
                }
                if (!seen.add(next)) continue;
                if (level.getBlockState(next).getBlock() instanceof LandlineBlock) queue.add(next);
            }
        }
    }

    private record Step(int run, Feeder worst) {}
}
