package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

public final class PathLossCache implements LinkLosses {
    public record Settings(double traceBlocks, double fanBlocks, double wavelengthBlocks, int coarseCellBlocks,
                           int farEdges, int maxFarSamples, int readBudget, int maxAgeTicks, double moveBlocks,
                           Escape.Search escape, double scatterFloorDb, double moveShare, double moveCapBlocks,
                           int ageCapTicks, double idleShare, int mastsPerRadio,
                           boolean groundReflection, boolean buildingReflection, double worldRadiusBlocks) {
        public Settings(double traceBlocks, double fanBlocks, double wavelengthBlocks, int coarseCellBlocks,
                        int farEdges, int maxFarSamples, int readBudget, int maxAgeTicks, double moveBlocks,
                        Escape.Search escape, double scatterFloorDb, double moveShare, double moveCapBlocks,
                        int ageCapTicks, double idleShare, int mastsPerRadio,
                        boolean groundReflection, boolean buildingReflection) {
            this(traceBlocks, fanBlocks, wavelengthBlocks, coarseCellBlocks, farEdges, maxFarSamples, readBudget,
                    maxAgeTicks, moveBlocks, escape, scatterFloorDb, moveShare, moveCapBlocks, ageCapTicks, idleShare,
                    mastsPerRadio, groundReflection, buildingReflection, TerrainProfile.WORLD_RADIUS_BLOCKS);
        }

        public Settings(double traceBlocks, double fanBlocks, double wavelengthBlocks, int coarseCellBlocks,
                        int farEdges, int maxFarSamples, int readBudget, int maxAgeTicks, double moveBlocks,
                        Escape.Search escape, double scatterFloorDb, double moveShare, double moveCapBlocks,
                        int ageCapTicks, double idleShare, int mastsPerRadio) {
            this(traceBlocks, fanBlocks, wavelengthBlocks, coarseCellBlocks, farEdges, maxFarSamples, readBudget,
                    maxAgeTicks, moveBlocks, escape, scatterFloorDb, moveShare, moveCapBlocks, ageCapTicks, idleShare,
                    mastsPerRadio, false, false);
        }

        public static final Settings DEFAULTS = new Settings(24, 8, 3.0, 8, 3, 512, 4_000, 40, 1.0,
                Escape.Search.DEFAULTS, 30.0, 0.031_25, 4.0, 400, 0.25, 3, false, false);

        public double moveBlocksFor(double linkBlocks) {
            return Mth.clamp(linkBlocks * moveShare, moveBlocks, Math.max(moveBlocks, moveCapBlocks));
        }

        public int maxAgeFor(double linkBlocks) {
            double grown = maxAgeTicks * Math.max(1, linkBlocks / 32.0);
            return (int) Mth.clamp(grown, maxAgeTicks, Math.max(maxAgeTicks, ageCapTicks));
        }

        public Settings withoutScatterFloor() {
            return new Settings(traceBlocks, fanBlocks, wavelengthBlocks, coarseCellBlocks, farEdges,
                    maxFarSamples, readBudget, maxAgeTicks, moveBlocks, escape, 0, moveShare, moveCapBlocks,
                    ageCapTicks, idleShare, mastsPerRadio, groundReflection, buildingReflection, worldRadiusBlocks);
        }

        public Settings withWorldRadius(double blocks) {
            return new Settings(traceBlocks, fanBlocks, wavelengthBlocks, coarseCellBlocks, farEdges,
                    maxFarSamples, readBudget, maxAgeTicks, moveBlocks, escape, scatterFloorDb, moveShare,
                    moveCapBlocks, ageCapTicks, idleShare, mastsPerRadio, groundReflection, buildingReflection,
                    blocks);
        }

        public Settings flatWorld() {
            return withWorldRadius(Double.POSITIVE_INFINITY);
        }
    }

    public record Stats(int links, int traced, int waiting, int reads, int checked) {}

