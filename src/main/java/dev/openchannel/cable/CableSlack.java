package dev.openchannel.cable;

import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

final class CableSlack {
    private static final double LEVEL = 0.01;
    private static final double TOUCH = 0.004;
    private static final double SPARE = 0.03;
    private static final double STEP = 0.2;
    private static final double WIDEST_TURN = 0.9;
    private static final double MOST_WANDER = 0.5;
    private static final double MOST_LIFT = 0.012;
    private static final double LOOP_CHANCE = 0.4;
    private static final double LOOP_ROOM = 2.5;
    private static final int LOOP_STEPS = 28;
    private static final int LOOP_TRIES = 6;
    private static final int MESS_TRIES = 6;
    private static final int WANDER_TRIES = 12;
    private static final int FALL_STEPS = 10;

    private final CableSpace space;
    private final CableSocket start;
    private final CableSocket end;
    private final double half;
    private final CableCrowd crowd;
    private final Random random;
    private final double lift;
    private final double mess;

    private CableSlack(CableSpace space, CableSocket start, CableSocket end, double half, CableCrowd crowd) {
        this.space = space;
        this.start = start;
        this.end = end;
        this.half = half;
        this.crowd = crowd;
        this.random = new Random(HashCommon.mix(seed(start) * 31 + seed(end)));
        this.lift = random.nextDouble() * MOST_LIFT;
        this.mess = 0.35 + 0.65 * random.nextDouble();
    }

    private static long seed(CableSocket anchor) {
        return anchor.at().hashCode() * 31L + anchor.facing().ordinal();
    }

    static List<Vec3> loosen(CableSpace space, List<Vec3> neat, CableSocket start, CableSocket end, double half,
                             CableCrowd crowd) {
        return new CableSlack(space, start, end, half, crowd).loosen(neat);
    }

    private List<Vec3> loosen(List<Vec3> neat) {
        List<Vec3> out = new ArrayList<>();
        int last = neat.size() - 1, done = 0, at = 1;
        out.add(neat.getFirst());
        while (at < last) {
            int to = at;
            while (to + 1 < last && level(neat.get(at), neat.get(to + 1))) to++;
            if (to == at) {
                at++;
                continue;
            }
            List<Vec3> lying = shorten(neat.subList(at, to + 1));
            Fall in = at <= 2 ? fromAnchor(start, lying) : fall(neat.get(at - 1), lying);
            Collections.reverse(lying);
            Fall away = last - to <= 2 ? fromAnchor(end, lying) : fall(neat.get(to + 1), lying);
            Collections.reverse(lying);
            int first = in != null && at <= 2 ? at : done + 1;
            for (int i = first; i < at; i++) out.add(neat.get(i));
            if (in != null) {
                out.addAll(in.points);
                lying.set(0, in.foot);
            }
            if (away != null) lying.set(lying.size() - 1, away.foot);
            out.addAll(mess(lying));
            if (away != null) {
                for (int i = away.points.size() - 1; i >= 0; i--) out.add(away.points.get(i));
            }
            done = away != null && last - to <= 2 ? last - 1 : to;
            at = to + 1;
        }
        for (int i = done + 1; i <= last; i++) out.add(neat.get(i));
        return out;
    }

    private static boolean level(Vec3 a, Vec3 b) {
        return Math.abs(a.y - b.y) < LEVEL;
    }

    private boolean lies(Vec3 at, double spare) {
        return space.clear(at, half - TOUCH) && !space.clear(at.add(0, -0.03, 0), half)
                && (spare == 0 || space.clear(at.add(0, spare, 0), half + spare - TOUCH));
    }

    private boolean lies(Vec3 from, Vec3 to, double spare) {
        int samples = Math.max(1, Mth.ceil(from.distanceTo(to) / 0.1));
        for (int i = 0; i <= samples; i++) if (!lies(from.lerp(to, i / (double) samples), spare)) return false;
        return true;
    }

    private List<Vec3> shorten(List<Vec3> corners) {
        List<Vec3> out = new ArrayList<>();
        out.add(corners.getFirst());
        int at = 0;
        while (at < corners.size() - 1) {
            int next = corners.size() - 1;
            while (next > at + 1 && !lies(corners.get(at), corners.get(next), SPARE)) next--;
            out.add(corners.get(next));
            at = next;
        }
        return out;
    }

    private record Fall(List<Vec3> points, Vec3 foot) {}

