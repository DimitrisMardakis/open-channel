package dev.openchannel.rack;

import dev.openchannel.rack.modules.Interceptor;
import dev.openchannel.radio.Decoding;
import dev.openchannel.block.Landline;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Combiner;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.FullBlockRack;
import dev.openchannel.rack.modules.LinkTester;
import dev.openchannel.radio.Frequency;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.TowerEnd;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.FrequencySplit;
import dev.openchannel.signal.TowerClash;
import dev.openchannel.rack.circuit.Cables;
import dev.openchannel.rack.circuit.ExplicitWiring;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuit;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.circuit.SiteWiring;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.PatchCableItem;
import dev.openchannel.item.TestCableItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Predicate;

public final class RackModuleStore extends SavedData {
    private static final String NAME = "openchannel_rack_modules";
    private static final String TAG_RACKS = "racks";
    private static final String TAG_POS = "pos";
    private static final String TAG_SITE = "site";
    private static final String TAG_MODULES = "modules";
    private static final String TAG_BAY = "bay";
    private static final String TAG_ITEM = "item";
    private static final String TAG_WIRING = "wiring";
    private static final String TAG_JOINED = "joined";
    private static final UUID LOOSE = new UUID(0L, Long.MIN_VALUE);

    public static SiteWiring wiring = ExplicitWiring.INSTANCE;

    public static final SavedData.Factory<RackModuleStore> FACTORY =
            new SavedData.Factory<>(RackModuleStore::new, RackModuleStore::load, null);

    public record Installed(int bay, ItemStack stack) {
        public Installed {
            stack = stack.copy();
        }
    }

    private record Entry(@Nullable UUID direct, @Nullable UUID site, List<Installed> modules) {}

    private final Map<BlockPos, Entry> byPos = new HashMap<>();
    private final Map<UUID, CompoundTag> siteWiring = new HashMap<>();
    private Map<UUID, Integer> joinedRacks = Map.of();
    private long revision;
    @Nullable
    private volatile CachedCircuits cached;

    private record CachedCircuits(long revision, long antennas, SiteWiring wiring, SiteCircuits circuits,
                                  Map<BlockPos, AntennaRole> roles, Map<BlockPos, TowerClash> clashes) {}

    private final Map<ModuleNode.Id, Transmitter.Route> routes = new HashMap<>();
    private long routesAt = -1;
    private final Map<ModuleNode.Id, List<JackState>> jacks = new HashMap<>();
    private long jacksAt = -1;
    private final Map<ModuleNode.Id, List<Frequency>> toTune = new HashMap<>();
    private long toTuneAt = -1;
    private final Map<StationKey, List<StationPath>> stationPaths = new HashMap<>();
    private long stationPathsAt = -1;

    private record StationKey(UUID site, BlockPos station) {}

    private Map<BlockPos, UUID> stationSites = Map.of();
    private long stationSitesAt = -1;

    private final Map<ModuleNode.Id, Optional<SoundLine>> soundLines = new HashMap<>();
    private long soundLinesAt = -1;
    private Map<BlockPos, TowerEnd> towerEnds = Map.of();
    private long towerEndsAt = -1;
    private ServerLevel level;

    public RackModuleStore() {}

    public static RackModuleStore of(ServerLevel level) {
        RackModuleStore store = level.getDataStorage().computeIfAbsent(FACTORY, NAME);
        store.level = level;
        return store;
    }

    public static RackModuleStore load(CompoundTag tag, HolderLookup.Provider registries) {
        RackModuleStore store = new RackModuleStore();
        for (Tag raw : tag.getList(TAG_RACKS, Tag.TAG_COMPOUND)) {
            CompoundTag rack = (CompoundTag) raw;
            BlockPos at = NbtUtils.readBlockPos(rack, TAG_POS).orElse(null);
            if (at == null) continue;
            UUID site = rack.hasUUID(TAG_SITE) ? rack.getUUID(TAG_SITE) : null;
            List<Installed> modules = new ArrayList<>();
            for (Tag rawModule : rack.getList(TAG_MODULES, Tag.TAG_COMPOUND)) {
                CompoundTag module = (CompoundTag) rawModule;
                ItemStack stack = ItemStack.parseOptional(registries, module.getCompound(TAG_ITEM));
                if (!stack.isEmpty()) modules.add(new Installed(module.getInt(TAG_BAY), stack));
            }
            store.byPos.put(at, new Entry(rack.getBoolean(TAG_JOINED) ? null : site, site, List.copyOf(modules)));
        }
        CompoundTag wiring = tag.getCompound(TAG_WIRING);
        for (String key : wiring.getAllKeys()) {
            try {
                store.siteWiring.put(UUID.fromString(key), wiring.getCompound(key));
            } catch (IllegalArgumentException bad) {
                OpenChannel.LOGGER.warn("Skipping rack wiring for unreadable site id {}", key);
            }
        }
        store.siteWiring.replaceAll((site, wires) -> ExplicitWiring.write(
                ExplicitWiring.read(wires).stream().filter(store::stillFits).toList()));
        store.siteWiring.values().removeIf(CompoundTag::isEmpty);
        store.countJoined();
        return store;
    }

    private boolean stillFits(Wire wire) {
        for (Wire.End end : List.of(wire.from(), wire.to())) {
            if (end.module() && moduleAt(end.node()) == null) return false;
        }
        if (!wire.from().isAntenna() && !wire.to().isAntenna()) return true;
        ModuleNode.Id node = wire.from().module() ? wire.from().node() : wire.to().node();
        ItemStack stack = node == null ? null : moduleAt(node);
        return stack != null && LandlineRack.isLandlineRack(stack) && LandlineRack.onCoax(wire, node);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag racks = new ListTag();
        byPos.forEach((at, entry) -> {
            CompoundTag rack = new CompoundTag();
            rack.put(TAG_POS, NbtUtils.writeBlockPos(at));
            if (entry.site() != null) rack.putUUID(TAG_SITE, entry.site());
            if (entry.site() != null && entry.direct() == null) rack.putBoolean(TAG_JOINED, true);
            ListTag modules = new ListTag();
            for (Installed module : entry.modules()) {
                CompoundTag one = new CompoundTag();
                one.putInt(TAG_BAY, module.bay());
                one.put(TAG_ITEM, module.stack().save(registries));
                modules.add(one);
            }
            rack.put(TAG_MODULES, modules);
            racks.add(rack);
        });
        tag.put(TAG_RACKS, racks);
        CompoundTag wiring = new CompoundTag();
        siteWiring.forEach((site, wires) -> wiring.put(site.toString(), wires.copy()));
        tag.put(TAG_WIRING, wiring);
        return tag;
    }

    public void remember(BlockPos at, @Nullable UUID direct, List<Installed> modules) {
        Entry was = byPos.get(at);
        Entry now = new Entry(direct, was == null ? direct : was.site(), List.copyOf(modules));
        byPos.put(at.immutable(), now);
        if (was != null) dropWiresOfGone(at, was, now);
        if (was == null || !sameAs(was, now)) {
            changed();
            if (now.site() != null) refreshBases(wiresOf(now.site()));
        }
        if (was == null || !Objects.equals(was.direct(), direct)) settle();
        boolean had = was != null && hasLandlineRack(was), has = hasLandlineRack(now);
        if (level != null && had != has) landlineRackMoved(at, has);
    }

    private void landlineRackMoved(BlockPos at, boolean has) {
        Landline.networkChangedAt(level, at);
        UUID site = siteOf(at);
        if (has && (site == null || baseFedBy(site, new ModuleNode.Id(at, 0)) == null)) {
            LandlineRack.setBound(level, at, 0, null);
        }
    }

    private static UUID wiringKey(@Nullable UUID site) {
        return site == null ? LOOSE : site;
    }

    private static boolean joinsRacks(Wire wire) {
        return wire.from().module() && wire.to().module()
                && !wire.from().node().rack().equals(wire.to().node().rack());
    }

    private Map<BlockPos, List<BlockPos>> cabledRacks() {
        Map<BlockPos, List<BlockPos>> links = new HashMap<>();
        for (CompoundTag wires : siteWiring.values()) {
            for (Wire wire : ExplicitWiring.read(wires)) {
                if (!joinsRacks(wire)) continue;
                BlockPos a = wire.from().node().rack(), b = wire.to().node().rack();
                links.computeIfAbsent(a, at -> new ArrayList<>()).add(b);
                links.computeIfAbsent(b, at -> new ArrayList<>()).add(a);
            }
        }
        return links;
    }

