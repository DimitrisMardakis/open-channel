package dev.openchannel.rack.circuit;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

public record Wire(End from, End to) {
    public record End(@Nullable ModuleNode.Id node, int port, @Nullable BlockPos antenna) {
        public static final End SITE = new End(null, 0, null);

        public End {
            if (node != null) antenna = null;
            if (antenna != null) {
                antenna = antenna.immutable();
                port = 0;
            }
        }

        public static End of(ModuleNode.Id node, int port) {
            return new End(node, port, null);
        }

        public static End antennaAt(BlockPos base) {
            return new End(null, 0, base);
        }

        public boolean site() {
            return node == null && antenna == null;
        }

        public boolean module() {
            return node != null;
        }

        public boolean isAntenna() {
            return antenna != null;
        }
    }

    public static Wire of(End from, End to) {
        return new Wire(from, to);
    }

    public boolean touchesAntenna(BlockPos base) {
        return base.equals(from.antenna()) || base.equals(to.antenna());
    }
}
