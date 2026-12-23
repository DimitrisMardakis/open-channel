package dev.openchannel.draft;

import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.LinkEstimate;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TerrainProfile;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public record DraftLink(DraftPin from, DraftPin to, double thereDb, double backDb, float groundDb, boolean guess) {
    public static final double DEAF = Double.NEGATIVE_INFINITY;

    public static DraftLink between(DraftPin from, DraftPin to, ResourceKey<Level> dimension, BlockSource ground,
                                    SignalModel signal, PathLossCache.Settings settings) {
        Seen seen = new Seen(ground);
        Antenna a = from.standingOn(dimension, groundUnder(from, seen)), b = to.standingOn(dimension, groundUnder(to, seen));
        double there = marginDb(signal, a, b, 0, from), back = marginDb(signal, b, a, 0, to);
        float loss = there > 0 || back > 0 ? LinkEstimate.groundDb(seen, a.tip(), b.tip(), settings) : 0f;
        return new DraftLink(from, to, there - loss, back - loss, loss, seen.gaps);
    }

    private static double marginDb(SignalModel signal, Antenna from, Antenna to, double groundDb, DraftPin sender) {
        return LinkEstimate.carries(from, to, sender.frequency())
                ? LinkEstimate.marginDb(signal, from, to, groundDb, sender.frequency()) : DEAF;
    }

    public static int groundUnder(DraftPin pin, BlockSource ground) {
        int height = ground.surface(pin.x(), pin.z());
        return height == BlockSource.UNKNOWN || height == BlockSource.NO_SURFACE ? TerrainProfile.UNKNOWN_GROUND_Y
                : height;
    }

    public double bestDb() {
        return Math.max(thereDb, backDb);
    }

    public double blocks() {
        return Math.hypot(to.x() - (double) from.x(), to.z() - (double) from.z());
    }

    public DraftLink turned() {
        return new DraftLink(to, from, backDb, thereDb, groundDb, guess);
    }

    private static final class Seen implements BlockSource {
        private final BlockSource ground;
        private boolean gaps;

        private Seen(BlockSource ground) {
            this.ground = ground;
        }

        @Override
        public BlockState get(int x, int y, int z) {
            return ground.get(x, y, z);
        }

        @Override
        public int surface(int x, int z) {
            int height = ground.surface(x, z);
            if (height == UNKNOWN) gaps = true;
            return height;
        }
    }
}
