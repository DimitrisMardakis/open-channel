package dev.openchannel.rack;

import dev.openchannel.block.RackBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public interface LabelLink extends ControlLink {
    int limit();

    String text(List<Component> readout);

    @Nullable
    Component refusal(ItemStack stack, UUID player);

    @Nullable
    Component write(RackBlockEntity rack, int bay, String text);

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
