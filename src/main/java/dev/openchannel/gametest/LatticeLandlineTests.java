package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LatticeLandlineTests {
    private LatticeLandlineTests() {}

    private static BlockState lattice(LatticeCable cable) {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, cable);
    }

    private static void tower(GameTestHelper helper, BlockPos foot, int height, LatticeCable cable) {
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= height; i++) helper.setBlock(foot.above(i), lattice(cable));
    }

    private static Antenna standingAt(GameTestHelper helper, BlockPos relative) {
        Vec3 want = Vec3.atCenterOf(helper.absolutePos(relative));
        for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
            if (antenna.controller().distanceToSqr(want) < 1.0e-6) return antenna;
        }
        return null;
    }

    private static AntennaBaseBlockEntity base(GameTestHelper helper, BlockPos relative) {
        return (AntennaBaseBlockEntity) helper.getBlockEntity(relative);
    }

    private static boolean near(double a, double b, double slack) {
        return Math.abs(a - b) <= slack;
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aBaseJoinsTheSiteDownItsLandlineToALandlineRack(GameTestHelper helper) {
        BlockPos foot = new BlockPos(0, 1, 0);
        BlockPos cable = new BlockPos(1, 1, 0);
        BlockPos cabinet = new BlockPos(2, 1, 0);
        tower(helper, foot, 4, LatticeCable.HARDLINE);
        helper.setBlock(cable, ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, cabinet);
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, cable.above());
        UUID siteId = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(cabinet));

        helper.runAfterDelay(10, () -> {
            AntennaBaseBlockEntity block = base(helper, foot);
            Antenna.Cabled wired = block.cabled();
            check(helper, wired != null, "the base finds the landline rack down the cable");
            check(helper, wired != null && wired.siteId().equals(siteId), "on the cabinet's site");
            check(helper, wired != null && wired.runBlocks() == 1,
                    "one block of cable: " + (wired == null ? "none" : wired.runBlocks()));
            check(helper, wired != null && wired.cable() == Feeder.SHIELDED,
                    "on the shielded landline: " + (wired == null ? "none" : wired.cable()));
            Antenna antenna = standingAt(helper, foot);
            check(helper, antenna != null && antenna.mastBlocks() == 4, "the tower is still the mast");
            check(helper, antenna != null && wired != null && wired.equals(antenna.cabled()),
                    "the store has the base wired to the same site");
            check(helper, antenna != null && near(antenna.gainDb(),
                            Antenna.gainOf(4) - Feeder.HARDLINE.lossDb(4) - Feeder.SHIELDED.lossDb(1), 1.0e-9),
                    "the old landline loss is charged on the tower: "
                            + (antenna == null ? "gone" : antenna.gainDb()));
            check(helper, AntennaStore.of(helper.getLevel()).wiredTo(siteId) == 1,
                    "and the mainframe counts one antenna on its site");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void theOldLandlineUsesItsWorstTierAndBreaksWhenCut(GameTestHelper helper) {
        BlockPos foot = new BlockPos(0, 1, 0);
        BlockPos first = new BlockPos(1, 1, 0), middle = new BlockPos(1, 1, 1), last = new BlockPos(1, 1, 2);
        BlockPos cabinet = new BlockPos(2, 1, 2);
        tower(helper, foot, 3, LatticeCable.HARDLINE);
        helper.setBlock(first, ModBlocks.HARDLINE_LANDLINE.get());
        helper.setBlock(middle, ModBlocks.SHIELDED_LANDLINE.get());
        helper.setBlock(last, ModBlocks.LANDLINE.get());
        Checks.mainframe(helper, cabinet);
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, last.above());
        UUID siteId = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(cabinet));

        helper.runAfterDelay(10, () -> {
            Antenna.Cabled wired = base(helper, foot).cabled();
            check(helper, wired != null && wired.runBlocks() == 3,
                    "three blocks of landline: " + (wired == null ? "none" : wired.runBlocks()));
            check(helper, wired != null && wired.cable() == Feeder.THIN,
                    "the thin block sets the tier: " + (wired == null ? "none" : wired.cable()));
            check(helper, wired != null && wired.lossDb() == Feeder.THIN.lossDb(3),
                    "three thin blocks of loss: " + (wired == null ? "none" : wired.lossDb()));
            Antenna antenna = standingAt(helper, foot);
            check(helper, antenna != null && near(antenna.gainDb(),
                            Antenna.gainOf(3) - Feeder.HARDLINE.lossDb(3) - Feeder.THIN.lossDb(3), 1.0e-9),
                    "the tower pays the thin landline loss: " + (antenna == null ? "gone" : antenna.gainDb()));

            helper.setBlock(last, ModBlocks.HARDLINE_LANDLINE.get());
            helper.runAfterDelay(4, () -> {
                Antenna.Cabled upgraded = base(helper, foot).cabled();
                check(helper, upgraded != null && upgraded.cable() == Feeder.SHIELDED,
                        "upgrading the thin block leaves shielded as the worst: "
                                + (upgraded == null ? "none" : upgraded.cable()));
                check(helper, upgraded != null && upgraded.lossDb() == Feeder.SHIELDED.lossDb(3),
                        "with shielded loss for the whole run: "
                                + (upgraded == null ? "none" : upgraded.lossDb()));

                helper.setBlock(middle, Blocks.AIR);
                helper.runAfterDelay(4, () -> {
                    check(helper, base(helper, foot).cabled() == null, "cut in the middle, the base is off the site");
                    Antenna lone = standingAt(helper, foot);
                    check(helper, lone != null && lone.cabled() == null, "the tower stays, bare");
                    check(helper, AntennaStore.of(helper.getLevel()).wiredTo(siteId) == 0,
                            "and the mainframe no longer counts it");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aBaseAgainstALandlineRackNeedsNoCable(GameTestHelper helper) {
        BlockPos foot = new BlockPos(0, 1, 0), rack = new BlockPos(1, 1, 0), cabinet = new BlockPos(2, 1, 0);
        tower(helper, foot, 3, LatticeCable.HARDLINE);
        Checks.mainframe(helper, cabinet);
        Checks.landlineRack(helper, rack);

        helper.runAfterDelay(10, () -> {
            Antenna.Cabled wired = base(helper, foot).cabled();
            check(helper, wired != null && wired.runBlocks() == 0 && wired.cable() == Feeder.NONE
                    && wired.lossDb() == 0.0, "against the rack it pays no landline loss");
            Antenna antenna = standingAt(helper, foot);
            check(helper, antenna != null && antenna.cabled() != null && antenna.landlineDb() == 0.0,
                    "and sits on the cabinet's site with nothing to pay");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLandlineRunStopsAtAHundredBlocks(GameTestHelper helper) {
        BlockPos foot = new BlockPos(0, 1, 0);
        tower(helper, foot, 2, LatticeCable.HARDLINE);
        for (int y = 1; y <= 31; y++) {
            for (BlockPos column : new BlockPos[]{new BlockPos(1, y, 0), new BlockPos(2, y, 1), new BlockPos(1, y, 2)}) {
                helper.setBlock(column, ModBlocks.HARDLINE_LANDLINE.get());
            }
        }
        for (BlockPos corner : new BlockPos[]{new BlockPos(2, 31, 0), new BlockPos(2, 1, 2), new BlockPos(0, 31, 2)}) {
            helper.setBlock(corner, ModBlocks.HARDLINE_LANDLINE.get());
        }
        for (int y = 31; y >= 28; y--) helper.setBlock(new BlockPos(0, y, 1), ModBlocks.HARDLINE_LANDLINE.get());
        BlockPos rack = new BlockPos(0, 27, 1);
        Checks.mainframe(helper, new BlockPos(0, 26, 1));
        Checks.landlineRack(helper, rack);

        helper.runAfterDelay(10, () -> {
            Antenna.Cabled wired = base(helper, foot).cabled();
            check(helper, wired != null && wired.runBlocks() == Antenna.Cabled.MOST_RUN_BLOCKS,
                    "a hundred blocks of landline join the base: "
                            + (wired == null ? "none" : wired.runBlocks()));
            check(helper, wired != null && wired.cable() == Feeder.HARDLINE
                    && wired.lossDb() == Feeder.HARDLINE.lossDb(Antenna.Cabled.MOST_RUN_BLOCKS),
                    "charged on hardline for the whole run");
            Antenna antenna = standingAt(helper, foot);
            check(helper, antenna != null && antenna.cabled() != null, "and the store has it on the site");

            helper.setBlock(rack, ModBlocks.HARDLINE_LANDLINE.get());
            BlockPos moved = new BlockPos(0, 25, 1);
            Checks.mainframe(helper, moved);
            Checks.landlineRack(helper, new BlockPos(0, 26, 1));
            UUID movedSite = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(moved));
            helper.runAfterDelay(10, () -> {
                check(helper, base(helper, foot).cabled() == null,
                        "one more block past a hundred and the base is off the site");
                Antenna lone = standingAt(helper, foot);
                check(helper, lone != null && lone.cabled() == null, "the tower remains, not on the site");
                check(helper, AntennaStore.of(helper.getLevel()).wiredTo(movedSite) == 0,
                        "and the mainframe does not count it");
                helper.succeed();
            });
        });
    }
}
