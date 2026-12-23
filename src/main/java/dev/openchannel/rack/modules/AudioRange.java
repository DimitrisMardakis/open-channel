package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;

public final class AudioRange {
    private AudioRange() {}

    public static ModuleBehaviour behaviour(double losslessRange, double watts) {
        return ModuleBehaviour.builder()
                .audio((pcm, config, state) -> {})
                .losslessRange(losslessRange)
                .watts(watts)
                .build();
    }
}
