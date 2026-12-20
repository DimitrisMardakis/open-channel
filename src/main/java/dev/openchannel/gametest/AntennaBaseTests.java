package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AntennaBaseTests {
    private static final BlockPos FOOT = new BlockPos(1, 1, 1);

    private AntennaBaseTests() {}

    private static BlockState lattice(LatticeCable cable) {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, cable);
    }

    private static void build(GameTestHelper helper, BlockPos foot, int height, LatticeCable cable) {
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= height; i++) helper.setBlock(foot.above(i), lattice(cable));
    }

    private static AntennaBaseBlockEntity base(GameTestHelper helper, BlockPos foot) {
        return (AntennaBaseBlockEntity) helper.getBlockEntity(foot);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aBaseFindsTheCabledLatticeColumnAboveIt(GameTestHelper helper) {
        build(helper, FOOT, 6, LatticeCable.HARDLINE);
        helper.setBlock(FOOT.above(2), lattice(LatticeCable.SHIELDED));
        helper.runAfterDelay(2, () -> {
            AntennaBaseBlockEntity base = base(helper, FOOT);
            check(helper, base != null, "the base has a block entity");
            check(helper, base.height() == 6, "six lattice blocks above it: " + base.height());
            check(helper, base.feeder() == Feeder.SHIELDED,
                    "the worst cable in the column is the feeder: " + base.feeder());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aGapBreaksTheColumn(GameTestHelper helper) {
        build(helper, FOOT, 6, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            check(helper, base(helper, FOOT).height() == 6, "six to start with");
            helper.setBlock(FOOT.above(4), Blocks.AIR);
            helper.runAfterDelay(2, () -> {
                AntennaBaseBlockEntity base = base(helper, FOOT);
                check(helper, base.height() == 3, "the gap leaves three below it: " + base.height());
                check(helper, base.feeder() == Feeder.HARDLINE, "on hardline cable: " + base.feeder());
                helper.setBlock(FOOT.above(4), lattice(LatticeCable.SHIELDED));
                helper.runAfterDelay(2, () -> {
                    check(helper, base.height() == 6, "put back, the column is six again: " + base.height());
                    check(helper, base.feeder() == Feeder.SHIELDED,
                            "and the shielded section is the worst cable: " + base.feeder());
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void anUncabledLatticeBreaksTheColumn(GameTestHelper helper) {
        build(helper, FOOT, 5, LatticeCable.HARDLINE);
        helper.setBlock(FOOT.above(3), lattice(LatticeCable.NONE));
        helper.runAfterDelay(2, () -> {
            AntennaBaseBlockEntity base = base(helper, FOOT);
            check(helper, base.height() == 2, "an uncabled lattice stops the walk: " + base.height());
            check(helper, base.feeder() == Feeder.HARDLINE, "below the gap it is still hardline: " + base.feeder());
            helper.setBlock(FOOT.above(3), lattice(LatticeCable.THIN));
            helper.runAfterDelay(2, () -> {
                check(helper, base.height() == 5, "cabled again, the whole column counts: " + base.height());
                check(helper, base.feeder() == Feeder.THIN, "and thin is now the worst cable: " + base.feeder());
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void changingACableHighUpUpdatesTheBase(GameTestHelper helper) {
        build(helper, FOOT, 6, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            check(helper, base(helper, FOOT).feeder() == Feeder.HARDLINE, "all hardline to start with");
            helper.setBlock(FOOT.above(5), lattice(LatticeCable.THIN));
            helper.runAfterDelay(2, () -> {
                AntennaBaseBlockEntity base = base(helper, FOOT);
                check(helper, base.height() == 6, "the height is unchanged: " + base.height());
                check(helper, base.feeder() == Feeder.THIN,
                        "but one thin section spoils the whole cable run: " + base.feeder());
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theBaseRemembersWhatItMeasured(GameTestHelper helper) {
        build(helper, FOOT, 5, LatticeCable.SHIELDED);
        helper.runAfterDelay(2, () -> {
            AntennaBaseBlockEntity base = base(helper, FOOT);
            CompoundTag saved = base.saveWithFullMetadata(helper.getLevel().registryAccess());
            AntennaBaseBlockEntity loaded = new AntennaBaseBlockEntity(helper.absolutePos(FOOT),
                    ModBlocks.ANTENNA_BASE.get().defaultBlockState());
            loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
            check(helper, loaded.height() == 5, "the height is saved: " + loaded.height());
            check(helper, loaded.feeder() == Feeder.SHIELDED, "the cable tier is saved: " + loaded.feeder());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theWalkStopsAtTheMastLimit(GameTestHelper helper) {
        int extra = 8;
        build(helper, FOOT, AntennaMast.MOST_BLOCKS + extra, LatticeCable.HARDLINE);
        for (int i = AntennaMast.FREE_RISE; i < AntennaMast.MOST_BLOCKS; i += AntennaMast.FREE_RISE) {
            helper.setBlock(FOOT.above(i).east(), Blocks.STONE);
        }
        helper.runAfterDelay(2, () -> {
            AntennaBaseBlockEntity base = base(helper, FOOT);
            check(helper, base.height() == AntennaMast.MOST_BLOCKS,
                    "the walk stops at the mast limit, not " + (AntennaMast.MOST_BLOCKS + extra) + ": " + base.height());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theWalkStopsAtTheWorldTop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos foot = helper.absolutePos(FOOT).atY(level.getMaxBuildHeight() - 3);
        level.setBlock(foot, ModBlocks.ANTENNA_BASE.get().defaultBlockState(), 3);
        level.setBlock(foot.above(1), lattice(LatticeCable.THIN), 3);
        level.setBlock(foot.above(2), lattice(LatticeCable.THIN), 3);
        helper.runAfterDelay(2, () -> {
            AntennaBaseBlockEntity base = (AntennaBaseBlockEntity) level.getBlockEntity(foot);
            check(helper, base != null, "the base is at the top of the world");
            check(helper, base.height() == 2, "only the two lattice blocks below the build limit count: " + base.height());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aTowerNeverShadowsItsOwnSignal(GameTestHelper helper) {
        BlockLoss loss = new BlockLoss(BlockLoss.Materials.DEFAULTS);
        check(helper, loss.lossPerBlock(ModBlocks.ANTENNA_BASE.get().defaultBlockState()) == 0f,
                "the base is ignored by signal loss");
        check(helper, loss.lossPerBlock(lattice(LatticeCable.HARDLINE)) == 0f,
                "the lattice is ignored by signal loss");
        helper.succeed();
    }
}
