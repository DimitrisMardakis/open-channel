package dev.openchannel.cable;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.signal.Feeder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class AnchorRows {
    public static final double DRUM_HEIGHT = 8.6;
    public static final double DRUM = 3.4;
    private static final double WIDE = 13.4;
    private static final double DEEP = 6.8;
    private static final double GAP = 0.4;
    private static final double WIDEST_GAP = 3;
    private static final double NARROWER = 0.2;
    private static final double ELBOW = 0.5;
    private static final double LEAST_LEAN = 0.3;
    static final double MOST_LEAN = 1.6;
    private static final double OFF_THE_FLOOR = 0.005;

    public record Spot(double across, double out, double lean) {
        public Spot(double across, double out) {
            this(across, out, MOST_LEAN);
        }
    }

    private record Row(List<Wire> wires, double wide, double deep) {}

    private AnchorRows() {}

    public static double pixels(Feeder coax) {
        return switch (coax) {
            case NONE -> 1.5;
            case THIN -> 2;
            case SHIELDED -> 3;
            case HARDLINE -> 4;
        };
    }

    private static List<Row> rows(Collection<Wire> wires) {
        List<Row> rows = rows(wires, WIDE);
        for (double wide = WIDE - NARROWER; rows.size() > 1 && wide > 0; wide -= NARROWER) {
            List<Row> narrower = rows(wires, wide);
            if (narrower.size() > rows.size()) break;
            rows = narrower;
        }
        return rows;
    }

    private static List<Row> rows(Collection<Wire> wires, double most) {
        List<Row> rows = new ArrayList<>();
        List<Wire> row = new ArrayList<>();
        double wide = 0, deep = 0;
        for (Wire wire : wires.stream().sorted(Wire.ORDER).toList()) {
            double pixels = pixels(wire.coax());
            if (!row.isEmpty() && wide + GAP + pixels > most) {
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

    private static double squeeze(List<Row> rows) {
        double squeeze = 1, out = 0;
        for (Row row : rows) {
            if (out > 0) squeeze = Math.min(squeeze, (DEEP - row.deep()) / out);
            out += row.deep() + GAP;
        }
        return squeeze;
    }

    public static boolean fits(Collection<Wire> wires) {
        double filled = 0;
        for (Wire wire : wires) filled += 1.0 / OpenChannelConfig.anchorCables(wire.coax());
        return filled <= 1 + 1.0e-6;
    }

    private static Vec3 along(Direction.Axis bar) {
        return Vec3.atLowerCornerOf(Direction.get(Direction.AxisDirection.POSITIVE, bar).getNormal());
    }

    private static double lean(double room) {
        return Mth.clamp(Math.sqrt(Math.max(0, room * room - 1)), LEAST_LEAN, MOST_LEAN);
    }

    private static double lean(Wire wire, BlockPos anchor, Vec3 along) {
        List<BlockPos> stops = wire.stops();
        int at = stops.lastIndexOf(anchor);
        Vec3 here = Vec3.atCenterOf(anchor);
        return Vec3.atCenterOf(stops.get(at - 1)).subtract(here).normalize()
                .add(Vec3.atCenterOf(stops.get(at + 1)).subtract(here).normalize()).dot(along);
    }

    private static List<Row> stacked(List<Row> rows, BlockPos anchor, Vec3 along) {
        List<Wire> all = new ArrayList<>();
        for (Row row : rows) all.addAll(row.wires());
        if (rows.size() < 2 || all.stream().mapToDouble(wire -> pixels(wire.coax())).distinct().count() > 1) return rows;
        all.sort(Comparator.comparingDouble(wire -> lean(wire, anchor, along)));
        double pixels = pixels(all.getFirst().coax());
        List<Row> stacked = new ArrayList<>();
        for (int first = 0; first < rows.size(); first++) {
            List<Wire> row = new ArrayList<>();
            for (int i = first; i < all.size(); i += rows.size()) row.add(all.get(i));
            stacked.add(new Row(row, row.size() * (pixels + GAP) - GAP, pixels));
        }
        return stacked;
    }

    public static CableDrum drum(BlockPos anchor, Direction facing, Direction.Axis bar, Spot spot) {
        Vec3 out = Vec3.atLowerCornerOf(facing.getNormal()), along = along(bar);
        Vec3 axis = Vec3.atCenterOf(anchor).add(out.scale(DRUM_HEIGHT / 16 - 0.5)).add(along.scale(spot.across()));
        double rest = facing == Direction.UP ? DRUM_HEIGHT / 16 - spot.out() - OFF_THE_FLOOR : 0;
        return new CableDrum(axis, along, out, DRUM / 32 + spot.out(), rest, spot.lean());
    }

    public static Map<Wire, Spot> spots(BlockPos anchor, Direction.Axis bar, Collection<Wire> wires) {
        List<Row> rows = stacked(rows(wires), anchor, along(bar));
        Map<Wire, Spot> spots = new HashMap<>();
        Vec3 along = along(bar);
        double squeeze = squeeze(rows), out = 0;
        for (Row row : rows) {
            int gaps = row.wires().size() - 1;
            double more = gaps == 0 ? 0 : Math.min(WIDEST_GAP - GAP, (WIDE - row.wide()) / gaps);
            double across = -(row.wide() + more * gaps) / 2;
            List<Wire> beside = new ArrayList<>(row.wires());
            beside.sort(Comparator.comparingDouble(wire -> lean(wire, anchor, along)));
            for (Wire wire : beside) {
                double pixels = pixels(wire.coax());
                spots.put(wire, new Spot((across + pixels / 2.0) / 16, (out * squeeze + pixels / 2.0) / 16,
                        lean((row.deep() + GAP + more) / (row.deep() + ELBOW))));
                across += pixels + GAP + more;
            }
            out += row.deep() + GAP;
        }
        return spots;
    }
}
