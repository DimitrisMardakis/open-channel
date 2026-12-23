package dev.openchannel.radio;

import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.Relay;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class LinkCheck {
    public static final int MOST_WAYS = 16;
    public static final double LOST = Double.NEGATIVE_INFINITY;
    private static final double WORTH_NAMING_DB = 1.0;

    public enum Culprit { GROUND, HEIGHT, CABLE, DISTANCE }

    public enum Answer { ANSWERED, LOST_THERE, LOST_BACK, NO_ANSWER, WAIT, NOT_FROM_HERE, NOT_THERE }

    public record Found(UUID tower, boolean named, String name, Frequency frequency, double db, double blocks,
                        boolean fits) {
        public boolean is(@Nullable Found other) {
            return other != null && tower.equals(other.tower) && frequency.equals(other.frequency);
        }
    }

    public record Scan(List<Found> found, boolean waiting) {
        public Scan {
            found = List.copyOf(found);
        }
    }

    public record Ping(Answer answer, @Nullable UUID arrivedAt, double there, double back, boolean sendsBack,
                       @Nullable Frequency out, @Nullable Frequency returned, @Nullable Culprit culprit) {
        private static Ping of(Answer answer) {
            return new Ping(answer, null, LOST, LOST, false, null, null, null);
        }

        public double worst() {
            return sendsBack ? Math.min(there, back) : there;
        }
    }

    public record Hop(UUID tower, boolean named, String name, Frequency frequency, double db) {}

    public record Way(List<Hop> hops, float heard) {
        public Way {
            hops = List.copyOf(hops);
        }

        public int weakest() {
            int weakest = -1;
            for (int i = 0; i < hops.size(); i++) {
                if (hops.get(i).named() && (weakest < 0 || hops.get(i).db() < hops.get(weakest).db())) weakest = i;
            }
            return weakest;
        }
    }

    public record Trace(List<Way> ways, boolean waiting) {
        public Trace {
            ways = List.copyOf(ways);
        }
    }

    private record Exchange(Antenna to, Frequency out, @Nullable Antenna from, Frequency back) {}

    private record Listener(UUID tower, Frequency frequency) {}

    private LinkCheck() {}

    @Nullable
    private static Antenna towerOf(Relay relay, UUID id) {
        int at = relay.indexOf(id);
        return at < 0 ? null : relay.antennas().get(at);
    }

    public static boolean usable(Antenna tower, @Nullable TowerEnd end, Frequency frequency) {
        if (!tower.passes(frequency)) return false;
        return !tower.autoTuned() || !AntennaMatching.mediumWave(frequency) || end != null && end.uses(frequency);
    }

    private static List<Frequency> inBand(List<Frequency> all, BandPlan.Band band) {
        return all.stream().filter(band::contains).toList();
    }

    public static Scan scan(Relay relay, Map<UUID, TowerEnd> ends, UUID own, BandPlan.Band band) {
        Antenna mine = towerOf(relay, own);
        if (mine == null) return new Scan(List.of(), true);
        List<Found> found = new ArrayList<>();
        boolean waiting = false;
        for (Antenna other : relay.antennas()) {
            TowerEnd end = ends.get(other.id());
            if (end == null || other.cabled() == null || other.id().equals(own) || mine.sharesSiteWith(other)) continue;
            List<Frequency> sending = inBand(end.sends(), band);
            if (!end.answers() && sending.isEmpty()) continue;
            Antenna from = sending.isEmpty() ? mine : other, to = sending.isEmpty() ? other : mine;
            for (Frequency frequency : sending.isEmpty() ? inBand(end.receives(), band) : sending) {
                if (!usable(mine, ends.get(own), frequency)) continue;
                boolean fits = usable(other, end, frequency);
                double db = fits ? relay.marginDb(from, to, frequency) : LOST;
                if (!end.answers() && db <= 0) continue;
                if (fits && !relay.measured(mine, other)) {
                    waiting = true;
                    continue;
                }
                found.add(end.answers()
                        ? new Found(other.id(), true, other.name(), frequency, db, mine.tip().distanceTo(other.tip()), fits)
                        : new Found(other.id(), false, "", frequency, db, -1, true));
            }
        }
        found.sort(Comparator.comparingDouble(Found::db).reversed().thenComparing(Found::frequency));
        return new Scan(found, waiting);
    }

    private static Exchange exchange(Relay relay, Map<UUID, TowerEnd> ends, Antenna other, TowerEnd end, Frequency tuned) {
        for (SiteCircuits.Translator repeater : relay.circuits().translators()) {
            boolean hearing = repeater.listensOn().equals(other.id()) && repeater.hears().equals(tuned);
            boolean sending = repeater.sendsFrom().equals(other.id()) && repeater.sends().equals(tuned);
            if (!hearing && !sending) continue;
            UUID partner = hearing ? repeater.sendsFrom() : repeater.listensOn();
            Antenna second = towerOf(relay, partner);
            TowerEnd there = ends.get(partner);
            if (second == null || there == null || !there.answers()) continue;
            return new Exchange(hearing ? other : second, repeater.hears(), hearing ? second : other, repeater.sends());
        }
        BandPlan.Band band = BandPlan.DEFAULT.band(tuned);
        List<Frequency> sends = inBand(end.sends(), band), receives = inBand(end.receives(), band);
        Frequency out = !receives.contains(tuned) && sends.contains(tuned) && !receives.isEmpty() ? receives.getFirst() : tuned;
        Frequency back = !sends.contains(tuned) && receives.contains(tuned) && !sends.isEmpty() ? sends.getFirst() : tuned;
        return new Exchange(other, out, end.sends().isEmpty() ? null : other, back);
    }

    public static Ping ping(Relay relay, Map<UUID, TowerEnd> ends, UUID own, UUID target, Frequency tuned) {
        Antenna mine = towerOf(relay, own), other = towerOf(relay, target);
        TowerEnd here = ends.get(own), end = ends.get(target);
        if (mine == null) return Ping.of(Answer.WAIT);
        if (!usable(mine, here, tuned)) return Ping.of(Answer.NOT_FROM_HERE);
        if (other == null || end == null || !end.answers() || end.silent() || other.cabled() == null
                || mine.sharesSiteWith(other)) {
            return Ping.of(Answer.NO_ANSWER);
        }
        Exchange way = exchange(relay, ends, other, end, tuned);
        boolean sendsBack = way.from() != null;
        if (!usable(mine, here, way.out()) || sendsBack && !usable(mine, here, way.back())) return Ping.of(Answer.NOT_FROM_HERE);
        if (!usable(way.to(), ends.get(way.to().id()), way.out())
                || sendsBack && !usable(way.from(), ends.get(way.from().id()), way.back())) {
            return Ping.of(Answer.NOT_THERE);
        }
        if (!relay.measured(mine, way.to()) || sendsBack && !relay.measured(mine, way.from())) return Ping.of(Answer.WAIT);
        double there = relay.marginDb(mine, way.to(), way.out());
        double back = sendsBack ? relay.marginDb(way.from(), mine, way.back()) : LOST;
        Answer answer = there <= 0 ? Answer.LOST_THERE : sendsBack && back <= 0 ? Answer.LOST_BACK : Answer.ANSWERED;
        Culprit culprit = there <= 0 || !sendsBack || there < back ? culprit(relay, mine, way.to(), way.out(), there)
                : culprit(relay, way.from(), mine, way.back(), back);
        return new Ping(answer, there > 0 ? way.to().id() : null, there, back, sendsBack, way.out(), way.back(), culprit);
    }

    public static Ping unknown(Relay relay, Map<UUID, TowerEnd> ends, UUID own, Frequency tuned) {
        Antenna mine = towerOf(relay, own);
        return Ping.of(mine != null && !usable(mine, ends.get(own), tuned) ? Answer.NOT_FROM_HERE : Answer.NO_ANSWER);
    }

    private static double lineDb(Antenna tower, Frequency frequency) {
        return tower.grossGainDb() - tower.gainDb() + tower.branchCombinerDb(frequency) + tower.matchLossDb(frequency);
    }

    private static Culprit culprit(Relay relay, Antenna from, Antenna to, Frequency frequency, double db) {
        double ground = relay.groundDb(from, to);
        double height = Math.max(0, relay.signal().mastSizeLossDb(from, frequency) - from.matchLossDb(frequency));
        double cable = lineDb(from, frequency) + lineDb(to, frequency);
        double most = Math.max(ground, Math.max(height, cable));
        if (most < WORTH_NAMING_DB || db + ground + height + cable <= 0) return Culprit.DISTANCE;
        return most == ground ? Culprit.GROUND : most == height ? Culprit.HEIGHT : Culprit.CABLE;
    }

    private static boolean hops(Relay relay, Map<UUID, TowerEnd> ends, Antenna mine, Relay.Reach reach, UUID last,
                                Frequency frequency, List<Hop> out) {
        List<Antenna> way = relay.wayTo(reach, relay.indexOf(last));
        boolean measured = true;
        for (int i = 1; i < way.size(); i++) {
            Antenna from = way.get(i - 1), to = way.get(i);
            if (from.sharesSiteWith(to)) continue;
            TowerEnd end = ends.get(to.id());
            boolean named = end != null && end.answers() || to.sharesSiteWith(mine);
            measured &= !named || relay.measured(from, to);
            out.add(new Hop(to.id(), named, named ? to.name() : "", frequency, named ? relay.marginDb(from, to, frequency) : LOST));
        }
        return measured;
    }

    public static Trace trace(Relay relay, Map<UUID, TowerEnd> ends, UUID own, Frequency tuned) {
        Antenna mine = towerOf(relay, own);
        if (mine == null) return new Trace(List.of(), true);
        Relay.Reach first = relay.reachOfTest(own, tuned);
        List<Repeaters.Carry<UUID>> carried = Repeaters.carry(relay,
                List.of(new Repeaters.Start<>(own, tuned, first, 1f, List.of())));
        Map<Repeaters.Carry<UUID>, List<Hop>> behind = new LinkedHashMap<>();
        Set<Repeaters.Carry<UUID>> goesOn = new HashSet<>();
        Map<Listener, Way> listeners = new LinkedHashMap<>();
        boolean measured = true;
        List<Repeaters.Carry<UUID>> steps = new ArrayList<>();
        steps.add(null);
        steps.addAll(carried);
        for (Repeaters.Carry<UUID> step : steps) {
            List<Hop> before = new ArrayList<>();
            if (step != null) {
                Relay.Reach into = step.before() == null ? first : relay.reachOf(step.before().repeater());
                if (step.before() != null) {
                    before.addAll(behind.get(step.before()));
                    goesOn.add(step.before());
                }
                measured &= hops(relay, ends, mine, into, step.repeater().listensOn(), step.repeater().hears(), before);
                behind.put(step, before);
            }
            Frequency frequency = step == null ? tuned : step.repeater().sends();
            Relay.Reach reach = step == null ? first : relay.reachOf(step.repeater());
            Set<UUID> ears = new HashSet<>();
            for (Relay.Ear ear : relay.earsOn(frequency)) ears.add(ear.translator().listensOn());
            for (Map.Entry<UUID, TowerEnd> one : ends.entrySet()) {
                UUID id = one.getKey();
                if (!one.getValue().answers() || !one.getValue().receives().contains(frequency) || ears.contains(id)) continue;
                float heard = reach.at(relay.indexOf(id)) * (step == null ? 1f : step.heard());
                Antenna tower = towerOf(relay, id);
                if (heard <= 0f || tower == null || id.equals(own) || tower.sharesSiteWith(mine)) continue;
                if (step != null) goesOn.add(step);
                Listener listener = new Listener(id, frequency);
                Way known = listeners.get(listener);
                if (known != null && known.heard() >= heard) continue;
                List<Hop> way = new ArrayList<>(before);
                measured &= hops(relay, ends, mine, reach, id, frequency, way);
                listeners.put(listener, new Way(way, heard));
            }
        }
        List<Way> ways = new ArrayList<>(listeners.values());
        Set<ModuleNode.Id> shown = new HashSet<>();
        for (Repeaters.Carry<UUID> carry : goesOn) shown.add(carry.repeater().receiver());
        behind.forEach((carry, way) -> {
            if (!way.isEmpty() && shown.add(carry.repeater().receiver())) ways.add(new Way(way, carry.heard()));
        });
        ways.sort(Comparator.comparingInt((Way way) -> way.hops().size()).thenComparingDouble(Way::heard).reversed());
        return new Trace(ways.size() > MOST_WAYS ? ways.subList(0, MOST_WAYS) : ways, !measured);
    }
}
