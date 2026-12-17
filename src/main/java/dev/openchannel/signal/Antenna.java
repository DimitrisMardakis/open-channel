package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;

public record Antenna(UUID id, ResourceKey<Level> dimension, String name, AntennaMode mode, Vec3 controller,
                      Vec3 tip, int mastBlocks, Set<Frequency> frequencies, boolean passesEverything,
                      Feeder feeder, @Nullable Cabled cabled, boolean duplexed) {
    public static final double DUPLEXER_DB = 1.5;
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
        name = name == null ? "" : name;
        mode = mode == null ? AntennaMode.RELAYING : mode;
        feeder = feeder == null ? Feeder.NONE : feeder;
    }

    public Antenna cabledTo(UUID siteId, Feeder cable, int runBlocks) {
        return new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies, passesEverything,
                feeder, new Cabled(siteId, cable, runBlocks), duplexed);
    }

    public Antenna withDuplexer() {
        return duplexed ? this : new Antenna(id, dimension, name, mode, controller, tip, mastBlocks, frequencies,
                passesEverything, feeder, cabled, true);
    }

    public boolean sharesSiteWith(Antenna other) {
        return cabled != null && other.cabled != null && cabled.siteId().equals(other.cabled.siteId());
    }

    public Antenna standingAlone() {
        return cabled == null ? this : new Antenna(id, dimension, name, mode, controller, tip, mastBlocks,
                frequencies, passesEverything, feeder, null, duplexed);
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
                frequencies, passesEverything, feeder, null, false);
    }

    public double gainDb() {
        return grossGainDb() - feedlineDb() - landlineDb() - (duplexed ? DUPLEXER_DB : 0.0);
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
        return mode != AntennaMode.OFF && (passesEverything || frequencies.contains(frequency));
    }

    public double fullQualityBlocks(SignalModel signal) {
        double power = signal.transmitPowerDb() + 2 * gainDb() - signal.clearMarginDb();
        return Math.pow(10, power / 20);
    }
}
