package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import net.minecraft.world.phys.Vec3;

public final class LinkEstimate {
    private LinkEstimate() {}

    public static boolean carries(Antenna from, Antenna to, Frequency frequency) {
        return from.passes(frequency) && to.passes(frequency);
    }

    public static double marginDb(SignalModel signal, Antenna from, Antenna to, double groundDb, Frequency frequency) {
        double gain = from.gainDb(to.tip(), signal, frequency) + to.gainDb(from.tip(), signal, frequency)
                - signal.mastSizeLossDb(from, frequency) + signal.stationPowerDb(frequency)
                - to.matchLossDb(frequency);
        return signal.marginDb(from.tip(), to.tip(), groundDb, gain, frequency);
    }

    public static float groundDb(BlockSource ground, Vec3 from, Vec3 to, PathLossCache.Settings settings) {
        if (settings.wavelengthBlocks() <= 0) return 0f;
        TerrainProfile profile = new TerrainProfile(ground, from, to, settings.wavelengthBlocks(), 0,
                settings.coarseCellBlocks(), settings.farEdges(), settings.maxFarSamples(),
                new BuildingTrace.Budget(Integer.MAX_VALUE), settings.worldRadiusBlocks());
        return PathTrace.scattered(profile.farLossDb(), settings.scatterFloorDb());
    }
}