    private static List<BlockPos> beside(BlockPos at, Map<BlockPos, List<BlockPos>> links) {
        List<BlockPos> out = new ArrayList<>();
        for (Direction side : Direction.values()) out.add(at.relative(side));
        out.addAll(links.getOrDefault(at, List.of()));
        return out;
    }

    private Map<BlockPos, UUID> members() {
        Map<BlockPos, List<BlockPos>> links = cabledRacks();
        Map<UUID, TreeSet<BlockPos>> bySite = new TreeMap<>();
        Map<BlockPos, UUID> out = new HashMap<>();
        byPos.forEach((at, entry) -> {
            if (entry.direct() == null) return;
            out.put(at, entry.direct());
            bySite.computeIfAbsent(entry.direct(), site -> new TreeSet<>()).add(at);
        });
        for (boolean onlyKept : new boolean[]{true, false}) {
            bySite.forEach((site, racks) -> {
                Deque<BlockPos> queue = new ArrayDeque<>(racks);
                while (!queue.isEmpty() && racks.size() < OpenChannelConfig.rackCapacity()) {
                    for (BlockPos next : beside(queue.poll(), links)) {
                        Entry entry = byPos.get(next);
                        if (entry == null || out.containsKey(next)) continue;
                        if (onlyKept && !site.equals(entry.site())) continue;
                        if (racks.size() >= OpenChannelConfig.rackCapacity()) break;
                        out.put(next, site);
                        racks.add(next);
                        queue.add(next);
                    }
                }
            });
        }
        return out;
    }

    @Nullable
    private UUID homeOf(UUID key, Wire wire) {
        boolean known = false;
        UUID home = null;
        for (Wire.End end : List.of(wire.from(), wire.to())) {
            Entry entry = end.module() ? byPos.get(end.node().rack()) : null;
            if (entry == null) continue;
            known = true;
            if (entry.site() == null) continue;
            if (home != null && !home.equals(entry.site())) return null;
            home = entry.site();
        }
        if (!known) return key;
        if (wire.isLandline()) return key.equals(home) ? key : null;
        return wiringKey(home);
    }

    private void settle() {
        Map<BlockPos, UUID> members = members();
        List<BlockPos> moved = new ArrayList<>();
        for (Map.Entry<BlockPos, Entry> one : byPos.entrySet()) {
            Entry had = one.getValue();
            UUID site = members.get(one.getKey());
            if (Objects.equals(had.site(), site)) continue;
            one.setValue(new Entry(had.direct(), site, had.modules()));
            moved.add(one.getKey());
        }
        countJoined();
        Map<UUID, List<Wire>> before = new HashMap<>(), after = new HashMap<>();
        siteWiring.forEach((key, tag) -> {
            List<Wire> wires = ExplicitWiring.read(tag);
            before.put(key, wires);
            for (Wire wire : wires) {
                UUID home = homeOf(key, wire);
                if (home != null) after.computeIfAbsent(home, site -> new ArrayList<>()).add(wire);
            }
        });
        if (moved.isEmpty() && before.equals(after)) return;
        List<Wire> lost = new ArrayList<>();
        before.values().forEach(lost::addAll);
        after.values().forEach(lost::removeAll);
        for (Wire wire : lost) dropCable(racksOf(wire).getFirst(), wire);
        siteWiring.clear();
        after.forEach((key, wires) -> siteWiring.put(key, ExplicitWiring.write(wires)));
        changed();
        if (level == null) return;
        AntennaStore.of(level).siteChanged();
        Set<BlockPos> shown = new HashSet<>(moved);
        Set<UUID> keys = new TreeSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (UUID key : keys) {
            List<Wire> had = before.getOrDefault(key, List.of()), has = after.getOrDefault(key, List.of());
            List<Wire> differ = new ArrayList<>(had);
            differ.removeAll(has);
            for (Wire wire : has) if (!had.contains(wire)) differ.add(wire);
            if (differ.isEmpty()) continue;
            for (Wire wire : differ) shown.addAll(racksOf(wire));
            afterWiring(key, differ);
        }
        for (BlockPos at : shown) showWires(at);
        for (BlockPos at : moved) {
            Entry entry = byPos.get(at);
            if (entry != null && hasLandlineRack(entry)) landlineRackMoved(at, true);
        }
    }

    private void countJoined() {
        Map<UUID, Integer> count = new HashMap<>();
        for (Entry entry : byPos.values()) {
            if (entry.site() != null && entry.direct() == null) count.merge(entry.site(), 1, Integer::sum);
        }
        joinedRacks = count;
    }

    public int joinedTo(UUID site) {
        return joinedRacks.getOrDefault(site, 0);
    }

    @Nullable
    public UUID joinedSiteOf(BlockPos at) {
        Entry entry = byPos.get(at);
        return entry == null || entry.direct() != null ? null : entry.site();
    }

    public boolean hasRoomFor(UUID site, BlockPos looseRack) {
        Map<BlockPos, List<BlockPos>> links = cabledRacks();
        Set<BlockPos> coming = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        coming.add(looseRack);
        queue.add(looseRack);
        while (!queue.isEmpty()) {
            for (BlockPos next : beside(queue.poll(), links)) {
                Entry entry = byPos.get(next);
                if (entry != null && entry.site() == null && coming.add(next)) queue.add(next);
            }
        }
        int here = 0;
        for (Entry entry : byPos.values()) if (site.equals(entry.site())) here++;
        return here + coming.size() <= OpenChannelConfig.rackCapacity();
    }

    private static List<BlockPos> racksOf(Wire wire) {
        List<BlockPos> out = new ArrayList<>();
        for (Wire.End end : List.of(wire.from(), wire.to())) if (end.module()) out.add(end.node().rack());
        return out;
    }

    public List<Wire> looseWiresAt(BlockPos rack) {
        return wiresOf(LOOSE).stream().filter(wire -> racksOf(wire).contains(rack)).toList();
    }

    public boolean anyWire(Predicate<Wire> which) {
        for (CompoundTag wires : siteWiring.values()) {
            for (Wire wire : ExplicitWiring.read(wires)) if (which.test(wire)) return true;
        }
        return false;
    }

    @Nullable
    public Wire findWire(Predicate<Wire> which) {
        for (CompoundTag wires : siteWiring.values()) {
            for (Wire wire : ExplicitWiring.read(wires)) if (which.test(wire)) return wire;
        }
        return null;
    }

    public boolean colourWire(Wire wire, @Nullable net.minecraft.world.item.DyeColor colour) {
        if (wire.colour() == colour) return false;
        for (UUID key : List.copyOf(siteWiring.keySet())) {
            List<Wire> wires = new ArrayList<>(wiresOf(key));
            int at = wires.indexOf(wire);
            if (at < 0) continue;
            wires.set(at, wire.coloured(colour));
            setWiringOf(key, ExplicitWiring.write(wires));
            return true;
        }
        return false;
    }

    public int removeEverywhere(Predicate<Wire> which) {
        int removed = 0;
        for (UUID key : List.copyOf(siteWiring.keySet())) {
            int here = (int) wiresOf(key).stream().filter(which).count();
            if (here > 0 && removeWires(key, which)) removed += here;
        }
        return removed;
    }

    private void dropCable(BlockPos at, Wire wire) {
        if (level == null || !level.isLoaded(at)) return;
        ItemStack cable = PatchCableItem.of(wire);
        if (!cable.isEmpty()) Block.popResource(level, at, cable);
    }

    public void dropWires(BlockPos at, Predicate<Wire> which) {
        List<Wire> dropped = new ArrayList<>();
        for (UUID key : siteWiring.keySet()) wiresOf(key).stream().filter(which).forEach(dropped::add);
        removeEverywhere(which);
        for (Wire wire : dropped) dropCable(at, wire);
    }

    public List<Wire> wiresOver(BlockPos anchor) {
        List<Wire> out = new ArrayList<>();
        for (CompoundTag wires : siteWiring.values()) {
            for (Wire wire : ExplicitWiring.read(wires)) if (wire.over().contains(anchor)) out.add(wire);
        }
        return out;
    }

