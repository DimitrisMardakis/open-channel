package dev.openchannel.client;

import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.GroundSheet;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.TerrainMemory;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class DraftGround implements BlockSource {
    private static final long ASK_AGAIN_MILLIS = 3_000;
    private static final long STALE_MILLIS = 30_000;
    private static final int BATCHES_PER_TICK = 2;
    private static final int MOST_AROUND = 6;

    private record Held(GroundSheet sheet, long millis) {}

    private final Map<GroundSheet.Key, Held> held = new HashMap<>();
    private final Map<GroundSheet.Key, Long> asked = new HashMap<>();
    private final Set<GroundSheet.Key> wanted = new LinkedHashSet<>();
    private int fineRevision;
    private int revision;

    void receive(GroundSheet sheet) {
        Held had = held.get(sheet.key());
        boolean same = had != null && java.util.Arrays.equals(had.sheet().heights(), sheet.heights());
        held.put(sheet.key(), new Held(same ? had.sheet() : sheet, Util.getMillis()));
        asked.remove(sheet.key());
        if (same) return;
        revision++;
        if (sheet.key().scale() == 0) fineRevision++;
    }

    int revision() {
        return revision;
    }

    int fineRevision() {
        return fineRevision;
    }

    @Nullable
    GroundSheet sheet(GroundSheet.Key key) {
        Held here = held.get(key);
        long now = Util.getMillis();
        if (here == null || now - here.millis() > STALE_MILLIS) {
            Long before = asked.get(key);
            if (before == null || now - before > ASK_AGAIN_MILLIS) wanted.add(key);
        }
        return here == null ? null : here.sheet();
    }

    record Around(int scale, int firstX, int firstZ, int across, int seaLevel, GroundSheet[] sheets) implements BlockSource {
        boolean complete() {
            for (int i = 0; i < sheets.length; i++) {
                if (sheets[i] == null && key(scale, firstX, firstZ, across, i).inTheWorld()) return false;
            }
            return true;
        }

        boolean sameAs(@Nullable Around other) {
            if (other == null || scale != other.scale || firstX != other.firstX || firstZ != other.firstZ
                    || across != other.across) return false;
            for (int i = 0; i < sheets.length; i++) if (sheets[i] != other.sheets[i]) return false;
            return true;
        }

        private static GroundSheet.Key key(int scale, int firstX, int firstZ, int across, int i) {
            return new GroundSheet.Key(scale, firstX + i % across, firstZ + i / across);
        }

        @Override
        public BlockState get(int x, int y, int z) {
            int height = surface(x, z);
            return height != UNKNOWN && height <= seaLevel && y < height ? Blocks.WATER.defaultBlockState() : null;
        }

        @Override
        public int surface(int x, int z) {
            int blocks = TerrainMemory.TILE_BLOCKS << scale;
            int i = Math.floorDiv(x, blocks) - firstX, j = Math.floorDiv(z, blocks) - firstZ;
            GroundSheet sheet = i < 0 || j < 0 || i >= across || j >= across ? null : sheets[j * across + i];
            short height = sheet == null ? TerrainMemory.UNEXPLORED : sheet.at(x, z);
            return height == TerrainMemory.UNEXPLORED ? UNKNOWN : height;
        }
    }

    Around around(double x, double z, double radius, int seaLevel) {
        int scale = 0;
        while (scale < GroundSheet.COARSEST && radius * 2 > (double) (TerrainMemory.TILE_BLOCKS << scale) * MOST_AROUND) {
            scale++;
        }
        int blocks = TerrainMemory.TILE_BLOCKS << scale;
        int firstX = (int) Math.floor((x - radius) / blocks), firstZ = (int) Math.floor((z - radius) / blocks);
        int across = Math.max((int) Math.floor((x + radius) / blocks) - firstX,
                (int) Math.floor((z + radius) / blocks) - firstZ) + 1;
        GroundSheet[] sheets = new GroundSheet[across * across];
        for (int i = 0; i < sheets.length; i++) sheets[i] = sheet(Around.key(scale, firstX, firstZ, across, i));
        return new Around(scale, firstX, firstZ, across, seaLevel, sheets);
    }

    boolean waiting() {
        if (!wanted.isEmpty()) return true;
        for (GroundSheet.Key key : asked.keySet()) if (!held.containsKey(key)) return true;
        return false;
    }

    void ask(BlockPos table) {
        for (int i = 0; i < BATCHES_PER_TICK && !wanted.isEmpty(); i++) {
            List<GroundSheet.Key> batch = new ArrayList<>();
            for (var each = wanted.iterator(); each.hasNext() && batch.size() < DraftPayloads.SHEETS_AT_ONCE; ) {
                GroundSheet.Key key = each.next();
                each.remove();
                batch.add(key);
                asked.put(key, Util.getMillis());
            }
            PacketDistributor.sendToServer(new DraftPayloads.Ask(table, batch));
        }
    }

    @Override
    public BlockState get(int x, int y, int z) {
        return null;
    }

    @Override
    public int surface(int x, int z) {
        GroundSheet sheet = sheet(GroundSheet.Key.at(0, x, z));
        if (sheet == null) return UNKNOWN;
        short height = sheet.at(x, z);
        return height == TerrainMemory.UNEXPLORED ? UNKNOWN : height;
    }
}