    private static final class Entry {
        volatile float lossDb = Float.NaN;
        volatile Frequency frequency;
        Vec3 first = Vec3.ZERO, second = Vec3.ZERO;
        long tracedTick = Long.MIN_VALUE;
        long seenTick;
        volatile boolean changed;
        float coverDb;
    }

    private record Work(Entry entry, ResourceKey<Level> dimension, Vec3 from, Vec3 to, Frequency frequency,
                        float capDb, float coverDb) {}

    private static final int URGENCY_LEVELS = 6;
    private static final int PRUNE_EVERY_TICKS = 20;

    private final Map<UUID, Map<UUID, Entry>> entries = new ConcurrentHashMap<>();
    private final WaysOut waysOut = new WaysOut();
    private static final double COVER_SHARE = 0.1;
    private static final float COVER_CHANGE_DB = 3f;
    private final Map<UUID, Cover> coverLoss = new ConcurrentHashMap<>();
    private final Map<UUID, Map<UUID, Entry>> entryLinks = new ConcurrentHashMap<>();

    @Override
    public float lossDb(RadioDevice a, RadioDevice b) {
        Entry entry = find(a.id(), b.id());
        if (entry == null) return 0f;
        if (entry.frequency == null || !entry.frequency.equals(a.frequency())) return 0f;
        float loss = entry.lossDb;
        return Float.isNaN(loss) ? 0f : loss;
    }

    public int size() {
        int size = 0;
        for (Map<UUID, Entry> inner : entries.values()) size += inner.size();
        return size;
    }

    public void clear() {
        coverLoss.clear();
        entries.clear();
        entryLinks.clear();
        waysOut.clear();
    }

    public WaysOut.Stats waysOutStats() {
        return waysOut.stats();
    }

    public void blockChanged(int x, int y, int z, Settings settings) {
        waysOut.forget(x, y, z);
        Vec3 at = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        double near = Math.max(settings.traceBlocks(), settings.coarseCellBlocks());
        double nearSquared = near * near;
        double coverNear = Math.max(near, settings.escape().blocks());
        coverLoss.replaceAll((id, cover) -> cover.at().distanceToSqr(at) <= coverNear * coverNear
                ? cover.outdated() : cover);
        markChanged(entries, at, nearSquared);
        markChanged(entryLinks, at, nearSquared);
    }

    private static void markChanged(Map<UUID, Map<UUID, Entry>> links, Vec3 at, double nearSquared) {
        for (Map<UUID, Entry> inner : links.values()) {
            for (Entry entry : inner.values()) {
                if (!entry.changed && distanceToPathSquared(at, entry.first, entry.second) <= nearSquared) {
                    entry.changed = true;
                }
            }
        }
    }

    private static double distanceToPathSquared(Vec3 at, Vec3 from, Vec3 to) {
        Vec3 along = to.subtract(from);
        double length = along.lengthSqr();
        if (length < 1.0e-6) return at.distanceToSqr(from);
        double how = Mth.clamp(at.subtract(from).dot(along) / length, 0, 1);
        return at.distanceToSqr(from.add(along.scale(how)));
    }

