package dev.openchannel.station;

import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.RackSignal;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.radio.Repeaters;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.signal.Relay;
import dev.openchannel.voice.AudioRouting;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class StationRouting {
    private StationRouting() {}

    public record Feed(Set<UUID> antennas, ModuleChain chain, List<AudioStep> audio, ScrambleCode code) {
        public static final Feed NONE = new Feed(Set.of(), ModuleChain.EMPTY, List.of());

        public Feed {
            antennas = Set.copyOf(antennas);
            audio = List.copyOf(audio);
        }

        public Feed(Set<UUID> antennas, ModuleChain chain, List<AudioStep> audio) {
            this(antennas, chain, audio, ScrambleCode.NONE);
        }
    }

    public record Airing(Station station, Feed feed) {}

    public record Programme(Station station, List<Link> links) {}

    public static List<Programme> programmes(Snapshot snapshot, List<Station> playing, List<Airing> airings) {
        Map<UUID, List<Link>> heard = everywhere(snapshot, airings);
        return playing.stream().map(station -> new Programme(station, heard.getOrDefault(station.id(), List.of())))
                .toList();
    }

    public static Map<UUID, List<Link>> everywhere(Snapshot snapshot, List<Airing> airings) {
        Map<UUID, Map<UUID, Link>> best = new LinkedHashMap<>();
        Map<ResourceKey<Level>, List<Repeaters.Start<UUID>>> starts = new HashMap<>();
        for (Airing airing : airings) {
            Map<UUID, Link> heard = best.computeIfAbsent(airing.station().id(), id -> new LinkedHashMap<>());
            for (Link link : receivers(snapshot, airing.station(), airing.feed())) keepBetter(heard, link);
            if (!airing.station().sounding()) continue;
            Repeaters.Start<UUID> start = startOf(snapshot, airing);
            if (start != null) starts.computeIfAbsent(airing.station().dimension(), at -> new ArrayList<>()).add(start);
        }
        starts.forEach((dimension, sending) -> {
            Relay relay = snapshot.relays().get(dimension);
            for (Repeaters.Carry<UUID> carry : Repeaters.carry(relay, sending)) {
                for (Link link : Repeaters.links(snapshot, relay, dimension, carry)) {
                    keepBetter(best.get(carry.source()), link);
                }
            }
        });
        Map<UUID, List<Link>> out = new LinkedHashMap<>();
        best.forEach((station, links) -> out.put(station, List.copyOf(links.values())));
        return out;
    }

    private static void keepBetter(Map<UUID, Link> links, Link link) {
        links.merge(link.receiver().id(), link, Link::better);
    }

    @Nullable
    private static Repeaters.Start<UUID> startOf(Snapshot snapshot, Airing airing) {
        Station station = airing.station();
        Relay relay = snapshot.relays().get(station.dimension());
        if (relay == null || relay.earsOn(station.frequency()).isEmpty()) return null;
        return sendingOf(snapshot, airing);
    }

    @Nullable
    public static Repeaters.Start<UUID> sendingOf(Snapshot snapshot, Airing airing) {
        Station station = airing.station();
        Feed feed = airing.feed();
        Relay relay = snapshot.relays().get(station.dimension());
        if (relay == null || relay.isEmpty() || station.site() == null || feed.antennas().isEmpty()) return null;
        RackSignal clear = clearOf(snapshot, station, feed);
        if (clear == null) return null;
        return new Repeaters.Start<>(station.id(), station.frequency(), relay.reachFromAntennasWithPath(feed.antennas(),
                station.frequency(), station.site().lossDb()), clear.pitch(), feed.audio(), feed.code());
    }

    @Nullable
    private static RackSignal clearOf(Snapshot snapshot, Station station, Feed feed) {
        return feed.chain().run(RackSignal.of(station.frequency(),
                snapshot.signal().modulation(station.frequency()), snapshot.signal().clearMarginDb()));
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
        RackSignal clear = clearOf(snapshot, station, feed);
        if (clear == null) return List.of();
        Relay.Reach reach = relay.reachFromAntennasWithPath(feed.antennas(), station.frequency(),
                station.site().lossDb());
        List<Link> links = new ArrayList<>();
        for (RadioDevice to : snapshot.byFrequency().getOrDefault(station.frequency(), List.of())) {
            if (!to.receives() || !to.dimension().equals(station.dimension())) continue;
            Relay.Arrival arrival = relay.bestArrival(reach, to.position(),
                    mast -> snapshot.losses().entryLossDb(to, mast) - to.gainDb(), station.frequency());
            if (arrival.quality() <= 0f) continue;
            SiteCircuits.Effect sites = relay.circuits().across(arrival.hops(), station.frequency(), snapshot.signal());
            List<AudioStep> audio = new ArrayList<>(feed.audio());
            audio.addAll(sites.audio());
            links.add(new Link(to, arrival.quality(), sites.pitch() * clear.pitch(), audio, arrival.spareDb(),
                    feed.code()));
        }
        return links;
    }
}
