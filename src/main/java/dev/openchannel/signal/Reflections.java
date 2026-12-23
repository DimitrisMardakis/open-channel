package dev.openchannel.signal;

import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

//multipathing and reflections 
public final class Reflections {
    private static final double MIN_DISTANCE = 1e-6;
    private static final double GROUND_AMPLITUDE = 0.35;
    private static final double WATER_AMPLITUDE = 0.75;
    private static final int MAX_DDA_CELLS = 512;
    private static final int MAX_PLANES = 24;
    private static final int MAX_SURFACE_SEARCH = 8;
    private static final int MAX_LEG_CHECK_SAMPLES = 48;
    private static final double MIN_T = 0.02;
    private static final double MAX_T = 0.98;
    private static final double CLEARANCE = 0.05;

    private Reflections() {}

    public static float effectiveLoss(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b,
                                      double frequencyMhz, double wavelengthBlocks, float directLossDb,
                                      PathLossCache.Settings settings, BuildingTrace.Budget budget) {
        if (!(wavelengthBlocks > 0.0) || !Double.isFinite(wavelengthBlocks)) return directLossDb;
        double directDistance = a.distanceTo(b);
        if (!(directDistance > MIN_DISTANCE)) return directLossDb;

        double directAmplitude = amplitude(directLossDb);
        double best = Math.max(0.0, directLossDb);

        if (settings.groundReflection()) {
            Candidate ground = ground(blocks, materials, a, b, directDistance, wavelengthBlocks, budget);
            // Two-ray ground
            if (ground != null) best = combine(directAmplitude, ground);
        }

        if (settings.buildingReflection() && directLossDb > 0.01f && best > 0.0 && !budget.exhausted()) {
            List<Plane> planes = new ArrayList<>(MAX_PLANES);
            collectNearbyPlanes(blocks, materials, a, b, budget, planes);
            collectPlanes(blocks, materials, a, b, budget, planes);
            for (Plane plane : planes) {
                if (budget.exhausted()) break;
                Candidate bounce = bounce(blocks, materials, a, b, directDistance, plane, frequencyMhz,
                        wavelengthBlocks, budget);
                if (bounce != null) best = Math.min(best, combine(directAmplitude, bounce));
            }
        }

        return (float) Math.max(0.0, best);
    }

    public static float groundLoss(BlockSource blocks, Vec3 a, Vec3 b, double wavelengthBlocks, float directLossDb,
                                   PathLossCache.Settings settings) {
        double directDistance = a.distanceTo(b);
        if (!settings.groundReflection() || !(wavelengthBlocks > 0.0) || !Double.isFinite(wavelengthBlocks)
                || !(directDistance > MIN_DISTANCE)) return directLossDb;
        Candidate ground = ground(blocks, null, a, b, directDistance, wavelengthBlocks,
                new BuildingTrace.Budget(Integer.MAX_VALUE));
        return ground == null ? directLossDb : (float) combine(amplitude(directLossDb), ground);
    }

    public static double leastLossDb(double directLossDb) {
        return Math.max(0.0, -20.0 * Math.log10(amplitude(directLossDb) + WATER_AMPLITUDE));
    }

    private record Candidate(double amplitude, double phaseRadians) {}

    private record Plane(int axis, int coordinate) {}

    private static double amplitude(double lossDb) {
        if (!Double.isFinite(lossDb)) return 0.0;
        return Math.pow(10.0, -Math.max(0.0, lossDb) / 20.0);
    }

    private static double combine(double directAmplitude, Candidate reflected) {
        double cos = Math.cos(reflected.phaseRadians());
        double sin = Math.sin(reflected.phaseRadians());
        double real = directAmplitude + reflected.amplitude() * cos;
        double imaginary = reflected.amplitude() * sin;
        double power = real * real + imaginary * imaginary;
        return power <= 1.0e-30 ? 3000.0 : Math.max(0.0, -10.0 * Math.log10(power));
    }