    public void forgetAnchor(BlockPos anchor) {
        for (UUID key : List.copyOf(siteWiring.keySet())) {
            List<Wire> wires = new ArrayList<>(wiresOf(key)), changed = new ArrayList<>();
            for (int i = 0; i < wires.size(); i++) {
                Wire had = wires.get(i);
                if (!had.over().contains(anchor)) continue;
                Wire now = had.without(anchor);
                wires.set(i, now);
                changed.add(now);
                if (had.isCoax() && level != null) {
                    int spare = LandlineRack.coaxCables(had) - LandlineRack.coaxCables(now);
                    if (spare > 0) Block.popResource(level, anchor, TestCableItem.of(had.coax()).copyWithCount(spare));
                }
            }
            if (changed.isEmpty()) continue;
            setWiringOf(key, ExplicitWiring.write(wires));
            afterWiring(key, changed);
        }
    }

    private static boolean hasLandlineRack(Entry entry) {
        for (Installed installed : entry.modules()) {
            if (LandlineRack.isLandlineRack(installed.stack())) return true;
        }
        return false;
    }

    private void dropWiresOfGone(BlockPos at, Entry was, Entry now) {
        for (Installed had : was.modules()) {
            boolean kept = false;
            for (Installed is : now.modules()) {
                if (is.bay() == had.bay() && is.stack().is(had.stack().getItem())) kept = true;
            }
            if (!kept) {
                ModuleNode.Id id = new ModuleNode.Id(at, had.bay());
                dropWires(at, wire -> ExplicitWiring.touches(wire, id));
            }
        }
    }

    public void forget(BlockPos at) {
        Entry was = byPos.remove(at);
        if (was == null) return;
        dropWires(at, wire -> racksOf(wire).contains(at));
        changed();
        settle();
    }

    public record Feed(UUID site, ModuleNode.Id landlineRack, @Nullable ModuleNode.Id tuner, AntennaMatch match,
                       boolean diplexed, boolean duplexed, int combined, List<Frequency> bands,
                       List<Antenna.Branch> branches, List<Frequency> tuning) {
        public Feed {
            bands = List.copyOf(bands);
            branches = List.copyOf(branches);
            tuning = List.copyOf(tuning);
        }
    }

    @Nullable
    public ModuleBehaviour behaviourOf(ModuleNode.Id id) {
        ItemStack stack = moduleAt(id);
        return stack != null && stack.getItem() instanceof RackModuleItem module ? module.behaviour() : null;
    }

    private List<Cables.Plug> across(List<Wire> wires, ModuleNode.Id node, @Nullable Port port) {
        return port == null ? List.of() : Cables.across(wires, node, port, this::behaviourOf);
    }

    @Nullable
    private ItemStack moduleOf(Cables.Plug plug) {
        return plug.module() ? moduleAt(plug.node()) : null;
    }

    private static Port coaxJack() {
        return LandlineRack.behaviour().output(LandlineRack.COAX_OUT);
    }

    @Nullable
    public Wire coaxAt(BlockPos base) {
        for (CompoundTag wires : siteWiring.values()) {
            for (Wire wire : ExplicitWiring.read(wires)) {
                if (wire.isCoax() && wire.touchesAntenna(base)) return wire;
            }
        }
        return null;
    }

    @Nullable
    public Feed feedOf(BlockPos base) {
        for (Map.Entry<UUID, CompoundTag> site : siteWiring.entrySet()) {
            if (site.getKey().equals(LOOSE)) continue;
            List<Wire> wires = ExplicitWiring.read(site.getValue());
            for (Wire wire : wires) {
                if (!wire.touchesAntenna(base)) continue;
                ModuleNode.Id node = wire.from().module() ? wire.from().node() : wire.to().node();
                ItemStack stack = node == null ? null : moduleAt(node);
                if (stack != null && LandlineRack.isLandlineRack(stack) && LandlineRack.onCoax(wire, node)) {
                    return feedThrough(site.getKey(), wires, node);
                }
            }
        }
        return null;
    }

    public record Hookup(BlockPos base, List<Frequency> sends, List<Frequency> hears) {}

    public List<Hookup> hookups(Predicate<ItemStack> landlineRacks) {
        List<Hookup> out = new ArrayList<>();
        for (Map.Entry<UUID, CompoundTag> site : siteWiring.entrySet()) {
            if (site.getKey().equals(LOOSE)) continue;
            List<Wire> wires = ExplicitWiring.read(site.getValue());
            for (Wire wire : wires) {
                Wire.End tower = wire.from().isAntenna() ? wire.from() : wire.to();
                ModuleNode.Id node = wire.from().module() ? wire.from().node() : wire.to().node();
                ItemStack stack = node == null || !tower.isAntenna() ? null : moduleAt(node);
                if (stack == null || !LandlineRack.isLandlineRack(stack) || !LandlineRack.onCoax(wire, node)
                        || !landlineRacks.test(stack)) continue;
                Set<Frequency> sends = new java.util.TreeSet<>(), hears = new java.util.TreeSet<>();
                for (RadioBehind radio : radiosBehind(wires, node, LandlineRack.behaviour().output(LandlineRack.RF_OUT))) {
                    (radio.sends() ? sends : hears).add(radio.frequency());
                }
                out.add(new Hookup(tower.antenna(), List.copyOf(sends), List.copyOf(hears)));
            }
        }
        return out;
    }

    @Nullable
    private ModuleNode.Id tunerOn(List<Wire> wires, ModuleNode.Id landlineRack) {
        Port jack = AntennaTunerModule.behaviour().output(AntennaTunerModule.ANTENNA);
        for (Cables.Plug plug : across(wires, landlineRack, LandlineRack.behaviour().output(LandlineRack.RF_OUT))) {
            ItemStack stack = moduleOf(plug);
            if (stack != null && AntennaTunerModule.isTuner(stack) && plug.is(plug.node(), jack)) return plug.node();
        }
        return null;
    }

    @Nullable
    private ModuleNode.Id sharedOn(List<Wire> wires, ModuleNode.Id landlineRack, @Nullable ModuleNode.Id tuner) {
        List<Cables.Plug> plugs = tuner == null
                ? across(wires, landlineRack, LandlineRack.behaviour().output(LandlineRack.RF_OUT))
                : across(wires, tuner, AntennaTunerModule.behaviour().output(AntennaTunerModule.LINE));
        for (Cables.Plug plug : plugs) {
            ItemStack stack = moduleOf(plug);
            if (stack == null) continue;
            if (Diplexer.isDiplexer(stack) && plug.is(plug.node(), Diplexer.behaviour().output(Diplexer.COMMON))
                    || Duplexer.isDuplexer(stack)
                    && plug.is(plug.node(), Duplexer.behaviour().output(Duplexer.ANTENNA))
                    || Combiner.isCombiner(stack)
                    && plug.is(plug.node(), Combiner.behaviour().output(Combiner.ANTENNA))) {
                return plug.node();
            }
        }
        return null;
    }

    private Feed feedThrough(UUID site, List<Wire> wires, ModuleNode.Id landlineRack) {
        ModuleNode.Id tuner = tunerOn(wires, landlineRack), shared = sharedOn(wires, landlineRack, tuner);
        AntennaMatch match = tuner == null ? AntennaMatch.NONE : AntennaTunerModule.matchOf(moduleAt(tuner));
        List<Frequency> tuning = tuner == null ? List.of() : AntennaTunerModule.tuningOf(moduleAt(tuner));
        if (shared == null) {
            return new Feed(site, landlineRack, tuner, match, false, false, 0,
                    tuner == null ? List.of() : tunedBy(wires, tuner), List.of(), tuning);
        }
        if (Diplexer.isDiplexer(moduleAt(shared))) {
            List<Antenna.Branch> branches = List.of(branchOf(wires, shared, Diplexer.BRANCH_A),
                    branchOf(wires, shared, Diplexer.BRANCH_B));
            boolean plain = branches.stream().noneMatch(branch -> branch.match() != AntennaMatch.NONE
                    || branch.combined() > 0 || branch.duplexed());
            return new Feed(site, landlineRack, tuner, match, true, false, 0, bandsOf(branches),
                    plain ? List.of() : branches, tuning);
        }
        if (Combiner.isCombiner(moduleAt(shared))) {
            return new Feed(site, landlineRack, tuner, match, false, false, inputsUsed(wires, shared),
                    combinerBands(wires, shared), List.of(), tuning);
        }
        return new Feed(site, landlineRack, tuner, match, false, true, 0, duplexerBands(wires, shared), List.of(), tuning);
    }

