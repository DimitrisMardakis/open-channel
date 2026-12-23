package dev.openchannel.rack.modules;

import dev.openchannel.rack.JackState;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.CombinerLoss;
import net.minecraft.world.item.ItemStack;

public final class Combiner {
    public static final int INPUTS = 4;
    public static final int ANTENNA = INPUTS;

    private Combiner() {}

    public static ModuleBehaviour behaviour() {
        ModuleBehaviour.Builder panel = ModuleBehaviour.builder()
                .jack("In 1", 3f, 2f)
                .jack("In 2", 3f, 6f)
                .jack("In 3", 3f, 10f)
                .jack("In 4", 3f, 14f)
                .jack("Antenna", 13f, 8f)
                .routing((port, in, config, out) -> {
                    if (isInput(port)) out.emit(ANTENNA, in);
                })
                .status((level, id, stack) -> JackState.pack(RackModuleStore.of(level).jacksOf(id)))
                .unchained();
        for (int i = 0; i < INPUTS; i++) {
            int input = i;
            panel.lamp("In " + (input + 1), 4f, 2f + 4f * input, (stack, status) -> switch (JackState.at(status, input)) {
                case ON -> Lamp.Color.GREEN;
                case REFUSED -> Lamp.Color.RED;
                case EMPTY, IDLE -> null;
            });
        }
        for (int i = 0; i <= CombinerLoss.doublings(INPUTS); i++) {
            int doublings = i;
            panel.lamp(Math.round(CombinerLoss.DB_PER_DOUBLING * doublings) + " dB", Lamp.Color.AMBER, 9f + 2f * doublings, 8f,
                    (stack, status) -> used(status) > 0 && CombinerLoss.doublings(used(status)) == doublings);
        }
        return panel.build();
    }

    private static int used(int status) {
        int used = 0;
        for (int input = 0; input < INPUTS; input++) if (JackState.at(status, input) != JackState.EMPTY) used++;
        return used;
    }

    public static boolean isInput(int jack) {
        return jack >= 0 && jack < INPUTS;
    }

    public static boolean isCombiner(ItemStack stack) {
        return stack.is(ModItems.COMBINER.get());
    }
}
