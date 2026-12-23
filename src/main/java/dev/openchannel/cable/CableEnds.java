package dev.openchannel.cable;

import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.function.Consumer;

public final class CableEnds {
    public static Consumer<BlockEntity> listener = end -> {};

    private CableEnds() {}

    public static void changed(BlockEntity end) {
        if (end.getLevel() != null && end.getLevel().isClientSide) listener.accept(end);
    }
}