    private int inputsUsed(List<Wire> wires, ModuleNode.Id combiner) {
        int used = 0;
        for (int input = 0; input < Combiner.INPUTS; input++) {
            if (!across(wires, combiner, Combiner.behaviour().output(input)).isEmpty()) used++;
        }
        return used;
    }

    private List<RadioBehind> combined(List<Wire> wires, ModuleNode.Id combiner) {
        List<RadioBehind> out = new ArrayList<>();
        for (int input = 0; input < Combiner.INPUTS; input++) {
            for (RadioBehind radio : radiosBehind(wires, combiner, Combiner.behaviour().output(input))) {
                if (radio.sends()) out.add(radio);
            }
        }
        return out;
    }

    private List<Frequency> combinerBands(List<Wire> wires, ModuleNode.Id combiner) {
        java.util.LinkedHashSet<Frequency> bands = new java.util.LinkedHashSet<>();
        List<RadioBehind> radios = combined(wires, combiner);
        for (boolean on : new boolean[]{true, false}) {
            for (RadioBehind radio : radios) if (ModuleRadio.isOn(radio.stack()) == on) bands.add(radio.frequency());
        }
        return List.copyOf(bands);
    }

    private List<Silenced> silencedOnCombiner(List<Wire> wires, ModuleNode.Id combiner) {
        List<RadioBehind> onAir = new ArrayList<>();
        List<Silenced> out = new ArrayList<>();
        for (RadioBehind radio : combined(wires, combiner)) {
            if (!ModuleRadio.isOn(radio.stack())) continue;
            if (onAir.stream().anyMatch(lower -> FrequencySplit.sameChannel(lower.frequency(), radio.frequency()))) {
                out.add(new Silenced(combiner, radio.id(), TowerClash.SAME_CHANNEL));
            } else {
                onAir.add(radio);
            }
        }
        return out;
    }

    private record RadioBehind(ModuleNode.Id id, ItemStack stack) {
        private boolean sends() {
            return Transmitter.isTransmitter(stack);
        }

        private Frequency frequency() {
            return ModuleRadio.frequencyOf(stack);
        }
    }

    private List<Frequency> tunedBy(List<Wire> wires, ModuleNode.Id tuner) {
        List<RadioBehind> radios = radiosBehind(wires, tuner,
                AntennaTunerModule.behaviour().output(AntennaTunerModule.LINE));
        if (radios.isEmpty()) return List.of();
        return List.of(radios.stream().filter(RadioBehind::sends).findFirst().orElse(radios.getFirst()).frequency());
    }

    private List<RadioBehind> radiosBehind(List<Wire> wires, ModuleNode.Id node, Port port) {
        record Leaving(ModuleNode.Id node, Port port) {}
        java.util.ArrayDeque<Leaving> queue = new java.util.ArrayDeque<>();
        Set<ModuleNode.Id> seen = new HashSet<>(Set.of(node));
        List<RadioBehind> out = new ArrayList<>();
        queue.add(new Leaving(node, port));
        int steps = 0;
        while (!queue.isEmpty() && steps++ < Transmitter.MOST_STEPS) {
            Leaving from = queue.poll();
            for (Cables.Plug plug : across(wires, from.node(), from.port())) {
                ItemStack stack = moduleOf(plug);
                if (stack == null || !seen.add(plug.node())) continue;
                if (ModuleRadio.tunable(stack)) {
                    out.add(new RadioBehind(plug.node(), stack));
                    continue;
                }
                ModuleBehaviour behaviour = behaviourOf(plug.node());
                if (behaviour == null || LandlineRack.isLandlineRack(stack)) continue;
                if (FullBlockRack.isSplitter(stack)) {
                    Port in = behaviour.output(FullBlockRack.IN);
                    if (!plug.is(plug.node(), in)) queue.add(new Leaving(plug.node(), in));
                    continue;
                }
                for (Port next : behaviour.ports()) {
                    if (next.takesIn()) queue.add(new Leaving(plug.node(), next));
                }
            }
        }
        return out;
    }

    public List<Frequency> fmOn(ModuleNode.Id landlineRack) {
        UUID site = siteOf(landlineRack.rack());
        if (site == null) return List.of();
        return radiosBehind(wiresOf(site), landlineRack, LandlineRack.behaviour().output(LandlineRack.RF_OUT)).stream()
                .filter(radio -> ModuleRadio.isOn(radio.stack()) && AntennaMatching.fmBroadcast(radio.frequency()))
                .map(RadioBehind::frequency).toList();
    }

    private record Silenced(ModuleNode.Id by, ModuleNode.Id radio, TowerClash why) {}

    private List<Silenced> silencedAt(List<Wire> wires, ModuleNode.Id shared) {
        ItemStack stack = moduleAt(shared);
        if (stack != null && Combiner.isCombiner(stack)) return silencedOnCombiner(wires, shared);
        boolean duplexer = stack != null && Duplexer.isDuplexer(stack);
        if (stack == null || !duplexer && !Diplexer.isDiplexer(stack)) return List.of();
        ModuleBehaviour behaviour = duplexer ? Duplexer.behaviour() : Diplexer.behaviour();
        List<Silenced> out = new ArrayList<>();
        if (!duplexer) {
            for (int branch : new int[]{Diplexer.BRANCH_A, Diplexer.BRANCH_B}) {
                ModuleNode.Id behind = sharedOnBranch(wires, shared, branch);
                if (behind != null) out.addAll(silencedAt(wires, behind));
            }
        }
        Set<ModuleNode.Id> quiet = out.stream().map(Silenced::radio).collect(java.util.stream.Collectors.toSet());
        List<RadioBehind> others = radiosBehind(wires, shared,
                behaviour.output(duplexer ? Duplexer.RX : Diplexer.BRANCH_B));
        for (RadioBehind one : radiosBehind(wires, shared,
                behaviour.output(duplexer ? Duplexer.TX : Diplexer.BRANCH_A))) {
            for (RadioBehind other : others) {
                if (one.id().equals(other.id()) || !one.sends() && !other.sends()) continue;
                if (quiet.contains(one.id()) || quiet.contains(other.id())) continue;
                if (!ModuleRadio.isOn(one.stack()) || !ModuleRadio.isOn(other.stack())) continue;
                Frequency a = one.frequency(), b = other.frequency();
                if (duplexer ? FrequencySplit.fitsDuplexer(a, b) : FrequencySplit.fitsDiplexer(a, b)) continue;
                if (one.sends() && other.sends()) {
                    out.add(new Silenced(shared, other.id(), TowerClash.TWO_TRANSMITTERS));
                } else {
                    out.add(new Silenced(shared, one.sends() ? other.id() : one.id(),
                            !FrequencySplit.channelsApart(a, b) ? TowerClash.TOO_CLOSE
                                    : duplexer ? TowerClash.NEEDS_DIPLEXER : TowerClash.NEEDS_DUPLEXER));
                }
            }
        }
        return out;
    }

    public boolean silenced(UUID site, ModuleNode.Id shared, ModuleNode.Id radio) {
        return silencedAt(wiresOf(site), shared).stream().anyMatch(one -> one.radio().equals(radio));
    }

    public List<JackState> jacksOf(ModuleNode.Id shared) {
        if (jacksAt != revision) {
            jacks.clear();
            jacksAt = revision;
        }
        return jacks.computeIfAbsent(shared, this::readJacks);
    }

    private List<JackState> readJacks(ModuleNode.Id shared) {
        ItemStack stack = moduleAt(shared);
        ModuleBehaviour behaviour = behaviourOf(shared);
        UUID site = siteOf(shared.rack());
        if (stack == null || behaviour == null || site == null) return List.of();
        boolean combiner = Combiner.isCombiner(stack);
        if (!combiner && !Diplexer.isDiplexer(stack) && !Duplexer.isDuplexer(stack)) return List.of();
        List<Wire> wires = wiresOf(site);
        Set<ModuleNode.Id> refused = new HashSet<>();
        for (Silenced one : silencedAt(wires, shared)) {
            if (one.by().equals(shared)) refused.add(one.radio());
        }
        List<JackState> out = new ArrayList<>();
        for (int jack = 0; jack < (combiner ? Combiner.INPUTS : 2); jack++) {
            Port port = behaviour.output(jack);
            JackState state = across(wires, shared, port).isEmpty() ? JackState.EMPTY : JackState.IDLE;
            for (RadioBehind radio : radiosBehind(wires, shared, port)) {
                if (refused.contains(radio.id())) {
                    state = JackState.REFUSED;
                    break;
                }
                if (ModuleRadio.isOn(radio.stack()) && (!combiner || radio.sends())) state = JackState.ON;
            }
            out.add(state);
        }
        return List.copyOf(out);
    }

