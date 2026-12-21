package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;

public final class FullBlockRack {
    private static final int OUTS = 4;

    private FullBlockRack() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("In", 3f, 7.5f, 0, OUTS)
                .jack("Out 1", 13f, 2f, 1, 0)
                .jack("Out 2", 13f, 5.5f, 2, 1)
                .jack("Out 3", 13f, 9f, 3, 2)
                .jack("Out 4", 13f, 12.5f, 4, 3)
                .routing((port, in, config, out) -> {
                    if (port == 0) {
                        for (int output = 0; output < OUTS; output++) out.emit(output, in);
                    } else {
                        out.emit(OUTS, in);
                    }
                })
                .build();
    }
}
