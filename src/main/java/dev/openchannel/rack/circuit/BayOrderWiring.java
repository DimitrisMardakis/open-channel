package dev.openchannel.rack.circuit;

import java.util.ArrayList;
import java.util.List;

public final class BayOrderWiring implements SiteWiring {
    public static final BayOrderWiring INSTANCE = new BayOrderWiring();

    private BayOrderWiring() {}

    @Override
    public List<Wire> wire(Layout layout) {
        List<Wire> wires = new ArrayList<>();
        Wire.End from = Wire.End.SITE;
        for (ModuleNode node : layout.nodes()) {
            wires.add(Wire.of(from, Wire.End.of(node.id(), 0)));
            from = Wire.End.of(node.id(), 0);
        }
        wires.add(Wire.of(from, Wire.End.SITE));
        return wires;
    }
}
