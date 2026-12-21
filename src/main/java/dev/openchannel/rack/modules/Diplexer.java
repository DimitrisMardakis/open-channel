package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.registry.ModItems;
import net.minecraft.world.item.ItemStack;

public final class Diplexer {
    public static final int BRANCH_A = 0;
    public static final int BRANCH_B = 1;
    public static final int TO_CONTROLLER = 2;
    public static final int FROM_CONTROLLER = 2;

    private Diplexer() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("A", 3f, 4f)
                .jack("B", 3f, 11f)
                .jack("Common", 13f, 7.5f)
                .routing((port, in, config, out) -> {
                    if (port == FROM_CONTROLLER) {
                        out.emit(BRANCH_A, in);
                        out.emit(BRANCH_B, in);
                    } else {
                        out.emit(TO_CONTROLLER, in);
                    }
                })
                .build();
    }

    public static boolean isDiplexer(ItemStack stack) {
        return stack.is(ModItems.DIPLEXER.get());
    }

    public static boolean isBranch(int port) {
        return port == BRANCH_A || port == BRANCH_B;
    }
}
