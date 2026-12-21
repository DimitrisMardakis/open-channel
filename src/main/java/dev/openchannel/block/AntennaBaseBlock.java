package dev.openchannel.block;

import com.mojang.serialization.MapCodec;
import dev.openchannel.signal.AntennaMatch;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

public class AntennaBaseBlock extends BaseEntityBlock {
    public static final MapCodec<AntennaBaseBlock> CODEC = simpleCodec(AntennaBaseBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 4, 16),
            Block.box(2, 6, 2, 4, 16, 4),
            Block.box(12, 6, 2, 14, 16, 4),
            Block.box(2, 6, 12, 4, 16, 14),
            Block.box(12, 6, 12, 14, 16, 14)
    );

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

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return SHAPE;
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
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (!now.is(state.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel server) {
            dev.openchannel.rack.RackModuleStore.of(server).forgetAntenna(pos);
        }
        super.onRemove(state, level, pos, now, moving);
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack held,
                                                                   BlockState state, Level level, BlockPos pos,
                                                                   Player player,
                                                                   net.minecraft.world.InteractionHand hand,
                                                                   BlockHitResult hit) {
        if (!(held.getItem() instanceof dev.openchannel.item.PatchCableItem)) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        held.useOn(new net.minecraft.world.item.context.UseOnContext(player, hand, hit));
        return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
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
            AntennaMatch match = AntennaTunerBlock.beside(level, pos);
            if (match != AntennaMatch.NONE) {
                player.displayClientMessage(Component.translatable("message.openchannel.antenna_base_match",
                        Component.translatable(match.translationKey())), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
