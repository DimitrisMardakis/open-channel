package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.registry.ModItems;
import net.minecraft.world.item.ItemStack;

public final class FullBlockRack {
    private static final int OUTS = 4;
    public static final int IN = OUTS;

    private FullBlockRack() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("In", 3f, 4f, 0, OUTS)
                .jack("Out 1", 9f, 2f, 1, 0)
                .jack("Out 2", 13f, 2f, 2, 1)
                .jack("Out 3", 9f, 6f, 3, 2)
                .jack("Out 4", 13f, 6f, 4, 3)
                .routing((port, in, config, out) -> {
                    if (port == 0) {
                        for (int output = 0; output < OUTS; output++) out.emit(output, in);
                    } else {
                        out.emit(OUTS, in);
                    }
                })
                .build();
    }

    public static boolean isSplitter(ItemStack stack) {
        return stack.is(ModItems.FULL_BLOCK_RACK.get());
    }
}
