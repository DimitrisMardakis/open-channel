package dev.openchannel.block;

import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class LandlineBlock extends Block {
    private final Feeder cable;
    private final VoxelShape shape;

    public LandlineBlock(Properties properties, Feeder cable) {
        super(properties);
        this.cable = cable;
        int high = switch (cable) {
            case HARDLINE -> 5;
            case SHIELDED -> 4;
            default -> 3;
        };
        this.shape = Block.box(0, 0, 0, 16, high, 16);
    }

    public Feeder cable() {
        return cable;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState was, boolean moving) {
        super.onPlace(state, level, pos, was, moving);
        if (!was.is(state.getBlock())) Landline.networkChangedAt(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        if (!now.is(state.getBlock())) Landline.networkChangedAt(level, pos);
    }
}
