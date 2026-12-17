package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class AntennaMast {
    public static final int MOST_BLOCKS = 256;

    public static final int FREE_RISE = 16;

    public static final int PANEL_HEAD_BLOCKS = 4;

    private AntennaMast() {}

    public record MountedPanel(Direction facing, int swing, int tilt, int height) {
        public static MountedPanel of(BlockState state) {
            return new MountedPanel(state.getValue(PanelBlock.FACING),
                    state.getValue(PanelBlock.SWING) - PanelBlock.MIDDLE,
                    state.getValue(PanelBlock.TILT) - PanelBlock.MIDDLE, 0);
        }

        public MountedPanel at(int height) {
            return new MountedPanel(facing, swing, tilt, height);
        }

        public int packed() {
            return facing.get2DDataValue() | (swing + 2) << 2 | (tilt + 2) << 5 | height << 8;
        }

        public static MountedPanel unpacked(int packed) {
            return new MountedPanel(Direction.from2DDataValue(packed & 3),
                    Math.clamp(((packed >> 2) & 7) - 2, -2, 2), Math.clamp(((packed >> 5) & 7) - 2, -2, 2),
                    Math.max(0, packed >> 8));
        }
    }

    public static int[] packed(List<MountedPanel> panels) {
        int[] out = new int[panels.size()];
        for (int i = 0; i < out.length; i++) out[i] = panels.get(i).packed();
        return out;
    }

    public static List<MountedPanel> unpacked(int[] packed) {
        List<MountedPanel> out = new ArrayList<>(packed.length);
        for (int one : packed) out.add(MountedPanel.unpacked(one));
        return List.copyOf(out);
    }

    public record Measure(int standing, int counted, Feeder feeder, List<MountedPanel> panels) {
        public Measure {
            panels = List.copyOf(panels);
        }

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
        return new Measure(standing, counted, counted == 0 ? Feeder.NONE : feeder, panelsOn(level, controller, counted));
    }

    private static List<MountedPanel> panelsOn(LevelReader level, BlockPos controller, int counted) {
        if (counted == 0) return List.of();
        List<MountedPanel> out = null;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int height = Math.max(1, counted - PANEL_HEAD_BLOCKS + 1); height <= counted; height++) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                at.setWithOffset(controller, side.getStepX(), height, side.getStepZ());
                BlockState state = level.getBlockState(at);
                if (!(state.getBlock() instanceof PanelBlock) || state.getValue(PanelBlock.FACING) != side) continue;
                if (out == null) out = new ArrayList<>(4);
                out.add(MountedPanel.of(state).at(height));
            }
        }
        return out == null ? List.of() : out;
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
