package dev.openchannel.signal;

import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    private final Map<Pair, Entry> byPair = new HashMap<>();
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

    public int update(ResourceKey<Level> dimension, List<Antenna> antennas, SignalModel signal,
                      @Nullable BlockSource blocks, BlockLoss materials, PathLossCache.Settings settings,
                      BuildingTrace.Budget budget) {
        if (blocks == null || antennas.size() < 2) return 0;
        float capDb = (float) signal.obstructionRangeDb() + 1f;
        int traced = 0;
        for (int i = 0; i < antennas.size() && !budget.exhausted(); i++) {
            Antenna a = antennas.get(i);
            for (int j = i + 1; j < antennas.size() && !budget.exhausted(); j++) {
                Antenna b = antennas.get(j);
                Vec3 from = a.tip(), to = b.tip();
                if (signal.quality(signal.marginDb(from, to, -(a.gainDb(to, signal) + b.gainDb(from, signal)))) <= 0f) continue;

                Pair pair = Pair.of(a.id(), b.id());
                Entry entry = byPair.computeIfAbsent(pair, key -> new Entry());
                if (!needsTracing(entry, from, to)) continue;

                float was = entry.lossDb;
                boolean knewBefore = entry.known;
                entry.lossDb = PathTrace.lossDb(blocks, materials, from, to, settings, capDb, budget);
                entry.tracedFrom = from;
                entry.tracedTo = to;
                entry.known = true;
                entry.changed = false;
                traced++;
                if (!knewBefore || Math.abs(was - entry.lossDb) > 0.01f) generation++;
            }
        }
        return traced;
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
        for (Entry entry : byPair.values()) {
            if (!entry.known || entry.changed) continue;
            if (entry.tracedFrom == null || entry.tracedTo == null) continue;
            if (flatDistanceToPathSquared(x + 0.5, z + 0.5, entry.tracedFrom, entry.tracedTo) <= near) {
                entry.changed = true;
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

    public void forgetAllBut(java.util.Set<UUID> standing) {
        byPair.keySet().removeIf(pair -> !standing.contains(pair.low()) || !standing.contains(pair.high()));
    }

    public void clear() {
        byPair.clear();
        generation++;
    }

    public static BuildingTrace.Budget budgetFrom(PathLossCache.Settings settings) {
        return new BuildingTrace.Budget((int) Math.max(1, settings.readBudget() * BUDGET_SHARE));
    }
}
