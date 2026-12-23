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
    private static final double BEND = 0.25;
    private static final double SLANT = 0.2;
    private static final int BEND_STEPS = 4;
    private static final double ROUND = 0.55;
    private static final double[] SLACKS = {1, 0.75, 1.25, 0.5, 1.5, 0.25};
    private static final double SEGMENT = 0.4;
    private static final int FEWEST_SEGMENTS = 6;
    private static final int MOST_SEGMENTS = 64;

    private CablePath() {}

    public static List<Vec3> build(CableSpace space, CableSocket start, CableSocket end, double half) {
        return build(space, CableRoute.direct(start, end), half, CableCrowd.NONE);
    }

    public static List<Vec3> build(CableSpace space, CableRoute route, double half, CableCrowd crowd) {
        List<Vec3> stops = route.stops(), path = new ArrayList<>();
        int last = stops.size() - 1;
        for (int i = 0; i < last; i++) {
            CableSocket from = i == 0 ? route.start() : null, to = i + 1 == last ? route.end() : null;
            List<Vec3> leg = leg(space, stops.get(i), from, stops.get(i + 1), to, half, crowd);
            path.addAll(i == 0 ? leg : leg.subList(1, leg.size()));
        }
        return bend(space, path, route.holds(), half);
    }

    private static List<Vec3> leg(CableSpace space, Vec3 a, @Nullable CableSocket start, Vec3 b,
                                  @Nullable CableSocket end, double half, CableCrowd crowd) {
        List<Vec3> hanging = null;
        boolean ports = start != null || end != null;
        for (double slack : SLACKS) {
            List<Vec3> tried = hang(a, start, b, end, half, slack);
            if (!hangsFree(space, tried, half)) {
                if (slack == 1) break;
                continue;
            }
            if (hanging == null) hanging = tried;
            if (!ports || crowd.touches(tried, half) == 0) return tried;
        }
        if (hanging != null) return hanging;
        CableSocket from = start != null ? start : new CableSocket(a, toward(a, b));
        CableSocket to = end != null ? end : new CableSocket(b, toward(b, a));
        List<Vec3> hugging = hug(space, from, to, half, crowd);
        if (hugging == null) return hang(a, start, b, end, half, 1);
        return CableSlack.loosen(space, hugging, from, to, half, crowd);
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

    private static List<Vec3> hang(Vec3 a, @Nullable CableSocket start, Vec3 b, @Nullable CableSocket end, double half,
                                   double slack) {
        double lead = Mth.clamp(a.distanceTo(b) * 0.2, half + 0.16, 0.4);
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

    private static final class Run {
        private final Direction.Axis axis;
        private final double[] at;
        private final double length;
        @Nullable
        private final CableSocket anchor;
        private final boolean[] held = new boolean[3];

        private Run(Direction.Axis axis, double[] at, double length, @Nullable CableSocket anchor) {
            this.axis = axis;
            this.at = at;
            this.length = length;
            this.anchor = anchor;
        }

        private static Run lead(CableSocket anchor) {
            return new Run(anchor.facing().getAxis(), new double[]{anchor.at().x, anchor.at().y, anchor.at().z}, 0,
                    anchor);
        }
    }

    @Nullable
    public static List<Vec3> hug(CableSpace space, CableSocket start, CableSocket end, double half) {
        return hug(space, start, end, half, CableCrowd.NONE);
    }

    @Nullable
    private static List<Vec3> hug(CableSpace space, CableSocket start, CableSocket end, double half, CableCrowd crowd) {
        List<Vec3i> cells = CableRouter.route(space, cellBy(space, start), start.facing(),
                cellBy(space, end), end.facing().getOpposite(), crowd.cells(space, half));
        if (cells == null) return null;
        List<Vec3> straight = along(space, cells, start, end, half, true);
        if (crowd.touches(straight, half) == 0) return straight;
        List<Vec3> crooked = along(space, cells, start, end, half, false);
        return fits(space, crooked, half) && crowd.touches(crooked, half) < crowd.touches(straight, half)
                ? crooked : straight;
    }

    private static boolean fits(CableSpace space, List<Vec3> corners, double half) {
        for (int i = 2; i + 1 < corners.size(); i++) {
            if (!space.clear(corners.get(i - 1), corners.get(i), half * 0.8)) return false;
        }
        return true;
    }

    private static List<Vec3> along(CableSpace space, List<Vec3i> cells, CableSocket start, CableSocket end, double half,
                                    boolean straight) {
        List<Run> runs = new ArrayList<>();
        runs.add(Run.lead(start));
        int from = 0;
        while (from < cells.size() - 1) {
            Direction.Axis axis = axisOf(cells.get(from), cells.get(from + 1));
            int to = from + 1;
            while (to < cells.size() - 1 && axisOf(cells.get(to), cells.get(to + 1)) == axis) to++;
            runs.add(run(space, cells.subList(from, to + 1), axis, half));
            from = to;
        }
        Run last = Run.lead(end);
        if (runs.size() == 1 && runs.getFirst().axis == last.axis) return List.of(start.at(), end.at());
        runs.add(last);
        if (straight) straighten(runs);
        List<Vec3> points = new ArrayList<>(runs.size() + 1);
        points.add(start.at());
        for (int i = 1; i < runs.size(); i++) points.add(corner(runs.get(i - 1), runs.get(i)));
        points.add(end.at());
        return points;
    }

    private static Vec3i cellBy(CableSpace space, CableSocket anchor) {
        Vec3 out = anchor.out(CableSpace.CELL * 0.48);
        return new Vec3i(space.cellX(out.x), space.cellY(out.y), space.cellZ(out.z));
    }

    private static Direction.Axis axisOf(Vec3i from, Vec3i to) {
        return from.getX() != to.getX() ? Direction.Axis.X : from.getY() != to.getY() ? Direction.Axis.Y : Direction.Axis.Z;
    }

    private static Run run(CableSpace space, List<Vec3i> cells, Direction.Axis axis, double half) {
        Vec3i first = cells.getFirst();
        Run run = new Run(axis, new double[]{space.center(Direction.Axis.X, first.getX()),
                space.center(Direction.Axis.Y, first.getY()), space.center(Direction.Axis.Z, first.getZ())},
                cells.size() * CableSpace.CELL, null);
        Direction against = null;
        int most = 0;
        double closest = 0;
        for (Direction side : Direction.values()) {
            if (side.getAxis() == axis) continue;
            int touching = 0;
            double gap = CableSpace.CELL;
            for (Vec3i cell : cells) {
                if (!space.filled(cell.getX() + side.getStepX(), cell.getY() + side.getStepY(),
                        cell.getZ() + side.getStepZ())) continue;
                touching++;
                gap = Math.min(gap, space.gap(cell.getX(), cell.getY(), cell.getZ(), side));
            }
            if (touching > 0) run.held[side.getAxis().ordinal()] = true;
            if (touching <= most) continue;
            most = touching;
            against = side;
            closest = gap;
        }
        if (against != null) {
            run.at[against.getAxis().ordinal()] += against.getAxisDirection().getStep()
                    * (CableSpace.CELL / 2 + closest - half);
        }
        return run;
    }

    private static void straighten(List<Run> runs) {
        int middle = runs.size() / 2;
        for (int i = 1; i < middle; i++) follow(runs.get(i), runs.get(i - 1));
        for (int i = runs.size() - 2; i >= middle; i--) follow(runs.get(i), runs.get(i + 1));
    }

    private static int across(Run a, Run b) {
        return 3 - a.axis.ordinal() - b.axis.ordinal();
    }

    private static void follow(Run run, Run other) {
        for (int axis = 0; axis < 3; axis++) {
            if (axis == run.axis.ordinal() || axis == other.axis.ordinal() || run.held[axis]) continue;
            if (Math.abs(run.at[axis] - other.at[axis]) < CableSpace.CELL) run.at[axis] = other.at[axis];
        }
    }

    private static Vec3 slant(Run lead, Run run) {
        Vec3 out = lead.anchor.out(Math.min(SLANT, run.length / 3));
        double[] at = run.at.clone();
        at[run.axis.ordinal()] = out.get(run.axis);
        return new Vec3(at[0], at[1], at[2]);
    }

    private static Vec3 corner(Run before, Run after) {
        if (before.axis == after.axis) return before.anchor != null ? slant(before, after) : slant(after, before);
        double[] at = new double[3];
        int across = across(before, after);
        at[before.axis.ordinal()] = after.at[before.axis.ordinal()];
        at[after.axis.ordinal()] = before.at[after.axis.ordinal()];
        if (before.anchor != null) at[across] = after.at[across];
        else if (after.anchor != null) at[across] = before.at[across];
        else at[across] = (before.at[across] + after.at[across]) / 2;
        return new Vec3(at[0], at[1], at[2]);
    }

    private static List<Vec3> bend(CableSpace space, List<Vec3> points, List<Vec3> holds, double half) {
        List<Vec3> out = new ArrayList<>(points.size() * 2);
        out.add(points.getFirst());
        int last = points.size() - 1;
        for (int i = 1; i < last; i++) {
            Vec3 at = points.get(i), in = at.subtract(points.get(i - 1)), on = points.get(i + 1).subtract(at);
            double inLength = in.length(), onLength = on.length();
            if (inLength < 1.0e-4 || onLength < 1.0e-4) continue;
            in = in.scale(1 / inLength);
            on = on.scale(1 / onLength);
            if (in.dot(on) > 0.95) {
                out.add(at);
                continue;
            }
            Vec3 inward = on.subtract(in);
            boolean roundAnEdge = !space.clear(at.add(inward.scale(half + 0.03)), 0.01);
            double reach = Math.min(roundAnEdge || holds.contains(at) ? half : BEND, Math.min(i == 1 ? inLength * 0.8 : inLength / 2,
                    i == last - 1 ? onLength * 0.8 : onLength / 2));
            Vec3 a = at.subtract(in.scale(reach)), d = at.add(on.scale(reach));
            Vec3 b = a.add(in.scale(reach * ROUND)), c = d.subtract(on.scale(reach * ROUND));
            for (int step = 0; step <= BEND_STEPS; step++) out.add(bezier(a, b, c, d, step / (double) BEND_STEPS));
        }
        out.add(points.getLast());
        return out;
    }

    static Vec3 bezier(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double t) {
        double s = 1 - t;
        return a.scale(s * s * s).add(b.scale(3 * s * s * t)).add(c.scale(3 * s * t * t)).add(d.scale(t * t * t));
    }
}