    private TowerClash clashOn(List<Wire> wires, ModuleNode.Id landlineRack) {
        ModuleNode.Id shared = sharedOn(wires, landlineRack, tunerOn(wires, landlineRack));
        List<Silenced> silenced = shared == null ? List.of() : silencedAt(wires, shared);
        return silenced.isEmpty() ? TowerClash.NONE : silenced.getFirst().why();
    }

    private static List<Frequency> bandsOf(List<Antenna.Branch> branches) {
        java.util.TreeSet<Frequency> bands = new java.util.TreeSet<>();
        for (Antenna.Branch branch : branches) {
            if (branch.tuned() != null && !branch.match().holdsItsTuning()) bands.add(branch.tuned());
            bands.addAll(branch.carries());
        }
        return List.copyOf(bands);
    }

    private List<Frequency> duplexerBands(List<Wire> wires, ModuleNode.Id duplexer) {
        java.util.LinkedHashSet<Frequency> bands = new java.util.LinkedHashSet<>();
        for (int side : new int[]{Duplexer.TX, Duplexer.RX}) {
            for (Cables.Plug plug : across(wires, duplexer, Duplexer.behaviour().output(side))) {
                ItemStack stack = moduleOf(plug);
                if (stack != null && (Receiver.isReceiver(stack) || Transmitter.isTransmitter(stack))) {
                    bands.add(ModuleRadio.frequencyOf(stack));
                }
            }
        }
        return List.copyOf(bands);
    }

    @Nullable
    private ModuleNode.Id branchShareOn(List<Wire> wires, ModuleNode.Id node, Port port) {
        for (Cables.Plug plug : across(wires, node, port)) {
            ItemStack stack = moduleOf(plug);
            if (stack == null) continue;
            if (Combiner.isCombiner(stack) && plug.is(plug.node(), Combiner.behaviour().output(Combiner.ANTENNA))
                    || Duplexer.isDuplexer(stack)
                    && plug.is(plug.node(), Duplexer.behaviour().output(Duplexer.ANTENNA))) {
                return plug.node();
            }
        }
        return null;
    }

    @Nullable
    private ModuleNode.Id sharedOnBranch(List<Wire> wires, ModuleNode.Id diplexer, int branch) {
        Port port = Diplexer.behaviour().output(branch);
        for (Cables.Plug plug : across(wires, diplexer, port)) {
            ItemStack stack = moduleOf(plug);
            if (stack != null && AntennaTunerModule.isTuner(stack)) {
                return branchShareOn(wires, plug.node(), AntennaTunerModule.behaviour().output(AntennaTunerModule.LINE));
            }
        }
        return branchShareOn(wires, diplexer, port);
    }

    private Antenna.Branch branchOf(List<Wire> wires, ModuleNode.Id diplexer, int branch) {
        AntennaMatch match = AntennaMatch.NONE;
        List<Frequency> bands = branchBands(wires, diplexer, branch), tuning = bands;
        for (Cables.Plug plug : across(wires, diplexer, Diplexer.behaviour().output(branch))) {
            ItemStack stack = moduleOf(plug);
            if (stack == null || !AntennaTunerModule.isTuner(stack)) continue;
            match = AntennaTunerModule.matchOf(stack);
            if (match.holdsItsTuning()) tuning = AntennaTunerModule.tuningOf(stack);
        }
        Frequency tuned = tuning.isEmpty() ? null : tuning.getFirst();
        ModuleNode.Id shared = sharedOnBranch(wires, diplexer, branch);
        if (shared == null && !match.holdsItsTuning()) return new Antenna.Branch(match, tuned);
        boolean duplexed = shared != null && Duplexer.isDuplexer(moduleAt(shared));
        return new Antenna.Branch(match, tuned, shared == null || duplexed ? 0 : inputsUsed(wires, shared),
                Set.copyOf(bands), duplexed);
    }

    private List<Frequency> branchBands(List<Wire> wires, ModuleNode.Id diplexer, int branch) {
        ModuleNode.Id shared = sharedOnBranch(wires, diplexer, branch);
        if (shared != null) {
            return Duplexer.isDuplexer(moduleAt(shared)) ? duplexerBands(wires, shared) : combinerBands(wires, shared);
        }
        for (Cables.Plug plug : across(wires, diplexer, Diplexer.behaviour().output(branch))) {
            ItemStack stack = moduleOf(plug);
            if (stack == null) continue;
            if (ModuleRadio.tunable(stack)) return List.of(ModuleRadio.frequencyOf(stack));
            if (AntennaTunerModule.isTuner(stack)) return tunedBy(wires, plug.node());
        }
        return List.of();
    }

    public List<Frequency> toTuneTo(ModuleNode.Id match) {
        if (toTuneAt != revision) {
            toTune.clear();
            toTuneAt = revision;
        }
        return toTune.computeIfAbsent(match, this::readToTuneTo);
    }

    private List<Frequency> readToTuneTo(ModuleNode.Id match) {
        ItemStack stack = moduleAt(match);
        UUID site = siteOf(match.rack());
        if (stack == null || site == null || !AntennaTunerModule.isTuner(stack)) return List.of();
        List<Wire> wires = wiresOf(site);
        ModuleNode.Id shared = sharedOn(wires, match, match);
        ItemStack behind = shared == null ? null : moduleAt(shared);
        if (behind != null && Diplexer.isDiplexer(behind)) {
            List<Frequency> each = new ArrayList<>();
            for (int branch : new int[]{Diplexer.BRANCH_A, Diplexer.BRANCH_B}) {
                branchBands(wires, shared, branch).stream().filter(AntennaMatching::mediumWave).findFirst()
                        .ifPresent(each::add);
            }
            return each.stream().distinct().sorted().toList();
        }
        List<Frequency> bands = behind == null ? tunedBy(wires, match)
                : Combiner.isCombiner(behind) ? combinerBands(wires, shared) : duplexerBands(wires, shared);
        return bands.stream().filter(AntennaMatching::mediumWave).limit(1).toList();
    }

    @Nullable
    public BlockPos baseFedBy(UUID site, ModuleNode.Id landlineRack) {
        for (Cables.Plug plug : across(wiresOf(site), landlineRack, coaxJack())) {
            if (plug.end().isAntenna()) return plug.end().antenna();
        }
        return null;
    }

    @Nullable
    public BlockPos listeningBase(UUID site, ModuleNode.Id receiver) {
        return listeningBase(site, receiver, false);
    }

    @Nullable
    public BlockPos hearingBase(UUID site, ModuleNode.Id receiver) {
        return listeningBase(site, receiver, true);
    }

    @Nullable
    private BlockPos listeningBase(UUID site, ModuleNode.Id receiver, boolean unlessSilenced) {
        List<Wire> wires = wiresOf(site);
        ModuleBehaviour rack = LandlineRack.behaviour(), diplexer = Diplexer.behaviour();
        ModuleBehaviour tuner = AntennaTunerModule.behaviour(), duplexer = Duplexer.behaviour();
        ModuleNode.Id at = receiver;
        Port leaving = Receiver.behaviour().input(Receiver.RF_IN);
        for (int steps = 0; steps < Transmitter.MOST_STEPS; steps++) {
            List<Cables.Plug> plugs = across(wires, at, leaving);
            if (plugs.isEmpty()) return null;
            Cables.Plug plug = plugs.getFirst();
            ItemStack stack = moduleOf(plug);
            if (stack == null) return null;
            at = plug.node();
            if (LandlineRack.isLandlineRack(stack) && plug.is(at, rack.output(LandlineRack.RF_OUT))) {
                return baseFedBy(site, at);
            }
            if (Diplexer.isDiplexer(stack) && (plug.is(at, diplexer.output(Diplexer.BRANCH_A))
                    || plug.is(at, diplexer.output(Diplexer.BRANCH_B)))) {
                leaving = diplexer.output(Diplexer.COMMON);
            } else if (Duplexer.isDuplexer(stack) && plug.is(at, duplexer.output(Duplexer.RX))) {
                leaving = duplexer.output(Duplexer.ANTENNA);
            } else if (AntennaTunerModule.isTuner(stack)
                    && plug.is(at, tuner.output(AntennaTunerModule.LINE))) {
                leaving = tuner.output(AntennaTunerModule.ANTENNA);
            } else {
                return null;
            }
            if (unlessSilenced && !AntennaTunerModule.isTuner(stack) && silenced(site, at, receiver)) return null;
        }
        return null;
    }

