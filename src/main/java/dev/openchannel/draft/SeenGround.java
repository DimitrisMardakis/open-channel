package dev.openchannel.draft;

import dev.openchannel.signal.BlockSource;
import net.minecraft.world.level.block.state.BlockState;

final class SeenGround implements BlockSource {
    private final BlockSource ground;
    private boolean gaps;

    SeenGround(BlockSource ground) {
        this.ground = ground;
    }

    boolean gaps() {
        return gaps;
    }

    void forget() {
        gaps = false;
    }

    @Override
    public BlockState get(int x, int y, int z) {
        return ground.get(x, y, z);
    }

    @Override
    public int surface(int x, int z) {
        int height = ground.surface(x, z);
        if (height == UNKNOWN) gaps = true;
        return height;
    }
}
