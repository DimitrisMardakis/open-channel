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
                .input("A in", 3f, 4f)
                .output("A out", 7f, 4f)
                .input("B in", 3f, 11f)
                .output("B out", 7f, 11f)
                .output("To controller", 13f, 4f)
                .input("From controller", 13f, 11f)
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
