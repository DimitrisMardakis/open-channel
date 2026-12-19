package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import org.jetbrains.annotations.Nullable;

public final class GroundWave {
    public static final double TOP_HERTZ = 3_000_000.0;
    public static final double REACH_BLOCKS_AT_ONE_MEGAHERTZ = 50.0;

    private GroundWave() {}

    public static double reachBlocks(@Nullable Frequency frequency) {
        if (frequency == null || !(frequency.hertz() > 0.0) || frequency.hertz() >= TOP_HERTZ) {
            return Double.POSITIVE_INFINITY;
        }
        double ratio = 1_000_000.0 / frequency.hertz();
        return REACH_BLOCKS_AT_ONE_MEGAHERTZ * ratio * ratio;
    }

    public static double lossDb(double distanceBlocks, @Nullable Frequency frequency) {
        double reach = reachBlocks(frequency);
        if (!Double.isFinite(reach)) return 0.0;
        double p = Math.max(0.0, distanceBlocks) / reach;
        double kept = (2.0 + 0.3 * p) / (2.0 + p + 0.6 * p * p);
        return -20.0 * Math.log10(kept);
    }
}
