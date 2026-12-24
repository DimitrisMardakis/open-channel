package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import org.jetbrains.annotations.Nullable;

public record LogPeriodic(int boom, boolean wide) implements Beam {
    public static final int MOST_BOOM = 3;
    public static final int FEWEST_WIDE = 2;
    public static final int WIDE_FROM_MEGAHERTZ = 88;
    public static final int NARROW_FROM_MEGAHERTZ = 100;
    public static final double ONE_BLOCK_BEAM_DEGREES = 120.0;

    public LogPeriodic {
        boom = Math.clamp(boom, 1, MOST_BOOM);
        wide = wide && boom >= FEWEST_WIDE;
    }

    public static LogPeriodic cutFor(int boom, Frequency frequency) {
        return new LogPeriodic(boom, frequency.megahertz() < NARROW_FROM_MEGAHERTZ);
    }

    public int fromMegahertz() {
        return wide ? WIDE_FROM_MEGAHERTZ : NARROW_FROM_MEGAHERTZ;
    }

    @Override
    public double beamDegrees() {
        return ONE_BLOCK_BEAM_DEGREES / Math.sqrt(wide ? boom - 1 : boom);
    }

    @Override
    public boolean turns() {
        return false;
    }

    @Override
    public boolean carries(@Nullable Frequency frequency) {
        return frequency != null && frequency.hertz() >= fromMegahertz() * 1_000_000.0;
    }

    @Override
    public String lowest() {
        return fromMegahertz() + ".0";
    }

    @Override
    public String highest() {
        return "108.0";
    }
}
