package dev.openchannel.rack;

import dev.openchannel.block.RackBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface ControlLink {
    double read(ItemStack stack);

    String show(ItemStack stack);

    boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player);
}
