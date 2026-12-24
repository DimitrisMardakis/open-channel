package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class SurgeProtectionBlock extends Block {
    public static final EnumProperty<SurgeStyle> STYLE = EnumProperty.create("style", SurgeStyle.class);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<StrapSide> STRAP = EnumProperty.create("strap", StrapSide.class);

    private static final VoxelShape SLAB = Block.box(2.5, 0, 2.5, 13.5, 3.4, 13.5);
    private static final VoxelShape POST = Shapes.or(SLAB, Block.box(4.8, 3.4, 4.8, 11.2, 4.2, 11.2),
            Block.box(5.3, 4.2, 5.3, 10.7, 14.8, 10.7));
    private static final VoxelShape CABINET = Shapes.or(SLAB, Block.box(3.6, 3.4, 3.6, 12.4, 13.8, 12.4));
    private static final VoxelShape GAP_X = Shapes.or(SLAB, Block.box(3.3, 3.4, 6.4, 12.7, 12.4, 9.6));
    private static final VoxelShape GAP_Z = Shapes.or(SLAB, Block.box(6.4, 3.4, 3.3, 9.6, 12.4, 12.7));

    private static final VoxelShape CABINET_FOR_CABLES = Shapes.or(SLAB, Block.box(4, 3.4, 4, 12, 13.8, 12));
    private static final VoxelShape GAP_X_FOR_CABLES = Shapes.or(SLAB, Block.box(4, 3.4, 6.4, 12, 12.4, 9.6));
    private static final VoxelShape GAP_Z_FOR_CABLES = Shapes.or(SLAB, Block.box(6.4, 3.4, 4, 9.6, 12.4, 12));

    public SurgeProtectionBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(STYLE, SurgeStyle.POST)
                .setValue(FACING, Direction.NORTH).setValue(STRAP, StrapSide.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STYLE, FACING, STRAP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return strapped(defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()),
                context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction from, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return from.getAxis().isHorizontal() ? strapped(state, level, pos) : state;
    }

    private static BlockState strapped(BlockState state, LevelReader level, BlockPos pos) {
        Direction now = state.getValue(STRAP).side();
        if (now != null && isBase(level, pos.relative(now))) return state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isBase(level, pos.relative(side))) return state.setValue(STRAP, StrapSide.of(side));
        }
        return state.setValue(STRAP, StrapSide.NONE);
    }

    private static boolean isBase(LevelReader level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof AntennaBaseBlock;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction strap = state.getValue(STRAP).side();
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
                .setValue(STRAP, StrapSide.of(strap == null ? null : rotation.rotate(strap)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction strap = state.getValue(STRAP).side();
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(STRAP, StrapSide.of(strap == null ? null : mirror.mirror(strap)));
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModBlocks.surgeItem(state.getValue(STYLE)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(STYLE)) {
            case POST -> POST;
            case CABINET -> CABINET;
            case GAP -> gapAlongX(state) ? GAP_X : GAP_Z;
        };
    }

    public static VoxelShape cableShape(BlockState state) {
        return switch (state.getValue(STYLE)) {
            case POST -> POST;
            case CABINET -> CABINET_FOR_CABLES;
            case GAP -> gapAlongX(state) ? GAP_X_FOR_CABLES : GAP_Z_FOR_CABLES;
        };
    }

    private static boolean gapAlongX(BlockState state) {
        Direction strap = state.getValue(STRAP).side();
        return strap == null ? state.getValue(FACING).getAxis() == Direction.Axis.Z : strap.getAxis() == Direction.Axis.X;
    }

    public static boolean beside(LevelReader level, BlockPos antenna) {
        for (Direction side : Direction.values()) {
            if (level.getBlockState(antenna.relative(side)).getBlock() instanceof SurgeProtectionBlock) return true;
        }
        return false;
    }
}
