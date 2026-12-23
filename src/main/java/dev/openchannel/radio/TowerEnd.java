package dev.openchannel.radio;

import dev.openchannel.rack.circuit.ModuleNode;

import java.util.List;

public record TowerEnd(ModuleNode.Id landlineRack, boolean answers, List<Frequency> sends, List<Frequency> receives) {
    public TowerEnd {
        sends = List.copyOf(sends);
        receives = List.copyOf(receives);
    }

    public boolean uses(Frequency frequency) {
        return sends.contains(frequency) || receives.contains(frequency);
    }

    public boolean silent() {
        return sends.isEmpty() && receives.isEmpty();
    }
}
