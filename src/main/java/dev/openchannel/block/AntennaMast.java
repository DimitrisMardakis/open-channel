package dev.openchannel.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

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

    public static List<MountedPanel> panelsOn(LevelReader level, BlockPos foot, int counted) {
        if (counted == 0) return List.of();
        List<MountedPanel> out = null;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int height = Math.max(1, counted - PANEL_HEAD_BLOCKS + 1); height <= counted; height++) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                at.setWithOffset(foot, side.getStepX(), height, side.getStepZ());
                BlockState state = level.getBlockState(at);
                if (!(state.getBlock() instanceof PanelBlock) || state.getValue(PanelBlock.FACING) != side) continue;
                if (out == null) out = new ArrayList<>(4);
                out.add(MountedPanel.of(state).at(height));
            }
        }
        return out == null ? List.of() : out;
    }
}
