package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import org.jetbrains.annotations.Nullable;

public final class AntennaMatching {
    public static final double WIDE_BANDWIDTH = 0.10;
    public static final double HIGH_Q_BANDWIDTH = 0.02;
    public static final double WIDE_CENTER_LOSS_DB = 3.0;
    public static final double WIDE_EDGE_LOSS_DB = 6.0;
    public static final double HIGH_Q_CENTER_LOSS_DB = 0.5;
    public static final double HIGH_Q_EDGE_LOSS_DB = 4.0;
    public static final double AUTO_CENTER_LOSS_DB = HIGH_Q_CENTER_LOSS_DB;
    public static final double AUTO_CALIBRATION_LOSS_DB = 10.0;
    public static final double SIZE_LOSS_RECOVERED = 0.5;

    private AntennaMatching() {}

    public static boolean mediumWave(@Nullable Frequency frequency) {
        return frequency != null && frequency.hertz() > 0.0 && frequency.hertz() < GroundWave.TOP_HERTZ;
    }

    public static boolean fmBroadcast(@Nullable Frequency frequency) {
        return frequency != null && frequency.hertz() >= 88_000_000.0 && frequency.hertz() <= 108_000_000.0;
    }

    public static double centerHertz(int mastBlocks) {
        return AntennaSize.resonantHertz(mastBlocks);
    }

    public static double offset(@Nullable Frequency frequency, int mastBlocks) {
        return offset(frequency, centerHertz(mastBlocks));
    }

    public static double offset(@Nullable Frequency frequency, double center) {
        if (frequency == null) return Double.POSITIVE_INFINITY;
        if (!(center > 0.0)) return Double.POSITIVE_INFINITY;
        return Math.abs(frequency.hertz() - center) / center;
    }

    public static boolean within(@Nullable Frequency frequency, int mastBlocks, AntennaMatch match) {
        return within(frequency, centerHertz(mastBlocks), match);
    }

    public static boolean within(@Nullable Frequency frequency, double center, AntennaMatch match) {
        if (match != AntennaMatch.WIDE && match != AntennaMatch.HIGH_Q) return true;
        return offset(frequency, center) <= bandwidth(match);
    }

    public static double bandwidth(AntennaMatch match) {
        return match == AntennaMatch.WIDE ? WIDE_BANDWIDTH : match == AntennaMatch.HIGH_Q ? HIGH_Q_BANDWIDTH : 0.0;
    }

    public static double lossDb(@Nullable Frequency frequency, int mastBlocks, AntennaMatch match) {
        return lossDb(frequency, centerHertz(mastBlocks), match);
    }

    public static double lossDb(@Nullable Frequency frequency, double center, AntennaMatch match) {
        if (match != AntennaMatch.WIDE && match != AntennaMatch.HIGH_Q) return 0.0;
        double offset = offset(frequency, center);
        double bandwidth = bandwidth(match);
        double ratio = Math.min(1.0, offset / bandwidth);
        double centerLoss = match == AntennaMatch.WIDE ? WIDE_CENTER_LOSS_DB : HIGH_Q_CENTER_LOSS_DB;
        double edge = match == AntennaMatch.WIDE ? WIDE_EDGE_LOSS_DB : HIGH_Q_EDGE_LOSS_DB;
        return centerLoss + (edge - centerLoss) * ratio * ratio;
    }
}
