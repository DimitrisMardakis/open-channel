package dev.openchannel.signal;

import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class MastLosses implements PathLosses {
    public static final double BUDGET_SHARE = 0.25;
    public static final double REST_BLOCKS = 32.0;

    private static final class Entry {
        @Nullable Vec3 tracedFrom;
        @Nullable Vec3 tracedTo;
        float lossDb;
        boolean known;
        boolean changed;
    }

    private record Pair(UUID low, UUID high) {
        static Pair of(UUID a, UUID b) {
            return a.compareTo(b) <= 0 ? new Pair(a, b) : new Pair(b, a);
        }
    }

    private static final class Watch {
        final Map<UUID, Antenna> checked = new HashMap<>();
        final Set<UUID> pending = new LinkedHashSet<>();
        final Set<UUID> changed = new HashSet<>();
        @Nullable UUID first;
    }

    private final Map<Pair, Entry> byPair = new HashMap<>();
    private final Set<Pair> marked = new LinkedHashSet<>();
    private final Map<ResourceKey<Level>, Watch> watches = new HashMap<>();
    @Nullable private SignalModel lastSignal;
    private long generation;

    public long generation() {
        return generation;
    }

    public int size() {
        return byPair.size();
    }

    @Override
    public float lossDb(ResourceKey<Level> dimension, Antenna a, Antenna b) {
        Entry entry = byPair.get(Pair.of(a.id(), b.id()));
        return entry != null && entry.known ? entry.lossDb : 0f;
    }

    @Override
    public boolean known(ResourceKey<Level> dimension, Antenna a, Antenna b) {
        Entry entry = byPair.get(Pair.of(a.id(), b.id()));
        return entry != null && entry.known;
    }

    public void measureFirst(ResourceKey<Level> dimension, UUID antenna) {
        Watch watch = watches.get(dimension);
        if (watch != null) watch.first = antenna;
    }

    public Set<UUID> drainChanged(ResourceKey<Level> dimension) {
        Watch watch = watches.get(dimension);
        if (watch == null || watch.changed.isEmpty()) return Set.of();
        Set<UUID> out = Set.copyOf(watch.changed);
        watch.changed.clear();
        return out;
    }

    public int update(ResourceKey<Level> dimension, List<Antenna> antennas, SignalModel signal,
                      @Nullable BlockSource blocks, BlockLoss materials, PathLossCache.Settings settings,
                      BuildingTrace.Budget budget) {
        Watch watch = watches.computeIfAbsent(dimension, key -> new Watch());
        if (!signal.equals(lastSignal)) {
            lastSignal = signal;
            watches.values().forEach(each -> each.checked.clear());
        }
        Map<UUID, Antenna> byId = new HashMap<>(antennas.size() * 2);
        for (Antenna a : antennas) {
            byId.put(a.id(), a);
            Antenna was = watch.checked.get(a.id());
            if (was == null || Relay.movedApart(was, a, REST_BLOCKS)) watch.pending.add(a.id());
        }
        watch.checked.keySet().retainAll(byId.keySet());
        if (blocks == null || antennas.size() < 2) return 0;

        float capDb = (float) signal.obstructionRangeDb() + 1f;
        int traced = 0;
        if (watch.first != null && watch.pending.remove(watch.first)) {
            List<UUID> behind = List.copyOf(watch.pending);
            watch.pending.clear();
            watch.pending.add(watch.first);
            watch.pending.addAll(behind);
        }
        watch.first = null;
        Iterator<UUID> rows = watch.pending.iterator();
        while (rows.hasNext() && !budget.exhausted()) {
            Antenna a = byId.get(rows.next());
            if (a == null) {
                rows.remove();
                continue;
            }
            boolean whole = true;
            for (Antenna b : antennas) {
                if (b == a) continue;
                if (budget.exhausted()) {
                    whole = false;
                    break;
                }
                traced += look(watch, a, b, signal, blocks, materials, settings, capDb, budget);
            }
            if (whole) {
                rows.remove();
                watch.checked.put(a.id(), a);
            }
        }
        Iterator<Pair> again = marked.iterator();
        while (again.hasNext() && !budget.exhausted()) {
            Pair pair = again.next();
            Antenna a = byId.get(pair.low()), b = byId.get(pair.high());
            if (a == null || b == null) continue;
            traced += look(watch, a, b, signal, blocks, materials, settings, capDb, budget);
            again.remove();
        }
        return traced;
    }

    private int look(Watch watch, Antenna one, Antenna two, SignalModel signal, BlockSource blocks,
                     BlockLoss materials, PathLossCache.Settings settings, float capDb, BuildingTrace.Budget budget) {
        Pair pair = Pair.of(one.id(), two.id());
        Antenna a = pair.low().equals(one.id()) ? one : two, b = a == one ? two : one;
        Vec3 from = a.tip(), to = b.tip();
        if (!signal.physical()
                && signal.quality(signal.marginDb(from, to, -(a.gainDb(to, signal) + b.gainDb(from, signal)))) <= 0f) {
            return 0;
        }
        Entry entry = byPair.computeIfAbsent(pair, key -> new Entry());
        if (!needsTracing(entry, from, to)) return 0;
        float was = entry.lossDb;
        boolean knewBefore = entry.known;
        entry.lossDb = PathTrace.lossDb(blocks, materials, from, to, settings, capDb, budget);
        entry.tracedFrom = from;
        entry.tracedTo = to;
        entry.known = true;
        entry.changed = false;
        if (!knewBefore || Math.abs(was - entry.lossDb) > 0.01f) {
            watch.changed.add(a.id());
            watch.changed.add(b.id());
        }
        return 1;
    }

    private boolean needsTracing(Entry entry, Vec3 from, Vec3 to) {
        if (!entry.known || entry.changed) return true;
        double rest = REST_BLOCKS * REST_BLOCKS;
        return entry.tracedFrom == null || entry.tracedTo == null
                || entry.tracedFrom.distanceToSqr(from) > rest || entry.tracedTo.distanceToSqr(to) > rest;
    }

    public void blockChanged(int x, int y, int z, double nearBlocks) {
        if (byPair.isEmpty()) return;
        double near = nearBlocks * nearBlocks;
        for (Map.Entry<Pair, Entry> one : byPair.entrySet()) {
            Entry entry = one.getValue();
            if (!entry.known || entry.changed) continue;
            if (entry.tracedFrom == null || entry.tracedTo == null) continue;
            if (flatDistanceToPathSquared(x + 0.5, z + 0.5, entry.tracedFrom, entry.tracedTo) <= near) {
                entry.changed = true;
                marked.add(one.getKey());
            }
        }
    }

    private static double flatDistanceToPathSquared(double x, double z, Vec3 from, Vec3 to) {
        double alongX = to.x - from.x, alongZ = to.z - from.z;
        double length = alongX * alongX + alongZ * alongZ;
        double offX = x - from.x, offZ = z - from.z;
        if (length < 1.0e-6) return offX * offX + offZ * offZ;
        double how = Mth.clamp((offX * alongX + offZ * alongZ) / length, 0, 1);
        double dx = offX - alongX * how, dz = offZ - alongZ * how;
        return dx * dx + dz * dz;
    }

    public void forgetAllBut(Set<UUID> standing) {
        byPair.keySet().removeIf(pair -> !standing.contains(pair.low()) || !standing.contains(pair.high()));
        marked.removeIf(pair -> !standing.contains(pair.low()) || !standing.contains(pair.high()));
    }

    public void clear() {
        byPair.clear();
        marked.clear();
        watches.clear();
        lastSignal = null;
        generation++;
    }

    public static BuildingTrace.Budget budgetFrom(PathLossCache.Settings settings) {
        return new BuildingTrace.Budget((int) Math.max(1, settings.readBudget() * BUDGET_SHARE));
    }
}
