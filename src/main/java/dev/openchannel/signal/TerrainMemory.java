package dev.openchannel.signal;

import dev.openchannel.OpenChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class TerrainMemory {
    public static final int TILE_CHUNKS = 32;
    public static final int TILE_BLOCKS = TILE_CHUNKS * 16;
    public static final short UNEXPLORED = Short.MIN_VALUE;
    private static final int FORMAT = 3;
    private static final short NO_HEIGHT = Short.MIN_VALUE;
    private static final int MAX_RESIDENT_TILES = 1024;
    private static final int MAX_PENDING = 256;
    private static final int MAX_PENDING_CELLS = 1024;

    private static final class Tile {
        final short[] height;
        final long[] remembered;
        volatile boolean dirty;
        volatile long used;

        Tile(int cells) {
            height = new short[cells];
            java.util.Arrays.fill(height, NO_HEIGHT);
            remembered = new long[(cells + 63) / 64];
        }

        boolean isRemembered(int index) {
            return (remembered[index >> 6] & (1L << (index & 63))) != 0;
        }

        void markRemembered(int index) {
            remembered[index >> 6] |= 1L << (index & 63);
        }
    }

    private static final ExecutorService WORKERS = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Open Channel terrain");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private final Path folder;
    private final long worldKey;
    private final int cellBlocks;
    private final int cellShift;
    private final int cellsPerSide;
    private final boolean estimate;
    @Nullable
    private final ChunkGenerator generator;
    @Nullable
    private final RandomState randomState;
    private final LevelHeightAccessor heights;
    private final Map<Long, Tile> tiles = new ConcurrentHashMap<>();
    private final Map<Long, Boolean> pending = new ConcurrentHashMap<>();
    private final Set<Long> pendingCells = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean estimating = new AtomicBoolean();
    private final AtomicInteger queued = new AtomicInteger();
    private volatile boolean closed;
    private volatile boolean generatorWorks;

    private TerrainMemory(Path folder, long worldKey, int cellBlocks, boolean estimate,
                          @Nullable ChunkGenerator generator, @Nullable RandomState randomState,
                          LevelHeightAccessor heights) {
        this.folder = folder;
        this.worldKey = worldKey;
        this.cellBlocks = cellBlocks;
        this.cellShift = Integer.numberOfTrailingZeros(cellBlocks);
        this.cellsPerSide = TILE_BLOCKS >> cellShift;
        this.estimate = estimate;
        this.generator = generator;
        this.randomState = randomState;
        this.heights = heights;
        this.generatorWorks = estimate && generator != null && randomState != null;
    }

    public static TerrainMemory of(ServerLevel level, int cellBlocks, boolean estimate) {
        int size = Math.clamp(Integer.highestOneBit(Math.max(1, cellBlocks)), 1, 16);
        ResourceLocation id = level.dimension().location();
        Path folder = level.getServer().getWorldPath(LevelResource.ROOT)
                .resolve("data").resolve("openchannel").resolve("terrain")
                .resolve(id.getNamespace() + "_" + id.getPath().replace('/', '_'));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        long worldKey = level.getSeed() * 31 + generator.getClass().getName().hashCode();
        return new TerrainMemory(folder, worldKey, size, estimate, generator,
                level.getChunkSource().randomState(), level);
    }

    public int cellBlocks() {
        return cellBlocks;
    }

    public int height(int x, int z) {
        Tile tile = tiles.get(tileKey(x, z));
        if (tile == null) {
            request(tileKey(x, z));
            return BlockSource.UNKNOWN;
        }
        tile.used = System.nanoTime();
        short height = tile.height[cellIndex(x, z)];
        if (height == NO_HEIGHT) {
            requestCell(Math.floorDiv(x, cellBlocks) * cellBlocks, Math.floorDiv(z, cellBlocks) * cellBlocks);
            return BlockSource.UNKNOWN;
        }
        return height;
    }

    public void remember(ChunkAccess chunk) {
        if (closed) return;
        ChunkPos pos = chunk.getPos();
        int baseX = pos.getMinBlockX(), baseZ = pos.getMinBlockZ();
        int perChunk = 16 >> cellShift;
        short[] cells = new short[perChunk * perChunk];
        for (int cx = 0; cx < perChunk; cx++) {
            for (int cz = 0; cz < perChunk; cz++) {
                int top = Integer.MIN_VALUE;
                for (int ox = 0; ox < cellBlocks; ox++) {
                    for (int oz = 0; oz < cellBlocks; oz++) {
                        int x = baseX + (cx << cellShift) + ox, z = baseZ + (cz << cellShift) + oz;
                        if (chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1 > top) {
                            top = Math.max(top, groundOf(chunk, x, z));
                        }
                    }
                }
                cells[cx * perChunk + cz] = (short) Math.clamp(top, Short.MIN_VALUE + 1, Short.MAX_VALUE);
            }
        }
        submit(() -> store(baseX, baseZ, perChunk, cells));
    }

    public static int groundOf(ChunkAccess chunk, int x, int z) {
        int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, top, z);
        if (top < chunk.getMinBuildHeight() || !chunk.getBlockState(at).is(BlockLoss.IGNORE)) return top + 1;
        while (--top >= chunk.getMinBuildHeight()) {
            BlockState state = chunk.getBlockState(at.setY(top));
            if (!state.is(BlockLoss.IGNORE) && Heightmap.Types.MOTION_BLOCKING.isOpaque().test(state)) break;
        }
        return top + 1;
    }

    public void survey(int firstTileX, int firstTileZ, int tilesAcross, int cellsAcross, Consumer<short[]> then) {
        submit(() -> then.accept(closed ? new short[0] : surveyed(firstTileX, firstTileZ, tilesAcross, cellsAcross)));
    }

    private short[] surveyed(int firstTileX, int firstTileZ, int tilesAcross, int cellsAcross) {
        int outBlocks = tilesAcross * TILE_BLOCKS / cellsAcross;
        int fill = Math.max(1, cellBlocks / outBlocks);
        boolean highest = tilesAcross == 1;
        int[] sum = new int[cellsAcross * cellsAcross], count = new int[sum.length];
        boolean any = false;
        for (int tx = 0; tx < tilesAcross; tx++) {
            for (int tz = 0; tz < tilesAcross; tz++) {
                long key = tileKey((firstTileX + tx) * TILE_BLOCKS, (firstTileZ + tz) * TILE_BLOCKS);
                Tile tile = tiles.get(key);
                if (tile == null) tile = read(key);
                if (tile == null) continue;
                for (int index = 0; index < tile.height.length; index++) {
                    if (!tile.isRemembered(index)) continue;
                    any = true;
                    int height = tile.height[index];
                    int outX = (tx * TILE_BLOCKS + index / cellsPerSide * cellBlocks) / outBlocks;
                    int outZ = (tz * TILE_BLOCKS + index % cellsPerSide * cellBlocks) / outBlocks;
                    for (int fx = 0; fx < fill; fx++) {
                        for (int fz = 0; fz < fill; fz++) {
                            int at = (outX + fx) * cellsAcross + outZ + fz;
                            sum[at] = !highest ? sum[at] + height : count[at] == 0 ? height : Math.max(sum[at], height);
                            count[at] = highest ? 1 : count[at] + 1;
                        }
                    }
                }
            }
        }
        if (!any) return new short[0];
        short[] out = new short[sum.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = count[i] == 0 ? UNEXPLORED : (short) Math.round((float) sum[i] / count[i]);
        }
        return out;
    }

    private void store(int baseX, int baseZ, int perChunk, short[] cells) {
        if (closed) return;
        long key = tileKey(baseX, baseZ);
        Tile tile = tiles.get(key);
        if (tile == null) {
            tile = read(key);
            if (tile == null) tile = new Tile(cellsPerSide * cellsPerSide);
            tiles.put(key, tile);
        }
        for (int cx = 0; cx < perChunk; cx++) {
            for (int cz = 0; cz < perChunk; cz++) {
                int index = cellIndex(baseX + (cx << cellShift), baseZ + (cz << cellShift));
                short value = cells[cx * perChunk + cz];
                if (!tile.isRemembered(index) || tile.height[index] != value) {
                    tile.height[index] = value;
                    tile.markRemembered(index);
                    tile.dirty = true;
                }
            }
        }
        tile.used = System.nanoTime();
    }

    public void flush() {
        if (closed) return;
        submit(() -> {
            saveDirty();
            evict();
        });
    }

    public void close() {
        if (closed) return;
        closed = true;
        try {
            WORKERS.submit(this::saveDirty).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            OpenChannel.LOGGER.warn("Open Channel could not save remembered terrain", e);
        }
        tiles.clear();
        pending.clear();
        pendingCells.clear();
    }

    public static void shutdown() {
        WORKERS.shutdown();
    }

    private void request(long key) {
        if (closed || pending.putIfAbsent(key, Boolean.TRUE) != null) return;
        if (queued.get() >= MAX_PENDING) {
            pending.remove(key);
            return;
        }
        queued.incrementAndGet();
        submit(() -> {
            try {
                fetch(key);
            } finally {
                queued.decrementAndGet();
                pending.remove(key);
            }
        });
    }

    private void submit(Runnable job) {
        try {
            WORKERS.execute(job);
        } catch (RuntimeException ignored) {
        }
    }

    private void fetch(long key) {
        if (closed || tiles.containsKey(key)) return;
        Tile tile = read(key);
        if (tile == null) tile = new Tile(cellsPerSide * cellsPerSide);
        tile.used = System.nanoTime();
        tiles.put(key, tile);
    }

    private void requestCell(int cellX, int cellZ) {
        if (closed || !generatorWorks || pendingCells.size() >= MAX_PENDING_CELLS) return;
        pendingCells.add(cellKey(cellX, cellZ));
        if (estimating.compareAndSet(false, true)) submit(this::estimateWaiting);
    }

    private void estimateWaiting() {
        try {
            for (Iterator<Long> waiting = pendingCells.iterator(); waiting.hasNext() && !closed; ) {
                long key = waiting.next();
                waiting.remove();
                estimate(cellX(key), cellZ(key));
            }
        } finally {
            estimating.set(false);
        }
    }

    private void estimate(int cellX, int cellZ) {
        Tile tile = tiles.get(tileKey(cellX, cellZ));
        if (tile == null) return;
        int index = cellIndex(cellX, cellZ);
        if (tile.height[index] != NO_HEIGHT) return;
        try {
            int top = generator.getBaseHeight(cellX + (cellBlocks >> 1), cellZ + (cellBlocks >> 1),
                    Heightmap.Types.WORLD_SURFACE_WG, heights, randomState);
            tile.height[index] = (short) Math.clamp(top, Short.MIN_VALUE + 1, Short.MAX_VALUE);
            tile.dirty = true;
        } catch (RuntimeException | LinkageError e) {
            generatorWorks = false;
            pendingCells.clear();
            OpenChannel.LOGGER.warn("Open Channel cannot estimate ungenerated terrain in this world; only visited "
                    + "chunks will be remembered", e);
        }
    }

    private void saveDirty() {
        for (Map.Entry<Long, Tile> entry : tiles.entrySet()) {
            Tile tile = entry.getValue();
            if (tile.dirty) {
                tile.dirty = false;
                write(entry.getKey(), tile);
            }
        }
    }

    private void evict() {
        if (tiles.size() <= MAX_RESIDENT_TILES) return;
        List<Map.Entry<Long, Tile>> oldest = new ArrayList<>(tiles.entrySet());
        oldest.sort(Comparator.comparingLong(entry -> entry.getValue().used));
        for (int i = 0; i < oldest.size() - MAX_RESIDENT_TILES * 3 / 4; i++) {
            Map.Entry<Long, Tile> entry = oldest.get(i);
            if (entry.getValue().dirty) write(entry.getKey(), entry.getValue());
            tiles.remove(entry.getKey());
        }
    }

    private Path fileOf(long key) {
        return folder.resolve(tileX(key) + "_" + tileZ(key) + ".bin");
    }

    @Nullable
    private Tile read(long key) {
        Path file = fileOf(key);
        if (!Files.isRegularFile(file)) return null;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(
                new BufferedInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != FORMAT || in.readByte() != cellBlocks || in.readLong() != worldKey) return null;
            Tile tile = new Tile(cellsPerSide * cellsPerSide);
            for (int i = 0; i < tile.height.length; i++) tile.height[i] = in.readShort();
            for (int i = 0; i < tile.remembered.length; i++) tile.remembered[i] = in.readLong();
            return tile;
        } catch (IOException | RuntimeException e) {
            OpenChannel.LOGGER.warn("Open Channel could not read remembered terrain from {}", file, e);
            return null;
        }
    }

    private void write(long key, Tile tile) {
        Path file = fileOf(key);
        try {
            Files.createDirectories(folder);
            Path temporary = folder.resolve(file.getFileName() + ".tmp");
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(temporary))))) {
                out.writeInt(FORMAT);
                out.writeByte(cellBlocks);
                out.writeLong(worldKey);
                for (short height : tile.height) out.writeShort(height);
                for (long word : tile.remembered) out.writeLong(word);
            }
            Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            OpenChannel.LOGGER.warn("Open Channel could not save remembered terrain to {}", file, e);
        }
    }

    private static long tileKey(int x, int z) {
        return (((long) Math.floorDiv(x, TILE_BLOCKS)) << 32) | (Math.floorDiv(z, TILE_BLOCKS) & 0xFFFF_FFFFL);
    }

    private static int tileX(long key) {
        return (int) (key >> 32);
    }

    private static int tileZ(long key) {
        return (int) key;
    }

    private static long cellKey(int cellX, int cellZ) {
        return (((long) cellX) << 32) | (cellZ & 0xFFFF_FFFFL);
    }

    private static int cellX(long key) {
        return (int) (key >> 32);
    }

    private static int cellZ(long key) {
        return (int) key;
    }

    private int cellIndex(int x, int z) {
        int cx = (Math.floorMod(x, TILE_BLOCKS)) >> cellShift;
        int cz = (Math.floorMod(z, TILE_BLOCKS)) >> cellShift;
        return cx * cellsPerSide + cz;
    }
}
