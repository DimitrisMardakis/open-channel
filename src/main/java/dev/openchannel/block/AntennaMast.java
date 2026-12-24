package dev.openchannel.block;

import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.Beam;
import dev.openchannel.signal.LogPeriodic;
import dev.openchannel.signal.Yagi;
import dev.openchannel.signal.YagiSize;
import org.jetbrains.annotations.Nullable;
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

    public record MountedPanel(Direction facing, int swing, int tilt, int height, @Nullable Beam beam) {
        private static final int HEIGHT_MASK = 0x1FF, SIZE_AT = 17, CUT_AT = 20;

        public MountedPanel(Direction facing, int swing, int tilt, int height) {
            this(facing, swing, tilt, height, null);
        }

        public static MountedPanel of(BlockState state) {
            if (state.getBlock() instanceof YagiBlock) {
                return new MountedPanel(state.getValue(YagiBlock.FACING),
                        state.getValue(YagiBlock.SWING) - PanelBlock.MIDDLE, 0, 0, YagiBlock.yagiOf(state));
            }
            if (state.getBlock() instanceof LogPeriodicBlock) {
                return new MountedPanel(state.getValue(LogPeriodicBlock.FACING), 0, 0, 0, LogPeriodicBlock.of(state));
            }
            return new MountedPanel(state.getValue(PanelBlock.FACING),
                    state.getValue(PanelBlock.SWING) - PanelBlock.MIDDLE,
                    state.getValue(PanelBlock.TILT) - PanelBlock.MIDDLE, 0);
        }

        public MountedPanel at(int height) {
            return new MountedPanel(facing, swing, tilt, height, beam);
        }

        public boolean carries(@Nullable Frequency frequency) {
            return beam == null ? AntennaMatching.fmBroadcast(frequency) : beam.carries(frequency);
        }

        public int packed() {
            int own = switch (beam) {
                case Yagi yagi -> yagi.size().ordinal() + 1 << SIZE_AT | yagi.cut() << CUT_AT;
                case LogPeriodic log -> YagiSize.values().length + log.boom() << SIZE_AT | (log.wide() ? 1 : 0) << CUT_AT;
                case null, default -> 0;
            };
            return facing.get2DDataValue() | (swing + 2) << 2 | (tilt + 2) << 5 | height << 8 | own;
        }

        public static MountedPanel unpacked(int packed) {
            return new MountedPanel(Direction.from2DDataValue(packed & 3),
                    Math.clamp(((packed >> 2) & 7) - 2, -2, 2), Math.clamp(((packed >> 5) & 7) - 2, -2, 2),
                    packed >> 8 & HEIGHT_MASK,
                    beamOf(packed >> SIZE_AT & 7, packed >> CUT_AT & 15));
        }

        @Nullable
        private static Beam beamOf(int kind, int cut) {
            int yagis = YagiSize.values().length;
            if (kind == 0) return null;
            return kind <= yagis ? new Yagi(YagiSize.values()[kind - 1], cut) : new LogPeriodic(kind - yagis, cut == 1);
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
                if (!(state.getBlock() instanceof PanelBlock || state.getBlock() instanceof YagiBlock
                        || state.getBlock() instanceof LogPeriodicBlock && state.getValue(LogPeriodicBlock.SPOT) == 0)
                        || state.getValue(SideAntennaBlock.FACING) != side) continue;
                if (out == null) out = new ArrayList<>(4);
                out.add(MountedPanel.of(state).at(height));
            }
        }
        return out == null ? List.of() : out;
    }
}
