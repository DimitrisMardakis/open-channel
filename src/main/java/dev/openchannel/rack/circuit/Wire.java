package dev.openchannel.rack.circuit;

import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public record Wire(End from, End to, Feeder coax, List<BlockPos> over, @Nullable DyeColor colour) {
    private static final Comparator<End> END_ORDER = Comparator.<End>comparingLong(end -> end.at() == null
                    ? Long.MIN_VALUE : end.at().asLong())
            .thenComparingInt(end -> end.module() ? end.node().bay() : end.isAntenna() ? -1 : -2)
            .thenComparingInt(End::port);
    public static final Comparator<Wire> ORDER = Comparator.comparing(Wire::from, END_ORDER)
            .thenComparing(Wire::to, END_ORDER)
            .thenComparing(Wire::coax)
            .thenComparing(Wire::over, (a, b) -> {
                for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
                    if (!a.get(i).equals(b.get(i))) return a.get(i).compareTo(b.get(i));
                }
                return Integer.compare(a.size(), b.size());
            });

    public Wire {
        over = over.stream().map(BlockPos::immutable).toList();
    }

    public record End(@Nullable ModuleNode.Id node, int port, @Nullable BlockPos antenna, @Nullable BlockPos station) {
        public static final End SITE = new End(null, 0, null, null);

        public End {
            if (node != null) {
                antenna = null;
                station = null;
            }
            if (antenna != null) {
                antenna = antenna.immutable();
                port = 0;
                station = null;
            }
            if (station != null) {
                station = station.immutable();
                port = 0;
            }
        }

        public static End of(ModuleNode.Id node, int port) {
            return new End(node, port, null, null);
        }

        public static End antennaAt(BlockPos base) {
            return new End(null, 0, base, null);
        }

        public static End stationAt(BlockPos station) {
            return new End(null, 0, null, station);
        }

        @Nullable
        public BlockPos at() {
            return module() ? node.rack() : isAntenna() ? antenna : station;
        }

        public boolean site() {
            return node == null && antenna == null && station == null;
        }

        public boolean module() {
            return node != null;
        }

        public boolean isAntenna() {
            return antenna != null;
        }

        public boolean isStation() {
            return station != null;
        }
    }

    public static Wire of(End from, End to) {
        return new Wire(from, to, Feeder.NONE, List.of(), null);
    }

    public static Wire coax(End from, End to, Feeder tier) {
        return new Wire(from, to, tier, List.of(), null);
    }

    public Wire over(List<BlockPos> anchors) {
        return new Wire(from, to, coax, anchors, colour);
    }

    public Wire coloured(@Nullable DyeColor colour) {
        return new Wire(from, to, coax, over, colour);
    }

    public Wire plain() {
        return colour == null ? this : coloured(null);
    }

    public Wire without(BlockPos anchor) {
        return over(over.stream().filter(at -> !at.equals(anchor)).toList());
    }

    public List<BlockPos> stops() {
        List<BlockPos> stops = new ArrayList<>(over.size() + 2);
        stops.add(from.at());
        stops.addAll(over);
        stops.add(to.at());
        return stops;
    }

    public boolean isCoax() {
        return coax != Feeder.NONE;
    }

    public boolean isLandline() {
        return !isCoax() && (from.isAntenna() || to.isAntenna());
    }

    public boolean touchesAntenna(BlockPos base) {
        return base.equals(from.antenna()) || base.equals(to.antenna());
    }

    public boolean fromStation(BlockPos station) {
        return station.equals(from.station());
    }
}
