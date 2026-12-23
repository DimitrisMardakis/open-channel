package dev.openchannel.draft;

import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.LinkEstimate;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.SignalModel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;

public record DraftLink(DraftSpot from, DraftSpot to, double thereDb, double backDb, float groundDb, boolean guess) {
    public static final double DEAF = Double.NEGATIVE_INFINITY;

    public static DraftLink between(DraftSpot from, DraftSpot to, ResourceKey<Level> dimension, BlockSource ground,
                                    SignalModel signal, PathLossCache.Settings settings) {
        SeenGround seen = new SeenGround(ground);
        Antenna a = from.standing(dimension, seen), b = to.standing(dimension, seen);
        double there = marginDb(signal, a, b, from.sends()), back = marginDb(signal, b, a, to.sends());
        float loss = there > 0 || back > 0 ? LinkEstimate.groundDb(seen, a.tip(), b.tip(), settings) : 0f;
        return new DraftLink(from, to, there - loss, back - loss, loss, seen.gaps());
    }

    private static double marginDb(SignalModel signal, Antenna from, Antenna to, List<Frequency> sent) {
        double best = DEAF;
        for (Frequency frequency : sent) {
            if (LinkEstimate.carries(from, to, frequency)) {
                best = Math.max(best, LinkEstimate.marginDb(signal, from, to, 0, frequency));
            }
        }
        return best;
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
}
