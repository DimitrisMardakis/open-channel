package dev.openchannel.radio;

import dev.openchannel.block.PanelAim;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.OpenChannel;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AutoTune;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.AntennaMode;
import dev.openchannel.world.BlockAnchor;
import dev.openchannel.world.BlockAnchors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import dev.openchannel.block.MainframeBlock;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AntennaStore extends SavedData {
    private static final String NAME = "openchannel_antennas";
    private static final String TAG_ANTENNAS = "antennas";
    private static final String TAG_ID = "id";
    private static final String TAG_POS = "pos";
    private static final String TAG_MAST = "mast";
    private static final String TAG_FREQUENCIES = "frequencies";
    private static final String TAG_EVERYTHING = "everything";
    private static final String TAG_BLOCKED = "blocked";
    private static final String TAG_NAME = "name";
    private static final String TAG_MODE = "mode";
    private static final String TAG_OWNER = "owner";
    private static final String TAG_FEEDER = "feeder";
    private static final String TAG_SITE = "site";
    private static final String TAG_LANDLINE = "landline";
    private static final String TAG_RUN = "run";
    private static final String TAG_DUPLEXER = "duplexer";
    private static final String TAG_MATCH = "match";
    private static final String TAG_DIPLEXER = "diplexer";
    private static final String TAG_FM_DIPOLE = "fm_dipole";
    private static final String TAG_BANDS = "diplexer_bands";
    private static final String TAG_PANELS = "panels";
    private static final String TAG_SITE_LISTS = "site_lists";
    private static final String TAG_UNPOWERED = "unpowered";
    public static final int NAME_LIMIT = 32;
    public static final int KEY_LIMIT = 32;
    public static final int MOST_ENTRIES = 64;

    public enum Put { DONE, ALREADY_LISTED, FULL }

    public static final class SiteList {
        private final java.util.TreeSet<Frequency> allowed = new java.util.TreeSet<>();
        private final java.util.TreeSet<Frequency> blocked = new java.util.TreeSet<>();
        private boolean everything;

        SiteList(Set<Frequency> allowed, Set<Frequency> blocked, boolean everything) {
            this.allowed.addAll(allowed);
            this.blocked.addAll(blocked);
            this.allowed.removeAll(blocked);
            this.everything = everything;
        }

        public Set<Frequency> allowed() {
            return allowed;
        }

        public Set<Frequency> blocked() {
            return blocked;
        }

        public boolean everything() {
            return everything;
        }

        public void setEverything(boolean everything) {
            this.everything = everything;
        }
    }

    public static final SavedData.Factory<AntennaStore> FACTORY =
            new SavedData.Factory<>(AntennaStore::new, AntennaStore::load, null);

    private final Map<BlockPos, Entry> byPos = new HashMap<>();
    private final Map<BlockPos, List<Frequency>> bandsAt = new HashMap<>();
    private final Map<Long, Integer> perChunk = new HashMap<>();
    private final Map<UUID, SiteList> siteLists = new HashMap<>();
    private final Set<BlockPos> unpowered = new HashSet<>();
    private long revision;
    private volatile Set<UUID> stationsLeftOff = Set.of();

    private record Entry(UUID id, BlockPos at, String name, AntennaMode mode, @Nullable UUID owner,
                         int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         List<AntennaMast.MountedPanel> panels, Set<Frequency> frequencies, Set<Frequency> blocked,
                         boolean everything, AntennaMatch match, boolean diplexed, boolean fmDipole) {}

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
            Set<Frequency> frequencies = new HashSet<>();
            for (int hundredths : one.getIntArray(TAG_FREQUENCIES)) {
                if (hundredths >= 0) frequencies.add(Frequency.ofHundredths(hundredths));
            }
            Set<Frequency> blocked = new HashSet<>();
            for (int hundredths : one.getIntArray(TAG_BLOCKED)) {
                if (hundredths >= 0) blocked.add(Frequency.ofHundredths(hundredths));
            }
            BlockPos at = new BlockPos(xyz[0], xyz[1], xyz[2]);
            Entry entry = new Entry(one.getUUID(TAG_ID), at, one.getString(TAG_NAME), modeOf(one.getString(TAG_MODE)),
                    one.hasUUID(TAG_OWNER) ? one.getUUID(TAG_OWNER) : null, one.getInt(TAG_MAST),
                    Feeder.byId(one.getString(TAG_FEEDER)),
                    one.hasUUID(TAG_SITE) ? new Antenna.Cabled(one.getUUID(TAG_SITE),
                            Feeder.byId(one.getString(TAG_LANDLINE)), one.getInt(TAG_RUN)) : null,
                    one.getBoolean(TAG_DUPLEXER), AntennaMast.unpacked(one.getIntArray(TAG_PANELS)), frequencies,
                    blocked, one.getBoolean(TAG_EVERYTHING), AntennaMatch.byId(one.getString(TAG_MATCH)),
                    one.getBoolean(TAG_DIPLEXER), one.getBoolean(TAG_FM_DIPOLE));
            if (store.byPos.put(at, entry) == null) store.countIn(at);
            int[] bands = one.getIntArray(TAG_BANDS);
            if (bands.length > 0) {
                List<Frequency> read = new ArrayList<>();
                for (int hundredths : bands) if (hundredths >= 0) read.add(Frequency.ofHundredths(hundredths));
                store.bandsAt.put(at, List.copyOf(read));
            }
        }
        ListTag sites = tag.getList(TAG_SITE_LISTS, Tag.TAG_COMPOUND);
        for (int i = 0; i < sites.size(); i++) {
            CompoundTag one = sites.getCompound(i);
            if (!one.hasUUID(TAG_SITE)) continue;
            Set<Frequency> allowed = new HashSet<>(), blocked = new HashSet<>();
            for (int hundredths : one.getIntArray(TAG_FREQUENCIES)) {
                if (hundredths >= 0) allowed.add(Frequency.ofHundredths(hundredths));
            }
            for (int hundredths : one.getIntArray(TAG_BLOCKED)) {
                if (hundredths >= 0) blocked.add(Frequency.ofHundredths(hundredths));
            }
            store.siteLists.put(one.getUUID(TAG_SITE), new SiteList(allowed, blocked, one.getBoolean(TAG_EVERYTHING)));
        }
        for (long at : tag.getLongArray(TAG_UNPOWERED)) store.unpowered.add(BlockPos.of(at));
        return store;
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
            one.putString(TAG_MODE, entry.mode().name());
            if (entry.owner() != null) one.putUUID(TAG_OWNER, entry.owner());
            int[] frequencies = new int[entry.frequencies().size()];
            int i = 0;
            for (Frequency frequency : entry.frequencies()) frequencies[i++] = frequency.hundredths();
            java.util.Arrays.sort(frequencies);
            one.putIntArray(TAG_FREQUENCIES, frequencies);
            if (!entry.blocked().isEmpty()) {
                one.putIntArray(TAG_BLOCKED, entry.blocked().stream().mapToInt(Frequency::hundredths).sorted().toArray());
            }
            one.putBoolean(TAG_EVERYTHING, entry.everything());
            one.putBoolean(TAG_DUPLEXER, entry.duplexed());
            one.putString(TAG_MATCH, entry.match().id());
            one.putBoolean(TAG_DIPLEXER, entry.diplexed());
            one.putBoolean(TAG_FM_DIPOLE, entry.fmDipole());
            List<Frequency> bands = bandsAt.get(entry.at());
            if (bands != null && !bands.isEmpty()) {
                one.putIntArray(TAG_BANDS, bands.stream().mapToInt(Frequency::hundredths).toArray());
            }
            if (!entry.panels().isEmpty()) one.putIntArray(TAG_PANELS, AntennaMast.packed(entry.panels()));
            list.add(one);
        }
        tag.put(TAG_ANTENNAS, list);
        ListTag sites = new ListTag();
        siteLists.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(site -> {
            if (wiredTo(site.getKey()) == 0) return;
            CompoundTag one = new CompoundTag();
            one.putUUID(TAG_SITE, site.getKey());
            one.putIntArray(TAG_FREQUENCIES, site.getValue().allowed().stream().mapToInt(Frequency::hundredths).sorted().toArray());
            one.putIntArray(TAG_BLOCKED, site.getValue().blocked().stream().mapToInt(Frequency::hundredths).sorted().toArray());
            one.putBoolean(TAG_EVERYTHING, site.getValue().everything());
            sites.add(one);
        });
        if (!sites.isEmpty()) tag.put(TAG_SITE_LISTS, sites);
        if (!unpowered.isEmpty()) tag.putLongArray(TAG_UNPOWERED, unpowered.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    public void remember(BlockPos at, String name, AntennaMode mode, @Nullable UUID owner, int mastBlocks,
                         Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         Set<Frequency> frequencies, boolean everything) {
        remember(at, name, mode, owner, mastBlocks, feeder, cabled, duplexed, List.of(), frequencies, everything);
    }

    public void remember(BlockPos at, String name, AntennaMode mode, @Nullable UUID owner, int mastBlocks,
                         Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         List<AntennaMast.MountedPanel> panels, Set<Frequency> frequencies, boolean everything) {
        remember(at, name, mode, owner, mastBlocks, feeder, cabled, duplexed, panels, frequencies, Set.of(),
                everything);
    }

    public void remember(BlockPos at, String name, AntennaMode mode, @Nullable UUID owner, int mastBlocks,
                         Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         List<AntennaMast.MountedPanel> panels, Set<Frequency> frequencies, Set<Frequency> blocked,
                         boolean everything) {
        remember(at, name, mode, owner, mastBlocks, feeder, cabled, duplexed, panels, frequencies, blocked, everything,
                AntennaMatch.NONE);
    }

    public void remember(BlockPos at, String name, AntennaMode mode, @Nullable UUID owner, int mastBlocks,
                         Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         List<AntennaMast.MountedPanel> panels, Set<Frequency> frequencies, Set<Frequency> blocked,
                         boolean everything, AntennaMatch match) {
        remember(at, name, mode, owner, mastBlocks, feeder, cabled, duplexed, panels, frequencies, blocked, everything,
                match, false);
    }

    public void remember(BlockPos at, String name, AntennaMode mode, @Nullable UUID owner, int mastBlocks,
                         Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         List<AntennaMast.MountedPanel> panels, Set<Frequency> frequencies, Set<Frequency> blocked,
                         boolean everything, AntennaMatch match, boolean diplexed) {
        remember(at, name, mode, owner, mastBlocks, feeder, cabled, duplexed, panels, frequencies, blocked, everything,
                match, diplexed, false);
    }

    public void remember(BlockPos at, String name, AntennaMode mode, @Nullable UUID owner, int mastBlocks,
                         Feeder feeder, @Nullable Antenna.Cabled cabled, boolean duplexed,
                         List<AntennaMast.MountedPanel> panels, Set<Frequency> frequencies, Set<Frequency> blocked,
                         boolean everything, AntennaMatch match, boolean diplexed, boolean fmDipole) {
        Entry was = byPos.get(at);
        UUID id = was != null ? was.id() : UUID.randomUUID();
        Entry now = new Entry(id, at.immutable(), name, mode, owner, mastBlocks, feeder, cabled, duplexed,
                List.copyOf(panels), Set.copyOf(frequencies), Set.copyOf(blocked), everything,
                match == null ? AntennaMatch.NONE : match, diplexed, fmDipole);
        if (cabled != null) siteList(cabled.siteId(), frequencies, blocked, everything);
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
        if (was == null) {
            remember(at, "", AntennaMode.RELAYING, null, mastBlocks, feeder, cabled, false, List.of(), Set.of(),
                    Set.of(), true, match, diplexed, fmDipole);
            return;
        }
        String name = was.name();
        AntennaMode mode = was.mode();
        UUID owner = was.owner();
        boolean duplexed = was.duplexed();
        List<AntennaMast.MountedPanel> panels = was.panels();
        Set<Frequency> frequencies = was.frequencies();
        Set<Frequency> blocked = was.blocked();
        boolean everything = was.everything();
        Antenna.Cabled before = was.cabled();
        UUID beforeSite = before == null ? null : before.siteId();
        UUID afterSite = cabled == null ? null : cabled.siteId();
        if (beforeSite != null && !beforeSite.equals(afterSite)) {
            SiteList shared = siteLists.get(beforeSite);
            if (shared != null) {
                frequencies = Set.copyOf(shared.allowed());
                blocked = Set.copyOf(shared.blocked());
                everything = shared.everything();
            }
        }
        remember(at, name, mode, owner, mastBlocks, feeder, cabled, duplexed, panels, frequencies, blocked, everything,
                match, diplexed, fmDipole);
    }

    public void setAntennaName(BlockPos at, String name) {
        Entry was = byPos.get(at);
        if (was == null) return;
        String cut = name.length() > NAME_LIMIT
                ? name.substring(0, NAME_LIMIT) : name;
        if (cut.equals(was.name())) return;
        storeEntry(withConfig(was, cut, was.mode(), was.frequencies(), was.blocked(), was.everything()));
    }

    public void setMode(BlockPos at, AntennaMode mode) {
        Entry was = byPos.get(at);
        if (was == null || was.mode() == mode) return;
        storeEntry(withConfig(was, was.name(), mode, was.frequencies(), was.blocked(), was.everything()));
    }

    public Put put(BlockPos at, @Nullable Frequency replacing, Frequency now) {
        Entry entry = byPos.get(at);
        if (entry == null) return Put.DONE;
        SiteList shared = sharedList(entry);
        Set<Frequency> allowed = shared == null ? new HashSet<>(entry.frequencies()) : shared.allowed();
        Set<Frequency> refused = shared == null ? new HashSet<>(entry.blocked()) : shared.blocked();
        if (now.equals(replacing)) return Put.DONE;
        if (allowed.contains(now) || refused.contains(now)) return Put.ALREADY_LISTED;
        boolean listed = replacing != null && (allowed.contains(replacing) || refused.contains(replacing));
        if (!listed && allowed.size() + refused.size() >= MOST_ENTRIES) {
            return Put.FULL;
        }
        boolean block = listed && refused.remove(replacing);
        if (listed) allowed.remove(replacing);
        (block ? refused : allowed).add(now);
        if (shared == null) {
            storeEntry(withConfig(entry, entry.name(), entry.mode(), allowed, refused, entry.everything()));
        } else {
            siteListChanged();
        }
        return Put.DONE;
    }

    public void removeEntry(BlockPos at, Frequency frequency) {
        Entry entry = byPos.get(at);
        if (entry == null) return;
        SiteList shared = sharedList(entry);
        if (shared == null) {
            Set<Frequency> allowed = new HashSet<>(entry.frequencies());
            Set<Frequency> refused = new HashSet<>(entry.blocked());
            if (!(allowed.remove(frequency) | refused.remove(frequency))) return;
            storeEntry(withConfig(entry, entry.name(), entry.mode(), allowed, refused, entry.everything()));
        } else if (shared.allowed().remove(frequency) | shared.blocked().remove(frequency)) {
            siteListChanged();
        }
    }

    public void setBlocked(BlockPos at, Frequency frequency, boolean block) {
        Entry entry = byPos.get(at);
        if (entry == null) return;
        SiteList shared = sharedList(entry);
        Set<Frequency> allowed = shared == null ? new HashSet<>(entry.frequencies()) : shared.allowed();
        Set<Frequency> refused = shared == null ? new HashSet<>(entry.blocked()) : shared.blocked();
        Set<Frequency> from = block ? allowed : refused;
        Set<Frequency> to = block ? refused : allowed;
        if (!from.remove(frequency)) return;
        to.add(frequency);
        if (shared == null) {
            storeEntry(withConfig(entry, entry.name(), entry.mode(), allowed, refused, entry.everything()));
        } else {
            siteListChanged();
        }
    }

    public void setPassesEverything(BlockPos at, boolean everything) {
        Entry entry = byPos.get(at);
        if (entry == null) return;
        SiteList shared = sharedList(entry);
        if (shared != null) {
            shared.setEverything(everything);
            siteListChanged();
        } else if (entry.everything() != everything) {
            storeEntry(withConfig(entry, entry.name(), entry.mode(), entry.frequencies(), entry.blocked(),
                    everything));
        }
    }

    private static Entry withConfig(Entry was, String name, AntennaMode mode, Set<Frequency> frequencies,
                                    Set<Frequency> blocked, boolean everything) {
        return new Entry(was.id(), was.at(), name, mode, was.owner(), was.mastBlocks(), was.feeder(), was.cabled(),
                was.duplexed(), was.panels(), Set.copyOf(frequencies), Set.copyOf(blocked), everything, was.match(),
                was.diplexed(), was.fmDipole());
    }

    private void storeEntry(Entry now) {
        byPos.put(now.at(), now);
        revision++;
        setDirty();
    }

    @Nullable
    private SiteList sharedList(Entry entry) {
        if (entry.cabled() == null) return null;
        return siteList(entry.cabled().siteId(), entry.frequencies(), entry.blocked(), entry.everything());
    }

    public record Snapshot(BlockPos at, String name, AntennaMode mode, List<Frequency> frequencies,
                           List<Frequency> blocked, boolean everything, boolean siteList,
                           int mastBlocks, Feeder feeder, @Nullable Antenna.Cabled cabled) {}

    @Nullable
    public Snapshot snapshotOf(BlockPos at) {
        Entry entry = byPos.get(at);
        if (entry == null) return null;
        SiteList shared = sharedList(entry);
        Set<Frequency> frequencies = shared == null ? entry.frequencies() : shared.allowed();
        Set<Frequency> blocked = shared == null ? entry.blocked() : shared.blocked();
        boolean everything = shared == null ? entry.everything() : shared.everything();
        return new Snapshot(entry.at(), entry.name(), entry.mode(),
                List.copyOf(new java.util.TreeSet<>(frequencies)),
                List.copyOf(new java.util.TreeSet<>(blocked)), everything, shared != null,
                entry.mastBlocks(), entry.feeder(), entry.cabled());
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

    public void setBands(BlockPos at, List<Frequency> bands) {
        List<Frequency> now = List.copyOf(bands);
        List<Frequency> was = bandsAt.getOrDefault(at, List.of());
        if (was.equals(now)) return;
        if (now.isEmpty()) bandsAt.remove(at);
        else bandsAt.put(at.immutable(), now);
        revision++;
        setDirty();
    }

    public List<Frequency> bandsAt(BlockPos at) {
        return bandsAt.getOrDefault(at, List.of());
    }

    private static Set<Frequency> withBands(Set<Frequency> listed, List<Frequency> bands) {
        if (bands.isEmpty()) return listed;
        Set<Frequency> out = new HashSet<>();
        for (Frequency frequency : listed) {
            if (!dev.openchannel.signal.AntennaMatching.mediumWave(frequency)) out.add(frequency);
        }
        out.addAll(bands);
        return Set.copyOf(out);
    }

    public void forget(BlockPos at) {
        if (unpowered.remove(at)) setDirty();
        bandsAt.remove(at);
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
                remember(entry.at(), entry.name(), entry.mode(), entry.owner(), really.mastBlocks(),
                        really.feeder(), entry.cabled(), entry.duplexed(), really.panels(), entry.frequencies(),
                        entry.blocked(), entry.everything(), entry.match(), entry.diplexed(), entry.fmDipole());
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
        List<Antenna> out = new ArrayList<>(byPos.size());
        for (Entry entry : byPos.values()) {
            BlockPos at = entry.at();
            if (unpowered.contains(at)) continue;
            Vec3 foot = anchor.worldPosition(level, at);
            if (foot == null) continue;
            Vec3 top = anchor.worldPosition(level, at.above(entry.mastBlocks()));
            if (top == null) continue;
            SiteList shared = siteListOf(entry.cabled() == null ? null : entry.cabled().siteId());
            out.add(new Antenna(entry.id(), level.dimension(), entry.name(), entry.mode(), foot, top,
                    entry.mastBlocks(), withBands(shared == null ? entry.frequencies() : shared.allowed(),
                            entry.diplexed() ? bandsAt(entry.at()) : List.of()),
                    shared == null ? entry.blocked() : shared.blocked(),
                    shared == null ? entry.everything() : shared.everything(), entry.feeder(),
                    entry.cabled(), entry.duplexed(), panelsOf(entry, level, anchor, foot, top), entry.match(),
                    entry.diplexed(), entry.fmDipole()));
        }
        return withinCapacity(level, out);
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
            out.add(Antenna.Panel.of(north, up, PanelAim.bearingOf(panel), PanelAim.tiltOf(panel)));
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

    private List<Antenna> withinCapacity(ServerLevel level, List<Antenna> all) {
        List<Seat> seats = new ArrayList<>();
        for (Antenna antenna : all) {
            if (antenna.cabled() == null) continue;
            seats.add(new Seat(antenna.id(), antenna.cabled().siteId(), antenna.cabled().runBlocks(),
                    antenna.controller().x, antenna.controller().y, antenna.controller().z));
        }
        stationsLeftOff = Set.of();
        if (seats.isEmpty()) return all;
        Set<UUID> evicted = leftOff(seats, site -> MainframeBlock.capacityAt(level, MainframeBlock.positionOf(site)));
        if (evicted.isEmpty()) return all;

        List<Antenna> out = new ArrayList<>(all.size());
        for (Antenna antenna : all) out.add(evicted.contains(antenna.id()) ? antenna.standingAlone() : antenna);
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
        return leftOff(seats, id -> MainframeBlock.capacityAt(level, MainframeBlock.positionOf(id)))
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

    private static AntennaMode modeOf(String name) {
        for (AntennaMode mode : AntennaMode.values()) {
            if (mode.name().equals(name)) return mode;
        }
        return AntennaMode.RELAYING;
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

    public int wiredTo(UUID siteId, AntennaMode mode) {
        int count = 0;
        for (Entry entry : byPos.values()) {
            if (entry.cabled() != null && entry.cabled().siteId().equals(siteId) && entry.mode() == mode) count++;
        }
        return count;
    }

    public SiteList siteList(UUID siteId, Set<Frequency> allowed, Set<Frequency> blocked, boolean everything) {
        return siteLists.computeIfAbsent(siteId, id -> {
            setDirty();
            return new SiteList(allowed, blocked, everything);
        });
    }

    @Nullable
    public SiteList siteListOf(@Nullable UUID siteId) {
        return siteId == null ? null : siteLists.get(siteId);
    }

    public void siteListChanged() {
        revision++;
        setDirty();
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
