package dev.openchannel.cable;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public record CableRoute(CableSocket start, List<CableDrum> drums, CableSocket end) {
    public CableRoute {
        drums = List.copyOf(drums);
    }

    public static CableRoute direct(CableSocket start, CableSocket end) {
        return new CableRoute(start, List.of(), end);
    }

    public List<Vec3> ends() {
        return List.of(start.at(), end.at());
    }

    public List<Vec3> stops() {
        List<Vec3> stops = new ArrayList<>(drums.size() + 2);
        stops.add(start.at());
        for (CableDrum drum : drums) stops.add(drum.axis());
        stops.add(end.at());
        return stops;
    }
}
