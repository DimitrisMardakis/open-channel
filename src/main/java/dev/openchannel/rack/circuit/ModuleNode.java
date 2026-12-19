package dev.openchannel.rack.circuit;

import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModuleConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

public record ModuleNode(Id id, ResourceLocation item, ModuleBehaviour behaviour, ModuleConfig config) {
    public record Id(BlockPos rack, int bay) implements Comparable<Id> {
        public Id {
            rack = rack.immutable();
        }

        @Override
        public int compareTo(Id other) {
            int byRack = rack.compareTo(other.rack);
            return byRack != 0 ? byRack : Integer.compare(bay, other.bay);
        }
    }
}
