package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.AntennaUpkeep;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.LatticeTower;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.FmDipole;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LatticeAntennaTests {
    private static final BlockPos FOOT = new BlockPos(1, 1, 1);
    private static final BlockPos ABOVE_THE_FRAME = new BlockPos(1, 5, 1);

    private LatticeAntennaTests() {}

    private static BlockState lattice(LatticeCable cable) {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, cable);
    }

    private static void build(GameTestHelper helper, BlockPos foot, int height, LatticeCable cable) {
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

    private static boolean near(double a, double b, double slack) {
        return Math.abs(a - b) <= slack;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aLatticeTowerOnABaseBecomesAnAntenna(GameTestHelper helper) {
        build(helper, FOOT, 6, LatticeCable.HARDLINE);
        helper.setBlock(FOOT.above(2), lattice(LatticeCable.SHIELDED));
        helper.runAfterDelay(2, () -> {
            Antenna antenna = standingAt(helper, FOOT);
            check(helper, antenna != null, "the base with its tower is in the store");
            check(helper, antenna.mastBlocks() == 6, "the tower height is the mast height: " + antenna.mastBlocks());
            check(helper, antenna.feeder() == Feeder.SHIELDED,
                    "the worst cable in the tower is the feeder: " + antenna.feeder());
            check(helper, near(antenna.gainDb(),
                            Antenna.gainOf(6) - Feeder.SHIELDED.lossDb(6), 0.001),
                    "worth what six blocks on shielded cable are worth: " + antenna.gainDb());
            check(helper, near(antenna.tip().y - antenna.controller().y, 6, 0.001),
                    "the signal leaves the top of the tower: " + (antenna.tip().y - antenna.controller().y));
            check(helper, antenna.role() == AntennaRole.NOTHING, "a new tower does nothing by itself");
            check(helper, antenna.passesEverything(), "a new tower passes everything");
            check(helper, antenna.id().equals(AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(FOOT))),
                    "the base position is the antenna position");
            helper.succeed();
        });
    }

    private static boolean bracketsOnly(BlockState state, Direction... sides) {
        java.util.List<Direction> wanted = java.util.List.of(sides);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (state.getValue(TestLatticeBlock.bracket(side)) != wanted.contains(side)) return false;
        }
        return true;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void latticesSideBySideAreBoltedTogether(GameTestHelper helper) {
        build(helper, FOOT, 3, LatticeCable.HARDLINE);
        BlockPos in = FOOT.above(2), arm = in.east();
        helper.runAfterDelay(2, () -> {
            check(helper, bracketsOnly(helper.getBlockState(in)), "a lattice with only others above and below has no bracket");
            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            BlockPos spot = helper.absolutePos(arm);
            BlockState placed = ModBlocks.TEST_LATTICE.get().getStateForPlacement(new BlockPlaceContext(player,
                    InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.TEST_LATTICE_ITEM.get()),
                    new BlockHitResult(Vec3.atCenterOf(spot), Direction.UP, spot, false)));
            check(helper, placed != null && bracketsOnly(placed, Direction.WEST), "the new one has its half towards the tower: " + placed);
            helper.setBlock(arm, placed);
            check(helper, bracketsOnly(helper.getBlockState(in), Direction.EAST), "the tower gets the other half");
            check(helper, helper.getBlockState(in).getValue(TestLatticeBlock.CABLE) == LatticeCable.HARDLINE, "and keeps its cable");
            check(helper, bracketsOnly(helper.getBlockState(FOOT.above(3))) && bracketsOnly(helper.getBlockState(FOOT.above(1))),
                    "the lattices above and below get none");
            check(helper, bracketsOnly(placed.rotate(Rotation.CLOCKWISE_90), Direction.NORTH)
                    && bracketsOnly(placed.mirror(Mirror.FRONT_BACK), Direction.EAST), "it turns and mirrors with the block");
            check(helper, helper.getBlockState(in).getShape(helper.getLevel(), helper.absolutePos(in)).max(Direction.Axis.X) == 1,
                    "the hitbox reaches the side of the block there");
            helper.runAfterDelay(2, () -> {
                Antenna antenna = standingAt(helper, FOOT);
                check(helper, antenna != null && antenna.mastBlocks() == 3, "an arm doesn't change the tower");
                helper.setBlock(arm, Blocks.STONE);
                check(helper, bracketsOnly(helper.getBlockState(in)), "another block gets no bracket");
                helper.setBlock(arm, Blocks.AIR);
                check(helper, bracketsOnly(helper.getBlockState(in)), "and without the arm it is gone");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void anFmDipoleOnTopIsTheFmRadiator(GameTestHelper helper) {
        build(helper, FOOT, 6, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            Antenna both = standingAt(helper, FOOT);
            check(helper, both != null && !both.diplexed() && both.match() == AntennaMatch.NONE,
                    "with no modules cabled in, the antenna is plain");
            helper.setBlock(FOOT.above(7), ModBlocks.FM_DIPOLE.get());
            helper.runAfterDelay(2, () -> {
                Antenna tuned = standingAt(helper, FOOT);
                check(helper, tuned != null && tuned.fmDipole(),
                        "an FM dipole on top of the tower is the antenna's FM radiator");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aBaseWithoutATowerIsNotAnAntenna(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        helper.runAfterDelay(2, () -> {
            check(helper, standingAt(helper, FOOT) == null, "a bare base is not an antenna");
            for (int i = 1; i <= 3; i++) helper.setBlock(FOOT.above(i), lattice(LatticeCable.THIN));
            helper.runAfterDelay(2, () -> {
                Antenna antenna = standingAt(helper, FOOT);
                check(helper, antenna != null && antenna.mastBlocks() == 3,
                        "a tower added above it makes an antenna");
                check(helper, antenna != null && antenna.feeder() == Feeder.THIN, "on thin cable");
                for (int i = 1; i <= 3; i++) helper.setBlock(FOOT.above(i), Blocks.AIR);
                helper.runAfterDelay(2, () -> {
                    check(helper, standingAt(helper, FOOT) == null, "taking the tower down forgets it");
                    check(helper, AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(FOOT)) == null,
                            "and leaves nothing at the base in the store");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void changingTheTowerUpdatesItsAntenna(GameTestHelper helper) {
        build(helper, FOOT, 4, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            Antenna first = standingAt(helper, FOOT);
            check(helper, first != null && first.mastBlocks() == 4 && first.feeder() == Feeder.HARDLINE,
                    "four blocks on hardline to start with");
            UUID id = first.id();
            helper.setBlock(FOOT.above(2), lattice(LatticeCable.THIN));
            helper.setBlock(FOOT.above(5), lattice(LatticeCable.SHIELDED));
            helper.runAfterDelay(2, () -> {
                Antenna taller = standingAt(helper, FOOT);
                check(helper, taller != null && taller.id().equals(id), "the same antenna grows taller");
                check(helper, taller != null && taller.mastBlocks() == 5, "five blocks now: "
                        + (taller == null ? "gone" : taller.mastBlocks()));
                check(helper, taller != null && taller.feeder() == Feeder.THIN,
                        "one thin section still sets the feeder: " + (taller == null ? "gone" : taller.feeder()));
                helper.setBlock(FOOT.above(5), Blocks.AIR);
                helper.runAfterDelay(2, () -> {
                    Antenna shorter = standingAt(helper, FOOT);
                    check(helper, shorter != null && shorter.mastBlocks() == 4,
                            "cutting the top off shortens it to four");
                    check(helper, shorter != null && shorter.feeder() == Feeder.THIN,
                            "and the remaining thin section is still the feeder");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void takingTheBaseAwayForgetsItsAntenna(GameTestHelper helper) {
        build(helper, FOOT, 4, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            check(helper, standingAt(helper, FOOT) != null, "up it goes");
            helper.setBlock(FOOT, Blocks.AIR);
            helper.runAfterDelay(2, () -> {
                check(helper, standingAt(helper, FOOT) == null, "and off the list it comes");
                check(helper, AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(FOOT)) == null,
                        "the store forgets the base");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLatticeTowerOutgrowsItsFreeRiseAndNeedsStays(GameTestHelper helper) {
        int tall = AntennaMast.FREE_RISE + 8;
        build(helper, ABOVE_THE_FRAME, tall, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            Antenna antenna = standingAt(helper, ABOVE_THE_FRAME);
            check(helper, antenna != null, "the tower is in the store");
            check(helper, antenna != null && antenna.mastBlocks() == AntennaMast.FREE_RISE,
                    "a lattice counts only as far as it is held up: "
                            + (antenna == null ? "gone" : antenna.mastBlocks()));
            LatticeTower.Measure tower = LatticeTower.measure(helper.getLevel(),
                    helper.absolutePos(ABOVE_THE_FRAME));
            check(helper, tower.standing() == tall, "all of it is standing there: " + tower.standing());
            check(helper, !tower.held(), "and it needs a stay");
            check(helper, ((AntennaBaseBlockEntity) helper.getBlockEntity(ABOVE_THE_FRAME)).height()
                    == AntennaMast.FREE_RISE, "the base reports the held height");
            helper.setBlock(ABOVE_THE_FRAME.above(AntennaMast.FREE_RISE).east(), Blocks.STONE);
            helper.runAfterDelay(2, () -> {
                Antenna stayed = standingAt(helper, ABOVE_THE_FRAME);
                check(helper, stayed != null && stayed.mastBlocks() == tall,
                        "stayed at the top of its free rise, the whole tower counts: "
                                + (stayed == null ? "gone" : stayed.mastBlocks()));
                check(helper, LatticeTower.measure(helper.getLevel(),
                        helper.absolutePos(ABOVE_THE_FRAME)).held(), "and nothing is standing there for nothing");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void withoutTheSupportRuleTheWholeTowerCounts(GameTestHelper helper) {
        int tall = AntennaMast.FREE_RISE + 8;
        build(helper, ABOVE_THE_FRAME, tall, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Antenna before = standingAt(helper, ABOVE_THE_FRAME);
            check(helper, before != null && before.mastBlocks() == AntennaMast.FREE_RISE, "the rule is on by default");
            Antenna off;
            LatticeTower.Measure tower;
            OpenChannelConfig.LATTICE_NEEDS_SUPPORT.set(false);
            try {
                AntennaUpkeep.measureTowers(server);
                off = standingAt(helper, ABOVE_THE_FRAME);
                tower = LatticeTower.measure(helper.getLevel(), helper.absolutePos(ABOVE_THE_FRAME));
            } finally {
                OpenChannelConfig.LATTICE_NEEDS_SUPPORT.set(true);
                AntennaUpkeep.measureTowers(server);
            }
            check(helper, off != null && off.mastBlocks() == tall && tower.held(),
                    "off, a standing tower counts to the top at once: " + (off == null ? "gone" : off.mastBlocks()));
            Antenna after = standingAt(helper, ABOVE_THE_FRAME);
            check(helper, after != null && after.mastBlocks() == AntennaMast.FREE_RISE,
                    "on again, only the held part counts: " + (after == null ? "gone" : after.mastBlocks()));
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLatticeColumnBesideItStaysNothing(GameTestHelper helper) {
        build(helper, ABOVE_THE_FRAME, AntennaMast.FREE_RISE + 8, LatticeCable.HARDLINE);
        helper.runAfterDelay(2, () -> {
            for (int i = AntennaMast.FREE_RISE - 2; i <= AntennaMast.FREE_RISE + 2; i++) {
                helper.setBlock(ABOVE_THE_FRAME.above(i).east(), lattice(LatticeCable.HARDLINE));
            }
            helper.runAfterDelay(2, () -> {
                Antenna antenna = standingAt(helper, ABOVE_THE_FRAME);
                check(helper, antenna != null && antenna.mastBlocks() == AntennaMast.FREE_RISE,
                        "lattice braces no lattice: " + (antenna == null ? "gone" : antenna.mastBlocks()));
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void cableAboveTheLastStayIsNotChargedFor(GameTestHelper helper) {
        build(helper, ABOVE_THE_FRAME, AntennaMast.FREE_RISE, LatticeCable.HARDLINE);
        for (int i = AntennaMast.FREE_RISE + 1; i <= AntennaMast.FREE_RISE + 6; i++) {
            helper.setBlock(ABOVE_THE_FRAME.above(i), lattice(LatticeCable.THIN));
        }
        helper.runAfterDelay(2, () -> {
            LatticeTower.Measure tower = LatticeTower.measure(helper.getLevel(),
                    helper.absolutePos(ABOVE_THE_FRAME));
            check(helper, tower.counted() == AntennaMast.FREE_RISE,
                    "counted to the free rise: " + tower.counted());
            check(helper, tower.standing() == AntennaMast.FREE_RISE + 6,
                    "standing higher: " + tower.standing());
            check(helper, tower.feeder() == Feeder.HARDLINE,
                    "and the thin blocks above it are charged for nothing: " + tower.feeder());
            Antenna antenna = standingAt(helper, ABOVE_THE_FRAME);
            check(helper, antenna != null && antenna.mastBlocks() == AntennaMast.FREE_RISE
                    && antenna.feeder() == Feeder.HARDLINE, "which is what gets written down");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aDipoleAboveTheBracedPartDoesNotCount(GameTestHelper helper) {
        int height = dev.openchannel.config.OpenChannelConfig.latticeFreeRise() + 4;
        BlockPos foot = ABOVE_THE_FRAME;
        build(helper, foot, height, LatticeCable.HARDLINE);
        helper.setBlock(foot.above(height + 1), ModBlocks.FM_DIPOLE.get());
        AntennaBaseBlockEntity base = (AntennaBaseBlockEntity) helper.getBlockEntity(foot);
        check(helper, base.dipole() == FmDipole.NOT_BRACED && !base.fmDipole(),
                "the dipole sits above what the tower holds: " + base.dipole());
        helper.setBlock(foot.above(8).east(), Blocks.STONE);
        base.remeasure();
        check(helper, base.dipole() == FmDipole.WORKS && base.fmDipole(), "braced halfway, it works: " + base.dipole());
        helper.succeed();
    }
}