    private void queueEntryLinks(Snapshot snapshot, Settings settings, List<List<Work>> queue,
                                 Predicate<UUID> speaking, long tick) {
        if (snapshot.relays().isEmpty()) return;
        float capDb = (float) snapshot.signal().obstructionRangeDb() + 1f;
        List<Antenna> reachable = new ArrayList<>();
        for (RadioDevice radio : snapshot.byId().values()) {
            Relay relay = snapshot.relays().get(radio.dimension());
            if (relay == null || relay.isEmpty()) continue;

            reachable.clear();
            for (Antenna mast : relay.antennas()) {
                if (mast.role() == AntennaRole.NOTHING) continue;
                if (snapshot.signal().quality(snapshot.signal()
                        .marginDb(radio.position(), mast.tip(), -(mast.gainDb(radio.position(), snapshot.signal(), radio.frequency()) + radio.gainDb()))) <= 0f) continue;
                reachable.add(mast);
            }
            if (reachable.size() > settings.mastsPerRadio()) {
                reachable.sort(java.util.Comparator.comparingDouble(m -> m.tip().distanceToSqr(radio.position())));
                reachable.subList(settings.mastsPerRadio(), reachable.size()).clear();
            }

            if (reachable.isEmpty()) continue;
            float coverDb = coverLossDb(radio);
            Map<UUID, Entry> mine = entryLinks.computeIfAbsent(radio.id(), id -> new ConcurrentHashMap<>());
            for (Antenna mast : reachable) {
                Entry entry = mine.computeIfAbsent(mast.id(), id -> new Entry());
                entry.seenTick = tick;
                double apart = radio.position().distanceTo(mast.tip());
                double moved = settings.moveBlocksFor(apart);
                int urgency;
                if (entry.tracedTick == Long.MIN_VALUE) urgency = 0;
                else if (entry.changed || entry.first.distanceToSqr(radio.position()) >= moved * moved
                        || Math.abs(coverDb - entry.coverDb) >= COVER_CHANGE_DB
                        || entry.frequency == null || !entry.frequency.equals(radio.frequency())) urgency = 2;
                else if (tick - entry.tracedTick >= settings.maxAgeFor(apart)) urgency = 4;
                else continue;
                boolean active = isSpeaking(radio, speaking);
                queue.get(active ? urgency : urgency + 1)
                        .add(new Work(entry, radio.dimension(), radio.position(), mast.tip(), radio.frequency(), capDb,
                                coverDb));
            }
        }
    }

    private void coverLosses(Snapshot snapshot, Function<ResourceKey<Level>, @Nullable BlockSource> worlds,
                             BlockLoss materials, Settings settings, BuildingTrace.Budget budget, long tick) {
        coverLoss.keySet().retainAll(snapshot.byId().keySet());
        if (snapshot.relays().isEmpty()) return;
        float capDb = (float) snapshot.signal().obstructionRangeDb() + 1f;
        for (RadioDevice device : snapshot.byId().values()) {
            if (budget.exhausted()) break;
            Cover was = coverLoss.get(device.id());
            if (was != null && !was.old() && tick - was.tick() < settings.escape().holdTicks()
                    && was.at().distanceToSqr(device.position()) < 1.0) {
                continue;
            }
            BlockSource blocks = worlds.apply(device.dimension());
            if (blocks == null) continue;
            Escape out = waysOut.at(blocks, materials, device.position(), device.position().add(0, 512, 0),
                    settings.escape(), capDb, budget, tick);
            coverLoss.put(device.id(), new Cover(device.position(), out.lossDb(), tick, false));
        }
    }

    @Override
    public float entryLossDb(RadioDevice radio, Antenna mast) {
        Map<UUID, Entry> mine = entryLinks.get(radio.id());
        Entry entry = mine == null ? null : mine.get(mast.id());
        if (entry == null || Float.isNaN(entry.lossDb) || entry.frequency == null
                || !entry.frequency.equals(radio.frequency())) return coverLossDb(radio);
        return entry.lossDb;
    }

    @Override
    public float coverLossDb(RadioDevice device) {
        Cover cover = coverLoss.get(device.id());
        return cover == null ? 0f : cover.lossDb();
    }

    private record Cover(Vec3 at, float lossDb, long tick, boolean old) {
        Cover outdated() {
            return new Cover(at, lossDb, tick, true);
        }
    }

