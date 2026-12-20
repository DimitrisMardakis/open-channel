package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;

public final class FullBlockRack {
    private FullBlockRack() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .ports(1, 4)
                .routing((port, in, config, out) -> {
                    for (int output = 0; output < 4; output++) out.emit(output, in);
                })
                .build();
    }
}
