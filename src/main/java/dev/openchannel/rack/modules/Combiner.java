package dev.openchannel.rack.modules;

import dev.openchannel.rack.Gauge;
import dev.openchannel.rack.JackState;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.CombinerLoss;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;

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
            panel.lamp("In " + (input + 1), 2.6f, 1.5f + 4f * input, (stack, status) -> switch (JackState.at(status, input)) {
                case ON -> Lamp.Color.GREEN;
                case REFUSED -> Lamp.Color.RED;
                case EMPTY, IDLE -> null;
            });
        }
        return panel.surplus()
                .gauge("Loss", 8.9f, 4.2f, 1.6f, Gauge.Scale.LOSS,
                        (stack, status) -> CombinerLoss.lossDb(used(status)) / CombinerLoss.lossDb(INPUTS),
                        (stack, status) -> Component.translatable("message.openchannel.combiner_loss",
                                Math.round(CombinerLoss.lossDb(used(status))), used(status), INPUTS))
                .build();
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
