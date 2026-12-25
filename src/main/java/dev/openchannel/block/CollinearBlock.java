package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Collinear;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

public class CollinearBlock extends SideAntennaBlock {
    public static final int CUTS = Collinear.CUTS_MEGAHERTZ.size();
    public static final IntegerProperty CUT = IntegerProperty.create("cut", 0, CUTS - 1);
    public static final EnumProperty<CollinearStyle> STYLE = EnumProperty.create("style", CollinearStyle.class);
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;
    private static final Map<Direction, VoxelShape> SHAPES = Map.of(
            Direction.NORTH, Shapes.or(Block.box(6.4, 0, 9.4, 9.6, 16, 12.6), Block.box(7, 7, 12.6, 9, 9, 16)),
            Direction.SOUTH, Shapes.or(Block.box(6.4, 0, 3.4, 9.6, 16, 6.6), Block.box(7, 7, 0, 9, 9, 3.4)),
            Direction.EAST, Shapes.or(Block.box(3.4, 0, 6.4, 6.6, 16, 9.6), Block.box(0, 7, 7, 3.4, 9, 9)),
            Direction.WEST, Shapes.or(Block.box(9.4, 0, 6.4, 12.6, 16, 9.6), Block.box(12.6, 7, 7, 16, 9, 9)));

    private static final Map<Direction, VoxelShape> WIDE_SHAPES = Map.of(
            Direction.NORTH, Shapes.or(Block.box(3, 0, 9.2, 13, 16, 12.8), Block.box(7, 7, 12.8, 9, 9, 16)),
            Direction.SOUTH, Shapes.or(Block.box(3, 0, 3.2, 13, 16, 6.8), Block.box(7, 7, 0, 9, 9, 3.2)),
            Direction.EAST, Shapes.or(Block.box(3.2, 0, 3, 6.8, 16, 13), Block.box(0, 7, 7, 3.2, 9, 9)),
            Direction.WEST, Shapes.or(Block.box(9.2, 0, 3, 12.8, 16, 13), Block.box(12.8, 7, 7, 16, 9, 9)));

    public CollinearBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CUT, Collinear.USUAL_CUT)
                .setValue(STYLE, CollinearStyle.TUBE).setValue(UP, false).setValue(DOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(CUT, STYLE, UP, DOWN);
    }

    @Override
    protected List<Component> hints() {
        return List.of(hint("collinear_use"), hint("collinear_more", Collinear.MOST_SECTIONS));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(STYLE) == CollinearStyle.DIPOLES ? WIDE_SHAPES : SHAPES).get(state.getValue(FACING));
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModBlocks.collinearItem(state.getValue(STYLE)));
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return placed(context, CollinearStyle.TUBE);
    }

    @Nullable
    public BlockState placed(BlockPlaceContext context, CollinearStyle style) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction face = context.getClickedFace();
        if (face.getAxis().isVertical()) {
            BlockState clicked = level.getBlockState(pos.relative(face.getOpposite()));
            if (!(clicked.getBlock() instanceof CollinearBlock) || clicked.getValue(STYLE) != style) return null;
            face = clicked.getValue(FACING);
        }
        BlockState state = joined(defaultBlockState().setValue(FACING, face).setValue(STYLE, style), level, pos);
        if (!canSurvive(state, level, pos)) return null;
        BlockPos beside = state.getValue(DOWN) ? pos.below() : state.getValue(UP) ? pos.above() : null;
        if (beside != null) state = state.setValue(CUT, level.getBlockState(beside).getValue(CUT));
        int most = 1 + reach(level, pos, state, Direction.UP) + reach(level, pos, state, Direction.DOWN);
        return most <= Collinear.MOST_SECTIONS ? state : null;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction from, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        if (from == Direction.UP) return state.setValue(UP, continues(state, neighbour));
        if (from == Direction.DOWN) return state.setValue(DOWN, continues(state, neighbour));
        return super.updateShape(state, from, neighbour, level, pos, neighbourPos);
    }

    private static BlockState joined(BlockState state, LevelReader level, BlockPos pos) {
        return state.setValue(UP, continues(state, level.getBlockState(pos.above())))
                .setValue(DOWN, continues(state, level.getBlockState(pos.below())));
    }

    private static boolean continues(BlockState state, BlockState next) {
        return next.getBlock() instanceof CollinearBlock && next.getValue(FACING) == state.getValue(FACING)
                && next.getValue(STYLE) == state.getValue(STYLE);
    }

    private static int reach(LevelReader level, BlockPos pos, BlockState state, Direction way) {
        int many = 0;
        while (many < Collinear.MOST_SECTIONS && continues(state, level.getBlockState(pos.relative(way, many + 1)))) many++;
        return many;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        return held.getItem() instanceof BlockItem item && item.getBlock() == this ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : super.useItemOn(held, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Collinear now = recut(level, pos, player.isShiftKeyDown() ? -1 : 1);
        player.displayClientMessage(report(level, mastOf(state, pos.above(reach(level, pos, state, Direction.UP))),
                settings(now)), true);
        return InteractionResult.CONSUME;
    }

    public static Component settings(Collinear now) {
        return Component.translatable("message.openchannel.collinear", Collinear.CUTS_MEGAHERTZ.get(now.cut()),
                now.lowest(), now.highest());
    }

    private static Component report(Level level, BlockPos mast, Component carries) {
        LatticeTower.PanelPlace place = LatticeTower.panelPlace(level, mast);
        if (place != LatticeTower.PanelPlace.COUNTS) return place.report(carries);
        BlockPos base = LatticeTower.baseBelow(level, mast);
        boolean dipole = base != null && FmDipoleBlock.sitsOn(level, base, LatticeTower.measure(level, base).counted());
        return dipole ? Component.translatable("message.openchannel.collinear_dipole", carries) : carries;
    }

    public static Collinear recut(Level level, BlockPos pos, int steps) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CollinearBlock)) throw new IllegalArgumentException("No collinear at " + pos);
        int cut = Math.floorMod(state.getValue(CUT) + steps, CUTS);
        int up = reach(level, pos, state, Direction.UP), down = reach(level, pos, state, Direction.DOWN);
        for (int i = up; i >= -down; i--) {
            BlockPos at = pos.above(i);
            level.setBlock(at, level.getBlockState(at).setValue(CUT, cut), Block.UPDATE_ALL);
        }
        return new Collinear(1 + up + down, cut);
    }

    @Nullable
    public static Collinear onTower(LevelReader level, BlockPos base, int counted) {
        Collinear best = null;
        for (int height = counted; height > Math.max(0, counted - AntennaMast.PANEL_HEAD_BLOCKS); height--) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos at = base.above(height).relative(side);
                BlockState state = level.getBlockState(at);
                if (!hangsOn(state, side) || continues(state, level.getBlockState(at.above()))) continue;
                int sections = Math.min(height, 1 + reach(level, at, state, Direction.DOWN));
                if (best == null || sections > best.sections()) best = new Collinear(sections, state.getValue(CUT));
            }
        }
        return best;
    }

    public static boolean hangsOn(BlockState state, Direction side) {
        return state.getBlock() instanceof CollinearBlock && state.getValue(FACING) == side;
    }
}
