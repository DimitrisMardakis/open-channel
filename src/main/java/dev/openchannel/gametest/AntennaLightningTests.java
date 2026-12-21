package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.radio.AntennaLightning;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AntennaLightningTests {
    private AntennaLightningTests() {}

    private static final BlockPos FOOT = new BlockPos(2, 1, 2);

    private static void build(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        BlockState lattice = ModBlocks.TEST_LATTICE.get().defaultBlockState()
                .setValue(TestLatticeBlock.CABLE, LatticeCable.SHIELDED);
        for (int y = 1; y <= 5; y++) helper.setBlock(FOOT.above(y), lattice);
    }

    @GameTest(template = "empty")
    public static void lightningDestroysAnUnprotectedAntenna(GameTestHelper helper) {
        build(helper);
        BlockPos base = helper.absolutePos(FOOT);
        AntennaLightning.strike(helper.getLevel(), base, true);
        check(helper, helper.getLevel().getBlockState(base).isAir(), "lightning takes the antenna base away");
        check(helper, helper.getLevel().getBlockState(base.above(3)).isAir(), "and the tower with it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void surgeProtectionSavesAnAntennaFromLightning(GameTestHelper helper) {
        build(helper);
        helper.setBlock(FOOT.west(), ModBlocks.SURGE_PROTECTOR.get());
        BlockPos base = helper.absolutePos(FOOT);
        AntennaLightning.strike(helper.getLevel(), base, true);
        check(helper, !helper.getLevel().getBlockState(base).isAir(), "the antenna base stays");
        check(helper, !helper.getLevel().getBlockState(base.above(3)).isAir(), "the tower stays");
        helper.succeed();
    }
}
