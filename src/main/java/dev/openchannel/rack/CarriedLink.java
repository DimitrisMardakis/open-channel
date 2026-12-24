package dev.openchannel.rack;

import dev.openchannel.block.RackBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface CarriedLink extends ControlLink {
    boolean turn(ItemStack stack, int steps);

    @Override
    default boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
        return false;
    }
}
