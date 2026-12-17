package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMode;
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
import net.minecraft.nbt.CompoundTag;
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
    public static void aSiteSharesOneFrequencyList(GameTestHelper helper) {
        BlockPos far = new BlockPos(0, 1, 0), cable = new BlockPos(1, 1, 0);
        BlockPos cabinet = new BlockPos(2, 1, 0), touching = new BlockPos(2, 1, 1);
        helper.setBlock(far, ModBlocks.ANTENNA.get());
        helper.setBlock(touching, ModBlocks.ANTENNA.get());
        helper.setBlock(cable, ModBlocks.HARDLINE_LANDLINE.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        racks(helper, cabinet, 2);
        Frequency other = Frequency.ofHundredths(10110);

        helper.runAfterDelay(3, () -> {
            AntennaBlockEntity one = (AntennaBlockEntity) helper.getBlockEntity(far);
            AntennaBlockEntity two = (AntennaBlockEntity) helper.getBlockEntity(touching);
            check(helper, one.sharesSiteList() && two.sharesSiteList(), "both wired antennas use the site's list");
            one.put(null, F);
            one.put(null, other);
            one.setBlocked(other, true);
            one.setPassesEverything(false);
            check(helper, two.frequencies().equals(Set.of(F)) && two.blocked().equals(Set.of(other))
                    && !two.passesEverything(), "what one sets, the other has: " + two.frequencies()
                    + " / " + two.blocked());
            long seen = 0;
            java.util.UUID site = one.cabled().siteId();
            for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
                if (antenna.cabled() == null || !antenna.cabled().siteId().equals(site)) continue;
                check(helper, antenna.passes(F) && !antenna.passes(other), "and the relay sees it on both");
                seen++;
            }
            check(helper, seen == 2, "both on the site: " + seen);

            helper.setBlock(cable, Blocks.AIR);
            helper.runAfterDelay(3, () -> {
                check(helper, !one.sharesSiteList(), "cut off, it keeps a list of its own");
                check(helper, one.frequencies().equals(Set.of(F)) && one.blocked().equals(Set.of(other)),
                        "starting as a copy of the site's: " + one.frequencies() + " / " + one.blocked());
                two.removeEntry(F);
                check(helper, one.frequencies().equals(Set.of(F)), "and the site's changes no longer reach it");

                AntennaStore store = AntennaStore.of(helper.getLevel());
                AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
                check(helper, back.save(new CompoundTag(), null).equals(store.save(new CompoundTag(), null)),
                        "the site's list survives a save");
                helper.succeed();
            });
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

    private static Antenna playtestMast(double x, AntennaMode mode, @Nullable UUID site) {
        Antenna mast = new Antenna(UUID.randomUUID(), Level.OVERWORLD, "", mode, new Vec3(x, 64, 0),
                new Vec3(x, 86, 0), 22, Set.of(F), Set.of(), true, Feeder.SHIELDED, null, false, List.of());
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
                playtestMast(0, AntennaMode.LISTENING, one), playtestMast(2, AntennaMode.TRANSMITTING, one),
                playtestMast(1130, AntennaMode.LISTENING, two), playtestMast(1132, AntennaMode.TRANSMITTING, two));
        float there = heard(masts, 0, 1130), back = heard(masts, 1130, 0);
        check(helper, there > 0.5f, "dev1 to dev2 through two split sites: " + there);
        check(helper, back > 0.5f, "and dev2 to dev1: " + back);

        List<Antenna> unwired = List.of(
                playtestMast(0, AntennaMode.LISTENING, null), playtestMast(2, AntennaMode.TRANSMITTING, null),
                playtestMast(1130, AntennaMode.LISTENING, null), playtestMast(1132, AntennaMode.TRANSMITTING, null));
        check(helper, heard(unwired, 0, 1130) == 0f, "with no mainframe the pairs are four lone aerials, and carry nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLoneBareMastPassesNothingOnAndADuplexedOneDoes(GameTestHelper helper) {
        List<Antenna> bare = List.of(playtestMast(0, AntennaMode.RELAYING, null),
                playtestMast(1130, AntennaMode.RELAYING, null));
        check(helper, heard(bare, 0, 1130) == 0f, "one bare aerial cannot hear and talk at once");
        List<Antenna> duplexed = List.of(playtestMast(0, AntennaMode.RELAYING, null).withDuplexer(),
                playtestMast(1130, AntennaMode.ENDPOINT, null));
        check(helper, heard(duplexed, 0, 1130) > 0f, "with a duplexer it can: " + heard(duplexed, 0, 1130));
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void addingARackRebuildsTheNetwork(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 0), touching = new BlockPos(1, 1, 1);
        helper.setBlock(touching, ModBlocks.ANTENNA.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.runAfterDelay(3, () -> {
            AntennaStore store = AntennaStore.of(helper.getLevel());
            long before = store.revision();
            check(helper, !onSite(helper, touching), "no rack, no room");
            racks(helper, cabinet, 1);
            helper.runAfterDelay(3, () -> {
                check(helper, onSite(helper, touching), "a rack and it is in");
                check(helper, store.revision() != before,
                        "and the network is told, or the relay it has built goes on leaving the antenna out");
                long withRack = store.revision();
                helper.setBlock(cabinet.above(), Blocks.AIR);
                helper.runAfterDelay(3, () -> {
                    check(helper, store.revision() != withRack, "taking the rack away is news too");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty")
    public static void theWindowListsEveryAntennaInReachWhateverItsMode(GameTestHelper helper) {
        Antenna listening = playtestMast(0, AntennaMode.LISTENING, null);
        Antenna transmitting = playtestMast(1130, AntennaMode.TRANSMITTING, null);
        Antenna off = playtestMast(1140, AntennaMode.OFF, null);
        Antenna faraway = playtestMast(40_000, AntennaMode.RELAYING, null);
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
    public static void aListenAntennaHandsOnlyToRadiosBesideItWhateverItsPanel(GameTestHelper helper) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        Antenna ar = playtestMast(0, AntennaMode.LISTENING, a)
                .withPanels(List.of(Antenna.Panel.upright(90, 0)));
        Antenna at = playtestMast(2, AntennaMode.TRANSMITTING, null);
        List<Antenna> masts = List.of(ar, at,
                playtestMast(1130, AntennaMode.LISTENING, b), playtestMast(1132, AntennaMode.TRANSMITTING, b));
        check(helper, heard(masts, 0, 1130) == 0f,
                "with site A's transmit aerial left off, A reaches nobody at B, panel or not: " + heard(masts, 0, 1130));
        check(helper, heard(masts, 1130, 0) > 0.5f, "while B still reaches A: " + heard(masts, 1130, 0));
        check(helper, heard(masts, 1130, 200) > 0f, "and a radio a couple of hundred blocks from A hears it too");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anAerialThatCannotTalkServesOnlyTheRadiosBesideIt(GameTestHelper helper) {
        for (AntennaMode mode : List.of(AntennaMode.ENDPOINT, AntennaMode.RELAYING)) {
            List<Antenna> bare = List.of(playtestMast(0, AntennaMode.RELAYING, null).withDuplexer(),
                    playtestMast(1130, mode, null));
            check(helper, heard(bare, 0, 1130) > 0f, mode + ": beside a bare aerial, the radio hears what it hears");
            check(helper, heard(bare, 0, 1700) == 0f,
                    mode + ": but 570 blocks past it, nothing, since a bare aerial cannot talk after it has listened");
            List<Antenna> duplexed = List.of(playtestMast(0, AntennaMode.RELAYING, null).withDuplexer(),
                    playtestMast(1130, mode, null).withDuplexer());
            check(helper, heard(duplexed, 0, 1700) > 0f, mode + ": with a duplexer it can: " + heard(duplexed, 0, 1700));
        }
        helper.succeed();
    }
}