    private static final double CLEAR_MARGIN_DB = 12.0;

    private List<SiteCircuits.Translator> translatorsOn(UUID site, AntennaStore antennas) {
        List<SiteCircuits.Translator> out = new ArrayList<>();
        List<Wire> wires = wiresOf(site);
        Port audioOut = Receiver.behaviour().output(Receiver.AUDIO_OUT);
        for (Found found : installedOn(site)) {
            if (!Receiver.isReceiver(found.stack()) || !ModuleRadio.isOn(found.stack())) continue;
            ModuleNode.Id receiver = new ModuleNode.Id(found.rackAt(), found.bay());
            BlockPos hearing = hearingBase(site, receiver);
            UUID listensOn = hearing == null ? null : antennas.idAt(hearing);
            if (listensOn == null) continue;
            Frequency hears = ModuleRadio.frequencyOf(found.stack());
            transmittersFrom(wires, across(wires, receiver, audioOut)).stream()
                    .limit(OpenChannelConfig.stationTransmitters())
                    .map(path -> translatorOver(site, receiver, hears, listensOn, path, antennas))
                    .filter(java.util.Objects::nonNull).forEach(out::add);
        }
        return out;
    }

    @Nullable
    private SiteCircuits.Translator translatorOver(UUID site, ModuleNode.Id receiver, Frequency hears, UUID listensOn,
                                                   StationPath path, AntennaStore antennas) {
        ItemStack stack = moduleAt(path.transmitter());
        if (stack == null || !ModuleRadio.isOn(stack)) return null;
        RackSignal shaped = ModuleChain.of(path.before()).run(RackSignal.of(hears,
                dev.openchannel.radio.BandPlan.DEFAULT.band(hears).modulation(), CLEAR_MARGIN_DB));
        if (shaped == null) return null;
        Transmitter.Route route = routeOf(path.transmitter());
        UUID sendsFrom = route.base() == null ? null : antennas.idAt(route.base());
        if (route.status() != Transmitter.Status.ON_AIR || sendsFrom == null) return null;
        Frequency sends = ModuleRadio.frequencyOf(stack);
        RackSignal leaving = route.chain().run(RackSignal.of(sends,
                dev.openchannel.radio.BandPlan.DEFAULT.band(sends).modulation(), CLEAR_MARGIN_DB));
        if (leaving == null) return null;
        List<dev.openchannel.rack.circuit.AudioStep> audio = new ArrayList<>(Transmitter.audioOf(path.before()));
        audio.addAll(route.audio());
        return new SiteCircuits.Translator(site, receiver, hears, listensOn, path.transmitter(), sends, sendsFrom,
                shaped.pitch() * leaving.pitch(), audio, Scrambler.stepsOf(level, path.before()), interceptorsOn(path));
    }

    private List<Decoding.Place> interceptorsOn(StationPath path) {
        if (level == null) return List.of();
        return path.through().stream().filter(id -> Interceptor.isInterceptor(moduleAt(id)))
                .map(id -> new Decoding.Place(level.dimension(), id)).toList();
    }

    public record StationPath(ModuleNode.Id transmitter, List<ItemStack> before, List<ModuleNode.Id> through) {
        public StationPath {
            before = List.copyOf(before);
            through = List.copyOf(through);
        }
    }

    public record SoundLine(@Nullable ModuleNode.Id receiver, List<ItemStack> before) {
        public SoundLine {
            before = List.copyOf(before);
        }
    }

    @Nullable
    public SoundLine soundInto(ModuleNode.Id module) {
        if (soundLinesAt != revision) {
            soundLines.clear();
            soundLinesAt = revision;
        }
        return soundLines.computeIfAbsent(module, id -> Optional.ofNullable(readSoundInto(id))).orElse(null);
    }

    @Nullable
    private SoundLine readSoundInto(ModuleNode.Id module) {
        UUID site = siteOf(module.rack());
        if (site == null) return null;
        List<Wire> wires = wiresOf(site);
        for (Wire wire : wires) {
            if (!wire.from().isStation()) continue;
            List<StationPath> found = pathsFrom(wires, stationPlugs(wires, wire.from().station()), module::equals);
            if (!found.isEmpty()) return new SoundLine(null, found.getFirst().before());
        }
        Port audioOut = Receiver.behaviour().output(Receiver.AUDIO_OUT);
        for (Found found : installedOn(site)) {
            if (!Receiver.isReceiver(found.stack())) continue;
            ModuleNode.Id receiver = new ModuleNode.Id(found.rackAt(), found.bay());
            List<StationPath> paths = pathsFrom(wires, across(wires, receiver, audioOut), module::equals);
            if (!paths.isEmpty()) return new SoundLine(receiver, paths.getFirst().before());
        }
        return null;
    }

    private List<Cables.Plug> stationPlugs(List<Wire> wires, BlockPos station) {
        List<Cables.Plug> starts = new ArrayList<>();
        for (Wire wire : wires) {
            if (!wire.fromStation(station) || !wire.to().module()) continue;
            ModuleBehaviour behaviour = behaviourOf(wire.to().node());
            starts.add(new Cables.Plug(wire.to(), behaviour == null ? null : behaviour.input(wire.to().port())));
        }
        return starts;
    }

    public List<StationPath> stationPaths(UUID site, BlockPos station) {
        if (stationPathsAt != revision) {
            stationPaths.clear();
            stationPathsAt = revision;
        }
        return stationPaths.computeIfAbsent(new StationKey(site, station.immutable()), key -> {
            List<Wire> wires = wiresOf(site);
            return transmittersFrom(wires, stationPlugs(wires, station));
        });
    }

    private static boolean soundGoesOn(ItemStack stack, Cables.Plug into) {
        return !FullBlockRack.isSplitter(stack) || into.port() != null && into.port().out() == FullBlockRack.IN;
    }

    private List<StationPath> transmittersFrom(List<Wire> wires, List<Cables.Plug> starts) {
        return pathsFrom(wires, starts, id -> Transmitter.isTransmitter(moduleAt(id)));
    }

    private List<StationPath> pathsFrom(List<Wire> wires, List<Cables.Plug> starts, Predicate<ModuleNode.Id> goal) {
        List<StationPath> out = new ArrayList<>();
        java.util.Map<ModuleNode.Id, ModuleNode.Id> cameFrom = new java.util.HashMap<>();
        java.util.ArrayDeque<ModuleNode.Id> queue = new java.util.ArrayDeque<>();
        for (Cables.Plug start : starts) {
            if (!start.module()) continue;
            ItemStack stack = moduleAt(start.node());
            if (stack == null || !soundGoesOn(stack, start)) continue;
            if (cameFrom.putIfAbsent(start.node(), start.node()) == null) queue.add(start.node());
        }
        int steps = 0;
        while (!queue.isEmpty() && steps++ < Transmitter.MOST_STEPS) {
            ModuleNode.Id at = queue.poll();
            ItemStack stack = moduleAt(at);
            if (stack == null) continue;
            if (goal.test(at)) {
                List<ItemStack> before = new ArrayList<>();
                List<ModuleNode.Id> through = new ArrayList<>();
                for (ModuleNode.Id step = at; ; ) {
                    ModuleNode.Id parent = cameFrom.get(step);
                    if (parent == null || parent.equals(step)) break;
                    ItemStack passed = moduleAt(parent);
                    if (passed != null) before.addFirst(passed);
                    through.addFirst(parent);
                    step = parent;
                }
                out.add(new StationPath(at, before, through));
                continue;
            }
            if (LandlineRack.isLandlineRack(stack) || Receiver.isReceiver(stack) || Transmitter.isTransmitter(stack)) {
                continue;
            }
            ModuleBehaviour behaviour = behaviourOf(at);
            if (behaviour == null) continue;
            for (Port port : behaviour.ports()) {
                if (!port.sendsOut()) continue;
                for (Cables.Plug plug : across(wires, at, port)) {
                    if (!plug.module()) continue;
                    ItemStack next = moduleAt(plug.node());
                    if (next == null || !soundGoesOn(next, plug)) continue;
                    if (cameFrom.putIfAbsent(plug.node(), at) == null) queue.add(plug.node());
                }
            }
        }
        return List.copyOf(out);
    }

