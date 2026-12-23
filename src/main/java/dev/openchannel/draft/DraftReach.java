package dev.openchannel.draft;

import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.LinkEstimate;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.Reflections;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TerrainProfile;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public record DraftReach(DraftSpot from, double centreX, double centreZ, int across, double cell, float[] spareDb,
                         boolean[] guess) {
    public static final double EAR_BLOCKS = 1.62;
    public static final double MOST_BLOCKS = 16_384;
    private static final float DEAF_DB = -30f;
    private static final int ACROSS = 97;
    private static final int LOOK_ACROSS = 49;
    private static final double TALLEST_HILL = 128;
    private static final int COMPASS = 32;

    private static final BlockSource SEA = new BlockSource() {
        @Override
        public BlockState get(int x, int y, int z) {
            return null;
        }

        @Override
        public int surface(int x, int z) {
            return UNKNOWN;
        }
    };

    public static double mostBlocks(DraftSpot from, ResourceKey<Level> dimension, BlockSource ground,
                                    SignalModel signal, PathLossCache.Settings settings) {
        Antenna tower = from.standing(dimension, ground);
        double most = 0;
        for (Frequency frequency : from.sends()) {
            if (tower.passes(frequency)) most = Math.max(most, mostBlocks(tower, frequency, signal, settings));
        }
        return most;
    }

    private static double mostBlocks(Antenna tower, Frequency frequency, SignalModel signal,
                                     PathLossCache.Settings settings) {
        double best = Double.NEGATIVE_INFINITY, angle = 0;
        for (int i = 0; i < COMPASS; i++) {
            double way = Math.PI * 2 * i / COMPASS;
            double gain = tower.gainDb(hill(tower, way, 1_000), signal, frequency);
            if (gain > best) {
                best = gain;
                angle = way;
            }
        }
        double heard = 0, silent = MOST_BLOCKS;
        for (int step = 0; step < 14; step++) {
            double middle = (heard + silent) / 2;
            Vec3 ear = hill(tower, angle, middle);
            double least = Reflections.leastLossDb(
                    LinkEstimate.groundToRadioDb(SEA, tower.tip(), ear, settings, frequency));
            if (LinkEstimate.toRadioDb(signal, tower, ear, least, frequency) > 0) heard = middle;
            else silent = middle;
        }
        return silent;
    }

    private static Vec3 hill(Antenna tower, double angle, double blocks) {
        return new Vec3(tower.tip().x + Math.sin(angle) * blocks, TerrainProfile.UNKNOWN_GROUND_Y + TALLEST_HILL,
                tower.tip().z - Math.cos(angle) * blocks);
    }

    public static DraftReach around(DraftSpot from, double blocks, ResourceKey<Level> dimension, BlockSource ground,
                                    SignalModel signal, PathLossCache.Settings settings) {
        Antenna tower = from.standing(dimension, ground);
        List<Frequency> sent = from.sends().stream().filter(tower::passes).toList();
        DraftReach look = grid(from, tower, sent, blocks, LOOK_ACROSS, ground, signal, settings);
        double furthest = 0;
        for (int i = 0; i < look.spareDb.length; i++) {
            if (look.spareDb[i] <= 0) continue;
            int half = LOOK_ACROSS / 2;
            furthest = Math.max(furthest, Math.max(Math.abs(i % LOOK_ACROSS - half), Math.abs(i / LOOK_ACROSS - half)));
        }
        return grid(from, tower, sent, Math.min(blocks, (furthest + 2) * look.cell), ACROSS, ground, signal, settings);
    }

    private static DraftReach grid(DraftSpot from, Antenna tower, List<Frequency> sent, double blocks, int across,
                                   BlockSource ground, SignalModel signal, PathLossCache.Settings settings) {
        int half = across / 2;
        double cell = Math.max(1, blocks / (half - 1)), centreX = tower.tip().x, centreZ = tower.tip().z;
        float[] spare = new float[across * across];
        boolean[] guess = new boolean[across * across];
        SeenGround seen = new SeenGround(ground);
        for (int j = 0; j < across; j++) {
            for (int i = 0; i < across; i++) {
                seen.forget();
                double x = centreX + (i - half) * cell, z = centreZ + (j - half) * cell;
                double best = DEAF_DB;
                Vec3 ear = earAt(x, z, seen);
                for (Frequency frequency : sent) {
                    best = Math.max(best, spareDb(tower, frequency, ear, seen, signal, settings));
                }
                spare[j * across + i] = (float) best;
                guess[j * across + i] = seen.gaps();
            }
        }
        return new DraftReach(from, centreX, centreZ, across, cell, spare, guess);
    }

    public static Vec3 earAt(double x, double z, BlockSource ground) {
        int height = ground.surface(Mth.floor(x), Mth.floor(z));
        return new Vec3(x, (height == BlockSource.UNKNOWN || height == BlockSource.NO_SURFACE
                ? TerrainProfile.UNKNOWN_GROUND_Y : height) + EAR_BLOCKS, z);
    }

    public static double spareDb(Antenna tower, Frequency frequency, Vec3 ear, BlockSource ground, SignalModel signal,
                                 PathLossCache.Settings settings) {
        double open = LinkEstimate.toRadioDb(signal, tower, ear, 0, frequency);
        return open <= 0 ? open
                : open - LinkEstimate.groundToRadioDb(new SeaLevel(ground), tower.tip(), ear, settings, frequency);
    }

    private record SeaLevel(BlockSource ground) implements BlockSource {
        @Override
        public BlockState get(int x, int y, int z) {
            return ground.get(x, y, z);
        }

        @Override
        public int surface(int x, int z) {
            int height = ground.surface(x, z);
            return height == UNKNOWN ? (int) TerrainProfile.UNKNOWN_GROUND_Y : height;
        }
    }

    public double blocks() {
        return across * cell;
    }

    public float at(double x, double z) {
        double u = (x - centreX) / cell + across / 2, v = (z - centreZ) / cell + across / 2;
        int i = Mth.floor(u), j = Mth.floor(v);
        if (i < 0 || j < 0 || i + 1 >= across || j + 1 >= across) return DEAF_DB;
        float fx = (float) (u - i), fz = (float) (v - j);
        int at = j * across + i;
        return Mth.lerp(fz, Mth.lerp(fx, spareDb[at], spareDb[at + 1]),
                Mth.lerp(fx, spareDb[at + across], spareDb[at + across + 1]));
    }

    public boolean guessAt(double x, double z) {
        int i = (int) Math.round((x - centreX) / cell) + across / 2, j = (int) Math.round((z - centreZ) / cell) + across / 2;
        return i >= 0 && j >= 0 && i < across && j < across && guess[j * across + i];
    }
}
