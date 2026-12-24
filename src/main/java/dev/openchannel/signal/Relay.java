package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import dev.openchannel.rack.circuit.SiteCircuit;
import dev.openchannel.rack.circuit.SiteCircuits;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

public final class Relay {
    public record Settings(double hopLoss, int maxHops, double restBlocks) {
        public static final Settings DEFAULTS = new Settings(0.02, 8, 16.0);

        public Settings {
            hopLoss = Math.clamp(hopLoss, 0.0, 1.0);
            maxHops = Math.max(1, maxHops);
            restBlocks = Math.max(0.0, restBlocks);
        }

        public boolean off() {
            return maxHops <= 0;
        }
    }

    public static final Relay NONE = new Relay(List.of(), null, SignalModel.forRange(0, 0), PathLosses.NONE,
            Settings.DEFAULTS);

    private final List<Antenna> antennas;
    private final ResourceKey<Level> dimension;
    private final SignalModel signal;
    private final PathLosses losses;
    private final Settings settings;
    private final float[][] between;
    private final Map<Frequency, float[][]> matrices;
    private final Map<Frequency, AutoMatrix> autoMatrices;
    private final SiteCircuits circuits;
    private final Map<Frequency, List<Ear>> ears;
    private final Map<Sending, Sent> sent = new ConcurrentHashMap<>();

    public record Ear(int order, SiteCircuits.Translator translator, int antenna) {}

    private record Sending(UUID antenna, Frequency frequency) {}

    private record Sent(long generation, Reach reach) {}

    private record AutoMatrix(long generation, float[][] matrix) {}

