package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.registry.ModItems;
import net.minecraft.world.item.ItemStack;

public final class Receiver {
    public static final int RF_IN = 0;
    public static final int AUDIO_OUT = 0;

    private Receiver() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("RF", 3f, 3.5f, RF_IN, 1)
                .jack("Audio", 13f, 3.5f, 1, AUDIO_OUT)
                .routing((port, in, config, out) -> {})
                .unchained()
                .build();
    }

    public static boolean isReceiver(ItemStack stack) {
        return stack.is(ModItems.RECEIVER.get());
    }
}
