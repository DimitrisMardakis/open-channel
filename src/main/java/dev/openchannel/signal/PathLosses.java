package dev.openchannel.signal;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

@FunctionalInterface
public interface PathLosses {
    PathLosses NONE = (dimension, a, b) -> 0f;

    float lossDb(ResourceKey<Level> dimension, Antenna a, Antenna b);

    default boolean known(ResourceKey<Level> dimension, Antenna a, Antenna b) {
        return true;
    }

    default float lossDb(ResourceKey<Level> dimension, Vec3 radio, Antenna mast) {
        return 0f;
    }
}
