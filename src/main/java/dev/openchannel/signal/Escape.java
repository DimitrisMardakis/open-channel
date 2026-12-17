package dev.openchannel.signal;

import net.minecraft.world.phys.Vec3;

public record Escape(Vec3 at, float lossDb, boolean found) {
    public record Search(double blocks, double tunnelLossPerBlock, int reads, int holdTicks) {
        public static final Search DEFAULTS = new Search(24, 0.6, 3_000, 200);

        public boolean off() {
            return blocks <= 0 || reads <= 0;
        }
    }

    public static Escape open(Vec3 radio) {
        return new Escape(radio, 0f, true);
    }

    public boolean moved() {
        return lossDb > 0f;
    }

    public static Escape from(BlockSource blocks, BlockLoss materials, Vec3 radio, Vec3 towards, Search search,
                              float capDb, BuildingTrace.Budget budget) {
        return new WaysOut().at(blocks, materials, radio, towards, search, capDb, budget, 0L);
    }
}
