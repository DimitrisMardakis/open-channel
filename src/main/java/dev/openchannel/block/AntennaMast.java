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
import java.util.Arrays;
import java.util.List;

public final class AntennaMast {
    public static final int MOST_BLOCKS = 256;

    public static final int FREE_RISE = 16;

    public static final int PANEL_HEAD_BLOCKS = 4;

    private AntennaMast() {}

    public record MountedPanel(Direction facing, AntennaAim aim, int height, @Nullable Beam beam) {
        private static final int HEIGHT_MASK = 0x1FF, OLD_SIZE_AT = 17, OLD_CUT_AT = 20;
        private static final int TURN_MASK = 0xFF, LEVEL = (int) (AntennaAim.MOST_DEGREES * 2);
        private static final int SWING_AT = 2, TILT_AT = 10, HEIGHT_AT = 18, SIZE_AT = 27, CUT_AT = 30;

        public MountedPanel(Direction facing, AntennaAim aim, int height) {
            this(facing, aim, height, null);
        }

        public static MountedPanel of(BlockState state, AntennaAim aim, int height) {
            Beam beam = state.getBlock() instanceof YagiBlock ? YagiBlock.yagiOf(state)
                    : state.getBlock() instanceof LogPeriodicBlock ? LogPeriodicBlock.of(state) : null;
            return new MountedPanel(state.getValue(SideAntennaBlock.FACING), aim, height, beam);
        }

        public boolean carries(@Nullable Frequency frequency) {
            return beam == null ? AntennaMatching.fmBroadcast(frequency) : beam.carries(frequency);
        }

        public long packed() {
            int own = switch (beam) {
                case Yagi yagi -> yagi.size().ordinal() + 1 | yagi.cut() << CUT_AT - SIZE_AT;
                case LogPeriodic log -> YagiSize.values().length + log.boom() | (log.wide() ? 1 : 0) << CUT_AT - SIZE_AT;
                case null, default -> 0;
            };
            return facing.get2DDataValue() | (long) (aim.swingHalves() + LEVEL) << SWING_AT
                    | (long) (aim.tiltHalves() + LEVEL) << TILT_AT | (long) height << HEIGHT_AT | (long) own << SIZE_AT;
        }

        public static MountedPanel unpacked(long packed) {
            return new MountedPanel(Direction.from2DDataValue((int) packed & 3),
                    AntennaAim.ofHalves((int) (packed >> SWING_AT & TURN_MASK) - LEVEL, (int) (packed >> TILT_AT & TURN_MASK) - LEVEL),
                    (int) (packed >> HEIGHT_AT) & HEIGHT_MASK,
                    beamOf((int) (packed >> SIZE_AT) & 7, (int) (packed >> CUT_AT) & 15));
        }

        public static MountedPanel unpackedOld(int packed) {
            return new MountedPanel(Direction.from2DDataValue(packed & 3),
                    new AntennaAim(((packed >> 2 & 7) - AimedAntennaBlock.MIDDLE) * AntennaAim.OLD_STEP_DEGREES,
                            ((packed >> 5 & 7) - AimedAntennaBlock.MIDDLE) * AntennaAim.OLD_STEP_DEGREES),
                    packed >> 8 & HEIGHT_MASK,
                    beamOf(packed >> OLD_SIZE_AT & 7, packed >> OLD_CUT_AT & 15));
        }

        @Nullable
        private static Beam beamOf(int kind, int cut) {
            int yagis = YagiSize.values().length;
            if (kind == 0) return null;
            return kind <= yagis ? new Yagi(YagiSize.values()[kind - 1], cut) : new LogPeriodic(kind - yagis, cut == 1);
        }
    }

    public static long[] packed(List<MountedPanel> panels) {
        return panels.stream().mapToLong(MountedPanel::packed).toArray();
    }

    public static List<MountedPanel> unpacked(long[] packed) {
        return Arrays.stream(packed).mapToObj(MountedPanel::unpacked).toList();
    }

    public static List<MountedPanel> unpackedOld(int[] packed) {
        return Arrays.stream(packed).mapToObj(MountedPanel::unpackedOld).toList();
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
                out.add(MountedPanel.of(state, AimedAntennaBlockEntity.aimAt(level, at, state), height));
            }
        }
        return out == null ? List.of() : out;
    }
}
