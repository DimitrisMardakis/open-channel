package dev.openchannel.cable;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.signal.Feeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class AnchorRows {
    public static final double DEPTH = 5.5;
    private static final double WIDE = 14;
    private static final double DEEP = 9;
    private static final double GAP = 0.5;
    private static final double EIGHTH = Math.PI / 4;

    public record Spot(double across, double out) {}

    private record Row(List<Wire> wires, double wide, double deep) {}

    private AnchorRows() {}

    public static int pixels(Feeder coax) {
        return switch (coax) {
            case NONE, THIN -> 2;
            case SHIELDED -> 3;
            case HARDLINE -> 4;
        };
    }

    private static List<Row> rows(Collection<Wire> wires) {
        List<Row> rows = new ArrayList<>();
        List<Wire> row = new ArrayList<>();
        double wide = 0, deep = 0;
        for (Wire wire : wires.stream().sorted(Wire.ORDER).toList()) {
            int pixels = pixels(wire.coax());
            if (!row.isEmpty() && wide + GAP + pixels > WIDE) {
                rows.add(new Row(row, wide, deep));
                row = new ArrayList<>();
                wide = 0;
                deep = 0;
            }
            wide += row.isEmpty() ? pixels : GAP + pixels;
            deep = Math.max(deep, pixels);
            row.add(wire);
        }
        if (!row.isEmpty()) rows.add(new Row(row, wide, deep));
        return rows;
    }

    private static double deep(List<Row> rows) {
        return rows.stream().mapToDouble(Row::deep).sum() + GAP * Math.max(0, rows.size() - 1);
    }

    public static boolean fits(Collection<Wire> wires) {
        double filled = 0;
        for (Wire wire : wires) filled += 1.0 / OpenChannelConfig.anchorCables(wire.coax());
        return filled <= 1 + 1.0e-6;
    }

    private static Vec3 way(Wire wire, BlockPos anchor, Direction facing) {
        List<BlockPos> stops = wire.stops();
        int at = stops.lastIndexOf(anchor);
        Vec3 here = Vec3.atCenterOf(anchor);
        Vec3 in = flat(here.subtract(Vec3.atCenterOf(stops.get(at - 1))), facing);
        Vec3 on = flat(Vec3.atCenterOf(stops.get(at + 1)).subtract(here), facing);
        Vec3 way = in.add(on);
        return way.lengthSqr() < 1.0e-3 ? on : way.normalize();
    }

    private static Vec3 flat(Vec3 way, Direction facing) {
        Vec3 out = Vec3.atLowerCornerOf(facing.getNormal());
        return way.subtract(out.scale(way.dot(out))).normalize();
    }

    private static Vec3 across(BlockPos anchor, Direction facing, Collection<Wire> wires) {
        Vec3 out = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 u = facing.getAxis() == Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0), v = out.cross(u);
        double cos = 0, sin = 0;
        Vec3 first = null;
        for (Wire wire : wires.stream().sorted(Wire.ORDER).toList()) {
            Vec3 way = way(wire, anchor, facing);
            if (way.lengthSqr() < 0.5) continue;
            if (first == null) first = way;
            double angle = 2 * Math.atan2(way.dot(v), way.dot(u));
            cos += Math.cos(angle);
            sin += Math.sin(angle);
        }
        if (first == null) return u;
        double angle = Math.round(Math.atan2(sin, cos) / 2 / EIGHTH) * EIGHTH;
        Vec3 along = u.scale(Math.cos(angle)).add(v.scale(Math.sin(angle)));
        if (along.dot(first) < -1.0e-6) along = along.reverse();
        return along.cross(out);
    }

    public static Vec3 hold(BlockPos anchor, Direction facing, Collection<Wire> wires, Spot spot) {
        Vec3 out = Vec3.atLowerCornerOf(facing.getNormal());
        return Vec3.atCenterOf(anchor).add(out.scale(spot.out() - 0.5))
                .add(across(anchor, facing, wires).scale(spot.across()));
    }

    public static Map<Wire, Spot> spots(Collection<Wire> wires) {
        List<Row> rows = rows(wires);
        Map<Wire, Spot> spots = new HashMap<>();
        double deep = deep(rows), squeeze = Math.min(1, DEEP / deep), out = -deep / 2;
        for (Row row : rows) {
            double across = -row.wide() / 2;
            for (Wire wire : row.wires()) {
                int pixels = pixels(wire.coax());
                spots.put(wire, new Spot((across + pixels / 2.0) / 16, (DEPTH + (out + row.deep() / 2) * squeeze) / 16));
                across += pixels + GAP;
            }
            out += row.deep() + GAP;
        }
        return spots;
    }
}
