package dev.openchannel.block;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.FmDipole;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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

    public enum PanelPlace {
        COUNTS, NO_BASE, NOT_CABLED, NOT_BRACED, TOO_LOW;

        public String translationKey() {
            return "message.openchannel.panel_" + name().toLowerCase(java.util.Locale.ROOT);
        }

        public Component report(Component set) {
            return this == COUNTS ? set : Component.translatable(translationKey(), set);
        }
    }

    private LatticeTower() {}

    public static PanelPlace panelPlace(LevelReader level, BlockPos lattice) {
        BlockPos base = baseBelow(level, lattice);
        if (base == null) return PanelPlace.NO_BASE;
        int counted = measure(level, base).counted(), height = lattice.getY() - base.getY();
        if (height <= counted) {
            return height > counted - AntennaMast.PANEL_HEAD_BLOCKS ? PanelPlace.COUNTS : PanelPlace.TOO_LOW;
        }
        return whyNot(level, base, height);
    }

    private static PanelPlace whyNot(LevelReader level, BlockPos base, int height) {
        for (int i = 1; i <= height; i++) {
            BlockState state = level.getBlockState(base.above(i));
            if (!(state.getBlock() instanceof TestLatticeBlock)
                    || state.getValue(TestLatticeBlock.CABLE) == LatticeCable.NONE) return PanelPlace.NOT_CABLED;
        }
        return PanelPlace.NOT_BRACED;
    }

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

    public static FmDipole dipoleOn(LevelReader level, BlockPos base, int counted, boolean sides) {
        if (FmDipoleBlock.sitsOn(level, base, counted)
                || sides && CollinearBlock.onTower(level, base, counted) != null) return FmDipole.WORKS;
        BlockPos.MutableBlockPos at = base.mutable().move(0, 1, 0);
        boolean cabled = true;
        BlockPos hung = null;
        for (int i = 0; i < AntennaMast.MOST_BLOCKS; i++) {
            BlockState state = level.getBlockState(at);
            if (!(state.getBlock() instanceof TestLatticeBlock)) break;
            if (state.getValue(TestLatticeBlock.CABLE) == LatticeCable.NONE) cabled = false;
            if (sides && cutAntennaBeside(level, at)) hung = at.immutable();
            at.move(0, 1, 0);
        }
        if (level.getBlockState(at).getBlock() instanceof FmDipoleBlock) {
            return cabled ? FmDipole.NOT_BRACED : FmDipole.NOT_CABLED;
        }
        return hung == null ? FmDipole.MISSING : switch (panelPlace(level, hung)) {
            case NOT_CABLED -> FmDipole.NOT_CABLED;
            case NOT_BRACED -> FmDipole.NOT_BRACED;
            case TOO_LOW -> FmDipole.TOO_LOW;
            default -> FmDipole.MISSING;
        };
    }

    private static boolean cutAntennaBeside(LevelReader level, BlockPos lattice) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState state = level.getBlockState(lattice.relative(side));
            if (CollinearBlock.hangsOn(state, side) || YagiBlock.hangsOn(state, side)
                    || LogPeriodicBlock.hangsOn(state, side)) return true;
        }
        return false;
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
