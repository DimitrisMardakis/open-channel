package dev.openchannel.rack.circuit;

import dev.openchannel.radio.Decoding;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleStep;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SiteCircuits(Map<UUID, SiteCircuit> bySite, Map<UUID, BlockPos> bases,
                           List<Translator> translators) {
    public static final SiteCircuits NONE = new SiteCircuits(Map.of());

    public record Translator(UUID site, ModuleNode.Id receiver, Frequency hears, UUID listensOn,
                             ModuleNode.Id transmitter, Frequency sends, UUID sendsFrom, float pitch,
                             List<AudioStep> audio, List<ScrambleStep> steps,
                             List<Decoding.Place> interceptors) {
        public Translator {
            audio = List.copyOf(audio);
            steps = List.copyOf(steps);
            interceptors = List.copyOf(interceptors);
        }

        public Translator(UUID site, ModuleNode.Id receiver, Frequency hears, UUID listensOn,
                          ModuleNode.Id transmitter, Frequency sends, UUID sendsFrom, float pitch,
                          List<AudioStep> audio, List<ScrambleCode> unlocks) {
            this(site, receiver, hears, listensOn, transmitter, sends, sendsFrom, pitch, audio,
                    unlocks.stream().map(ScrambleStep::open).toList(), List.of());
        }

        public List<ScrambleCode> unlocks() {
            return steps.stream().filter(step -> !step.locks()).map(ScrambleStep::code).toList();
        }

        public Translator(UUID site, ModuleNode.Id receiver, Frequency hears, UUID listensOn,
                          ModuleNode.Id transmitter, Frequency sends, UUID sendsFrom, float pitch,
                          List<AudioStep> audio) {
            this(site, receiver, hears, listensOn, transmitter, sends, sendsFrom, pitch, audio, List.of());
        }

        public Translator(UUID site, ModuleNode.Id receiver, Frequency hears, UUID listensOn,
                          ModuleNode.Id transmitter, Frequency sends, UUID sendsFrom) {
            this(site, receiver, hears, listensOn, transmitter, sends, sendsFrom, 1f, List.of());
        }
    }

    public SiteCircuits {
        bySite = Map.copyOf(bySite);
        bases = Map.copyOf(bases);
        translators = List.copyOf(translators);
    }

    public SiteCircuits(Map<UUID, SiteCircuit> bySite, Map<UUID, BlockPos> bases) {
        this(bySite, bases, List.of());
    }

    public SiteCircuits(Map<UUID, SiteCircuit> bySite) {
        this(bySite, Map.of());
    }

    @Nullable
    public SiteCircuit get(UUID site) {
        return bySite.get(site);
    }

    public boolean isEmpty() {
        return bySite.isEmpty() && translators.isEmpty();
    }

    @Nullable
    public SiteCircuit routing(Antenna antenna) {
        if (antenna.cabled() == null) return null;
        SiteCircuit circuit = bySite.get(antenna.cabled().siteId());
        return circuit != null && circuit.routesAntennas() ? circuit : null;
    }

    @Nullable
    public BlockPos endOf(Antenna antenna, SiteCircuit circuit) {
        BlockPos base = bases.get(antenna.id());
        return base != null && circuit.cabled(base) ? base : null;
    }

    public record Hop(UUID site, @Nullable BlockPos from, @Nullable BlockPos to) {}

    public record Effect(float pitch, List<AudioStep> audio) {
        public static final Effect NONE = new Effect(1f, List.of());

        public Effect {
            audio = List.copyOf(audio);
        }
    }

    public Effect through(List<UUID> sites, Frequency frequency, SignalModel model) {
        List<Hop> hops = new ArrayList<>();
        for (UUID site : sites) hops.add(new Hop(site, null, null));
        return across(hops, frequency, model);
    }

    public Effect across(List<Hop> hops, Frequency frequency, SignalModel model) {
        if (bySite.isEmpty() || hops.isEmpty()) return Effect.NONE;
        float pitch = 1f;
        List<AudioStep> audio = new ArrayList<>();
        for (Hop hop : hops) {
            SiteCircuit circuit = bySite.get(hop.site());
            if (circuit == null) continue;
            boolean routed = circuit.routesAntennas();
            if (!routed && !circuit.changesSignals()) continue;
            SiteCircuit.Pass pass = routed ? circuit.clearPass(frequency, model, hop.from(), hop.to())
                    : circuit.clearPass(frequency, model);
            if (pass == null) continue;
            pitch *= pass.signal().pitch();
            audio.addAll(pass.audio());
        }
        return audio.isEmpty() && pitch == 1f ? Effect.NONE : new Effect(pitch, audio);
    }
}
