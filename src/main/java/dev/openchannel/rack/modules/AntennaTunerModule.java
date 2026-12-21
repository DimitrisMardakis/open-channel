package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.AntennaMatch;
import net.minecraft.world.item.ItemStack;

public class AntennaTunerModule {
    public static final int LINE = 0;
    public static final int ANTENNA = 1;

    private AntennaTunerModule() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("Line", 3f, 3.5f)
                .jack("Antenna", 13f, 3.5f)
                .routing((port, in, config, out) -> out.emit(port == LINE ? ANTENNA : LINE, in))
                .unchained()
                .build();
    }

    public static boolean isTuner(ItemStack stack) {
        return matchOf(stack) != AntennaMatch.NONE;
    }

    public static AntennaMatch matchOf(ItemStack stack) {
        if (stack.is(ModItems.WIDE_MATCH.get())) return AntennaMatch.WIDE;
        if (stack.is(ModItems.HIGH_Q_MATCH.get())) return AntennaMatch.HIGH_Q;
        if (stack.is(ModItems.AUTO_TUNE_MOTOR.get())) return AntennaMatch.AUTO;
        return AntennaMatch.NONE;
    }
}
