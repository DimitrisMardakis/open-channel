package dev.openchannel.block;

import dev.openchannel.signal.AntennaMatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;

public class AntennaTunerBlock extends Block {
    private final AntennaMatch match;

    public AntennaTunerBlock(Properties properties, AntennaMatch match) {
        super(properties);
        this.match = match;
    }

    public AntennaMatch match() {
        return match;
    }

    public static AntennaMatch beside(LevelReader level, BlockPos antenna) {
        AntennaMatch found = AntennaMatch.NONE;
        for (Direction side : Direction.values()) {
            if (level.getBlockState(antenna.relative(side)).getBlock() instanceof AntennaTunerBlock tuner
                    && tuner.match.ordinal() > found.ordinal()) {
                found = tuner.match;
            }
        }
        return found;
    }
}
