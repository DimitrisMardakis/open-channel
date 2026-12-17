package dev.openchannel.signal;

import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class WaysOut {
    private static final int SECTION = 16;
    private static final int RETRY_TICKS = 5;
    private static final int MAX_CELLS = 60_000;
    private static final int MAX_FIELDS = 256;
    private static final int MAX_MOUTHS = 4;

    private record Way(float lossDb, long exit) {}

    private record Node(long cell, float cost) {}

    private record Step(long cell, int deep) {}

    public record Stats(int fields, int built, int lookedUp, int cells, int withWay, float dearest) {}

    private static final class Field {
        final Map<Long, Float> crossing = new HashMap<>();
        final Map<Long, Integer> surfaces = new HashMap<>();
        final Set<Long> cave = new HashSet<>();
        final Set<Long> daylight = new HashSet<>();
        final ArrayDeque<Step> frontier = new ArrayDeque<>();
        float cappedOutAt = Float.POSITIVE_INFINITY;
        List<Map<Long, Way>> ways = List.of();
        boolean whole;
        boolean stale = true;
        float floodedTo;
        int reach;
        long bornTick;
        long usedTick;
    }

    private final Map<Long, Field> fields = new HashMap<>();
    private int built, lookedUp;

    public Escape at(BlockSource blocks, BlockLoss materials, Vec3 radio, Vec3 towards, Escape.Search search,
                     float capDb, BuildingTrace.Budget budget, long tick) {
        int x = Mth.floor(radio.x), y = Mth.floor(radio.y), z = Mth.floor(radio.z);
        if (search.off() || !underCover(blocks, x, y, z)) return Escape.open(radio);

        lookedUp++;
        Field field = fieldFor(x, y, z, search.holdTicks(), tick);
        long cell = key(x, y, z);
        explore(blocks, materials, field, search, capDb, budget, cell, x, y, z);
        if (capDb > field.floodedTo) field.stale = true;
        if (field.stale && !budget.exhausted()) flood(search, field, capDb, budget);

        Way way = best(field, search, cell, towards, capDb);
        if (way == null) return new Escape(radio, capDb, false);
        return new Escape(middleOf(way.exit()), way.lossDb(), true);
    }

    @Nullable
    private static Way best(Field field, Escape.Search search, long cell, Vec3 towards, float capDb) {
        Way best = null;
        double bestCost = Double.MAX_VALUE;
        float step = (float) Math.max(0.0, search.tunnelLossPerBlock()) + crossingOf(field, cell);
        for (Map<Long, Way> mouth : field.ways) {
            for (int side = 0; side <= 6; side++) {
                Way way = side == 6 ? mouth.get(cell) : mouth.get(beside(cell, side));
                if (way == null) continue;
                float lossDb = side == 6 ? way.lossDb() : way.lossDb() + step;
                if (lossDb >= capDb) continue;
                double cost = lossDb + 20 * Math.log10(Math.max(1, middleOf(way.exit()).distanceTo(towards)));
                if (cost < bestCost) {
                    bestCost = cost;
                    best = new Way(lossDb, way.exit());
                }
            }
        }
        return best;
    }

    private static float crossingOf(Field field, long cell) {
        Float crossing = field.crossing.get(cell);
        return crossing == null || crossing.isInfinite() ? 0f : crossing;
    }

    private static long beside(long cell, int side) {
        return key(cellX(cell) + (side == 0 ? 1 : side == 1 ? -1 : 0),
                cellY(cell) + (side == 2 ? 1 : side == 3 ? -1 : 0),
                cellZ(cell) + (side == 4 ? 1 : side == 5 ? -1 : 0));
    }

    public int mouthsAt(Vec3 radio) {
        Field field = fields.get(sectionKey(Mth.floor(radio.x), Mth.floor(radio.y), Mth.floor(radio.z)));
        return field == null ? 0 : field.ways.size();
    }

    public Stats stats() {
        int cells = 0, withWay = 0;
        float dearest = 0f;
        for (Field field : fields.values()) {
            cells += field.cave.size();
            Set<Long> reachable = new HashSet<>();
            for (Map<Long, Way> mouth : field.ways) {
                reachable.addAll(mouth.keySet());
                for (Way way : mouth.values()) dearest = Math.max(dearest, way.lossDb());
            }
            withWay += reachable.size();
        }
        return new Stats(fields.size(), built, lookedUp, cells, withWay, dearest);
    }

    public void clear() {
        fields.clear();
        built = 0;
        lookedUp = 0;
    }

    public void forget(int x, int y, int z) {
        fields.entrySet().removeIf(entry -> {
            long section = entry.getKey();
            int reach = entry.getValue().reach;
            return within(x, cellX(section), reach) && within(y, cellY(section), reach)
                    && within(z, cellZ(section), reach);
        });
    }

    private static boolean within(int at, int section, int reach) {
        int low = section * SECTION - reach;
        return at >= low && at < low + SECTION + 2 * reach;
    }

    private Field fieldFor(int x, int y, int z, int holdTicks, long tick) {
        long section = sectionKey(x, y, z);
        Field known = fields.get(section);
        long keep = known != null && known.whole ? holdTicks : RETRY_TICKS;
        if (known != null && tick - known.bornTick < keep) {
            known.usedTick = tick;
            return known;
        }
        if (fields.size() >= MAX_FIELDS) dropOldest();
        Field field = new Field();
        field.bornTick = tick;
        field.usedTick = tick;
        fields.put(section, field);
        built++;
        return field;
    }

    private void dropOldest() {
        long oldest = Long.MAX_VALUE, drop = 0;
        for (Map.Entry<Long, Field> entry : fields.entrySet()) {
            if (entry.getValue().usedTick < oldest) {
                oldest = entry.getValue().usedTick;
                drop = entry.getKey();
            }
        }
        fields.remove(drop);
    }

    private static void explore(BlockSource blocks, BlockLoss materials, Field field, Escape.Search search,
                                float capDb, BuildingTrace.Budget budget, long from, int x, int y, int z) {
        if (field.cave.add(from)) {
            field.frontier.add(new Step(from, 0));
            field.whole = false;
            field.stale = true;
        }
        if (capDb > field.cappedOutAt) field.whole = false;
        if (field.frontier.isEmpty()) return;

        float perBlock = (float) Math.max(0.0, search.tunnelLossPerBlock());
        int tooDeep = perBlock <= 0 ? Integer.MAX_VALUE : (int) Math.ceil(capDb / perBlock);
        int reach = (int) Math.max(1, search.blocks());
        field.reach = reach;
        int sectionX = Math.floorDiv(x, SECTION) * SECTION;
        int sectionY = Math.floorDiv(y, SECTION) * SECTION;
        int sectionZ = Math.floorDiv(z, SECTION) * SECTION;
        float openEnough = materials.materials().lightDb();
        int read = 0;

        while (!field.frontier.isEmpty() && read < search.reads() && !budget.exhausted()
                && field.cave.size() < MAX_CELLS) {
            Step step = field.frontier.poll();
            if (step.deep() >= tooDeep) {
                field.frontier.addFirst(step);
                field.cappedOutAt = capDb;
                break;
            }
            long cell = step.cell();
            int cx = cellX(cell), cy = cellY(cell), cz = cellZ(cell);
            for (int side = 0; side < 6; side++) {
                int nx = cx + (side == 0 ? 1 : side == 1 ? -1 : 0);
                int ny = cy + (side == 2 ? 1 : side == 3 ? -1 : 0);
                int nz = cz + (side == 4 ? 1 : side == 5 ? -1 : 0);
                if (nx < sectionX - reach || nx >= sectionX + SECTION + reach) continue;
                if (ny < sectionY - reach || ny >= sectionY + SECTION + reach) continue;
                if (nz < sectionZ - reach || nz >= sectionZ + SECTION + reach) continue;
                long at = key(nx, ny, nz);
                Float through = field.crossing.get(at);
                if (through == null) {
                    budget.reads++;
                    read++;
                    BlockState state = blocks.get(nx, ny, nz);
                    float loss = state == null ? Float.POSITIVE_INFINITY : materials.lossPerBlock(state);
                    through = loss > openEnough ? Float.POSITIVE_INFINITY : loss;
                    field.crossing.put(at, through);
                }
                if (through.isInfinite()) continue;
                if (field.cave.add(at)) {
                    field.stale = true;
                    if (!underCover(blocks, field, nx, ny, nz)) field.daylight.add(at);
                    else field.frontier.add(new Step(at, step.deep() + 1));
                }
            }
        }
        field.whole = field.frontier.isEmpty() || field.cave.size() >= MAX_CELLS || field.cappedOutAt <= capDb;
    }

    private static void flood(Escape.Search search, Field field, float capDb, BuildingTrace.Budget budget) {
        List<Map<Long, Way>> all = new ArrayList<>();
        boolean whole = true;
        for (List<Long> mouth : mouthsOf(field, budget)) {
            if (budget.exhausted()) {
                whole = false;
                break;
            }
            Map<Long, Way> ways = floodFrom(search, field, mouth, capDb, budget);
            if (!ways.isEmpty()) all.add(ways);
            whole &= !budget.exhausted();
        }
        field.ways = all;
        field.floodedTo = capDb;
        field.stale = !whole;
    }

    private static List<List<Long>> mouthsOf(Field field, BuildingTrace.Budget budget) {
        List<List<Long>> found = new ArrayList<>();
        Set<Long> grouped = new HashSet<>();
        for (long opening : field.daylight) {
            if (!grouped.add(opening)) continue;
            List<Long> mouth = new ArrayList<>();
            ArrayDeque<Long> spreading = new ArrayDeque<>();
            spreading.add(opening);
            while (!spreading.isEmpty()) {
                long at = spreading.poll();
                mouth.add(at);
                budget.reads++;
                for (int side = 0; side < 6; side++) {
                    long next = beside(at, side);
                    if (field.daylight.contains(next) && grouped.add(next)) spreading.add(next);
                }
            }
            found.add(mouth);
        }
        if (found.size() <= MAX_MOUTHS) return found;
        found.sort(Comparator.comparingInt((List<Long> mouth) -> mouth.size()).reversed());
        List<List<Long>> kept = new ArrayList<>(found.subList(0, MAX_MOUTHS - 1));
        List<Long> rest = new ArrayList<>();
        for (List<Long> mouth : found.subList(MAX_MOUTHS - 1, found.size())) rest.addAll(mouth);
        kept.add(rest);
        return kept;
    }

    private static Map<Long, Way> floodFrom(Escape.Search search, Field field, List<Long> mouth, float capDb,
                                            BuildingTrace.Budget budget) {
        float perBlock = (float) Math.max(0.0, search.tunnelLossPerBlock());
        Map<Long, Way> ways = new HashMap<>();
        PriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingDouble(Node::cost));
        for (long cell : mouth) {
            ways.put(cell, new Way(0f, cell));
            queue.add(new Node(cell, 0f));
        }
        while (!queue.isEmpty() && !budget.exhausted()) {
            Node node = queue.poll();
            budget.reads++;
            Way here = ways.get(node.cell());
            if (here == null || here.lossDb() < node.cost()) continue;
            Float leaving = field.crossing.get(node.cell());
            float cost = here.lossDb() + (leaving == null ? 0f : leaving) + perBlock;
            int cx = cellX(node.cell()), cy = cellY(node.cell()), cz = cellZ(node.cell());
            for (int side = 0; side < 6; side++) {
                int nx = cx + (side == 0 ? 1 : side == 1 ? -1 : 0);
                int ny = cy + (side == 2 ? 1 : side == 3 ? -1 : 0);
                int nz = cz + (side == 4 ? 1 : side == 5 ? -1 : 0);
                long at = key(nx, ny, nz);
                if (!field.cave.contains(at)) continue;
                Way best = ways.get(at);
                if (cost >= capDb) continue;
                if (best == null || cost < best.lossDb()) {
                    ways.put(at, new Way(cost, here.exit()));
                    queue.add(new Node(at, cost));
                }
            }
        }
        return ways;
    }

    private static boolean underCover(BlockSource blocks, int x, int y, int z) {
        return coveredBy(blocks.surface(x, z), y);
    }

    private static boolean underCover(BlockSource blocks, Field field, int x, int y, int z) {
        return coveredBy(field.surfaces.computeIfAbsent(column(x, z), at -> blocks.surface(x, z)), y);
    }

    private static boolean coveredBy(int surface, int y) {
        return surface != BlockSource.UNKNOWN && surface != BlockSource.NO_SURFACE && surface > y + 1;
    }

    private static Vec3 middleOf(long cell) {
        return new Vec3(cellX(cell) + 0.5, cellY(cell) + 0.5, cellZ(cell) + 0.5);
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (z & 0x3FFFFF) << 20) | (y & 0xFFFFF);
    }

    private static int cellX(long cell) {
        return (int) (cell >> 42);
    }

    private static int cellZ(long cell) {
        return (int) (cell >> 20 & 0x3FFFFF) << 10 >> 10;
    }

    private static int cellY(long cell) {
        return (int) (cell & 0xFFFFF) << 12 >> 12;
    }

    private static long column(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    private static long sectionKey(int x, int y, int z) {
        return key(Math.floorDiv(x, SECTION), Math.floorDiv(y, SECTION), Math.floorDiv(z, SECTION));
    }
}
