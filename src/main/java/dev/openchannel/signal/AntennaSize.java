package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import org.jetbrains.annotations.Nullable;

public final class AntennaSize {
    public static final double QUARTER_WAVE_BLOCKS = 50.0;
    public static final double QUARTER_WAVE_HERTZ = 1_000_000.0;
    public static final double RADIO_BLOCKS = 0.5;
    public static final double LEAST_BLOCKS = 1.0;

    private AntennaSize() {}

    public static double quarterWaveBlocks(@Nullable Frequency frequency) {
        if (frequency == null || !(frequency.hertz() > 0.0)) return 0.0;
        return QUARTER_WAVE_BLOCKS * QUARTER_WAVE_HERTZ / frequency.hertz();
    }

    public static double resonantHertz(int mastBlocks) {
        if (mastBlocks <= 0) return 0.0;
        return QUARTER_WAVE_BLOCKS * QUARTER_WAVE_HERTZ / mastBlocks;
    }

    public static double lossDb(double heightBlocks, @Nullable Frequency frequency) {
        double quarter = quarterWaveBlocks(frequency);
        if (!(quarter > 0.0) || !Double.isFinite(quarter)) return 0.0;
        double height = Math.max(heightBlocks, 0.01);
        return height >= quarter ? 0.0 : 20.0 * Math.log10(quarter / height);
    }

    public static double radioLossDb(@Nullable Frequency frequency) {
        return lossDb(RADIO_BLOCKS, frequency);
    }

    public static double mastLossDb(int mastBlocks, @Nullable Frequency frequency) {
        return lossDb(Math.max(LEAST_BLOCKS, mastBlocks), frequency);
    }
}
