package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

public class AimedAntennaBlockEntity extends BlockEntity {
    public static final ModelProperty<AntennaAim> AIM = new ModelProperty<>();
    private static final String TAG_SWING = "swing", TAG_TILT = "tilt";

    private record Shaped(BlockState state, AntennaAim aim, VoxelShape shape) {}

    @Nullable
    private AntennaAim aim;
    @Nullable
    private Shaped shaped;

    public AimedAntennaBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.AIMED_ANTENNA_BLOCK_ENTITY.get(), pos, state);
    }

    public static AntennaAim aimAt(BlockGetter level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof AimedAntennaBlockEntity antenna ? antenna.aim()
                : AimedAntennaBlock.startingAim(state);
    }

    public AntennaAim aim() {
        return aim != null ? aim : AimedAntennaBlock.startingAim(getBlockState());
    }

    public void setAim(AntennaAim to) {
        if (level == null || !(getBlockState().getBlock() instanceof AimedAntennaBlock block)) return;
        AntennaAim next = block.tilts() ? to : to.level();
        if (next.equals(aim())) return;
        aim = next;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        LatticeTower.towerChangedAt(level, SideAntennaBlock.mastOf(getBlockState(), worldPosition));
    }

    VoxelShape shape(AimedAntennaBlock block, BlockState state) {
        Shaped last = shaped;
        if (last == null || last.state() != state || !last.aim().equals(aim())) {
            last = new Shaped(state, aim(), block.shapeOf(state, aim()));
            shaped = last;
        }
        return last.shape();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (aim == null) return;
        tag.putInt(TAG_SWING, aim.swingHalves());
        tag.putInt(TAG_TILT, aim.tiltHalves());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        aim = tag.contains(TAG_SWING) ? AntennaAim.ofHalves(tag.getInt(TAG_SWING), tag.getInt(TAG_TILT)) : null;
        if (level != null && level.isClientSide) {
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder().with(AIM, aim()).build();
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