    @Nullable
    private UUID wiringOfStation(BlockPos station) {
        if (stationSitesAt != revision) {
            Map<BlockPos, UUID> sites = new HashMap<>();
            siteWiring.forEach((site, wires) -> {
                for (Wire wire : ExplicitWiring.read(wires)) {
                    if (wire.from().isStation()) sites.put(wire.from().station(), site);
                }
            });
            stationSites = sites;
            stationSitesAt = revision;
        }
        return stationSites.get(station);
    }

    @Nullable
    public UUID siteOfStation(BlockPos station) {
        UUID site = wiringOfStation(station);
        return LOOSE.equals(site) ? null : site;
    }

    public List<ModuleNode.Id> transmittersOf(BlockPos station) {
        UUID site = wiringOfStation(station);
        return site == null ? List.of() : stationPaths(site, station).stream().map(StationPath::transmitter).toList();
    }

    private void syncStations(UUID site, List<Wire> changed) {
        if (level == null) return;
        java.util.Set<BlockPos> stations = new java.util.HashSet<>();
        for (Wire wire : changed) if (wire.from().isStation()) stations.add(wire.from().station());
        for (Wire wire : wiresOf(site)) if (wire.from().isStation()) stations.add(wire.from().station());
        if (stations.isEmpty()) return;
        dev.openchannel.station.StationStore known = dev.openchannel.station.StationStore.of(level.getServer());
        for (dev.openchannel.station.Station station : known.all()) {
            if (!station.dimension().equals(level.dimension()) || !stations.contains(station.at())) continue;
            dev.openchannel.station.StationBlockEntity.connect(level.getServer(), station,
                    siteOfStation(station.at()), transmittersOf(station.at()));
        }
    }

    private void afterWiring(UUID site, List<Wire> changed) {
        if (level == null) return;
        syncStations(site, changed);
        if (site.equals(LOOSE)) {
            refreshBases(changed);
            return;
        }
        for (Found found : installedOn(site)) {
            if (!LandlineRack.isLandlineRack(found.stack())) continue;
            BlockPos reached = baseFedBy(site, new ModuleNode.Id(found.rackAt(), found.bay()));
            if (!Objects.equals(reached, LandlineRack.bound(found.stack()))) {
                LandlineRack.setBound(level, found.rackAt(), found.bay(), reached);
            }
        }
        List<Wire> touched = new ArrayList<>(changed);
        touched.addAll(wiresOf(site));
        refreshBases(touched);
    }

    private void refreshBases(List<Wire> changed) {
        if (level == null) return;
        java.util.Set<BlockPos> bases = new java.util.HashSet<>();
        for (Wire wire : changed) {
            if (wire.from().isAntenna()) bases.add(wire.from().antenna());
            if (wire.to().isAntenna()) bases.add(wire.to().antenna());
        }
        for (BlockPos base : bases) {
            if (level.isLoaded(base) && level.getBlockEntity(base) instanceof AntennaBaseBlockEntity antenna) {
                antenna.remeasure();
            }
        }
    }

    public void forgetAntenna(BlockPos base) {
        dropWires(base, wire -> wire.touchesAntenna(base));
    }

    public List<Wire> wiresOf(UUID site) {
        return ExplicitWiring.read(wiringOf(site));
    }

    public void addWire(@Nullable UUID on, Wire wire) {
        UUID site = wiringKey(on);
        List<Wire> wires = new ArrayList<>(wiresOf(site));
        if (wires.contains(wire)) return;
        wires.add(wire);
        setWiringOf(site, ExplicitWiring.write(wires));
        if (joinsRacks(wire)) settle();
        afterWiring(site, List.of(wire));
    }

    public boolean removeWires(UUID site, Predicate<Wire> which) {
        List<Wire> wires = new ArrayList<>(wiresOf(site));
        List<Wire> removed = new ArrayList<>();
        for (Wire wire : wires) {
            if (which.test(wire)) removed.add(wire);
        }
        if (removed.isEmpty()) return false;
        wires.removeAll(removed);
        setWiringOf(site, ExplicitWiring.write(wires));
        if (removed.stream().anyMatch(RackModuleStore::joinsRacks)) settle();
        afterWiring(site, removed);
        return true;
    }

    @Nullable
    public ItemStack moduleAt(ModuleNode.Id id) {
        Entry entry = byPos.get(id.rack());
        if (entry == null) return null;
        for (Installed installed : entry.modules()) {
            if (installed.bay() == id.bay()) return installed.stack();
        }
        return null;
    }

    public Transmitter.Route routeOf(ModuleNode.Id transmitter) {
        if (routesAt != revision) {
            routes.clear();
            routesAt = revision;
        }
        return routes.computeIfAbsent(transmitter, id -> Transmitter.trace(this, id));
    }

    public CompoundTag wiringOf(UUID site) {
        return siteWiring.getOrDefault(site, new CompoundTag()).copy();
    }

    public void setWiringOf(UUID site, CompoundTag wires) {
        Set<BlockPos> shown = new HashSet<>();
        if (site.equals(LOOSE)) {
            for (Wire wire : wiresOf(site)) shown.addAll(racksOf(wire));
            for (Wire wire : ExplicitWiring.read(wires)) shown.addAll(racksOf(wire));
        } else {
            byPos.forEach((at, entry) -> {
                if (site.equals(entry.site())) shown.add(at);
            });
        }
        if (wires.isEmpty()) siteWiring.remove(site);
        else siteWiring.put(site, wires.copy());
        changed();
        for (BlockPos at : shown) showWires(at);
    }

    private void showWires(BlockPos at) {
        if (level == null || !level.isLoaded(at)) return;
        if (level.getBlockEntity(at) instanceof RackBlockEntity rack) {
            level.sendBlockUpdated(at, rack.getBlockState(), rack.getBlockState(),
                    Block.UPDATE_CLIENTS);
        }
    }

    public void checkAgain(int chunkX, int chunkZ, Predicate<BlockPos> stillARack) {
        List<BlockPos> gone = new ArrayList<>();
        for (BlockPos at : byPos.keySet()) {
            if (at.getX() >> 4 != chunkX || at.getZ() >> 4 != chunkZ) continue;
            if (!stillARack.test(at)) gone.add(at);
        }
        for (BlockPos at : gone) {
            OpenChannel.LOGGER.info("Equipment rack at {} is no longer there; forgetting its modules", at);
            forget(at);
        }
    }

    public boolean hasAnythingIn(int chunkX, int chunkZ) {
        for (BlockPos at : byPos.keySet()) {
            if (at.getX() >> 4 == chunkX && at.getZ() >> 4 == chunkZ) return true;
        }
        return false;
    }

    public long revision() {
        return revision;
    }

    public int size() {
        return byPos.size();
    }

    @Nullable
    public UUID siteOf(BlockPos at) {
        Entry entry = byPos.get(at);
        return entry == null ? null : entry.site();
    }

    public List<Installed> modulesAt(BlockPos at) {
        Entry entry = byPos.get(at);
        return entry == null ? List.of() : entry.modules();
    }

    public record Found(BlockPos rackAt, int bay, ItemStack stack) {
        public Found {
            stack = stack.copy();
        }
    }

    public List<Found> installedOn(UUID site) {
        List<Found> out = new ArrayList<>();
        byPos.forEach((at, entry) -> {
            if (!site.equals(entry.site())) return;
            for (Installed installed : entry.modules()) {
                out.add(new Found(at.immutable(), installed.bay(), installed.stack()));
            }
        });
        return out;
    }

    public Set<UUID> sitesWith(Predicate<ItemStack> modules) {
        Set<UUID> out = new java.util.HashSet<>();
        for (var entry : byPos.values()) {
            if (entry.site() == null || out.contains(entry.site())) continue;
            for (Installed installed : entry.modules()) {
                if (modules.test(installed.stack())) out.add(entry.site());
            }
        }
        return out;
    }

