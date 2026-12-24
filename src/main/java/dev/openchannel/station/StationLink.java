package dev.openchannel.station;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ControlLink;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface StationLink extends ControlLink {
    double read(StationBlockEntity station);

    String show(StationBlockEntity station);

    boolean turn(StationBlockEntity station, int steps, @Nullable Player player);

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
