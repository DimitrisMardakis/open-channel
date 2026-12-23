package dev.openchannel.block;

import dev.openchannel.signal.Collinear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class CollinearBlock extends Block {
    public static final int CUTS = Collinear.CUTS_MEGAHERTZ.size();
    public static final IntegerProperty CUT = IntegerProperty.create("cut", 0, CUTS - 1);
    private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 16, 10);

    public CollinearBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CUT, Collinear.USUAL_CUT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CUT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState below = context.getLevel().getBlockState(context.getClickedPos().below());
        return below.getBlock() instanceof CollinearBlock ? defaultBlockState().setValue(CUT, below.getValue(CUT))
                : defaultBlockState();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos bottom = bottomOf(level, pos);
        if (pos.getY() - bottom.getY() >= Collinear.MOST_SECTIONS) return false;
        Block below = level.getBlockState(bottom.below()).getBlock();
        return below instanceof TestLatticeBlock || below instanceof AntennaBaseBlock;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction from, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        if (from == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, from, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        LatticeTower.towerChangedAt(level, bottomOf(level, pos));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        if (!now.is(this)) LatticeTower.towerChangedAt(level, bottomOf(level, pos));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        return held.is(asItem()) ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : super.useItemOn(held, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Collinear now = recut(level, pos, player.isShiftKeyDown() ? -1 : 1);
        Component carries = Component.translatable("message.openchannel.collinear", Collinear.CUTS_MEGAHERTZ.get(now.cut()),
                now.lowest(), now.highest());
        LatticeTower.PanelPlace place = LatticeTower.topPlace(level, bottomOf(level, pos).below());
        player.displayClientMessage(place == LatticeTower.PanelPlace.COUNTS ? carries
                : Component.translatable(place.translationKey(), carries), true);
        return InteractionResult.CONSUME;
    }

    public static Collinear recut(Level level, BlockPos pos, int steps) {
        BlockPos bottom = bottomOf(level, pos);
        Collinear was = standingOn(level, bottom);
        if (was == null) throw new IllegalArgumentException("No collinear at " + pos);
        int cut = Math.floorMod(was.cut() + steps, CUTS);
        for (int i = was.sections() - 1; i >= 0; i--) {
            BlockPos at = bottom.above(i);
            level.setBlock(at, level.getBlockState(at).setValue(CUT, cut), Block.UPDATE_ALL);
        }
        return new Collinear(was.sections(), cut);
    }

    private static BlockPos bottomOf(LevelReader level, BlockPos pos) {
        BlockPos.MutableBlockPos at = pos.mutable();
        for (int i = 0; i < Collinear.MOST_SECTIONS; i++) {
            if (!(level.getBlockState(at.below()).getBlock() instanceof CollinearBlock)) break;
            at.move(Direction.DOWN);
        }
        return at.immutable();
    }

    @Nullable
    public static Collinear standingOn(LevelReader level, BlockPos bottom) {
        BlockState first = level.getBlockState(bottom);
        if (!(first.getBlock() instanceof CollinearBlock)) return null;
        int sections = 1;
        while (sections < Collinear.MOST_SECTIONS
                && level.getBlockState(bottom.above(sections)).getBlock() instanceof CollinearBlock) sections++;
        return new Collinear(sections, first.getValue(CUT));
    }

    @Nullable
    public static Collinear onTower(LevelReader level, BlockPos base, int counted) {
        return counted <= 0 ? null : standingOn(level, base.above(counted + 1));
    }
}
