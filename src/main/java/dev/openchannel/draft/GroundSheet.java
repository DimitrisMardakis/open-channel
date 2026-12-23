package dev.openchannel.draft;

import dev.openchannel.signal.TerrainMemory;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record GroundSheet(Key key, short[] heights) {
    public static final int CELLS = 64;
    public static final int COARSEST = 4;
    public static final int FINEST_CELL_BLOCKS = TerrainMemory.TILE_BLOCKS / CELLS;

    public record Key(int scale, int x, int z) {
        public static final StreamCodec<ByteBuf, Key> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Key::scale,
                ByteBufCodecs.INT, Key::x,
                ByteBufCodecs.INT, Key::z,
                Key::new);

        public Key {
            scale = Math.clamp(scale, 0, COARSEST);
        }

        public static Key at(int scale, int blockX, int blockZ) {
            int blocks = TerrainMemory.TILE_BLOCKS << scale;
            return new Key(scale, Math.floorDiv(blockX, blocks), Math.floorDiv(blockZ, blocks));
        }

        public int tiles() {
            return 1 << scale;
        }

        public boolean inTheWorld() {
            int most = 30_000_000 / (TerrainMemory.TILE_BLOCKS << scale) + 1;
            return Math.abs((long) x) <= most && Math.abs((long) z) <= most;
        }
    }

    public static final StreamCodec<ByteBuf, GroundSheet> STREAM_CODEC = StreamCodec.of(GroundSheet::write,
            GroundSheet::read);

    public static int cellBlocks(int scale) {
        return FINEST_CELL_BLOCKS << scale;
    }

    public boolean blank() {
        return heights.length == 0;
    }

    public short at(int blockX, int blockZ) {
        if (blank()) return TerrainMemory.UNEXPLORED;
        int cell = cellBlocks(key.scale());
        return heights[Math.floorMod(Math.floorDiv(blockX, cell), CELLS) * CELLS
                + Math.floorMod(Math.floorDiv(blockZ, cell), CELLS)];
    }

    private static void write(ByteBuf buffer, GroundSheet sheet) {
        Key.STREAM_CODEC.encode(buffer, sheet.key);
        boolean full = sheet.heights.length == CELLS * CELLS;
        buffer.writeBoolean(full);
        if (full) for (short height : sheet.heights) buffer.writeShort(height);
    }

    private static GroundSheet read(ByteBuf buffer) {
        Key key = Key.STREAM_CODEC.decode(buffer);
        short[] heights = new short[buffer.readBoolean() ? CELLS * CELLS : 0];
        for (int i = 0; i < heights.length; i++) heights[i] = buffer.readShort();
        return new GroundSheet(key, heights);
    }
}
