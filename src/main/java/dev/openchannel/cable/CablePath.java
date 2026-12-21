package dev.openchannel.cable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class CablePath {
    private CablePath() {}

    public static List<Vec3> sag(Vec3 start, Vec3 end) {
        Vec3 normal = end.subtract(start);
        normal = normal.lengthSqr() > 1.0e-6 ? normal.normalize() : new Vec3(0.0, 1.0, 0.0);
        return spline(start, normal, end, normal);
    }

    public static List<Vec3> build(Level level, Vec3 start, Vec3 startNormal,
                                   Vec3 end, Vec3 endNormal, double radius) {
        Vec3 startAxis = safeNormal(startNormal);
        Vec3 endAxis = safeNormal(endNormal);
        double lead = 0.5;
        Vec3 startLead = start.add(startAxis.scale(lead));
        Vec3 endLead = end.add(endAxis.scale(lead));
        double routeRadius = Math.max(radius, 0.35);
        if (!clearSegment(level, startLead, endLead, routeRadius)) {
            List<Vec3> route = route(level, startLead, endLead, routeRadius);
            if (route != null) {
                route = simplify(level, route, routeRadius);
                if (route.isEmpty() || !route.get(route.size() - 1).equals(endLead)) route.add(endLead);
                List<Vec3> path = new ArrayList<>(route.size() + 2);
                path.add(start);
                path.addAll(route);
                path.add(end);
                double horizontal = Math.hypot(end.x - start.x, end.z - start.z);
                applySag(path, Math.min(0.8, horizontal * 0.22));
                return smoothAndAvoid(level, path, startNormal, endNormal, radius);
            }
        }
        return smoothAndAvoid(level, spline(start, startNormal, end, endNormal), startNormal, endNormal, radius);
    }

    private static void applySag(List<Vec3> points, double sag) {
        if (points.size() < 3 || sag <= 0.0) return;
        double total = 0.0;
        for (int i = 1; i < points.size(); i++) {
            total += points.get(i).distanceTo(points.get(i - 1));
        }
        if (total < 1.0e-6) return;
        double along = 0.0;
        for (int i = 1; i < points.size() - 1; i++) {
            along += points.get(i).distanceTo(points.get(i - 1));
            double t = along / total;
            double drop = sag * Math.sin(Math.PI * t) * Math.sin(Math.PI * t);
            Vec3 point = points.get(i);
            points.set(i, new Vec3(point.x, point.y - drop, point.z));
        }
    }

    public static List<Vec3> spline(Vec3 start, Vec3 startNormal, Vec3 end, Vec3 endNormal) {
        Vec3 startAxis = safeNormal(startNormal);
        Vec3 endAxis = safeNormal(endNormal);
        Vec3 chord = end.subtract(start);
        double horizontal = Math.hypot(chord.x, chord.z);
        double sag = Math.min(0.9, horizontal * 0.2);
        double distance = chord.length();
        double lead = Math.min(0.5, distance * 0.2);
        Vec3 startLead = start.add(startAxis.scale(lead));
        Vec3 endLead = end.add(endAxis.scale(lead));
        Vec3 span = endLead.subtract(startLead);
        double spanDistance = span.length();
        int segments = Math.max(16, Math.min(64, (int) Math.ceil(spanDistance / 0.1)));
        double handle = Math.min(1.1, Math.max(0.4, spanDistance * 0.3));
        Vec3 tangentStart = startAxis.scale(handle);
        Vec3 tangentEnd = endAxis.scale(-handle);
        List<Vec3> points = new ArrayList<>(segments + 3);
        points.add(start);
        for (int i = 0; i <= segments; i++) {
            double t = i / (double) segments;
            double t2 = t * t;
            double t3 = t2 * t;
            double h00 = 2.0 * t3 - 3.0 * t2 + 1.0;
            double h10 = t3 - 2.0 * t2 + t;
            double h01 = -2.0 * t3 + 3.0 * t2;
            double h11 = t3 - t2;
            Vec3 point = startLead.scale(h00)
                    .add(tangentStart.scale(h10))
                    .add(endLead.scale(h01))
                    .add(tangentEnd.scale(h11));
            double drop = Math.sin(Math.PI * t);
            points.add(new Vec3(point.x, point.y - sag * drop * drop, point.z));
        }
        points.add(end);
        return points;
    }

    public static List<Vec3> smoothAndAvoid(Level level, List<Vec3> points,
                                            Vec3 startNormal, Vec3 endNormal, double radius) {
        List<Vec3> result = new ArrayList<>(points);
        for (int pass = 0; pass < 2; pass++) {
            result = resample(result, startNormal, endNormal);
            result = avoidSegments(level, result, radius);
            result = smoothCollisionFree(level, result, radius);
            result = repelSelf(level, result, radius);
        }
        return result;
    }

    private static List<Vec3> repelSelf(Level level, List<Vec3> points, double radius) {
        List<Vec3> result = new ArrayList<>(points);
        if (result.size() < 8) return result;
        double spacing = Math.max(0.13, radius * 1.15);
        for (int pass = 0; pass < 1; pass++) {
            Map<Cell, List<Integer>> grid = new HashMap<>();
            for (int i = 0; i < result.size(); i++) {
                Vec3 point = result.get(i);
                grid.computeIfAbsent(cell(point, spacing), key -> new ArrayList<>()).add(i);
            }
            Vec3[] moves = new Vec3[result.size()];
            java.util.Arrays.fill(moves, Vec3.ZERO);
            for (int i = 1; i < result.size() - 1; i++) {
                Vec3 point = result.get(i);
                Cell at = cell(point, spacing);
                Vec3 push = Vec3.ZERO;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            List<Integer> near = grid.get(new Cell(at.x() + dx, at.y() + dy, at.z() + dz));
                            if (near == null) continue;
                            for (int j : near) {
                                if (Math.abs(i - j) <= 6) continue;
                                Vec3 away = point.subtract(result.get(j));
                                double distance = away.length();
                                if (distance < spacing && distance > 1.0e-5) {
                                    push = push.add(away.scale((spacing - distance) / distance));
                                }
                            }
                        }
                    }
                }
                moves[i] = push;
            }
            for (int i = 1; i < result.size() - 1; i++) {
                Vec3 move = moves[i];
                double length = move.length();
                if (length < 1.0e-6) continue;
                double step = Math.min(length, spacing * 0.25);
                Vec3 candidate = result.get(i).add(move.scale(step / length));
                if (!collides(level, candidate, radius)
                        && !segmentCollides(level, result.get(i - 1), candidate, radius)
                        && !segmentCollides(level, candidate, result.get(i + 1), radius)) {
                    result.set(i, candidate);
                }
            }
        }
        return result;
    }

    private static Cell cell(Vec3 point, double spacing) {
        return new Cell((int) Math.floor(point.x / spacing), (int) Math.floor(point.y / spacing),
                (int) Math.floor(point.z / spacing));
    }

    private record Cell(int x, int y, int z) {}

    private static List<Vec3> resample(List<Vec3> points, Vec3 startNormal, Vec3 endNormal) {
        int count = points.size();
        if (count < 2) return new ArrayList<>(points);
        Vec3 first = safeNormal(startNormal);
        Vec3 last = safeNormal(endNormal);
        double lead = Math.max(0.2, points.get(0).distanceTo(points.get(1)));
        Vec3 before = points.get(0).subtract(first.scale(lead));
        Vec3 after = points.get(count - 1).subtract(last.scale(lead));
        List<Vec3> out = new ArrayList<>(count * 3);
        out.add(points.get(0));
        for (int i = 0; i < count - 1; i++) {
            Vec3 p0 = i == 0 ? before : points.get(i - 1);
            Vec3 p1 = points.get(i);
            Vec3 p2 = points.get(i + 1);
            Vec3 p3 = i + 2 < count ? points.get(i + 2) : after;
            int steps = subdivisions(points, i);
            for (int step = 1; step <= steps; step++) {
                out.add(catmull(p0, p1, p2, p3, step / (double) steps));
            }
        }
        return out;
    }

    private static int subdivisions(List<Vec3> points, int segment) {
        double threshold = Math.toRadians(10.0);
        int steps = 2;
        Vec3 a = points.get(segment);
        Vec3 b = points.get(segment + 1);
        if (segment > 0 && xzAngle(points.get(segment - 1), a, b) > threshold) steps = 5;
        if (segment + 2 < points.size() && xzAngle(a, b, points.get(segment + 2)) > threshold) steps = 5;
        return steps;
    }

    private static double xzAngle(Vec3 a, Vec3 b, Vec3 c) {
        double ax = b.x - a.x;
        double az = b.z - a.z;
        double bx = c.x - b.x;
        double bz = c.z - b.z;
        double al = Math.hypot(ax, az);
        double bl = Math.hypot(bx, bz);
        if (al < 1.0e-6 || bl < 1.0e-6) return 0.0;
        double cosine = Math.clamp((ax * bx + az * bz) / (al * bl), -1.0, 1.0);
        return Math.acos(cosine);
    }

    private static Vec3 catmull(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
        double t0 = 0.0;
        double t1 = t0 + Math.sqrt(Math.max(1.0e-4, p1.distanceTo(p0)));
        double t2 = t1 + Math.sqrt(Math.max(1.0e-4, p2.distanceTo(p1)));
        double t3 = t2 + Math.sqrt(Math.max(1.0e-4, p3.distanceTo(p2)));
        double time = t1 + (t2 - t1) * t;
        Vec3 a1 = p0.scale((t1 - time) / (t1 - t0)).add(p1.scale((time - t0) / (t1 - t0)));
        Vec3 a2 = p1.scale((t2 - time) / (t2 - t1)).add(p2.scale((time - t1) / (t2 - t1)));
        Vec3 a3 = p2.scale((t3 - time) / (t3 - t2)).add(p3.scale((time - t2) / (t3 - t2)));
        Vec3 b1 = a1.scale((t2 - time) / (t2 - t0)).add(a2.scale((time - t0) / (t2 - t0)));
        Vec3 b2 = a2.scale((t3 - time) / (t3 - t1)).add(a3.scale((time - t1) / (t3 - t1)));
        return b1.scale((t2 - time) / (t2 - t1)).add(b2.scale((time - t1) / (t2 - t1)));
    }

    public static void avoidBlocks(Level level, List<Vec3> points, double radius) {
        for (int index = 1; index < points.size() - 1; index++) {
            points.set(index, pushOut(level, points.get(index), radius));
        }
    }

    private static List<Vec3> avoidSegments(Level level, List<Vec3> points, double radius) {
        List<Vec3> result = new ArrayList<>(points);
        for (int pass = 0; pass < 2; pass++) {
            List<Vec3> next = new ArrayList<>(result.size());
            next.add(result.get(0));
            boolean changed = false;
            for (int i = 0; i < result.size() - 1; i++) {
                Vec3 a = result.get(i);
                Vec3 b = result.get(i + 1);
                for (int sample = 1; sample < 4; sample++) {
                    Vec3 point = a.add(b.subtract(a).scale(sample / 4.0));
                    Vec3 pushed = pushOut(level, point, radius);
                    if (!pushed.equals(point)) {
                        next.add(pushed);
                        changed = true;
                    }
                }
                next.add(b);
            }
            result = next;
            if (!changed) break;
        }
        return result;
    }

    private static List<Vec3> smoothCollisionFree(Level level, List<Vec3> points, double radius) {
        List<Vec3> result = new ArrayList<>(points);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 2; i < result.size() - 2; i++) {
                Vec3 previous = result.get(i - 1);
                Vec3 point = result.get(i);
                Vec3 next = result.get(i + 1);
                Vec3 average = previous.add(next).scale(0.5);
                Vec3 candidate = point.add(average.subtract(point).scale(0.25));
                if (!collides(level, candidate, radius)
                        && !segmentCollides(level, previous, candidate, radius)
                        && !segmentCollides(level, candidate, next, radius)) {
                    result.set(i, candidate);
                }
            }
        }
        return result;
    }

    private static Vec3 pushOut(Level level, Vec3 start, double radius) {
        Vec3 point = start;
        for (int attempt = 0; attempt < 6; attempt++) {
            BlockPos pos = BlockPos.containing(point);
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) break;
            AABB hit = null;
            for (AABB box : shape.toAabbs()) {
                AABB grown = box.move(pos.getX(), pos.getY(), pos.getZ()).inflate(radius);
                if (point.x >= grown.minX && point.x <= grown.maxX
                        && point.y >= grown.minY && point.y <= grown.maxY
                        && point.z >= grown.minZ && point.z <= grown.maxZ) {
                    hit = grown;
                    break;
                }
            }
            if (hit == null) break;
            point = pushAway(point, hit);
        }
        return point;
    }

    private static boolean collides(Level level, Vec3 point, double radius) {
        BlockPos pos = BlockPos.containing(point);
        BlockState state = level.getBlockState(pos);
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) return false;
        for (AABB box : shape.toAabbs()) {
            AABB grown = box.move(pos.getX(), pos.getY(), pos.getZ()).inflate(radius);
            if (point.x >= grown.minX && point.x <= grown.maxX
                    && point.y >= grown.minY && point.y <= grown.maxY
                    && point.z >= grown.minZ && point.z <= grown.maxZ) return true;
        }
        return false;
    }

    private static boolean nearSolid(Level level, Vec3 point, double distance) {
        BlockPos base = BlockPos.containing(point);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    at.setWithOffset(base, dx, dy, dz);
                    BlockState state = level.getBlockState(at);
                    VoxelShape shape = state.getCollisionShape(level, at);
                    if (shape.isEmpty()) continue;
                    for (AABB box : shape.toAabbs()) {
                        AABB grown = box.move(at.getX(), at.getY(), at.getZ()).inflate(distance);
                        if (point.x >= grown.minX && point.x <= grown.maxX
                                && point.y >= grown.minY && point.y <= grown.maxY
                                && point.z >= grown.minZ && point.z <= grown.maxZ) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean segmentCollides(Level level, Vec3 a, Vec3 b, double radius) {
        for (int sample = 1; sample < 5; sample++) {
            Vec3 point = a.add(b.subtract(a).scale(sample / 5.0));
            if (collides(level, point, radius)) return true;
        }
        return false;
    }

    private static boolean clearSegment(Level level, Vec3 a, Vec3 b, double radius) {
        double distance = a.distanceTo(b);
        int samples = Math.max(1, (int) Math.ceil(distance / 0.1));
        for (int sample = 1; sample < samples; sample++) {
            if (collides(level, a.add(b.subtract(a).scale(sample / (double) samples)), radius)) {
                return false;
            }
        }
        return true;
    }

    public static boolean pathClear(Level level, List<Vec3> points, double radius) {
        for (int i = 0; i + 1 < points.size(); i++) {
            if (!clearSegment(level, points.get(i), points.get(i + 1), radius)) return false;
        }
        return true;
    }

    private static List<Vec3> simplify(Level level, List<Vec3> route, double radius) {
        List<Vec3> result = new ArrayList<>();
        if (route.isEmpty()) return result;
        int index = 0;
        result.add(route.get(0));
        while (index < route.size() - 1) {
            int next = index + 1;
            for (int candidate = route.size() - 1; candidate > index; candidate--) {
                if (clearSegment(level, route.get(index), route.get(candidate), radius)) {
                    next = candidate;
                    break;
                }
            }
            result.add(route.get(next));
            index = next;
        }
        return result;
    }

    private static List<Vec3> route(Level level, Vec3 start, Vec3 goal, double radius) {
        double step = 0.5;
        int gx = (int) Math.round((goal.x - start.x) / step);
        int gy = (int) Math.round((goal.y - start.y) / step);
        int gz = (int) Math.round((goal.z - start.z) / step);
        int rx = Math.min(20, Math.max(8, Math.abs(gx) + 4));
        int rz = Math.min(20, Math.max(8, Math.abs(gz) + 4));
        int minY = Math.min(0, gy);
        int maxY = Math.max(0, gy);
        Node startNode = new Node(0, 0, 0);
        Node goalNode = new Node(gx, gy, gz);
        if (Math.abs(gx) > rx || Math.abs(gz) > rz) return null;
        if (collides(level, start, radius) || collides(level, goal, radius)) return null;
        Map<Node, Double> gScore = new HashMap<>();
        Map<Node, Node> parent = new HashMap<>();
        Set<Node> closed = new HashSet<>();
        PriorityQueue<Open> open = new PriorityQueue<>(Comparator.comparingDouble(Open::f));
        gScore.put(startNode, 0.0);
        open.add(new Open(startNode, 0.0, start.distanceTo(goal)));
        int expansions = 0;
        while (!open.isEmpty()) {
            Open current = open.poll();
            if (current.g() > gScore.getOrDefault(current.node(), Double.MAX_VALUE) + 1.0e-9) continue;
            if (!closed.add(current.node())) continue;
            if (current.node().equals(goalNode)) break;
            if (++expansions > 20000) return null;
            Vec3 currentPos = nodePosition(start, current.node(), step);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Node next = new Node(current.node().x() + dx, current.node().y() + dy,
                                current.node().z() + dz);
                        if (Math.abs(next.x()) > rx || next.y() < minY || next.y() > maxY
                                || Math.abs(next.z()) > rz) continue;
                        if (closed.contains(next)) continue;
                        Vec3 nextPos = nodePosition(start, next, step);
                        if (collides(level, nextPos, radius)) continue;
                        if (!clearSegment(level, currentPos, nextPos, radius)) continue;
                        double stepCost = currentPos.distanceTo(nextPos);
                        if (!nearSolid(level, nextPos, 0.8)) stepCost *= 1.4;
                        double tentative = current.g() + stepCost;
                        if (tentative >= gScore.getOrDefault(next, Double.MAX_VALUE)) continue;
                        gScore.put(next, tentative);
                        parent.put(next, current.node());
                        open.add(new Open(next, tentative, tentative + nextPos.distanceTo(goal)));
                    }
                }
            }
        }
        if (!closed.contains(goalNode)) return null;
        List<Vec3> route = new ArrayList<>();
        Node current = goalNode;
        while (current != null) {
            route.add(nodePosition(start, current, step));
            current = parent.get(current);
        }
        Collections.reverse(route);
        return route;
    }

    private static Vec3 nodePosition(Vec3 origin, Node node, double step) {
        return new Vec3(origin.x + node.x() * step, origin.y + node.y() * step, origin.z + node.z() * step);
    }

    private record Node(int x, int y, int z) {}

    private record Open(Node node, double g, double f) {}

    private static Vec3 pushAway(Vec3 point, AABB box) {
        Vec3 center = box.getCenter();
        Vec3 away = point.subtract(center);
        double[] distance = {
                away.x >= 0.0 ? box.maxX - point.x : point.x - box.minX,
                away.y >= 0.0 ? box.maxY - point.y : point.y - box.minY,
                away.z >= 0.0 ? box.maxZ - point.z : point.z - box.minZ
        };
        int axis = 0;
        if (distance[1] < distance[axis]) axis = 1;
        if (distance[2] < distance[axis]) axis = 2;
        if (axis == 0) {
            return new Vec3(away.x >= 0.0 ? box.maxX + 1.0e-4 : box.minX - 1.0e-4, point.y, point.z);
        }
        if (axis == 1) {
            return new Vec3(point.x, away.y >= 0.0 ? box.maxY + 1.0e-4 : box.minY - 1.0e-4, point.z);
        }
        return new Vec3(point.x, point.y, away.z >= 0.0 ? box.maxZ + 1.0e-4 : box.minZ - 1.0e-4);
    }

    private static Vec3 safeNormal(Vec3 normal) {
        return normal.lengthSqr() > 1.0e-6 ? normal.normalize() : new Vec3(0.0, -1.0, 0.0);
    }
}