    public Stats update(Snapshot snapshot, Function<ResourceKey<Level>, @Nullable BlockSource> worlds, BlockLoss materials,
                        Settings settings, Predicate<UUID> speaking, long tick) {
        List<List<Work>> queue = new ArrayList<>(URGENCY_LEVELS);
        for (int i = 0; i < URGENCY_LEVELS; i++) queue.add(new ArrayList<>());
        int links = 0, checked = 0;

        for (Map.Entry<Frequency, List<RadioDevice>> group : snapshot.byFrequency().entrySet()) {
            List<RadioDevice> devices = group.getValue();
            Neighbourhood near = new Neighbourhood(devices, snapshot.signal().rangeBlocks());
            for (int i = 0; i < devices.size(); i++) {
                RadioDevice a = devices.get(i);
                IntArrayList nearby = near.after(devices, i);
                for (int at = 0; at < nearby.size(); at++) {
                    int j = nearby.getInt(at);
                    RadioDevice b = devices.get(j);
                    checked++;
                    float openMarginDb = marginIfCarriesAudio(a, b, snapshot.signal());
                    if (openMarginDb <= 0) continue;
                    links++;
                    boolean ordered = a.id().compareTo(b.id()) < 0;
                    RadioDevice first = ordered ? a : b, second = ordered ? b : a;
                    Entry entry = entries.computeIfAbsent(first.id(), id -> new ConcurrentHashMap<>())
                            .computeIfAbsent(second.id(), id -> new Entry());
                    entry.seenTick = tick;

                    double apart = first.position().distanceTo(second.position());
                    double moved = settings.moveBlocksFor(apart);
                    double moveSquared = moved * moved;
                    int urgency;
                    if (entry.tracedTick == Long.MIN_VALUE) urgency = 0;
                    else if (entry.changed
                            || entry.first.distanceToSqr(first.position()) >= moveSquared
                            || entry.second.distanceToSqr(second.position()) >= moveSquared
                            || entry.frequency == null || !entry.frequency.equals(first.frequency())) urgency = 2;
                    else if (tick - entry.tracedTick >= settings.maxAgeFor(apart)) urgency = 4;
                    else continue;
                    boolean active = isSpeaking(a, speaking) || isSpeaking(b, speaking);
                    queue.get(active ? urgency : urgency + 1).add(new Work(entry, first.dimension(),
                            first.position(), second.position(), first.frequency(),
                            (float) snapshot.signal().obstructionRangeDb() + 1f, 0f));
                }
            }
        }

        BuildingTrace.Budget budget = new BuildingTrace.Budget(settings.readBudget());
        int idleAllowance = (int) Math.max(0, settings.readBudget() * settings.idleShare());
        int idleUsed = 0;
        int traced = 0, waiting = 0;
        coverLosses(snapshot, worlds, materials, settings,
                new BuildingTrace.Budget((int) Math.max(1, settings.readBudget() * COVER_SHARE)), tick);
        queueEntryLinks(snapshot, settings, queue, speaking, tick);
        for (int level = 0; level < queue.size(); level++) {
            boolean idle = level % 2 == 1;
            for (Work work : queue.get(level)) {
                if (budget.exhausted() || (idle && idleUsed >= idleAllowance)) {
                    waiting++;
                    continue;
                }
                int before = budget.reads();
                BlockSource blocks = worlds.apply(work.dimension());
                float loss = 0f;
                if (blocks != null) {
                    Escape first = waysOut.at(blocks, materials, work.from(), work.to(),
                            settings.escape(), work.capDb(), budget, tick);
                    Escape second = waysOut.at(blocks, materials, work.to(), work.from(),
                            settings.escape(), work.capDb(), budget, tick);
                    double frequencyMhz = work.frequency().megahertz();
                    double wavelength = settings.wavelengthBlocks() > 0.0 ? work.frequency().wavelengthBlocks() : 0.0;
                    if (!(wavelength > 0.0) || !Double.isFinite(wavelength)) wavelength = settings.wavelengthBlocks();
                    loss = PathTrace.lossDb(blocks, materials, work.from(), work.to(),
                            settings, work.capDb(), budget, first, second, frequencyMhz, wavelength);
                    loss = Reflections.effectiveLoss(blocks, materials, work.from(), work.to(), frequencyMhz, wavelength,
                            loss, settings, budget);
                }
                Entry entry = work.entry();
                entry.first = work.from();
                entry.second = work.to();
                entry.frequency = work.frequency();
                entry.tracedTick = tick;
                entry.lossDb = loss;
                entry.coverDb = work.coverDb();
                entry.changed = false;
                traced++;
                if (idle) idleUsed += budget.reads() - before;
            }
        }

        if (tick % PRUNE_EVERY_TICKS == 0) prune(tick);
        return new Stats(links, traced, waiting, budget.reads(), checked);
    }

