package dev.openchannel.signal;

import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class BuildingTrace {
    public static final class Budget {
        private final int limit;
        int reads;

        public Budget(int limit) {
            this.limit = limit;
        }

        public boolean exhausted() {
            return reads >= limit;
        }

        public int reads() {
            return reads;
        }
    }

    public static final float MAX_LINE_DB = 40f;
    static final double FAN_RAMP_BLOCKS = 1.0;
    static final double[][] FAN = {
            {0, 0, 0.2},
            {0.4, 0, 0.1}, {-0.4, 0, 0.1}, {0, 0.4, 0.1}, {0, -0.4, 0.1},
            {1, 0, 0.1}, {-1, 0, 0.1}, {0, 1, 0.1}, {0, -1, 0.1},
    };
    private static final int MAX_CELLS = 1024;

    private BuildingTrace() {}

    public static float lossDb(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, double traceBlocks,
                               double fanBlocks, Budget budget) {
        return lossDb(blocks, materials, a, b, traceBlocks, fanBlocks, Float.POSITIVE_INFINITY, budget, 0.0);
    }

    public static float lossDb(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, double traceBlocks,
                               double fanBlocks, float capDb, Budget budget) {
        return lossDb(blocks, materials, a, b, traceBlocks, fanBlocks, capDb, budget, 0.0);
    }

    public static float lossDb(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, double traceBlocks,
                               double fanBlocks, float capDb, Budget budget, double frequencyMhz) {
        BlockLoss.Scales scales = materials.scales(frequencyMhz);
        double length = a.distanceTo(b);
        if (length < 1e-6 || traceBlocks <= 0) return 0f;
        Cells skip = new Cells(a, b);
        double fan = Math.min(Math.max(fanBlocks, 0), traceBlocks);
        if (length <= fan * 2) return wholeLink(blocks, materials, a, b, length, capDb, skip, budget, scales);

        double reach = length <= traceBlocks * 2 ? length / 2 : traceBlocks;
        float nearA = end(blocks, materials, a, b, length, reach, fan, capDb, skip, budget, scales);
        if (nearA >= capDb) return nearA;
        return nearA + end(blocks, materials, b, a, length, reach, fan, capDb - nearA, skip, budget, scales);
    }

    static float wholeLink(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, double length, float capDb,
                                   Cells skip, Budget budget, BlockLoss.Scales scales) {
        Vec3 dir = b.subtract(a).scale(1.0 / length);
        float straight = line(blocks, materials, a, b, dir, skip, capDb, budget, scales);
        if (straight == 0f || straight >= capDb || length <= FAN_RAMP_BLOCKS * 2) return straight;
        return fan(dir, straight, offset -> {
            Vec3 out = a.add(dir.scale(FAN_RAMP_BLOCKS)).add(offset);
            Vec3 back = b.subtract(dir.scale(FAN_RAMP_BLOCKS)).add(offset);
            float loss = line(blocks, materials, a, out, dir, skip, MAX_LINE_DB, budget, scales);
            if (loss < MAX_LINE_DB) loss += line(blocks, materials, out, back, dir, skip, MAX_LINE_DB - loss, budget, scales);
            if (loss < MAX_LINE_DB) loss += line(blocks, materials, back, b, dir, skip, MAX_LINE_DB - loss, budget, scales);
            return loss;
        });
    }

    static float end(BlockSource blocks, BlockLoss materials, Vec3 from, Vec3 to, double length, double reach,
                             double fanBlocks, float capDb, Cells skip, Budget budget, BlockLoss.Scales scales) {
        Vec3 dir = to.subtract(from).scale(1.0 / length);
        double fan = Math.min(fanBlocks, reach);

        float near = line(blocks, materials, from, from.add(dir.scale(fan)), dir, skip, capDb, budget, scales);
        if (near > 0f && near < capDb && fan > FAN_RAMP_BLOCKS) {
            float straight = near;
            near = fan(dir, straight, offset -> {
                Vec3 turn = from.add(dir.scale(FAN_RAMP_BLOCKS)).add(offset);
                float loss = line(blocks, materials, from, turn, dir, skip, MAX_LINE_DB, budget, scales);
                if (loss < MAX_LINE_DB) {
                    loss += line(blocks, materials, turn, turn.add(dir.scale(fan - FAN_RAMP_BLOCKS)), dir, skip,
                            MAX_LINE_DB - loss, budget, scales);
                }
                return loss;
            });
        }
        if (near >= capDb || fan >= reach) return near;
        return near + line(blocks, materials, from.add(dir.scale(fan)), from.add(dir.scale(reach)), dir, skip,
                capDb - near, budget, scales);
    }

    @FunctionalInterface
    private interface SideLine {
        float lossDb(Vec3 offset);
    }

    private static float fan(Vec3 dir, float straight, SideLine side) {
        Vec3 across = dir.cross(new Vec3(0, 1, 0));
        across = across.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : across.normalize();
        Vec3 upright = across.cross(dir).normalize();

        double strength = FAN[0][2] * strength(Math.min(straight, MAX_LINE_DB));
        boolean anyThrough = straight < MAX_LINE_DB;
        for (int i = 1; i < FAN.length; i++) {
            float loss = side.lossDb(across.scale(FAN[i][0]).add(upright.scale(FAN[i][1])));
            strength += FAN[i][2] * strength(Math.min(loss, MAX_LINE_DB));
            anyThrough |= loss < MAX_LINE_DB;
        }
        return anyThrough ? (float) (-10.0 * Math.log10(strength)) : straight;
    }

    private static double strength(float lossDb) {
        return Math.pow(10.0, -lossDb / 10.0);
    }

    record Cells(int ax, int ay, int az, int bx, int by, int bz) {
        Cells(Vec3 a, Vec3 b) {
            this(Mth.floor(a.x), Mth.floor(a.y), Mth.floor(a.z), Mth.floor(b.x), Mth.floor(b.y), Mth.floor(b.z));
        }

        boolean contains(int x, int y, int z) {
            return (x == ax && y == ay && z == az) || (x == bx && y == by && z == bz);
        }
    }

    static float line(BlockSource blocks, BlockLoss materials, Vec3 p, Vec3 q, Vec3 dir, Cells skip,
                              float capDb, Budget budget, BlockLoss.Scales scales) {
        double dx = q.x - p.x, dy = q.y - p.y, dz = q.z - p.z;
        double segment = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (segment < 1e-9) return 0f;
        double along = Math.abs(dx * dir.x + dy * dir.y + dz * dir.z);

        int x = Mth.floor(p.x), y = Mth.floor(p.y), z = Mth.floor(p.z);
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double deltaX = stepX != 0 ? Math.abs(1.0 / dx) : Double.POSITIVE_INFINITY;
        double deltaY = stepY != 0 ? Math.abs(1.0 / dy) : Double.POSITIVE_INFINITY;
        double deltaZ = stepZ != 0 ? Math.abs(1.0 / dz) : Double.POSITIVE_INFINITY;
        double nextX = stepX > 0 ? (x + 1 - p.x) / dx : stepX < 0 ? (p.x - x) / -dx : Double.POSITIVE_INFINITY;
        double nextY = stepY > 0 ? (y + 1 - p.y) / dy : stepY < 0 ? (p.y - y) / -dy : Double.POSITIVE_INFINITY;
        double nextZ = stepZ > 0 ? (z + 1 - p.z) / dz : stepZ < 0 ? (p.z - z) / -dz : Double.POSITIVE_INFINITY;

        float loss = 0f;
        double t = 0;
        for (int cells = 0; t < 1.0 && cells < MAX_CELLS && loss < capDb; cells++) {
            double next = Math.min(nextX, Math.min(nextY, nextZ));
            double exit = Math.min(next, 1.0);
            if (exit > t && !skip.contains(x, y, z)) {
                budget.reads++;
                BlockState state = blocks.get(x, y, z);
                if (state != null) loss += cellLoss(materials.profile(state), p, dx, dy, dz, x, y, z, t, exit, along, scales);
            }
            t = next;
            if (next == nextX) {
                x += stepX;
                nextX += deltaX;
            } else if (next == nextY) {
                y += stepY;
                nextY += deltaY;
            } else {
                z += stepZ;
                nextZ += deltaZ;
            }
        }
        return loss;
    }

    static float cellLoss(BlockLoss.Profile profile, Vec3 p, double dx, double dy, double dz,
                                  int x, int y, int z, double t0, double t1, double along,
                                  BlockLoss.Scales scales) {
        double distance = (t1 - t0) * along;
        float material = profile.materialDb() * scales.of(profile.materialKind());
        float fluid = profile.fluidDb() * scales.of(profile.fluidKind());
        if (profile.boxes() == null) return (float) (Math.max(material, fluid) * distance);
        float panel = 0f;
        for (AABB box : profile.boxes()) {
            double middle = crossingMiddle(box, p, dx, dy, dz, x, y, z);
            if (middle >= t0 && middle < t1) {
                panel = material;
                break;
            }
        }
        return Math.max(panel, (float) (fluid * distance));
    }

    static float cellLoss(BlockLoss.Profile profile, Vec3 p, double dx, double dy, double dz,
                          int x, int y, int z, double t0, double t1, double along) {
        return cellLoss(profile, p, dx, dy, dz, x, y, z, t0, t1, along, BlockLoss.Scales.NEUTRAL);
    }

    private static double crossingMiddle(AABB box, Vec3 p, double dx, double dy, double dz, int x, int y, int z) {
        double[] range = {Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY};
        if (!clip(range, p.x, dx, x + box.minX, x + box.maxX)) return Double.NaN;
        if (!clip(range, p.y, dy, y + box.minY, y + box.maxY)) return Double.NaN;
        if (!clip(range, p.z, dz, z + box.minZ, z + box.maxZ)) return Double.NaN;
        return (range[0] + range[1]) / 2;
    }

    private static boolean clip(double[] range, double origin, double direction, double min, double max) {
        if (direction == 0) return origin >= min && origin <= max;
        double tA = (min - origin) / direction, tB = (max - origin) / direction;
        range[0] = Math.max(range[0], Math.min(tA, tB));
        range[1] = Math.min(range[1], Math.max(tA, tB));
        return range[1] > range[0];
    }
}
