package dev.openchannel.signal;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class TerrainProfile {
    public record Obstacle(double from, double to, float overDb, boolean near) {}

    private static final double GRAZING_DB = j(0);
    public static final double WORLD_RADIUS_BLOCKS = 10_000.0;
    public static final double CURVED_UP_TO_WAVELENGTH_BLOCKS = 100.0;
    public static final int UNKNOWN_GROUND_Y = 63;

    private final Vec3 a, b;
    private final double ux, uz;
    private final double horizontal;
    private final double stretch;
    private final double wavelength;
    private final double waveScale;
    private final double nearBlocks;
    private final int farEdges;
    private final boolean available;
    private final boolean coveredA, coveredB;
    private final double[] from, to, top;
    private final int count;

    TerrainProfile(BlockSource blocks, Vec3 a, Vec3 b, double wavelength, double nearBlocks, int coarseBlocks,
                   int farEdges, int maxFarSamples, BuildingTrace.Budget budget) {
        this(blocks, a, b, wavelength, nearBlocks, coarseBlocks, farEdges, maxFarSamples, budget, WORLD_RADIUS_BLOCKS);
    }

    TerrainProfile(BlockSource blocks, Vec3 a, Vec3 b, double wavelength, double nearBlocks, int coarseBlocks,
                   int farEdges, int maxFarSamples, BuildingTrace.Budget budget, double worldRadius) {
        this.a = a;
        this.b = b;
        double dx = b.x - a.x, dz = b.z - a.z;
        this.horizontal = Math.sqrt(dx * dx + dz * dz);
        this.ux = horizontal > 0 ? dx / horizontal : 0;
        this.uz = horizontal > 0 ? dz / horizontal : 0;
        this.stretch = horizontal > 0 ? a.distanceTo(b) / horizontal : 1;
        this.wavelength = wavelength;
        this.waveScale = wavelength > 0 ? Math.sqrt(2.0 / wavelength) : 0.0;
        this.nearBlocks = nearBlocks;
        this.farEdges = Math.max(1, farEdges);

        boolean usable = horizontal >= 1 && wavelength > 0;
        double near = Math.min(nearBlocks, horizontal / 2);
        double far = Math.max(0, horizontal - near * 2);
        double step = Math.max(Math.max(1, coarseBlocks), Math.ceil(far / Math.max(1, maxFarSamples)));
        int capacity = usable ? (int) (near * 2 + Math.ceil(far / step) + 4) : 0;
        this.from = new double[capacity];
        this.to = new double[capacity];
        this.top = new double[capacity];

        boolean curved = wavelength <= CURVED_UP_TO_WAVELENGTH_BLOCKS && worldRadius > 0
                && Double.isFinite(worldRadius);
        int found = 0;
        boolean sky = usable;
        int ownAx = Mth.floor(a.x), ownAz = Mth.floor(a.z), ownBx = Mth.floor(b.x), ownBz = Mth.floor(b.z);
        double at = 0;
        while (at < horizontal - 1e-9 && found < capacity && sky) {
            boolean close = at < near || at >= horizontal - near;
            double width = Math.min(close ? 1 : step, horizontal - at);
            double middle = at + width / 2;
            int x = Mth.floor(a.x + ux * middle), z = Mth.floor(a.z + uz * middle);
            if ((x != ownAx || z != ownAz) && (x != ownBx || z != ownBz)) {
                int height = blocks.surface(x, z);
                budget.reads++;
                if (height == BlockSource.NO_SURFACE) {
                    sky = false;
                    break;
                }
                from[found] = at;
                to[found] = at + width;
                double lift = curved ? bulge(middle, horizontal, worldRadius) : 0.0;
                top[found] = height != BlockSource.UNKNOWN ? height + lift
                        : curved ? UNKNOWN_GROUND_Y + lift : Double.NaN;
                found++;
            }
            at += width;
        }
        this.count = found;
        this.available = sky;
        this.coveredA = sky && covered(blocks, a, budget);
        this.coveredB = sky && covered(blocks, b, budget);
    }

    public static double bulge(double along, double horizontal) {
        return bulge(along, horizontal, WORLD_RADIUS_BLOCKS);
    }

    public static double bulge(double along, double horizontal, double worldRadius) {
        double rest = Math.max(0.0, horizontal - along);
        return Math.max(0.0, along) * rest / (2.0 * worldRadius);
    }

    public boolean available() {
        return available;
    }

    double horizontalOf(double x, double z) {
        return (x - a.x) * ux + (z - a.z) * uz;
    }

    private List<Obstacle> obstacles;

    public List<Obstacle> obstacles() {
        if (obstacles == null) obstacles = findObstacles();
        return obstacles;
    }

    public float farLossDb() {
        List<Float> losses = new ArrayList<>();
        for (Obstacle obstacle : obstacles()) {
            if (!obstacle.near() && obstacle.overDb() > 0) losses.add(obstacle.overDb());
        }
        losses.sort(Comparator.reverseOrder());
        float total = 0;
        for (int i = 0; i < Math.min(farEdges, losses.size()); i++) total += losses.get(i);
        return Math.min(total, 1000f);
    }

    private List<Obstacle> findObstacles() {
        List<Obstacle> found = new ArrayList<>();
        if (!available) return found;
        int start = -1;
        for (int i = 0; i <= count; i++) {
            boolean blocking = i < count && !Double.isNaN(top[i])
                    && top[i] > Math.min(lineY(from[i]), lineY(to[i]));
            if (blocking && start < 0) start = i;
            if (!blocking && start >= 0) {
                boolean underA = start == 0 && coveredA, underB = i == count && coveredB;
                float over = underA || underB ? Float.POSITIVE_INFINITY : (float) over(start, i);
                boolean near = to[i - 1] <= nearBlocks || from[start] >= horizontal - nearBlocks;
                found.add(new Obstacle(from[start] - width(start) / 2 - 1, to[i - 1] + width(i - 1) / 2 + 1, over,
                        near));
                start = -1;
            }
        }
        return found;
    }

    private double width(int sample) {
        return to[sample] - from[sample];
    }

    private double lineY(double at) {
        return a.y + (b.y - a.y) * at / horizontal;
    }

    private double over(int lo, int hi) {
        double slopeA = Double.NEGATIVE_INFINITY, slopeB = Double.NEGATIVE_INFINITY;
        for (int i = lo; i < hi; i++) {
            if (Double.isNaN(top[i])) continue;
            double nearA = Math.max(from[i], 1e-3), nearB = Math.max(horizontal - to[i], 1e-3);
            slopeA = Math.max(slopeA, (top[i] - a.y) / nearA);
            slopeB = Math.max(slopeB, (top[i] - b.y) / nearB);
        }
        if (slopeA == Double.NEGATIVE_INFINITY || slopeA + slopeB <= 0) return 0;
        double at = Math.clamp((b.y - a.y + slopeB * horizontal) / (slopeA + slopeB), 1e-3, horizontal - 1e-3);
        double height = a.y + slopeA * at - lineY(at);
        if (height <= 0) return 0;
        return edgeLossDb(v(height / stretch, at * stretch, (horizontal - at) * stretch));
    }

    private double v(double height, double d1, double d2) {
        return height * waveScale * Math.sqrt((d1 + d2) / (d1 * d2));
    }

    public static double edgeLossDb(double v) {
        return v <= 0 ? 0 : j(v) - GRAZING_DB;
    }

    private static double j(double v) {
        if (v <= -0.78) return 0;
        double w = v - 0.1;
        return 6.9 + 20 * Math.log10(Math.sqrt(w * w + 1) + w);
    }

    private static boolean covered(BlockSource blocks, Vec3 radio, BuildingTrace.Budget budget) {
        budget.reads++;
        int height = blocks.surface(Mth.floor(radio.x), Mth.floor(radio.z));
        return height != BlockSource.UNKNOWN && height > Mth.floor(radio.y) + 1;
    }
}
