package dev.openchannel.compat;

import dev.openchannel.OpenChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

import java.util.Collection;
import java.util.Set;

public class PowerGridSupport {
    private static final boolean ENABLED = ModList.get() != null && ModList.get().isLoaded("powergrid");
    private static boolean warned;

    public static boolean isEnabled() {return ENABLED;}

    public static Set<BlockPos> wiredTo(ServerLevel level, Collection<BlockPos> from) {
        if (!ENABLED || from.isEmpty()) return Set.of();
        try {
            return PowerGridBridge.wiredTo(level, from);
        } catch (RuntimeException | LinkageError exception) {
            if (!warned) {
                warned = true;
                OpenChannel.LOGGER.warn("Could not follow Power Grid cables; racks wired to mainframes won't count",
                        exception);
            }
            return Set.of();
        }
    }
}
