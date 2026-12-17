package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class AntennaMast {
    public static final int MOST_BLOCKS = 256;

    public static final int FREE_RISE = 16;

    private AntennaMast() {}

    public record Measure(int standing, int counted, Feeder feeder) {
        public boolean held() {
            return standing == counted;
        }
    }

    public static int heightAbove(LevelReader level, BlockPos controller) {
        return measure(level, controller).counted();
    }

    public static Feeder feederAbove(LevelReader level, BlockPos controller) {
        return measure(level, controller).feeder();
    }

    public static Measure measure(LevelReader level, BlockPos controller) {
        int standing = 0, counted = 0, sinceStay = 0;
        boolean stillCounting = true;
        Feeder feeder = Feeder.HARDLINE;
        BlockPos.MutableBlockPos at = controller.mutable().move(0, 1, 0);
        while (standing < MOST_BLOCKS && level.getBlockState(at).getBlock() instanceof MastBlock block) {
            standing++;
            if (stillCounting) {
                if (sinceStay >= FREE_RISE) {
                    stillCounting = false;
                } else {
                    counted = standing;
                    feeder = feeder.orWorse(block.feeder());
                    sinceStay = stayedAt(level, at) ? 0 : sinceStay + 1;
                }
            }
            at.move(0, 1, 0);
        }
        return new Measure(standing, counted, counted == 0 ? Feeder.NONE : feeder);
    }

    private static boolean stayedAt(LevelReader level, BlockPos mast) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = mast.relative(side);
            BlockState state = level.getBlockState(beside);
            if (state.getBlock() instanceof MastBlock || state.is(ModBlocks.ANTENNA.get())) continue;
            if (state.isFaceSturdy(level, beside, side.getOpposite())) return true;
        }
        return false;
    }

    @Nullable
    public static BlockPos controllerBelow(LevelReader level, BlockPos mast) {
        BlockPos.MutableBlockPos at = mast.mutable();
        for (int step = 0; step <= MOST_BLOCKS; step++) {
            at.move(0, -1, 0);
            if (level.getBlockState(at).is(ModBlocks.ANTENNA.get())) return at.immutable();
            if (!(level.getBlockState(at).getBlock() instanceof MastBlock)) return null;
        }
        return null;
    }

    public static void stayChangedAt(LevelAccessor level, BlockPos mast) {
        if (level.isClientSide()) return;
        BlockPos controller = controllerBelow(level, mast);
        if (controller == null) return;
        if (level.getBlockEntity(controller) instanceof AntennaBlockEntity antenna) antenna.remeasureIfMoved();
    }

    public static void mastChangedAt(LevelAccessor level, BlockPos mast) {
        if (level.isClientSide()) return;
        BlockPos controller = controllerBelow(level, mast);
        if (controller == null) return;
        if (level.getBlockEntity(controller) instanceof AntennaBlockEntity antenna) antenna.remeasure();
    }
}
