package dev.openchannel.rack;

import dev.openchannel.rack.circuit.ModuleNode;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.List;

@FunctionalInterface
public interface ModulePanel {
    int MOST_LINES = 16;

    record Shown(int lamps, List<Component> lines) {
        public static final Shown DARK = new Shown(0, List.of());

        public Shown {
            lines = List.copyOf(lines.size() > MOST_LINES ? lines.subList(0, MOST_LINES) : lines);
        }
    }

    Shown of(ServerLevel level, ModuleNode.Id id, ItemStack stack, int page);
}
