package dev.openchannel.block;

import dev.openchannel.signal.LogPeriodic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class LogPeriodicBlock extends SideAntennaBlock {
    public static final IntegerProperty SPOT = IntegerProperty.create("spot", 0, LogPeriodic.MOST_BOOM - 1);
    public static final IntegerProperty BOOM = IntegerProperty.create("boom", 1, LogPeriodic.MOST_BOOM);
    public static final BooleanProperty WIDE = BooleanProperty.create("wide");
    private static final VoxelShape ALONG_Z = Block.box(5.5, 5.5, 0, 10.5, 10.5, 16);
    private static final VoxelShape ALONG_X = Block.box(0, 5.5, 5.5, 16, 10.5, 10.5);
    private static final Map<Direction.Axis, VoxelShape> SHAPES =
            Map.of(Direction.Axis.Z, ALONG_Z, Direction.Axis.X, ALONG_X);

    public LogPeriodicBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SPOT, 0)
                .setValue(BOOM, 1).setValue(WIDE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SPOT, BOOM, WIDE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING).getAxis());
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        if (!face.getAxis().isHorizontal()) return null;
        BlockPos pos = context.getClickedPos();
        BlockState behind = context.getLevel().getBlockState(pos.relative(face.getOpposite()));
        BlockState state = defaultBlockState().setValue(FACING, face);
        if (behind.getBlock() instanceof LogPeriodicBlock) {
            if (behind.getValue(FACING) != face || behind.getValue(SPOT) + 1 >= LogPeriodic.MOST_BOOM) return null;
            state = state.setValue(SPOT, behind.getValue(SPOT) + 1).setValue(WIDE, behind.getValue(WIDE));
        }
        return canSurvive(state, context.getLevel(), pos) ? measured(state, context.getLevel(), pos) : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (state.getValue(SPOT) == 0) return super.canSurvive(state, level, pos);
        BlockState behind = level.getBlockState(mastOf(state, pos));
        return hangsOn(behind, state.getValue(FACING)) && behind.getValue(SPOT) == state.getValue(SPOT) - 1;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction from, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        BlockState next = super.updateShape(state, from, neighbour, level, pos, neighbourPos);
        return next.is(this) && from.getAxis() == state.getValue(FACING).getAxis() ? measured(next, level, pos) : next;
    }

    private static BlockState measured(BlockState state, LevelReader level, BlockPos pos) {
        int boom = state.getValue(SPOT) + 1;
        Direction out = state.getValue(FACING);
        while (boom < LogPeriodic.MOST_BOOM) {
            BlockState ahead = level.getBlockState(pos.relative(out, boom - state.getValue(SPOT)));
            if (!hangsOn(ahead, out) || ahead.getValue(SPOT) != boom) break;
            boom++;
        }
        return state.setValue(BOOM, boom).setValue(WIDE, state.getValue(WIDE) && boom >= LogPeriodic.FEWEST_WIDE);
    }

    @Override
    protected BlockPos towerOf(BlockState state, BlockPos pos) {
        return pos.relative(state.getValue(FACING).getOpposite(), state.getValue(SPOT) + 1);
    }

    private static BlockPos pieceAt(BlockState state, BlockPos pos, int spot) {
        return pos.relative(state.getValue(FACING), spot - state.getValue(SPOT));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!(held.getItem() instanceof BlockItem item) || item.getBlock() != this) {
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        }
        int boom = state.getValue(BOOM);
        if (boom >= LogPeriodic.MOST_BOOM) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.openchannel.log_periodic_full",
                        LogPeriodic.MOST_BOOM), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        Direction out = state.getValue(FACING);
        BlockPos last = pieceAt(state, pos, boom - 1);
        BlockHitResult end = new BlockHitResult(Vec3.atCenterOf(last).relative(out, 0.5), out, last, false);
        InteractionResult placed = held.useOn(new UseOnContext(player, hand, end));
        return placed.consumesAction() ? ItemInteractionResult.sidedSuccess(level.isClientSide) : ItemInteractionResult.FAIL;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        boolean can = state.getValue(BOOM) >= LogPeriodic.FEWEST_WIDE;
        if (can) {
            for (int spot = 0; spot < state.getValue(BOOM); spot++) {
                BlockPos at = pieceAt(state, pos, spot);
                BlockState piece = level.getBlockState(at);
                if (hangsOn(piece, state.getValue(FACING))) {
                    level.setBlock(at, piece.setValue(WIDE, !state.getValue(WIDE)), Block.UPDATE_ALL);
                }
            }
        }
        LogPeriodic now = of(level.getBlockState(pos));
        Component aim = Component.translatable("message.openchannel.log_periodic_aims",
                PanelBlock.degrees(PanelAim.bearingOf(state.getValue(FACING))), now.fromMegahertz(), now.boom());
        LatticeTower.PanelPlace place = LatticeTower.panelPlace(level, towerOf(state, pos));
        player.displayClientMessage(place != LatticeTower.PanelPlace.COUNTS
                ? Component.translatable(place.translationKey(), aim, AntennaMast.PANEL_HEAD_BLOCKS)
                : can ? Component.translatable("message.openchannel.log_periodic_how", aim)
                : Component.translatable("message.openchannel.log_periodic_short", aim, LogPeriodic.FEWEST_WIDE,
                LogPeriodic.WIDE_FROM_MEGAHERTZ), true);
        return InteractionResult.CONSUME;
    }

    public static LogPeriodic of(BlockState state) {
        return new LogPeriodic(state.getValue(BOOM), state.getValue(WIDE));
    }

    public static boolean hangsOn(BlockState state, Direction side) {
        return state.getBlock() instanceof LogPeriodicBlock && state.getValue(FACING) == side;
    }
}
