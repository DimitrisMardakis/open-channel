package dev.openchannel.cable;

import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

final class CableSlack {
    private static final double LEVEL = 0.01;
    private static final double TOUCH = 0.004;
    private static final double SPARE = 0.03;
    private static final double LEAST_LIFT = 0.002;
    private static final double MOST_LIFT = 0.012;
    private static final double MOST_WANDER = 0.55;
    private static final double SHARE = 0.07;
    private static final double EASY = 0.45;
    private static final double LOOP_CHANCE = 0.3;
    private static final double LOOP_ROOM = 3.5;
    private static final double LOOP_HALF = 0.07;
    private static final int LOOP_STEPS = 36;
    private static final int LOOP_TRIES = 8;
    private static final double OFTEN = 1.5;
    private static final int TRIES = 3;
    private static final int MOST_TRIES = 10;
    private static final double GOOD = 2;
    private static final double TOUCHING = 100;

    private final CableSpace space;
    private final CableLay.End start;
    private final CableLay.End end;
    private final double half;
    private final CableCrowd crowd;
    private final boolean loops;
    private final Random random;
    private final double lift;
    private final double mess;

    private CableSlack(CableSpace space, CableLay.End start, CableLay.End end, double half, CableCrowd crowd,
                       boolean loops) {
        this.space = space;
        this.start = start;
        this.end = end;
        this.half = half;
        this.crowd = crowd;
        this.loops = loops;
        this.random = new Random(HashCommon.mix(seed(start) * 31 + seed(end)));
        this.lift = LEAST_LIFT + random.nextDouble() * (MOST_LIFT - LEAST_LIFT);
        this.mess = 0.45 + 0.55 * random.nextDouble();
    }

    private static long seed(CableLay.End end) {
        return end.at().hashCode() * 31L + end.way().hashCode();
    }

    static List<Vec3> unroll(CableSpace space, List<Vec3> way, CableLay.End start, CableLay.End end, double half,
                             CableCrowd crowd, boolean loops) {
        return new CableSlack(space, start, end, half, crowd, loops).unroll(way);
    }

    private List<Vec3> unroll(List<Vec3> way) {
        List<Vec3> rough = shorten(corners(dropped(way))), best = null;
        double least = Double.MAX_VALUE;
        for (int tries = 0; least > GOOD && tries < (least < TOUCHING ? TRIES : MOST_TRIES); tries++) {
            CableLay lay = new CableLay(space, crowd, rough, start, end, half, lift, 0, false, tries % 2 == 1);
            lay.settle(this::wander);
            List<Vec3> line = lay.points();
            if (loops && half < LOOP_HALF && random.nextDouble() < LOOP_CHANCE * mess) loop(line);
            double bad = crowd.touches(line, half) * TOUCHING + CableLay.bendRadius(half) / lay.tightest();
            if (bad >= least) continue;
            least = bad;
            best = line;
        }
        return best;
    }

    private List<Vec3> dropped(List<Vec3> way) {
        List<Vec3> out = new ArrayList<>(way);
        for (int i = 1; i < way.size() - 1; i++) {
            Vec3 at = way.get(i);
            double down = space.slide(Direction.Axis.Y, at.x, at.y, at.z, -CableSpace.CELL, half + lift, half - 0.003, 0);
            if (down > -CableSpace.CELL + 1.0e-6) out.set(i, at.add(0, down, 0));
        }
        return out;
    }

    private static List<Vec3> corners(List<Vec3> way) {
        List<Vec3> out = new ArrayList<>();
        out.add(way.getFirst());
        for (int i = 1; i < way.size() - 1; i++) {
            Vec3 in = way.get(i).subtract(out.getLast()), on = way.get(i + 1).subtract(way.get(i));
            if (in.cross(on).lengthSqr() > 1.0e-10 || in.dot(on) < 0 || in.length() > OFTEN) out.add(way.get(i));
        }
        out.add(way.getLast());
        return out;
    }

    private boolean lies(Vec3 at, double spare) {
        return space.clear(at, half - TOUCH) && !space.clear(at.add(0, -lift - 0.03, 0), half)
                && (spare == 0 || space.clear(at.add(0, spare, 0), half + spare - TOUCH));
    }

    private boolean lies(Vec3 from, Vec3 to) {
        int samples = Math.max(1, Mth.ceil(from.distanceTo(to) / 0.1));
        for (int i = 0; i <= samples; i++) if (!lies(from.lerp(to, i / (double) samples), SPARE)) return false;
        return true;
    }

    private List<Vec3> shorten(List<Vec3> corners) {
        List<Vec3> out = new ArrayList<>();
        out.add(corners.getFirst());
        int at = 0, last = corners.size() - 1;
        while (at < last) {
            int next = at + 1;
            if (at > 0) {
                int level = at;
                while (level + 1 < last && Math.abs(corners.get(level + 1).y - corners.get(at).y) < LEVEL) level++;
                for (int far = level; far > next; far--) {
                    if (!lies(corners.get(at), corners.get(far))) continue;
                    next = far;
                    break;
                }
            }
            out.add(corners.get(next));
            at = next;
        }
        return out;
    }

