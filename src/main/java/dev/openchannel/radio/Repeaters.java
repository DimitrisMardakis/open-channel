package dev.openchannel.radio;

import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.signal.Relay;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;

public final class Repeaters {
    public record Start<S>(S source, Frequency frequency, Relay.Reach reach, float pitch, List<AudioStep> audio,
                           ScrambleCode code) {
        public Start {
            audio = List.copyOf(audio);
        }

        public Start(S source, Frequency frequency, Relay.Reach reach, float pitch, List<AudioStep> audio) {
            this(source, frequency, reach, pitch, audio, ScrambleCode.NONE);
        }
    }

    public record Carry<S>(S source, SiteCircuits.Translator repeater, float heard, float pitch,
                           List<AudioStep> audio, ScrambleCode code, @Nullable Carry<S> before) {
        public Carry {
            audio = List.copyOf(audio);
        }

        public List<Carry<S>> way() {
            List<Carry<S>> way = new ArrayList<>();
            for (Carry<S> at = this; at != null; at = at.before()) way.add(at);
            return way.reversed();
        }

        public boolean throughAm() {
            for (Carry<S> at = this; at != null; at = at.before()) {
                if (BandPlan.DEFAULT.band(at.repeater().hears()).modulation() == Modulation.AM) return true;
            }
            return false;
        }

        public List<Decoding.Place> interceptors() {
            if (code.isNone()) return List.of();
            if (before == null) return repeater.interceptors();
            List<Decoding.Place> all = new ArrayList<>();
            for (Carry<S> at = this; at != null; at = at.before()) all.addAll(at.repeater().interceptors());
            return all;
        }
    }

    public record Output(ResourceKey<Level> dimension, UUID antenna, Frequency frequency) {}

    private record Offer<S>(int turn, S source, Relay.Ear ear, float heard, float pitch, List<AudioStep> audio,
                            ScrambleCode code, @Nullable Carry<S> before) {}

    private Repeaters() {}

    public static <S> List<Carry<S>> carry(Relay relay, List<Start<S>> starts) {
        if (relay.circuits().translators().isEmpty() || starts.isEmpty()) return List.of();
        PriorityQueue<Offer<S>> queue = new PriorityQueue<>(Comparator
                .comparingDouble((Offer<S> offer) -> -offer.heard())
                .thenComparingInt(Offer::turn));
        int turn = 0;
        for (Start<S> start : starts) {
            for (Relay.Ear ear : relay.earsOn(start.frequency())) {
                float heard = start.reach().at(ear.antenna());
                if (heard > 0f) {
                    queue.add(new Offer<>(turn++, start.source(), ear, heard, start.pitch(), start.audio(),
                            start.code(), null));
                }
            }
        }
        Set<Integer> carried = new HashSet<>();
        List<Carry<S>> out = new ArrayList<>();
        while (!queue.isEmpty()) {
            Offer<S> offer = queue.poll();
            if (!carried.add(offer.ear().order())) continue;
            SiteCircuits.Translator repeater = offer.ear().translator();
            List<AudioStep> audio = new ArrayList<>(offer.audio());
            audio.addAll(repeater.audio());
            Carry<S> carry = new Carry<>(offer.source(), repeater, offer.heard(), offer.pitch() * repeater.pitch(),
                    audio, ScrambleCode.unlockAll(repeater.unlocks(), offer.code()), offer.before());
            out.add(carry);
            List<Relay.Ear> next = relay.earsOn(repeater.sends());
            if (next.isEmpty()) continue;
            Relay.Reach onward = relay.reachOf(repeater);
            for (Relay.Ear ear : next) {
                if (carried.contains(ear.order())) continue;
                float heard = offer.heard() * onward.at(ear.antenna());
                if (heard > 0f) {
                    queue.add(new Offer<>(turn++, offer.source(), ear, heard, carry.pitch(), carry.audio(), carry.code(),
                            carry));
                }
            }
        }
        return out;
    }

    public static List<Link> links(Snapshot snapshot, Relay relay, ResourceKey<Level> dimension, Carry<?> carry) {
        Output from = new Output(dimension, carry.repeater().sendsFrom(), carry.repeater().sends());
        List<Link> links = new ArrayList<>();
        List<Decoding.Place> interceptors = carry.interceptors();
        boolean throughAm = carry.throughAm();
        for (Link link : snapshot.repeaterCache().computeIfAbsent(from,
                output -> linksFrom(snapshot, relay, dimension, carry.repeater()))) {
            List<AudioStep> audio = carry.audio();
            if (!link.audio().isEmpty()) {
                audio = new ArrayList<>(audio);
                audio.addAll(link.audio());
            }
            links.add(new Link(link.receiver(), carry.heard() * link.quality(), carry.pitch() * link.pitch(), audio,
                    link.spareDb(), carry.code(), interceptors, throughAm));
        }
        return links;
    }

    private static List<Link> linksFrom(Snapshot snapshot, Relay relay, ResourceKey<Level> dimension,
                                        SiteCircuits.Translator repeater) {
        Frequency sends = repeater.sends();
        List<RadioDevice> radios = snapshot.byFrequency().getOrDefault(sends, List.of());
        if (radios.isEmpty()) return List.of();
        Relay.Reach onward = relay.reachOf(repeater);
        List<Link> links = new ArrayList<>();
        for (RadioDevice to : radios) {
            if (!to.receives() || !to.dimension().equals(dimension)) continue;
            Relay.Arrival arrival = relay.bestArrival(onward, to.position(),
                    mast -> snapshot.losses().entryLossDb(to, mast) - to.gainDb(), sends);
            if (arrival.quality() <= 0f) continue;
            SiteCircuits.Effect sites = relay.circuits().across(arrival.hops(), sends, snapshot.signal());
            links.add(new Link(to, arrival.quality(), sites.pitch(), sites.audio(), arrival.spareDb()));
        }
        return links;
    }
}
