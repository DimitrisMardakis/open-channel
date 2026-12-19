package dev.openchannel.rack.circuit;

import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.SignalModel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SiteCircuits(Map<UUID, SiteCircuit> bySite) {
    public static final SiteCircuits NONE = new SiteCircuits(Map.of());

    public SiteCircuits {
        bySite = Map.copyOf(bySite);
    }

    @Nullable
    public SiteCircuit get(UUID site) {
        return bySite.get(site);
    }

    public boolean isEmpty() {
        return bySite.isEmpty();
    }

    public record Effect(float pitch, List<AudioStep> audio) {
        public static final Effect NONE = new Effect(1f, List.of());

        public Effect {
            audio = List.copyOf(audio);
        }
    }

    public Effect through(List<UUID> sites, Frequency frequency, SignalModel model) {
        if (bySite.isEmpty() || sites.isEmpty()) return Effect.NONE;
        float pitch = 1f;
        List<AudioStep> audio = new ArrayList<>();
        for (UUID site : sites) {
            SiteCircuit circuit = bySite.get(site);
            if (circuit == null || !circuit.changesSignals()) continue;
            SiteCircuit.Pass pass = circuit.clearPass(frequency, model);
            if (pass == null) continue;
            pitch *= pass.signal().pitch();
            audio.addAll(pass.audio());
        }
        return audio.isEmpty() && pitch == 1f ? Effect.NONE : new Effect(pitch, audio);
    }
}