    private static Candidate ground(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, double directDistance,
                                    double wavelength, BuildingTrace.Budget budget) {
        double dx = b.x - a.x, dz = b.z - a.z;
        double horizontal = Math.hypot(dx, dz);
        if (horizontal < 1.0) return null;

        double midX = (a.x + b.x) * 0.5, midZ = (a.z + b.z) * 0.5;
        double height = surface(blocks, midX, midZ, budget);
        if (!Double.isFinite(height)) return null;

        double t = 0.5, x = midX, z = midZ;
        for (int iteration = 0; iteration < 4; iteration++) {
            double ha = a.y - height, hb = b.y - height;
            if (!(ha > CLEARANCE && hb > CLEARANCE)) return null;
            t = ha / (ha + hb);
            if (!(t > MIN_T && t < MAX_T)) return null;
            x = a.x + dx * t;
            z = a.z + dz * t;
            double atPoint = surface(blocks, x, z, budget);
            if (!Double.isFinite(atPoint)) return null;
            if (Math.abs(atPoint - height) < CLEARANCE) {
                height = atPoint;
                break;
            }
            height = atPoint;
        }

        double ha = a.y - height, hb = b.y - height;
        if (!(ha > CLEARANCE && hb > CLEARANCE)) return null;
        t = ha / (ha + hb);
        if (!(t > MIN_T && t < MAX_T)) return null;
        x = a.x + dx * t;
        z = a.z + dz * t;
        Vec3 point = new Vec3(x, height, z);

        if (!terrainClear(blocks, a, point, budget) || !terrainClear(blocks, point, b, budget)) return null;
        double reflectedDistance = a.distanceTo(point) + point.distanceTo(b);
        if (!(reflectedDistance > MIN_DISTANCE)) return null;

        BlockState surface = surfaceState(blocks, x, height, z);
        double reflectivity = isWater(surface) ? WATER_AMPLITUDE : GROUND_AMPLITUDE;
        double amplitude = reflectivity * directDistance / reflectedDistance;
        double phase = Math.PI + (2.0 * Math.PI) * (reflectedDistance - directDistance) / wavelength;
        return new Candidate(amplitude, phase);
    }

    private static double surface(BlockSource blocks, double x, double z, BuildingTrace.Budget budget) {
        budget.reads++;
        int height = blocks.surface(Mth.floor(x), Mth.floor(z));
        if (height == BlockSource.NO_SURFACE || height == BlockSource.UNKNOWN) return Double.NaN;
        return height;
    }

    private static BlockState surfaceState(BlockSource blocks, double x, double height, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        int by = Mth.floor(height - 1.0e-6);
        BlockState state = blocks.get(bx, by, bz);
        if (isWater(state)) return state;
        BlockState above = blocks.get(bx, by + 1, bz);
        return isWater(above) ? above : state;
    }

    private static boolean isWater(BlockState state) {
        return state != null && state.getFluidState().is(FluidTags.WATER);
    }

    private static boolean terrainClear(BlockSource blocks, Vec3 from, Vec3 to, BuildingTrace.Budget budget) {
        double horizontal = Math.hypot(to.x - from.x, to.z - from.z);
        int samples = Math.max(1, Math.min(MAX_LEG_CHECK_SAMPLES, (int) Math.ceil(horizontal)));
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        for (int i = 1; i < samples; i++) {
            double fraction = (double) i / samples;
            double x = from.x + dx * fraction;
            double y = from.y + dy * fraction;
            double z = from.z + dz * fraction;
            double ground = surface(blocks, x, z, budget);
            if (Double.isFinite(ground) && ground > y + CLEARANCE) return false;
        }
        return true;
    }

