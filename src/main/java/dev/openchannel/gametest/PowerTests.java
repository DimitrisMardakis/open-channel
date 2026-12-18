package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.MainframeBlockEntity;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.compat.PowerGridSupport;
import dev.openchannel.power.ACPower;
import dev.openchannel.power.ACPowerInput;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.signal.Antenna;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicBoolean;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerTests {
    private PowerTests() {}

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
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

    private static boolean listed(GameTestHelper helper, BlockPos at) {
        Vec3 where = Vec3.atCenterOf(helper.absolutePos(at));
        for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
            if (antenna.controller().distanceToSqr(where) < 0.5) return true;
        }
        return false;
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anAntennaCostsTheSquareOfItsMast(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1), tall = new BlockPos(0, 1, 1), plain = new BlockPos(2, 1, 1);
        Checks.mainframe(helper, cabinet);
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(cabinet.above(2), ModBlocks.EQUIPMENT_RACK.get());
        Checks.antenna(helper, tall);
        Checks.antenna(helper, plain);
        for (int up = 1; up <= 3; up++) helper.setBlock(tall.above(up), ModBlocks.ANTENNA_MAST.get());
        helper.runAfterDelay(30, () -> {
            AntennaBlockEntity mast = (AntennaBlockEntity) helper.getBlockEntity(tall);
            check(helper, mast.mastBlocks() == 3, "three blocks of mast count: " + mast.mastBlocks());
            MainframeBlockEntity mainframe = (MainframeBlockEntity) helper.getBlockEntity(cabinet);
            check(helper, mainframe.antennas() == 2, "two antennas on the site: " + mainframe.antennas());
            check(helper, near(mainframe.requestedWatts(), 200 + 2 * 100 + 50 * 9 + 50),
                    "200 W, 100 W a rack, 50 W times three squared and 50 W: " + mainframe.requestedWatts());
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anAntennaOnItsOwnNeedsItsOwnFeed(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, ModBlocks.ANTENNA.get());
        AtomicBoolean feeding = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (feeding.get()) Checks.feed(helper, at);
        });
        helper.runAfterDelay(10, () -> {
            check(helper, listed(helper, at) != PowerGridSupport.isEnabled(),
                    "unfed, it is off with power grid and on without");
            feeding.set(true);
            helper.runAfterDelay(10, () -> {
                check(helper, listed(helper, at), "fed, it comes on");
                AntennaBlockEntity antenna = (AntennaBlockEntity) helper.getBlockEntity(at);
                check(helper, near(antenna.requestedWatts(), 50), "drawing one antenna's 50 W");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aSiteWithoutPowerTakesItsAntennasDown(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1), antenna = new BlockPos(0, 1, 1);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(antenna, ModBlocks.ANTENNA.get());
        helper.runAfterDelay(30, () -> {
            check(helper, listed(helper, antenna) != PowerGridSupport.isEnabled(),
                    "an unfed site's antenna is off with power grid, and on its site without it");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDeviceConnectorHoldsOnEverySideOfAnAntenna(GameTestHelper helper) {
        if (!PowerGridSupport.isEnabled()) {
            helper.succeed();
            return;
        }
        BlockPos antenna = new BlockPos(1, 1, 1);
        helper.setBlock(antenna, ModBlocks.ANTENNA.get());
        helper.runAfterDelay(2, () -> {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos plug = antenna.relative(side);
                PowerGridTestKit.deviceConnector(helper, plug, side.getOpposite());
                check(helper, PowerGridTestKit.connectorHolds(helper, plug), "a connector holds on the " + side);
                helper.setBlock(plug, net.minecraft.world.level.block.Blocks.AIR);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 300)
    public static void anAntennaWiredToARackGroupOnCableJoinsTheSite(GameTestHelper helper) {
        if (!PowerGridSupport.isEnabled()) {
            helper.succeed();
            return;
        }
        BlockPos cabinet = new BlockPos(1, 1, 1), plug = new BlockPos(0, 1, 1);
        BlockPos rack = new BlockPos(1, 10, 1), rackIn = new BlockPos(0, 10, 1), rackOut = new BlockPos(2, 10, 1);
        BlockPos antenna = new BlockPos(1, 20, 1), antennaPlug = new BlockPos(0, 20, 1);
        Checks.mainframe(helper, cabinet);
        helper.setBlock(rack, ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(antenna, ModBlocks.ANTENNA.get());
        PowerGridTestKit.deviceConnector(helper, plug, Direction.EAST);
        PowerGridTestKit.deviceConnector(helper, rackIn, Direction.EAST);
        PowerGridTestKit.deviceConnector(helper, rackOut, Direction.WEST);
        PowerGridTestKit.deviceConnector(helper, antennaPlug, Direction.EAST);
        helper.runAfterDelay(5, () -> {
            check(helper, PowerGridTestKit.wire(helper, plug, rackIn), "mainframe to the rack group");
            check(helper, PowerGridTestKit.wire(helper, rackOut, antennaPlug), "rack group on to the antenna");
            helper.runAfterDelay(60, () -> {
                Antenna.Cabled cabled = ((AntennaBlockEntity) helper.getBlockEntity(antenna)).cabled();
                check(helper, cabled != null && cabled.siteId().equals(
                        MainframeBlock.siteIdAt(Level.OVERWORLD, helper.absolutePos(cabinet))),
                        "the antenna is on the site through the rack group: " + cabled);
                check(helper, listed(helper, antenna), "and up, on the site's power");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 300)
    public static void anAntennaCordedToTheMainframeJoinsTheSite(GameTestHelper helper) {
        if (!PowerGridSupport.isEnabled()) {
            helper.succeed();
            return;
        }
        BlockPos cabinet = new BlockPos(1, 1, 1), plug = new BlockPos(0, 1, 1);
        BlockPos antenna = new BlockPos(1, 6, 1), antennaPlug = new BlockPos(0, 6, 1);
        Checks.mainframe(helper, cabinet);
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(antenna, ModBlocks.ANTENNA.get());
        PowerGridTestKit.deviceConnector(helper, plug, Direction.EAST);
        PowerGridTestKit.deviceConnector(helper, antennaPlug, Direction.EAST);
        helper.runAfterDelay(5, () -> {
            check(helper, PowerGridTestKit.cord(helper, plug, antennaPlug), "a copper cord between the connectors");
            helper.runAfterDelay(45, () -> {
                Antenna.Cabled cabled = ((AntennaBlockEntity) helper.getBlockEntity(antenna)).cabled();
                check(helper, cabled != null, "the antenna is on the site over the cord: " + cabled);
                check(helper, listed(helper, antenna), "and up");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 300)
    public static void anAntennaWiredOverCableJoinsTheSite(GameTestHelper helper) {
        if (!PowerGridSupport.isEnabled()) {
            helper.succeed();
            return;
        }
        BlockPos cabinet = new BlockPos(1, 1, 1), plug = new BlockPos(0, 1, 1);
        BlockPos antenna = new BlockPos(1, 10, 1), farPlug = new BlockPos(0, 10, 1);
        Checks.mainframe(helper, cabinet);
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(antenna, ModBlocks.ANTENNA.get());
        PowerGridTestKit.deviceConnector(helper, plug, Direction.EAST);
        PowerGridTestKit.deviceConnector(helper, farPlug, Direction.EAST);
        helper.runAfterDelay(5, () -> {
            check(helper, PowerGridTestKit.wire(helper, plug, farPlug), "a wire between the two connectors");
            helper.runAfterDelay(45, () -> {
                Antenna.Cabled cabled = ((AntennaBlockEntity) helper.getBlockEntity(antenna)).cabled();
                check(helper, cabled != null && cabled.siteId().equals(
                        MainframeBlock.siteIdAt(Level.OVERWORLD, helper.absolutePos(cabinet))),
                        "the antenna is on the mainframe's site over the cable: " + cabled);
                check(helper, listed(helper, antenna), "and up, on the site's power");
                helper.succeed();
            });
        });
    }
}
