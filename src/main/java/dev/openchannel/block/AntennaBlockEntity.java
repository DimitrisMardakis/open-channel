package dev.openchannel.block;

import dev.openchannel.compat.PowerGridSupport;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.power.ACDevice;
import dev.openchannel.power.ACPowerInput;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMode;
import dev.openchannel.signal.Feeder;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.TreeSet;
import java.util.UUID;

public class AntennaBlockEntity extends BlockEntity implements ACDevice {
    private static final double POWER_FACTOR = 0.8;
    private static final int RELINK_TICKS = 20;

    private static final String TAG_FREQUENCIES = "frequencies";
    private static final String TAG_EVERYTHING = "everything";
    private static final String TAG_BLOCKED = "blocked";
    public static final int MOST_ENTRIES = 64;
    private static final String TAG_MAST = "mast";
    private static final String TAG_FEEDER = "feeder";
    private static final String TAG_SITE = "site";
    private static final String TAG_LANDLINE = "landline";
    private static final String TAG_RUN = "run";
    private static final String TAG_DUPLEXER = "duplexer";
    private static final String TAG_PANELS = "panels";
    private static final String TAG_AIM = "aim_at";
    private static final String TAG_AIMS = "aims";
    private static final String TAG_NAME = "name";
    private static final String TAG_MODE = "mode";
    private static final String TAG_OWNER = "owner";
    private static final String TAG_TRUSTED = "trusted";
    private static final String TAG_KEY = "key";
    private static final String TAG_LOCKED = "locked";
    public static final int NAME_LIMIT = 32;
    public static final int KEY_LIMIT = 32;

    private final Set<Frequency> frequencies = new TreeSet<>();
    private final Set<Frequency> blocked = new TreeSet<>();
    private boolean everything = true;
    private int mastBlocks;
    private Feeder feeder = Feeder.NONE;
    @Nullable
    private Antenna.Cabled cabled;
    private boolean duplexed;
    private List<AntennaMast.MountedPanel> panels = List.of();
    private final List<UUID> aims = new java.util.ArrayList<>();
    private String name = "";
    private AntennaMode mode = AntennaMode.RELAYING;
    @Nullable
    private UUID owner;
    private final Set<UUID> trusted = new LinkedHashSet<>();
    private String key = "";
    private boolean locked;
    private final ACPowerInput power = new ACPowerInput(this, POWER_FACTOR);