    private static final class Neighbourhood {
        private final Map<ResourceKey<Level>, Long2ObjectMap<IntArrayList>> byDimension = new HashMap<>();
        private final IntArrayList loud = new IntArrayList();
        private final double cellBlocks;
        private final IntArrayList found = new IntArrayList();

        Neighbourhood(List<RadioDevice> devices, double rangeBlocks) {
            this.cellBlocks = Math.max(1, rangeBlocks);
            for (int i = 0; i < devices.size(); i++) {
                RadioDevice device = devices.get(i);
                if (device.gainDb() > 0) {
                    loud.add(i);
                    continue;
                }
                byDimension.computeIfAbsent(device.dimension(), d -> new Long2ObjectOpenHashMap<>())
                        .computeIfAbsent(key(cell(device.position().x), cell(device.position().z)),
                                k -> new IntArrayList())
                        .add(i);
            }
        }

        IntArrayList after(List<RadioDevice> devices, int i) {
            found.clear();
            RadioDevice a = devices.get(i);
            if (a.gainDb() > 0) {
                for (int j = i + 1; j < devices.size(); j++) found.add(j);
                return found;
            }
            Long2ObjectMap<IntArrayList> squares = byDimension.get(a.dimension());
            if (squares != null) {
                long x = cell(a.position().x), z = cell(a.position().z);
                for (long dx = -1; dx <= 1; dx++) {
                    for (long dz = -1; dz <= 1; dz++) {
                        IntArrayList square = squares.get(key(x + dx, z + dz));
                        if (square == null) continue;
                        for (int at = 0; at < square.size(); at++) {
                            int j = square.getInt(at);
                            if (j > i) found.add(j);
                        }
                    }
                }
            }
            for (int at = 0; at < loud.size(); at++) {
                int j = loud.getInt(at);
                if (j > i) found.add(j);
            }
            return found;
        }

        private long cell(double at) {
            return (long) Math.floor(at / cellBlocks);
        }

        private static long key(long x, long z) {
            return (x << 32) ^ (z & 0xFFFF_FFFFL);
        }
    }

    private static float marginIfCarriesAudio(RadioDevice a, RadioDevice b, SignalModel signal) {
        if (!((a.transmits() && b.receives()) || (b.transmits() && a.receives()))) return 0f;
        if (a.holder() != null && a.holder().equals(b.holder())) return 0f;
        if (!a.dimension().equals(b.dimension())) return 0f;
        return (float) Math.max(0, signal.marginDb(a.position(), b.position(),
                -(a.gainDb() + b.gainDb())));
    }

    private static boolean isSpeaking(RadioDevice device, Predicate<UUID> speaking) {
        return device.holder() != null && device.transmits() && speaking.test(device.holder());
    }

    @Nullable
    private Entry find(UUID a, UUID b) {
        boolean ordered = a.compareTo(b) < 0;
        Map<UUID, Entry> inner = entries.get(ordered ? a : b);
        return inner == null ? null : inner.get(ordered ? b : a);
    }

    private void prune(long tick) {
        prune(entries, tick);
        prune(entryLinks, tick);
    }

    private static void prune(Map<UUID, Map<UUID, Entry>> links, long tick) {
        links.values().forEach(inner -> inner.values().removeIf(entry -> tick - entry.seenTick > PRUNE_EVERY_TICKS));
        links.values().removeIf(Map::isEmpty);
    }
}
