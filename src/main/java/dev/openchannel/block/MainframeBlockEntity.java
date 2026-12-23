package dev.openchannel.block;

import dev.openchannel.compat.PowerGridSupport;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.power.ACDevice;
import dev.openchannel.power.ACPowerInput;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class MainframeBlockEntity extends BlockEntity implements ACDevice {
    private static final double POWER_FACTOR = 0.9;
    private static final int RECOUNT_TICKS = 20;
    private static final String TAG_PANEL = "panel";

    private final ACPowerInput power = new ACPowerInput(this, POWER_FACTOR);
    private int racks = -1;
    private int wiredRacks;
    private int antennas;
    private double antennaWatts;
    private MainframeFront.Panel panel = MainframeFront.Panel.DARK;

    public MainframeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MAINFRAME_BLOCK_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MainframeBlockEntity mainframe) {
        boolean first = !mainframe.counted(), was = mainframe.powered();
        boolean recount = first || level.getGameTime() % RECOUNT_TICKS == 0;
        if (recount) {
            mainframe.racks = MainframeBlock.racksAt(level, pos);
            if (level instanceof ServerLevel server) {
                mainframe.findWiredRacks(server);
                mainframe.countAntennas(server);
                if (first) AntennaStore.of(server).siteChanged();
            }
        }
        if (mainframe.power.tick()) mainframe.setChanged();
        if ((recount || was != mainframe.powered()) && level instanceof ServerLevel server) mainframe.refreshPanel(server);
    }

    private void refreshPanel(ServerLevel level) {
        int limit = OpenChannelConfig.rackCapacity(), all = Math.min(limit, Math.max(0, racks) + wiredRacks + joinedRacks());
        UUID site = MainframeBlock.siteIdAt(level.dimension(), worldPosition);
        MainframeFront.Panel now = new MainframeFront.Panel(powered(), all, limit,
                PowerGridSupport.isEnabled() ? (int) Math.round(requestedWatts()) : 0,
                powered() && antennas > all ? Math.max(0, AntennaStore.of(level).runningOn(site) - all) : 0,
                powered() && all >= limit && MainframeBlock.overLimit(level, worldPosition, wiredRacks + joinedRacks()));
        if (now.equals(panel)) return;
        panel = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public MainframeFront.Panel panel() {
        return panel;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put(TAG_PANEL, panel.save());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private void findWiredRacks(ServerLevel level) {
        int found = 0;
        if (PowerGridSupport.isEnabled()) {
            Set<BlockPos> site = new HashSet<>(MainframeBlock.localRacks(level, worldPosition));
            site.add(worldPosition);
            Set<BlockPos> ports = Set.copyOf(site);
            int room = OpenChannelConfig.rackCapacity() - racks;
            while (!ports.isEmpty() && found < room) {
                Set<BlockPos> next = new HashSet<>();
                for (BlockPos at : PowerGridSupport.wiredTo(level, ports)) {
                    if (site.contains(at) || !(level.getBlockEntity(at) instanceof RackBlockEntity rack)) continue;
                    RackGroup group = rack.group();
                    if (group.mainframe() != null || joinedElsewhere(level, at)) continue;
                    site.addAll(group.racks());
                    if (!(level.getBlockEntity(group.lead()) instanceof RackBlockEntity lead)) continue;
                    BlockPos other = lead.servedBy();
                    if (other != null && !other.equals(worldPosition)) continue;
                    lead.serveFrom(worldPosition, level.getGameTime() + RECOUNT_TICKS * 2L + 5);
                    found += group.size();
                    next.addAll(group.racks());
                }
                ports = next;
            }
            found = Math.min(found, Math.max(0, room));
        }
        if (found != wiredRacks) {
            wiredRacks = found;
            Landline.networkChangedAt(level, worldPosition);
        }
    }

    private boolean joinedElsewhere(ServerLevel level, BlockPos rack) {
        UUID joined = RackModuleStore.of(level).joinedSiteOf(rack);
        return joined != null && !joined.equals(MainframeBlock.siteIdAt(level.dimension(), worldPosition));
    }

    private void countAntennas(ServerLevel level) {
        UUID site = MainframeBlock.siteIdAt(level.dimension(), worldPosition);
        antennas = AntennaStore.of(level).wiredTo(site);
        antennaWatts = AntennaStore.of(level).wattsWiredTo(site);
    }

    public boolean counted() {
        return racks >= 0;
    }

    public int antennas() {
        return antennas;
    }

    public int wiredRacks() {
        return wiredRacks;
    }

    public int joinedRacks() {
        return level instanceof ServerLevel server
                ? RackModuleStore.of(server).joinedTo(MainframeBlock.siteIdAt(server.dimension(), worldPosition)) : 0;
    }

    public boolean powered() {
        return power.powered();
    }

    @Override
    public ACPowerInput power() {
        return power;
    }

    @Override
    public double requestedWatts() {
        double modules = level instanceof ServerLevel server
                ? RackModuleStore.of(server).moduleWatts(MainframeBlock.siteIdAt(server.dimension(), worldPosition))
                : 0;
        double antennaPower = antennaWatts;
        if (level instanceof ServerLevel server) {
            UUID site = MainframeBlock.siteIdAt(server.dimension(), worldPosition);
            if (RackModuleStore.of(server).hasActiveRsa(site)) antennaPower *= 2.0;
        }
        return OpenChannelConfig.mainframeWatts(Math.max(0, racks) + wiredRacks + joinedRacks())
                + antennaPower + modules;
    }

    @Override
    public void onPowerChanged(boolean powered) {
        if (level != null) Landline.networkChangedAt(level, worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        power.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        power.load(tag);
        if (tag.contains(TAG_PANEL)) panel = MainframeFront.Panel.load(tag.getCompound(TAG_PANEL));
    }
}
