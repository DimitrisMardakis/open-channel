package dev.openchannel.rack.modules;

import dev.openchannel.rack.JackState;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.registry.ModItems;
import net.minecraft.world.item.ItemStack;

public final class Diplexer {
    public static final int BRANCH_A = 0;
    public static final int BRANCH_B = 1;
    public static final int COMMON = 2;

    private Diplexer() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("A", 3f, 2f)
                .jack("B", 3f, 6f)
                .jack("Common", 13f, 4f)
                .lamp("A", Lamp.Color.RED, 4.75f, 5.5f, (stack, status) -> JackState.at(status, BRANCH_A) == JackState.REFUSED)
                .lamp("B", Lamp.Color.RED, 11.25f, 5.5f, (stack, status) -> JackState.at(status, BRANCH_B) == JackState.REFUSED)
                .surplus()
                .status((level, id, stack) -> JackState.pack(RackModuleStore.of(level).jacksOf(id)))
                .routing((port, in, config, out) -> {
                    if (port == COMMON) {
                        out.emit(BRANCH_A, in);
                        out.emit(BRANCH_B, in);
                    } else {
                        out.emit(COMMON, in);
                    }
                })
                .unchained()
                .build();
    }

    public static boolean isDiplexer(ItemStack stack) {
        return stack.is(ModItems.DIPLEXER.get());
    }

    public static boolean isBranch(int port) {
        return port == BRANCH_A || port == BRANCH_B;
    }
}
