package dev.openchannel.block;

import dev.openchannel.item.TestCableItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TestLatticeBlock extends Block {
    public static final EnumProperty<LatticeCable> CABLE = EnumProperty.create("cable", LatticeCable.class);
    public static final EnumProperty<LatticeStyle> STYLE = EnumProperty.create("style", LatticeStyle.class);
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);

    public TestLatticeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CABLE, LatticeCable.NONE).setValue(STYLE, LatticeStyle.ANGLE));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(STYLE, styleFor(context.getLevel(), context.getClickedPos()));
    }

    private static LatticeStyle styleFor(BlockGetter level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below()), above = level.getBlockState(pos.above());
        if (below.getBlock() instanceof TestLatticeBlock) return below.getValue(STYLE);
        if (above.getBlock() instanceof TestLatticeBlock) return above.getValue(STYLE);
        return below.getBlock() instanceof AntennaBaseBlock ? below.getValue(AntennaBaseBlock.LEGS) : LatticeStyle.ANGLE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CABLE, STYLE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(held.getItem() instanceof TestCableItem item)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        LatticeCable had = state.getValue(CABLE);
        if (had == item.cable()) return ItemInteractionResult.CONSUME;
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(CABLE, item.cable()), Block.UPDATE_ALL);
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
                giveBack(player, had);
            }
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1f, 1f);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        LatticeCable had = state.getValue(CABLE);
        if (!player.isShiftKeyDown() || had == LatticeCable.NONE) return InteractionResult.PASS;
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(CABLE, LatticeCable.NONE), Block.UPDATE_ALL);
            if (!player.getAbilities().instabuild) giveBack(player, had);
            level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1f, 1f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void giveBack(Player player, LatticeCable cable) {
        ItemStack back = TestCableItem.of(cable.feeder());
        if (back.isEmpty()) return;
        if (!player.getInventory().add(back)) player.drop(back, false);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        LatticeTower.towerChangedAt(level, pos);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbour, BlockPos from,
                                   boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbour, from, movedByPiston);
        if (from.getY() == pos.getY()) LatticeTower.towerChangedAt(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (gone) LatticeTower.towerChangedAt(level, pos);
    }
}
