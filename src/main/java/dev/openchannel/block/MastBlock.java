package dev.openchannel.block;

import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;

public class MastBlock extends Block {
    private final Feeder feeder;
    private final VoxelShape shape;

    public MastBlock(Properties properties, Feeder feeder) {
        super(properties);
        this.feeder = feeder;
        int half = switch (feeder) {
            case HARDLINE -> 5;
            case SHIELDED -> 4;
            default -> 3;
        };
        this.shape = Block.box(8 - half, 0, 8 - half, 8 + half, 16, 8 + half);
    }

    public Feeder feeder() {
        return feeder;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        AntennaMast.mastChangedAt(level, pos);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbour, BlockPos from,
                                   boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbour, from, movedByPiston);
        if (from.getY() == pos.getY()) AntennaMast.stayChangedAt(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (gone) AntennaMast.mastChangedAt(level, pos);
    }
}
