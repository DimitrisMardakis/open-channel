package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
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
        return Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, at, height, Set.of(F), true, Feeder.HARDLINE);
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
    public static void insideASiteCheapCableCarriesOverHalfTheLongestRun(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        check(helper, acrossTheSite(site, Feeder.THIN, 64) == 1f, "thin cable is fine for 64 blocks at both ends");
        check(helper, acrossTheSite(site, Feeder.THIN, Antenna.Cabled.MOST_RUN_BLOCKS) == 0f, "but not for the longest run");
        check(helper, acrossTheSite(site, Feeder.SHIELDED, Antenna.Cabled.MOST_RUN_BLOCKS) == 1f, "that one needs shielded cable");
        helper.succeed();
    }

    private static float acrossTheSite(UUID site, Feeder feeder, int run) {
        Antenna a = mast(new Vec3(0, 64, 0), 32).cabledTo(site, feeder, run);
        Antenna b = mast(new Vec3(40, 64, 0), 32).cabledTo(site, feeder, run);
        return between(new Relay(List.of(a, b), Level.OVERWORLD, MODEL, new Ground(new AtomicInteger()),
                Relay.Settings.DEFAULTS), a, b);
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void racksCountThroughEachOther(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1);
        Checks.mainframe(helper, cabinet);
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

    private static void racks(GameTestHelper helper, BlockPos cabinet, int many) {
        for (int i = 1; i <= many; i++) helper.setBlock(cabinet.above(i), ModBlocks.EQUIPMENT_RACK.get());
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

    private static Antenna playtestMast(double x, AntennaRole role, @Nullable UUID site) {
        Antenna mast = new Antenna(UUID.randomUUID(), Level.OVERWORLD, "", role, new Vec3(x, 64, 0),
                new Vec3(x, 86, 0), 22, Set.of(F), Set.of(), true, Feeder.SHIELDED, null, false, List.of(),
                AntennaMatch.NONE, false, true);
        return site == null ? mast : mast.cabledTo(site, Feeder.SHIELDED, 2);
    }

    private static float heard(List<Antenna> masts, double talker, double listener) {
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        dev.openchannel.radio.RadioNetwork.RadioDevice hers = new dev.openchannel.radio.RadioNetwork.RadioDevice(
                UUID.randomUUID(), alice, Level.OVERWORLD, new Vec3(talker, 64, 2), F, true, true);
        dev.openchannel.radio.RadioNetwork.RadioDevice his = new dev.openchannel.radio.RadioNetwork.RadioDevice(
                UUID.randomUUID(), bob, Level.OVERWORLD, new Vec3(listener, 64, 2), F, true, true);
        Relay relay = new Relay(masts, Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS);
        var links = dev.openchannel.radio.RadioNetwork.Snapshot.of(List.of(hers, his), List.of(), MODEL)
                .withRelays(java.util.Map.of(Level.OVERWORLD, relay)).linksOf(alice);
        return links.isEmpty() ? 0f : links.getFirst().quality();
    }

    @GameTest(template = "empty")
    public static void twoSplitSitesCarryAVoiceBothWays(GameTestHelper helper) {
        UUID one = UUID.randomUUID(), two = UUID.randomUUID();
        List<Antenna> masts = List.of(
                playtestMast(0, AntennaRole.RECEIVES, one), playtestMast(2, AntennaRole.TRANSMITS, one),
                playtestMast(1130, AntennaRole.RECEIVES, two), playtestMast(1132, AntennaRole.TRANSMITS, two));
        float there = heard(masts, 0, 1130), back = heard(masts, 1130, 0);
        check(helper, there > 0.5f, "dev1 to dev2 through two split sites: " + there);
        check(helper, back > 0.5f, "and dev2 to dev1: " + back);

        List<Antenna> unwired = List.of(
                playtestMast(0, AntennaRole.RECEIVES, null), playtestMast(2, AntennaRole.TRANSMITS, null),
                playtestMast(1130, AntennaRole.RECEIVES, null), playtestMast(1132, AntennaRole.TRANSMITS, null));
        check(helper, heard(unwired, 0, 1130) == 0f, "with no mainframe the pairs are four lone aerials, and carry nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLoneBareMastPassesNothingOnAndADuplexedOneDoes(GameTestHelper helper) {
        List<Antenna> bare = List.of(playtestMast(0, AntennaRole.BOTH, null),
                playtestMast(1600, AntennaRole.BOTH, null));
        check(helper, heard(bare, 0, 1600) == 0f, "one bare aerial cannot hear and talk at once");
        List<Antenna> duplexed = List.of(playtestMast(0, AntennaRole.BOTH, null).withDuplexer(),
                playtestMast(1600, AntennaRole.BOTH, null));
        check(helper, heard(duplexed, 0, 1600) > 0f, "with a duplexer it can: " + heard(duplexed, 0, 1600));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theWindowListsEveryAntennaInReachWhateverItsRole(GameTestHelper helper) {
        Antenna listening = playtestMast(0, AntennaRole.RECEIVES, null);
        Antenna transmitting = playtestMast(1130, AntennaRole.TRANSMITS, null);
        Antenna off = playtestMast(1140, AntennaRole.NOTHING, null);
        Antenna faraway = playtestMast(40_000, AntennaRole.BOTH, null);
        Relay relay = new Relay(List.of(listening, transmitting, off, faraway), Level.OVERWORLD, MODEL,
                PathLosses.NONE, Relay.Settings.DEFAULTS);
        List<Relay.Neighbour> seen = relay.inReach(listening.id());
        check(helper, seen.size() == 2, "a listening aerial lists both in reach, and not the one 40 km off: " + seen.size());
        float one = relay.inReach(listening.id()).stream().filter(n -> n.id().equals(transmitting.id()))
                .findFirst().map(Relay.Neighbour::quality).orElse(0f);
        float other = relay.inReach(transmitting.id()).stream().filter(n -> n.id().equals(listening.id()))
                .findFirst().map(Relay.Neighbour::quality).orElse(0f);
        check(helper, one > 0f && one == other, "and each sees the other the same: " + one + " / " + other);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aListeningTowerGivesNothingToTheRadiosBesideIt(GameTestHelper helper) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        Antenna ar = playtestMast(0, AntennaRole.RECEIVES, a)
                .withPanels(List.of(Antenna.Panel.upright(90, 0)));
        Antenna br = playtestMast(1600, AntennaRole.RECEIVES, b), bt = playtestMast(1602, AntennaRole.TRANSMITS, b);
        check(helper, heard(List.of(ar, br, bt), 0, 1600) == 0f, "with nothing sending at A, A reaches nobody at B");
        for (double listener : new double[]{0, 200}) {
            check(helper, heard(List.of(ar, br, bt), 1600, listener) == heard(List.of(br, bt), 1600, listener),
                    "and A's listening tower adds nothing for a radio at " + listener);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anAerialThatCannotTalkServesOnlyTheRadiosBesideIt(GameTestHelper helper) {
        Antenna first = playtestMast(0, AntennaRole.BOTH, null).withDuplexer();
        Antenna last = playtestMast(1130, AntennaRole.BOTH, null);
        List<Antenna> bare = List.of(first, last), duplexed = List.of(first, last.withDuplexer());
        check(helper, heard(bare, 0, 1130) > 0f, "beside a bare aerial, the radio hears what it hears");
        check(helper, heard(bare, 0, 1700) == 0f,
                "but 570 blocks past it, nothing, since a bare aerial cannot talk after it has listened");
        check(helper, heard(duplexed, 0, 1700) > 0f, "with a duplexer it can: " + heard(duplexed, 0, 1700));
        helper.succeed();
    }
}