    public AntennaBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.ANTENNA_BLOCK_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, AntennaBlockEntity antenna) {
        if (!(level instanceof ServerLevel server)) return;
        if (PowerGridSupport.isEnabled() && Math.floorMod(level.getGameTime() + pos.hashCode(), RELINK_TICKS) == 0) {
            antenna.relinkIfCableChanged();
        }
        if (antenna.cabled == null && antenna.power.tick()) antenna.setChanged();
        Boolean on = antenna.on();
        AntennaStore store = AntennaStore.of(server);
        if (on != null && store.powered(pos) != on) store.setPowered(pos, on);
    }

    private void relinkIfCableChanged() {
        if (level == null) return;
        if (level instanceof ServerLevel debugLevel) dev.openchannel.OpenChannel.LOGGER.info("DEBUGCABLE antenna {} cabled={} trace={} wired={}",
                worldPosition, cabled, Landline.traceFrom(level, level.dimension(), worldPosition),
                PowerGridSupport.wiredTo(debugLevel, java.util.Set.of(worldPosition)));
        if (!java.util.Objects.equals(Landline.traceFrom(level, level.dimension(), worldPosition), cabled)) remeasure();
    }

    @Nullable
    private Boolean on() {
        if (!PowerGridSupport.isEnabled() || level == null) return true;
        if (cabled == null) return power.powered();
        BlockPos mainframe = MainframeBlock.positionOf(cabled.siteId());
        if (!level.isLoaded(mainframe)) return null;
        return level.getBlockEntity(mainframe) instanceof MainframeBlockEntity cabinet && cabinet.powered();
    }

    @Override
    public ACPowerInput power() {
        return power;
    }

    @Override
    public double requestedWatts() {
        return cabled == null ? OpenChannelConfig.antennaWatts(mastBlocks) : 0;
    }

    @Override
    public IEnergyStorage energyInput() {
        if (cabled != null && level != null) {
            BlockPos mainframe = MainframeBlock.positionOf(cabled.siteId());
            if (level.isLoaded(mainframe) && level.getBlockEntity(mainframe) instanceof MainframeBlockEntity cabinet) {
                return cabinet.energyInput();
            }
        }
        return power.energy();
    }

    @Nullable
    private AntennaStore.SiteList siteList() {
        if (cabled == null || !(level instanceof ServerLevel server)) return null;
        return AntennaStore.of(server).siteList(cabled.siteId(), frequencies, blocked, everything);
    }

    public boolean sharesSiteList() {
        return siteList() != null;
    }

    private Set<Frequency> allowedSet() {
        AntennaStore.SiteList shared = siteList();
        return shared == null ? frequencies : shared.allowed();
    }

    private Set<Frequency> blockedSet() {
        AntennaStore.SiteList shared = siteList();
        return shared == null ? blocked : shared.blocked();
    }

    private void listChanged() {
        if (siteList() != null && level instanceof ServerLevel server) AntennaStore.of(server).siteListChanged();
        changed();
    }

    private void leaveSite(@Nullable Antenna.Cabled wired) {
        if (cabled == null || (wired != null && wired.siteId().equals(cabled.siteId()))) return;
        AntennaStore.SiteList shared = siteList();
        if (shared == null) return;
        frequencies.clear();
        frequencies.addAll(shared.allowed());
        blocked.clear();
        blocked.addAll(shared.blocked());
        everything = shared.everything();
    }

    public Set<Frequency> frequencies() {
        return Set.copyOf(allowedSet());
    }

    public Set<Frequency> blocked() {
        return Set.copyOf(blockedSet());
    }

    public enum Put { DONE, ALREADY_LISTED, FULL }

    public Put put(@Nullable Frequency replacing, Frequency now) {
        Set<Frequency> allowed = allowedSet(), refused = blockedSet();
        if (now.equals(replacing)) return Put.DONE;
        if (allowed.contains(now) || refused.contains(now)) return Put.ALREADY_LISTED;
        boolean listed = replacing != null && (allowed.contains(replacing) || refused.contains(replacing));
        if (!listed && allowed.size() + refused.size() >= MOST_ENTRIES) return Put.FULL;
        boolean block = listed && refused.remove(replacing);
        if (listed) allowed.remove(replacing);
        (block ? refused : allowed).add(now);
        listChanged();
        return Put.DONE;
    }

    public void removeEntry(Frequency frequency) {
        Set<Frequency> allowed = allowedSet(), refused = blockedSet();
        if (allowed.remove(frequency) | refused.remove(frequency)) listChanged();
    }

    public void setBlocked(Frequency frequency, boolean block) {
        Set<Frequency> allowed = allowedSet(), refused = blockedSet();
        Set<Frequency> from = block ? allowed : refused, to = block ? refused : allowed;
        if (from.remove(frequency)) {
            to.add(frequency);
            listChanged();
        }
    }

    public boolean passesEverything() {
        AntennaStore.SiteList shared = siteList();
        return shared == null ? everything : shared.everything();
    }

    public int mastBlocks() {
        return mastBlocks;
    }

    public Feeder feeder() {
        return feeder;
    }

    @Nullable
    public Antenna.Cabled cabled() {
        return cabled;
    }

    public boolean duplexed() {
        return duplexed;
    }

    public List<AntennaMast.MountedPanel> panels() {
        return panels;
    }

    public List<UUID> aims() {
        return List.copyOf(aims);
    }

    public void toggleAim(@Nullable UUID target) {
        if (target == null) {
            if (aims.isEmpty()) return;
            aims.clear();
        } else if (!aims.remove(target)) {
            if (aims.size() >= panels.size()) return;
            aims.add(target);
        }
        setChanged();
    }

    private void keepAimsToPanels() {
        while (aims.size() > panels.size()) aims.removeLast();
    }

    public String antennaName() {
        return name;
    }

    public AntennaMode mode() {
        return mode;
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public Set<UUID> trusted() {
        return Set.copyOf(trusted);
    }

    public String key() {
        return key;
    }

    public boolean locked() {
        return locked;
    }

    public boolean mayChange(UUID player) {
        if (!locked || owner == null) return true;
        return owner.equals(player) || trusted.contains(player);
    }

    public void claimIfUnowned(UUID player) {
        if (owner == null) {
            owner = player;
            changed();
        }
    }

    public void setAntennaName(String name) {
        this.name = name.length() > NAME_LIMIT ? name.substring(0, NAME_LIMIT) : name;
        changed();
    }

    public void setMode(AntennaMode mode) {
        this.mode = mode;
        changed();
    }

    public void setKey(String key) {
        this.key = key.length() > KEY_LIMIT ? key.substring(0, KEY_LIMIT) : key;
        changed();
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
        changed();
    }

    public boolean toggleTrusted(UUID player) {
        boolean added = trusted.add(player);
        if (!added) trusted.remove(player);
        changed();
        return added;
    }

    public void setPassesEverything(boolean everything) {
        AntennaStore.SiteList shared = siteList();
        if (shared != null) shared.setEverything(everything);
        else this.everything = everything;
        listChanged();
    }

    public void remeasure() {
        if (level == null || level.isClientSide) return;
        AntennaMast.Measure now = AntennaMast.measure(level, worldPosition);
        Antenna.Cabled wired = Landline.traceFrom(level, level.dimension(), worldPosition);
        boolean filters = DuplexerBlock.beside(level, worldPosition);
        if (now.counted() != mastBlocks || now.feeder() != feeder || !java.util.Objects.equals(wired, cabled)
                || filters != duplexed || !now.panels().equals(panels)) {
            mastBlocks = now.counted();
            feeder = now.feeder();
            leaveSite(wired);
            cabled = wired;
            duplexed = filters;
            panels = now.panels();
            keepAimsToPanels();
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        write();
    }

    public void remeasureIfMoved() {
        if (level == null || level.isClientSide) return;
        AntennaMast.Measure now = AntennaMast.measure(level, worldPosition);
        Antenna.Cabled wired = Landline.traceFrom(level, level.dimension(), worldPosition);
        boolean filters = DuplexerBlock.beside(level, worldPosition);
        if (now.counted() == mastBlocks && now.feeder() == feeder && java.util.Objects.equals(wired, cabled)
                && filters == duplexed && now.panels().equals(panels)) return;
        mastBlocks = now.counted();
        feeder = now.feeder();
        leaveSite(wired);
        cabled = wired;
        duplexed = filters;
        panels = now.panels();
        keepAimsToPanels();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        write();
    }

    private void write() {
        if (level instanceof ServerLevel server) {
            AntennaStore.of(server).remember(worldPosition, name, mode, owner, mastBlocks, feeder, cabled, duplexed,
                    panels, frequencies, blocked, everything);
        }
    }

    private void erase() {
        if (level instanceof ServerLevel server) AntennaStore.of(server).forget(worldPosition);
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            write();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) remeasure();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        erase();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        power.save(tag);
        int[] out = new int[frequencies.size()];
        int i = 0;
        for (Frequency frequency : frequencies) out[i++] = frequency.hundredths();
        tag.putIntArray(TAG_FREQUENCIES, out);
        tag.putIntArray(TAG_BLOCKED, blocked.stream().mapToInt(Frequency::hundredths).toArray());
        tag.putBoolean(TAG_EVERYTHING, everything);
        tag.putInt(TAG_MAST, mastBlocks);
        tag.putString(TAG_FEEDER, feeder.id());
        if (cabled != null) {
            tag.putUUID(TAG_SITE, cabled.siteId());
            tag.putString(TAG_LANDLINE, cabled.cable().id());
            tag.putInt(TAG_RUN, cabled.runBlocks());
        }
        tag.putBoolean(TAG_DUPLEXER, duplexed);
        tag.putIntArray(TAG_PANELS, AntennaMast.packed(panels));
        if (!aims.isEmpty()) {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (UUID one : aims) list.add(net.minecraft.nbt.NbtUtils.createUUID(one));
            tag.put(TAG_AIMS, list);
        }
        tag.putString(TAG_NAME, name);
        tag.putString(TAG_MODE, mode.name());
        tag.putString(TAG_KEY, key);
        tag.putBoolean(TAG_LOCKED, locked);
        if (owner != null) tag.putUUID(TAG_OWNER, owner);
        if (!trusted.isEmpty()) {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (UUID one : trusted) list.add(net.minecraft.nbt.NbtUtils.createUUID(one));
            tag.put(TAG_TRUSTED, list);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        power.load(tag);
        frequencies.clear();
        for (int hundredths : tag.getIntArray(TAG_FREQUENCIES)) {
            if (hundredths >= 0) frequencies.add(Frequency.ofHundredths(hundredths));
        }
        blocked.clear();
        for (int hundredths : tag.getIntArray(TAG_BLOCKED)) {
            if (hundredths >= 0) blocked.add(Frequency.ofHundredths(hundredths));
        }
        frequencies.removeAll(blocked);
        everything = !tag.contains(TAG_EVERYTHING) || tag.getBoolean(TAG_EVERYTHING);
        mastBlocks = Math.max(0, tag.getInt(TAG_MAST));
        feeder = Feeder.byId(tag.getString(TAG_FEEDER));
        cabled = tag.hasUUID(TAG_SITE)
                ? new Antenna.Cabled(tag.getUUID(TAG_SITE), Feeder.byId(tag.getString(TAG_LANDLINE)),
                        tag.getInt(TAG_RUN))
                : null;
        duplexed = tag.getBoolean(TAG_DUPLEXER);
        panels = AntennaMast.unpacked(tag.getIntArray(TAG_PANELS));
        aims.clear();
        for (net.minecraft.nbt.Tag one : tag.getList(TAG_AIMS, net.minecraft.nbt.Tag.TAG_INT_ARRAY)) {
            aims.add(net.minecraft.nbt.NbtUtils.loadUUID(one));
        }
        if (aims.isEmpty() && tag.hasUUID(TAG_AIM)) aims.add(tag.getUUID(TAG_AIM));
        name = tag.getString(TAG_NAME);
        mode = AntennaMode.RELAYING;
        for (AntennaMode one : AntennaMode.values()) {
            if (one.name().equals(tag.getString(TAG_MODE))) mode = one;
        }
        key = tag.getString(TAG_KEY);
        locked = tag.getBoolean(TAG_LOCKED);
        owner = tag.hasUUID(TAG_OWNER) ? tag.getUUID(TAG_OWNER) : null;
        trusted.clear();
        for (net.minecraft.nbt.Tag one : tag.getList(TAG_TRUSTED, net.minecraft.nbt.Tag.TAG_INT_ARRAY)) {
            trusted.add(net.minecraft.nbt.NbtUtils.loadUUID(one));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
