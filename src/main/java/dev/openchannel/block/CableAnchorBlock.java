package dev.openchannel.block;

import com.mojang.serialization.MapCodec;
import dev.openchannel.rack.RackModuleStore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class CableAnchorBlock extends DirectionalBlock {
    public static final MapCodec<CableAnchorBlock> CODEC = simpleCodec(CableAnchorBlock::new);
    public static final BooleanProperty TURNED = BooleanProperty.create("turned");
    private static final double DEEP = 11.2;
    private static final double WIDE = 7;

    public CableAnchorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(TURNED, false));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TURNED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        Direction.Axis bar = bar(state);
        double[] low = new double[3], high = new double[3];
        for (Direction.Axis axis : Direction.Axis.values()) {
            boolean deep = axis == facing.getAxis(), up = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            int i = axis.ordinal();
            low[i] = axis == bar || deep && up ? 0 : deep ? 16 - DEEP : 8 - WIDE / 2;
            high[i] = axis == bar || deep && !up ? 16 : deep ? DEEP : 8 + WIDE / 2;
        }
        return Block.box(low[0], low[1], low[2], high[0], high[1], high[2]);
    }

    public static Direction.Axis bar(BlockState state) {
        boolean turned = state.getValue(TURNED);
        return switch (state.getValue(FACING).getAxis()) {
            case Y -> turned ? Direction.Axis.Z : Direction.Axis.X;
            case X -> turned ? Direction.Axis.Y : Direction.Axis.Z;
            case Z -> turned ? Direction.Axis.Y : Direction.Axis.X;
        };
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction facing = state.getValue(FACING);
        boolean quarter = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        BlockState rotated = state.setValue(FACING, rotation.rotate(facing));
        return quarter && facing.getAxis() == Direction.Axis.Y ? rotated.cycle(TURNED) : rotated;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!player.isSecondaryUseActive() || !player.mayBuild()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            level.setBlock(pos, state.cycle(TURNED), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 1.2f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace());
        if (!state.canSurvive(context.getLevel(), context.getClickedPos())) return null;
        for (Direction looking : context.getNearestLookingDirections()) {
            if (looking.getAxis() == state.getValue(FACING).getAxis()) continue;
            return looking.getAxis() == bar(state) ? state.setValue(TURNED, true) : state;
        }
        return state;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        return canSupportCenter(level, pos.relative(facing.getOpposite()), facing);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState beside, LevelAccessor level,
                                     BlockPos pos, BlockPos besideAt) {
        if (side == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, side, beside, level, pos, besideAt);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        if (!now.is(state.getBlock()) && level instanceof ServerLevel server) {
            RackModuleStore.of(server).forgetAnchor(pos);
        }
    }
}
