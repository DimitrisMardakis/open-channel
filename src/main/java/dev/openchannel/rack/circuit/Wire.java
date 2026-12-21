package dev.openchannel.rack.circuit;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

public record Wire(End from, End to) {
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
        return new Wire(from, to);
    }

    public boolean touchesAntenna(BlockPos base) {
        return base.equals(from.antenna()) || base.equals(to.antenna());
    }

    public boolean fromStation(BlockPos station) {
        return station.equals(from.station());
    }
}
