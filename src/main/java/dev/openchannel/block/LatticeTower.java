package dev.openchannel.block;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

public final class LatticeTower {
    public record Measure(int standing, int counted, Feeder feeder) {
        public int height() {
            return counted;
        }

        public boolean held() {
            return standing == counted;
        }
    }

    private LatticeTower() {}

    public static Measure measure(LevelReader level, BlockPos base) {
        int standing = 0, counted = 0, sinceStay = 0;
        boolean stillCounting = true;
        Feeder feeder = Feeder.NONE;
        int top = level.getMaxBuildHeight();
        BlockPos.MutableBlockPos at = base.mutable().move(0, 1, 0);
        while (standing < AntennaMast.MOST_BLOCKS && at.getY() < top) {
            BlockState state = level.getBlockState(at);
            if (!(state.getBlock() instanceof TestLatticeBlock)) break;
            LatticeCable cable = state.getValue(TestLatticeBlock.CABLE);
            if (cable == LatticeCable.NONE) break;
            standing++;
            if (stillCounting) {
                if (sinceStay >= OpenChannelConfig.latticeFreeRise()) {
                    stillCounting = false;
                } else {
                    counted = standing;
                    feeder = feeder.orWorse(cable.feeder());
                    sinceStay = stayedAt(level, at) ? 0 : sinceStay + 1;
                }
            }
            at.move(0, 1, 0);
        }
        return new Measure(standing, counted, counted == 0 ? Feeder.NONE : feeder);
    }

    private static boolean stayedAt(LevelReader level, BlockPos lattice) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = lattice.relative(side);
            BlockState state = level.getBlockState(beside);
            if (state.getBlock() instanceof TestLatticeBlock || state.is(ModBlocks.ANTENNA_BASE.get())) continue;
            if (state.isFaceSturdy(level, beside, side.getOpposite())) return true;
        }
        return false;
    }

    public static BlockPos baseBelow(LevelReader level, BlockPos lattice) {
        BlockPos.MutableBlockPos at = lattice.mutable();
        for (int step = 0; step <= AntennaMast.MOST_BLOCKS; step++) {
            at.move(0, -1, 0);
            BlockState state = level.getBlockState(at);
            if (state.is(ModBlocks.ANTENNA_BASE.get())) return at.immutable();
            if (!(state.getBlock() instanceof TestLatticeBlock)) return null;
        }
        return null;
    }

    public static void towerChangedAt(LevelAccessor level, BlockPos lattice) {
        if (level.isClientSide()) return;
        BlockPos base = baseBelow(level, lattice);
        if (base == null) return;
        if (level.getBlockEntity(base) instanceof AntennaBaseBlockEntity antenna) antenna.remeasure();
    }
}
