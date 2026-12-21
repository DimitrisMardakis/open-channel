package dev.openchannel.rack.circuit;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackSignal;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SiteCircuit {
    private static final int MOST_VISITS_PER_MODULE = 8;
    private static final RackSignal PROBE = RackSignal.of(Frequency.ofHundredths(0), Modulation.FM, 0);

    private final UUID site;
    private final Map<ModuleNode.Id, ModuleNode> nodes = new LinkedHashMap<>();
    private final Map<Wire.End, List<Wire.End>> wires = new HashMap<>();
    private final Set<BlockPos> antennas = new HashSet<>();
    private final Map<Between, Boolean> reachable = new ConcurrentHashMap<>();
    private final boolean programmed;
    private final boolean connected;

    private record Between(@Nullable BlockPos from, @Nullable BlockPos to) {}

    public SiteCircuit(UUID site, List<ModuleNode> nodes, List<Wire> wires) {
        this.site = site;
        boolean any = false;
        for (ModuleNode node : nodes) {
            this.nodes.put(node.id(), node);
            any |= node.behaviour().programmed();
        }
        for (Wire wire : wires) {
            link(wire.from(), wire.to());
            Wire back = jackReturn(wire);
            if (back != null) link(back.from(), back.to());
        }
        this.programmed = any;
        this.connected = run(PROBE, null, null) != null;
    }

    private void link(Wire.End from, Wire.End to) {
        List<Wire.End> out = wires.computeIfAbsent(from, end -> new ArrayList<>());
        if (!out.contains(to)) out.add(to);
        if (from.isAntenna()) antennas.add(from.antenna());
        if (to.isAntenna()) antennas.add(to.antenna());
    }

    @Nullable
    private Wire jackReturn(Wire wire) {
        if (wire.to().isAntenna() && wire.from().module()) {
            ModuleNode node = nodes.get(wire.from().node());
            Port port = node == null ? null : node.behaviour().output(wire.from().port());
            if (port != null && port.type() == Port.Type.JACK) {
                return Wire.of(wire.to(), Wire.End.of(node.id(), port.in()));
            }
        }
        if (wire.from().module() && wire.to().module()) {
            ModuleNode from = nodes.get(wire.from().node()), to = nodes.get(wire.to().node());
            Port out = from == null ? null : from.behaviour().output(wire.from().port());
            Port in = to == null ? null : to.behaviour().input(wire.to().port());
            if (out != null && in != null && out.type() == Port.Type.JACK && in.type() == Port.Type.JACK) {
                return Wire.of(Wire.End.of(to.id(), in.out()), Wire.End.of(from.id(), out.in()));
            }
        }
        if (wire.from().isAntenna() && wire.to().module()) {
            ModuleNode node = nodes.get(wire.to().node());
            Port port = node == null ? null : node.behaviour().input(wire.to().port());
            if (port != null && port.type() == Port.Type.JACK) {
                return Wire.of(Wire.End.of(node.id(), port.out()), wire.from());
            }
        }
        return null;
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

    public boolean routesAntennas() {
        return !antennas.isEmpty();
    }

    public boolean cabled(BlockPos base) {
        return antennas.contains(base);
    }

    public Set<BlockPos> antennas() {
        return Set.copyOf(antennas);
    }

    @Nullable
    public Pass run(RackSignal in) {
        return run(in, null, null);
    }

    @Nullable
    public Pass run(RackSignal in, @Nullable BlockPos fromAntenna, @Nullable BlockPos toAntenna) {
        Wire.End start = fromAntenna == null ? Wire.End.SITE : Wire.End.antennaAt(fromAntenna);
        Wire.End goal = toAntenna == null ? Wire.End.SITE : Wire.End.antennaAt(toAntenna);
        Deque<Flow> queue = new ArrayDeque<>();
        Map<ModuleNode.Id, Integer> visits = new HashMap<>();
        for (Wire.End to : wires.getOrDefault(start, List.of())) queue.add(new Flow(to, in, List.of()));
        Pass best = null;
        while (!queue.isEmpty()) {
            Flow flow = queue.poll();
            if (!flow.at().module()) {
                if (flow.at().equals(goal) && (best == null || flow.signal().marginDb() > best.signal().marginDb())) {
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

    public float transfer(float quality, Frequency frequency, SignalModel model, @Nullable BlockPos fromAntenna,
                          @Nullable BlockPos toAntenna) {
        if (quality <= 0f) return 0f;
        if (!programmed) return connects(fromAntenna, toAntenna) ? quality : 0f;
        RackSignal in = RackSignal.of(frequency, model.modulation(frequency), model.marginDbOf(quality, frequency));
        Pass out = run(in, fromAntenna, toAntenna);
        return out == null ? 0f : model.quality(out.signal().marginDb(), frequency);
    }

    public boolean connects(@Nullable BlockPos fromAntenna, @Nullable BlockPos toAntenna) {
        return reachable.computeIfAbsent(new Between(fromAntenna, toAntenna),
                key -> run(PROBE, key.from(), key.to()) != null);
    }

    @Nullable
    public Pass clearPass(Frequency frequency, SignalModel model) {
        return clearPass(frequency, model, null, null);
    }

    @Nullable
    public Pass clearPass(Frequency frequency, SignalModel model, @Nullable BlockPos fromAntenna,
                          @Nullable BlockPos toAntenna) {
        return run(RackSignal.of(frequency, model.modulation(frequency), model.clearMarginDb()), fromAntenna,
                toAntenna);
    }
}
