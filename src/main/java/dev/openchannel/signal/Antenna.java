package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public record Antenna(UUID id, ResourceKey<Level> dimension, String name, AntennaMode mode, Vec3 controller,
                      Vec3 tip, int mastBlocks, Set<Frequency> frequencies, Set<Frequency> blocked,
                      boolean passesEverything,
                      Feeder feeder, @Nullable Cabled cabled, boolean duplexed, List<Panel> panels,
                      AntennaMatch match, boolean diplexed, boolean fmDipole) {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    public record Panel(Vec3 boresight) {
        public Panel {
            double length = boresight.length();
            boresight = length < 1e-9 ? new Vec3(0, 0, -1) : boresight.scale(1.0 / length);
        }

        public static Panel upright(double bearingDegrees, double tiltDegrees) {
            return of(new Vec3(0, 0, -1), UP, bearingDegrees, tiltDegrees);
        }

        public static Panel of(Vec3 north, Vec3 up, double bearingDegrees, double tiltDegrees) {
            double bearing = Math.toRadians(bearingDegrees), tilt = Math.toRadians(tiltDegrees);
            Vec3 east = north.cross(up);
            Vec3 flat = north.scale(Math.cos(bearing)).add(east.scale(Math.sin(bearing)));
            return new Panel(flat.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt))));
        }
    }

    public static final double DUPLEXER_DB = 1.5;
    public static final double DIPLEXER_DB = 1.5;
    public static final double FM_DIPOLE_GAIN_DB = 3.0;
    public record Cabled(UUID siteId, Feeder cable, int runBlocks) {
        public static final int MOST_RUN_BLOCKS = 32;

        public Cabled {
            runBlocks = Math.clamp(runBlocks, 0, MOST_RUN_BLOCKS);
            cable = cable == null ? Feeder.NONE : cable;
        }

        public double lossDb() {
            return cable.lossDb(runBlocks);
        }
    }
    public static final int BASE_MAST = 4;
    public static final double DB_PER_DOUBLING = 20 * Math.log10(2);

    public Antenna {
        mastBlocks = Math.max(0, mastBlocks);
        frequencies = Set.copyOf(frequencies);
        blocked = blocked == null ? Set.of() : Set.copyOf(blocked);
        name = name == null ? "" : name;
        mode = mode == null ? AntennaMode.RELAYING : mode;
        feeder = feeder == null ? Feeder.NONE : feeder;
        panels = panels == null ? List.of() : List.copyOf(panels);
        match = match == null ? AntennaMatch.NONE : match;
    }

    public Antenna cabledTo(UUID siteId, Feeder cable, int runBlocks) {
        return new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies, blocked, passesEverything,
                feeder, new Cabled(siteId, cable, runBlocks), duplexed, panels, match, diplexed, fmDipole);
    }

    public Antenna withPanels(List<Panel> panels) {
        return new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies, blocked, passesEverything,
                feeder, cabled, duplexed, panels, match, diplexed, fmDipole);
    }

    public Antenna withDuplexer() {
        return duplexed ? this : new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, true, panels, match, diplexed, fmDipole);
    }

    public Antenna withMatch(AntennaMatch match) {
        return new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, duplexed, panels, match, diplexed, fmDipole);
    }

    public Antenna withDiplexer() {
        return diplexed ? this : new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies,
                blocked, passesEverything, feeder, cabled, duplexed, panels, match, true, fmDipole);
    }

    public Antenna withFmDipole() {
        return fmDipole ? this : new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies,
                blocked, passesEverything, feeder, cabled, duplexed, panels, match, diplexed, true);
    }

    public boolean sharesSiteWith(Antenna other) {
        return cabled != null && other.cabled != null && cabled.siteId().equals(other.cabled.siteId());
    }

    public Antenna standingAlone() {
        return cabled == null ? this : new Antenna(id, dimension, name, mode, controller, tip, mastBlocks,
                frequencies, blocked, passesEverything, feeder, null, duplexed, panels, match, diplexed, fmDipole);
    }

    public double landlineDb() {
        return cabled == null ? 0.0 : cabled.lossDb();
    }

    public static Antenna upright(UUID id, ResourceKey<Level> dimension, Vec3 controller, int mastBlocks,
                                  Set<Frequency> frequencies, boolean passesEverything) {
        return upright(id, dimension, controller, mastBlocks, frequencies, passesEverything, Feeder.NONE);
    }

    public static Antenna upright(UUID id, ResourceKey<Level> dimension, Vec3 controller, int mastBlocks,
                                  Set<Frequency> frequencies, boolean passesEverything, Feeder feeder) {
        int height = Math.max(0, mastBlocks);
        return new Antenna(id, dimension, "", AntennaMode.RELAYING, controller, controller.add(0, height, 0), height,
                frequencies, Set.of(), passesEverything, feeder, null, false, List.of(), AntennaMatch.NONE, false,
                false);
    }

    public double gainDb() {
        return grossGainDb() - feedlineDb() - landlineDb() - (duplexed ? DUPLEXER_DB : 0.0);
    }

    public double gainDb(Vec3 toward, SignalModel signal) {
        return Math.min(gainDb() + directivityDb(toward), signal.mostGainPerEndDb());
    }

    public double directivityDb(Vec3 toward) {
        if (panels.isEmpty()) return 0.0;
        Vec3 way = toward.subtract(tip);
        double length = way.length();
        if (length < 1e-6) return 0.0;
        way = way.scale(1.0 / length);
        Vec3 up = up();
        double sum = 0.0;
        for (Panel panel : panels) {
            sum += Math.pow(10.0, (PanelPattern.boresightDb() + offBeamDb(panel.boresight(), way, up)) / 10.0);
        }
        return 10.0 * Math.log10(sum / panels.size());
    }

    public double peakGainDb(SignalModel signal) {
        double best = 0.0;
        boolean any = false;
        for (Panel panel : panels) {
            double here = directivityDb(tip.add(panel.boresight()));
            if (!any || here > best) best = here;
            any = true;
        }
        return Math.min(gainDb() + best, signal.mostGainPerEndDb());
    }

    public Vec3 up() {
        Vec3 along = tip.subtract(controller);
        double length = along.length();
        return length < 1e-6 ? UP : along.scale(1.0 / length);
    }

    private static double offBeamDb(Vec3 beam, Vec3 way, Vec3 up) {
        double beamUp = beam.dot(up), wayUp = way.dot(up);
        double elevation = Math.toDegrees(Math.asin(Math.clamp(wayUp, -1.0, 1.0))
                - Math.asin(Math.clamp(beamUp, -1.0, 1.0)));
        Vec3 beamFlat = beam.subtract(up.scale(beamUp)), wayFlat = way.subtract(up.scale(wayUp));
        double azimuth = 0.0;
        if (beamFlat.lengthSqr() > 1e-9 && wayFlat.lengthSqr() > 1e-9) {
            azimuth = Math.toDegrees(Math.acos(Math.clamp(beamFlat.normalize().dot(wayFlat.normalize()), -1.0, 1.0)));
        }
        return PanelPattern.relativeDb(azimuth, elevation);
    }

    public double grossGainDb() {
        return gainOf(mastBlocks);
    }

    public double feedlineDb() {
        return feeder.lossDb(mastBlocks);
    }

    public static double gainOf(int mastBlocks) {
        return 20 * Math.log10((double) Math.max(BASE_MAST, mastBlocks) / BASE_MAST);
    }

    public boolean passes(Frequency frequency) {
        if (mode == AntennaMode.OFF || blocked.contains(frequency)) return false;
        if (fmDipole && AntennaMatching.fmBroadcast(frequency)) return true;
        if (match != AntennaMatch.NONE && AntennaMatching.mediumWave(frequency)) {
            if (match == AntennaMatch.AUTO) return true;
            if (!diplexed) {
                return AntennaMatching.within(frequency, AntennaMatching.centerHertz(mastBlocks), match);
            }
            for (double center : matchCentersHz()) {
                if (AntennaMatching.within(frequency, center, match)) return true;
            }
            return false;
        }
        return passesEverything || frequencies.contains(frequency);
    }

    public double matchLossDb(Frequency frequency) {
        double dipole = fmDipole && AntennaMatching.fmBroadcast(frequency) ? -FM_DIPOLE_GAIN_DB : 0.0;
        if (!AntennaMatching.mediumWave(frequency)) return dipole;
        double diplexer = (diplexed ? DIPLEXER_DB : 0.0) + dipole;
        if (match == AntennaMatch.NONE) return diplexer;
        if (match == AntennaMatch.AUTO) return AutoTune.lossDb(id, frequency) + diplexer;
        if (!diplexed) {
            double center = AntennaMatching.centerHertz(mastBlocks);
            return center > 0.0 ? AntennaMatching.lossDb(frequency, center, match) + diplexer : diplexer;
        }
        List<Double> centers = matchCentersHz();
        if (centers.isEmpty()) return diplexer;
        double nearest = centers.get(0);
        double nearestOffset = AntennaMatching.offset(frequency, nearest);
        for (int i = 1; i < centers.size(); i++) {
            double offset = AntennaMatching.offset(frequency, centers.get(i));
            if (offset < nearestOffset) {
                nearest = centers.get(i);
                nearestOffset = offset;
            }
        }
        return AntennaMatching.lossDb(frequency, nearest, match) + diplexer;
    }

    private List<Double> matchCentersHz() {
        if (!diplexed) {
            double center = AntennaMatching.centerHertz(mastBlocks);
            return center > 0.0 ? List.of(center) : List.of();
        }
        List<Double> centers = frequencies.stream().filter(AntennaMatching::mediumWave).sorted().limit(2)
                .map(Frequency::hertz).toList();
        if (!centers.isEmpty()) return centers;
        double center = AntennaMatching.centerHertz(mastBlocks);
        return center > 0.0 ? List.of(center) : List.of();
    }

    public double fullQualityBlocks(SignalModel signal) {
        double power = signal.transmitPowerDb() + 2 * peakGainDb(signal) - signal.clearMarginDb();
        return Math.pow(10, power / 20);
    }
}
