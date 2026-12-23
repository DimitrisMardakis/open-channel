package dev.openchannel.cable;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public record CableRoute(CableSocket start, List<Vec3> holds, CableSocket end) {
    public CableRoute {
        holds = List.copyOf(holds);
    }

    public static CableRoute direct(CableSocket start, CableSocket end) {
        return new CableRoute(start, List.of(), end);
    }

    public List<Vec3> stops() {
        List<Vec3> stops = new ArrayList<>(holds.size() + 2);
        stops.add(start.at());
        stops.addAll(holds);
        stops.add(end.at());
        return stops;
    }
}
