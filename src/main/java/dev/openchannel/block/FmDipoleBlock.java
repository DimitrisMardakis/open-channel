package dev.openchannel.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class FmDipoleBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(7, 0, 7, 9, 12, 9),
            Block.box(2, 10, 7, 14, 12, 9),
            Block.box(7, 10, 2, 9, 12, 14)
    );

    public FmDipoleBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Block below = level.getBlockState(pos.below()).getBlock();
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
        LatticeTower.towerChangedAt(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        boolean gone = !now.is(this);
        super.onRemove(state, level, pos, now, moving);
        if (gone) LatticeTower.towerChangedAt(level, pos);
    }

    public static boolean sitsOn(LevelReader level, BlockPos base, int mastBlocks) {
        return level.getBlockState(base.above(Math.max(0, mastBlocks) + 1)).getBlock() instanceof FmDipoleBlock;
    }
}
