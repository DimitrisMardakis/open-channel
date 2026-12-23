package dev.openchannel.gametest;

import dev.openchannel.block.MainframeFront;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.MainframeBlockEntity;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.compat.PowerGridSupport;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.power.ACPower;
import dev.openchannel.power.ACPowerInput;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerTests {
    private PowerTests() {}

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    private static BlockState lattice() {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE);
    }

    private static void tower(GameTestHelper helper, BlockPos foot, int height) {
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= height; i++) helper.setBlock(foot.above(i), lattice());
    }

    @GameTest(template = "empty")
    public static void acReadingsAddUp(GameTestHelper helper) {
        ACPower mains = ACPower.drawing(1080, 120, 60, 0.9);
        check(helper, near(mains.rmsCurrent(), 10), "1080 W at 120 V and 0.9 is 10 A: " + mains.rmsCurrent());
        check(helper, near(mains.realPower(), 1080), "real power comes back out: " + mains.realPower());
        check(helper, near(mains.apparentPower(), 1200), "apparent power is V times I: " + mains.apparentPower());
        check(helper, near(Math.hypot(mains.realPower(), mains.reactivePower()), mains.apparentPower()),
                "the power triangle closes");
        check(helper, near(mains.peakVoltage(), 120 * Math.sqrt(2)), "peak is root two times rms");
        check(helper, near(mains.period(), 1.0 / 60), "a 60 Hz cycle lasts a sixtieth of a second");
        check(helper, near(mains.instantVoltage(mains.period() / 4), mains.peakVoltage()),
                "a quarter cycle in, the voltage is at its peak");
        check(helper, !ACPower.NONE.live() && mains.live(), "no supply is not live, mains is");
        check(helper, ACPowerInput.feOf(200) == 10, "200 W is 10 FE a tick at 1 J per FE");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theRackLampsScaleWithTheLimit(GameTestHelper helper) {
        for (int[] one : new int[][]{{0, 16, 0}, {1, 16, 1}, {5, 16, 5}, {16, 16, 16}, {3, 8, 3}, {1, 32, 1}, {20, 32, 10},
                {31, 32, 15}, {32, 32, 16}, {1, 256, 1}, {255, 256, 15}, {256, 256, 16}}) {
            int lit = new MainframeFront.Panel(true, one[0], one[1], 0, 0, false).lit();
            check(helper, lit == one[2], one[0] + " of " + one[1] + " racks lights " + lit);
        }
        check(helper, new MainframeFront.Panel(false, 5, 16, 900, 0, false).lit() == 0, "no power, no lamps");
        check(helper, new MainframeFront.Panel(false, 5, 16, 900, 0, false).needle() == 0, "and the needle rests");
        check(helper, near(new MainframeFront.Panel(true, 5, 16, 100_000, 0, false).needle(), 1)
                && near(new MainframeFront.Panel(true, 5, 16, 1_000, 0, false).needle(), 1 / 3.0), "ten times the watts is a third of the scale");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void theMainframeShowsItsRacksAndAnAntennaLeftOut(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(2, 1, 0), foot = helper.absolutePos(new BlockPos(0, 1, 0));
        AntennaStore store = AntennaStore.of(helper.getLevel());
        Checks.mainframe(helper, cabinet);
        MainframeBlockEntity mainframe = (MainframeBlockEntity) helper.getBlockEntity(cabinet);
        int limit = dev.openchannel.config.OpenChannelConfig.rackCapacity();
        store.measure(foot, 4, dev.openchannel.signal.Feeder.HARDLINE, new Antenna.Cabled(
                MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(cabinet)), dev.openchannel.signal.Feeder.HARDLINE, 1));
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, mainframe.panel().powered() && mainframe.panel().leftOut() == 1
                        && mainframe.panel().racks() == 0, "more antennas than racks: " + mainframe.panel()))
                .thenExecute(() -> helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get()))
                .thenWaitUntil(() -> check(helper, mainframe.panel().leftOut() == 0 && mainframe.panel().racks() == 1
                        && mainframe.panel().limit() == limit, "a rack clears the fault: " + mainframe.panel()))
                .thenExecute(() -> {
                    store.forget(foot);
                    check(helper, PowerGridSupport.isEnabled() == mainframe.panel().watts() > 0, "watts only with Power Grid");
                    var registries = helper.getLevel().registryAccess();
                    MainframeBlockEntity client = new MainframeBlockEntity(BlockPos.ZERO, mainframe.getBlockState());
                    client.loadWithComponents(mainframe.getUpdateTag(registries), registries);
                    check(helper, client.panel().equals(mainframe.panel()), "players get the same panel");
                    check(helper, says(mainframe, 8, 3).equals("racks") && says(mainframe, 5, 9.7).startsWith("uses")
                            && says(mainframe, 3.2, 13.6).equals("power_on") && says(mainframe, 5.4, 13.6).equals("fault_none")
                            && MainframeFront.describe(mainframe.panel(), 12, 13.6) == null, "each part says what it is");
                })
                .thenExecute(() -> {
                    for (int i = 2; i <= limit; i++) helper.setBlock(cabinet.above(i), ModBlocks.EQUIPMENT_RACK.get());
                })
                .thenWaitUntil(() -> check(helper, mainframe.panel().racks() == limit, "as many racks as fit: " + mainframe.panel()))
                .thenExecute(() -> {
                    check(helper, mainframe.panel().lit() == MainframeFront.LAMPS && !mainframe.panel().fault(), "full is not a fault");
                    helper.setBlock(cabinet.above(limit + 1), ModBlocks.EQUIPMENT_RACK.get());
                })
                .thenWaitUntil(() -> check(helper, mainframe.panel().fault() && mainframe.panel().racks() == limit
                        && says(mainframe, 5.4, 13.6).equals("fault_racks"), "one rack too many is: " + mainframe.panel()))
                .thenExecute(() -> helper.setBlock(cabinet.above(limit + 1), net.minecraft.world.level.block.Blocks.AIR))
                .thenWaitUntil(() -> check(helper, !mainframe.panel().fault(), "taking it away clears it: " + mainframe.panel()))
                .thenSucceed();
    }

    private static String says(MainframeBlockEntity mainframe, double u, double v) {
        var text = MainframeFront.describe(mainframe.panel(), u, v);
        return text != null && text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                ? words.getKey().replace("message.openchannel.mainframe_", "") : "";
    }

    @GameTest(template = "empty")
    public static void aMainframeFacesWhoeverPlacesIt(GameTestHelper helper) {
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        for (Direction looking : Direction.Plane.HORIZONTAL) {
            player.setYRot(looking.toYRot());
            var context = new net.minecraft.world.item.context.BlockPlaceContext(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.ItemStack.EMPTY, new net.minecraft.world.phys.BlockHitResult(
                    helper.absolutePos(BlockPos.ZERO).getCenter(), Direction.UP, helper.absolutePos(BlockPos.ZERO), false));
            check(helper, ModBlocks.MAINFRAME.get().getStateForPlacement(context).getValue(MainframeBlock.FACING)
                    == looking.getOpposite(), "placed looking " + looking);
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMainframeTakesFeThroughItsCapability(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.runAfterDelay(2, () -> {
            check(helper, helper.getBlockEntity(cabinet) instanceof MainframeBlockEntity, "a mainframe block entity");
            int taken = Checks.feed(helper, cabinet);
            check(helper, taken > 0, "it takes FE like any other FE device: " + taken);
            check(helper, Checks.feed(helper, cabinet) == 0, "but no more than it asked for in one tick");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void anUnfedMainframeShutsDownOnlyWithPowerGrid(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        AtomicBoolean feeding = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (feeding.get()) Checks.feed(helper, cabinet);
        });
        helper.runAfterDelay(30, () -> {
            int room = MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(cabinet));
            if (!PowerGridSupport.isEnabled()) {
                check(helper, room == 1, "without power grid a mainframe runs unfed: " + room);
                helper.succeed();
                return;
            }
            check(helper, room == 0, "with power grid an unfed mainframe has no room: " + room);
            feeding.set(true);
            helper.runAfterDelay(5, () -> {
                MainframeBlockEntity mainframe = (MainframeBlockEntity) helper.getBlockEntity(cabinet);
                check(helper, mainframe.powered(), "fed, it starts up");
                check(helper, MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(cabinet)) == 1,
                        "and its rack counts again");
                check(helper, near(mainframe.power().supply().realPower(), 300),
                        "running on 200 W plus 100 W a rack: " + mainframe.power().supply().realPower());
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aRackPassesFeOnToItsMainframe(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1), rack = cabinet.above();
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.setBlock(rack, ModBlocks.EQUIPMENT_RACK.get());
        helper.onEachTick(() -> Checks.feed(helper, rack));
        helper.runAfterDelay(10, () -> {
            MainframeBlockEntity mainframe = (MainframeBlockEntity) helper.getBlockEntity(cabinet);
            check(helper, mainframe.powered(), "fed through the rack on it, the mainframe runs");
            check(helper, MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(cabinet)) == 1,
                    "with its rack");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void racksAgainstEachOtherDrawAsOne(GameTestHelper helper) {
        BlockPos bottom = new BlockPos(1, 1, 1), middle = bottom.above(), top = middle.above();
        for (BlockPos at : new BlockPos[] {bottom, middle, top}) helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        helper.onEachTick(() -> Checks.feed(helper, top));
        helper.runAfterDelay(10, () -> {
            double drawn = 0;
            for (BlockPos at : new BlockPos[] {bottom, middle, top}) {
                RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
                check(helper, rack.powered(), "every rack in the group runs off the one feed: " + at);
                drawn += rack.requestedWatts();
            }
            check(helper, near(drawn, 300), "and the group draws 100 W a rack, once: " + drawn);
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 300)
    public static void racksWiredOverCableRunOffTheMainframe(GameTestHelper helper) {
        if (!PowerGridSupport.isEnabled()) {
            helper.succeed();
            return;
        }
        BlockPos cabinet = new BlockPos(1, 1, 1), plug = new BlockPos(0, 1, 1);
        BlockPos low = new BlockPos(1, 10, 1), high = low.above(), farPlug = new BlockPos(0, 10, 1);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.setBlock(low, ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(high, ModBlocks.EQUIPMENT_RACK.get());
        PowerGridTestKit.deviceConnector(helper, plug, Direction.EAST);
        PowerGridTestKit.deviceConnector(helper, farPlug, Direction.EAST);
        AtomicBoolean feeding = new AtomicBoolean(true);
        helper.onEachTick(() -> {
            if (feeding.get()) Checks.feed(helper, cabinet);
        });
        helper.runAfterDelay(5, () -> {
            check(helper, PowerGridTestKit.wire(helper, plug, farPlug), "a wire between the two connectors");
            helper.runAfterDelay(45, () -> {
                int room = MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(cabinet));
                check(helper, room == 2, "both racks of the unfed wired group count: " + room);
                RackBlockEntity far = (RackBlockEntity) helper.getBlockEntity(high);
                check(helper, far.powered(), "running on the mainframe's power");
                check(helper, near(far.requestedWatts(), 0), "and drawing nothing of their own");
                MainframeBlockEntity mainframe = (MainframeBlockEntity) helper.getBlockEntity(cabinet);
                check(helper, near(mainframe.requestedWatts(), 200 + 2 * 100),
                        "the mainframe pays for them: " + mainframe.requestedWatts());
                feeding.set(false);
                helper.runAfterDelay(60, () -> {
                    int left = MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(cabinet));
                    check(helper, left == 0, "and they go down with the mainframe: " + left);
                    check(helper, !far.powered(), "the far racks too");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aSitePaysForItsAntennasOnTopOfItsMainframeAndRacks(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(2, 1, 0), cable = new BlockPos(1, 1, 0), foot = new BlockPos(0, 1, 0);
        tower(helper, foot, 4);
        helper.setBlock(cable, ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, cabinet);
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, cable.above());
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(cabinet));

        helper.runAfterDelay(10, () -> {
            AntennaStore store = AntennaStore.of(helper.getLevel());
            double four = store.wattsWiredTo(site);
            check(helper, four > 0, "a wired tower draws power on its site: " + four);
            check(helper, near(four, OpenChannelConfig.antennaWatts(4)),
                    "what four blocks of tower cost: " + four);
            MainframeBlockEntity mainframe = (MainframeBlockEntity) helper.getBlockEntity(cabinet);
            check(helper, near(mainframe.requestedWatts(), OpenChannelConfig.mainframeWatts(2) + four),
                    "the mainframe pays its own share and the tower's: " + mainframe.requestedWatts());

            for (int i = 5; i <= 8; i++) helper.setBlock(foot.above(i), lattice());
            helper.runAfterDelay(10, () -> {
                double eight = AntennaStore.of(helper.getLevel()).wattsWiredTo(site);
                check(helper, near(eight, OpenChannelConfig.antennaWatts(8)),
                        "twice the tower costs what eight blocks cost: " + eight);
                check(helper, near(eight, four * 4), "which is four times as much: " + eight + " against " + four);

                helper.setBlock(cable, Blocks.AIR);
                helper.runAfterDelay(10, () -> {
                    check(helper, near(AntennaStore.of(helper.getLevel()).wattsWiredTo(site), 0),
                            "a tower off the site costs the mainframe nothing");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty")
    public static void withThePowerSwitchOffASitePaysNothingForItsAntennas(GameTestHelper helper) {
        AntennaStore store = new AntennaStore();
        UUID site = UUID.randomUUID();
        store.remember(new BlockPos(1, 1, 1), "", null, 4, Feeder.HARDLINE,
                new Antenna.Cabled(site, Feeder.HARDLINE, 1), false);
        double watts = store.wattsWiredTo(site);
        check(helper, watts > 0, "with the switch on, a wired tower draws: " + watts);

        boolean was = OpenChannelConfig.ANTENNAS_NEED_POWER.get();
        try {
            OpenChannelConfig.ANTENNAS_NEED_POWER.set(false);
            check(helper, store.wattsWiredTo(site) == 0, "switch off, the site pays nothing for it");
        } finally {
            OpenChannelConfig.ANTENNAS_NEED_POWER.set(was);
        }
        check(helper, near(store.wattsWiredTo(site), watts), "and switching it back on pays again: " + store.wattsWiredTo(site));
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void aSiteWithoutPowerTakesItsAntennasOffTheSite(GameTestHelper helper) {
        if (!PowerGridSupport.isEnabled()) {
            helper.succeed();
            return;
        }
        BlockPos cabinet = new BlockPos(2, 1, 0), cable = new BlockPos(1, 1, 0), foot = new BlockPos(0, 1, 0);
        tower(helper, foot, 4);
        helper.setBlock(cable, ModBlocks.SHIELDED_LANDLINE.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, cable.above());
        BlockPos base = helper.absolutePos(foot);
        AtomicBoolean feeding = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (feeding.get()) Checks.feed(helper, cabinet);
        });

        helper.runAfterDelay(30, () -> {
            check(helper, ((AntennaBaseBlockEntity) helper.getBlockEntity(foot)).cabled() != null,
                    "the tower still knows which site it is wired to");
            AntennaStore store = AntennaStore.of(helper.getLevel());
            check(helper, store.leftOffSite(helper.getLevel(), base),
                    "an unpowered site leaves its tower off the site");
            Antenna standing = null;
            for (Antenna antenna : store.antennas(helper.getLevel())) {
                if (antenna.controller().distanceToSqr(Vec3.atCenterOf(base)) < 1.0e-6) standing = antenna;
            }
            check(helper, standing != null && standing.cabled() == null,
                    "and the network sees it standing alone");

            feeding.set(true);
            helper.runAfterDelay(30, () -> {
                check(helper, !store.leftOffSite(helper.getLevel(), base),
                        "fed, the tower is back on its site");
                Antenna powered = null;
                for (Antenna antenna : store.antennas(helper.getLevel())) {
                    if (antenna.controller().distanceToSqr(Vec3.atCenterOf(base)) < 1.0e-6) powered = antenna;
                }
                check(helper, powered != null && powered.cabled() != null,
                        "and the network has it wired again");
                UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(cabinet));
                double watts = store.wattsWiredTo(site);
                check(helper, watts > 0, "paying for it again: " + watts);
                helper.succeed();
            });
        });
    }
}
