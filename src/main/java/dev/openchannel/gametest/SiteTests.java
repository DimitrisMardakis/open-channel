package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SiteTests {
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);

    private record Ground(AtomicInteger asked) implements PathLosses {
        @Override
        public float lossDb(net.minecraft.resources.ResourceKey<Level> dimension, Antenna a, Antenna b) {
            asked.incrementAndGet();
            return 40f;
        }
    }

    private static Antenna mast(Vec3 at, int height) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, at, height, Set.of(F), true, Feeder.HARDLINE);
    }

    private static float between(Relay relay, Antenna a, Antenna b) {
        for (Relay.Neighbour one : relay.neighbours(a.id())) {
            if (one.id().equals(b.id())) return one.quality();
        }
        return 0f;
    }

    @GameTest(template = "empty")
    public static void twoAntennasOfOneSiteTalkDownTheWire(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        Antenna a = mast(new Vec3(0, 64, 0), 32).cabledTo(site, Feeder.HARDLINE, 8);
        Antenna b = mast(new Vec3(3000, 64, 0), 32).cabledTo(site, Feeder.HARDLINE, 8);
        AtomicInteger asked = new AtomicInteger();
        Relay relay = new Relay(List.of(a, b), Level.OVERWORLD, MODEL, new Ground(asked), Relay.Settings.DEFAULTS);

        check(helper, between(relay, a, b) == 1f, "full quality down the wire: " + between(relay, a, b));
        check(helper, asked.get() == 0, "and the ground was never asked about: " + asked.get() + " traces");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoAntennasOfDifferentSitesGoOverTheAir(GameTestHelper helper) {
        Antenna a = mast(new Vec3(0, 64, 0), 32).cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 8);
        Antenna b = mast(new Vec3(600, 64, 0), 32).cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 8);
        AtomicInteger asked = new AtomicInteger();
        Relay relay = new Relay(List.of(a, b), Level.OVERWORLD, MODEL, new Ground(asked), Relay.Settings.DEFAULTS);

        check(helper, between(relay, a, b) == 0f, "stopped by the ground: " + between(relay, a, b));
        check(helper, asked.get() > 0, "because the ground was asked, which is what a site saves");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLandlineIsChargedOnEverythingTheAntennaDoes(GameTestHelper helper) {
        Antenna alone = mast(Vec3.ZERO, 32);
        Antenna tidy = mast(Vec3.ZERO, 32).cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 8);
        Antenna sprawling = mast(Vec3.ZERO, 32).cabledTo(UUID.randomUUID(), Feeder.THIN, 32);

        check(helper, alone.gainDb() > tidy.gainDb(), "joining a site costs something");
        check(helper, tidy.gainDb() > sprawling.gainDb(), "and sprawling on cheap cable costs a great deal more");
        check(helper, near(alone.gainDb() - tidy.gainDb(), 0.544, 0.01),
                "eight blocks of hardline is half a dB: " + (alone.gainDb() - tidy.gainDb()));

        double cheapCable = alone.gainDb() - sprawling.gainDb();
        check(helper, cheapCable > Antenna.DB_PER_DOUBLING,
                "a sprawl of thin cable costs more than doubling the mast is worth: " + round(cheapCable)
                        + " dB against " + round(Antenna.DB_PER_DOUBLING));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSiteCannotSprawlAcrossTheMap(GameTestHelper helper) {
        Antenna far = mast(Vec3.ZERO, 32).cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 600);
        check(helper, far.cabled() != null && far.cabled().runBlocks() == Antenna.Cabled.MOST_RUN_BLOCKS,
                "a 600-block run is not a landline: " + far.cabled().runBlocks());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void insideASiteEvenCheapCableCarries(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        Antenna a = mast(new Vec3(0, 64, 0), 32).cabledTo(site, Feeder.THIN, Antenna.Cabled.MOST_RUN_BLOCKS);
        Antenna b = mast(new Vec3(40, 64, 0), 32).cabledTo(site, Feeder.THIN, Antenna.Cabled.MOST_RUN_BLOCKS);
        Relay relay = new Relay(List.of(a, b), Level.OVERWORLD, MODEL, new Ground(new AtomicInteger()),
                Relay.Settings.DEFAULTS);
        check(helper, between(relay, a, b) == 1f,
                "the worst legal pair of landlines still carries: " + between(relay, a, b));
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCableRunPutsTwoControllersOnOneSite(GameTestHelper helper) {
        BlockPos far = new BlockPos(0, 1, 0), cable = new BlockPos(1, 1, 0);
        BlockPos cabinet = new BlockPos(2, 1, 0), touching = new BlockPos(2, 1, 1);
        helper.setBlock(far, ModBlocks.ANTENNA.get());
        helper.setBlock(touching, ModBlocks.ANTENNA.get());
        helper.setBlock(cable, ModBlocks.HARDLINE_LANDLINE.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        racks(helper, cabinet, 2);

        helper.runAfterDelay(3, () -> {
            Antenna.Cabled out = wiring(helper, far), close = wiring(helper, touching);
            check(helper, out != null, "the far controller found the cabinet down the cable");
            check(helper, close != null, "and the one against it found it directly");
            check(helper, out.siteId().equals(close.siteId()), "both on the same site");
            check(helper, out.runBlocks() == 1, "one block of cable: " + out.runBlocks());
            check(helper, out.cable() == Feeder.HARDLINE, "on hardline: " + out.cable());
            check(helper, close.runBlocks() == 0 && close.lossDb() == 0,
                    "and against the cabinet there is no cable to pay for: " + close.runBlocks());
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void cuttingTheCableCutsTheSite(GameTestHelper helper) {
        BlockPos far = new BlockPos(0, 1, 0), cable = new BlockPos(1, 1, 0);
        BlockPos cabinet = new BlockPos(2, 1, 0), touching = new BlockPos(2, 1, 1);
        helper.setBlock(far, ModBlocks.ANTENNA.get());
        helper.setBlock(touching, ModBlocks.ANTENNA.get());
        helper.setBlock(cable, ModBlocks.HARDLINE_LANDLINE.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        racks(helper, cabinet, 2);

        helper.runAfterDelay(3, () -> {
            check(helper, wiring(helper, far) != null, "wired to start with");
            helper.setBlock(cable, Blocks.AIR);
            helper.runAfterDelay(3, () -> {
                check(helper, wiring(helper, far) == null, "one block taken out and it is on its own again");
                check(helper, wiring(helper, touching) != null, "the one against the cabinet is untouched");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCabinetCarriesOneAntennaARack(GameTestHelper helper) {
        BlockPos far = new BlockPos(0, 1, 0), cable = new BlockPos(1, 1, 0);
        BlockPos cabinet = new BlockPos(2, 1, 0), touching = new BlockPos(2, 1, 1);
        helper.setBlock(far, ModBlocks.ANTENNA.get());
        helper.setBlock(touching, ModBlocks.ANTENNA.get());
        helper.setBlock(cable, ModBlocks.HARDLINE_LANDLINE.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        racks(helper, cabinet, 1);

        helper.runAfterDelay(3, () -> {
            check(helper, MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(cabinet)) == 1,
                    "one rack, room for one");
            check(helper, onSite(helper, touching), "the one against the cabinet is in, at no cable at all");
            check(helper, !onSite(helper, far), "and the one down a block of cable is out, for want of a rack");

            helper.setBlock(cabinet.above(2), ModBlocks.EQUIPMENT_RACK.get());
            helper.runAfterDelay(3, () -> {
                check(helper, onSite(helper, far), "a second rack and it is in");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMainframeWithNoRacksCarriesNothing(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 0), touching = new BlockPos(1, 1, 1);
        helper.setBlock(touching, ModBlocks.ANTENNA.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());

        helper.runAfterDelay(3, () -> {
            check(helper, wiring(helper, touching) != null, "it found the cabinet, which is a separate question");
            check(helper, !onSite(helper, touching), "but an empty cabinet carries nothing");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void racksCountThroughEachOther(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        racks(helper, cabinet, 5);

        helper.runAfterDelay(3, () -> {
            int room = MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(cabinet));
            check(helper, room == 5, "five racks in a column all count: " + room);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void aSiteIdFindsItsOwnMainframeBack(GameTestHelper helper) {
        for (BlockPos at : List.of(BlockPos.ZERO, new BlockPos(1, 2, 3), new BlockPos(-120_000, -59, 83_000))) {
            BlockPos back = MainframeBlock.positionOf(MainframeBlock.siteIdAt(Level.OVERWORLD, at));
            check(helper, back.equals(at), "there and back again for " + at + ": " + back);
        }
        helper.succeed();
    }

    private static boolean onSite(GameTestHelper helper, BlockPos at) {
        Vec3 where = Vec3.atCenterOf(helper.absolutePos(at));
        for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
            if (antenna.controller().distanceToSqr(where) < 0.5) return antenna.cabled() != null;
        }
        return false;
    }

    private static void racks(GameTestHelper helper, BlockPos cabinet, int many) {
        for (int i = 1; i <= many; i++) helper.setBlock(cabinet.above(i), ModBlocks.EQUIPMENT_RACK.get());
    }

    @Nullable
    private static Antenna.Cabled wiring(GameTestHelper helper, BlockPos at) {
        return helper.getBlockEntity(at) instanceof AntennaBlockEntity antenna ? antenna.cabled() : null;
    }

    private static String round(double db) {
        return String.format(java.util.Locale.ROOT, "%.2f", db);
    }

    private static boolean near(double a, double b, double slack) {
        return Math.abs(a - b) <= slack;
    }

    private static void check(GameTestHelper helper, boolean ok, String what) {
        if (!ok) helper.fail(what);
    }
}
