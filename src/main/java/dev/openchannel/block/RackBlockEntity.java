package dev.openchannel.block;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.power.ACDevice;
import dev.openchannel.power.ACPowerInput;
import dev.openchannel.rack.BayState;
import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ExplicitWiring;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class RackBlockEntity extends BlockEntity implements ACDevice {
    private static final double POWER_FACTOR = 0.9;
    private static final int REGROUP_TICKS = 20;
    private static final String TAG_MODULES = "modules";
    private static final String TAG_BAY = "bay";
    private static final String TAG_ITEM = "item";
    private static final String TAG_CLIENT_WIRES = "client_wires";

    private final ACPowerInput power = new ACPowerInput(this, POWER_FACTOR);
    @Nullable
    private RackGroup group;
    @Nullable
    private BlockPos servedBy;
    private long servedUntil;
    private final ItemStack[] modules = emptyBays();
    private List<Wire> clientWires = List.of();

    public RackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.RACK_BLOCK_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RackBlockEntity rack) {
        if (rack.group == null || level.getGameTime() % REGROUP_TICKS == 0) {
            rack.group = RackGroup.around(level, pos);
            rack.remember();
        }
        if (rack.leads() && rack.server() == null && rack.power.tick()) rack.setChanged();
    }

    @Nullable
    public UUID siteId() {
        BlockPos mainframe = siteMainframe();
        return mainframe == null || level == null ? null : MainframeBlock.siteIdAt(level.dimension(), mainframe);
    }

    private void remember() {
        if (!(level instanceof ServerLevel server)) return;
        List<RackModuleStore.Installed> installed = new ArrayList<>();
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (!modules[bay].isEmpty()) installed.add(new RackModuleStore.Installed(bay, modules[bay]));
        }
        RackModuleStore.of(server).remember(worldPosition, siteId(), installed);
    }

    public void moduleChanged() {
        setChanged();
        remember();
    }

    public RackGroup group() {
        if (group == null && level != null) group = RackGroup.around(level, worldPosition);
        return group == null ? new RackGroup(java.util.Set.of(worldPosition), worldPosition, null) : group;
    }

    private static ItemStack[] emptyBays() {
        ItemStack[] bays = new ItemStack[RackBays.COUNT];
        Arrays.fill(bays, ItemStack.EMPTY);
        return bays;
    }

    public ItemStack moduleAt(int start) {
        return modules[start];
    }

    public List<ItemStack> modules() {
        List<ItemStack> all = new ArrayList<>();
        for (ItemStack module : modules) {
            if (!module.isEmpty()) all.add(module);
        }
        return all;
    }

    public List<Wire> clientWires() {
        return clientWires;
    }

    public ModuleChain chain() {
        return ModuleChain.of(modules());
    }

    public int moduleCovering(int bay) {
        for (int start = 0; start <= bay; start++) {
            if (modules[start].getItem() instanceof RackModuleItem module
                    && bay <= RackBays.lowest(start, module.size())) {
                return start;
            }
        }
        return -1;
    }

    public boolean fits(int clickedBay, ItemStack stack) {
        if (!(stack.getItem() instanceof RackModuleItem module)) return false;
        int start = RackBays.startFor(clickedBay, module.size());
        for (int bay = start; bay <= RackBays.lowest(start, module.size()); bay++) {
            if (moduleCovering(bay) >= 0) return false;
        }
        return true;
    }

    public boolean insert(int clickedBay, ItemStack stack) {
        if (!fits(clickedBay, stack)) return false;
        modules[RackBays.startFor(clickedBay, ((RackModuleItem) stack.getItem()).size())] = stack.copyWithCount(1);
        modulesChanged();
        return true;
    }

    public ItemStack removeAt(int bay) {
        int start = moduleCovering(bay);
        if (start < 0) return ItemStack.EMPTY;
        ItemStack taken = modules[start];
        modules[start] = ItemStack.EMPTY;
        modulesChanged();
        return taken;
    }

    private BlockState withBays(BlockState state) {
        BayState[] bays = new BayState[RackBays.COUNT];
        Arrays.fill(bays, BayState.EMPTY);
        for (int start = 0; start < RackBays.COUNT; start++) {
            if (!(modules[start].getItem() instanceof RackModuleItem module)) continue;
            bays[start] = module.size().startState();
            for (int bay = start + 1; bay <= RackBays.lowest(start, module.size()); bay++) bays[bay] = BayState.COVERED;
        }
        for (int bay = 0; bay < RackBays.COUNT; bay++) state = state.setValue(RackBlock.BAYS.get(bay), bays[bay]);
        return state;
    }

    private void modulesChanged() {
        setChanged();
        if (level == null || level.isClientSide) return;
        BlockState now = withBays(getBlockState());
        level.setBlock(worldPosition, now, Block.UPDATE_ALL);
        level.sendBlockUpdated(worldPosition, now, now, Block.UPDATE_CLIENTS);
        remember();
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
        saveModules(tag, registries);
    }

    private void saveModules(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (modules[bay].isEmpty()) continue;
            CompoundTag entry = new CompoundTag();
            entry.putInt(TAG_BAY, bay);
            entry.put(TAG_ITEM, modules[bay].save(registries));
            list.add(entry);
        }
        tag.put(TAG_MODULES, list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        power.load(tag);
        Arrays.fill(modules, ItemStack.EMPTY);
        for (Tag raw : tag.getList(TAG_MODULES, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            int bay = entry.getInt(TAG_BAY);
            if (bay < 0 || bay >= RackBays.COUNT) continue;
            modules[bay] = ItemStack.parseOptional(registries, entry.getCompound(TAG_ITEM));
        }
        clientWires = tag.contains(TAG_CLIENT_WIRES)
                ? ExplicitWiring.read(tag.getCompound(TAG_CLIENT_WIRES))
                : List.of();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        if (level instanceof ServerLevel server) {
            UUID site = siteId();
            if (site != null) {
                tag.put(TAG_CLIENT_WIRES, ExplicitWiring.write(RackModuleStore.of(server).wiresOf(site)));
            }
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
