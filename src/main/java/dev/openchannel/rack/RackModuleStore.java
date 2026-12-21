package dev.openchannel.rack;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.modules.AntennaController;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.radio.Frequency;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.rack.circuit.Cables;
import dev.openchannel.rack.circuit.ExplicitWiring;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuit;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.circuit.SiteWiring;
import dev.openchannel.rack.circuit.Wire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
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

    public static SiteWiring wiring = ExplicitWiring.INSTANCE;

    public static final SavedData.Factory<RackModuleStore> FACTORY =
            new SavedData.Factory<>(RackModuleStore::new, RackModuleStore::load, null);

    public record Installed(int bay, ItemStack stack) {
        public Installed {
            stack = stack.copy();
        }
    }

    private record Entry(@Nullable UUID site, List<Installed> modules) {}

    private final Map<BlockPos, Entry> byPos = new HashMap<>();
    private final Map<UUID, CompoundTag> siteWiring = new HashMap<>();
    private long revision;
    @Nullable
    private volatile CachedCircuits cached;

    private record CachedCircuits(long revision, long antennas, SiteWiring wiring, SiteCircuits circuits) {}

    private final Map<ModuleNode.Id, Transmitter.Route> routes = new HashMap<>();
    private long routesAt = -1;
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
            store.byPos.put(at, new Entry(site, List.copyOf(modules)));
        }
        CompoundTag wiring = tag.getCompound(TAG_WIRING);
        for (String key : wiring.getAllKeys()) {
            try {
                store.siteWiring.put(UUID.fromString(key), wiring.getCompound(key));
            } catch (IllegalArgumentException bad) {
                OpenChannel.LOGGER.warn("Skipping rack wiring for unreadable site id {}", key);
            }
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag racks = new ListTag();
        byPos.forEach((at, entry) -> {
            CompoundTag rack = new CompoundTag();
            rack.put(TAG_POS, NbtUtils.writeBlockPos(at));
            if (entry.site() != null) rack.putUUID(TAG_SITE, entry.site());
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

    public void remember(BlockPos at, @Nullable UUID site, List<Installed> modules) {
        Entry now = new Entry(site, List.copyOf(modules));
        Entry was = byPos.put(at.immutable(), now);
        if (was != null && was.site() != null) dropWiresOfGone(at, was, now);
        if (was == null || !sameAs(was, now)) {
            changed();
            if (site != null) refreshBases(wiresOf(site));
        }
    }

    private void dropWiresOfGone(BlockPos at, Entry was, Entry now) {
        for (Installed had : was.modules()) {
            boolean kept = false;
            for (Installed is : now.modules()) {
                if (is.bay() == had.bay() && is.stack().is(had.stack().getItem())) kept = true;
            }
            if (!kept || !java.util.Objects.equals(was.site(), now.site())) {
                ModuleNode.Id id = new ModuleNode.Id(at, had.bay());
                removeWires(was.site(), wire -> ExplicitWiring.touches(wire, id));
            }
        }
    }

    public void setSite(BlockPos at, @Nullable UUID site) {
        Entry was = byPos.get(at);
        if (was == null || Objects.equals(was.site(), site)) return;
        byPos.put(at.immutable(), new Entry(site, was.modules()));
        changed();
    }

    public void forget(BlockPos at) {
        Entry was = byPos.remove(at);
        if (was == null) return;
        if (was.site() != null) {
            removeWires(was.site(), wire -> (wire.from().node() != null && wire.from().node().rack().equals(at))
                    || (wire.to().node() != null && wire.to().node().rack().equals(at)));
        }
        changed();
    }

    public record Feed(UUID site, @Nullable ModuleNode.Id controller, @Nullable ModuleNode.Id tuner,
                       AntennaMatch match, boolean diplexed, List<Frequency> bands) {
        public Feed {
            bands = List.copyOf(bands);
        }

        public Feed(UUID site, @Nullable ModuleNode.Id controller, @Nullable ModuleNode.Id tuner, AntennaMatch match) {
            this(site, controller, tuner, match, false, List.of());
        }

        public Feed withDiplexer(boolean diplexed, List<Frequency> bands) {
            return new Feed(site, controller, tuner, match, diplexed, bands);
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

    private static Port controllerJack() {
        return AntennaController.behaviour().output(AntennaController.JACK_OUT);
    }

    @Nullable
    public Feed feedOf(BlockPos base) {
        for (Map.Entry<UUID, CompoundTag> site : siteWiring.entrySet()) {
            List<Wire> wires = ExplicitWiring.read(site.getValue());
            for (Wire wire : wires) {
                if (!wire.touchesAntenna(base)) continue;
                ModuleNode.Id node = wire.from().module() ? wire.from().node() : wire.to().node();
                ItemStack stack = node == null ? null : moduleAt(node);
                if (stack == null) continue;
                if (AntennaController.isController(stack) && Cables.touches(wire, node, controllerJack())) {
                    return diplexed(wires, new Feed(site.getKey(), node, null, AntennaMatch.NONE));
                }
                Port aerial = AntennaTunerModule.behaviour().output(AntennaTunerModule.ANTENNA);
                if (AntennaTunerModule.isTuner(stack) && Cables.touches(wire, node, aerial)) {
                    return diplexed(wires, new Feed(site.getKey(), controllerBehind(wires, node), node,
                            AntennaTunerModule.matchOf(stack)));
                }
            }
        }
        return null;
    }

    private Feed diplexed(List<Wire> wires, Feed feed) {
        if (feed.controller() == null) return feed;
        ModuleNode.Id diplexer = diplexerAt(wires, feed.controller());
        if (diplexer == null) return feed;
        ModuleBehaviour behaviour = Diplexer.behaviour();
        java.util.TreeSet<Frequency> bands = new java.util.TreeSet<>();
        for (int branch : new int[]{Diplexer.BRANCH_A, Diplexer.BRANCH_B}) {
            for (Port port : List.of(behaviour.input(branch), behaviour.output(branch))) {
                for (Cables.Plug plug : across(wires, diplexer, port)) {
                    ItemStack stack = moduleOf(plug);
                    if (stack == null) continue;
                    if (Receiver.isReceiver(stack)) bands.add(ModuleRadio.frequencyOf(stack));
                    if (Transmitter.isTransmitter(stack)) bands.add(ModuleRadio.frequencyOf(stack));
                }
            }
        }
        return feed.withDiplexer(true, List.copyOf(bands));
    }

    @Nullable
    private ModuleNode.Id diplexerAt(List<Wire> wires, ModuleNode.Id controller) {
        ModuleBehaviour behaviour = AntennaController.behaviour(), diplexer = Diplexer.behaviour();
        for (Cables.Plug plug : across(wires, controller, behaviour.input(AntennaController.RF_IN))) {
            ItemStack stack = moduleOf(plug);
            if (stack != null && Diplexer.isDiplexer(stack)
                    && plug.is(plug.node(), diplexer.output(Diplexer.COMMON))) {
                return plug.node();
            }
        }
        for (Cables.Plug plug : across(wires, controller, behaviour.output(AntennaController.RF_OUT))) {
            ItemStack stack = moduleOf(plug);
            if (stack != null && Diplexer.isDiplexer(stack)
                    && plug.is(plug.node(), diplexer.input(Diplexer.COMMON))) {
                return plug.node();
            }
        }
        return null;
    }

    @Nullable
    private ModuleNode.Id controllerBehind(List<Wire> wires, ModuleNode.Id tuner) {
        Port line = AntennaTunerModule.behaviour().output(AntennaTunerModule.LINE);
        for (Cables.Plug plug : across(wires, tuner, line)) {
            ItemStack stack = moduleOf(plug);
            if (stack != null && AntennaController.isController(stack) && plug.is(plug.node(), controllerJack())) {
                return plug.node();
            }
        }
        return null;
    }

    @Nullable
    public BlockPos baseFedBy(UUID site, ModuleNode.Id controller) {
        List<Wire> wires = wiresOf(site);
        ModuleBehaviour tuner = AntennaTunerModule.behaviour();
        for (Cables.Plug plug : across(wires, controller, controllerJack())) {
            if (plug.end().isAntenna()) return plug.end().antenna();
            ItemStack stack = moduleOf(plug);
            if (stack == null || !AntennaTunerModule.isTuner(stack)
                    || !plug.is(plug.node(), tuner.output(AntennaTunerModule.LINE))) {
                continue;
            }
            for (Cables.Plug out : across(wires, plug.node(), tuner.output(AntennaTunerModule.ANTENNA))) {
                if (out.end().isAntenna()) return out.end().antenna();
            }
        }
        return null;
    }

    @Nullable
    public BlockPos listeningBase(UUID site, ModuleNode.Id receiver) {
        List<Wire> wires = wiresOf(site);
        ModuleBehaviour controller = AntennaController.behaviour(), diplexer = Diplexer.behaviour();
        Port rfOut = controller.output(AntennaController.RF_OUT);
        for (Cables.Plug plug : across(wires, receiver, Receiver.behaviour().input(Receiver.RF_IN))) {
            ItemStack stack = moduleOf(plug);
            if (stack == null) continue;
            if (AntennaController.isController(stack) && plug.is(plug.node(), rfOut)) {
                return baseFedBy(site, plug.node());
            }
            boolean branch = plug.is(plug.node(), diplexer.output(Diplexer.BRANCH_A))
                    || plug.is(plug.node(), diplexer.output(Diplexer.BRANCH_B));
            if (Diplexer.isDiplexer(stack) && branch) {
                for (Cables.Plug in : across(wires, plug.node(), diplexer.input(Diplexer.COMMON))) {
                    ItemStack source = moduleOf(in);
                    if (source != null && AntennaController.isController(source) && in.is(in.node(), rfOut)) {
                        return baseFedBy(site, in.node());
                    }
                }
            }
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
            BlockPos hearing = listeningBase(site, receiver);
            UUID listensOn = hearing == null ? null : antennas.idAt(hearing);
            if (listensOn == null) continue;
            List<ModuleNode.Id> starts = new ArrayList<>();
            for (Cables.Plug plug : across(wires, receiver, audioOut)) {
                if (plug.module()) starts.add(plug.node());
            }
            StationPath path = transmitterFrom(wires, starts);
            ItemStack stack = path == null ? null : moduleAt(path.transmitter());
            if (stack == null || !ModuleRadio.isOn(stack)) continue;
            Frequency hears = ModuleRadio.frequencyOf(found.stack());
            RackSignal shaped = ModuleChain.of(path.before()).run(RackSignal.of(hears,
                    dev.openchannel.radio.BandPlan.DEFAULT.band(hears).modulation(), CLEAR_MARGIN_DB));
            if (shaped == null) continue;
            Transmitter.Route route = routeOf(path.transmitter());
            UUID sendsFrom = route.base() == null ? null : antennas.idAt(route.base());
            if (route.status() != Transmitter.Status.ON_AIR || sendsFrom == null) continue;
            out.add(new SiteCircuits.Translator(site, receiver, hears, listensOn, path.transmitter(),
                    ModuleRadio.frequencyOf(stack), sendsFrom, shaped.pitch(), Transmitter.audioOf(path.before())));
        }
        return out;
    }

    @Nullable
    public UUID patchedSiteOf(BlockPos base) {
        Feed feed = feedOf(base);
        return feed == null || feed.controller() == null ? null : feed.site();
    }

    public AntennaMatch tunerMatchOf(BlockPos base) {
        Feed feed = feedOf(base);
        return feed == null ? AntennaMatch.NONE : feed.match();
    }

    public record StationPath(ModuleNode.Id transmitter, List<ItemStack> before) {
        public StationPath {
            before = List.copyOf(before);
        }
    }

    @Nullable
    public StationPath stationPath(UUID site, BlockPos station) {
        List<Wire> wires = wiresOf(site);
        List<ModuleNode.Id> starts = new ArrayList<>();
        for (Wire wire : wires) {
            if (wire.fromStation(station) && wire.to().module()) starts.add(wire.to().node());
        }
        return transmitterFrom(wires, starts);
    }

    @Nullable
    private StationPath transmitterFrom(List<Wire> wires, List<ModuleNode.Id> starts) {
        java.util.Map<ModuleNode.Id, ModuleNode.Id> cameFrom = new java.util.HashMap<>();
        java.util.ArrayDeque<ModuleNode.Id> queue = new java.util.ArrayDeque<>();
        for (ModuleNode.Id start : starts) {
            if (cameFrom.putIfAbsent(start, start) == null) queue.add(start);
        }
        int steps = 0;
        while (!queue.isEmpty() && steps++ < Transmitter.MOST_STEPS) {
            ModuleNode.Id at = queue.poll();
            ItemStack stack = moduleAt(at);
            if (stack == null) continue;
            if (Transmitter.isTransmitter(stack)) {
                List<ItemStack> before = new ArrayList<>();
                for (ModuleNode.Id step = at; ; ) {
                    ModuleNode.Id parent = cameFrom.get(step);
                    if (parent == null || parent.equals(step)) break;
                    ItemStack passed = moduleAt(parent);
                    if (passed != null) before.addFirst(passed);
                    step = parent;
                }
                return new StationPath(at, before);
            }
            if (AntennaController.isController(stack) || Receiver.isReceiver(stack)) continue;
            ModuleBehaviour behaviour = behaviourOf(at);
            if (behaviour == null) continue;
            for (Port port : behaviour.ports()) {
                if (!port.sendsOut()) continue;
                for (Cables.Plug plug : across(wires, at, port)) {
                    if (!plug.module()) continue;
                    if (cameFrom.putIfAbsent(plug.node(), at) == null) queue.add(plug.node());
                }
            }
        }
        return null;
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
            StationPath path = stationPath(site, station.at());
            ModuleNode.Id feeds = path == null ? null : path.transmitter();
            if (!Objects.equals(feeds, station.transmitter())) {
                dev.openchannel.station.StationBlockEntity.feedTransmitter(level.getServer(), station, feeds);
            }
        }
    }

    private void afterWiring(UUID site, List<Wire> changed) {
        if (level == null) return;
        syncStations(site, changed);
        for (Found found : installedOn(site)) {
            if (!AntennaController.isController(found.stack())) continue;
            BlockPos reached = baseFedBy(site, new ModuleNode.Id(found.rackAt(), found.bay()));
            if (!Objects.equals(reached, AntennaController.bound(found.stack()))) {
                AntennaController.setBound(level, found.rackAt(), found.bay(), reached);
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
        for (UUID site : List.copyOf(siteWiring.keySet())) {
            removeWires(site, wire -> wire.touchesAntenna(base));
        }
    }

    public List<Wire> wiresOf(UUID site) {
        return ExplicitWiring.read(wiringOf(site));
    }

    public void addWire(UUID site, Wire wire) {
        List<Wire> wires = new ArrayList<>(wiresOf(site));
        if (wires.contains(wire)) return;
        wires.add(wire);
        setWiringOf(site, ExplicitWiring.write(wires));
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
        if (wires.isEmpty()) siteWiring.remove(site);
        else siteWiring.put(site, wires.copy());
        changed();
        if (level == null) return;
        for (Map.Entry<BlockPos, Entry> entry : byPos.entrySet()) {
            if (!site.equals(entry.getValue().site())) continue;
            BlockPos at = entry.getKey();
            if (!level.isLoaded(at)) continue;
            if (level.getBlockEntity(at) instanceof RackBlockEntity rack) {
                level.sendBlockUpdated(at, rack.getBlockState(), rack.getBlockState(),
                        net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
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
        cached = new CachedCircuits(revision, antennaRevision, how, built);
        return built;
    }

    private void changed() {
        revision++;
        setDirty();
    }

    private static boolean sameAs(Entry a, Entry b) {
        if (!Objects.equals(a.site(), b.site()) || a.modules().size() != b.modules().size()) return false;
        for (int i = 0; i < a.modules().size(); i++) {
            Installed x = a.modules().get(i), y = b.modules().get(i);
            if (x.bay() != y.bay() || !ItemStack.isSameItemSameComponents(x.stack(), y.stack())) return false;
        }
        return true;
    }
}
