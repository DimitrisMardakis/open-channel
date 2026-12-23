package dev.openchannel.signal;

import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public record SignalModel(double transmitPowerDb, double clearMarginDb, double obstructionRangeDb,
                          @Nullable BandPlan bandPlan, @Nullable Receiver receiver) {
    public static final double DEFAULT_CLEAR_MARGIN_DB = 12.0;
    public static final double DEFAULT_OBSTRUCTION_RANGE_DB = 40.0;
    public static final double MOST_A_HOP_MAY_REACH = 15_000;
    public static final double DEFAULT_TRANSMIT_POWER_DBM = -46.5;
    public static final double DEFAULT_NOISE_FIGURE_DB = 6.0;
    public static final double DEFAULT_SENSITIVITY_DBM = -110.0;
    public static final double MEDIUM_WAVE_NOISE_DB = 45.0;
    public static final double STATION_POWER_DB = 32.0;
    private static final double BOLTZMANN = 1.380649e-23;
    private static final double NOISE_TEMPERATURE = 290.0;

    public record Receiver(double transmitPowerDbm, double noiseFigureDb, double sensitivityDbm) {
        public Receiver {
            if (!Double.isFinite(transmitPowerDbm) || !Double.isFinite(noiseFigureDb) || !Double.isFinite(sensitivityDbm)) {
                throw new IllegalArgumentException("Invalid receiver");
            }
        }
    }

    public SignalModel {
        clearMarginDb = Math.max(0.0, clearMarginDb);
        obstructionRangeDb = Math.max(0.0, obstructionRangeDb);
    }

    public SignalModel(double transmitPowerDb, double clearMarginDb, double obstructionRangeDb) {
        this(transmitPowerDb, clearMarginDb, obstructionRangeDb, null, null);
    }

    public SignalModel(double transmitPowerDb, double clearMarginDb) {
        this(transmitPowerDb, clearMarginDb, DEFAULT_OBSTRUCTION_RANGE_DB, null, null);
    }

    public static SignalModel physical(double transmitPowerDb, double clearMarginDb, double obstructionRangeDb,
                                       BandPlan bandPlan, Receiver receiver) {
        return new SignalModel(transmitPowerDb, clearMarginDb, obstructionRangeDb, bandPlan, receiver);
    }

    public static SignalModel forRange(double rangeBlocks, double clearMarginDb) {
        return new SignalModel(pathLossDb(rangeBlocks), clearMarginDb);
    }

    public static SignalModel forRange(double rangeBlocks, double clearMarginDb, double obstructionRangeDb) {
        return new SignalModel(pathLossDb(rangeBlocks), clearMarginDb, obstructionRangeDb);
    }

    public boolean physical() {
        return bandPlan != null && receiver != null;
    }

    public double radioSizeLossDb(@Nullable Frequency frequency) {
        return physical() ? AntennaSize.radioLossDb(frequency) : 0.0;
    }

    public double mastSizeLossDb(Antenna antenna, @Nullable Frequency frequency) {
        if (!physical()) return 0.0;
        double match = antenna.matchLossDb(frequency);
        return AntennaSize.mastLossDb(antenna.mastBlocks(), frequency) + match - antenna.matchRecoveryDb(frequency);
    }

    public BandPlan.Band band(Frequency frequency) {
        return (bandPlan == null ? BandPlan.DEFAULT : bandPlan).band(frequency);
    }

    public Modulation modulation(Frequency frequency) {
        return band(frequency).modulation();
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

    public double freeSpaceLossDb(double distanceBlocks, Frequency frequency) {
        if (frequency == null || !(frequency.hertz() > 0.0)) return pathLossDb(distanceBlocks);
        double distance = Math.max(1.0, distanceBlocks);
        return 20.0 * Math.log10(4.0 * Math.PI * distance * frequency.hertz()
                / Frequency.SPEED_OF_LIGHT_BLOCKS_PER_SECOND);
    }

    public double noiseFloorDbm(Frequency frequency) {
        double bandwidth = Math.max(1.0, band(frequency).receiverBandwidthHz());
        double watts = BOLTZMANN * NOISE_TEMPERATURE * bandwidth * 1000.0;
        double noiseFigure = receiver == null ? DEFAULT_NOISE_FIGURE_DB : receiver.noiseFigureDb();
        return 10.0 * Math.log10(watts) + noiseFigure + (mediumWave(frequency) ? MEDIUM_WAVE_NOISE_DB : 0.0);
    }

    public static boolean mediumWave(@Nullable Frequency frequency) {
        return frequency != null && frequency.hertz() > 0.0 && frequency.hertz() < GroundWave.TOP_HERTZ;
    }

    public double stationPowerDb(@Nullable Frequency frequency) {
        return physical() && mediumWave(frequency) ? STATION_POWER_DB : 0.0;
    }

    public double receivedPowerDbm(Vec3 from, Vec3 to, double obstructionDb, double gainDb, Frequency frequency) {
        double distanceSquared = from.distanceToSqr(to);
        if (!physical()) {
            return transmitPowerDb - pathLossDbSquared(distanceSquared) - obstructionDb + gainDb;
        }
        double distance = Math.sqrt(distanceSquared);
        return receiver.transmitPowerDbm() + gainDb - freeSpaceLossDb(distance, frequency)
                - GroundWave.lossDb(distance, frequency) - obstructionDb;
    }

    public double marginDb(Vec3 from, Vec3 to, double obstructionDb, double gainDb, Frequency frequency) {
        if (!physical() || frequency == null) {
            return transmitPowerDb - pathLossDbSquared(from.distanceToSqr(to)) - obstructionDb + gainDb;
        }
        double received = receivedPowerDbm(from, to, obstructionDb, gainDb, frequency);
        double noiseMargin = received - noiseFloorDbm(frequency) - modulation(frequency).minimumSnrDb();
        double sensitivityMargin = received - receiver.sensitivityDbm();
        return Math.min(noiseMargin, sensitivityMargin);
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

    public float quality(Vec3 from, Vec3 to, double obstructionDb, double gainDb, Frequency frequency) {
        if (!physical() || frequency == null) return quality(from, to, obstructionDb, gainDb);
        return modulation(frequency).quality(marginDb(from, to, obstructionDb, gainDb, frequency), clearMarginDb);
    }

    public float quality(double marginDb, Frequency frequency) {
        if (!physical() || frequency == null) return quality(marginDb);
        return modulation(frequency).quality(marginDb, clearMarginDb);
    }

    public float qualityWithInterference(double receivedPowerDbm, double interferencePowerDbm, Frequency frequency) {
        return quality(marginWithInterferenceDb(receivedPowerDbm, interferencePowerDbm, frequency), frequency);
    }

    public double marginWithInterferenceDb(double receivedPowerDbm, double interferencePowerDbm, Frequency frequency) {
        if (!physical() || frequency == null) return receivedPowerDbm;
        double interference = interferencePowerDbm <= -300.0 ? 0.0 : Math.pow(10.0, interferencePowerDbm / 10.0);
        double total = Math.pow(10.0, noiseFloorDbm(frequency) / 10.0) + interference;
        double combinedDbm = 10.0 * Math.log10(total);
        double noiseMargin = receivedPowerDbm - combinedDbm - modulation(frequency).minimumSnrDb();
        double sensitivityMargin = receivedPowerDbm - receiver.sensitivityDbm();
        return Math.min(noiseMargin, sensitivityMargin);
    }

    public double marginDbOf(float quality, @Nullable Frequency frequency) {
        if (quality <= 0f) return 0.0;
        if (quality >= 1f || clearMarginDb <= 0.0) return clearMarginDb;
        if (!physical() || frequency == null) return quality * clearMarginDb;
        return modulation(frequency).marginOf(quality) * clearMarginDb;
    }

    public float quality(double marginDb) {
        if (marginDb <= 0.0) return 0f;
        if (marginDb >= clearMarginDb) return 1f;
        return Mth.clamp((float) (marginDb / clearMarginDb), 0f, 1f);
    }
}
