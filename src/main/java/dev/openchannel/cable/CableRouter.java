package dev.openchannel.cable;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class CableRouter {
    private static final Direction[] SIDES = Direction.values();
    private static final int ON_FLOOR = 10;
    private static final int BESIDE_A_WALL = 6;
    private static final int ON_WALL = 22;
    private static final int ROUND_AN_EDGE = 22;
    private static final int ON_CEILING = 28;
    private static final int IN_AIR = 34;
    private static final int TURN = 25;
    private static final int ON_A_CABLE = 35;
    private static final int MOST_COST = 0x7FFF;
    private static final int MOST_STEPS = 400_000;
    private static final int[] HURRIES = {1, 3};

    private final CableSpace space;
    private final Vec3i goal;
    private final Direction arriving;
    private final LongSet taken;
    private final int hurry;
    private final Int2IntOpenHashMap costs = new Int2IntOpenHashMap();
    private final Int2IntOpenHashMap cameFrom = new Int2IntOpenHashMap();
    private final LongHeapPriorityQueue open = new LongHeapPriorityQueue();

    private CableRouter(CableSpace space, Vec3i goal, Direction arriving, LongSet taken, int hurry) {
        this.space = space;
        this.goal = goal;
        this.arriving = arriving;
        this.taken = taken;
        this.hurry = hurry;
        costs.defaultReturnValue(Integer.MAX_VALUE);
        cameFrom.defaultReturnValue(-1);
    }

    @Nullable
    static List<Vec3i> route(CableSpace space, Vec3i start, Direction leaving, Vec3i goal, Direction arriving,
                             LongSet taken) {
        if (!usable(space, start) || !usable(space, goal)) return null;
        long states = (long) space.cellsX() * space.cellsY() * space.cellsZ() * SIDES.length;
        if (states > Integer.MAX_VALUE) return null;
        for (int hurry : HURRIES) {
            CableRouter router = new CableRouter(space, goal, arriving, taken, hurry);
            List<Vec3i> way = router.search(start, leaving);
            if (way != null || router.open.isEmpty()) return way;
        }
        return null;
    }

    private static boolean usable(CableSpace space, Vec3i cell) {
        return space.contains(cell.getX(), cell.getY(), cell.getZ())
                && !space.filled(cell.getX(), cell.getY(), cell.getZ());
    }

    @Nullable
    private List<Vec3i> search(Vec3i start, Direction leaving) {
        int first = state(start.getX(), start.getY(), start.getZ(), leaving);
        costs.put(first, 0);
        open.enqueue(entry(0, start.getX(), start.getY(), start.getZ(), first));
        int steps = 0;
        while (!open.isEmpty() && steps++ < MOST_STEPS) {
            long next = open.dequeueLong();
            int state = (int) next;
            int cost = 0xFFFF - (int) (next >>> 32 & 0xFFFF);
            if (cost > costs.get(state)) continue;
            int cell = state / SIDES.length;
            int z = cell % space.cellsZ();
            int y = cell / space.cellsZ() % space.cellsY();
            int x = cell / space.cellsZ() / space.cellsY();
            if (x == goal.getX() && y == goal.getY() && z == goal.getZ()) return trace(state);
            Direction heading = SIDES[state % SIDES.length];
            for (Direction side : SIDES) {
                if (side == heading.getOpposite()) continue;
                spread(state, cost + (side == heading ? 0 : TURN), side,
                        x + side.getStepX(), y + side.getStepY(), z + side.getStepZ());
            }
        }
        return null;
    }

    private void spread(int from, int cost, Direction side, int x, int y, int z) {
        if (!space.contains(x, y, z) || space.filled(x, y, z)) return;
        cost += stepCost(x, y, z);
        if (!taken.isEmpty() && taken.contains(CableCrowd.cell(x, y, z))) cost += ON_A_CABLE;
        if (x == goal.getX() && y == goal.getY() && z == goal.getZ() && side != arriving) cost += TURN;
        int state = state(x, y, z, side);
        if (cost >= costs.get(state) || cost + distance(x, y, z) > MOST_COST) return;
        costs.put(state, cost);
        cameFrom.put(state, from);
        open.enqueue(entry(cost, x, y, z, state));
    }

    private int stepCost(int x, int y, int z) {
        boolean wall = space.filled(x + 1, y, z) || space.filled(x - 1, y, z)
                || space.filled(x, y, z + 1) || space.filled(x, y, z - 1);
        if (space.filled(x, y - 1, z)) return wall ? ON_FLOOR + BESIDE_A_WALL : ON_FLOOR;
        if (wall) return ON_WALL;
        if (space.filled(x, y + 1, z)) return ON_CEILING;
        for (int a = -1; a <= 1; a += 2) {
            for (int b = -1; b <= 1; b += 2) {
                if (space.filled(x + a, y + b, z) || space.filled(x + a, y, z + b) || space.filled(x, y + a, z + b)) {
                    return ROUND_AN_EDGE;
                }
            }
        }
        return IN_AIR;
    }

    private int distance(int x, int y, int z) {
        return ON_FLOOR * (Math.abs(x - goal.getX()) + Math.abs(y - goal.getY()) + Math.abs(z - goal.getZ()));
    }

    private long entry(int cost, int x, int y, int z, int state) {
        return (long) Math.min(MOST_COST, cost + hurry * distance(x, y, z)) << 48 | (long) (0xFFFF - cost) << 32 | state;
    }

    private int state(int x, int y, int z, Direction heading) {
        return ((x * space.cellsY() + y) * space.cellsZ() + z) * SIDES.length + heading.ordinal();
    }

    private List<Vec3i> trace(int last) {
        List<Vec3i> cells = new ArrayList<>();
        for (int state = last; state >= 0; state = cameFrom.get(state)) {
            int cell = state / SIDES.length;
            cells.add(new Vec3i(cell / space.cellsZ() / space.cellsY(), cell / space.cellsZ() % space.cellsY(),
                    cell % space.cellsZ()));
        }
        Collections.reverse(cells);
        return cells;
    }
}
