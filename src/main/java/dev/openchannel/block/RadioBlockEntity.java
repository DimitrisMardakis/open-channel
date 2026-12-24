package dev.openchannel.block;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.network.WheelsPayload;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.RackFace;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.PlacedHearing;
import dev.openchannel.radio.RadioFront;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioState;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.world.BlockAnchors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public class RadioBlockEntity extends BlockEntity implements RadioState {
    private static final String TAG_ID = "radio_id";
    private static final String TAG_FREQUENCY = "frequency";
    private static final String TAG_PRESETS = "presets";
    private static final String TAG_ON = "on";
    private static final String TAG_OWNER = "owner";
    private static final String TAG_CODE = "sealed_code";
    private static final String TAG_ACTIVE = "active_preset";
    private static final String TAG_VOLUME = "volume";
    private static final String TAG_HEARING = "hearing";
    private static final int PRESSED = 1;
    private static final int HEARS = 2;
    private static final int CHECK_TICKS = 20;
    private static final double READING_DISTANCE = 8.0;

    @Nullable
    private UUID radioId;
    @Nullable
    private UUID owner;
    private Frequency frequency = Frequency.ofHundredths(0);
    private RadioPresets presets = RadioPresets.EMPTY;
    private boolean on;
    @Nullable
    private UUID sealedCode;
    private int activePreset = -1;
    private int volume = RadioFront.VOLUME_STEPS;
    private int hearing;
    private ScrambleCode shownCode = ScrambleCode.NONE;
    private final Map<ServerPlayer, ScrambleCode> readers = new WeakHashMap<>();

    public RadioBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.RADIO_BLOCK_ENTITY.get(), pos, state);
    }

    public void placedBy(UUID player) {
        owner = player;
        setChanged();
    }

    public boolean belongsTo(UUID player) {
        return player.equals(owner);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RadioBlockEntity radio) {
        if (level.getGameTime() % CHECK_TICKS != 0) return;
        radio.listen();
        radio.sendWheels();
    }

    private void listen() {
        if (level == null || radioId == null) return;
        int now = on ? PlacedHearing.of(radioId, level.getGameTime()) : PlacedHearing.NOTHING;
        if (now == hearing) return;
        hearing = now;
        level.blockEvent(worldPosition, getBlockState().getBlock(), HEARS, now);
    }

    private void sendWheels() {
        if (!(level instanceof ServerLevel server)) return;
        ScrambleCode code = ScrambleSeal.of(server.getServer()).open(sealedCode);
        readers.keySet().removeIf(player -> player.isRemoved() || player.level() != server || !readable(server, player));
        for (ServerPlayer player : server.players()) {
            if (!readers.containsKey(player) && !readable(server, player)) continue;
            if (code.equals(readers.put(player, code))) continue;
            PacketDistributor.sendToPlayer(player, new WheelsPayload(worldPosition, 0, code));
        }
    }

    private boolean readable(ServerLevel server, ServerPlayer player) {
        return BlockAnchors.within(player, worldPosition, READING_DISTANCE)
                && showsCodeTo(server, player.getEyePosition(), player);
    }

    public boolean showsCodeTo(ServerLevel server, Vec3 eye, Entity looking) {
        return RackFace.visible(server, worldPosition, getBlockState().getValue(RadioBlock.FACING).getOpposite(),
                RadioFront.WHEEL_V, RadioFront.OUT, eye, looking);
    }

    public ScrambleCode shownCode() {
        return shownCode;
    }

    public void showCode(ScrambleCode code) {
        shownCode = code;
    }

    public boolean turnWheel(int wheel, int steps) {
        if (!(level instanceof ServerLevel server)) return false;
        ScrambleSeal seal = ScrambleSeal.of(server.getServer());
        ScrambleCode was = seal.open(sealedCode), now = was.turned(wheel, steps);
        if (now.equals(was)) return false;
        setSealedCode(seal.close(now));
        sendWheels();
        return true;
    }

    public int hearing() {
        return on ? hearing : PlacedHearing.NOTHING;
    }

    public Frequency frequency() {
        return OpenChannelConfig.bandOrDefault().clamp(frequency);
    }

    public int activePreset() {
        return RadioPresets.isValidSlot(activePreset) ? activePreset : Math.max(0, presets.indexOf(frequency));
    }

    public boolean choosePreset(int slot) {
        int active = activePreset();
        if (slot == active || !RadioPresets.isValidSlot(slot)) return slot == active;
        Frequency was = frequency();
        frequency = presets.get(slot).map(OpenChannelConfig.bandOrDefault()::clamp).orElse(was);
        presets = presets.with(active, was).with(slot, frequency);
        activePreset = slot;
        changed();
        return true;
    }

    public int volumeSteps() {
        return volume;
    }

    public boolean setVolumeSteps(int steps) {
        int now = Math.clamp(steps, 0, RadioFront.VOLUME_STEPS);
        if (now == volume) return false;
        volume = now;
        changed();
        return true;
    }

    public void controlPressed(int control) {
        if (level != null) level.blockEvent(worldPosition, getBlockState().getBlock(), PRESSED, control);
    }

    @Override
    public boolean triggerEvent(int id, int what) {
        if (id == HEARS) hearing = what;
        else if (id != PRESSED) return super.triggerEvent(id, what);
        else if (level != null && level.isClientSide) {
            RadioBlock.controlPressed.accept(new Controls.Place(worldPosition, 0, what));
        }
        return true;
    }

    @Nullable
    public UUID radioId() {
        return radioId;
    }

    void assignNewId() {
        radioId = UUID.randomUUID();
    }

    void flushChange() {
        changed();
    }

    @Override
    public Frequency storedFrequency() {
        return frequency;
    }

    @Override
    public void setFrequency(Frequency frequency) {
        int active = activePreset();
        this.frequency = frequency;
        presets = presets.with(active, frequency);
        activePreset = active;
        changed();
    }

    @Override
    public RadioPresets presets() {
        return presets;
    }

    @Override
    public void setPresets(RadioPresets presets) {
        this.presets = presets;
        changed();
    }

    @Override
    public boolean isOn() {
        return on;
    }

    @Override
    public void setOn(boolean on) {
        this.on = on;
        changed();
    }

    @Override
    @Nullable
    public UUID sealedCode() {
        return sealedCode;
    }

    @Override
    public void setSealedCode(@Nullable UUID sealed) {
        sealedCode = sealed;
        changed();
    }

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel) BlockRadioRegistry.volumeChanged(this);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) BlockRadioRegistry.register(this);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel) BlockRadioRegistry.unregister(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel) BlockRadioRegistry.unregister(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (radioId != null) tag.putUUID(TAG_ID, radioId);
        if (owner != null) tag.putUUID(TAG_OWNER, owner);
        tag.putInt(TAG_FREQUENCY, frequency.hundredths());
        RadioPresets.CODEC.encodeStart(NbtOps.INSTANCE, presets).ifSuccess(value -> tag.put(TAG_PRESETS, value));
        tag.putBoolean(TAG_ON, on);
        if (sealedCode != null) tag.putUUID(TAG_CODE, sealedCode);
        tag.putInt(TAG_ACTIVE, activePreset);
        tag.putInt(TAG_VOLUME, volume);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        radioId = tag.hasUUID(TAG_ID) ? tag.getUUID(TAG_ID) : null;
        owner = tag.hasUUID(TAG_OWNER) ? tag.getUUID(TAG_OWNER) : null;
        frequency = Frequency.ofHundredths(Math.max(0, tag.getInt(TAG_FREQUENCY)));
        presets = tag.contains(TAG_PRESETS)
                ? RadioPresets.CODEC.parse(NbtOps.INSTANCE, tag.get(TAG_PRESETS)).result().orElse(RadioPresets.EMPTY)
                : RadioPresets.EMPTY;
        on = tag.getBoolean(TAG_ON);
        sealedCode = tag.hasUUID(TAG_CODE) ? tag.getUUID(TAG_CODE) : null;
        activePreset = tag.contains(TAG_ACTIVE) ? tag.getInt(TAG_ACTIVE) : -1;
        volume = tag.contains(TAG_VOLUME) ? Math.clamp(tag.getInt(TAG_VOLUME), 0, RadioFront.VOLUME_STEPS)
                : RadioFront.VOLUME_STEPS;
        if (tag.contains(TAG_HEARING)) hearing = tag.getInt(TAG_HEARING);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        UUID id = input.get(ModDataComponents.RADIO_ID.get());
        if (id != null) radioId = id;
        Frequency storedFrequency = input.get(ModDataComponents.FREQUENCY.get());
        if (storedFrequency != null) frequency = storedFrequency;
        RadioPresets storedPresets = input.get(ModDataComponents.PRESETS.get());
        if (storedPresets != null) presets = storedPresets;
        on = Boolean.TRUE.equals(input.get(ModDataComponents.RADIO_ON.get()));
        sealedCode = input.get(ModDataComponents.SCRAMBLER_CODE.get());
        activePreset = input.getOrDefault(ModDataComponents.ACTIVE_PRESET.get(), -1);
        volume = Math.clamp(input.getOrDefault(ModDataComponents.VOLUME.get(), RadioFront.VOLUME_STEPS), 0,
                RadioFront.VOLUME_STEPS);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (radioId != null) components.set(ModDataComponents.RADIO_ID.get(), radioId);
        components.set(ModDataComponents.FREQUENCY.get(), frequency);
        components.set(ModDataComponents.PRESETS.get(), presets);
        components.set(ModDataComponents.RADIO_ON.get(), on);
        components.set(ModDataComponents.ACTIVE_PRESET.get(), activePreset());
        components.set(ModDataComponents.VOLUME.get(), volume);
        if (sealedCode != null) components.set(ModDataComponents.SCRAMBLER_CODE.get(), sealedCode);
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove(TAG_ID);
        tag.remove(TAG_OWNER);
        tag.remove(TAG_FREQUENCY);
        tag.remove(TAG_PRESETS);
        tag.remove(TAG_ON);
        tag.remove(TAG_CODE);
        tag.remove(TAG_ACTIVE);
        tag.remove(TAG_VOLUME);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        tag.remove(TAG_OWNER);
        tag.putInt(TAG_HEARING, hearing);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
