package dev.openchannel.gametest;

import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

final class Checks {
    private Checks() {}

    static void check(GameTestHelper helper, boolean condition, String what) {
        if (!condition) helper.fail("Expected: " + what);
    }

    static void mainframe(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.MAINFRAME.get());
        helper.onEachTick(() -> feed(helper, at));
    }

    static void antenna(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.ANTENNA.get());
        helper.onEachTick(() -> feed(helper, at));
    }

    static int feed(GameTestHelper helper, BlockPos at) {
        IEnergyStorage input = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK,
                helper.absolutePos(at), null);
        return input == null ? 0 : input.receiveEnergy(Integer.MAX_VALUE, false);
    }
}