    public Relay(List<Antenna> antennas, ResourceKey<Level> dimension, SignalModel signal, PathLosses losses,
                 Settings settings) {
        this.antennas = List.copyOf(antennas);
        this.dimension = dimension;
        this.signal = signal;
        this.losses = losses;
        this.settings = settings;
        this.matrices = new ConcurrentHashMap<>();
        this.autoMatrices = new ConcurrentHashMap<>();
        this.circuits = SiteCircuits.NONE;
        this.ears = Map.of();
        int n = this.antennas.size();
        this.between = new float[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) pair(i, j);
        }
    }

    private Relay(Relay from, List<Antenna> antennas) {
        this.antennas = List.copyOf(antennas);
        this.dimension = from.dimension;
        this.signal = from.signal;
        this.losses = from.losses;
        this.settings = from.settings;
        this.matrices = new ConcurrentHashMap<>();
        this.autoMatrices = new ConcurrentHashMap<>();
        this.circuits = from.circuits;
        this.ears = from.ears;
        this.between = new float[from.between.length][];
        for (int i = 0; i < between.length; i++) between[i] = from.between[i].clone();
    }

    private Relay(Relay from, SiteCircuits circuits) {
        this.antennas = from.antennas;
        this.dimension = from.dimension;
        this.signal = from.signal;
        this.losses = from.losses;
        this.settings = from.settings;
        this.between = from.between;
        this.matrices = from.matrices;
        this.autoMatrices = from.autoMatrices;
        this.circuits = circuits;
        this.ears = earsOf(circuits);
    }

    private Map<Frequency, List<Ear>> earsOf(SiteCircuits circuits) {
        Map<Frequency, List<Ear>> out = new java.util.HashMap<>();
        List<SiteCircuits.Translator> translators = circuits.translators();
        for (int i = 0; i < translators.size(); i++) {
            SiteCircuits.Translator translator = translators.get(i);
            int antenna = indexOf(translator.listensOn());
            if (antenna < 0) continue;
            out.computeIfAbsent(translator.hears(), key -> new ArrayList<>()).add(new Ear(i, translator, antenna));
        }
        return out;
    }

    public List<Ear> earsOn(Frequency frequency) {
        return ears.getOrDefault(frequency, List.of());
    }

    public Reach reachOf(SiteCircuits.Translator repeater) {
        long generation = AutoTune.generation();
        Sending key = new Sending(repeater.sendsFrom(), repeater.sends());
        Sent had = sent.get(key);
        if (had != null && had.generation() == generation) return had.reach();
        Reach reach = reachFromAntennasWithPath(java.util.Set.of(repeater.sendsFrom()), repeater.sends(), 0.0);
        sent.put(key, new Sent(generation, reach));
        return reach;
    }

    public Relay withCircuits(SiteCircuits circuits) {
        return circuits == this.circuits ? this : new Relay(this, circuits);
    }

    public SiteCircuits circuits() {
        return circuits;
    }

    private boolean routed(Antenna a) {
        return !circuits.isEmpty() && circuits.routing(a) != null;
    }

    private float enterSite(Antenna a, float quality, @Nullable Frequency frequency) {
        if (quality <= 0f || frequency == null || a.cabled() == null || circuits.isEmpty()) return quality;
        if (routed(a)) return quality;
        SiteCircuit circuit = circuits.get(a.cabled().siteId());
        return circuit == null ? quality : circuit.applyTo(quality, frequency, signal);
    }

    private void pair(int i, int j) {
        pair(between, i, j, null);
    }

    private void pair(float[][] matrix, int i, int j, @Nullable Frequency frequency) {
        Antenna a = antennas.get(i), b = antennas.get(j);
        matrix[i][j] = 0f;
        matrix[j][i] = 0f;
        if (a.sharesSiteWith(b)) {
            float wire = downTheWire(a, b);
            if (a.role().receives() && b.role().sends()) matrix[i][j] = wire;
            if (b.role().receives() && a.role().sends()) matrix[j][i] = wire;
            return;
        }
        boolean there = a.role().sends() && b.role().receives();
        boolean back = b.role().sends() && a.role().receives();
        if (!there && !back) return;
        float q = there ? hop(a, b, frequency) : 0f;
        float qBack = !back ? 0f
                : there && signal.mastSizeLossDb(a, frequency) == signal.mastSizeLossDb(b, frequency) ? q
                : hop(b, a, frequency);
        if (there) matrix[i][j] = q * keptThrough();
        if (back) matrix[j][i] = qBack * keptThrough();
    }

    private float[][] matrix(@Nullable Frequency frequency) {
        if (frequency == null || !signal.physical()) return between;
        for (Antenna antenna : antennas) {
            if (antenna.autoTuned()) {
                long generation = AutoTune.generation();
                AutoMatrix cached = autoMatrices.get(frequency);
                if (cached != null && cached.generation() == generation) return cached.matrix();
                float[][] fresh = new float[antennas.size()][antennas.size()];
                for (int i = 0; i < antennas.size(); i++) {
                    for (int j = i + 1; j < antennas.size(); j++) pair(fresh, i, j, frequency);
                }
                autoMatrices.put(frequency, new AutoMatrix(AutoTune.generation(), fresh));
                return fresh;
            }
        }
        return matrices.computeIfAbsent(frequency, key -> {
            float[][] out = new float[antennas.size()][antennas.size()];
            for (int i = 0; i < antennas.size(); i++) {
                for (int j = i + 1; j < antennas.size(); j++) pair(out, i, j, key);
            }
            return out;
        });
    }

    @Nullable
    public Relay updated(List<Antenna> now, java.util.Set<UUID> lossesChanged) {
        int n = antennas.size();
        if (now.size() != n) return null;
        boolean[] redo = new boolean[n];
        List<Antenna> kept = new ArrayList<>(antennas);
        boolean any = false;
        for (int i = 0; i < n; i++) {
            Antenna then = antennas.get(i), is = now.get(i);
            if (!sameStanding(then, is)) return null;
            if (movedApart(then, is, settings.restBlocks())) {
                kept.set(i, is);
                redo[i] = true;
                any = true;
            } else if (lossesChanged.contains(is.id())) {
                redo[i] = true;
                any = true;
            }
        }
        if (!any) return this;
        Relay next = new Relay(this, kept);
        for (int i = 0; i < n; i++) {
            if (!redo[i]) continue;
            for (int j = 0; j < n; j++) {
                if (j == i || (redo[j] && j < i)) continue;
                if (i < j) next.pair(i, j);
                else next.pair(j, i);
            }
        }
        return next;
    }

    private static boolean sameStanding(Antenna then, Antenna is) {
        return then.id().equals(is.id()) && then.role() == is.role() && then.duplexed() == is.duplexed()
                && then.combined() == is.combined() && java.util.Objects.equals(then.collinear(), is.collinear())
                && java.util.Objects.equals(then.cabled(), is.cabled()) && then.match() == is.match()
                && then.tuning().equals(is.tuning()) && then.branches().equals(is.branches());
    }

    public static boolean movedApart(Antenna then, Antenna is, double restBlocks) {
        double slack = restBlocks * restBlocks;
        return then.controller().distanceToSqr(is.controller()) > slack
                || then.tip().distanceToSqr(is.tip()) > slack || !sameAim(then, is);
    }

    private double handOffGainDb(Antenna a, Vec3 receiver, @Nullable Frequency frequency) {
        boolean mayTalk = a.role().sends() && (a.duplexed() || a.cabled() != null);
        return mayTalk ? gainDb(a, receiver, frequency) : 0.0;
    }

    private double gainDb(Antenna a, Vec3 toward, @Nullable Frequency frequency) {
        return frequency != null && signal.physical() ? a.gainDb(toward, signal, frequency) : a.gainDb(toward, signal);
    }

    private double handOffSizeLossDb(Antenna a, @Nullable Frequency frequency) {
        return signal.mastSizeLossDb(a, frequency) - signal.stationPowerDb(frequency);
    }

    private float keptThrough() {
        return (float) (1.0 - settings.hopLoss());
    }

    private float downTheWire(Antenna a, Antenna b) {
        return signal.quality(signal.transmitPowerDb() - a.landlineDb() - b.landlineDb());
    }

    private float hop(Antenna a, Antenna b) {
        return hop(a, b, null);
    }

    private float hop(Antenna a, Antenna b, @Nullable Frequency frequency) {
        Vec3 from = a.tip(), to = b.tip();
        double gain = gainDb(a, to, frequency) + gainDb(b, from, frequency);
        if (frequency != null && signal.physical()) {
            gain -= signal.mastSizeLossDb(a, frequency) - signal.stationPowerDb(frequency);
            gain -= b.matchLossDb(frequency);
            return signal.quality(from, to, losses.lossDb(dimension, a, b), gain, frequency);
        }
        if (signal.quality(signal.marginDb(from, to, -gain)) <= 0f) return 0f;
        return signal.quality(from, to, losses.lossDb(dimension, a, b), gain);
    }

    public static boolean stillDescribes(List<Antenna> was, List<Antenna> now, Settings settings) {
        if (was.size() != now.size()) return false;
        for (int i = 0; i < was.size(); i++) {
            Antenna then = was.get(i), is = now.get(i);
            if (!sameStanding(then, is) || movedApart(then, is, settings.restBlocks())) return false;
        }
        return true;
    }

    private static final double HALF_A_CLICK_COS = Math.cos(Math.toRadians(PanelPattern.STEP_DEGREES / 2));

    private static boolean sameAim(Antenna then, Antenna is) {
        if (then.panels().size() != is.panels().size()) return false;
        for (int k = 0; k < then.panels().size(); k++) {
            if (!java.util.Objects.equals(then.panels().get(k).yagi(), is.panels().get(k).yagi())) return false;
            if (then.panels().get(k).boresight().dot(is.panels().get(k).boresight()) < HALF_A_CLICK_COS) return false;
        }
        return true;
    }

    public boolean isEmpty() {
        return antennas.isEmpty();
    }

    public int size() {
        return antennas.size();
    }

    public float[] reachFrom(List<Vec3> transmitters, Frequency frequency) {
        return reachFrom(transmitters, frequency, mast -> 0.0, (Paths) null);
    }

    public float[] reachFrom(List<Vec3> transmitters, Frequency frequency, float coverLossDb) {
        return reachFrom(transmitters, frequency, mast -> coverLossDb, (Paths) null);
    }

    public float[] reachFrom(List<Vec3> transmitters, Frequency frequency, ToDoubleFunction<Antenna> entryLoss) {
        return reachFrom(transmitters, frequency, entryLoss, (Paths) null);
    }

    public record Reach(float[] quality, int[] cameFrom, int[] heardFrom, float[] heard) {
        public Reach(float[] quality, int[] cameFrom, int[] heardFrom) {
            this(quality, cameFrom, heardFrom, new float[quality.length]);
        }

        public Reach(float[] quality, int[] cameFrom) {
            this(quality, cameFrom, filled(cameFrom.length));
        }

        public float at(int antenna) {
            return antenna < 0 || antenna >= quality.length ? 0f : Math.max(quality[antenna], heard[antenna]);
        }
    }

    private static int[] filled(int n) {
        int[] out = new int[n];
        java.util.Arrays.fill(out, -1);
        return out;
    }

    private record Paths(int[] cameFrom, int[] heardFrom, float[] heard) {
        static Paths of(int n) {
            return new Paths(filled(n), filled(n), new float[n]);
        }
    }

    public int indexOf(UUID antenna) {
        for (int i = 0; i < antennas.size(); i++) {
            if (antennas.get(i).id().equals(antenna)) return i;
        }
        return -1;
    }

    public SignalModel signal() {
        return signal;
    }

    public boolean measured(Antenna a, Antenna b) {
        return losses.known(dimension, a, b);
    }

    public double groundDb(Antenna a, Antenna b) {
        return losses.lossDb(dimension, a, b);
    }

    public double marginDb(Antenna from, Antenna to, Frequency frequency) {
        if (signal.physical()) return LinkEstimate.marginDb(signal, from, to, groundDb(from, to), frequency);
        return signal.marginDbOf(hop(from, to, frequency), frequency);
    }

    public Reach reachOfTest(UUID antenna, Frequency frequency) {
        int own = indexOf(antenna);
        Relay from = own < 0 || antennas.get(own).role().sends() ? this : sendingFrom(own, frequency);
        return from.reachFromAntennasWithPath(java.util.Set.of(antenna), frequency, 0.0);
    }

    private Relay sendingFrom(int own, Frequency frequency) {
        List<Antenna> sending = new ArrayList<>(antennas);
        Antenna tower = antennas.get(own);
        sending.set(own, tower.withRole(AntennaRole.of(tower.role().receives(), true)));
        Relay next = new Relay(this, sending);
        float[][] links = next.between;
        if (signal.physical()) {
            links = matrix(frequency).clone();
            for (int i = 0; i < links.length; i++) links[i] = links[i].clone();
            next.matrices.put(frequency, links);
            next.autoMatrices.put(frequency, new AutoMatrix(AutoTune.generation(), links));
        }
        for (int j = 0; j < links.length; j++) {
            if (j != own) next.pair(links, Math.min(own, j), Math.max(own, j), frequency);
        }
        return next;
    }

    public List<Antenna> wayTo(Reach reach, int antenna) {
        List<Antenna> way = new ArrayList<>();
        int n = antennas.size(), at = antenna;
        if (at < 0 || at >= n) return way;
        if (reach.heard()[at] > reach.quality()[at]) {
            way.add(antennas.get(at));
            at = reach.heardFrom()[at];
        }
        for (int guard = 0; at >= 0 && guard <= 2 * n; guard++) {
            way.add(antennas.get(at));
            int prev = reach.cameFrom()[at];
            if (prev <= -2) {
                int entry = -prev - 2;
                if (entry != at) way.add(antennas.get(entry));
                at = reach.heardFrom()[entry];
            } else {
                at = prev;
            }
        }
        java.util.Collections.reverse(way);
        return way;
    }

    public Reach reachWithPath(List<Vec3> transmitters, Frequency frequency, ToDoubleFunction<Antenna> entryLoss) {
        Paths paths = Paths.of(antennas.size());
        return new Reach(reachFrom(transmitters, frequency, entryLoss, paths), paths.cameFrom(), paths.heardFrom(),
                paths.heard());
    }

    public record Arrival(float quality, List<SiteCircuits.Hop> hops, float spareDb) {
        public static final Arrival NONE = new Arrival(0f, List.of(), 0f);

        public Arrival {
            hops = List.copyOf(hops);
        }

        public List<UUID> sites() {
            List<UUID> out = new ArrayList<>();
            for (SiteCircuits.Hop hop : hops) {
                if (out.isEmpty() || !out.getLast().equals(hop.site())) out.add(hop.site());
            }
            return out;
        }
    }

    public Arrival bestArrival(Reach reach, Vec3 receiver, ToDoubleFunction<Antenna> exitLoss,
                               @Nullable Frequency frequency) {
        int last = -1;
        float best = 0f;
        for (int i = 0; i < antennas.size(); i++) {
            if (reach.quality()[i] <= best) continue;
            float whole = lastHop(reach.quality(), i, receiver, exitLoss, frequency);
            if (whole > best) {
                best = whole;
                last = i;
            }
        }
        if (last < 0) return Arrival.NONE;
        return new Arrival(best, hopsTo(reach, last),
                (float) lastHopSpareDb(antennas.get(last), receiver, exitLoss, frequency));
    }

    private List<SiteCircuits.Hop> hopsTo(Reach reach, int last) {
        List<SiteCircuits.Hop> hops = new ArrayList<>();
        int n = antennas.size();
        int at = last;
        for (int guard = 0; at >= 0 && guard <= 2 * n; guard++) {
            Antenna a = antennas.get(at);
            int prev = reach.cameFrom()[at];
            if (prev <= -2) {
                int entry = -prev - 2;
                SiteCircuit circuit = circuits.routing(a);
                if (circuit != null) {
                    hops.add(new SiteCircuits.Hop(a.cabled().siteId(), circuits.endOf(antennas.get(entry), circuit),
                            circuits.endOf(a, circuit)));
                }
                at = reach.heardFrom()[entry];
                continue;
            }
            if (a.cabled() != null && !routed(a)) {
                UUID site = a.cabled().siteId();
                SiteCircuits.Hop plain = new SiteCircuits.Hop(site, null, null);
                if (hops.isEmpty() || !hops.getLast().equals(plain)) hops.add(plain);
            }
            at = prev;
        }
        java.util.Collections.reverse(hops);
        return hops;
    }

    private double lastHopSpareDb(Antenna a, Vec3 receiver, ToDoubleFunction<Antenna> exitLoss,
                                  @Nullable Frequency frequency) {
        return signal.marginDb(a.tip(), receiver, exitLoss.applyAsDouble(a),
                handOffGainDb(a, receiver, frequency) - handOffSizeLossDb(a, frequency), frequency);
    }

    private float lastHop(float[] reach, int i, Vec3 receiver, ToDoubleFunction<Antenna> exitLoss,
                          @Nullable Frequency frequency) {
        if (reach[i] <= 0f) return 0f;
        Antenna a = antennas.get(i);
        if (!a.role().sends()) return 0f;
        return reach[i] * signal.quality(a.tip(), receiver, exitLoss.applyAsDouble(a),
                handOffGainDb(a, receiver, frequency) - handOffSizeLossDb(a, frequency), frequency);
    }

    private float[] reachFrom(List<Vec3> transmitters, Frequency frequency, ToDoubleFunction<Antenna> entryLoss,
                              @Nullable Paths paths) {
        int n = antennas.size();
        float[] reach = new float[n];
        float[] heard = paths != null ? paths.heard() : new float[n];
        if (n == 0 || transmitters.isEmpty()) return reach;

        boolean[] carries = new boolean[n];
        for (int i = 0; i < n; i++) carries[i] = antennas.get(i).passes(frequency);
        boolean[] byWire = new boolean[n];

        for (int i = 0; i < n; i++) {
            if (!carries[i] || !antennas.get(i).role().receives()) continue;
            Antenna a = antennas.get(i);
            double sizeLoss = signal.radioSizeLossDb(frequency);
            for (Vec3 from : transmitters) {
                float q = signal.quality(from, a.tip(), entryLoss.applyAsDouble(a),
                        gainDb(a, from, frequency) - sizeLoss - a.matchLossDb(frequency), frequency);
                if (q > reach[i]) reach[i] = q;
            }
            if (routed(a)) {
                heard[i] = reach[i];
                reach[i] = 0f;
            } else {
                reach[i] = enterSite(a, reach[i], frequency);
            }
        }
        return spread(reach, heard, byWire, carries, paths, frequency);
    }

    public float[] reachFromSite(UUID siteId, Frequency frequency, double feedLossDb) {
        return reachFromSite(siteId, frequency, feedLossDb, (Paths) null);
    }

    public Reach reachFromSiteWithPath(UUID siteId, Frequency frequency, double feedLossDb) {
        Paths paths = Paths.of(antennas.size());
        return new Reach(reachFromSite(siteId, frequency, feedLossDb, paths), paths.cameFrom(), paths.heardFrom(),
                paths.heard());
    }

    public Reach reachFromAntennasWithPath(java.util.Set<UUID> seeds, Frequency frequency, double feedLossDb) {
        int n = antennas.size();
        Paths paths = Paths.of(n);
        float[] reach = new float[n];
        boolean[] carries = new boolean[n];
        boolean[] byWire = new boolean[n];
        java.util.Set<UUID> seedSites = new java.util.HashSet<>();
        for (Antenna a : antennas) {
            if (seeds.contains(a.id()) && a.cabled() != null) seedSites.add(a.cabled().siteId());
        }
        for (int i = 0; i < n; i++) {
            Antenna a = antennas.get(i);
            carries[i] = a.passes(frequency);
            boolean seed = seeds.contains(a.id());
            if (!seed && a.cabled() != null && seedSites.contains(a.cabled().siteId())) carries[i] = false;
            if (!carries[i] || !seed || a.cabled() == null) continue;
            if (!a.role().sends()) continue;
            reach[i] = enterSite(a, signal.quality(signal.transmitPowerDb() - feedLossDb - a.landlineDb()), frequency);
            byWire[i] = reach[i] > 0f;
        }
        return new Reach(spread(reach, paths.heard(), byWire, carries, paths, frequency), paths.cameFrom(),
                paths.heardFrom(), paths.heard());
    }

    private float[] reachFromSite(UUID siteId, Frequency frequency, double feedLossDb, @Nullable Paths paths) {
        int n = antennas.size();
        float[] reach = new float[n];
        boolean[] carries = new boolean[n];
        boolean[] byWire = new boolean[n];
        for (int i = 0; i < n; i++) {
            Antenna a = antennas.get(i);
            carries[i] = a.passes(frequency);
            if (!carries[i] || a.cabled() == null || !a.cabled().siteId().equals(siteId)) continue;
            if (!a.role().sends()) continue;
            reach[i] = enterSite(a, signal.quality(signal.transmitPowerDb() - feedLossDb - a.landlineDb()), frequency);
            byWire[i] = reach[i] > 0f;
        }
        return spread(reach, paths != null ? paths.heard() : new float[n], byWire, carries, paths, frequency);
    }

    private float[] spread(float[] reach, float[] heard, boolean[] byWire, boolean[] carries, @Nullable Paths paths,
                           Frequency frequency) {
        int n = antennas.size();
        int[] cameFrom = paths == null ? null : paths.cameFrom();
        float[][] links = matrix(frequency);
        settleWires(reach, heard, byWire, carries, paths, links, frequency);

        for (int hop = 0; hop < settings.maxHops(); hop++) {
            float[] next = reach.clone();
            boolean[] nextWire = byWire.clone();
            boolean better = false;
            for (int i = 0; i < n; i++) {
                if (!carries[i] || reach[i] <= 0f) continue;
                Antenna a = antennas.get(i);
                boolean mayTalk = byWire[i] || a.duplexed();
                for (int j = 0; j < n; j++) {
                    if (i == j || !carries[j] || links[i][j] <= 0f) continue;
                    if (a.sharesSiteWith(antennas.get(j))) continue;
                    if (!mayTalk) continue;
                    if (routed(antennas.get(j))) {
                        float raw = reach[i] * links[i][j];
                        if (raw > heard[j]) {
                            heard[j] = raw;
                            if (paths != null) paths.heardFrom()[j] = i;
                            better = true;
                        }
                        continue;
                    }
                    float through = enterSite(antennas.get(j), reach[i] * links[i][j], frequency);
                    if (through > next[j]) {
                        next[j] = through;
                        nextWire[j] = false;
                        if (cameFrom != null) cameFrom[j] = i;
                        better = true;
                    }
                }
            }
            reach = next;
            byWire = nextWire;
            settleWires(reach, heard, byWire, carries, paths, links, frequency);
            if (!better) break;
        }
        return reach;
    }

    private void settleWires(float[] reach, float[] heard, boolean[] byWire, boolean[] carries, @Nullable Paths paths,
                             float[][] links, Frequency frequency) {
        int n = antennas.size();
        int[] cameFrom = paths == null ? null : paths.cameFrom();
        throughCircuits(reach, heard, byWire, carries, cameFrom, frequency);
        boolean again = true;
        while (again) {
            again = false;
            for (int i = 0; i < n; i++) {
                if (!carries[i] || reach[i] <= 0f) continue;
                Antenna a = antennas.get(i);
                if (a.cabled() == null || routed(a)) continue;
                for (int j = 0; j < n; j++) {
                    if (i == j || !carries[j] || links[i][j] <= 0f) continue;
                    if (!a.sharesSiteWith(antennas.get(j))) continue;
                    float through = reach[i] * links[i][j];
                    if (through > reach[j]) {
                        reach[j] = through;
                        byWire[j] = true;
                        if (cameFrom != null) cameFrom[j] = i;
                        again = true;
                    }
                }
            }
        }
    }

    private void throughCircuits(float[] reach, float[] heard, boolean[] byWire, boolean[] carries,
                                 int @Nullable [] cameFrom, Frequency frequency) {
        if (circuits.isEmpty()) return;
        int n = antennas.size();
        for (int i = 0; i < n; i++) {
            if (!carries[i] || heard[i] <= 0f) continue;
            Antenna a = antennas.get(i);
            SiteCircuit circuit = circuits.routing(a);
            if (circuit == null) continue;
            BlockPos from = circuits.endOf(a, circuit);
            for (int j = 0; j < n; j++) {
                if (!carries[j]) continue;
                Antenna b = antennas.get(j);
                if (!a.sharesSiteWith(b)) continue;
                float through = circuit.transfer(heard[i] * downTheWire(a, b), frequency, signal, from,
                        circuits.endOf(b, circuit));
                if (through > reach[j]) {
                    reach[j] = through;
                    byWire[j] = true;
                    if (cameFrom != null) cameFrom[j] = -(i + 2);
                }
            }
        }
    }

    public Route routeTo(List<Vec3> transmitters, Frequency frequency, Vec3 receiver) {
        return routeTo(transmitters, frequency, receiver, mast -> 0.0, mast -> 0.0);
    }

    public Route routeTo(List<Vec3> transmitters, Frequency frequency, Vec3 receiver,
                         ToDoubleFunction<Antenna> entryLoss, ToDoubleFunction<Antenna> exitLoss) {
        int n = antennas.size();
        if (n == 0) return new Route(0f, List.of());
        Paths paths = Paths.of(n);
        float[] reach = reachFrom(transmitters, frequency, entryLoss, paths);

        int last = -1;
        float best = 0f;
        for (int i = 0; i < n; i++) {
            if (reach[i] <= 0f || !antennas.get(i).role().sends()) continue;
            Antenna a = antennas.get(i);
            float whole = reach[i] * signal.quality(a.tip(), receiver, exitLoss.applyAsDouble(a),
                    handOffGainDb(a, receiver, frequency) - handOffSizeLossDb(a, frequency), frequency);
            if (whole > best) {
                best = whole;
                last = i;
            }
        }
        if (last < 0) return new Route(0f, List.of());

        List<Antenna> through = new ArrayList<>();
        int at = last;
        for (int guard = 0; at >= 0 && guard <= 2 * n; guard++) {
            through.add(antennas.get(at));
            int prev = paths.cameFrom()[at];
            if (prev <= -2) {
                int entry = -prev - 2;
                if (entry != at) through.add(antennas.get(entry));
                at = paths.heardFrom()[entry];
            } else {
                at = prev;
            }
        }
        java.util.Collections.reverse(through);
        return new Route(best, List.copyOf(through));
    }

    public record Route(float quality, List<Antenna> through) {
        public boolean carries() {
            return quality > 0f && !through.isEmpty();
        }
    }

    public List<Neighbour> neighbours(UUID id) {
        int self = -1;
        for (int i = 0; i < antennas.size(); i++) {
            if (antennas.get(i).id().equals(id)) self = i;
        }
        if (self < 0) return List.of();
        List<Neighbour> out = new ArrayList<>();
        Vec3 from = antennas.get(self).tip();
        for (int j = 0; j < antennas.size(); j++) {
            if (j == self || between[self][j] <= 0f) continue;
            Antenna other = antennas.get(j);
            out.add(new Neighbour(other.id(), other.name(), other.role(), other.mastBlocks(),
                    from.distanceTo(other.tip()), between[self][j]));
        }
        out.sort(Comparator.comparingDouble(Neighbour::quality).reversed());
        return out;
    }

    public List<Neighbour> inReach(UUID id) {
        int self = -1;
        for (int i = 0; i < antennas.size(); i++) {
            if (antennas.get(i).id().equals(id)) self = i;
        }
        if (self < 0) return List.of();
        Antenna a = antennas.get(self);
        List<Neighbour> out = new ArrayList<>();
        for (int j = 0; j < antennas.size(); j++) {
            if (j == self) continue;
            Antenna other = antennas.get(j);
            if (!other.dimension().equals(a.dimension())) continue;
            float q = a.sharesSiteWith(other) ? downTheWire(a, other) : hop(a, other);
            if (q <= 0f) continue;
            out.add(new Neighbour(other.id(), other.name(), other.role(), other.mastBlocks(),
                    a.tip().distanceTo(other.tip()), q));
        }
        out.sort(Comparator.comparingDouble(Neighbour::quality).reversed());
        return out;
    }

    public record Neighbour(UUID id, String name, AntennaRole role, int mastBlocks, double distanceBlocks,
                            float quality) {}

    public float bestTo(float[] reach, Vec3 receiver) {
        return bestTo(reach, receiver, mast -> 0.0);
    }

    public float bestTo(float[] reach, Vec3 receiver, float coverLossDb) {
        return bestTo(reach, receiver, mast -> coverLossDb);
    }

    public float bestTo(float[] reach, Vec3 receiver, ToDoubleFunction<Antenna> exitLoss) {
        return bestTo(reach, receiver, exitLoss, null);
    }

    public float bestTo(float[] reach, Vec3 receiver, ToDoubleFunction<Antenna> exitLoss,
                        @Nullable Frequency frequency) {
        float best = 0f;
        for (int i = 0; i < antennas.size(); i++) {
            if (reach[i] <= best) continue;
            Antenna a = antennas.get(i);
            if (!a.role().sends()) continue;
            Vec3 tip = a.tip();
            float last = signal.quality(tip, receiver, exitLoss.applyAsDouble(a),
                    handOffGainDb(a, receiver, frequency) - handOffSizeLossDb(a, frequency), frequency);
            float whole = reach[i] * last;
            if (whole > best) best = whole;
        }
        return best;
    }

    public float bestTo(float[] reach, Vec3 receiver, Frequency frequency) {
        return bestTo(reach, receiver, mast -> 0.0, frequency);
    }

    public List<Antenna> antennas() {
        return antennas;
    }

    public static List<Antenna> inDimension(Iterable<Antenna> all, ResourceKey<Level> dimension) {
        List<Antenna> here = new ArrayList<>();
        for (Antenna antenna : all) {
            if (antenna.dimension().equals(dimension)) here.add(antenna);
        }
        return here;
    }
}
