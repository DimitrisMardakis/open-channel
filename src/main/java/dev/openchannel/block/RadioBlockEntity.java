package dev.openchannel.block;

import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioState;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public class RadioBlockEntity extends BlockEntity implements RadioState {
    private static final String TAG_ID = "radio_id";
    private static final String TAG_FREQUENCY = "frequency";
    private static final String TAG_PRESETS = "presets";
    private static final String TAG_ON = "on";
    private static final String TAG_CODE = "sealed_code";

    @Nullable
    private UUID radioId;
    private Frequency frequency = Frequency.ofHundredths(0);
    private RadioPresets presets = RadioPresets.EMPTY;
    private boolean on;
    @Nullable
    private UUID sealedCode;

    public RadioBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.RADIO_BLOCK_ENTITY.get(), pos, state);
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
        this.frequency = frequency;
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
        tag.putInt(TAG_FREQUENCY, frequency.hundredths());
        RadioPresets.CODEC.encodeStart(NbtOps.INSTANCE, presets).ifSuccess(value -> tag.put(TAG_PRESETS, value));
        tag.putBoolean(TAG_ON, on);
        if (sealedCode != null) tag.putUUID(TAG_CODE, sealedCode);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        radioId = tag.hasUUID(TAG_ID) ? tag.getUUID(TAG_ID) : null;
        frequency = Frequency.ofHundredths(Math.max(0, tag.getInt(TAG_FREQUENCY)));
        presets = tag.contains(TAG_PRESETS)
                ? RadioPresets.CODEC.parse(NbtOps.INSTANCE, tag.get(TAG_PRESETS)).result().orElse(RadioPresets.EMPTY)
                : RadioPresets.EMPTY;
        on = tag.getBoolean(TAG_ON);
        sealedCode = tag.hasUUID(TAG_CODE) ? tag.getUUID(TAG_CODE) : null;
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
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (radioId != null) components.set(ModDataComponents.RADIO_ID.get(), radioId);
        components.set(ModDataComponents.FREQUENCY.get(), frequency);
        components.set(ModDataComponents.PRESETS.get(), presets);
        components.set(ModDataComponents.RADIO_ON.get(), on);
        if (sealedCode != null) components.set(ModDataComponents.SCRAMBLER_CODE.get(), sealedCode);
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove(TAG_ID);
        tag.remove(TAG_FREQUENCY);
        tag.remove(TAG_PRESETS);
        tag.remove(TAG_ON);
        tag.remove(TAG_CODE);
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
