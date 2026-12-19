package dev.openchannel.rack.circuit;

import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.UUID;

@FunctionalInterface
public interface SiteWiring {
    List<Wire> wire(Layout layout);

    record Layout(UUID site, List<ModuleNode> nodes, CompoundTag wiring) {
        public Layout {
            nodes = List.copyOf(nodes);
            wiring = wiring.copy();
        }
    }
}
