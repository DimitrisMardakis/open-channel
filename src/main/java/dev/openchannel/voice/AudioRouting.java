package dev.openchannel.voice;

import dev.openchannel.radio.Decoding;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.radio.Pickup;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.SoundMode;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;

public final class AudioRouting {
    public record SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                                Set<UUID> listeners, float pitch, List<AudioStep> audio, SoundMode sound,
                                boolean garbled, ScrambleCode code, List<Decoding.Place> interceptors,
                                float loudness) {
        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch, List<AudioStep> audio, SoundMode sound,
                             boolean garbled, ScrambleCode code, List<Decoding.Place> interceptors) {
            this(radioId, dimension, position, quality, listeners, pitch, audio, sound, garbled, code, interceptors, 1f);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch, List<AudioStep> audio, SoundMode sound,
                             boolean garbled, ScrambleCode code) {
            this(radioId, dimension, position, quality, listeners, pitch, audio, sound, garbled, code, List.of());
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch, List<AudioStep> audio, SoundMode sound,
                             boolean garbled) {
            this(radioId, dimension, position, quality, listeners, pitch, audio, sound, garbled,
                    ScrambleCode.NONE);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch, List<AudioStep> audio) {
            this(radioId, dimension, position, quality, listeners, pitch, audio, SoundMode.FM, false, ScrambleCode.NONE);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch, SoundMode sound) {
            this(radioId, dimension, position, quality, listeners, pitch, List.of(), sound, false,
                    ScrambleCode.NONE);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners, float pitch) {
            this(radioId, dimension, position, quality, listeners, pitch, List.of(), SoundMode.FM, false,
                    ScrambleCode.NONE);
        }

        public SpeakerOutput(UUID radioId, ResourceKey<Level> dimension, Vec3 position, float quality,
                             Set<UUID> listeners) {
            this(radioId, dimension, position, quality, listeners, 1.0f, List.of(), SoundMode.FM, false,
                    ScrambleCode.NONE);
        }
    }

    public record Plan(Map<UUID, Float> inEar, Map<UUID, Float> inEarPitch,
                       Map<UUID, SoundMode> inEarSound, Map<UUID, List<AudioStep>> inEarAudio,
                       Map<UUID, Float> inEarSpareDb, Set<UUID> inEarGarbled, Map<UUID, Float> inEarVolume,
                       List<SpeakerOutput> speakers,
                       Map<UUID, ScrambleCode> inEarCode, Map<UUID, List<Decoding.Place>> inEarInterceptors,
                       float feedback) {
        public static final Plan NOTHING = new Plan(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Set.of(),
                Map.of(), List.of(), Map.of(), Map.of());

        public Plan(Map<UUID, Float> inEar, Map<UUID, Float> inEarPitch,
                    Map<UUID, SoundMode> inEarSound, Map<UUID, List<AudioStep>> inEarAudio,
                    Map<UUID, Float> inEarSpareDb, Set<UUID> inEarGarbled, Map<UUID, Float> inEarVolume,
                    List<SpeakerOutput> speakers,
                    Map<UUID, ScrambleCode> inEarCode, Map<UUID, List<Decoding.Place>> inEarInterceptors) {
            this(inEar, inEarPitch, inEarSound, inEarAudio, inEarSpareDb, inEarGarbled, inEarVolume, speakers,
                    inEarCode, inEarInterceptors, 0f);
        }

        public Plan withFeedback(float feedback) {
            return new Plan(inEar, inEarPitch, inEarSound, inEarAudio, inEarSpareDb, inEarGarbled, inEarVolume,
                    speakers, inEarCode, inEarInterceptors, feedback);
        }

        public Plan(Map<UUID, Float> inEar, Map<UUID, Float> inEarPitch,
                    Map<UUID, List<AudioStep>> inEarAudio, List<SpeakerOutput> speakers) {
            this(inEar, inEarPitch, Map.of(), inEarAudio, Map.of(), Set.of(), Map.of(), speakers, Map.of(), Map.of());
        }

        public Plan(Map<UUID, Float> inEar, Map<UUID, Float> inEarPitch, List<SpeakerOutput> speakers) {
            this(inEar, inEarPitch, Map.of(), Map.of(), Map.of(), Set.of(), Map.of(), speakers, Map.of(), Map.of());
        }

        public Plan(Map<UUID, Float> inEar, List<SpeakerOutput> speakers) {
            this(inEar, Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), Map.of(), speakers, Map.of(), Map.of());
        }

        public boolean isEmpty() {
            return inEar.isEmpty() && speakers.isEmpty();
        }
    }

    private record Voice(UUID speaker, double reach) {}

    private record PlanCache(Snapshot snapshot, double hearingDistance, Map<UUID, Plan> plans,
                             Map<UUID, List<Link>> links, Map<Voice, Plan> nearby) {
        PlanCache(Snapshot snapshot, double hearingDistance) {
            this(snapshot, hearingDistance, new ConcurrentHashMap<>(), new ConcurrentHashMap<>(),
                    new ConcurrentHashMap<>());
        }
    }

    private static final AtomicReference<PlanCache> CACHE =
            new AtomicReference<>(new PlanCache(Snapshot.EMPTY, 0));

    private AudioRouting() {}

    public static Plan planFor(Snapshot snapshot, UUID speaker, double hearingDistance) {
        return cacheOf(snapshot, hearingDistance).plans().computeIfAbsent(speaker,
                id -> plan(snapshot, id, hearingDistance));
    }

    public static Plan planFor(Snapshot snapshot, UUID speaker, double hearingDistance, double voiceReach,
                               Pickup.Settings settings, Predicate<UUID> talking) {
        PlanCache cache = cacheOf(snapshot, hearingDistance);
        return cache.nearby().computeIfAbsent(new Voice(speaker, voiceReach), voice -> {
            Function<UUID, List<Link>> linksOf = id -> cache.links().computeIfAbsent(id, snapshot::linksOf);
            List<Link> own = linksOf.apply(speaker);
            List<Link> all = Pickup.around(snapshot, own, speaker, voiceReach, settings, talking, linksOf);
            Plan plan = fromLinks(snapshot, all, settings.hearYourself() ? null : speaker, hearingDistance);
            float feedback = Pickup.feedback(snapshot, own, speaker, settings);
            return feedback <= 0f ? plan : plan.withFeedback(feedback);
        });
    }

    public static List<Link> withPickup(Snapshot snapshot, List<Link> links, UUID station, double hearingDistance,
                                        Pickup.Settings settings, Predicate<UUID> talking) {
        PlanCache cache = cacheOf(snapshot, hearingDistance);
        return Pickup.around(snapshot, links, station, 0.0, settings, talking,
                id -> cache.links().computeIfAbsent(id, snapshot::linksOf));
    }

    private static PlanCache cacheOf(Snapshot snapshot, double hearingDistance) {
        PlanCache cache = CACHE.get();
        if (cache.snapshot() == snapshot && cache.hearingDistance() == hearingDistance) return cache;
        PlanCache fresh = new PlanCache(snapshot, hearingDistance);
        if (CACHE.compareAndSet(cache, fresh)) return fresh;
        cache = CACHE.get();
        return cache.snapshot() == snapshot && cache.hearingDistance() == hearingDistance ? cache : fresh;
    }

    public static Plan plan(Snapshot snapshot, UUID speaker, double hearingDistance) {
        return fromLinks(snapshot, snapshot.linksOf(speaker), hearingDistance);
    }

    public static Plan fromLinks(Snapshot snapshot, List<Link> links, double hearingDistance) {
        return fromLinks(snapshot, links, null, hearingDistance);
    }

    public static Plan fromLinks(Snapshot snapshot, List<Link> links, @Nullable UUID leftOut, double hearingDistance) {
        if (links.isEmpty()) return Plan.NOTHING;

        double hearingSquared = hearingDistance * hearingDistance;
        Map<UUID, Link> inEarLink = new HashMap<>();
        List<SpeakerOutput> speakers = new ArrayList<>();
        for (Link raw : links) {
            Link link = lossless(snapshot, raw);
            var radio = link.receiver();
            if (radio.holder() != null) {
                inEarLink.merge(radio.holder(), link, Link::better);
                continue;
            }
            Set<UUID> listeners = new HashSet<>();
            for (Listener listener : snapshot.listeners()) {
                if (listener.player().equals(leftOut)) continue;
                if (!listener.dimension().equals(radio.dimension())) continue;
                if (listener.position().distanceToSqr(radio.position()) > hearingSquared) continue;
                listeners.add(listener.player());
            }
            if (!listeners.isEmpty()) {
                speakers.add(new SpeakerOutput(radio.id(), radio.dimension(), radio.position(), link.quality(),
                        Set.copyOf(listeners), link.pitch(), link.audio(), link.sound(), link.garbled(),
                        link.code(), link.interceptors(), link.loudness()));
            }
        }
        Map<UUID, Float> inEar = new HashMap<>();
        Map<UUID, Float> inEarPitch = new HashMap<>();
        Map<UUID, SoundMode> inEarSound = new HashMap<>();
        Map<UUID, Float> inEarSpareDb = new HashMap<>();
        Map<UUID, List<AudioStep>> inEarAudio = new HashMap<>();
        Map<UUID, Float> inEarVolume = new HashMap<>();
        Set<UUID> inEarGarbled = new HashSet<>();
        Map<UUID, ScrambleCode> inEarCode = new HashMap<>();
        Map<UUID, List<Decoding.Place>> inEarInterceptors = new HashMap<>();
        inEarLink.forEach((holder, link) -> {
            inEar.put(holder, link.quality());
            inEarPitch.put(holder, link.pitch());
            inEarSpareDb.put(holder, link.spareDb());
            inEarVolume.put(holder, link.receiver().volume() * link.loudness());
            inEarSound.put(holder, link.sound());
            if (!link.audio().isEmpty()) inEarAudio.put(holder, link.audio());
            if (link.garbled()) inEarGarbled.add(holder);
            inEarCode.put(holder, link.code());
            if (link.garbled() && !link.interceptors().isEmpty()) inEarInterceptors.put(holder, link.interceptors());
        });
        return new Plan(Map.copyOf(inEar), Map.copyOf(inEarPitch), Map.copyOf(inEarSound),
                Map.copyOf(inEarAudio), Map.copyOf(inEarSpareDb), Set.copyOf(inEarGarbled),
                Map.copyOf(inEarVolume), List.copyOf(speakers),
                Map.copyOf(inEarCode), Map.copyOf(inEarInterceptors));
    }

    private static Link lossless(Snapshot snapshot, Link link) {
        double range = AudioStep.losslessRange(link.audio());
        if (range <= 0.0 || link.quality() <= 0.0 || link.quality() >= 1.0) return link;
        double clear = Math.max(0.01, snapshot.signal().clearMarginDb());
        double fraction = Math.pow(10.0, -link.quality() * clear / 20.0);
        if (fraction > range) return link;
        return new Link(link.receiver(), 1f, link.pitch(), link.audio(), link.spareDb(), link.code(),
                link.interceptors(), link.throughAm(), link.loudness());
    }
}