    private static void collectPlanes(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b,
                                      BuildingTrace.Budget budget, List<Plane> out) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
        int x = Mth.floor(a.x), y = Mth.floor(a.y), z = Mth.floor(a.z);
        int stepX = dx > 0.0 ? 1 : dx < 0.0 ? -1 : 0;
        int stepY = dy > 0.0 ? 1 : dy < 0.0 ? -1 : 0;
        int stepZ = dz > 0.0 ? 1 : dz < 0.0 ? -1 : 0;
        double deltaX = stepX != 0 ? Math.abs(1.0 / dx) : Double.POSITIVE_INFINITY;
        double deltaY = stepY != 0 ? Math.abs(1.0 / dy) : Double.POSITIVE_INFINITY;
        double deltaZ = stepZ != 0 ? Math.abs(1.0 / dz) : Double.POSITIVE_INFINITY;
        double nextX = stepX > 0 ? (x + 1 - a.x) / dx : stepX < 0 ? (a.x - x) / -dx : Double.POSITIVE_INFINITY;
        double nextY = stepY > 0 ? (y + 1 - a.y) / dy : stepY < 0 ? (a.y - y) / -dy : Double.POSITIVE_INFINITY;
        double nextZ = stepZ > 0 ? (z + 1 - a.z) / dz : stepZ < 0 ? (a.z - z) / -dz : Double.POSITIVE_INFINITY;

