package dev.openchannel.rack;

import dev.openchannel.block.RackBlockEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface ControlAction {
    record Press(RackBlockEntity rack, int bay, @Nullable Player player) {}

    boolean press(Press press);
}