    @Nullable
    private Fall fromAnchor(CableSocket anchor, List<Vec3> lying) {
        Vec3 from = anchor.at(), foot = lying.getFirst(), way = lying.get(1).subtract(foot);
        double height = from.y - foot.y, room = way.length();
        if (height < LEVEL || room < 1.0e-3) return null;
        way = way.scale(1 / room);
        Fall best = null;
        for (double much = 1; much > 0.2; much *= 0.7) {
            double along = Math.min(room * 0.45, (0.35 + height * 0.45) * much);
            Vec3 lands = foot.add(way.scale(along));
            Vec3 out = anchor.out(Math.max(0.12, (0.2 + height * 0.25) * much));
            Fall fall = curve(from, out, lands.subtract(way.scale(along * 0.6)), lands, 0.15);
            if (fall != null && !crowded(fall)) return fall;
            if (best == null) best = fall;
        }
        return best;
    }

    @Nullable
    private Fall fall(Vec3 from, List<Vec3> lying) {
        Vec3 foot = lying.getFirst(), way = lying.get(1).subtract(foot);
        double height = from.y - foot.y, room = way.length();
        if (height < LEVEL || room < 1.0e-3 || Math.hypot(from.x - foot.x, from.z - foot.z) > CableSpace.CELL) return null;
        way = way.scale(1 / room);
        Fall best = null;
        for (double much = 1; much > 0.2; much *= 0.7) {
            double along = Math.min(room * 0.45, (0.15 + height * 0.4) * much);
            Vec3 lands = foot.add(way.scale(along));
            Vec3 down = foot.add(way.scale(along * 0.25));
            Fall fall = curve(from, new Vec3(down.x, foot.y + height * 0.45, down.z), lands.subtract(way.scale(along * 0.55)),
                    lands, 0);
            if (fall != null && !crowded(fall)) return fall;
            if (best == null) best = fall;
        }
        return best;
    }

    private boolean crowded(Fall fall) {
        return crowd.touches(fall.points, half) > 0;
    }

    @Nullable
    private Fall curve(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double skipped) {
        List<Vec3> points = new ArrayList<>(FALL_STEPS);
        Vec3 before = a;
        for (int i = 1; i <= FALL_STEPS; i++) {
            Vec3 at = CablePath.bezier(a, b, c, d, i / (double) FALL_STEPS);
            if (at.distanceTo(a) > skipped && !space.clear(before.distanceTo(a) > skipped ? before : at, at,
                    half - TOUCH)) return null;
            if (i < FALL_STEPS) points.add(at);
            before = at;
        }
        return new Fall(points, d);
    }

    private List<Vec3> mess(List<Vec3> corners) {
        List<Vec3> neat = even(rounded(corners)), best = neat;
        int least = Integer.MAX_VALUE;
        for (int tries = 0; tries < MESS_TRIES && least > 0; tries++) {
            List<Vec3> line = new ArrayList<>(neat);
            wander(line);
            if (random.nextDouble() < LOOP_CHANCE * mess * 1.5) loop(line);
            int touching = crowd.touches(line, half);
            if (touching >= least) continue;
            least = touching;
            best = line;
        }
        best.replaceAll(at -> at.add(0, lift, 0));
        if (least > 0) climbOver(best);
        return best;
    }

    private void climbOver(List<Vec3> line) {
        int count = line.size();
        double[] rise = new double[count];
        for (int i = 1; i < count; i++) {
            Vec3 from = line.get(i - 1), to = line.get(i);
            int samples = Math.max(1, Mth.ceil(from.distanceTo(to) / 0.05));
            for (int sample = 0; sample <= samples; sample++) {
                double here = crowd.rise(from.lerp(to, sample / (double) samples), half);
                rise[i - 1] = Math.max(rise[i - 1], here);
                rise[i] = Math.max(rise[i], here);
            }
        }
        for (int i = 0; i < count; i++) {
            double beside = Math.max(i > 0 ? rise[i - 1] : 0, i < count - 1 ? rise[i + 1] : 0);
            Vec3 up = line.get(i).add(0, Math.max(rise[i], beside * 0.4), 0);
            if (up.y > line.get(i).y && space.clear(up, half - TOUCH)) line.set(i, up);
        }
    }

    private List<Vec3> rounded(List<Vec3> corners) {
        List<Vec3> out = new ArrayList<>();
        out.add(corners.getFirst());
        for (int i = 1; i < corners.size() - 1; i++) {
            Vec3 at = corners.get(i), in = at.subtract(corners.get(i - 1)), on = corners.get(i + 1).subtract(at);
            if (in.length() < 1.0e-3 || on.length() < 1.0e-3) continue;
            List<Vec3> turn = List.of(at);
            for (double reach = Math.min(WIDEST_TURN, Math.min(in.length(), on.length()) * 0.45); reach > 0.05; reach /= 2) {
                Vec3 a = at.subtract(in.normalize().scale(reach)), b = at.add(on.normalize().scale(reach));
                List<Vec3> tried = new ArrayList<>();
                boolean fits = true;
                for (int step = 0; step <= 6 && fits; step++) {
                    double t = step / 6.0;
                    tried.add(a.lerp(at, t).lerp(at.lerp(b, t), t));
                    fits = step == 0 || lies(tried.get(step - 1), tried.get(step), 0);
                }
                if (!fits) continue;
                turn = tried;
                break;
            }
            out.addAll(turn);
        }
        out.add(corners.getLast());
        return out;
    }