    private void wander(CableLay lay, double[] asideX, double[] asideZ) {
        int count = lay.count();
        List<Vec3> line = lay.points();
        double length = CableLay.length(line), radius = CableLay.bendRadius(half);
        double long_ = Mth.clamp(length * (0.6 + 0.4 * random.nextDouble()), 3.5 + 2 * radius, 11);
        double slow = 2 * Math.PI / long_, second = slow * (1.6 + 0.5 * random.nextDouble());
        double most = Math.min(Math.min(MOST_WANDER, length * SHARE), EASY / (radius * slow * slow)) * mess;
        double slowAt = random.nextDouble() * 2 * Math.PI, secondAt = random.nextDouble() * 2 * Math.PI;
        double[] wanted = new double[count + 1], room = new double[count + 1];
        Vec3[] across = new Vec3[count + 1];
        for (int i = 0; i <= count; i++) {
            double along = length * i / count, free = Mth.clamp(Math.min(along, length - along) / (1 + radius), 0, 1);
            free = free * free * (3 - 2 * free);
            wanted[i] = most * free * (0.8 * Math.sin(slow * along + slowAt) + 0.35 * Math.sin(second * along + secondAt));
            Vec3 way = line.get(Math.min(i + 1, count)).subtract(line.get(Math.max(i - 1, 0)));
            Vec3 side = new Vec3(-way.z, 0, way.x);
            across[i] = side.length() < 0.3 * way.length() ? Vec3.ZERO : side.normalize();
            room[i] = lies(line.get(i), 0) ? 1 : 0;
            Vec3 up = line.get(i).add(0, SPARE, 0);
            while (room[i] > 0 && !space.clear(up, up.add(across[i].scale(wanted[i] * room[i] * 1.3)), half + SPARE - TOUCH)) {
                room[i] = room[i] < 0.2 ? 0 : room[i] - 0.2;
            }
        }
        double[] eased = eased(room, Math.max(3, (int) Math.round(radius * count / length)));
        for (int i = 0; i <= count; i++) {
            asideX[i] = across[i].x * wanted[i] * eased[i];
            asideZ[i] = across[i].z * wanted[i] * eased[i];
        }
    }

    private static double[] eased(double[] room, int reach) {
        double[] least = new double[room.length], eased = new double[room.length];
        for (int i = 0; i < room.length; i++) {
            least[i] = Arrays.stream(room, Math.max(0, i - reach), Math.min(room.length, i + reach + 1)).min().orElse(0);
        }
        for (int i = 0; i < room.length; i++) {
            eased[i] = Arrays.stream(least, Math.max(0, i - reach), Math.min(room.length, i + reach + 1)).average().orElse(0);
        }
        return eased;
    }

    private void loop(List<Vec3> line) {
        double length = CableLay.length(line);
        if (length < LOOP_ROOM) return;
        double step = length / (line.size() - 1);
        for (int tries = 0; tries < LOOP_TRIES; tries++) {
            double radius = CableLay.bendRadius(half) * (1.35 + 0.35 * random.nextDouble());
            int wide = Math.max(2, (int) Math.round(radius / step));
            int spare = (int) Math.ceil(1.2 / step);
            if (line.size() <= wide + 2 * spare) return;
            int from = spare + random.nextInt(line.size() - wide - 2 * spare), to = from + wide;
            double side = random.nextBoolean() ? radius : -radius;
            Vec3 in = line.get(from).subtract(line.get(from - 1)).normalize();
            Vec3 on = line.get(to + 1).subtract(line.get(to)).normalize();
            Vec3 ahead = line.get(to).subtract(line.get(from)).normalize();
            if (Math.min(in.dot(ahead), on.dot(ahead)) < 0.985) continue;
            List<Vec3> loop = loop(line.get(from), line.get(to), radius, side);
            boolean fits = true;
            for (int i = 0; i < loop.size() && fits; i++) {
                Vec3 at = loop.get(i);
                fits = lies(new Vec3(at.x, line.get(from).y, at.z), SPARE) && space.clear(at, half - TOUCH);
            }
            if (!fits) continue;
            line.subList(from + 1, to).clear();
            line.addAll(from + 1, loop);
            return;
        }
    }

    private List<Vec3> loop(Vec3 from, Vec3 to, double radius, double side) {
        Vec3 way = to.subtract(from);
        Vec3 ahead = way.normalize(), aside = new Vec3(-ahead.z, 0, ahead.x);
        double crossing = 0.75;
        for (double u = 0.555; u < 1; u += 0.005) {
            if (way.length() * (u - 0.5) + radius * Math.sin(2 * Math.PI * u) >= 0) {
                crossing = u;
                break;
            }
        }
        double over = half * 2 + 0.01;
        List<Vec3> out = new ArrayList<>(LOOP_STEPS);
        for (int i = 1; i < LOOP_STEPS; i++) {
            double u = i / (double) LOOP_STEPS;
            double near = Mth.clamp(1.6 - Math.abs(u - crossing) / 0.09, 0, 1);
            out.add(from.add(way.scale(u)).add(ahead.scale(radius * Math.sin(2 * Math.PI * u)))
                    .add(aside.scale(side * (1 - Math.cos(2 * Math.PI * u))))
                    .add(0, over * near * near * (3 - 2 * near), 0));
        }
        return out;
    }
}
