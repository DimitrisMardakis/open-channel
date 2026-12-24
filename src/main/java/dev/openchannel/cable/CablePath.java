package dev.openchannel.cable;

import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class CablePath {
    private static final double OFF_THE_GROUND = 0.06;
    private static final double THIN = 0.003;
    private static final double[] REACHES = {1, -0.35, -0.85};
    private static final double[] ONCE = {1};
    private static final int ARC_ROUNDS = 5;
    private static final double[] SLACKS = {1, 0.75, 1.25, 0.5, 1.5, 0.25};
    private static final double SEGMENT = 0.4;
    private static final int FEWEST_SEGMENTS = 6;
    private static final int MOST_SEGMENTS = 64;

    private CablePath() {}

    public static List<Vec3> build(CableSpace space, CableSocket start, CableSocket end, double half) {
        return build(space, CableRoute.direct(start, end), half, CableCrowd.NONE);
    }

    public static List<Vec3> build(CableSpace space, CableRoute route, double half, CableCrowd crowd) {
        List<Vec3> best = null;
        int least = Integer.MAX_VALUE;
        for (double reach : route.drums().isEmpty() ? ONCE : REACHES) {
            List<Vec3> path = build(space, route, half, crowd, reach);
            int touching = crowd.touches(path, half);
            if (touching >= least) continue;
            least = touching;
            best = path;
            if (touching == 0) break;
        }
        return CableLay.thinned(best, THIN);
    }

    private static List<Vec3> build(CableSpace space, CableRoute route, double half, CableCrowd crowd, double reach) {
        CableSocket start = route.start(), end = route.end();
        List<List<Vec3>> arcs = arcs(space, route, half, crowd, reach);
        List<Vec3> path = new ArrayList<>();
        path.add(start.at());
        for (int i = 0; i <= arcs.size(); i++) {
            Vec3 from = i == 0 ? start.at() : arcs.get(i - 1).getLast();
            Vec3 to = i == arcs.size() ? end.at() : arcs.get(i).getFirst();
            Vec3 fromWay = i == 0 ? null : outward(arcs.get(i - 1).reversed());
            Vec3 toWay = i == arcs.size() ? null : outward(arcs.get(i));
            List<Vec3> leg = leg(space, from, i == 0 ? start : null, fromWay, to, i == arcs.size() ? end : null, toWay,
                    half, crowd);
            path.addAll(leg.subList(1, leg.size()));
            if (i < arcs.size()) path.addAll(arcs.get(i).subList(1, arcs.get(i).size()));
        }
        return path;
    }

    private static Vec3 outward(List<Vec3> arc) {
        return arc.getFirst().subtract(arc.get(1)).normalize();
    }

    private static List<List<Vec3>> arcs(CableSpace space, CableRoute route, double half, CableCrowd crowd,
                                         double reach) {
        List<CableDrum> drums = new ArrayList<>(route.drums());
        List<Vec3> stops = route.stops();
        List<List<Vec3>> arcs = new ArrayList<>();
        for (CableDrum drum : drums) arcs.add(List.of(drum.axis()));
        for (int round = 0; round < ARC_ROUNDS && !drums.isEmpty(); round++) {
            for (int i = 0; i < drums.size(); i++) {
                Vec3 in = arcs.get(i).getFirst(), on = arcs.get(i).getLast();
                Vec3 before = i > 0 ? arcs.get(i - 1).getLast()
                        : route.start().out(lead(route.start().at(), in, half));
                Vec3 after = i + 1 < drums.size() ? arcs.get(i + 1).getFirst()
                        : route.end().out(lead(on, route.end().at(), half));
                Vec3 inWay = leaving(in, before), onWay = leaving(on, after);
                if (round == 0) drums.set(i, drums.get(i).settled(inWay, onWay));
                arcs.set(i, CableArc.over(space, drums.get(i), inWay, onWay,
                        stops.get(i).distanceTo(stops.get(i + 1)), stops.get(i + 1).distanceTo(stops.get(i + 2)), half,
                        crowd, reach));
            }
        }
        return arcs;
    }

    private static Vec3 leaving(Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from);
        return way.add(0, -4 * sag(way.horizontalDistance()), 0);
    }

    private static double lead(Vec3 a, Vec3 b, double half) {
        return Mth.clamp(a.distanceTo(b) * 0.2, half + 0.16, 0.4);
    }

    private static CableLay.End end(Vec3 at, @Nullable CableSocket socket, @Nullable Vec3 way) {
        return new CableLay.End(at, socket != null ? Vec3.atLowerCornerOf(socket.facing().getNormal()) : way);
    }

    private static List<Vec3> leg(CableSpace space, Vec3 a, @Nullable CableSocket start, @Nullable Vec3 startWay, Vec3 b,
                                  @Nullable CableSocket end, @Nullable Vec3 endWay, double half, CableCrowd crowd) {
        CableLay.End first = end(a, start, startWay), last = end(b, end, endWay);
        List<Vec3> hanging = null;
        int least = Integer.MAX_VALUE;
        for (double slack : SLACKS) {
            List<Vec3> tried = hang(a, start, b, end, half, slack);
            if (!hangsFree(space, tried, half)) {
                if (slack == 1) break;
                continue;
            }
            CableLay lay = new CableLay(space, crowd, tried, first, last, half, 0, sag(a, start, b, end, half) * slack, true, false);
            lay.settle(null);
            List<Vec3> settled = lay.points();
            int touching = crowd.touches(settled, half);
            if (touching >= least) continue;
            least = touching;
            hanging = settled;
            if (touching == 0) break;
        }
        if (hanging != null) return hanging;
        CableSocket from = start != null ? start : new CableSocket(a, toward(a, b));
        CableSocket to = end != null ? end : new CableSocket(b, toward(b, a));
        List<Vec3> way = way(space, from, to, half, crowd);
        return way == null ? hang(a, start, b, end, half, 1) : CableSlack.unroll(space, way, first, last, half, crowd,
                start != null && end != null);
    }

    private static Direction toward(Vec3 from, Vec3 to) {
        double x = to.x - from.x, z = to.z - from.z;
        if (Math.abs(x) < 1.0e-3 && Math.abs(z) < 1.0e-3) return to.y > from.y ? Direction.UP : Direction.DOWN;
        return Direction.getNearest(x, 0, z);
    }

    public static double sag(double horizontal) {
        return Math.min(0.9, horizontal * 0.2) + Math.max(0, horizontal - 4.5) * 0.04;
    }

    public static List<Vec3> hang(CableSocket start, CableSocket end, double half) {
        return hang(start.at(), start, end.at(), end, half, 1);
    }

    private static double sag(Vec3 a, @Nullable CableSocket start, Vec3 b, @Nullable CableSocket end, double half) {
        double lead = lead(a, b, half);
        Vec3 from = start == null ? a : start.out(lead), to = end == null ? b : end.out(lead);
        return sag(Math.hypot(to.x - from.x, to.z - from.z));
    }

    private static List<Vec3> hang(Vec3 a, @Nullable CableSocket start, Vec3 b, @Nullable CableSocket end, double half,
                                   double slack) {
        double lead = lead(a, b, half);
        Vec3 from = start == null ? a : start.out(lead), to = end == null ? b : end.out(lead);
        double sag = sag(Math.hypot(to.x - from.x, to.z - from.z)) * slack;
        int segments = Mth.clamp(Mth.ceil(from.distanceTo(to) / SEGMENT), FEWEST_SEGMENTS, MOST_SEGMENTS);
        List<Vec3> points = new ArrayList<>(segments + 3);
        if (start != null) points.add(a);
        for (int i = 0; i <= segments; i++) {
            double t = i / (double) segments;
            points.add(from.lerp(to, t).add(0, -4 * sag * t * (1 - t), 0));
        }
        if (end != null) points.add(b);
        return points;
    }

    public static boolean hangsFree(CableSpace space, List<Vec3> hanging, double half) {
        for (int i = 1; i + 2 < hanging.size(); i++) {
            if (!space.clear(hanging.get(i), hanging.get(i + 1), half + OFF_THE_GROUND)) return false;
        }
        return true;
    }

    public static boolean findsAWay(CableSpace space, CableSocket start, CableSocket end, double half) {
        return way(space, start, end, half, CableCrowd.NONE) != null;
    }

    @Nullable
    private static List<Vec3> way(CableSpace space, CableSocket start, CableSocket end, double half, CableCrowd crowd) {
        List<Vec3i> cells = CableRouter.route(space, cellBy(space, start), start.facing(), cellBy(space, end),
                end.facing().getOpposite(), crowd.cells(space, half));
        if (cells == null) return null;
        List<Vec3> way = new ArrayList<>(cells.size() + 2);
        way.add(start.at());
        for (Vec3i cell : cells) {
            way.add(new Vec3(space.center(Direction.Axis.X, cell.getX()), space.center(Direction.Axis.Y, cell.getY()),
                    space.center(Direction.Axis.Z, cell.getZ())));
        }
        way.add(end.at());
        return way;
    }

    private static Vec3i cellBy(CableSpace space, CableSocket anchor) {
        Vec3 out = anchor.out(CableSpace.CELL * 0.48);
        return new Vec3i(space.cellX(out.x), space.cellY(out.y), space.cellZ(out.z));
    }
}
