package dev.openchannel.block;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.AntennaStore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;

public final class AntennaUpkeep {
    private static int freeRise;

    private AntennaUpkeep() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (freeRise != OpenChannelConfig.latticeFreeRise()) measureTowers(event.getServer());
        });
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            if (!(event.getChunk() instanceof LevelChunk chunk)) return;
            AntennaStore store = AntennaStore.of(level);
            int x = chunk.getPos().x, z = chunk.getPos().z;
            if (!store.hasAnythingIn(x, z)) return;
            store.checkAgain(x, z, pos -> {
                if (!(chunk.getBlockEntity(pos) instanceof AntennaBaseBlockEntity base)) return null;
                return base.height() == 0 ? null : new AntennaStore.Standing(base.height(), base.feeder(),
                        store.panelsAt(pos));
            });
        });
    }

    public static void measureTowers(MinecraftServer server) {
        freeRise = OpenChannelConfig.latticeFreeRise();
        for (ServerLevel level : server.getAllLevels()) {
            for (BlockPos at : List.copyOf(AntennaStore.of(level).positions())) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
                if (chunk != null && chunk.getBlockEntity(at) instanceof AntennaBaseBlockEntity base) base.remeasure();
            }
        }
    }
}
