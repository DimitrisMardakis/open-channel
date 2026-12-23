package dev.openchannel.cable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

public final class CableSpace {
    public static final int CELLS = 4;
    public static final double CELL = 1.0 / CELLS;
    private static final int MARGIN = 4;
    private static final double SLACK = 0.01;
    private static final AABB WHOLE = new AABB(0, 0, 0, 1, 1, 1);

    private final int minX;
    private final int minY;
    private final int minZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final List<AABB>[] boxes;
    private final long[] filled;
    private final VoxelShape[] shapes;
    private final long fingerprint;

    private CableSpace(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, VoxelShape[] shapes,
                       long fingerprint) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.shapes = shapes;
        this.fingerprint = fingerprint;
        @SuppressWarnings("unchecked")
        List<AABB>[] empty = new List[shapes.length];
        this.boxes = empty;
        this.filled = new long[shapes.length];
    }

    public static CableSpace around(BlockGetter level, Vec3 a, Vec3 b) {
        return around(level, List.of(a, b));
    }

    public static CableSpace around(BlockGetter level, List<Vec3> stops) {
        AABB all = AABB.ofSize(stops.getFirst(), 0, 0, 0);
        for (Vec3 stop : stops) all = all.minmax(AABB.ofSize(stop, 0, 0, 0));
        int minX = Mth.floor(all.minX) - MARGIN, maxX = Mth.floor(all.maxX) + MARGIN;
        int minY = Mth.floor(all.minY) - MARGIN, maxY = Mth.floor(all.maxY) + MARGIN;
        int minZ = Mth.floor(all.minZ) - MARGIN, maxZ = Mth.floor(all.maxZ) + MARGIN;
        int sizeX = maxX - minX + 1, sizeY = maxY - minY + 1, sizeZ = maxZ - minZ + 1;
        VoxelShape[] shapes = new VoxelShape[sizeX * sizeY * sizeZ];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        long fingerprint = 1;
        int index = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockState state = level.getBlockState(at.set(x, y, z));
                    VoxelShape shape = state.isAir() || state.getCollisionShape(level, at).isEmpty()
                            ? Shapes.empty() : state.getShape(level, at);
                    shapes[index++] = shape;
                    fingerprint = fingerprint * 31 + (shape.isEmpty() ? 0 : System.identityHashCode(shape));
                }
            }
        }
        return new CableSpace(minX, minY, minZ, sizeX, sizeY, sizeZ, shapes, fingerprint);
    }

    public long fingerprint() {
        return fingerprint;
    }

    public BlockPos lowest() {
        return new BlockPos(minX, minY, minZ);
    }

    public BlockPos highest() {
        return new BlockPos(minX + sizeX - 1, minY + sizeY - 1, minZ + sizeZ - 1);
    }

    int cellsX() {
        return sizeX * CELLS;
    }

    int cellsY() {
        return sizeY * CELLS;
    }

    int cellsZ() {
        return sizeZ * CELLS;
    }

    int cellX(double x) {
        return Mth.floor((x - minX) * CELLS);
    }

    int cellY(double y) {
        return Mth.floor((y - minY) * CELLS);
    }

    int cellZ(double z) {
        return Mth.floor((z - minZ) * CELLS);
    }

    double center(Direction.Axis axis, int cell) {
        return axis.choose(minX, minY, minZ) + (cell + 0.5) * CELL;
    }

    boolean contains(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < cellsX() && y < cellsY() && z < cellsZ();
    }

    boolean filled(int x, int y, int z) {
        if (!contains(x, y, z)) return false;
        int block = index(x / CELLS, y / CELLS, z / CELLS);
        List<AABB> here = boxesAt(block);
        if (here.isEmpty()) return false;
        return (filled[block] & bit(x % CELLS, y % CELLS, z % CELLS)) != 0;
    }

    double gap(int x, int y, int z, Direction toward) {
        int nextX = x + toward.getStepX(), nextY = y + toward.getStepY(), nextZ = z + toward.getStepZ();
        if (!filled(nextX, nextY, nextZ)) return 0;
        AABB cell = cellBox(nextX % CELLS, nextY % CELLS, nextZ % CELLS);
        double gap = CELL;
        for (AABB box : boxesAt(index(nextX / CELLS, nextY / CELLS, nextZ / CELLS))) {
            if (!overlaps(box, cell)) continue;
            Direction.Axis axis = toward.getAxis();
            double here = toward.getAxisDirection() == Direction.AxisDirection.POSITIVE
                    ? box.min(axis) - cell.min(axis) : cell.max(axis) - box.max(axis);
            gap = Math.min(gap, Math.max(0, here));
        }
        return gap;
    }

    public boolean clear(Vec3 center, double half) {
        AABB cable = AABB.ofSize(center, half * 2, half * 2, half * 2);
        for (int x = Mth.floor(cable.minX); x <= Mth.floor(cable.maxX); x++) {
            for (int y = Mth.floor(cable.minY); y <= Mth.floor(cable.maxY); y++) {
                for (int z = Mth.floor(cable.minZ); z <= Mth.floor(cable.maxZ); z++) {
                    int blockX = x - minX, blockY = y - minY, blockZ = z - minZ;
                    if (!contains(blockX * CELLS, blockY * CELLS, blockZ * CELLS)) continue;
                    for (AABB box : boxesAt(index(blockX, blockY, blockZ))) {
                        if (box.move(x, y, z).intersects(cable)) return false;
                    }
                }
            }
        }
        return true;
    }

    public boolean clear(Vec3 from, Vec3 to, double half) {
        int samples = Math.max(1, Mth.ceil(from.distanceTo(to) / 0.1));
        for (int i = 0; i <= samples; i++) {
            if (!clear(from.lerp(to, i / (double) samples), half)) return false;
        }
        return true;
    }

    private int index(int x, int y, int z) {
        return (x * sizeY + y) * sizeZ + z;
    }

    private List<AABB> boxesAt(int block) {
        List<AABB> here = boxes[block];
        if (here != null) return here;
        VoxelShape shape = shapes[block];
        if (shape.isEmpty()) {
            here = List.of();
        } else if (shape == Shapes.block()) {
            here = List.of(WHOLE);
            filled[block] = -1L;
        } else {
            here = shape.toAabbs();
            filled[block] = cellsIn(here);
        }
        boxes[block] = here;
        return here;
    }

    private static long cellsIn(List<AABB> here) {
        long cells = 0;
        for (int x = 0; x < CELLS; x++) {
            for (int y = 0; y < CELLS; y++) {
                for (int z = 0; z < CELLS; z++) {
                    AABB cell = cellBox(x, y, z);
                    for (AABB box : here) {
                        if (overlaps(box, cell)) cells |= bit(x, y, z);
                    }
                }
            }
        }
        return cells;
    }

    private static boolean overlaps(AABB box, AABB cell) {
        return box.minX < cell.maxX - SLACK && box.maxX > cell.minX + SLACK
                && box.minY < cell.maxY - SLACK && box.maxY > cell.minY + SLACK
                && box.minZ < cell.maxZ - SLACK && box.maxZ > cell.minZ + SLACK;
    }

    private static AABB cellBox(int x, int y, int z) {
        return new AABB(x * CELL, y * CELL, z * CELL, (x + 1) * CELL, (y + 1) * CELL, (z + 1) * CELL);
    }

    private static long bit(int x, int y, int z) {
        return 1L << ((x * CELLS + y) * CELLS + z);
    }
}
