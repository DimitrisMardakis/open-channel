package dev.openchannel.radio;

import dev.openchannel.signal.CutAntenna;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.OpenChannel;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.AutoTune;
import dev.openchannel.signal.Collinear;
import dev.openchannel.signal.Feeder;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.world.BlockAnchor;
import dev.openchannel.world.BlockAnchors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.MainframeBlockEntity;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class AntennaStore extends SavedData {
    private static final String NAME = "openchannel_antennas";
    private static final String TAG_ANTENNAS = "antennas";
    private static final String TAG_ID = "id";
    private static final String TAG_POS = "pos";
    private static final String TAG_MAST = "mast";
    private static final String TAG_NAME = "name";
    private static final String TAG_OWNER = "owner";
    private static final String TAG_FEEDER = "feeder";
    private static final String TAG_SITE = "site";
    private static final String TAG_LANDLINE = "landline";
    private static final String TAG_RUN = "run";
    private static final String TAG_DUPLEXER = "duplexer";
    private static final String TAG_MATCH = "match";
    private static final String TAG_DIPLEXER = "diplexer";
    private static final String TAG_FM_DIPOLE = "fm_dipole";
    private static final String TAG_COLLINEAR = "collinear";
    private static final String TAG_CUT = "collinear_cut";
    private static final String TAG_BANDS = "diplexer_bands";
    private static final String TAG_BRANCHES = "diplexer_branches";
    private static final String TAG_TUNED = "tuned";
    private static final String TAG_COMBINED = "combined";
    private static final String TAG_PANELS = "panels";
    private static final String TAG_UNPOWERED = "unpowered";
    private static final String TAG_CAPACITIES = "capacities";
    private static final String TAG_CAPACITY = "capacity";
    public static final int NAME_LIMIT = 32;

    public static final SavedData.Factory<AntennaStore> FACTORY =
            new SavedData.Factory<>(AntennaStore::new, AntennaStore::load, null);

    private final Map<BlockPos, Entry> byPos = new HashMap<>();
    private final Map<BlockPos, List<Frequency>> bandsAt = new HashMap<>();
    private final Map<BlockPos, List<Antenna.Branch>> branchesAt = new HashMap<>();
    private final Map<BlockPos, List<Frequency>> tuningAt = new HashMap<>();
    private final Map<BlockPos, Integer> combinedAt = new HashMap<>();
    private final Map<Long, Integer> perChunk = new HashMap<>();
    private final Set<BlockPos> unpowered = new HashSet<>();
    private final Map<UUID, Integer> capacities = new HashMap<>();
    private long revision;
    private volatile Set<UUID> stationsLeftOff = Set.of();

    private record Entry(UUID id, BlockPos at, String name, @Nullable UUID owner,
                         int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         List<AntennaMast.MountedPanel> panels, AntennaMatch match, boolean diplexed,
                         boolean fmDipole, @Nullable Collinear collinear) {}

    public AntennaStore() {}

    public static AntennaStore of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static AntennaStore load(CompoundTag tag, HolderLookup.Provider registries) {
        AntennaStore store = new AntennaStore();
        ListTag list = tag.getList(TAG_ANTENNAS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            if (!one.hasUUID(TAG_ID)) continue;
            int[] xyz = one.getIntArray(TAG_POS);
            if (xyz.length != 3) continue;
            BlockPos at = new BlockPos(xyz[0], xyz[1], xyz[2]);
            Entry entry = new Entry(one.getUUID(TAG_ID), at, one.getString(TAG_NAME),
                    one.hasUUID(TAG_OWNER) ? one.getUUID(TAG_OWNER) : null, one.getInt(TAG_MAST),
                    Feeder.byId(one.getString(TAG_FEEDER)),
                    one.hasUUID(TAG_SITE) ? new Antenna.Cabled(one.getUUID(TAG_SITE),
                            Feeder.byId(one.getString(TAG_LANDLINE)), one.getInt(TAG_RUN)) : null,
                    one.getBoolean(TAG_DUPLEXER), AntennaMast.unpacked(one.getIntArray(TAG_PANELS)),
                    AntennaMatch.byId(one.getString(TAG_MATCH)),
                    one.getBoolean(TAG_DIPLEXER), one.getBoolean(TAG_FM_DIPOLE),
                    one.getInt(TAG_COLLINEAR) > 0 ? new Collinear(one.getInt(TAG_COLLINEAR), one.getInt(TAG_CUT)) : null);
            if (store.byPos.put(at, entry) == null) store.countIn(at);
            List<Frequency> bands = frequenciesIn(one, TAG_BANDS), tuning = frequenciesIn(one, TAG_TUNED);
            if (!bands.isEmpty()) store.bandsAt.put(at, bands);
            if (!tuning.isEmpty()) store.tuningAt.put(at, tuning);
            List<Antenna.Branch> branches = new ArrayList<>();
            for (Tag saved : one.getList(TAG_BRANCHES, Tag.TAG_COMPOUND)) {
                CompoundTag branch = (CompoundTag) saved;
                branches.add(new Antenna.Branch(AntennaMatch.byId(branch.getString(TAG_MATCH)),
                        branch.contains(TAG_TUNED) ? Frequency.ofHundredths(Math.max(0, branch.getInt(TAG_TUNED))) : null,
                        branch.getInt(TAG_COMBINED), Set.copyOf(frequenciesIn(branch, TAG_BANDS))));
            }
            if (branches.size() == 2) store.branchesAt.put(at, List.copyOf(branches));
            if (one.getInt(TAG_COMBINED) > 0) store.combinedAt.put(at, one.getInt(TAG_COMBINED));
        }
        for (long at : tag.getLongArray(TAG_UNPOWERED)) store.unpowered.add(BlockPos.of(at));
        for (Tag saved : tag.getList(TAG_CAPACITIES, Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) saved;
            if (one.hasUUID(TAG_SITE)) store.capacities.put(one.getUUID(TAG_SITE), Math.max(0, one.getInt(TAG_CAPACITY)));
        }
        return store;
    }

    private static List<Frequency> frequenciesIn(CompoundTag tag, String key) {
        return Arrays.stream(tag.getIntArray(key)).filter(hundredths -> hundredths >= 0)
                .mapToObj(Frequency::ofHundredths).toList();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Entry entry : byPos.values().stream().sorted(Comparator.comparing(Entry::at)).toList()) {
            CompoundTag one = new CompoundTag();
            one.putUUID(TAG_ID, entry.id());
            one.putIntArray(TAG_POS, new int[]{entry.at().getX(), entry.at().getY(), entry.at().getZ()});
            one.putInt(TAG_MAST, entry.mastBlocks());
            one.putString(TAG_FEEDER, entry.feeder().id());
            if (entry.cabled() != null) {
                one.putUUID(TAG_SITE, entry.cabled().siteId());
                one.putString(TAG_LANDLINE, entry.cabled().cable().id());
                one.putInt(TAG_RUN, entry.cabled().runBlocks());
            }
            one.putString(TAG_NAME, entry.name());
            if (entry.owner() != null) one.putUUID(TAG_OWNER, entry.owner());
            one.putBoolean(TAG_DUPLEXER, entry.duplexed());
            one.putString(TAG_MATCH, entry.match().id());
            one.putBoolean(TAG_DIPLEXER, entry.diplexed());
            one.putBoolean(TAG_FM_DIPOLE, entry.fmDipole());
            if (entry.collinear() != null) {
                one.putInt(TAG_COLLINEAR, entry.collinear().sections());
                one.putInt(TAG_CUT, entry.collinear().cut());
            }
            List<Frequency> bands = bandsAt.get(entry.at());
            if (bands != null && !bands.isEmpty()) {
                one.putIntArray(TAG_BANDS, bands.stream().mapToInt(Frequency::hundredths).toArray());
            }
            if (!tuningAt(entry.at()).isEmpty()) {
                one.putIntArray(TAG_TUNED, tuningAt(entry.at()).stream().mapToInt(Frequency::hundredths).toArray());
            }
            ListTag branches = new ListTag();
            for (Antenna.Branch branch : branchesAt(entry.at())) {
                CompoundTag saved = new CompoundTag();
                saved.putString(TAG_MATCH, branch.match().id());
                if (branch.tuned() != null) saved.putInt(TAG_TUNED, branch.tuned().hundredths());
                if (branch.combined() > 0) saved.putInt(TAG_COMBINED, branch.combined());
                if (!branch.carries().isEmpty()) {
                    saved.putIntArray(TAG_BANDS, branch.carries().stream().mapToInt(Frequency::hundredths).sorted().toArray());
                }
                branches.add(saved);
            }
            if (!branches.isEmpty()) one.put(TAG_BRANCHES, branches);
            if (combinedAt(entry.at()) > 0) one.putInt(TAG_COMBINED, combinedAt(entry.at()));
            if (!entry.panels().isEmpty()) one.putIntArray(TAG_PANELS, AntennaMast.packed(entry.panels()));
            list.add(one);
        }
        tag.put(TAG_ANTENNAS, list);
        if (!unpowered.isEmpty()) tag.putLongArray(TAG_UNPOWERED, unpowered.stream().mapToLong(BlockPos::asLong).toArray());
        ListTag rooms = new ListTag();
        capacities.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(site -> {
            if (wiredTo(site.getKey()) == 0) return;
            CompoundTag one = new CompoundTag();
            one.putUUID(TAG_SITE, site.getKey());
            one.putInt(TAG_CAPACITY, site.getValue());
            rooms.add(one);
        });
        if (!rooms.isEmpty()) tag.put(TAG_CAPACITIES, rooms);
        return tag;
    }

    public void remember(BlockPos at, String name, @Nullable UUID owner, int mastBlocks, Feeder feeder,
                         @Nullable Antenna.Cabled cabled, boolean duplexed) {
        remember(at, name, owner, mastBlocks, feeder, cabled, duplexed, List.of());
    }

    public void remember(BlockPos at, String name, @Nullable UUID owner, int mastBlocks, Feeder feeder,
                         @Nullable Antenna.Cabled cabled, boolean duplexed, List<AntennaMast.MountedPanel> panels) {
        remember(at, name, owner, mastBlocks, feeder, cabled, duplexed, panels, AntennaMatch.NONE, false, false);
    }

    public void remember(BlockPos at, String name, @Nullable UUID owner, int mastBlocks, Feeder feeder,
                         @Nullable Antenna.Cabled cabled, boolean duplexed, List<AntennaMast.MountedPanel> panels,
                         AntennaMatch match, boolean diplexed, boolean fmDipole) {
        Entry was = byPos.get(at);
        UUID id = was != null ? was.id() : UUID.randomUUID();
        Entry now = new Entry(id, at.immutable(), name, owner, mastBlocks, feeder, cabled, duplexed,
                List.copyOf(panels), match == null ? AntennaMatch.NONE : match, diplexed, fmDipole,
                was == null ? null : was.collinear());
        if (!now.equals(was)) {
            if (byPos.put(now.at(), now) == null) countIn(now.at());
            revision++;
            setDirty();
        }
    }

    public void measure(BlockPos at, int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled) {
        Entry was = byPos.get(at);
        measure(at, mastBlocks, feeder, cabled, was == null ? AntennaMatch.NONE : was.match());
    }

    public void measure(BlockPos at, int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled,
                        AntennaMatch match) {
        Entry was = byPos.get(at);
        measure(at, mastBlocks, feeder, cabled, match, was != null && was.diplexed());
    }

    public void measure(BlockPos at, int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled,
                        AntennaMatch match, boolean diplexed) {
        Entry was = byPos.get(at);
        measure(at, mastBlocks, feeder, cabled, match, diplexed, was != null && was.fmDipole());
    }

    public void measure(BlockPos at, int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled,
                        AntennaMatch match, boolean diplexed, boolean fmDipole) {
        Entry was = byPos.get(at);
        measure(at, mastBlocks, feeder, cabled, match, diplexed, was != null && was.duplexed(), fmDipole);
    }

    public void measure(BlockPos at, int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled,
                        AntennaMatch match, boolean diplexed, boolean duplexed, boolean fmDipole) {
        Entry was = byPos.get(at);
        remember(at, was == null ? "" : was.name(), was == null ? null : was.owner(), mastBlocks, feeder, cabled,
                duplexed, was == null ? List.of() : was.panels(), match, diplexed, fmDipole);
    }

    public List<AntennaMast.MountedPanel> panelsAt(BlockPos at) {
        Entry entry = byPos.get(at);
        return entry == null ? List.of() : entry.panels();
    }

    public void setPanels(BlockPos at, List<AntennaMast.MountedPanel> panels) {
        Entry was = byPos.get(at);
        if (was == null || was.panels().equals(panels)) return;
        storeEntry(new Entry(was.id(), was.at(), was.name(), was.owner(), was.mastBlocks(), was.feeder(), was.cabled(),
                was.duplexed(), List.copyOf(panels), was.match(), was.diplexed(), was.fmDipole(),
                was.collinear()));
    }

    public void setCollinear(BlockPos at, @Nullable Collinear collinear) {
        Entry was = byPos.get(at);
        if (was == null || Objects.equals(was.collinear(), collinear)) return;
        storeEntry(new Entry(was.id(), was.at(), was.name(), was.owner(), was.mastBlocks(), was.feeder(), was.cabled(),
                was.duplexed(), was.panels(), was.match(), was.diplexed(), was.fmDipole(), collinear));
    }

    public void setAntennaName(BlockPos at, String name) {
        Entry was = byPos.get(at);
        if (was == null) return;
        String cut = name.length() > NAME_LIMIT
                ? name.substring(0, NAME_LIMIT) : name;
        if (cut.equals(was.name())) return;
        storeEntry(new Entry(was.id(), was.at(), cut, was.owner(), was.mastBlocks(), was.feeder(), was.cabled(),
                was.duplexed(), was.panels(), was.match(), was.diplexed(), was.fmDipole(),
                was.collinear()));
    }

    private void storeEntry(Entry now) {
        byPos.put(now.at(), now);
        revision++;
        setDirty();
    }

    public record Snapshot(BlockPos at, String name, int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled,
                           boolean fmDipole, @Nullable Collinear collinear, List<AntennaMast.MountedPanel> panels) {
        public boolean hasTopElement() {
            return fmDipole || collinear != null || !panels.isEmpty();
        }

        public boolean outsideAntenna(@Nullable Frequency frequency) {
            if (!AntennaMatching.fmBroadcast(frequency) || !hasTopElement() || fmDipole) return false;
            for (AntennaMast.MountedPanel panel : panels) {
                if (panel.yagi() == null || panel.yagi().carries(frequency)) return false;
            }
            return collinear == null || !collinear.carries(frequency);
        }

        @Nullable
        public CutAntenna onlyCut() {
            if (fmDipole || panels.size() + (collinear == null ? 0 : 1) != 1) return null;
            return collinear != null ? collinear : panels.getFirst().yagi();
        }
    }

    @Nullable
    public Snapshot snapshotOf(BlockPos at) {
        Entry entry = byPos.get(at);
        return entry == null ? null : new Snapshot(entry.at(), entry.name(), entry.mastBlocks(), entry.feeder(),
                entry.cabled(), entry.fmDipole(), entry.collinear(), entry.panels());
    }

    public record Base(BlockPos at, String name, int mastBlocks, Feeder feeder) {}

    public List<Base> basesOnSite(UUID siteId) {
        List<Base> out = new ArrayList<>();
        for (Entry entry : byPos.values()) {
            if (entry.cabled() == null || !entry.cabled().siteId().equals(siteId)) continue;
            out.add(new Base(entry.at(), entry.name(), entry.mastBlocks(), entry.feeder()));
        }
        out.sort(Comparator.comparing(Base::at));
        return out;
    }

    //an antenna without power is left out of the network entirely, on a site or not
    public void setPowered(BlockPos at, boolean powered) {
        if (powered ? unpowered.remove(at) : unpowered.add(at.immutable())) {
            revision++;
            setDirty();
        }
    }

    public boolean powered(BlockPos at) {
        return !unpowered.contains(at);
    }

    public void setBands(BlockPos at, List<Frequency> bands, List<Antenna.Branch> branches) {
        if (bandsAt(at).equals(bands) && branchesAt(at).equals(branches)) return;
        if (bands.isEmpty()) bandsAt.remove(at);
        else bandsAt.put(at.immutable(), List.copyOf(bands));
        if (branches.isEmpty()) branchesAt.remove(at);
        else branchesAt.put(at.immutable(), List.copyOf(branches));
        revision++;
        setDirty();
    }

    public List<Frequency> bandsAt(BlockPos at) {
        return bandsAt.getOrDefault(at, List.of());
    }

    public List<Antenna.Branch> branchesAt(BlockPos at) {
        return branchesAt.getOrDefault(at, List.of());
    }

    public void setTuning(BlockPos at, List<Frequency> tuning) {
        if (tuningAt(at).equals(tuning)) return;
        if (tuning.isEmpty()) tuningAt.remove(at);
        else tuningAt.put(at.immutable(), List.copyOf(tuning));
        revision++;
        setDirty();
    }

    public List<Frequency> tuningAt(BlockPos at) {
        return tuningAt.getOrDefault(at, List.of());
    }

    public void setCombined(BlockPos at, int inputs) {
        if (combinedAt(at) == inputs) return;
        if (inputs == 0) combinedAt.remove(at);
        else combinedAt.put(at.immutable(), inputs);
        revision++;
        setDirty();
    }

    public int combinedAt(BlockPos at) {
        return combinedAt.getOrDefault(at, 0);
    }

    private List<Frequency> tuningOf(Entry entry) {
        if (entry.match().holdsItsTuning()) return tuningAt(entry.at());
        List<Frequency> bands = bandsAt(entry.at());
        if (entry.diplexed() || entry.match() == AntennaMatch.NONE || bands.isEmpty()) return List.of();
        return List.of(bands.getFirst());
    }

    public void forget(BlockPos at) {
        if (unpowered.remove(at)) setDirty();
        bandsAt.remove(at);
        branchesAt.remove(at);
        tuningAt.remove(at);
        combinedAt.remove(at);
        Entry gone = byPos.remove(at);
        if (gone != null) {
            AutoTune.forget(gone.id());
            countOut(at);
            revision++;
            setDirty();
        }
    }

    public void checkAgain(int chunkX, int chunkZ, MastHeights standing) {
        if (!hasAnythingIn(chunkX, chunkZ)) return;
        List<BlockPos> gone = new ArrayList<>();
        for (Entry entry : byPos.values()) {
            if (entry.at().getX() >> 4 != chunkX || entry.at().getZ() >> 4 != chunkZ) continue;
            Standing really = standing.at(entry.at());
            if (really == null) {
                gone.add(entry.at());
            } else if (really.mastBlocks() != entry.mastBlocks() || really.feeder() != entry.feeder()
                    || !really.panels().equals(entry.panels())) {
                remember(entry.at(), entry.name(), entry.owner(), really.mastBlocks(),
                        really.feeder(), entry.cabled(), entry.duplexed(), really.panels(), entry.match(), entry.diplexed(), entry.fmDipole());
            }
        }
        for (BlockPos at : gone) {
            OpenChannel.LOGGER.info("Antenna at {} is no longer there; forgetting it", at);
            forget(at);
        }
    }

    public record Standing(int mastBlocks, Feeder feeder, List<AntennaMast.MountedPanel> panels) {
        public Standing(int mastBlocks, Feeder feeder) {
            this(mastBlocks, feeder, List.of());
        }
    }

    @FunctionalInterface
    public interface MastHeights {
        @Nullable
        Standing at(BlockPos pos);
    }

    public List<Antenna> antennas(ServerLevel level) {
        BlockAnchor anchor = BlockAnchors.current();
        Map<BlockPos, AntennaRole> roles = RackModuleStore.of(level).roles();
        List<Antenna> out = new ArrayList<>(byPos.size());
        for (Entry entry : byPos.values()) {
            if (unpowered.contains(entry.at())) continue;
            Antenna antenna = standing(level, anchor, entry, roleOf(roles, entry));
            if (antenna != null) out.add(antenna);
        }
        return withinCapacity(level, out);
    }

    @Nullable
    public Antenna antennaAt(ServerLevel level, BlockPos base) {
        Entry entry = byPos.get(base);
        return entry == null ? null : standing(level, BlockAnchors.current(), entry, AntennaRole.NOTHING);
    }

    @Nullable
    private Antenna standing(ServerLevel level, BlockAnchor anchor, Entry entry, AntennaRole role) {
        BlockPos at = entry.at();
        Vec3 foot = anchor.worldPosition(level, at);
        if (foot == null) return null;
        Vec3 top = anchor.worldPosition(level, at.above(entry.mastBlocks()));
        if (top == null) return null;
        return new Antenna(entry.id(), level.dimension(), entry.name(), role, foot, top, entry.mastBlocks(),
                entry.diplexed() || entry.duplexed() ? Set.copyOf(bandsAt(at)) : Set.of(), Set.of(), true, entry.feeder(),
                entry.cabled(), entry.duplexed(), panelsOf(entry, level, anchor, foot, top), entry.match(),
                entry.diplexed(), entry.fmDipole(), tuningOf(entry), branchesAt(at), combinedAt(at),
                entry.collinear());
    }

    public List<UUID> ids() {
        List<UUID> out = new ArrayList<>(byPos.size());
        for (Entry entry : byPos.values()) out.add(entry.id());
        return out;
    }

    public boolean stationLeftOff(UUID station) {
        return stationsLeftOff.contains(station);
    }

    private static List<Antenna.Panel> panelsOf(Entry entry, ServerLevel level, BlockAnchor anchor, Vec3 foot,
                                                Vec3 top) {
        if (entry.panels().isEmpty()) return List.of();
        Vec3 northOfFoot = anchor.worldPosition(level, entry.at().north());
        if (northOfFoot == null) return List.of();
        Vec3 up = top.subtract(foot);
        up = up.lengthSqr() < 1e-9 ? new Vec3(0, 1, 0) : up.normalize();
        Vec3 north = northOfFoot.subtract(foot);
        north = north.subtract(up.scale(north.dot(up)));
        north = north.lengthSqr() < 1e-9 ? new Vec3(0, 0, -1) : north.normalize();
        List<Antenna.Panel> out = new ArrayList<>(entry.panels().size());
        for (AntennaMast.MountedPanel panel : entry.panels()) {
            out.add(Antenna.Panel.of(north, up, PanelAim.bearingOf(panel), PanelAim.tiltOf(panel))
                    .withYagi(panel.yagi()));
        }
        return out;
    }

    @Nullable
    public Vec3 tipOf(ServerLevel level, BlockPos controller) {
        Entry entry = byPos.get(controller);
        return entry == null ? null : BlockAnchors.current().worldPosition(level, controller.above(entry.mastBlocks()));
    }

    @Nullable
    public Vec3 tipOf(ServerLevel level, UUID id) {
        for (Entry entry : byPos.values()) {
            if (entry.id().equals(id)) return tipOf(level, entry.at());
        }
        return null;
    }

    public String nameOf(UUID id) {
        for (Entry entry : byPos.values()) {
            if (entry.id().equals(id)) return entry.name();
        }
        return "";
    }

    public record Seat(UUID id, UUID siteId, int runBlocks, double x, double y, double z) {}

    public static Set<UUID> leftOff(List<Seat> seats, java.util.function.ToIntFunction<UUID> racksOf) {
        Map<UUID, List<Seat>> bySite = new HashMap<>();
        for (Seat seat : seats) bySite.computeIfAbsent(seat.siteId(), id -> new ArrayList<>()).add(seat);
        Set<UUID> evicted = new HashSet<>();
        for (Map.Entry<UUID, List<Seat>> site : bySite.entrySet()) {
            List<Seat> wired = site.getValue();
            int room = racksOf.applyAsInt(site.getKey());
            if (wired.size() <= room) continue;
            wired.sort(Comparator.comparingInt(Seat::runBlocks).thenComparingDouble(Seat::x)
                    .thenComparingDouble(Seat::y).thenComparingDouble(Seat::z).thenComparing(Seat::id));
            for (int i = room; i < wired.size(); i++) evicted.add(wired.get(i).id());
        }
        return evicted;
    }

    public int capacityOf(ServerLevel level, UUID site) {
        BlockPos mainframe = MainframeBlock.positionOf(site);
        Integer known = capacities.get(site);
        boolean ticking = level.shouldTickBlocksAt(ChunkPos.asLong(mainframe));
        if (!ticking && known != null) return known;
        boolean counting = level.getBlockEntity(mainframe) instanceof MainframeBlockEntity cabinet
                && !cabinet.counted();
        if (ticking && counting) return known != null ? known : MainframeBlock.capacityAt(level, mainframe);
        int now = MainframeBlock.capacityAt(level, mainframe);
        if (known == null || known != now) {
            capacities.put(site, now);
            setDirty();
        }
        return now;
    }

    public void forgetCapacity(UUID site) {
        if (capacities.remove(site) != null) setDirty();
    }

    private List<Antenna> withinCapacity(ServerLevel level, List<Antenna> all) {
        List<Seat> seats = new ArrayList<>();
        for (Antenna antenna : all) {
            if (antenna.cabled() == null) continue;
            seats.add(new Seat(antenna.id(), antenna.cabled().siteId(), antenna.cabled().runBlocks(),
                    antenna.controller().x, antenna.controller().y, antenna.controller().z));
        }
        stationsLeftOff = Set.of();
        if (seats.isEmpty()) return all;
        Set<UUID> evicted = leftOff(seats, site -> capacityOf(level, site));
        if (evicted.isEmpty()) return all;

        List<Antenna> out = new ArrayList<>(all.size());
        for (Antenna antenna : all) out.add(evicted.contains(antenna.id())
                ? antenna.standingAlone().withRole(AntennaRole.NOTHING) : antenna);
        return out;
    }

    public boolean leftOffSite(ServerLevel level, BlockPos base) {
        Entry entry = byPos.get(base);
        if (entry == null || entry.cabled() == null || unpowered.contains(base)) return false;
        UUID site = entry.cabled().siteId();
        BlockAnchor anchor = BlockAnchors.current();
        List<Seat> seats = new ArrayList<>();
        for (Entry one : byPos.values()) {
            if (one.cabled() == null || !one.cabled().siteId().equals(site) || unpowered.contains(one.at())) continue;
            Vec3 foot = anchor.worldPosition(level, one.at());
            if (foot == null) continue;
            seats.add(new Seat(one.id(), site, one.cabled().runBlocks(), foot.x, foot.y, foot.z));
        }
        return leftOff(seats, id -> capacityOf(level, id))
                .contains(entry.id());
    }

    @Nullable
    public BlockPos nearestTo(ServerLevel level, Vec3 where, double within) {
        BlockAnchor anchor = BlockAnchors.current();
        BlockPos best = null;
        double bestSquared = within * within;
        for (Entry entry : byPos.values()) {
            Vec3 foot = anchor.worldPosition(level, entry.at());
            if (foot == null) continue;
            double apart = foot.distanceToSqr(where);
            if (apart <= bestSquared) {
                bestSquared = apart;
                best = entry.at();
            }
        }
        return best;
    }

    @Nullable
    public UUID idAt(BlockPos at) {
        Entry entry = byPos.get(at);
        return entry == null ? null : entry.id();
    }

    private static AntennaRole roleOf(Map<BlockPos, AntennaRole> roles, Entry entry) {
        return entry.cabled() == null ? AntennaRole.NOTHING : roles.getOrDefault(entry.at(), AntennaRole.NOTHING);
    }

    public boolean hasAnythingIn(int chunkX, int chunkZ) {
        return perChunk.containsKey(chunkKey(chunkX, chunkZ));
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xFFFF_FFFFL);
    }

    private static long chunkOf(BlockPos at) {
        return chunkKey(at.getX() >> 4, at.getZ() >> 4);
    }

    private void countIn(BlockPos at) {
        perChunk.merge(chunkOf(at), 1, Integer::sum);
    }

    private void countOut(BlockPos at) {
        perChunk.computeIfPresent(chunkOf(at), (key, was) -> was <= 1 ? null : was - 1);
    }

    public int wiredTo(UUID siteId) {
        int count = 0;
        for (Entry entry : byPos.values()) {
            if (entry.cabled() != null && entry.cabled().siteId().equals(siteId)) count++;
        }
        return count;
    }

    public int runningOn(UUID siteId) {
        int count = 0;
        for (Entry entry : byPos.values()) {
            if (entry.cabled() != null && entry.cabled().siteId().equals(siteId) && !unpowered.contains(entry.at())) count++;
        }
        return count;
    }

    public double wattsWiredTo(UUID siteId) {
        if (!dev.openchannel.config.OpenChannelConfig.antennasNeedPower()) return 0;
        double watts = 0;
        for (Entry entry : byPos.values()) {
            if (entry.cabled() != null && entry.cabled().siteId().equals(siteId)) {
                watts += dev.openchannel.config.OpenChannelConfig.antennaWatts(entry.mastBlocks());
            }
        }
        return watts;
    }

    public void siteChanged() {
        revision++;
    }

    public long revision() {
        return revision;
    }

    public int size() {
        return byPos.size();
    }

    public Collection<BlockPos> positions() {
        return List.copyOf(byPos.keySet());
    }
}
