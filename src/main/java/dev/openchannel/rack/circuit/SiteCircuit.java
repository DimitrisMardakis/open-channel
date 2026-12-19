package dev.openchannel.rack.circuit;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.RackSignal;
import dev.openchannel.signal.SignalModel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SiteCircuit {
    private static final int MOST_VISITS_PER_MODULE = 8;

    private final UUID site;
    private final Map<ModuleNode.Id, ModuleNode> nodes = new LinkedHashMap<>();
    private final Map<Wire.End, List<Wire.End>> wires = new HashMap<>();
    private final boolean programmed;
    private final boolean connected;

    public SiteCircuit(UUID site, List<ModuleNode> nodes, List<Wire> wires) {
        this.site = site;
        boolean any = false;
        for (ModuleNode node : nodes) {
            this.nodes.put(node.id(), node);
            any |= node.behaviour().programmed();
        }
        for (Wire wire : wires) this.wires.computeIfAbsent(wire.from(), from -> new ArrayList<>()).add(wire.to());
        this.programmed = any;
        this.connected = run(RackSignal.of(Frequency.ofHundredths(0), Modulation.FM, 0)) != null;
    }

    public static SiteCircuit build(SiteWiring wiring, SiteWiring.Layout layout) {
        return new SiteCircuit(layout.site(), layout.nodes(), wiring.wire(layout));
    }

    public record Pass(RackSignal signal, List<ModuleNode> path) {
        public Pass {
            path = List.copyOf(path);
        }

        public ModuleChain chain() {
            List<ModuleChain.Step> steps = new ArrayList<>();
            for (ModuleNode node : path) steps.add(new ModuleChain.Step(node.behaviour(), node.config()));
            return new ModuleChain(steps);
        }

        public List<AudioStep> audio() {
            List<AudioStep> steps = new ArrayList<>();
            for (ModuleNode node : path) {
                if (node.behaviour().audio() != null) steps.add(new AudioStep(node.item(), node.config().values()));
            }
            return steps;
        }
    }

    private record Flow(Wire.End at, RackSignal signal, List<ModuleNode> path) {}

    public UUID site() {
        return site;
    }

    public List<ModuleNode> nodes() {
        return List.copyOf(nodes.values());
    }

    public boolean changesSignals() {
        return programmed || !connected;
    }

    @Nullable
    public Pass run(RackSignal in) {
        Deque<Flow> queue = new ArrayDeque<>();
        Map<ModuleNode.Id, Integer> visits = new HashMap<>();
        for (Wire.End to : wires.getOrDefault(Wire.End.SITE, List.of())) queue.add(new Flow(to, in, List.of()));
        Pass best = null;
        while (!queue.isEmpty()) {
            Flow flow = queue.poll();
            if (flow.at().site()) {
                if (best == null || flow.signal().marginDb() > best.signal().marginDb()) {
                    best = new Pass(flow.signal(), flow.path());
                }
                continue;
            }
            ModuleNode node = nodes.get(flow.at().node());
            if (node == null || flow.at().port() >= node.behaviour().inputs()) continue;
            if (visits.merge(node.id(), 1, Integer::sum) > MOST_VISITS_PER_MODULE) continue;
            List<ModuleNode> path = new ArrayList<>(flow.path());
            path.add(node);
            List<ModuleNode> through = List.copyOf(path);
            try {
                node.behaviour().process(flow.at().port(), flow.signal(), node.config(), (port, signal) -> {
                    if (signal == null || port < 0 || port >= node.behaviour().outputs()) return;
                    for (Wire.End to : wires.getOrDefault(Wire.End.of(node.id(), port), List.of())) {
                        queue.add(new Flow(to, signal, through));
                    }
                });
            } catch (RuntimeException failed) {
                OpenChannel.LOGGER.warn("Rack module {} at {} bay {} failed; blocking what reached it", node.item(),
                        node.id().rack(), node.id().bay(), failed);
            }
        }
        return best;
    }

    public float applyTo(float quality, Frequency frequency, SignalModel model) {
        if (quality <= 0f) return quality;
        if (!changesSignals()) return quality;
        if (!programmed) return 0f;
        RackSignal in = RackSignal.of(frequency, model.modulation(frequency), model.marginDbOf(quality, frequency));
        Pass out = run(in);
        return out == null ? 0f : model.quality(out.signal().marginDb(), frequency);
    }

    @Nullable
    public Pass clearPass(Frequency frequency, SignalModel model) {
        return run(RackSignal.of(frequency, model.modulation(frequency), model.clearMarginDb()));
    }
}
