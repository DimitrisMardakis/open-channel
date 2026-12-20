package dev.openchannel.station;

import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.RackSignal;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.signal.Relay;
import dev.openchannel.voice.AudioRouting;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class StationRouting {
    private StationRouting() {}

    public record Feed(Set<UUID> antennas, ModuleChain chain, List<AudioStep> audio) {
        public static final Feed NONE = new Feed(Set.of(), ModuleChain.EMPTY, List.of());

        public Feed {
            antennas = Set.copyOf(antennas);
            audio = List.copyOf(audio);
        }
    }

    public static AudioRouting.Plan whoHears(Snapshot snapshot, Station station, double hearingDistance) {
        return whoHears(snapshot, station, Feed.NONE, hearingDistance);
    }

    public static List<Link> receivers(Snapshot snapshot, Station station) {
        return receivers(snapshot, station, Feed.NONE);
    }

    public static AudioRouting.Plan whoHears(Snapshot snapshot, Station station, Feed feed, double hearingDistance) {
        return AudioRouting.fromLinks(snapshot, receivers(snapshot, station, feed), station.id(), hearingDistance);
    }

    public static List<Link> receivers(Snapshot snapshot, Station station, Feed feed) {
        if (!station.playing() || station.site() == null || feed.antennas().isEmpty()) return List.of();
        Relay relay = snapshot.relays().get(station.dimension());
        if (relay == null || relay.isEmpty()) return List.of();
        RackSignal clear = feed.chain().run(RackSignal.of(station.frequency(),
                snapshot.signal().modulation(station.frequency()), snapshot.signal().clearMarginDb()));
        if (clear == null) return List.of();
        Relay.Reach reach = relay.reachFromAntennasWithPath(feed.antennas(), station.frequency(),
                station.site().lossDb());
        List<Link> links = new ArrayList<>();
        for (RadioDevice to : snapshot.byFrequency().getOrDefault(station.frequency(), List.of())) {
            if (!to.receives() || !to.dimension().equals(station.dimension())) continue;
            Relay.Arrival arrival = relay.bestArrival(reach, to.position(),
                    mast -> snapshot.losses().entryLossDb(to, mast) - to.gainDb(), station.frequency());
            if (arrival.quality() <= 0f) continue;
            SiteCircuits.Effect sites = relay.circuits().through(arrival.sites(), station.frequency(), snapshot.signal());
            List<AudioStep> audio = new ArrayList<>(feed.audio());
            audio.addAll(sites.audio());
            links.add(new Link(to, arrival.quality(), sites.pitch() * clear.pitch(), audio));
        }
        return links;
    }
}