    private static double length(List<Vec3> line) {
        double length = 0;
        for (int i = 1; i < line.size(); i++) length += line.get(i).distanceTo(line.get(i - 1));
        return length;
    }

    private static List<Vec3> even(List<Vec3> line) {
        double length = length(line);
        int steps = Math.max(1, Mth.ceil(length / STEP));
        if (steps < 3) return new ArrayList<>(line);
        List<Vec3> out = new ArrayList<>(steps + 1);
        out.add(line.getFirst());
        int at = 1;
        double passed = 0;
        for (int i = 1; i < steps; i++) {
            double wanted = length * i / steps;
            while (at < line.size() - 1 && passed + line.get(at).distanceTo(line.get(at - 1)) < wanted) {
                passed += line.get(at).distanceTo(line.get(at - 1));
                at++;
            }
            double here = line.get(at).distanceTo(line.get(at - 1));
            out.add(line.get(at - 1).lerp(line.get(at), here < 1.0e-6 ? 0 : (wanted - passed) / here));
        }
        out.add(line.getLast());
        return out;
    }

    private static Vec3 across(List<Vec3> line, int at) {
        Vec3 way = line.get(Math.min(at + 1, line.size() - 1)).subtract(line.get(Math.max(at - 1, 0)));
        return new Vec3(-way.z, 0, way.x).normalize();
    }

    private void wander(List<Vec3> line) {
        int count = line.size();
        double length = length(line);
        if (count < 6) return;
        double most = Math.min(MOST_WANDER, length * 0.09) * mess;
        double slow = 2 * Math.PI / Mth.clamp(length * (0.5 + 0.4 * random.nextDouble()), 2, 6);
        double fast = slow * (2.1 + random.nextDouble());
        double slowAt = random.nextDouble() * 2 * Math.PI, fastAt = random.nextDouble() * 2 * Math.PI;
        double[] aside = new double[count], room = new double[count];
        Vec3[] across = new Vec3[count];
        for (int i = 0; i < count; i++) {
            double along = length * i / (count - 1);
            double free = Mth.clamp(Math.min(along, length - along) / 0.8, 0, 1);
            free = free * free * (3 - 2 * free);
            aside[i] = most * free * (0.75 * Math.sin(slow * along + slowAt) + 0.3 * Math.sin(fast * along + fastAt));
            across[i] = across(line, i);
            room[i] = 1;
            while (room[i] > 0 && !lies(line.get(i), line.get(i).add(across[i].scale(aside[i] * room[i])), SPARE)) {
                room[i] = room[i] < 0.2 ? 0 : room[i] - 0.2;
            }
        }
        double[] eased = eased(room);
        List<Vec3> wandering = new ArrayList<>(line);
        for (int tries = 0; tries < WANDER_TRIES; tries++) {
            for (int i = 0; i < count; i++) wandering.set(i, line.get(i).add(across[i].scale(aside[i] * eased[i])));
            boolean fits = true;
            for (int i = 1; i < count; i++) {
                if (space.clear(wandering.get(i - 1), wandering.get(i), half - TOUCH)) continue;
                fits = false;
                for (int near = Math.max(0, i - 3); near < Math.min(count, i + 3); near++) eased[near] *= 0.7;
            }
            if (!fits) continue;
            for (int i = 0; i < count; i++) line.set(i, wandering.get(i));
            return;
        }
    }

    private static double[] eased(double[] room) {
        int reach = 3;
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
        if (length(line) < LOOP_ROOM) return;
        for (int tries = 0; tries < LOOP_TRIES; tries++) {
            double radius = Math.max(half * 3, 0.26 + 0.24 * random.nextDouble());
            int wide = Math.max(2, (int) Math.round(radius / STEP));
            int from = 3 + random.nextInt(Math.max(1, line.size() - wide - 6));
            double side = random.nextBoolean() ? radius : -radius;
            int to = from + wide;
            if (to > line.size() - 3) continue;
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
        for (double u = 0.5; u < 1; u += 0.005) {
            if (way.length() * (u - 0.5) + radius * Math.sin(2 * Math.PI * u) >= 0 && u > 0.55) {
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
