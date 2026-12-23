package dev.openchannel.voice;

import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Modulation;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public final class AudioRouting {
    public record SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                                Set<UUID> listeners, float pitch, List<AudioStep> audio, Modulation modulation,
                                boolean garbled) {
        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch, List<AudioStep> audio) {
            this(radioId, dimension, position, quality, listeners, pitch, audio, Modulation.FM, false);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch, Modulation modulation) {
            this(radioId, dimension, position, quality, listeners, pitch, List.of(), modulation, false);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch) {
            this(radioId, dimension, position, quality, listeners, pitch, List.of(), Modulation.FM, false);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners) {
            this(radioId, dimension, position, quality, listeners, 1.0f, List.of(), Modulation.FM, false);
        }
    }

    public record Plan(Map<UUID, Float> inEar, Map<UUID, Float> inEarPitch,
                       Map<UUID, Modulation> inEarModulation, Map<UUID, List<AudioStep>> inEarAudio,
                       Map<UUID, Float> inEarSpareDb, Set<UUID> inEarGarbled, List<SpeakerOutput> speakers) {
        public static final Plan NOTHING = new Plan(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Set.of(),
                List.of());

        public Plan(Map<UUID, Float> inEar, Map<UUID, Float> inEarPitch,
                    Map<UUID, List<AudioStep>> inEarAudio, List<SpeakerOutput> speakers) {
            this(inEar, inEarPitch, Map.of(), inEarAudio, Map.of(), Set.of(), speakers);
        }

        public Plan(Map<UUID, Float> inEar, Map<UUID, Float> inEarPitch, List<SpeakerOutput> speakers) {
            this(inEar, inEarPitch, Map.of(), Map.of(), Map.of(), Set.of(), speakers);
        }

        public Plan(Map<UUID, Float> inEar, List<SpeakerOutput> speakers) {
            this(inEar, Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), speakers);
        }

        public boolean isEmpty() {
            return inEar.isEmpty() && speakers.isEmpty();
        }
    }

    private record PlanCache(Snapshot snapshot, double hearingDistance, Map<UUID, Plan> plans) {}

    private static final AtomicReference<PlanCache> CACHE =
            new AtomicReference<>(new PlanCache(Snapshot.EMPTY, 0, new ConcurrentHashMap<>()));

    private AudioRouting() {}

    public static Plan planFor(Snapshot snapshot, UUID speaker, double hearingDistance) {
        PlanCache cache = CACHE.get();
        if (cache.snapshot() != snapshot || cache.hearingDistance() != hearingDistance) {
            PlanCache fresh = new PlanCache(snapshot, hearingDistance, new ConcurrentHashMap<>());
            cache = CACHE.compareAndSet(cache, fresh) ? fresh : CACHE.get();
            if (cache.snapshot() != snapshot || cache.hearingDistance() != hearingDistance) {
                return plan(snapshot, speaker, hearingDistance);
            }
        }
        return cache.plans().computeIfAbsent(speaker, id -> plan(snapshot, id, hearingDistance));
    }

    public static Plan plan(Snapshot snapshot, UUID speaker, double hearingDistance) {
        return fromLinks(snapshot, snapshot.linksOf(speaker), speaker, hearingDistance);
    }

    public static Plan fromLinks(Snapshot snapshot, List<Link> links, UUID speaker, double hearingDistance) {
        if (links.isEmpty()) return Plan.NOTHING;

        double hearingSquared = hearingDistance * hearingDistance;
        Map<UUID, Link> inEarLink = new HashMap<>();
        List<SpeakerOutput> speakers = new ArrayList<>();
        for (Link link : links) {
            var radio = link.receiver();
            if (radio.holder() != null) {
                inEarLink.merge(radio.holder(), link, Link::better);
                continue;
            }
            Set<UUID> listeners = new HashSet<>();
            for (Listener listener : snapshot.listeners()) {
                if (listener.player().equals(speaker)) continue;
                if (!listener.dimension().equals(radio.dimension())) continue;
                if (listener.position().distanceToSqr(radio.position()) > hearingSquared) continue;
                listeners.add(listener.player());
            }
            if (!listeners.isEmpty()) {
                speakers.add(new SpeakerOutput(radio.id(), radio.dimension(), radio.position(), link.quality(),
                        Set.copyOf(listeners), link.pitch(), link.audio(), modulationOf(link), link.garbled()));
            }
        }
        Map<UUID, Float> inEar = new HashMap<>();
        Map<UUID, Float> inEarPitch = new HashMap<>();
        Map<UUID, Modulation> inEarModulation = new HashMap<>();
        Map<UUID, Float> inEarSpareDb = new HashMap<>();
        Map<UUID, List<AudioStep>> inEarAudio = new HashMap<>();
        Set<UUID> inEarGarbled = new HashSet<>();
        inEarLink.forEach((holder, link) -> {
            inEar.put(holder, link.quality());
            inEarPitch.put(holder, link.pitch());
            inEarSpareDb.put(holder, link.spareDb());
            inEarModulation.put(holder, modulationOf(link));
            if (!link.audio().isEmpty()) inEarAudio.put(holder, link.audio());
            if (link.garbled()) inEarGarbled.add(holder);
        });
        return new Plan(Map.copyOf(inEar), Map.copyOf(inEarPitch), Map.copyOf(inEarModulation),
                Map.copyOf(inEarAudio), Map.copyOf(inEarSpareDb), Set.copyOf(inEarGarbled), List.copyOf(speakers));
    }

    private static Modulation modulationOf(Link link) {
        return BandPlan.DEFAULT.band(link.receiver().frequency()).modulation();
    }
}
