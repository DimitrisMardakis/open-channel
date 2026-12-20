package dev.openchannel.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

public class AntennaBaseBlock extends BaseEntityBlock {
    public static final MapCodec<AntennaBaseBlock> CODEC = simpleCodec(AntennaBaseBlock::new);

    public AntennaBaseBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AntennaBaseBlockEntity(pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbour, BlockPos from,
                                   boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbour, from, movedByPiston);
        if (level.isClientSide) return;
        if (level.getBlockEntity(pos) instanceof AntennaBaseBlockEntity base) base.remeasure();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof AntennaBaseBlockEntity base)) return InteractionResult.PASS;
        if (!level.isClientSide) {
            Component message = base.height() == 0
                    ? Component.translatable("message.openchannel.antenna_base_no_tower")
                    : Component.translatable("message.openchannel.antenna_base_tower", base.height(),
                            Component.translatable(base.feeder().translationKey()));
            player.displayClientMessage(message, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
