package dev.openchannel.signal;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public record SignalModel(double transmitPowerDb, double clearMarginDb, double obstructionRangeDb) {
    public static final double DEFAULT_CLEAR_MARGIN_DB = 12.0;
    public static final double DEFAULT_OBSTRUCTION_RANGE_DB = 40.0;
    public static final double MOST_A_HOP_MAY_REACH = 15_000;

    public SignalModel {
        clearMarginDb = Math.max(0.0, clearMarginDb);
        obstructionRangeDb = Math.max(0.0, obstructionRangeDb);
    }

    public SignalModel(double transmitPowerDb, double clearMarginDb) {
        this(transmitPowerDb, clearMarginDb, DEFAULT_OBSTRUCTION_RANGE_DB);
    }

    public static SignalModel forRange(double rangeBlocks, double clearMarginDb) {
        return new SignalModel(pathLossDb(rangeBlocks), clearMarginDb);
    }

    public static SignalModel forRange(double rangeBlocks, double clearMarginDb, double obstructionRangeDb) {
        return new SignalModel(pathLossDb(rangeBlocks), clearMarginDb, obstructionRangeDb);
    }

    public double mostGainPerEndDb() {
        return (pathLossDb(MOST_A_HOP_MAY_REACH) - transmitPowerDb + clearMarginDb) / 2.0;
    }

    public static double pathLossDb(double distanceBlocks) {
        return 20.0 * Math.log10(Math.max(1.0, distanceBlocks));
    }

    public static double pathLossDbSquared(double distanceSquared) {
        return 10.0 * Math.log10(Math.max(1.0, distanceSquared));
    }

    public double rangeBlocks() {
        return Math.pow(10.0, transmitPowerDb / 20.0);
    }

    public double clearRangeBlocks() {
        return Math.pow(10.0, (transmitPowerDb - clearMarginDb) / 20.0);
    }

    public double marginDb(Vec3 from, Vec3 to, double extraLossDb) {
        return transmitPowerDb - pathLossDbSquared(from.distanceToSqr(to)) - extraLossDb;
    }

    public float quality(Vec3 from, Vec3 to) {
        return quality(marginDb(from, to, 0.0));
    }

    public float throughFactor(double obstructionDb) {
        if (obstructionDb <= 0.0) return 1f;
        if (obstructionRangeDb <= 0.0) return 0f;
        return Mth.clamp((float) (1.0 - obstructionDb / obstructionRangeDb), 0f, 1f);
    }

    public float quality(Vec3 from, Vec3 to, double obstructionDb) {
        float open = quality(marginDb(from, to, 0.0));
        return open <= 0f ? 0f : open * throughFactor(obstructionDb);
    }

    public float quality(Vec3 from, Vec3 to, double obstructionDb, double gainDb) {
        float open = quality(marginDb(from, to, -gainDb));
        return open <= 0f ? 0f : open * throughFactor(obstructionDb);
    }

    public float quality(double marginDb) {
        if (marginDb <= 0.0) return 0f;
        if (marginDb >= clearMarginDb) return 1f;
        return Mth.clamp((float) (marginDb / clearMarginDb), 0f, 1f);
    }
}
