package dev.openchannel.rack;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.RadioBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface RadioLink extends ControlLink {
    double read(RadioBlockEntity radio);

    String show(RadioBlockEntity radio);

    boolean turn(RadioBlockEntity radio, int steps);

    @Override
    default double read(ItemStack stack) {
        return 0;
    }

    @Override
    default String show(ItemStack stack) {
        return "";
    }

    @Override
    default boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
        return false;
    }
}
