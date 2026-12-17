package dev.openchannel.block;

import dev.openchannel.signal.Antenna;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class DuplexerBlock extends Block {
    public DuplexerBlock(Properties properties) {
        super(properties);
    }

    public static boolean beside(LevelReader level, BlockPos controller) {
        for (Direction side : Direction.values()) {
            if (level.getBlockState(controller.relative(side)).getBlock() instanceof DuplexerBlock) return true;
        }
        return false;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState was, boolean moving) {
        super.onPlace(state, level, pos, was, moving);
        if (!was.is(state.getBlock())) tellTheControllers(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        if (!now.is(state.getBlock())) tellTheControllers(level, pos);
    }

    private static void tellTheControllers(Level level, BlockPos at) {
        if (level.isClientSide) return;
        for (Direction side : Direction.values()) {
            if (level.getBlockEntity(at.relative(side)) instanceof AntennaBlockEntity antenna) {
                antenna.remeasureIfMoved();
            }
        }
    }
}
