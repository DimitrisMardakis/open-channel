package dev.openchannel.block;

import dev.openchannel.item.TestCableItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TestLatticeBlock extends Block {
    public static final EnumProperty<LatticeCable> CABLE = EnumProperty.create("cable", LatticeCable.class);
    private static final VoxelShape[] SHAPES = shapes();

    public TestLatticeBlock(Properties properties) {
        super(properties);
        BlockState alone = stateDefinition.any().setValue(CABLE, LatticeCable.NONE);
        for (Direction side : Direction.Plane.HORIZONTAL) alone = alone.setValue(bracket(side), false);
        registerDefaultState(alone);
    }

    public static BooleanProperty bracket(Direction side) {
        return PipeBlock.PROPERTY_BY_DIRECTION.get(side);
    }

    private static VoxelShape[] shapes() {
        VoxelShape[] shapes = new VoxelShape[16];
        for (int sides = 0; sides < shapes.length; sides++) {
            VoxelShape shape = Block.box(2, 0, 2, 14, 16, 14);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if ((sides & 1 << side.get2DDataValue()) == 0) continue;
                shape = Shapes.or(shape, switch (side) {
                    case NORTH -> Block.box(2, 2.4, 0, 14, 13.6, 2);
                    case SOUTH -> Block.box(2, 2.4, 14, 14, 13.6, 16);
                    case WEST -> Block.box(0, 2.4, 2, 2, 13.6, 14);
                    default -> Block.box(14, 2.4, 2, 16, 13.6, 14);
                });
            }
            shapes[sides] = shape;
        }
        return shapes;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CABLE);
        for (Direction side : Direction.Plane.HORIZONTAL) builder.add(bracket(side));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState beside = context.getLevel().getBlockState(context.getClickedPos().relative(side));
            state = state.setValue(bracket(side), beside.is(this));
        }
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState beside, LevelAccessor level,
                                     BlockPos pos, BlockPos besidePos) {
        return side.getAxis().isHorizontal() ? state.setValue(bracket(side), beside.is(this)) : state;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState turned = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            turned = turned.setValue(bracket(rotation.rotate(side)), state.getValue(bracket(side)));
        }
        return turned;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState turned = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            turned = turned.setValue(bracket(mirror.mirror(side)), state.getValue(bracket(side)));
        }
        return turned;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int sides = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (state.getValue(bracket(side))) sides |= 1 << side.get2DDataValue();
        }
        return SHAPES[sides];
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
        if (oldState.is(this) && oldState.getValue(CABLE) == state.getValue(CABLE)) return;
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
