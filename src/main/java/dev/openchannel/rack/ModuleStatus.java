package dev.openchannel.rack;

import dev.openchannel.rack.circuit.ModuleNode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

@FunctionalInterface
public interface ModuleStatus {
    int BITS = 8;

    int of(ServerLevel level, ModuleNode.Id id, ItemStack stack);
}