    public List<Found> installedEverywhere() {
        List<Found> out = new ArrayList<>();
        byPos.forEach((at, entry) -> {
            for (Installed installed : entry.modules()) {
                out.add(new Found(at.immutable(), installed.bay(), installed.stack()));
            }
        });
        return out;
    }

    public double moduleWatts(UUID site) {
        double watts = 0;
        for (Found found : installedOn(site)) {
            if (found.stack().getItem() instanceof RackModuleItem module) watts += module.behaviour().watts();
        }
        return watts;
    }

    public boolean hasActiveRsa(UUID site) {
        for (Found found : installedOn(site)) {
            if (dev.openchannel.rack.modules.Rsa.isRsa(found.stack())
                    && dev.openchannel.rack.modules.Rsa.hasKey(found.stack())) return true;
        }
        return false;
    }

    public SiteCircuits circuits() {
        SiteWiring how = wiring;
        CachedCircuits had = cached;
        AntennaStore antennaStore = level == null ? null : AntennaStore.of(level);
        long antennaRevision = antennaStore == null ? -1 : antennaStore.revision();
        if (had != null && had.revision() == revision && had.antennas() == antennaRevision && had.wiring() == how) {
            return had.circuits();
        }
        Map<UUID, TreeMap<ModuleNode.Id, ModuleNode>> bySite = new HashMap<>();
        byPos.forEach((at, entry) -> {
            if (entry.site() == null) return;
            TreeMap<ModuleNode.Id, ModuleNode> nodes = bySite.computeIfAbsent(entry.site(), site -> new TreeMap<>());
            for (Installed installed : entry.modules()) {
                if (!(installed.stack().getItem() instanceof RackModuleItem module)) continue;
                ModuleBehaviour behaviour = module.behaviour();
                ModuleNode.Id id = new ModuleNode.Id(at, installed.bay());
                nodes.put(id, new ModuleNode(id, BuiltInRegistries.ITEM.getKey(module), behaviour,
                        ModuleConfig.of(installed.stack(), behaviour.defaults())));
            }
        });
        Map<UUID, SiteCircuit> circuits = new HashMap<>();
        Map<UUID, BlockPos> bases = new HashMap<>();
        bySite.forEach((site, nodes) -> {
            circuits.put(site, SiteCircuit.build(how,
                    new SiteWiring.Layout(site, new ArrayList<>(nodes.values()), wiringOf(site))));
            if (antennaStore == null) return;
            for (Wire wire : wiresOf(site)) {
                for (Wire.End end : List.of(wire.from(), wire.to())) {
                    if (!end.isAntenna()) continue;
                    UUID id = antennaStore.idAt(end.antenna());
                    if (id != null) bases.put(id, end.antenna());
                }
            }
        });
        List<SiteCircuits.Translator> translators = new ArrayList<>();
        if (antennaStore != null) {
            for (UUID site : bySite.keySet()) translators.addAll(translatorsOn(site, antennaStore));
        }
        SiteCircuits built = new SiteCircuits(circuits, bases, translators);
        cached = new CachedCircuits(revision, antennaRevision, how, built, rolesIn(circuits),
                clashesIn(circuits.keySet()));
        return built;
    }

    public Map<BlockPos, AntennaRole> roles() {
        circuits();
        CachedCircuits had = cached;
        return had == null ? Map.of() : had.roles();
    }

    public Map<BlockPos, TowerClash> clashes() {
        circuits();
        CachedCircuits had = cached;
        return had == null ? Map.of() : had.clashes();
    }

    public Map<BlockPos, TowerEnd> towerEnds() {
        if (towerEndsAt == revision) return towerEnds;
        Set<UUID> sites = new HashSet<>();
        for (Entry entry : byPos.values()) if (entry.site() != null) sites.add(entry.site());
        Map<BlockPos, TowerEnd> out = new HashMap<>();
        for (UUID site : sites) {
            Map<BlockPos, TreeSet<Frequency>> sends = new HashMap<>(), receives = new HashMap<>();
            List<Found> installed = installedOn(site);
            for (Found found : installed) {
                if (!ModuleRadio.tunable(found.stack()) || !ModuleRadio.isOn(found.stack())) continue;
                ModuleNode.Id id = new ModuleNode.Id(found.rackAt(), found.bay());
                boolean receiver = Receiver.isReceiver(found.stack());
                Transmitter.Route route = receiver ? Transmitter.Route.NONE : routeOf(id);
                BlockPos base = receiver ? hearingBase(site, id)
                        : route.status() == Transmitter.Status.ON_AIR ? route.base() : null;
                if (base == null) continue;
                (receiver ? receives : sends).computeIfAbsent(base, at -> new TreeSet<>()).add(ModuleRadio.frequencyOf(found.stack()));
            }
            for (Found found : installed) {
                if (!LandlineRack.isLandlineRack(found.stack())) continue;
                ModuleNode.Id id = new ModuleNode.Id(found.rackAt(), found.bay());
                BlockPos base = baseFedBy(site, id);
                if (base == null) continue;
                out.put(base, new TowerEnd(id, LandlineRack.answers(found.stack()),
                        List.copyOf(sends.getOrDefault(base, new TreeSet<>())),
                        List.copyOf(receives.getOrDefault(base, new TreeSet<>()))));
            }
        }
        towerEnds = Map.copyOf(out);
        towerEndsAt = revision;
        return towerEnds;
    }

    @Nullable
    public ModuleNode.Id landlineRackTestedBy(ModuleNode.Id tester) {
        UUID site = siteOf(tester.rack());
        if (site == null) return null;
        for (Cables.Plug plug : across(wiresOf(site), tester, LinkTester.behaviour().output(LinkTester.TEST))) {
            ItemStack stack = moduleOf(plug);
            if (stack != null && LandlineRack.isLandlineRack(stack)) return plug.node();
        }
        return null;
    }

    private Map<BlockPos, TowerClash> clashesIn(Set<UUID> sites) {
        Map<BlockPos, TowerClash> out = new HashMap<>();
        for (UUID site : sites) {
            List<Wire> wires = wiresOf(site);
            for (Found found : installedOn(site)) {
                if (!LandlineRack.isLandlineRack(found.stack())) continue;
                ModuleNode.Id id = new ModuleNode.Id(found.rackAt(), found.bay());
                TowerClash clash = clashOn(wires, id);
                BlockPos base = clash == TowerClash.NONE ? null : baseFedBy(site, id);
                if (base != null) out.put(base, clash);
            }
        }
        return Map.copyOf(out);
    }

    private Map<BlockPos, AntennaRole> rolesIn(Map<UUID, SiteCircuit> circuits) {
        Set<BlockPos> receiving = new HashSet<>(), sending = new HashSet<>();
        circuits.forEach((site, circuit) -> {
            for (Found found : installedOn(site)) {
                ModuleNode.Id id = new ModuleNode.Id(found.rackAt(), found.bay());
                if (Receiver.isReceiver(found.stack()) && ModuleRadio.isOn(found.stack())) {
                    BlockPos base = hearingBase(site, id);
                    if (base != null) receiving.add(base);
                } else if (Transmitter.isTransmitter(found.stack())) {
                    Transmitter.Route route = routeOf(id);
                    if (route.status() == Transmitter.Status.ON_AIR) sending.add(route.base());
                }
            }
            for (BlockPos from : circuit.antennas()) {
                for (BlockPos to : circuit.antennas()) {
                    if (!circuit.connects(from, to)) continue;
                    receiving.add(from);
                    sending.add(to);
                }
            }
        });
        Map<BlockPos, AntennaRole> roles = new HashMap<>();
        for (BlockPos base : receiving) roles.put(base, AntennaRole.of(true, sending.contains(base)));
        for (BlockPos base : sending) roles.putIfAbsent(base, AntennaRole.TRANSMITS);
        return Map.copyOf(roles);
    }

    private void changed() {
        revision++;
        setDirty();
    }

    private static boolean sameAs(Entry a, Entry b) {
        if (!Objects.equals(a.site(), b.site()) || a.modules().size() != b.modules().size()) return false;
        for (int i = 0; i < a.modules().size(); i++) {
            Installed x = a.modules().get(i), y = b.modules().get(i);
            if (x.bay() != y.bay() || !ItemStack.isSameItemSameComponents(x.stack(), y.stack())
                    && !Interceptor.onlySearchedOn(x.stack(), y.stack())) return false;
        }
        return true;
    }
}
