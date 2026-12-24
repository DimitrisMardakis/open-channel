package dev.openchannel.cable;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class CableLay {
    private static final Direction.Axis[] AXES = Direction.Axis.values();
    private static final double SPACING = 0.12;
    private static final int FEWEST = 10;
    private static final int MOST = 300;
    private static final int ROUNDS = 100;
    private static final int LOOK_DOWN_EVERY = 10;
    private static final int WANDER_BY = 45;
    private static final double MOST_STEP = 0.15;
    private static final double CALM = 0.01;
    private static final double STILL = 0.002;
    private static final double OFF_A_WALL = 0.04;
    private static final double AT_AN_END = 0.3;
    private static final double BY_THE_PLUG = 0.12;
    private static final double CUTS = 0.01;
    private static final double CUTS_LESS = 0.006;
    private static final int PUSHES = 12;
    private static final double MOST_STUB = 0.13;
    private static final double PUSH = 0.008;
    private static final double FARTHEST_PUSH = 0.16;
    private static final double STIFFEST = 6;
    private static final double TIGHT = 1.08;
    private static final double LET_OUT = 0.03;
    private static final int FIRST_LET_OUT = 20;
    private static final double NEARLY_CALM = 0.03;
    private static final double NEAR_AN_END = 1.5;
    private static final double MOST_LET_OUT = 1;
    private static final double LOOSE = 2;
    private static final double DEEP = 3;
    private static final double HARDLY_PULLED = 0.1;
    private static final int BAND = 9;
    private static final double[] CURVE = {1, -2, 1};
    private static final double HOLD = 0.001;
    private static final double CUT = 0.045;

    record End(Vec3 at, Vec3 way) {}

    interface Aside {
        void put(CableLay lay, double[] asideX, double[] asideZ);
    }

    private final CableSpace space;
    private final CableCrowd crowd;
    private final double half;
    private final double rest;
    private final double radius;
    private final int count;
    final double[][] at;
    private final double[][] aside;
    private final boolean[][] held;
    private final double[] stiff;
    private final double[] pull;
    private final int size;
    private final double[] band;
    private final double[] right;
    private final End start;
    private final End end;
    private final boolean hangs;
    private final boolean onTop;
    private double let;
    private double most;
    private double weight;

    CableLay(CableSpace space, CableCrowd crowd, List<Vec3> rough, End start, End end, double half, double lift,
             double sag, boolean hangs, boolean onTop) {
        this.space = space;
        this.crowd = crowd;
        this.half = half;
        this.rest = half + lift;
        this.radius = bendRadius(half);
        this.start = start;
        this.end = end;
        this.hangs = hangs;
        this.onTop = onTop;
        double length = length(rough);
        count = Mth.clamp(Mth.ceil(length / SPACING), FEWEST, MOST);
        at = new double[3][count + 1];
        aside = new double[3][count + 1];
        held = new boolean[3][count + 1];
        stiff = new double[count + 1];
        pull = new double[count + 1];
        size = (count - 3) * 3;
        band = new double[size * BAND];
        right = new double[size];
        spread(rough, length);
        for (int i = 0; i <= count; i++) {
            double t = i / (double) count;
            stiff[i] = 1;
            aside[1][i] = -4 * sag * t * (1 - t);
        }
        if (!hangs) lookDown(true);
    }

    static double bendRadius(double half) {
        return half * 8;
    }

    static double length(List<Vec3> line) {
        double length = 0;
        for (int i = 1; i < line.size(); i++) length += line.get(i).distanceTo(line.get(i - 1));
        return length;
    }

    private void spread(List<Vec3> line, double length) {
        int next = 1;
        double passed = 0;
        for (int i = 0; i <= count; i++) {
            double wanted = length * i / count;
            while (next < line.size() - 1 && passed + line.get(next).distanceTo(line.get(next - 1)) < wanted) {
                passed += line.get(next).distanceTo(line.get(next - 1));
                next++;
            }
            double here = line.get(next).distanceTo(line.get(next - 1));
            put(i, line.get(next - 1).lerp(line.get(next), here < 1.0e-6 ? 0 : Math.min(1, (wanted - passed) / here)));
        }
    }

    private void put(int i, Vec3 to) {
        at[0][i] = to.x;
        at[1][i] = to.y;
        at[2][i] = to.z;
    }

    int count() {
        return count;
    }

    Vec3 point(int i) {
        return new Vec3(at[0][i], at[1][i], at[2][i]);
    }

    List<Vec3> points() {
        List<Vec3> points = new ArrayList<>(count + 1);
        for (int i = 0; i <= count; i++) points.add(point(i));
        return points;
    }

    private void lookDown(boolean first) {
        double highest = 1;
        for (int i = 2; i < count - 1; i++) {
            double drop = -space.slide(Direction.Axis.Y, at[0][i], at[1][i], at[2][i], -DEEP, half, half * 0.5, 0);
            pull[i] = Mth.clamp((DEEP - drop) / 1.5, HARDLY_PULLED, 1);
            highest = Math.max(highest, Math.min(drop, DEEP));
        }
        if (first) weight = 0.5 / (radius * radius * highest);
    }

    void settle(Aside wander) {
        int wandered = wander == null ? 0 : -1;
        for (int round = 0; round < ROUNDS; round++) {
            if (!hangs && round % LOOK_DOWN_EVERY == LOOK_DOWN_EVERY - 1) lookDown(false);
            double step = 0;
            for (int i = 1; i <= count; i++) step += far(i - 1, i);
            step /= count;
            put(1, start.at.add(start.way.scale(Math.min(step, MOST_STUB))));
            put(count - 1, end.at.add(end.way.scale(Math.min(step, MOST_STUB))));
            solve(step);
            double moved = move();
            stiffen(step, round >= FIRST_LET_OUT || moved < NEARLY_CALM);
            if (wandered < 0 && (moved < CALM || round == WANDER_BY)) {
                wander.put(this, aside[0], aside[2]);
                wandered = round;
            } else if (moved < STILL && wandered >= 0) {
                break;
            }
        }
        unstick();
    }

    private void unstick() {
        for (int round = 0; round < PUSHES; round++) {
            double[][] shove = new double[3][count + 1];
            boolean stuck = false;
            for (int i = 2; i < count; i++) {
                Vec3 from = point(i - 1), to = point(i), out = null;
                for (int sample = 0; sample < 8; sample++) {
                    Vec3 at = from.lerp(to, sample / 8.0);
                    if (Math.min(at.distanceTo(start.at), at.distanceTo(end.at)) < BY_THE_PLUG) continue;
                    Vec3 way = wayOut(at);
                    if (way != null && (out == null || way.lengthSqr() > out.lengthSqr())) out = way;
                }
                if (out == null) continue;
                stuck = true;
                for (int node = i - 2; node <= i + 1; node++) {
                    double share = node == i - 2 || node == i + 1 ? 0.5 : 1;
                    for (Direction.Axis axis : AXES) {
                        double by = out.get(axis) * share, had = shove[axis.ordinal()][node];
                        if (Math.abs(by) > Math.abs(had)) shove[axis.ordinal()][node] = by;
                    }
                }
            }
            if (!stuck) return;
            for (int i = 2; i < count - 1; i++) for (int axis = 0; axis < 3; axis++) at[axis][i] += shove[axis][i];
        }
    }

    @Nullable
    private Vec3 wayOut(Vec3 at) {
        if (space.clear(at, half - CUTS)) return null;
        for (double far = PUSH; far <= FARTHEST_PUSH; far += PUSH) {
            for (Direction way : Direction.values()) {
                if (way == Direction.DOWN) continue;
                Vec3 off = Vec3.atLowerCornerOf(way.getNormal()).scale(far);
                if (space.clear(at.add(off), half - CUTS_LESS)) return off;
            }
        }
        return null;
    }

    private double far(int a, int b) {
        double x = at[0][a] - at[0][b], y = at[1][a] - at[1][b], z = at[2][a] - at[2][b];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private void add(int one, int other, double much) {
        if (one < 0 || other < 0 || one >= size || other >= size) return;
        if (one < other) return;
        band[one * BAND + one - other] += much;
    }

    private void pair(int i, int j, int axis, double much) {
        int row = (i - 2) * 3 + axis;
        boolean open = i >= 2 && i <= count - 2;
        if (!open) return;
        if (j >= 2 && j <= count - 2) add(row, (j - 2) * 3 + axis, much);
        else right[row] -= much * at[axis][j];
    }

    private void solve(double step) {
        double tight = 1 / (LOOSE * LOOSE * radius * radius), stiffness = 1 / (step * step * step);
        double free = HOLD * tight / step, firm = 50 * stiffness, alike = 1000 * stiffness;
        Arrays.fill(band, 0, size * BAND, 0);
        Arrays.fill(right, 0, size, 0);
        for (int i = 2; i <= count - 2; i++) {
            for (int axis = 0; axis < 3; axis++) {
                double hold = held[axis][i] ? firm : free;
                int row = (i - 2) * 3 + axis;
                add(row, row, hold);
                right[row] += hold * at[axis][i];
            }
            if (!hangs) right[(i - 2) * 3 + 1] -= weight * pull[i] * step;
        }
        for (int axis = 0; axis < 3; axis++) {
            double[] off = aside[axis];
            for (int i = 1; i <= count; i++) {
                double drawn = tight / step, by = drawn * (off[i] - off[i - 1]);
                pair(i, i, axis, drawn);
                pair(i - 1, i - 1, axis, drawn);
                pair(i, i - 1, axis, -drawn);
                pair(i - 1, i, axis, -drawn);
                if (i >= 2 && i <= count - 2) right[(i - 2) * 3 + axis] += by;
                if (i >= 3 && i <= count - 1) right[(i - 3) * 3 + axis] -= by;
            }
            for (int i = 1; i < count; i++) {
                double much = stiff[i] * stiffness;
                for (int one = 0; one < 3; one++) {
                    for (int other = 0; other < 3; other++) {
                        pair(i - 1 + one, i - 1 + other, axis, much * CURVE[one] * CURVE[other]);
                    }
                }
            }
        }
        double[] rows = new double[9];
        for (int i = 3; i < count - 1; i++) {
            double before = 1 / Math.max(1.0e-6, far(i - 2, i - 1)), after = 1 / Math.max(1.0e-6, far(i - 1, i));
            for (int axis = 0; axis < 3; axis++) {
                double in = (at[axis][i - 1] - at[axis][i - 2]) * before, on = (at[axis][i] - at[axis][i - 1]) * after;
                rows[axis] = in;
                rows[3 + axis] = -in - on;
                rows[6 + axis] = on;
            }
            if (i - 2 < 2) continue;
            int first = (i - 4) * 3;
            for (int one = 0; one < 9; one++) for (int other = 0; other <= one; other++) {
                add(first + one, first + other, alike * rows[one] * rows[other]);
            }
        }
        if (let > 0) letOut(alike);
        double[] band = this.band, right = this.right;
        for (int row = 0; row < size; row++) {
            int from = Math.max(0, row - BAND + 1), here = row * BAND + row;
            double known = right[row];
            for (int column = from; column < row; column++) {
                int there = column * BAND + column;
                double sum = band[here - column];
                for (int k = from; k < column; k++) sum -= band[here - k] * band[there - k];
                sum *= band[column * BAND];
                band[here - column] = sum;
                known -= sum * right[column];
            }
            double own = band[row * BAND];
            for (int k = from; k < row; k++) own -= band[here - k] * band[here - k];
            own = 1 / Math.sqrt(Math.max(own, 1.0e-12));
            band[row * BAND] = own;
            right[row] = known * own;
        }
        for (int row = size - 1; row >= 0; row--) {
            double sum = right[row] * band[row * BAND];
            right[row] = sum;
            int from = Math.max(0, row - BAND + 1), here = row * BAND + row;
            for (int k = from; k < row; k++) right[k] -= band[here - k] * sum;
        }
    }

    private void letOut(double firm) {
        double[] way = new double[3];
        for (int i = 2; i < count; i++) {
            double far = Math.max(1.0e-6, far(i - 1, i));
            for (int axis = 0; axis < 3; axis++) way[axis] = (at[axis][i] - at[axis][i - 1]) / far;
            for (int one = 0; one < 2; one++) {
                int node = i - 1 + one;
                if (node < 2 || node > count - 2) continue;
                for (int axis = 0; axis < 3; axis++) {
                    int row = (node - 2) * 3 + axis;
                    double here = firm * way[axis] * (one == 0 ? -1 : 1);
                    right[row] += here * let;
                    for (int other = 0; other < 2; other++) {
                        int beside = i - 1 + other;
                        for (int along = 0; along < 3; along++) {
                            double much = here * way[along] * (other == 0 ? -1 : 1);
                            if (beside < 2 || beside > count - 2) right[row] -= much * at[along][beside];
                            else add(row, (beside - 2) * 3 + along, much);
                        }
                    }
                }
            }
        }
    }

    private double halfAt(int i) {
        Vec3 here = point(i);
        double near = Math.min(here.distanceTo(start.at), here.distanceTo(end.at));
        return near >= AT_AN_END ? half : half * Math.max(0.3, near / AT_AN_END);
    }

    private double move() {
        double most = 0;
        double[][] before = {at[0].clone(), at[1].clone(), at[2].clone()};
        for (int i = 2; i < count - 1; i++) {
            double x = right[(i - 2) * 3 + 0] - at[0][i], y = right[(i - 2) * 3 + 1] - at[1][i], z = right[(i - 2) * 3 + 2] - at[2][i];
            double far = Math.sqrt(x * x + y * y + z * z), share = far > MOST_STEP ? MOST_STEP / far : 1;
            double wide = halfAt(i);
            slide(0, i, x * share, wide);
            slide(2, i, z * share, wide);
            slide(1, i, y * share, wide);
        }
        if (!crowd.isEmpty()) makeWay();
        boolean changed = true;
        for (int again = 0; again < 6 && changed; again++) {
            changed = false;
            for (int i = 1; i <= count; i++) {
                if (open(at, i) || !open(before, i)) continue;
                changed = true;
                for (int one = Math.max(2, i - 1); one <= Math.min(count - 2, i); one++) {
                    for (int axis = 0; axis < 3; axis++) {
                        at[axis][one] = before[axis][one];
                        held[axis][one] = true;
                    }
                }
            }
        }
        for (int i = 2; i < count - 1; i++) {
            for (int axis = 0; axis < 3; axis++) most = Math.max(most, Math.abs(at[axis][i] - before[axis][i]));
        }
        return most;
    }

    private boolean open(double[][] line, int i) {
        Vec3 middle = new Vec3((line[0][i] + line[0][i - 1]) / 2, (line[1][i] + line[1][i - 1]) / 2,
                (line[2][i] + line[2][i - 1]) / 2);
        double near = Math.min(middle.distanceTo(start.at), middle.distanceTo(end.at));
        return near < BY_THE_PLUG || space.clear(middle, Math.max(half * 0.5, half - CUT));
    }

    private void slide(int axis, int i, double much, double wide) {
        double along = axis == 1 ? wide + rest - half : wide;
        double went = space.slide(AXES[axis], at[0][i], at[1][i], at[2][i], much, along,
                wide - 0.003, axis == 1 ? 0 : OFF_A_WALL);
        at[axis][i] += went;
        held[axis][i] = Math.abs(went - much) > 1.0e-9;
    }

    private void makeWay() {
        double[][] shove = new double[3][count + 1];
        double[] much = new double[count + 1];
        for (int i = 4; i < 2 * count - 3; i++) {
            int a = i / 2, b = (i + 1) / 2;
            Vec3 middle = a == b ? point(a) : point(a).lerp(point(b), 0.5);
            Vec3 way = point(Math.min(count, b + 1)).subtract(point(Math.max(0, a - 1)));
            Vec3 push = crowd.push(middle, way, half, onTop);
            if (push == null) continue;
            if (!onTop && push.y < -0.5 * push.length()) {
                double down = space.slide(Direction.Axis.Y, middle.x, middle.y, middle.z, push.y, half, half * 0.5, 0);
                if (down > push.y + 0.01) push = crowd.push(middle, way, half, true);
            }
            double far = push.length();
            for (int one = a; one <= b; one++) {
                if (far <= much[one]) continue;
                much[one] = far;
                shove[0][one] = push.x;
                shove[1][one] = push.y;
                shove[2][one] = push.z;
            }
        }
        for (int i = 2; i < count - 1; i++) {
            if (much[i] == 0) continue;
            double wide = halfAt(i), share = Math.min(1, MOST_STEP / much[i]);
            for (int axis = 0; axis < 3; axis++) {
                double by = shove[axis][i] * share;
                at[axis][i] += space.slide(AXES[axis], at[0][i], at[1][i], at[2][i], by, wide, wide - 0.003, 0);
                if (Math.abs(shove[axis][i]) > much[i] * 0.4) held[axis][i] = true;
            }
        }
    }

    private void stiffen(double step, boolean mayLetOut) {
        double worst = 0;
        for (int i = 1; i < count; i++) {
            double a = far(i - 1, i), b = far(i, i + 1);
            double turn = 0, level = 0;
            for (int axis = 0; axis < 3; axis++) {
                double by = Mth.square((at[axis][i + 1] - at[axis][i]) / Math.max(b, 1.0e-6) - (at[axis][i] - at[axis][i - 1]) / Math.max(a, 1.0e-6));
                turn += by;
                if (axis != 1) level += by;
            }
            double scale = radius / Math.max((a + b) / 2, 1.0e-6), sharp = Math.sqrt(turn) * scale;
            if (Math.min(i, count - i) * step < NEAR_AN_END * radius && !held[0][i] && !held[2][i]) worst = Math.max(worst, Math.sqrt(level) * scale);
            stiff[i] = Mth.clamp(stiff[i] * Mth.clamp(sharp, 0.9, 1.25), 1, STIFFEST);
        }
        if (worst <= TIGHT || !mayLetOut) return;
        if (let == 0) most = step + MOST_LET_OUT / count;
        let = Math.min(most, Math.max(let, step) + LET_OUT / count);
    }

    double tightest() {
        double sharpest = 0;
        for (int i = 1; i < count; i++) {
            Vec3 in = point(i).subtract(point(i - 1)), on = point(i + 1).subtract(point(i));
            double turn = on.normalize().subtract(in.normalize()).length();
            sharpest = Math.max(sharpest, 2 * turn / Math.max(1.0e-6, in.length() + on.length()));
        }
        return 1 / Math.max(1.0e-6, sharpest);
    }

    static List<Vec3> thinned(List<Vec3> line, double off) {
        boolean[] kept = new boolean[line.size()];
        kept[0] = true;
        kept[line.size() - 1] = true;
        thin(line, 0, line.size() - 1, off, kept);
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i < kept.length; i++) if (kept[i]) out.add(line.get(i));
        return out;
    }

    private static void thin(List<Vec3> line, int from, int to, double off, boolean[] kept) {
        if (to - from < 2) return;
        Vec3 a = line.get(from), way = line.get(to).subtract(a);
        double long2 = way.lengthSqr(), most = 0;
        int which = -1;
        for (int i = from + 1; i < to; i++) {
            Vec3 there = line.get(i).subtract(a);
            double t = long2 < 1.0e-12 ? 0 : Mth.clamp(there.dot(way) / long2, 0, 1);
            double far = there.distanceTo(way.scale(t));
            if (far <= most) continue;
            most = far;
            which = i;
        }
        if (which < 0 || most < off) return;
        kept[which] = true;
        thin(line, from, which, off, kept);
        thin(line, which, to, off, kept);
    }
}
