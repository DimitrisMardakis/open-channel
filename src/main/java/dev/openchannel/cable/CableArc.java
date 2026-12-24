package dev.openchannel.cable;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class CableArc {
    private static final double WIDEST = 1.25;
    private static final double SHARE = 0.35;
    private static final double SHORTEST = 7 / 16.0;
    private static final double STRAIGHT = 0.12;
    private static final double TURNS_BACK = 0.75;
    private static final double FLATTEST = 25;
    private static final double TIGHTEST = AnchorRows.DRUM / 32 + 1 / 16.0;
    private static final double STEEPEST = Math.PI / 2 - 0.01;
    private static final double MOST_CROSSING = 0.35;
    private static final double CROSSING = 0.45;
    private static final double ROOM = 0.8;
    private static final double[] REACHES = {1, 0.5, 0.25, 0, -0.35, -0.6, -0.85};
    private static final int STEPS = 8;

    private final CableDrum drum;
    private final Vec3 side;
    private final Vec3 way;
    private final double turn;
    private final double[] leans = new double[2];
    private final double[] lengths;
    private final double crossing;

    private CableArc(CableDrum drum, Vec3 in, Vec3 on, double inLength, double onLength) {
        this.drum = drum;
        this.lengths = new double[]{inLength, onLength};
        if (drum.rest() > 0) {
            in = in.subtract(drum.out().scale(in.dot(drum.out())));
            on = on.subtract(drum.out().scale(on.dot(drum.out())));
        }
        Vec3 flatIn = flat(in), flatOn = flat(on);
        leans[0] = lean(in, flatIn);
        leans[1] = lean(on, flatOn);
        if (flatOn.lengthSqr() < 1.0e-6) flatOn = flatIn.lengthSqr() < 1.0e-6 ? around(drum.out()) : flatIn.reverse();
        if (flatIn.lengthSqr() < 1.0e-6) flatIn = flatOn.reverse();
        flatIn = flatIn.normalize();
        flatOn = flatOn.normalize();
        Vec3 pull = flatIn.add(flatOn);
        if (drum.rest() > 0) {
            side = drum.out().reverse();
        } else if (pull.length() > STRAIGHT) {
            side = pull.normalize().reverse();
        } else {
            Vec3 beside = around(flatOn);
            side = beside.dot(drum.out()) < 0 ? beside.reverse() : beside;
        }
        Vec3 across = around(side);
        boolean turnsBack = flatIn.dot(flatOn) > TURNS_BACK && drum.rest() == 0;
        Vec3 up = across.y < 0 || across.y == 0 && across.x + across.z < 0 ? across.reverse() : across;
        if (turnsBack) way = leans[1] >= leans[0] ? up : up.reverse();
        else way = across.dot(flatOn) < 0 ? across.reverse() : across;
        turn = Math.max(0, Math.atan2(-side.dot(flatOn), way.dot(flatOn)));
        crossing = Mth.clamp((leans[1] - leans[0]) / 2 * CROSSING, -MOST_CROSSING, MOST_CROSSING);
    }

    private Vec3 flat(Vec3 way) {
        return way.subtract(drum.along().scale(way.dot(drum.along())));
    }

    private Vec3 around(Vec3 way) {
        return drum.along().cross(way);
    }

    private double lean(Vec3 way, Vec3 flat) {
        return Mth.clamp(way.dot(drum.along()) / Math.max(flat.length(), 1.0e-3), -drum.lean(), drum.lean());
    }

    static List<Vec3> over(CableSpace space, CableDrum drum, Vec3 in, Vec3 on, double inLength, double onLength,
                           double half, CableCrowd crowd, double most) {
        CableArc arc = new CableArc(drum, in, on, inLength, onLength);
        List<Vec3> best = null, points = List.of();
        int least = Integer.MAX_VALUE;
        for (double reach : REACHES) {
            if (reach > most) continue;
            points = arc.points(reach);
            if (!points.stream().allMatch(at -> space.clear(at, half * ROOM))) continue;
            int touching = crowd.touches(points, half);
            if (touching > least) continue;
            least = touching;
            best = points;
            if (touching == 0) break;
        }
        return best == null ? points : best;
    }

    private List<Vec3> points(double reach) {
        double room = Math.min(WIDEST, SHARE * Math.min(lengths[0], lengths[1])) * Math.max(0, reach);
        double shortest = SHORTEST * (1 + Math.min(0, reach));
        double wide = room / Math.max(Math.tan(Math.min(turn, STEEPEST)), 1.0e-6);
        double radius = drum.radius() + Mth.clamp(wide - TIGHTEST, 0, FLATTEST);
        List<Vec3> points = new ArrayList<>(2 * STEPS + 1);
        for (int step = -STEPS; step <= STEPS; step++) {
            int end = step < 0 ? 0 : 1, sign = step < 0 ? -1 : 1;
            double length = Math.max(radius * turn, Math.min(shortest, SHARE * lengths[end]));
            points.add(point(radius, length, Math.abs(step) / (double) STEPS * length, sign, leans[end]));
        }
        return points;
    }

    private Vec3 point(double radius, double length, double far, int sign, double lean) {
        double angle = Math.min(turn, far / radius), beyond = far - angle * radius;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double up = drum.radius() - radius + radius * cos - beyond * sin;
        double forth = sign * (radius * sin + beyond * cos);
        double start = sign * crossing, sideways = start * far + (lean - start) * far * far / (2 * length);
        return drum.axis().add(side.scale(up)).add(way.scale(forth)).add(drum.along().scale(sideways));
    }
}
