package dev.openchannel.block;

import dev.openchannel.radio.AntennaStore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

public final class AntennaUpkeep {
    private AntennaUpkeep() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            if (!(event.getChunk() instanceof LevelChunk chunk)) return;
            AntennaStore store = AntennaStore.of(level);
            int x = chunk.getPos().x, z = chunk.getPos().z;
            if (!store.hasAnythingIn(x, z)) return;
            store.checkAgain(x, z, pos -> {
                if (!(level.getBlockEntity(pos) instanceof AntennaBlockEntity)) return null;
                AntennaMast.Measure mast = AntennaMast.measure(level, pos);
                return new AntennaStore.Standing(mast.counted(), mast.feeder(), mast.panels());
            });
        });
    }
}
