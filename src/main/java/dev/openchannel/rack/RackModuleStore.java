package dev.openchannel.rack;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.circuit.BayOrderWiring;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuit;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.circuit.SiteWiring;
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

    public static SiteWiring wiring = BayOrderWiring.INSTANCE;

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

    private record CachedCircuits(long revision, SiteWiring wiring, SiteCircuits circuits) {}

    public RackModuleStore() {}

    public static RackModuleStore of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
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
        if (was == null || !sameAs(was, now)) changed();
    }

    public void setSite(BlockPos at, @Nullable UUID site) {
        Entry was = byPos.get(at);
        if (was == null || Objects.equals(was.site(), site)) return;
        byPos.put(at.immutable(), new Entry(site, was.modules()));
        changed();
    }

    public void forget(BlockPos at) {
        if (byPos.remove(at) != null) changed();
    }

    public CompoundTag wiringOf(UUID site) {
        return siteWiring.getOrDefault(site, new CompoundTag()).copy();
    }

    public void setWiringOf(UUID site, CompoundTag wires) {
        if (wires.isEmpty()) siteWiring.remove(site);
        else siteWiring.put(site, wires.copy());
        changed();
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

    public SiteCircuits circuits() {
        SiteWiring how = wiring;
        CachedCircuits had = cached;
        if (had != null && had.revision() == revision && had.wiring() == how) return had.circuits();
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
        bySite.forEach((site, nodes) -> circuits.put(site, SiteCircuit.build(how,
                new SiteWiring.Layout(site, new ArrayList<>(nodes.values()), wiringOf(site)))));
        SiteCircuits built = new SiteCircuits(circuits);
        cached = new CachedCircuits(revision, how, built);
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