        double t = 0.0;
        for (int cells = 0; cells < MAX_DDA_CELLS && t < 1.0; cells++) {
            if (budget.exhausted() || out.size() >= MAX_PLANES) return;
            budget.reads++;
            BlockState state = blocks.get(x, y, z);
            if (state != null && materials.isSolid(state)) addSurfacePlanes(blocks, materials, x, y, z, budget, out);

            double next = Math.min(nextX, Math.min(nextY, nextZ));
            if (next >= 1.0) return;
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

    private static void collectNearbyPlanes(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b,
                                            BuildingTrace.Budget budget, List<Plane> out) {
        final int samples = 8;
        final int[] offsets = {4, 8};
        final int[] vertical = {0, -4, -8};
        int probes = 0;
        for (int sample = 1; sample <= samples && out.size() < MAX_PLANES; sample++) {
            double t = (double) sample / (samples + 1);
            double fx = a.x + (b.x - a.x) * t;
            double fy = a.y + (b.y - a.y) * t;
            double fz = a.z + (b.z - a.z) * t;
            int bx = Mth.floor(fx), by = Mth.floor(fy), bz = Mth.floor(fz);
            for (int offset : offsets) {
                for (int side = 0; side < 4; side++) {
                    int px = bx + (side == 0 ? offset : side == 1 ? -offset : 0);
                    int pz = bz + (side == 2 ? offset : side == 3 ? -offset : 0);
                    for (int dy : vertical) {
                        if (budget.exhausted() || ++probes > 256 || out.size() >= MAX_PLANES) return;
                        int py = by + dy;
                        budget.reads++;
                        BlockState state = blocks.get(px, py, pz);
                        if (state != null && materials.isSolid(state)) {
                            addSurfacePlanes(blocks, materials, px, py, pz, budget, out);
                        }
                    }
                }
            }
        }
    }

    private static void addSurfacePlanes(BlockSource blocks, BlockLoss materials, int x, int y, int z,
                                         BuildingTrace.Budget budget, List<Plane> out) {
        if (out.size() >= MAX_PLANES) return;
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                for (int step = 1; step <= MAX_SURFACE_SEARCH; step++) {
                    if (budget.exhausted()) return;
                    int px = x + (axis == 0 ? sign * step : 0);
                    int py = y + (axis == 1 ? sign * step : 0);
                    int pz = z + (axis == 2 ? sign * step : 0);
                    budget.reads++;
                    BlockState state = blocks.get(px, py, pz);
                    if (state == null) return;
                    if (!materials.isSolid(state)) {
                        int boundary = axis == 0 ? px : axis == 1 ? py : pz;
                        addPlane(axis, sign > 0 ? boundary : boundary + 1, out);
                        break;
                    }
                }
            }
        }
    }

    private static void addPlane(int axis, int coordinate, List<Plane> out) {
        Plane plane = new Plane(axis, coordinate);
        if (out.size() < MAX_PLANES && !out.contains(plane)) out.add(plane);
    }

    private static Candidate bounce(BlockSource blocks, BlockLoss materials, Vec3 a, Vec3 b, double directDistance,
                                    Plane bouncePlane, double frequencyMhz, double wavelength,
                                    BuildingTrace.Budget budget) {
        int axis = bouncePlane.axis();
        double planeCoordinate = bouncePlane.coordinate();
        double aSide = component(a, axis) - planeCoordinate;
        double bSide = component(b, axis) - planeCoordinate;
        if (!(aSide * bSide > 0.0)) return null;

        double ax = a.x, ay = a.y, az = a.z;
        if (axis == 0) ax = 2.0 * planeCoordinate - ax;
        else if (axis == 1) ay = 2.0 * planeCoordinate - ay;
        else az = 2.0 * planeCoordinate - az;

        double gridStart = axis == 0 ? ax : axis == 1 ? ay : az;
        double targetStart = axis == 0 ? b.x : axis == 1 ? b.y : b.z;
        double denominator = targetStart - gridStart;
        if (Math.abs(denominator) < 1.0e-9) return null;
        double t = (planeCoordinate - gridStart) / denominator;
        if (!(t > MIN_T && t < MAX_T)) return null;

        double px = ax + (b.x - ax) * t;
        double py = ay + (b.y - ay) * t;
        double pz = az + (b.z - az) * t;
        int cx = Mth.floor(px), cy = Mth.floor(py), cz = Mth.floor(pz);
        int coordinate = bouncePlane.coordinate();

        BlockState negative, positive;
        if (axis == 0) {
            negative = blocks.get(coordinate - 1, cy, cz);
            positive = blocks.get(coordinate, cy, cz);
        } else if (axis == 1) {
            negative = blocks.get(cx, coordinate - 1, cz);
            positive = blocks.get(cx, coordinate, cz);
        } else {
            negative = blocks.get(cx, cy, coordinate - 1);
            positive = blocks.get(cx, cy, coordinate);
        }
        budget.reads += 2;
        if (negative == null || positive == null) return null;
        boolean negativeSolid = materials.isSolid(negative);
        boolean positiveSolid = materials.isSolid(positive);
        if (negativeSolid == positiveSolid) return null;
        double airSide = negativeSolid ? 1.0 : -1.0;
        if (aSide * airSide <= 0.0 || bSide * airSide <= 0.0) return null;
        BlockState face = negativeSolid ? negative : positive;
        double reflectivity = materials.reflectionAmplitude(face, frequencyMhz);
        if (!(reflectivity > 0.0)) return null;

        Vec3 point = new Vec3(px, py, pz);
        if (!blocksClear(blocks, materials, a, point, budget)
                || !blocksClear(blocks, materials, point, b, budget)) return null;
        double reflectedDistance = a.distanceTo(point) + point.distanceTo(b);
        if (!(reflectedDistance > MIN_DISTANCE)) return null;
        double amplitude = reflectivity * directDistance / reflectedDistance;
        double phase = Math.PI + (2.0 * Math.PI) * (reflectedDistance - directDistance) / wavelength;
        return new Candidate(amplitude, phase);
    }

    private static double component(Vec3 point, int axis) {
        return axis == 0 ? point.x : axis == 1 ? point.y : point.z;
    }

    private static boolean blocksClear(BlockSource blocks, BlockLoss materials, Vec3 from, Vec3 to,
                                       BuildingTrace.Budget budget) {
        double length = from.distanceTo(to);
        if (length < MIN_DISTANCE) return true;
        int samples = Math.max(1, Math.min(MAX_LEG_CHECK_SAMPLES, (int) Math.ceil(length)));
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        for (int i = 1; i < samples; i++) {
            if (budget.exhausted()) return false;
            double fraction = (double) i / samples;
            double x = from.x + dx * fraction;
            double y = from.y + dy * fraction;
            double z = from.z + dz * fraction;
            budget.reads++;
            BlockState state = blocks.get(Mth.floor(x), Mth.floor(y), Mth.floor(z));
            if (state != null && materials.isSolid(state)) return false;
        }
        return true;
    }
}
