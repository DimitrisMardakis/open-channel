package dev.openchannel.block;

import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.LinkTest;
import dev.openchannel.rack.modules.LinkTester;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.rack.modules.Cipher;
import dev.openchannel.rack.modules.Interceptor;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.world.BlockAnchors;
import dev.openchannel.cable.CableEnds;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.power.ACDevice;
import dev.openchannel.power.ACPowerInput;
import dev.openchannel.rack.BayState;
import dev.openchannel.rack.Controls;
import dev.openchannel.network.LampPayload;
import dev.openchannel.network.ReadoutPayload;
import dev.openchannel.network.WheelsPayload;
import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.ModulePanel;
import dev.openchannel.rack.ModuleStatus;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ExplicitWiring;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.registry.ModBlocks;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public class RackBlockEntity extends BlockEntity implements ACDevice {
    public static final ModelProperty<List<Item>> FITTED = new ModelProperty<>();
    private static final double POWER_FACTOR = 0.9;
    private static final int REGROUP_TICKS = 20;
    private static final int PRESSED = 1;
    private static final double READING_DISTANCE = 8.0;
    private static final int PING_TICKS = 60;
    private static final List<List<Component>> NOTHING_SHOWN = Collections.nCopies(RackBays.COUNT, List.of());
    private static final String TAG_MODULES = "modules";
    private static final String TAG_BAY = "bay";
    private static final String TAG_ITEM = "item";
    private static final String TAG_CLIENT_WIRES = "client_wires";
    private static final String TAG_LAMPS = "lamps";
    private static final String TAG_READOUTS = "readouts";

    private final ACPowerInput power = new ACPowerInput(this, POWER_FACTOR);
    @Nullable
    private RackGroup group;
    @Nullable
    private BlockPos servedBy;
    private long servedUntil;
    private final ItemStack[] modules = emptyBays();
    private List<Wire> clientWires = List.of();
    private int lamps;
    private final int[] pages = new int[RackBays.COUNT];
    private final LinkTest[] linkTests = new LinkTest[RackBays.COUNT];
    private long pingLitUntil = Long.MIN_VALUE;
    private List<List<Component>> readouts = NOTHING_SHOWN;
    private final ScrambleCode[] wheels = noCodes();
    private final Map<ServerPlayer, ScrambleCode[]> readers = new WeakHashMap<>();

    public RackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.RACK_BLOCK_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RackBlockEntity rack) {
        if (rack.group == null || Math.floorMod(level.getGameTime() + HashCommon.mix(pos.asLong()), REGROUP_TICKS) == 0) {
            rack.group = RackGroup.around(level, pos);
            rack.remember();
            rack.runTests();
            rack.refreshPanels();
        }
        if (rack.leads() && rack.server() == null && rack.power.tick()) rack.setChanged();
        if (level instanceof ServerLevel server && rack.powered()) {
            for (int bay = 0; bay < RackBays.COUNT; bay++) {
                if (Interceptor.isInterceptor(rack.modules[bay])) Interceptor.tick(server, rack, bay);
            }
        }
    }

    @Nullable
    public UUID siteId() {
        return siteOf(siteMainframe());
    }

    @Nullable
    private UUID siteOf(@Nullable BlockPos mainframe) {
        return mainframe == null || level == null ? null : MainframeBlock.siteIdAt(level.dimension(), mainframe);
    }

    private void remember() {
        if (!(level instanceof ServerLevel server)) return;
        List<RackModuleStore.Installed> installed = new ArrayList<>();
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (!modules[bay].isEmpty()) installed.add(new RackModuleStore.Installed(bay, modules[bay]));
        }
        RackModuleStore.of(server).remember(worldPosition, siteOf(directMainframe()), installed);
    }

    private void runTests() {
        if (!(level instanceof ServerLevel server)) return;
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (LinkTester.isTester(modules[bay]) && powered()) LinkTester.eachSecond(server, this, bay);
        }
    }

    public LinkTest linkTest(int bay) {
        if (linkTests[bay] == null) linkTests[bay] = new LinkTest();
        return linkTests[bay];
    }

    public boolean pingLit() {
        return level != null && level.getGameTime() < pingLitUntil;
    }

    public void pinged() {
        if (level == null || !powered()) return;
        boolean lit = pingLit();
        pingLitUntil = level.getGameTime() + PING_TICKS;
        if (lit) return;
        level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.6f, 1.5f);
        refreshPanels();
    }

    private void readPanels() {
        lamps = 0;
        readouts = NOTHING_SHOWN;
        if (!(level instanceof ServerLevel server) || !powered()) return;
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (!(modules[bay].getItem() instanceof RackModuleItem module)) continue;
            ModulePanel panel = module.behaviour().panel();
            if (panel == null) continue;
            ModulePanel.Shown shown = panel.of(server, new ModuleNode.Id(worldPosition, bay), modules[bay], pages[bay]);
            lamps |= (shown.lamps() & 0xFF) << (bay * ModuleStatus.BITS);
            if (!shown.lines().isEmpty()) setReadout(bay, shown.lines());
        }
    }

    public void refreshPanels() {
        int lit = lamps;
        List<List<Component>> read = readouts;
        readPanels();
        if (!(level instanceof ServerLevel server)) return;
        ChunkPos chunk = new ChunkPos(worldPosition);
        if (lit != lamps) {
            PacketDistributor.sendToPlayersTrackingChunk(server, chunk, new LampPayload(worldPosition, lamps));
        }
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (read.get(bay).equals(readouts.get(bay))) continue;
            PacketDistributor.sendToPlayersTrackingChunk(server, chunk,
                    new ReadoutPayload(worldPosition, bay, readouts.get(bay)));
        }
        sendWheels();
    }

    private static ScrambleCode[] noCodes() {
        ScrambleCode[] codes = new ScrambleCode[RackBays.COUNT];
        Arrays.fill(codes, ScrambleCode.NONE);
        return codes;
    }

    private void sendWheels() {
        if (!(level instanceof ServerLevel server)) return;
        boolean any = false;
        ScrambleCode[] codes = noCodes();
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (!Scrambler.isScrambler(modules[bay]) && !Cipher.isCipher(modules[bay])) continue;
            any = true;
            codes[bay] = Scrambler.codeOf(server.getServer(), modules[bay]);
        }
        if (!any) {
            readers.clear();
            return;
        }
        readers.keySet().removeIf(player -> player.isRemoved() || player.level() != server || !readable(server, player));
        for (ServerPlayer player : server.players()) {
            if (!readers.containsKey(player) && !readable(server, player)) continue;
            ScrambleCode[] seen = readers.put(player, codes);
            for (int bay = 0; bay < RackBays.COUNT; bay++) {
                if ((!Scrambler.isScrambler(modules[bay]) && !Cipher.isCipher(modules[bay]))
                        || seen != null && seen[bay].equals(codes[bay])) continue;
                PacketDistributor.sendToPlayer(player, new WheelsPayload(worldPosition, bay, codes[bay]));
            }
        }
    }

    private boolean readable(ServerLevel server, ServerPlayer player) {
        return BlockAnchors.within(player, worldPosition, READING_DISTANCE)
                && facesUs(server, player.getEyePosition(), player);
    }

    public boolean facesUs(ServerLevel server, Vec3 eye, Entity looking) {
        return RackFace.visible(server, worldPosition, getBlockState().getValue(RackBlock.FACING), 8, 0, eye, looking);
    }

    public void showWheels(int bay, ScrambleCode code) {
        if (bay >= 0 && bay < RackBays.COUNT) wheels[bay] = code;
    }

    public ScrambleCode wheelsOf(int bay) {
        return wheels[bay];
    }

    private void setReadout(int bay, List<Component> lines) {
        List<List<Component>> now = new ArrayList<>(readouts);
        now.set(bay, List.copyOf(lines));
        readouts = List.copyOf(now);
    }

    public void showReadout(int bay, List<Component> lines) {
        if (bay >= 0 && bay < RackBays.COUNT) setReadout(bay, lines);
    }

    public List<Component> readoutOf(int bay) {
        return readouts.get(bay);
    }

    public void nextPage(int bay) {
        pages[bay]++;
        refreshPanels();
    }

    public void showLamps(int lamps) {
        this.lamps = lamps;
    }

    public int statusOf(int bay) {
        return lamps >>> (bay * ModuleStatus.BITS) & 0xFF;
    }

    public void moduleChanged() {
        setChanged();
        remember();
        readPanels();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            sendWheels();
        }
    }

    public void controlPressed(int bay, int control) {
        if (level != null) level.blockEvent(worldPosition, getBlockState().getBlock(), PRESSED, bay * Controls.MOST + control);
    }

    @Override
    public boolean triggerEvent(int id, int what) {
        if (id != PRESSED) return super.triggerEvent(id, what);
        if (level != null && level.isClientSide) {
            RackBlock.controlPressed.accept(new Controls.Place(worldPosition, what / Controls.MOST, what % Controls.MOST));
        }
        return true;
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
        ItemStack fitted = stack.copyWithCount(1);
        LandlineRack.unbind(fitted);
        modules[RackBays.startFor(clickedBay, ((RackModuleItem) stack.getItem()).size())] = fitted;
        modulesChanged();
        return true;
    }

    public ItemStack removeAt(int bay) {
        int start = moduleCovering(bay);
        if (start < 0) return ItemStack.EMPTY;
        ItemStack taken = modules[start];
        modules[start] = ItemStack.EMPTY;
        pages[start] = 0;
        linkTests[start] = null;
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
        remember();
        readPanels();
        level.sendBlockUpdated(worldPosition, now, now, Block.UPDATE_CLIENTS);
        readers.clear();
        sendWheels();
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
        BlockPos direct = directMainframe();
        if (direct != null || !(level instanceof ServerLevel server)) return direct;
        UUID joined = RackModuleStore.of(server).joinedSiteOf(worldPosition);
        return joined == null ? null : MainframeBlock.positionOf(joined);
    }

    @Nullable
    private BlockPos directMainframe() {
        RackGroup now = group();
        if (now.mainframe() != null || level == null) return now.mainframe();
        if (now.lead().equals(worldPosition)) return servedBy();
        return level.getBlockEntity(now.lead()) instanceof RackBlockEntity lead ? lead.servedBy() : null;
    }

    @Nullable
    private MainframeBlockEntity server() {
        if (level == null) return null;
        BlockPos at = siteMainframe();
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
        if (!(leads() && server() == null)) return 0;
        double modules = 0;
        if (level != null) {
            for (BlockPos at : group().racks()) {
                if (!(level.getBlockEntity(at) instanceof RackBlockEntity rack)) continue;
                for (ItemStack stack : rack.modules()) {
                    if (stack.getItem() instanceof RackModuleItem module) modules += module.behaviour().watts();
                }
            }
        }
        return OpenChannelConfig.rackWatts(group().billed()) + modules;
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
        List<Item> before = fitted();
        Arrays.fill(modules, ItemStack.EMPTY);
        for (Tag raw : tag.getList(TAG_MODULES, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            int bay = entry.getInt(TAG_BAY);
            if (bay < 0 || bay >= RackBays.COUNT) continue;
            modules[bay] = ItemStack.parseOptional(registries, entry.getCompound(TAG_ITEM));
        }
        if (level != null && level.isClientSide && !fitted().equals(before)) {
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
        clientWires = tag.contains(TAG_CLIENT_WIRES)
                ? ExplicitWiring.read(tag.getCompound(TAG_CLIENT_WIRES))
                : List.of();
        if (tag.contains(TAG_LAMPS)) lamps = tag.getInt(TAG_LAMPS);
        if (tag.contains(TAG_READOUTS)) loadReadouts(tag.getCompound(TAG_READOUTS), registries);
        CableEnds.changed(this);
    }

    private List<Item> fitted() {
        return Arrays.stream(modules).map(ItemStack::getItem).toList();
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder().with(FITTED, fitted()).build();
    }

    private void loadReadouts(CompoundTag saved, HolderLookup.Provider registries) {
        readouts = NOTHING_SHOWN;
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            List<Component> lines = new ArrayList<>();
            for (Tag line : saved.getList(Integer.toString(bay), Tag.TAG_STRING)) {
                Component read = Component.Serializer.fromJson(line.getAsString(), registries);
                if (read != null) lines.add(read);
            }
            if (!lines.isEmpty()) setReadout(bay, lines);
        }
    }

    private CompoundTag savedReadouts(HolderLookup.Provider registries) {
        CompoundTag saved = new CompoundTag();
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            if (readouts.get(bay).isEmpty()) continue;
            ListTag lines = new ListTag();
            for (Component line : readouts.get(bay)) {
                lines.add(StringTag.valueOf(Component.Serializer.toJson(line, registries)));
            }
            saved.put(Integer.toString(bay), lines);
        }
        return saved;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        CableEnds.changed(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        CableEnds.changed(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        tag.putInt(TAG_LAMPS, lamps);
        tag.put(TAG_READOUTS, savedReadouts(registries));
        if (level instanceof ServerLevel server) {
            UUID site = siteId();
            RackModuleStore store = RackModuleStore.of(server);
            List<Wire> wires = site != null ? store.wiresOf(site) : store.looseWiresAt(worldPosition);
            if (!wires.isEmpty()) tag.put(TAG_CLIENT_WIRES, ExplicitWiring.write(wires));
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
