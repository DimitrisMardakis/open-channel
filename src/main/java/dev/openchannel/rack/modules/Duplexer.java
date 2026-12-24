package dev.openchannel.rack.modules;

import dev.openchannel.rack.JackState;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.registry.ModItems;
import net.minecraft.world.item.ItemStack;

public final class Duplexer {
    public static final int TX = 0;
    public static final int RX = 1;
    public static final int ANTENNA = 2;

    private Duplexer() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("TX", 3f, 4.5f)
                .jack("RX", 3f, 11.5f)
                .jack("Antenna", 13f, 8f)
                .lamp("Fault", Lamp.Color.RED, 8f, 7.5f, (stack, status) ->
                        JackState.at(status, TX) == JackState.REFUSED || JackState.at(status, RX) == JackState.REFUSED)
                .surplus()
                .status((level, id, stack) -> JackState.pack(RackModuleStore.of(level).jacksOf(id)))
                .routing((port, in, config, out) -> {
                    if (port == TX) out.emit(ANTENNA, in);
                    else if (port == ANTENNA) out.emit(RX, in);
                })
                .unchained()
                .build();
    }

    public static boolean isDuplexer(ItemStack stack) {
        return stack.is(ModItems.DUPLEXER.get());
    }
}
