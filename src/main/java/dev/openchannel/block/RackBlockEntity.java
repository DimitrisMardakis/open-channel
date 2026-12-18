package dev.openchannel.block;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.power.ACDevice;
import dev.openchannel.power.ACPowerInput;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

public class RackBlockEntity extends BlockEntity implements ACDevice {
    private static final double POWER_FACTOR = 0.9;
    private static final int REGROUP_TICKS = 20;

    private final ACPowerInput power = new ACPowerInput(this, POWER_FACTOR);
    @Nullable
    private RackGroup group;
    @Nullable
    private BlockPos servedBy;
    private long servedUntil;

    public RackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.RACK_BLOCK_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RackBlockEntity rack) {
        if (rack.group == null || level.getGameTime() % REGROUP_TICKS == 0) rack.group = RackGroup.around(level, pos);
        if (rack.leads() && rack.server() == null && rack.power.tick()) rack.setChanged();
    }

    public RackGroup group() {
        if (group == null && level != null) group = RackGroup.around(level, worldPosition);
        return group == null ? new RackGroup(java.util.Set.of(worldPosition), worldPosition, null) : group;
    }

    void serveFrom(BlockPos mainframe, long until) {
        servedBy = mainframe.immutable();
        servedUntil = until;
    }

    @Nullable
    BlockPos servedBy() {
        return level != null && servedBy != null && level.getGameTime() <= servedUntil ? servedBy : null;
    }

    @Nullable
    BlockPos siteMainframe() {
        RackGroup now = group();
        if (now.mainframe() != null || level == null) return now.mainframe();
        if (now.lead().equals(worldPosition)) return servedBy();
        return level.getBlockEntity(now.lead()) instanceof RackBlockEntity lead ? lead.servedBy() : null;
    }

    @Nullable
    private MainframeBlockEntity server() {
        if (level == null) return null;
        RackGroup now = group();
        BlockPos at = now.mainframe();
        if (at == null) {
            RackBlockEntity lead = now.lead().equals(worldPosition) ? this
                    : level.getBlockEntity(now.lead()) instanceof RackBlockEntity other ? other : null;
            at = lead == null ? null : lead.servedBy();
        }
        if (at == null || !level.isLoaded(at)) return null;
        return level.getBlockEntity(at) instanceof MainframeBlockEntity mainframe ? mainframe : null;
    }

    private boolean leads() {
        RackGroup now = group();
        return now.mainframe() == null && now.lead().equals(worldPosition);
    }

    public boolean powered() {
        RackGroup now = group();
        if (level == null) return power.powered();
        MainframeBlockEntity mainframe = server();
        if (mainframe != null) return mainframe.powered();
        if (now.mainframe() != null) return false;
        if (now.lead().equals(worldPosition)) return power.powered();
        return level.getBlockEntity(now.lead()) instanceof RackBlockEntity lead && lead.power.powered();
    }

    @Override
    public IEnergyStorage energyInput() {
        RackGroup now = group();
        MainframeBlockEntity mainframe = server();
        if (mainframe != null) return mainframe.energyInput();
        if (level != null && !now.lead().equals(worldPosition)
                && level.getBlockEntity(now.lead()) instanceof RackBlockEntity lead) {
            return lead.power.energy();
        }
        return power.energy();
    }

    @Override
    public ACPowerInput power() {
        return power;
    }

    @Override
    public double requestedWatts() {
        return leads() && server() == null ? OpenChannelConfig.rackWatts(group().billed()) : 0;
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
    }
}
