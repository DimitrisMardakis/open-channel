package dev.openchannel.radio;

import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

public final class Pickup {
    private static final float FAINTEST = 0.05f;

    public record Settings(boolean hearYourself, double blocks, boolean voices, boolean placedRadios,
                           double whisperShare, int talkingMillis, double feedbackStrength, double feedbackStartsAt) {
        public static final Settings DEFAULTS = new Settings(true, 8.0, true, true, 0.5, 250, 1.0, 0.35);
        public static final Settings OFF = new Settings(true, 0.0, false, false, 0.0, 250, 0.0, 0.0);

        public double voiceReach(boolean audible, boolean whispering) {
            if (!voices || !audible) return 0.0;
            return whispering ? blocks * whisperShare : blocks;
        }
    }

    private Pickup() {}

    public static float loudness(Vec3 source, Vec3 microphone, double reach) {
        if (reach <= 0.0) return 0f;
        double distance = source.distanceTo(microphone);
        return distance >= reach ? 0f : (float) (1.0 - distance / reach);
    }

    public static List<Link> around(Snapshot snapshot, List<Link> own, UUID source, double voiceReach,
                                    Settings settings, Predicate<UUID> talking, Function<UUID, List<Link>> linksOf) {
        List<Link> playing = settings.placedRadios() && settings.blocks() > 0.0
                ? own.stream().filter(link -> link.receiver().holder() == null && link.receiver().volume() > 0f).toList()
                : List.of();
        Listener voice = voiceReach > 0.0 ? listener(snapshot, source) : null;
        if (voice == null && playing.isEmpty()) return own;

        Map<UUID, Link> best = null;
        for (Listener near : snapshot.listeners()) {
            if (near.player().equals(source) || !snapshot.byHolder().containsKey(near.player())
                    || !talking.test(near.player())) continue;
            float direct = voice == null || !voice.dimension().equals(near.dimension()) ? 0f
                    : loudness(voice.position(), near.position(), voiceReach);
            for (Link link : playing) {
                RadioDevice radio = link.receiver();
                if (!radio.dimension().equals(near.dimension())) continue;
                float heard = loudness(radio.position(), near.position(), settings.blocks()) * radio.volume();
                if (heard < FAINTEST) continue;
                if (best == null) best = byRadio(own);
                for (Link out : linksOf.apply(near.player())) {
                    if (out.receiver().id().equals(radio.id())) continue;
                    add(best, source, again(link, out, heard));
                }
            }
            if (direct < FAINTEST) continue;
            if (best == null) best = byRadio(own);
            for (Link out : linksOf.apply(near.player())) add(best, source, out.quieter(direct));
        }
        return best == null ? own : List.copyOf(best.values());
    }

    public static float feedback(Snapshot snapshot, List<Link> own, UUID speaker, Settings settings) {
        if (settings.feedbackStrength() <= 0.0 || settings.blocks() <= 0.0) return 0f;
        Listener holder = listener(snapshot, speaker);
        if (holder == null) return 0f;
        double loudest = 0.0;
        for (Link link : own) {
            RadioDevice radio = link.receiver();
            if (radio.holder() != null || !radio.dimension().equals(holder.dimension())) continue;
            loudest = Math.max(loudest, loudness(radio.position(), holder.position(), settings.blocks())
                    * radio.volume() * link.quality());
        }
        double starts = settings.feedbackStartsAt();
        return (float) Math.clamp((loudest * settings.feedbackStrength() - starts) / (1.0 - starts), 0.0, 1.0);
    }

    @Nullable
    private static Listener listener(Snapshot snapshot, UUID player) {
        for (Listener listener : snapshot.listeners()) {
            if (listener.player().equals(player)) return listener;
        }
        return null;
    }

    private static Map<UUID, Link> byRadio(List<Link> links) {
        Map<UUID, Link> out = new LinkedHashMap<>();
        for (Link link : links) out.merge(link.receiver().id(), link, Link::better);
        return out;
    }

    private static void add(Map<UUID, Link> best, UUID source, Link link) {
        if (source.equals(link.receiver().holder())) return;
        best.merge(link.receiver().id(), link, Link::better);
    }

    private static Link again(Link in, Link out, float heard) {
        List<AudioStep> audio = new ArrayList<>(in.audio());
        audio.addAll(out.audio());
        List<Decoding.Place> interceptors = new ArrayList<>(in.interceptors());
        interceptors.addAll(out.interceptors());
        return new Link(out.receiver(), in.quality() * out.quality(), in.pitch() * out.pitch(), audio, out.spareDb(),
                in.garbled() ? both(in.code(), out.code()) : out.code(), interceptors,
                in.sound().narrow() || out.throughAm(), in.loudness() * out.loudness() * heard);
    }

    private static ScrambleCode both(ScrambleCode inside, ScrambleCode outside) {
        if (outside.isNone()) return inside;
        List<ScrambleCode> codes = new ArrayList<>(inside.isChain() ? inside.chain() : List.of(inside));
        codes.addAll(outside.isChain() ? outside.chain() : List.of(outside));
        return codes.size() > ScrambleCode.MOST_CHAINED ? inside : ScrambleCode.chained(codes);
    }
}
