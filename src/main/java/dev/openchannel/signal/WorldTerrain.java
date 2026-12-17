package dev.openchannel.signal;

import dev.openchannel.config.OpenChannelConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class WorldTerrain {
    private static final Map<ResourceKey<Level>, TerrainMemory> BY_DIMENSION = new ConcurrentHashMap<>();
    private static volatile int cellBlocks;
    private static volatile boolean remember;
    private static volatile boolean estimate;

    private WorldTerrain() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(WorldTerrain::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(WorldTerrain::onChunkUnload);
        NeoForge.EVENT_BUS.addListener(WorldTerrain::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(WorldTerrain::onServerStopped);
    }

    @Nullable
    public static TerrainMemory of(ServerLevel level) {
        if (!OpenChannelConfig.SPEC.isLoaded()) return null;
        if (!settingsUpToDate()) clear();
        if (!remember) return null;
        return BY_DIMENSION.computeIfAbsent(level.dimension(), key -> TerrainMemory.of(level, cellBlocks, estimate));
    }

    public static void flush() {
        BY_DIMENSION.values().forEach(TerrainMemory::flush);
    }

    private static boolean settingsUpToDate() {
        if (!OpenChannelConfig.SPEC.isLoaded()) return true;
        int configured = OpenChannelConfig.terrainCellBlocks();
        boolean rememberNow = OpenChannelConfig.REMEMBER_GROUND.get();
        boolean estimateNow = OpenChannelConfig.ESTIMATE_UNGENERATED.get();
        if (configured == cellBlocks && rememberNow == remember && estimateNow == estimate) return true;
        cellBlocks = configured;
        remember = rememberNow;
        estimate = estimateNow;
        return false;
    }

    private static void clear() {
        BY_DIMENSION.values().forEach(TerrainMemory::close);
        BY_DIMENSION.clear();
    }

    @SubscribeEvent
    private static void onChunkLoad(ChunkEvent.Load event) {
        rememberChunk(event);
    }

    @SubscribeEvent
    private static void onChunkUnload(ChunkEvent.Unload event) {
        rememberChunk(event);
    }

    private static void rememberChunk(ChunkEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        TerrainMemory memory = BY_DIMENSION.get(level.dimension());
        if (memory == null) {
            if (!OpenChannelConfig.SPEC.isLoaded() || !settingsUpToDate() || !remember) return;
            memory = BY_DIMENSION.computeIfAbsent(level.dimension(),
                    key -> TerrainMemory.of(level, cellBlocks, estimate));
        }
        memory.remember(chunk);
    }

    @SubscribeEvent
    private static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        TerrainMemory memory = BY_DIMENSION.remove(level.dimension());
        if (memory != null) memory.close();
    }

    @SubscribeEvent
    private static void onServerStopped(ServerStoppedEvent event) {
        clear();
    }
}
