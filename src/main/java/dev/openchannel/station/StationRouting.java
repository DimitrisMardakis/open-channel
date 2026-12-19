package dev.openchannel.station;

import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.signal.Relay;
import dev.openchannel.voice.AudioRouting;

import java.util.ArrayList;
import java.util.List;

public final class StationRouting {
    private StationRouting() {}

    public static AudioRouting.Plan whoHears(Snapshot snapshot, Station station, double hearingDistance) {
        return AudioRouting.fromLinks(snapshot, receivers(snapshot, station), station.id(), hearingDistance);
    }

    public static List<Link> receivers(Snapshot snapshot, Station station) {
        if (!station.playing() || station.site() == null) return List.of();
        Relay relay = snapshot.relays().get(station.dimension());
        if (relay == null || relay.isEmpty()) return List.of();
        Relay.Reach reach = relay.reachFromSiteWithPath(station.site().siteId(), station.frequency(),
                station.site().lossDb());
        List<Link> links = new ArrayList<>();
        for (RadioDevice to : snapshot.byFrequency().getOrDefault(station.frequency(), List.of())) {
            if (!to.receives() || !to.dimension().equals(station.dimension())) continue;
            Relay.Arrival arrival = relay.bestArrival(reach, to.position(),
                    mast -> snapshot.losses().entryLossDb(to, mast) - to.gainDb(), station.frequency());
            if (arrival.quality() <= 0f) continue;
            SiteCircuits.Effect sites = relay.circuits().through(arrival.sites(), station.frequency(), snapshot.signal());
            links.add(new Link(to, arrival.quality(), sites.pitch(), sites.audio()));
        }
        return links;
    }
}
