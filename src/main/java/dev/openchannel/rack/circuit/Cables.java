package dev.openchannel.rack.circuit;

import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.Port;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class Cables {
    private Cables() {}

    public record Plug(Wire.End end, @Nullable Port port) {
        public boolean module() {
            return end.module();
        }

        @Nullable
        public ModuleNode.Id node() {
            return end.node();
        }

        public boolean is(ModuleNode.Id node, @Nullable Port port) {
            return node.equals(end.node()) && port != null && port.equals(this.port);
        }
    }

    public static boolean touches(Wire wire, ModuleNode.Id node, Port port) {
        return (port.sendsOut() && wire.from().equals(Wire.End.of(node, port.out())))
                || (port.takesIn() && wire.to().equals(Wire.End.of(node, port.in())));
    }

    public static List<Wire> at(List<Wire> wires, ModuleNode.Id node, Port port) {
        List<Wire> out = new ArrayList<>();
        for (Wire wire : wires) {
            if (touches(wire, node, port)) out.add(wire);
        }
        return out;
    }

    public static Plug otherEnd(Wire wire, ModuleNode.Id node, Port port,
                                Function<ModuleNode.Id, @Nullable ModuleBehaviour> behaviours) {
        boolean leaving = port.sendsOut() && wire.from().equals(Wire.End.of(node, port.out()));
        Wire.End far = leaving ? wire.to() : wire.from();
        if (!far.module()) return new Plug(far, null);
        ModuleBehaviour behaviour = behaviours.apply(far.node());
        if (behaviour == null) return new Plug(far, null);
        return new Plug(far, leaving ? behaviour.input(far.port()) : behaviour.output(far.port()));
    }

    public static List<Plug> across(List<Wire> wires, ModuleNode.Id node, Port port,
                                    Function<ModuleNode.Id, @Nullable ModuleBehaviour> behaviours) {
        List<Plug> out = new ArrayList<>();
        for (Wire wire : at(wires, node, port)) out.add(otherEnd(wire, node, port, behaviours));
        return out;
    }
}
