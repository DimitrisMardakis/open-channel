package dev.openchannel.signal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface BlockSource {
    BlockState AIR = Blocks.AIR.defaultBlockState();
    int NO_SURFACE = Integer.MIN_VALUE;
    int UNKNOWN = Integer.MIN_VALUE + 1;

    @Nullable
    BlockState get(int x, int y, int z);

    default int surface(int x, int z) {
        return NO_SURFACE;
    }

    default int coarseBlocks() {
        return 1;
    }

    static BlockSource of(ServerLevel level) {
        return of(level, null);
    }

    static BlockSource of(ServerLevel level, @org.jetbrains.annotations.Nullable TerrainMemory memory) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        boolean sky = !level.dimensionType().hasCeiling();
        return new BlockSource() {
            private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            private long lastChunk = Long.MIN_VALUE;
            @Nullable
            private LevelChunk chunk;

            @Override
            public BlockState get(int x, int y, int z) {
                if (y < minY || y >= maxY) return AIR;
                return chunk(x, z) == null ? null : chunk.getBlockState(pos.set(x, y, z));
            }

            @Override
            public int surface(int x, int z) {
                if (!sky) return NO_SURFACE;
                LevelChunk column = chunk(x, z);
                if (column != null) return column.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1;
                return memory == null ? UNKNOWN : memory.height(x, z);
            }

            @Override
            public int coarseBlocks() {
                return memory == null ? 1 : memory.cellBlocks();
            }

            @Nullable
            private LevelChunk chunk(int x, int z) {
                long key = ChunkPos.asLong(x >> 4, z >> 4);
                if (key != lastChunk) {
                    lastChunk = key;
                    chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                }
                return chunk;
            }
        };
    }
}
