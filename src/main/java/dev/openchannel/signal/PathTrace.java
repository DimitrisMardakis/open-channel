package dev.openchannel.signal;

import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class PathTrace {
    private final BlockSource blocks;
    private final BlockLoss materials;
    private final Vec3 a, b, dir;
    private final double length;
    private final BuildingTrace.Cells skip;
    private final BuildingTrace.Budget budget;
    private final List<TerrainProfile.Obstacle> obstacles;
    private final TerrainProfile ground;
    private final int buckets;
    private final float[] capOf;
    private final BlockLoss.Scales scales;

    private PathTrace(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, double length, float capDb,
                      TerrainProfile ground, BuildingTrace.Budget budget, double frequencyMhz) {
        this.blocks = blocks;
        this.materials = materials;
        this.scales = materials.scales(frequencyMhz);
        this.a = a;
        this.b = b;
        this.length = length;
        this.dir = b.subtract(a).scale(1.0 / length);
        this.skip = new BuildingTrace.Cells(a, b);
        this.budget = budget;
        this.ground = ground;
        this.obstacles = ground.obstacles();
        this.buckets = obstacles.size() + 1;
        this.capOf = new float[buckets];
        capOf[0] = BuildingTrace.MAX_LINE_DB;
        for (int i = 1; i < buckets; i++) {
            TerrainProfile.Obstacle obstacle = obstacles.get(i - 1);
            capOf[i] = obstacle.near() ? Math.min(obstacle.overDb(), capDb) : 0f;
        }
    }

    public static float lossDb(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, PathLossCache.Settings settings,
                               float capDb, BuildingTrace.Budget budget, @Nullable Escape escapeA,
                               @Nullable Escape escapeB) {
        return lossDb(blocks, materials, a, b, settings, capDb, budget, escapeA, escapeB, 0.0,
                settings.wavelengthBlocks());
    }

    public static float lossDb(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, PathLossCache.Settings settings,
                               float capDb, BuildingTrace.Budget budget, @Nullable Escape escapeA,
                               @Nullable Escape escapeB, double frequencyMhz, double wavelengthBlocks) {
        double floor = settings.scatterFloorDb();
        float raw = rawCap(capDb, floor);
        Escape first = escapeA != null ? escapeA
                : Escape.from(blocks, materials, a, b, settings.escape(), capDb, budget);
        Escape second = escapeB != null ? escapeB
                : Escape.from(blocks, materials, b, a, settings.escape(), capDb, budget);
        boolean bothInTheOpen = !first.moved() && !second.moved();

        float straight = between(blocks, materials, a, b, settings, bothInTheOpen ? raw : capDb, budget,
                frequencyMhz, wavelengthBlocks);
        float direct = bothInTheOpen ? scattered(straight, floor) : straight;
        if (bothInTheOpen || direct <= 0f) return direct;

        float openings = first.lossDb() + second.lossDb();
        if (openings >= direct) return direct;
        float between = between(blocks, materials, first.at(), second.at(), settings, raw, budget,
                frequencyMhz, wavelengthBlocks);
        return Math.min(direct, openings + scattered(between, floor));
    }

    public static float scattered(float lossDb, double floorDb) {
        if (floorDb <= 0 || lossDb <= 0) return lossDb;
        return (float) (floorDb * -Math.expm1(-lossDb / floorDb));
    }

    private static float rawCap(float capDb, double floorDb) {
        return floorDb <= 0 ? capDb : (float) Math.max(capDb, floorDb * 2);
    }

    public static float lossDb(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, PathLossCache.Settings settings,
                               float capDb, BuildingTrace.Budget budget) {
        return lossDb(blocks, materials, a, b, settings, capDb, budget, null, null, 0.0,
                settings.wavelengthBlocks());
    }

    private static float between(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b,
                                 PathLossCache.Settings settings, float capDb, BuildingTrace.Budget budget,
                                 double frequencyMhz, double wavelengthBlocks) {
        double length = a.distanceTo(b);
        double traceBlocks = settings.traceBlocks();
        double fanBlocks = settings.fanBlocks();
        if (length < 1e-6 || traceBlocks <= 0) return 0f;
        if (wavelengthBlocks <= 0) {
            return BuildingTrace.lossDb(blocks, materials, a, b, traceBlocks, fanBlocks, capDb, budget, frequencyMhz);
        }
        TerrainProfile ground = new TerrainProfile(blocks, a, b, wavelengthBlocks, traceBlocks,
                settings.coarseCellBlocks(), settings.farEdges(), settings.maxFarSamples(), budget,
                settings.worldRadiusBlocks());
        if (!ground.available()) {
            return BuildingTrace.lossDb(blocks, materials, a, b, traceBlocks, fanBlocks, capDb, budget, frequencyMhz);
        }
        if (ground.obstacles().isEmpty()) return 0f;
        return new PathTrace(blocks, materials, a, b, length, capDb, ground, budget, frequencyMhz)
                .trace(Math.min(traceBlocks, length / 2), fanBlocks);
    }

    private float trace(double reach, double fanBlocks) {
        double fan = Math.min(Math.max(fanBlocks, 0), reach);

        float[] straightFan = new float[buckets];
        float[] straightRest = new float[buckets];
        if (fan > BuildingTrace.FAN_RAMP_BLOCKS) {
            walk(a, a.add(dir.scale(fan)), straightFan, false);
            walk(b, b.subtract(dir.scale(fan)), straightFan, false);
        }
        if (fan < reach) {
            walk(a.add(dir.scale(fan)), a.add(dir.scale(reach)), straightRest, false);
            walk(b.subtract(dir.scale(fan)), b.subtract(dir.scale(reach)), straightRest, false);
        }

        boolean anyFanned = false;
        for (float loss : straightFan) anyFanned |= loss > 0f;
        float[] through = new float[buckets];
        if (anyFanned) {
            through = fanOut(fan, straightFan, straightRest);
        } else {
            for (int i = 0; i < buckets; i++) through[i] = straightFan[i] + straightRest[i];
        }

        float total = ground.farLossDb() + through[0];
        for (int i = 1; i < buckets; i++) {
            TerrainProfile.Obstacle obstacle = obstacles.get(i - 1);
            if (obstacle.near()) total += Math.min(through[i], obstacle.overDb());
        }
        return total;
    }

    private float[] fanOut(double fan, float[] straightFan, float[] straightRest) {
        Vec3 across = dir.cross(new Vec3(0, 1, 0));
        across = across.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : across.normalize();
        Vec3 upright = across.cross(dir).normalize();
        double ramp = BuildingTrace.FAN_RAMP_BLOCKS;

        double[] strength = new double[buckets];
        boolean[] anyThrough = new boolean[buckets];
        for (int i = 0; i < buckets; i++) {
            strength[i] = BuildingTrace.FAN[0][2] * power(straightFan[i] + straightRest[i]);
            anyThrough[i] = straightFan[i] + straightRest[i] < BuildingTrace.MAX_LINE_DB;
        }

        for (int k = 1; k < BuildingTrace.FAN.length; k++) {
            Vec3 offset = across.scale(BuildingTrace.FAN[k][0]).add(upright.scale(BuildingTrace.FAN[k][1]));
            float[] side = new float[buckets];
            Vec3 outA = a.add(dir.scale(ramp)).add(offset), outB = b.subtract(dir.scale(ramp)).add(offset);
            walk(a, outA, side, true);
            walk(outA, a.add(dir.scale(fan)).add(offset), side, true);
            walk(b, outB, side, true);
            walk(outB, b.subtract(dir.scale(fan)).add(offset), side, true);
            for (int i = 0; i < buckets; i++) {
                float line = side[i] + straightRest[i];
                strength[i] += BuildingTrace.FAN[k][2] * power(line);
                anyThrough[i] |= line < BuildingTrace.MAX_LINE_DB;
            }
        }
        float[] through = new float[buckets];
        for (int i = 0; i < buckets; i++) {
            through[i] = anyThrough[i] ? (float) (-10.0 * Math.log10(strength[i]))
                    : straightFan[i] + straightRest[i];
        }
        return through;
    }

    private static double power(float lossDb) {
        return Math.pow(10.0, -Math.min(lossDb, BuildingTrace.MAX_LINE_DB) / 10.0);
    }

    private int bucketAt(double x, double z) {
        double at = ground.horizontalOf(x, z);
        int lo = 0, hi = obstacles.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            TerrainProfile.Obstacle obstacle = obstacles.get(mid);
            if (at < obstacle.from()) hi = mid - 1;
            else if (at >= obstacle.to()) lo = mid + 1;
            else return mid + 1;
        }
        return 0;
    }

    private void walk(Vec3 p, Vec3 q, float[] into, boolean sideLine) {
        double dx = q.x - p.x, dy = q.y - p.y, dz = q.z - p.z;
        double segment = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (segment < 1e-9) return;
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

        float lineTotal = 0f;
        double t = 0;
        int maxCells = (int) Math.min(1 << 12, segment * 3 + 8);
        for (int cells = 0; t < 1.0 && cells < maxCells; cells++) {
            double next = Math.min(nextX, Math.min(nextY, nextZ));
            double exit = Math.min(next, 1.0);
            if (exit > t && !skip.contains(x, y, z)) {
                double middle = (t + exit) / 2;
                int bucket = bucketAt(p.x + dx * middle, p.z + dz * middle);
                if ((sideLine || bucket > 0) && into[bucket] < (sideLine ? BuildingTrace.MAX_LINE_DB : capOf[bucket])) {
                    budget.reads++;
                    BlockState state = blocks.get(x, y, z);
                    if (state != null) {
                        float loss = BuildingTrace.cellLoss(materials.profile(state), p, dx, dy, dz, x, y, z, t, exit,
                                along, scales);
                        into[bucket] += loss;
                        lineTotal += loss;
                    }
                }
                if (sideLine && lineTotal >= BuildingTrace.MAX_LINE_DB) return;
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
    }
}
