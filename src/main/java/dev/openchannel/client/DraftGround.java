package dev.openchannel.client;

import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.GroundSheet;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.TerrainMemory;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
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

    private record Held(GroundSheet sheet, long millis) {}

    private final Map<GroundSheet.Key, Held> held = new HashMap<>();
    private final Map<GroundSheet.Key, Long> asked = new HashMap<>();
    private final Set<GroundSheet.Key> wanted = new LinkedHashSet<>();
    private int fineRevision;
    private int revision;

    void receive(GroundSheet sheet) {
        Held had = held.put(sheet.key(), new Held(sheet, Util.getMillis()));
        asked.remove(sheet.key());
        if (had != null && java.util.Arrays.equals(had.sheet().heights(), sheet.heights())) return;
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
