package dev.openchannel.rack.circuit;

import org.jetbrains.annotations.Nullable;

public record Wire(End from, End to) {
    public record End(@Nullable ModuleNode.Id node, int port) {
        public static final End SITE = new End(null, 0);

        public static End of(ModuleNode.Id node, int port) {
            return new End(node, port);
        }

        public boolean site() {
            return node == null;
        }
    }

    public static Wire of(End from, End to) {
        return new Wire(from, to);
    }
}
