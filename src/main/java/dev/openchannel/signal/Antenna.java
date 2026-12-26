package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public record Antenna(UUID id, ResourceKey<Level> dimension, String name, AntennaRole role, Vec3 controller,
                      Vec3 tip, int mastBlocks, Set<Frequency> frequencies, Set<Frequency> blocked,
                      boolean passesEverything,
                      Feeder feeder, @Nullable Cabled cabled, boolean duplexed, List<Panel> panels,
                      AntennaMatch match, boolean diplexed, boolean fmDipole, List<Frequency> tuning,
                      List<Branch> branches, int combined, @Nullable Collinear collinear) {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    public record Panel(Vec3 boresight, @Nullable Beam beam) {
        public Panel {
            double length = boresight.length();
            boresight = length < 1e-9 ? new Vec3(0, 0, -1) : boresight.scale(1.0 / length);
        }

        public Panel(Vec3 boresight) {
            this(boresight, null);
        }

        public Panel withBeam(@Nullable Beam beam) {
            return new Panel(boresight, beam);
        }

        public boolean carries(@Nullable Frequency frequency) {
            return frequency == null || (beam == null ? AntennaMatching.fmBroadcast(frequency) : beam.carries(frequency));
        }

        public double beamDegrees() {
            return beam == null ? PanelPattern.BEAMWIDTH_DEGREES : beam.beamDegrees();
        }

        private double boresightDb() {
            return beam == null ? PanelPattern.boresightDb() : beam.boresightDb();
        }

        private double relativeDb(double azimuthOffDegrees, double elevationOffDegrees) {
            return beam == null ? PanelPattern.relativeDb(azimuthOffDegrees, elevationOffDegrees)
                    : beam.relativeDb(azimuthOffDegrees, elevationOffDegrees);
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
        public static final int MOST_RUN_BLOCKS = 100;

        public Cabled {
            runBlocks = Math.clamp(runBlocks, 0, MOST_RUN_BLOCKS);
            cable = cable == null ? Feeder.NONE : cable;
        }

        public double lossDb() {
            return cable.lossDb(runBlocks);
        }
    }

    public record Branch(AntennaMatch match, @Nullable Frequency tuned, int combined, Set<Frequency> carries,
                         boolean duplexed) {
        public Branch {
            match = match == null ? AntennaMatch.NONE : match;
            combined = Math.max(0, combined);
            carries = carries == null ? Set.of() : Set.copyOf(carries);
        }

        public Branch(AntennaMatch match, @Nullable Frequency tuned) {
            this(match, tuned, 0, Set.of());
        }

        public Branch(AntennaMatch match, @Nullable Frequency tuned, int combined, Set<Frequency> carries) {
            this(match, tuned, combined, carries, false);
        }

        public double sharingLossDb() {
            return CombinerLoss.lossDb(combined) + (duplexed ? DUPLEXER_DB : 0.0);
        }

        private double centerHertz() {
            return AntennaMatching.mediumWave(tuned) ? tuned.hertz() : 0.0;
        }
    }

    public static final int BASE_MAST = 4;
    public static final double DB_PER_DOUBLING = 20 * Math.log10(2);

    public Antenna {
        mastBlocks = Math.max(0, mastBlocks);
        frequencies = Set.copyOf(frequencies);
        blocked = blocked == null ? Set.of() : Set.copyOf(blocked);
        name = name == null ? "" : name;
        role = role == null ? AntennaRole.BOTH : role;
        feeder = feeder == null ? Feeder.NONE : feeder;
        panels = panels == null ? List.of() : List.copyOf(panels);
        match = match == null ? AntennaMatch.NONE : match;
        tuning = tuning == null ? List.of() : List.copyOf(tuning);
        branches = branches == null ? List.of() : List.copyOf(branches);
        combined = Math.max(0, combined);
    }

    public Antenna(UUID id, ResourceKey<Level> dimension, String name, AntennaRole role, Vec3 controller, Vec3 tip,
                   int mastBlocks, Set<Frequency> frequencies, Set<Frequency> blocked, boolean passesEverything,
                   Feeder feeder, @Nullable Cabled cabled, boolean duplexed, List<Panel> panels, AntennaMatch match,
                   boolean diplexed, boolean fmDipole) {
        this(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked, passesEverything, feeder,
                cabled, duplexed, panels, match, diplexed, fmDipole, List.of(), List.of(), 0, null);
    }

    public Antenna withRole(AntennaRole role) {
        return role == this.role ? this : new Antenna(id, dimension, name, role, controller, tip, mastBlocks,
                frequencies, blocked, passesEverything, feeder, cabled, duplexed, panels, match, diplexed, fmDipole,
                tuning, branches, combined, collinear);
    }

    @Nullable
    public Frequency tuned() {
        return tuning.isEmpty() ? null : tuning.getFirst();
    }

    public Antenna tunedTo(Frequency... frequencies) {
        return tunedTo(List.of(frequencies));
    }

    public Antenna tunedTo(List<Frequency> tuning) {
        return new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, duplexed, panels, match, diplexed, fmDipole, tuning, branches,
                combined, collinear);
    }

    public Antenna cabledTo(UUID siteId, Feeder cable, int runBlocks) {
        return new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked, passesEverything,
                feeder, new Cabled(siteId, cable, runBlocks), duplexed, panels, match, diplexed, fmDipole, tuning, branches,
                combined, collinear);
    }

    public Antenna withPanels(List<Panel> panels) {
        return new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked, passesEverything,
                feeder, cabled, duplexed, panels, match, diplexed, fmDipole, tuning, branches, combined, collinear);
    }

    public Antenna withDuplexer() {
        return duplexed ? this : new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, true, panels, match, diplexed, fmDipole, tuning, branches, combined, collinear);
    }

    public Antenna withMatch(AntennaMatch match) {
        return new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, duplexed, panels, match, diplexed, fmDipole, tuning, branches,
                combined, collinear);
    }

    public Antenna withDiplexer() {
        return diplexed ? this : new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies,
                blocked, passesEverything, feeder, cabled, duplexed, panels, match, true, fmDipole, tuning, branches,
                combined, collinear);
    }

    public Antenna withDiplexer(Branch a, Branch b) {
        return new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, duplexed, panels, match, true, fmDipole, tuning, List.of(a, b),
                combined, collinear);
    }

    public Antenna withCombiner(int inputs) {
        return new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, duplexed, panels, match, diplexed, fmDipole, tuning, branches,
                inputs, collinear);
    }

    public boolean autoTuned() {
        return match == AntennaMatch.AUTO || branches.stream().anyMatch(branch -> branch.match() == AntennaMatch.AUTO);
    }

    public Antenna withFmDipole() {
        return fmDipole ? this : new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies,
                blocked, passesEverything, feeder, cabled, duplexed, panels, match, diplexed, true, tuning, branches,
                combined, collinear);
    }

    public Antenna withCollinear(@Nullable Collinear collinear) {
        return new Antenna(id, dimension, name, role, controller, tip, mastBlocks, frequencies, blocked,
                passesEverything, feeder, cabled, duplexed, panels, match, diplexed, fmDipole, tuning, branches,
                combined, collinear);
    }

    public boolean sharesSiteWith(Antenna other) {
        return cabled != null && other.cabled != null && cabled.siteId().equals(other.cabled.siteId());
    }

    public Antenna standingAlone() {
        return cabled == null ? this : new Antenna(id, dimension, name, role, controller, tip, mastBlocks,
                frequencies, blocked, passesEverything, feeder, null, duplexed, panels, match, diplexed, fmDipole, tuning, branches,
                combined, collinear);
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
        return new Antenna(id, dimension, "", AntennaRole.BOTH, controller, controller.add(0, height, 0), height,
                frequencies, Set.of(), passesEverything, feeder, null, false, List.of(), AntennaMatch.NONE, false,
                false);
    }

    public double gainDb() {
        return grossGainDb() - feedlineDb() - landlineDb() - (duplexed ? DUPLEXER_DB : 0.0)
                - CombinerLoss.lossDb(combined);
    }

    public double gainDb(Vec3 toward, SignalModel signal) {
        return Math.min(gainDb() + directivityDb(toward), signal.mostGainPerEndDb());
    }

    public double gainDb(Vec3 toward, SignalModel signal, @Nullable Frequency frequency) {
        return Math.min(gainDb() + topElementDb(toward, frequency) - branchSharingDb(frequency),
                signal.mostGainPerEndDb());
    }

    public double branchSharingDb(@Nullable Frequency frequency) {
        if (!diplexed || frequency == null) return 0.0;
        for (Branch branch : branches) {
            if (branch.carries().contains(frequency)) return branch.sharingLossDb();
        }
        return 0.0;
    }

    public double topElementDb(Vec3 toward, @Nullable Frequency frequency) {
        if (frequency == null) return 0.0;
        if (aimedOn(frequency)) return FM_DIPOLE_GAIN_DB + directivityDb(toward, frequency);
        if (!AntennaMatching.fmBroadcast(frequency) || !carriesFm(frequency)) return 0.0;
        return FM_DIPOLE_GAIN_DB + (fmDipole ? 0.0 : collinear.overDipoleDb(elevationOf(toward)));
    }

    private boolean carriesFm(Frequency frequency) {
        return fmDipole || aimedOn(frequency) || collinear != null && collinear.carries(frequency);
    }

    private boolean aimedOn(Frequency frequency) {
        for (Panel panel : panels) if (panel.carries(frequency)) return true;
        return false;
    }

    private double elevationOf(Vec3 toward) {
        Vec3 way = toward.subtract(tip);
        double length = way.length();
        return length < 1e-6 ? 0.0 : Math.toDegrees(Math.asin(Math.clamp(way.dot(up()) / length, -1.0, 1.0)));
    }

    public double directivityDb(Vec3 toward) {
        return directivityDb(toward, null);
    }

    public double directivityDb(Vec3 toward, @Nullable Frequency frequency) {
        if (panels.isEmpty()) return 0.0;
        Vec3 way = toward.subtract(tip);
        double length = way.length();
        if (length < 1e-6) return 0.0;
        way = way.scale(1.0 / length);
        Vec3 up = up();
        double sum = 0.0;
        int sharing = 0;
        for (Panel panel : panels) {
            if (!panel.carries(frequency)) continue;
            sum += Math.pow(10.0, (panel.boresightDb() + offBeamDb(panel, way, up)) / 10.0);
            sharing++;
        }
        return sharing == 0 ? 0.0 : 10.0 * Math.log10(sum / sharing);
    }

    public double peakGainDb(SignalModel signal) {
        double best = 0.0;
        boolean any = false;
        for (Panel panel : panels) {
            double here = panel.beam() == null ? directivityDb(tip.add(panel.boresight())) : panel.boresightDb();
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

    private static double offBeamDb(Panel panel, Vec3 way, Vec3 up) {
        Vec3 beam = panel.boresight();
        double beamUp = beam.dot(up), wayUp = way.dot(up);
        double elevation = Math.toDegrees(Math.asin(Math.clamp(wayUp, -1.0, 1.0))
                - Math.asin(Math.clamp(beamUp, -1.0, 1.0)));
        Vec3 beamFlat = beam.subtract(up.scale(beamUp)), wayFlat = way.subtract(up.scale(wayUp));
        double azimuth = 0.0;
        if (beamFlat.lengthSqr() > 1e-9 && wayFlat.lengthSqr() > 1e-9) {
            azimuth = Math.toDegrees(Math.acos(Math.clamp(beamFlat.normalize().dot(wayFlat.normalize()), -1.0, 1.0)));
        }
        return panel.relativeDb(azimuth, elevation);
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
        if (blocked.contains(frequency)) return false;
        if (AntennaMatching.fmBroadcast(frequency) && !carriesFm(frequency)) return false;
        int on = branchFor(frequency);
        AntennaMatch own = on < 0 ? AntennaMatch.NONE : branches.get(on).match();
        if (own != AntennaMatch.NONE) {
            if (!AntennaMatching.within(frequency, branches.get(on).centerHertz(), own)) return false;
            if (match == AntennaMatch.NONE) return true;
        }
        if (match != AntennaMatch.NONE && AntennaMatching.mediumWave(frequency)) {
            if (match == AntennaMatch.AUTO) return true;
            for (double center : matchCentersHz()) {
                if (AntennaMatching.within(frequency, center, match)) return true;
            }
            return false;
        }
        return passesEverything || frequencies.contains(frequency);
    }

    public boolean refusedByTuner(@Nullable Frequency frequency) {
        if (!AntennaMatching.mediumWave(frequency) || blocked.contains(frequency) || passes(frequency)) return false;
        int on = branchFor(frequency);
        return match != AntennaMatch.NONE || on >= 0 && branches.get(on).match() != AntennaMatch.NONE;
    }

    public double matchLossDb(Frequency frequency) {
        if (!AntennaMatching.mediumWave(frequency)) return 0.0;
        double diplexer = (diplexed ? DIPLEXER_DB : 0.0) + branchLossDb(frequency);
        if (match == AntennaMatch.NONE) return diplexer;
        if (match == AntennaMatch.AUTO) {
            boolean elsewhere = !diplexed && AntennaMatching.mediumWave(tuned()) && !frequency.equals(tuned());
            return (elsewhere ? AntennaMatching.AUTO_CALIBRATION_LOSS_DB : AutoTune.lossDb(id, frequency)) + diplexer;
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

    public double matchRecoveryDb(@Nullable Frequency frequency) {
        if (!AntennaMatching.mediumWave(frequency)) return 0.0;
        return sharedMatchOn(frequency) || branchMatchOn(frequency) ? AntennaMatching.SIZE_LOSS_RECOVERED * AntennaSize.mastLossDb(mastBlocks, frequency) : 0.0;
    }

    private boolean sharedMatchOn(Frequency frequency) {
        if (match == AntennaMatch.NONE) return false;
        return match == AntennaMatch.AUTO ? AutoTune.calibrated(id, frequency)
                : matchCentersHz().stream().anyMatch(center -> AntennaMatching.within(frequency, center, match));
    }

    private boolean branchMatchOn(Frequency frequency) {
        int on = branchFor(frequency);
        if (on < 0 || branches.get(on).match() == AntennaMatch.NONE) return false;
        Branch branch = branches.get(on);
        return branch.match() == AntennaMatch.AUTO ? AutoTune.calibrated(AutoTune.branchOf(id, on), frequency)
                : AntennaMatching.within(frequency, branch.centerHertz(), branch.match());
    }

    private double branchLossDb(Frequency frequency) {
        int on = branchFor(frequency);
        if (on < 0) return 0.0;
        Branch branch = branches.get(on);
        if (branch.match() != AntennaMatch.AUTO) {
            return AntennaMatching.lossDb(frequency, branch.centerHertz(), branch.match());
        }
        return branch.tuned() != null && !frequency.equals(branch.tuned()) ? AntennaMatching.AUTO_CALIBRATION_LOSS_DB
                : AutoTune.lossDb(AutoTune.branchOf(id, on), frequency);
    }

    private int branchFor(Frequency frequency) {
        if (!diplexed || branches.isEmpty() || !AntennaMatching.mediumWave(frequency)) return -1;
        for (int i = 0; i < branches.size(); i++) if (branches.get(i).carries().contains(frequency)) return i;
        int nearest = -1;
        double nearestOffset = Double.POSITIVE_INFINITY;
        for (int i = 0; i < branches.size(); i++) {
            double offset = AntennaMatching.offset(frequency, branches.get(i).centerHertz());
            if (offset < nearestOffset) {
                nearest = i;
                nearestOffset = offset;
            }
        }
        for (int i = 0; i < branches.size() && nearest < 0; i++) {
            if (branches.get(i).match().holdsItsTuning()) nearest = i;
        }
        return nearest;
    }

    private List<Double> matchCentersHz() {
        return tuning.stream().filter(AntennaMatching::mediumWave).map(Frequency::hertz).toList();
    }

    public double fullQualityBlocks(SignalModel signal) {
        double power = signal.transmitPowerDb() + 2 * peakGainDb(signal) - signal.clearMarginDb();
        return Math.pow(10, power / 20);
    }
}
