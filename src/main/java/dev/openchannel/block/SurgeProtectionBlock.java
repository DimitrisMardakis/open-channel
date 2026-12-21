package dev.openchannel.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;

public class SurgeProtectionBlock extends Block {
    public SurgeProtectionBlock(Properties properties) {
        super(properties);
    }

    public static boolean beside(LevelReader level, BlockPos antenna) {
        for (Direction side : Direction.values()) {
            if (level.getBlockState(antenna.relative(side)).getBlock() instanceof SurgeProtectionBlock) return true;
        }
        return false;
    }
}
