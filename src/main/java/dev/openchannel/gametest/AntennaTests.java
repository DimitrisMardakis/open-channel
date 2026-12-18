package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.AntennaMode;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.MastLosses;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.world.BlockAnchors;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AntennaTests {
    private static final Frequency F = Frequency.ofHundredths(1234);
    private static final Frequency OTHER = Frequency.ofHundredths(5678);
    private static final SignalModel MODEL =
            SignalModel.forRange(256, SignalModel.DEFAULT_CLEAR_MARGIN_DB);

    private AntennaTests() {}

    private static void check(GameTestHelper helper, boolean ok, String what) {
        if (!ok) helper.fail(what);
    }

    private static boolean near(double a, double b, double slack) {
        return Math.abs(a - b) <= slack;
    }

    private static Antenna mast(double x, int height, Frequency... passes) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(x, 64, 0), height,
                Set.of(passes), false);
    }

    private static List<Antenna> site(double x, int height, Frequency... passes) {
        UUID cabinet = UUID.randomUUID();
        return List.of(
                moded(mast(x, height, passes).cabledTo(cabinet, Feeder.NONE, 0), AntennaMode.LISTENING),
                moded(mast(x, height, passes).cabledTo(cabinet, Feeder.NONE, 0), AntennaMode.TRANSMITTING));
    }

    private static List<Antenna> sites(int height, Frequency pass, double... xs) {
        List<Antenna> out = new ArrayList<>();
        for (double x : xs) out.addAll(site(x, height, pass));
        return out;
    }

    private static List<Antenna> chain(int count, double span, int mast) {
        List<Antenna> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.addAll(site(count == 1 ? 0 : span * i / (count - 1), mast, F));
        }
        return out;
    }

    private static Relay relay(List<Antenna> antennas) {
        return new Relay(antennas, Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS);
    }

    private static float across(List<Antenna> antennas, Relay relay) {
        Vec3 speaker = antennas.get(0).controller();
        Vec3 listener = antennas.get(antennas.size() - 1).controller();
        return relay.bestTo(relay.reachFrom(List.of(speaker), F), listener);
    }

    @GameTest(template = "empty")
    public static void aMastIsWorthSixDbEachTimeItDoubles(GameTestHelper helper) {
        check(helper, near(mast(0, 4).gainDb(), 0, 0.01), "a 4-block mast is the baseline, worth nothing");
        check(helper, near(mast(0, 8).gainDb(), 6.02, 0.01), "8 blocks: 6 dB, " + mast(0, 8).gainDb());
        check(helper, near(mast(0, 16).gainDb(), 12.04, 0.01), "16 blocks: 12 dB");
        check(helper, near(mast(0, 32).gainDb(), 18.06, 0.01), "32 blocks: 18 dB");
        check(helper, near(mast(0, 64).gainDb(), 24.08, 0.01), "64 blocks: 24 dB");
        check(helper, mast(0, 1).gainDb() == 0, "a stub shorter than the baseline is still worth nothing");
        check(helper, mast(0, 20).tip().y == 84, "the signal leaves the top of the mast, not the ground");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoMastsHoldFullQualityAsFarAsTheyShould(GameTestHelper helper) {
        for (int[] pair : new int[][]{{24, 2315}, {32, 4115}, {48, 9260}}) {
            int height = pair[0], reach = pair[1];
            List<Antenna> two = sites(height, F, 0, reach * 0.98);
            Relay relay = relay(two);
            check(helper, across(two, relay) > 0.97f,
                    height + "-block masts still full at " + (int) (reach * 0.98) + ": " + across(two, relay));

            List<Antenna> far = sites(height, F, 0, reach * 1.6);
            float fading = across(far, relay(far));
            check(helper, fading > 0f && fading < 0.95f,
                    height + "-block masts fading by " + (int) (reach * 1.6) + ": " + fading);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sixAntennasCrossTenKilometresAtNinetyPercent(GameTestHelper helper) {
        List<Antenna> six = chain(6, 10_000, 24);
        float whole = across(six, relay(six));
        check(helper, near(whole, 0.90, 0.01), "six 24-block masts over 10 km: " + whole);

        List<Antenna> four = chain(4, 10_000, 32);
        float fewer = across(four, relay(four));
        check(helper, near(fewer, 0.94, 0.01), "four 32-block masts over 10 km: " + fewer);
        check(helper, fewer > whole, "fewer and taller beats more and shorter");

        List<Antenna> eleven = chain(11, 10_000, 24);
        float many = across(eleven, relay(eleven));
        check(helper, many >= whole - 0.001f, "more masts is never worse: " + many + " against " + whole);
        check(helper, near(many, whole, 0.01), "and the spare ones are stepped over, not paid for: " + many);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theHopsAtTheEndsAreFree(GameTestHelper helper) {
        List<Antenna> two = sites(24, F, 0, 1000);
        Relay relay = relay(two);
        float whole = across(two, relay);
        check(helper, near(whole, 0.98, 0.005), "two masts, one hop between them, costs exactly one hop: " + whole);

        List<Antenna> one = List.of(mast(0, 24, F).withDuplexer());
        Relay single = relay(one);
        Vec3 beside = new Vec3(2, 64, 0);
        Vec3 away = new Vec3(300, 64, 0);
        float through = single.bestTo(single.reachFrom(List.of(beside), F), away);
        check(helper, near(through, 1.0, 0.001),
                "one mast between two people near it costs nothing at all: " + through);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anAntennaOnlyPassesWhatItIsSetTo(GameTestHelper helper) {
        List<Antenna> two = sites(24, F, 0, 1000);
        Relay relay = relay(two);
        Vec3 speaker = new Vec3(0, 64, 0), listener = new Vec3(1000, 64, 0);
        check(helper, relay.bestTo(relay.reachFrom(List.of(speaker), F), listener) > 0.9f, "its own frequency goes");
        check(helper, relay.bestTo(relay.reachFrom(List.of(speaker), OTHER), listener) == 0f,
                "a frequency it is not set to does not");

        List<Antenna> anywhere = new ArrayList<>(site(0, 24, F, OTHER));
        UUID cabinet = UUID.randomUUID();
        for (AntennaMode half : List.of(AntennaMode.LISTENING, AntennaMode.TRANSMITTING)) {
            anywhere.add(moded(Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(1000, 64, 0), 24,
                    Set.of(), true).cabledTo(cabinet, Feeder.NONE, 0), half));
        }
        Relay anything = relay(anywhere);
        check(helper, anything.bestTo(anything.reachFrom(List.of(speaker), OTHER), listener) > 0.9f,
                "one set to pass everything passes everything");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLimitOnHopsBinds(GameTestHelper helper) {
        List<Antenna> twelve = chain(12, 11_000, 24);
        float[] got = new float[4];
        int[] limits = {1, 2, 4, 16};
        for (int i = 0; i < limits.length; i++) {
            Relay relay = new Relay(twelve, Level.OVERWORLD, MODEL, PathLosses.NONE,
                    new Relay.Settings(0.02, 0.08, limits[i], 16.0));
            got[i] = across(twelve, relay);
        }
        for (int i = 1; i < got.length; i++) {
            check(helper, got[i] >= got[i - 1] - 1e-6,
                    "allowing more hops is never worse: " + got[i - 1] + " then " + got[i]);
        }
        check(helper, got[3] > got[0] * 4, "and a tight limit really does hurt: "
                + got[0] + " at one hop against " + got[3] + " at sixteen");
        check(helper, got[3] > 0.7f, "sixteen hops cross twelve masts comfortably: " + got[3]);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void groundBetweenMastsCostsTheWholeChain(GameTestHelper helper) {
        List<Antenna> six = chain(6, 10_000, 24);
        float clear = across(six, relay(six));
        PathLosses ridge = (dimension, a, b) -> a.tip().distanceTo(b.tip()) > 100 ? 6f : 0f;
        Relay rough = new Relay(six, Level.OVERWORLD, MODEL, ridge, Relay.Settings.DEFAULTS);
        float over = across(six, rough);
        check(helper, over < clear, "ground in the way costs: " + over + " against " + clear);
        check(helper, near(over, Math.pow(0.85, 5) * Math.pow(0.98, 5), 0.01),
                "and it compounds along the chain: " + over);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anAntennaOutlivesItsChunkBeingUnloaded(GameTestHelper helper) {
        AntennaStore store = new AntennaStore();
        BlockPos far = new BlockPos(120_000, 70, -83_000);
        store.remember(far, "North Ridge", AntennaMode.RELAYING, null, 24, Feeder.NONE, null, false, Set.of(F), false);
        store.remember(new BlockPos(0, 64, 0), "", AntennaMode.RELAYING, null, 48, Feeder.NONE, null, false, Set.of(), true);
        check(helper, store.size() == 2, "two masts written down");

        AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
        check(helper, back.size() == 2, "and both come back from the save file: " + back.size());

        List<Antenna> antennas = back.antennas(helper.getLevel());
        Antenna distant = antennas.stream().filter(a -> a.mastBlocks() == 24).findFirst().orElseThrow();
        check(helper, near(distant.gainDb(), 15.56, 0.01), "with its mast, so with its reach: " + distant.gainDb());
        check(helper, distant.passes(F) && !distant.passes(OTHER), "and the frequencies it was set to");
        check(helper, distant.tip().y == far.getY() + 0.5 + 24, "and the signal still leaves the top of it");

        Antenna open = antennas.stream().filter(a -> a.mastBlocks() == 48).findFirst().orElseThrow();
        check(helper, open.passes(OTHER), "one set to pass everything still does");

        UUID was = distant.id();
        back.remember(far, "North Ridge", AntennaMode.RELAYING, null, 40, Feeder.NONE, null, false, Set.of(F), false);
        Antenna taller = back.antennas(helper.getLevel()).stream()
                .filter(a -> a.mastBlocks() == 40).findFirst().orElseThrow();
        check(helper, taller.id().equals(was), "building a mast taller keeps it the same antenna");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aMastThatWentAwayIsForgottenWhenItsChunkLoads(GameTestHelper helper) {
        AntennaStore store = new AntennaStore();
        BlockPos kept = new BlockPos(5, 70, 5);
        BlockPos shrunk = new BlockPos(9, 70, 9);
        BlockPos gone = new BlockPos(13, 70, 13);
        for (BlockPos at : List.of(kept, shrunk, gone)) {
            store.remember(at, "", AntennaMode.RELAYING, null, 24, Feeder.NONE, null, false, Set.of(F), false);
        }
        check(helper, store.size() == 3, "three to start with");

        store.checkAgain(0, 0, pos -> {
            if (pos.equals(gone)) return null;
            if (pos.equals(shrunk)) return new AntennaStore.Standing(10, Feeder.NONE);
            return new AntennaStore.Standing(24, Feeder.NONE);
        });
        check(helper, store.size() == 2, "the one that went away is dropped: " + store.size());
        check(helper, !store.positions().contains(gone), "and it is the right one");
        Antenna shorter = store.antennas(helper.getLevel()).stream()
                .filter(a -> a.mastBlocks() == 10).findFirst().orElseThrow();
        check(helper, shorter.gainDb() < 8.0, "and a shortened mast is worth less: " + shorter.gainDb());

        store.checkAgain(99, 99, pos -> null);
        check(helper, store.size() == 2, "a chunk with none of ours in it changes nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void radiosOutOfRangeHearEachOtherThroughTheMasts(GameTestHelper helper) {
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        RadioDevice hers = new RadioDevice(UUID.randomUUID(), alice, Level.OVERWORLD, new Vec3(0, 64, 0), F,
                true, true);
        RadioDevice his = new RadioDevice(UUID.randomUUID(), bob, Level.OVERWORLD, new Vec3(4000, 64, 0), F,
                true, true);
        Snapshot bare = Snapshot.of(List.of(hers, his), List.of(), MODEL);
        check(helper, bare.linksOf(alice).isEmpty(), "four kilometres apart, nothing gets through on its own");

        List<Antenna> masts = sites(32, F, 0, 2000, 4000);
        Snapshot relayed = bare.withRelays(Map.of(Level.OVERWORLD, relay(masts)));
        List<RadioNetwork.Link> links = relayed.linksOf(alice);
        check(helper, links.size() == 1, "with masts between them, he hears her: " + links.size());
        check(helper, near(links.get(0).quality(), 0.98, 0.01),
                "one hop is enough, so 2% once: " + links.get(0).quality());
        check(helper, links.get(0).receiver().holder().equals(bob), "and it is him hearing it");

        List<Antenna> shorter = sites(24, F, 0, 2000, 4000);
        Snapshot twoHops = bare.withRelays(Map.of(Level.OVERWORLD, relay(shorter)));
        float through = twoHops.linksOf(alice).get(0).quality();
        check(helper, near(through, 0.96, 0.01), "two hops of 24-block masts: " + through);

        RadioDevice afar = new RadioDevice(UUID.randomUUID(), bob, Level.OVERWORLD, new Vec3(20_000, 64, 0), F,
                true, true);
        Snapshot wide = Snapshot.of(List.of(hers, afar), List.of(), MODEL);
        List<Antenna> joined = sites(32, F, 0, 10_000, 20_000);
        check(helper, !wide.withRelays(Map.of(Level.OVERWORLD, relay(joined))).linksOf(alice).isEmpty(),
                "with the middle mast carrying her frequency they are joined");
        List<Antenna> wrong = new ArrayList<>(site(0, 32, F));
        wrong.addAll(site(10_000, 32, OTHER));
        wrong.addAll(site(20_000, 32, F));
        check(helper, wide.withRelays(Map.of(Level.OVERWORLD, relay(wrong))).linksOf(alice).isEmpty(),
                "and set to another frequency it breaks the chain entirely");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRadioUnderCoverPaysToReachTheMast(GameTestHelper helper) {
        List<Antenna> two = sites(32, F, 0, 2000);
        Relay relay = relay(two);
        Vec3 by = new Vec3(0, 70, 0), far = new Vec3(2000, 70, 0);

        float open = relay.bestTo(relay.reachFrom(List.of(by), F, 0f), far, 0f);
        check(helper, open > 0.9f, "in the open it gets across: " + open);

        float buried = relay.bestTo(relay.reachFrom(List.of(by), F, 12f), far, 0f);
        check(helper, buried < open, "under cover less of it reaches the mast: " + buried + " vs " + open);

        float bothBuried = relay.bestTo(relay.reachFrom(List.of(by), F, 12f), far, 12f);
        check(helper, bothBuried < buried,
                "and the listener pays for its own cover too: " + bothBuried + " vs " + buried);

        check(helper, relay.bestTo(relay.reachFrom(List.of(by), F, 500f), far, 0f) == 0f,
                "buried deeply enough, the masts cannot help at all");
        helper.succeed();
    }

    private static Antenna moded(Antenna antenna, AntennaMode mode) {
        return new Antenna(antenna.id(), antenna.dimension(), antenna.name(), mode, antenna.controller(),
                antenna.tip(), antenna.mastBlocks(), antenna.frequencies(), antenna.blocked(),
                antenna.passesEverything(),
                antenna.feeder(), antenna.cabled(), antenna.duplexed(), antenna.panels());
    }

    @GameTest(template = "empty")
    public static void whatAnAntennaIsSetToDecidesWhatItCarries(GameTestHelper helper) {
        Antenna middle = mast(10_000, 32, F);
        Vec3 by = new Vec3(0, 70, 0), far = new Vec3(20_000, 70, 0);

        for (AntennaMode cannot : List.of(AntennaMode.OFF, AntennaMode.ENDPOINT, AntennaMode.LISTENING,
                AntennaMode.TRANSMITTING, AntennaMode.RELAYING)) {
            check(helper, !relay(between(moded(middle, cannot))).routeTo(List.of(by), F, far).carries(),
                    "one bare mast set to " + cannot + " joins nothing");
        }
        check(helper, relay(between(middle.withDuplexer())).routeTo(List.of(by), F, far).carries(),
                "and with a duplexer at its foot the same mast joins the two ends");

        Vec3 beside = new Vec3(10_000, 70, 0);
        Relay local = relay(List.of(moded(middle, AntennaMode.ENDPOINT)));
        check(helper, local.bestTo(local.reachFrom(List.of(beside), F), beside) > 0f,
                "an endpoint still serves the radios around it");
        Relay post = relay(List.of(moded(middle, AntennaMode.LISTENING)));
        check(helper, post.reachFrom(List.of(beside), F)[0] > 0f,
                "a listening post does hear a radio beside it: an aerial cannot tell a handheld from a mast");
        Relay talker = relay(List.of(moded(middle, AntennaMode.TRANSMITTING)));
        check(helper, talker.reachFrom(List.of(beside), F)[0] == 0f,
                "a transmit-only aerial hears nothing at all, which is what lets a site relay");
        Relay dead = relay(List.of(moded(middle, AntennaMode.OFF)));
        check(helper, dead.bestTo(dead.reachFrom(List.of(beside), F), beside) == 0f,
                "and one switched off does nothing for anybody");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void thereAreThreeWaysToBuildARelayAndTheyAreNotEqual(GameTestHelper helper) {
        int hops = 5, span = 10_000, height = 24;

        List<Antenna> bare = new ArrayList<>();
        List<Antenna> filtered = new ArrayList<>();
        for (int i = 0; i <= hops; i++) {
            Antenna one = mast((double) span * i / hops, height, F);
            bare.add(one);
            filtered.add(one.withDuplexer());
        }
        List<Antenna> split = chain(hops + 1, span, height);

        float nothing = across(bare, relay(bare));
        float onOneAerial = across(filtered, relay(filtered));
        float apart = across(split, relay(split));
        helper.getLevel().getServer().sendSystemMessage(net.minecraft.network.chat.Component.literal(
                "Three ways to relay over " + span + " blocks on " + height + "-block masts: bare " + nothing
                        + ", duplexed " + onOneAerial + ", split sites " + apart));

        check(helper, nothing == 0f, "six bare masts carry nothing at all: " + nothing);
        check(helper, near(apart, Math.pow(0.98, hops), 0.02), "six split sites, 2% a hop: " + apart);
        check(helper, onOneAerial > 0.2f && onOneAerial < 0.4f,
                "the same six with duplexers, spaced for masts that do not have them: " + onOneAerial);
        check(helper, apart - onOneAerial > 0.5f, "which is not a small difference: " + (apart - onOneAerial));

        List<Antenna> closer = new ArrayList<>();
        int needed = 7;
        for (int i = 0; i <= needed; i++) closer.add(mast((double) span * i / needed, height, F).withDuplexer());
        float properly = across(closer, relay(closer));
        helper.getLevel().getServer().sendSystemMessage(net.minecraft.network.chat.Component.literal(
                "Eight duplexed masts spaced to suit them: " + properly + " against six split sites at " + apart));
        check(helper, near(properly, Math.pow(0.92, needed), 0.02),
                "eight duplexed masts, 8% across seven hops: " + properly);
        check(helper, properly > onOneAerial, "closer together it works far better: " + properly);
        check(helper, apart > properly + 0.2f,
                "and two fewer masts kept apart still beat it: " + apart + " against " + properly);

        Antenna plain = mast(0, 32, F), withFilters = mast(0, 32, F).withDuplexer();
        double lost = plain.gainDb() - withFilters.gainDb();
        check(helper, near(lost, Antenna.DUPLEXER_DB, 0.001), "a duplexer costs " + lost + " dB of gain each end");
        check(helper, near(Math.pow(10, -2 * Antenna.DUPLEXER_DB / 20), 0.708, 0.001),
                "so a duplexed pair reaches 70.8% as far as a split one");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noMastIsTallEnoughToRelayOnOneBareAerial(GameTestHelper helper) {
        for (int height : new int[]{24, 64, 128, AntennaMast.MOST_BLOCKS}) {
            List<Antenna> three = List.of(mast(0, height, F), mast(4000, height, F), mast(8000, height, F));
            int touched = relay(three).routeTo(List.of(new Vec3(0, 70, 0)), F, new Vec3(8000, 70, 0))
                    .through().size();
            check(helper, touched <= 1, height + "-block bare masts: a voice touches " + touched + " of them");
        }
        helper.succeed();
    }

    private static List<Antenna> between(Antenna middle) {
        List<Antenna> out = new ArrayList<>(site(0, 32, F));
        out.add(middle);
        out.addAll(site(20_000, 32, F));
        return out;
    }

    @GameTest(template = "empty")
    public static void theRouteTakenIsReportedBack(GameTestHelper helper) {
        List<Antenna> three = sites(24, F, 0, 2000, 4000);
        Relay relay = relay(three);
        Relay.Route route = relay.routeTo(List.of(new Vec3(0, 70, 0)), F, new Vec3(4000, 70, 0));

        check(helper, route.carries(), "it gets there");
        check(helper, route.through().size() == 5, "through five aerials: " + route.through().size());
        check(helper, route.through().get(0).controller().x == 0, "starting at the near one");
        check(helper, route.through().get(4).controller().x == 4000, "and ending at the far one");
        check(helper, near(route.quality(), relay.bestTo(relay.reachFrom(List.of(new Vec3(0, 70, 0)), F),
                new Vec3(4000, 70, 0)), 0.0001), "and saying the same as the chain itself does");

        check(helper, !relay.routeTo(List.of(new Vec3(0, 70, 0)), OTHER, new Vec3(4000, 70, 0)).carries(),
                "a frequency none of them pass goes nowhere");
        helper.succeed();
    }

    private static final BlockLoss MATERIALS = new BlockLoss(BlockLoss.Materials.DEFAULTS);
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private static BlockSource ground(int top) {
        return new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                return y < surface(x, z) ? STONE : BlockSource.AIR;
            }

            @Override
            public int surface(int x, int z) {
                return x > 700 && x < 800 ? top : 64;
            }
        };
    }

    private static int look(MastLosses losses, List<Antenna> masts, BlockSource blocks) {
        return losses.update(Level.OVERWORLD, masts, MODEL, blocks, MATERIALS, PathLossCache.Settings.DEFAULTS,
                new BuildingTrace.Budget(Integer.MAX_VALUE));
    }

    @GameTest(template = "empty")
    public static void groundUnderAHopIsTracedOnceAndKept(GameTestHelper helper) {
        List<Antenna> two = List.of(mast(0, 24, F), mast(1500, 24, F));
        MastLosses ground = new MastLosses();
        BlockSource ridge = ground(140);
        check(helper, ground.lossDb(Level.OVERWORLD, two.get(0), two.get(1)) == 0f,
                "nothing traced yet, so the hop flies in open air");

        check(helper, look(ground, two, ridge) == 1, "one pair worth looking at, so one traced");
        float cost = ground.lossDb(Level.OVERWORLD, two.get(0), two.get(1));
        check(helper, cost > 10f, "the ridge between them costs the hop plenty: " + cost + " dB");
        check(helper, ground.drainChanged(Level.OVERWORLD).equals(java.util.Set.of(two.get(0).id(), two.get(1).id())),
                "and the chain is told both masts' hops changed");
        check(helper, ground.drainChanged(Level.OVERWORLD).isEmpty(), "told once");

        check(helper, look(ground, two, ridge) == 0, "asking again traces nothing at all");

        double near = PathLossCache.Settings.DEFAULTS.fanBlocks() + 1;
        ground.blockChanged(750, 120, 0, near);
        check(helper, look(ground, two, ridge) == 1, "a block changing under the hop puts it back on the list");

        ground.blockChanged(750, 120, 4000, near);
        check(helper, look(ground, two, ridge) == 0, "one nowhere near the hop does not");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRidgeCostsAHopAndFlatGroundDoesNot(GameTestHelper helper) {
        List<Antenna> two = sites(24, F, 0, 1500);
        MastLosses flat = new MastLosses(), hilly = new MastLosses();
        look(flat, two, ground(64));
        look(hilly, two, ground(140));

        float open = flat.lossDb(Level.OVERWORLD, two.get(0), two.get(3));
        float over = hilly.lossDb(Level.OVERWORLD, two.get(0), two.get(3));
        check(helper, open < 1f, "twenty-four blocks of mast clears flat ground outright: " + open + " dB");
        check(helper, over > open + 5f, "a ridge well above the line does not: " + over + " dB");

        Relay clear = new Relay(two, Level.OVERWORLD, MODEL, flat, Relay.Settings.DEFAULTS);
        Relay blocked = new Relay(two, Level.OVERWORLD, MODEL, hilly, Relay.Settings.DEFAULTS);
        Vec3 by = new Vec3(0, 70, 0), at = new Vec3(1500, 70, 0);
        float through = clear.bestTo(clear.reachFrom(List.of(by), F), at);
        float stopped = blocked.bestTo(blocked.reachFrom(List.of(by), F), at);
        check(helper, through > stopped, "so the chain carries less over the ridge: " + through + " vs " + stopped);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void hopsAlreadyDeadAreNeverTraced(GameTestHelper helper) {
        List<Antenna> apart = List.of(mast(0, 24, F), mast(50_000, 24, F));
        MastLosses ground = new MastLosses();
        check(helper, look(ground, apart, ground(64)) == 0,
                "fifty kilometres apart, so there is nothing clear ground could do about it");
        check(helper, ground.size() == 0, "and nothing is remembered about a pair that cannot matter");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void anAntennaAboardSomethingMovingGoesWithIt(GameTestHelper helper) {
        BlockPos foot = new BlockPos(1, 1, 1);
        putUp(helper, foot, 8);
        BlockPos absolute = helper.absolutePos(foot);
        try {
            Vec3 shift = new Vec3(1000, 0, 0);
            BlockAnchors.install((level, at) -> at.getCenter().add(shift));
            Antenna moved = standingAt(helper, foot, shift);
            check(helper, moved != null, "the antenna is still there, somewhere else");
            UUID which = moved.id();
            check(helper, near(moved.controller().x, absolute.getX() + 0.5 + 1000, 0.001),
                    "its foot moved with the ship: " + moved.controller().x);
            check(helper, near(moved.tip().y - moved.controller().y, 8, 0.001),
                    "and it is still eight blocks tall");

            BlockAnchors.install((level, at) -> new Vec3(at.getY() + 0.5, at.getX() + 0.5, at.getZ() + 0.5));
            Antenna rolled = byId(helper, which);
            check(helper, rolled != null, "still found after being tipped over");
            check(helper, near(rolled.tip().x - rolled.controller().x, 8, 0.001),
                    "tipped over, the mast runs along x: " + (rolled.tip().x - rolled.controller().x));
            check(helper, near(rolled.tip().y, rolled.controller().y, 0.001), "and no longer upwards at all");
            check(helper, near(rolled.gainDb(), moved.gainDb(), 0.001), "worth the same lying down");

            BlockAnchors.install((level, at) -> null);
            check(helper, AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()).isEmpty(),
                    "an antenna that cannot be placed is left out");
        } finally {
            BlockAnchors.reset();
        }
        check(helper, standingAt(helper, foot) != null, "and it is back where it was once the anchor is");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aMovedMastOnlyRedoesItsOwnHops(GameTestHelper helper) {
        java.util.Random random = new java.util.Random(7);
        List<Antenna> was = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Antenna one = mast(random.nextDouble() * 6000, 16 + random.nextInt(24), F);
            was.add(i % 5 == 0 ? one.cabledTo(new UUID(0, i / 10), Feeder.NONE, 0) : one);
        }
        Relay.Settings how = Relay.Settings.DEFAULTS;
        Relay before = new Relay(was, Level.OVERWORLD, MODEL, PathLosses.NONE, how);
        check(helper, before.updated(was, java.util.Set.of()) == before, "nothing moved, the same network");

        List<Antenna> now = new java.util.ArrayList<>(was);
        for (int k : new int[]{3, 17}) {
            Antenna old = was.get(k);
            now.set(k, Antenna.upright(old.id(), Level.OVERWORLD, old.controller().add(900, 30, 400), old.mastBlocks(),
                    Set.of(F), false));
        }
        Relay partly = before.updated(now, java.util.Set.of());
        Relay whole = new Relay(now, Level.OVERWORLD, MODEL, PathLosses.NONE, how);
        check(helper, partly != null && partly != before, "two masts flew off, so the network changes");
        for (Antenna a : now) {
            check(helper, partly.neighbours(a.id()).equals(whole.neighbours(a.id())),
                    "and it is exactly what a full rebuild gives, for " + a.id());
        }

        List<Antenna> recabled = new java.util.ArrayList<>(now);
        recabled.set(1, now.get(1).cabledTo(UUID.randomUUID(), Feeder.NONE, 0));
        check(helper, partly.updated(recabled, java.util.Set.of()) == null, "a new landline means a full rebuild");
        check(helper, partly.updated(now.subList(0, 39), java.util.Set.of()) == null, "and so does a mast less");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aShipsAntennaIsFoundAndReachedWhereTheShipIs(GameTestHelper helper) {
        BlockPos stored = new BlockPos(1, 1, 1);
        putUp(helper, stored, 6);
        BlockPos absolute = helper.absolutePos(stored);
        Vec3 shift = new Vec3(3000, 40, -2000);
        Vec3 flying = absolute.getCenter().add(shift);
        Vec3 besideShip = flying.add(3, 0, 0), besideStore = absolute.getCenter().add(0, 0, 2);
        try {
            BlockAnchors.install((level, at) -> at.getCenter().add(shift));
            AntennaStore store = AntennaStore.of(helper.getLevel());
            check(helper, absolute.equals(store.nearestTo(helper.getLevel(), flying, 1.0)),
                    "looking where the ship really is finds the antenna stored far away");
            check(helper, store.nearestTo(helper.getLevel(), absolute.getCenter(), 1.0) == null,
                    "and nothing is left standing where it was stored");
            check(helper, BlockAnchors.within(helper.getLevel(), besideShip, absolute, 8),
                    "someone beside the ship can work its antenna");
            check(helper, !BlockAnchors.within(helper.getLevel(), besideStore, absolute, 8),
                    "and someone beside where it is stored cannot");

            BlockAnchors.install((level, at) -> null);
            check(helper, !BlockAnchors.within(helper.getLevel(), besideShip, absolute, 8),
                    "nor can anyone while the ship is not loaded");
        } finally {
            BlockAnchors.reset();
        }
        check(helper, BlockAnchors.within(helper.getLevel(), besideStore, absolute, 8),
                "with no ship at all, reach is measured as it always was");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aChainIsKeptUntilAMastReallyMoves(GameTestHelper helper) {
        List<Antenna> was = List.of(mast(0, 24, F), mast(2000, 24, F));
        Relay.Settings how = Relay.Settings.DEFAULTS;
        check(helper, Relay.stillDescribes(was, was, how), "nothing moved, nothing to do");

        List<Antenna> nudged = List.of(shifted(was.get(0), 4), was.get(1));
        check(helper, Relay.stillDescribes(was, nudged, how),
                "four blocks against a two-kilometre hop is not worth the arithmetic");

        List<Antenna> gone = List.of(shifted(was.get(0), 40), was.get(1));
        check(helper, !Relay.stillDescribes(was, gone, how), "forty blocks is, so the chain is built again");

        check(helper, !Relay.stillDescribes(was, List.of(was.get(0)), how), "a mast coming down counts too");
        check(helper, !Relay.stillDescribes(was, List.of(mast(0, 24, F), mast(2000, 24, F)), how),
                "and so does a different antenna standing in its place");
        helper.succeed();
    }

    private static Antenna shifted(Antenna antenna, double east) {
        return new Antenna(antenna.id(), antenna.dimension(), antenna.name(), antenna.mode(),
                antenna.controller().add(east, 0, 0),
                antenna.tip().add(east, 0, 0), antenna.mastBlocks(), antenna.frequencies(), antenna.blocked(),
                antenna.passesEverything(), antenna.feeder(), antenna.cabled(), antenna.duplexed(), antenna.panels());
    }

    @Nullable
    private static Antenna byId(GameTestHelper helper, UUID id) {
        for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
            if (antenna.id().equals(id)) return antenna;
        }
        return null;
    }

    @Nullable
    private static Antenna standingAt(GameTestHelper helper, BlockPos relative) {
        return standingAt(helper, relative, Vec3.ZERO);
    }

    @Nullable
    private static Antenna standingAt(GameTestHelper helper, BlockPos relative, Vec3 shift) {
        Vec3 want = Vec3.atCenterOf(helper.absolutePos(relative)).add(shift);
        for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
            if (antenna.controller().distanceToSqr(want) < 1.0e-6) return antenna;
        }
        return null;
    }

    private static final BlockPos ABOVE_THE_FRAME = new BlockPos(1, 5, 1);

    private static void putUp(GameTestHelper helper, BlockPos foot, int mast) {
        putUp(helper, foot, mast, ModBlocks.ANTENNA_MAST.get());
    }

    private static void putUp(GameTestHelper helper, BlockPos foot, int mast, net.minecraft.world.level.block.Block of) {
        helper.setBlock(foot, ModBlocks.ANTENNA.get());
        for (int i = 1; i <= mast; i++) helper.setBlock(foot.above(i), of);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aMastPutUpIsCountedAndWrittenDown(GameTestHelper helper) {
        BlockPos foot = new BlockPos(1, 1, 1);
        putUp(helper, foot, 5);
        helper.runAfterDelay(2, () -> {
            Antenna antenna = standingAt(helper, foot);
            check(helper, antenna != null, "the antenna is in the store");
            check(helper, antenna.mastBlocks() == 5, "five blocks of mast: " + antenna.mastBlocks());
            check(helper, antenna.feeder() == Feeder.THIN, "plain mast is thin cable: " + antenna.feeder());
            check(helper, near(antenna.gainDb(), Antenna.gainOf(5) - Feeder.THIN.lossDb(5), 0.001),
                    "worth what five blocks on thin cable are worth: " + antenna.gainDb());
            check(helper, antenna.tip().y > antenna.controller().y + 4.9,
                    "and the signal leaves the top of it, not the ground");
            check(helper, antenna.passesEverything(), "a new antenna passes what it hears until told otherwise");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void breakingAMastBlockShortensIt(GameTestHelper helper) {
        BlockPos foot = new BlockPos(2, 1, 2);
        putUp(helper, foot, 6);
        helper.runAfterDelay(2, () -> {
            check(helper, standingAt(helper, foot).mastBlocks() == 6, "six to start with");
            helper.setBlock(foot.above(4), Blocks.AIR);
            helper.runAfterDelay(2, () -> {
                Antenna shorter = standingAt(helper, foot);
                check(helper, shorter != null && shorter.mastBlocks() == 3,
                        "the mast is now three blocks, not six: " + (shorter == null ? "gone" : shorter.mastBlocks()));
                check(helper, shorter.gainDb() < Antenna.gainOf(6), "and worth less than it was");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void takingTheControllerAwayForgetsIt(GameTestHelper helper) {
        BlockPos foot = new BlockPos(3, 1, 3);
        putUp(helper, foot, 4);
        helper.runAfterDelay(2, () -> {
            check(helper, standingAt(helper, foot) != null, "up it goes");
            helper.setBlock(foot, Blocks.AIR);
            helper.runAfterDelay(2, () -> {
                check(helper, standingAt(helper, foot) == null, "and off the list it comes");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMastOutgrowsItsStaysAndStopsCounting(GameTestHelper helper) {
        BlockPos foot = ABOVE_THE_FRAME;
        putUp(helper, foot, AntennaMast.FREE_RISE + 8);
        helper.runAfterDelay(2, () -> {
            Antenna antenna = standingAt(helper, foot);
            check(helper, antenna != null, "the antenna is in the store");
            check(helper, antenna.mastBlocks() == AntennaMast.FREE_RISE,
                    "a needle counts only as far as it is held up: " + antenna.mastBlocks());
            AntennaMast.Measure mast = AntennaMast.measure(helper.getLevel(), helper.absolutePos(foot));
            check(helper, mast.standing() == AntennaMast.FREE_RISE + 8,
                    "all of it is standing there: " + mast.standing());
            check(helper, !mast.held(), "and the window has something to say about it");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStayCarriesTheMastHigher(GameTestHelper helper) {
        BlockPos foot = ABOVE_THE_FRAME;
        int tall = AntennaMast.FREE_RISE + 8;
        putUp(helper, foot, tall);
        helper.runAfterDelay(2, () -> {
            check(helper, standingAt(helper, foot).mastBlocks() == AntennaMast.FREE_RISE, "short to start with");
            helper.setBlock(foot.above(AntennaMast.FREE_RISE).east(), Blocks.STONE);
            helper.runAfterDelay(2, () -> {
                Antenna stayed = standingAt(helper, foot);
                check(helper, stayed != null && stayed.mastBlocks() == tall,
                        "stayed at the top of its free rise, the whole mast counts: "
                                + (stayed == null ? "gone" : stayed.mastBlocks()));
                check(helper, AntennaMast.measure(helper.getLevel(), helper.absolutePos(foot)).held(),
                        "and nothing is standing there for nothing");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aColumnOfMastBesideItStaysNothing(GameTestHelper helper) {
        BlockPos foot = ABOVE_THE_FRAME;
        putUp(helper, foot, AntennaMast.FREE_RISE + 8);
        helper.runAfterDelay(2, () -> {
            for (int i = AntennaMast.FREE_RISE - 2; i <= AntennaMast.FREE_RISE + 2; i++) {
                helper.setBlock(foot.above(i).east(), ModBlocks.ANTENNA_MAST.get());
            }
            helper.runAfterDelay(2, () -> {
                Antenna antenna = standingAt(helper, foot);
                check(helper, antenna != null && antenna.mastBlocks() == AntennaMast.FREE_RISE,
                        "mast braces no mast: " + (antenna == null ? "gone" : antenna.mastBlocks()));
                helper.succeed();
            });
        });
    }

    public static final double MOST_A_HOP_MAY_REACH = SignalModel.MOST_A_HOP_MAY_REACH;

    @GameTest(template = "empty")
    public static void noMastAnyoneCanBuildOutreachesTheWorld(GameTestHelper helper) {
        SignalModel signal = SignalModel.forRange(256, 12);
        double furthest = 0, strongest = 0;
        String build = "nothing";
        for (Feeder feeder : Feeder.values()) {
            for (int mast = 0; mast <= AntennaMast.MOST_BLOCKS; mast++) {
                if (feeder == Feeder.NONE && mast > 0) continue;
                Antenna antenna = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, mast, Set.of(F),
                        true, feeder);
                double reach = antenna.fullQualityBlocks(signal);
                strongest = Math.max(strongest, antenna.gainDb());
                if (reach > furthest) {
                    furthest = reach;
                    build = mast + " blocks on " + feeder;
                }
            }
        }
        double ceilingPerEnd = (20 * Math.log10(MOST_A_HOP_MAY_REACH) - signal.transmitPowerDb()
                + signal.clearMarginDb()) / 2;
        double spare = ceilingPerEnd - strongest;
        OpenChannel.LOGGER.info("Gain budget: the furthest a hop can be built to reach is {} blocks ({}), against "
                        + "a world {} across, leaving {} dB an end for anything added later",
                Math.round(furthest), build, Math.round(MOST_A_HOP_MAY_REACH), round(spare));
        check(helper, furthest <= MOST_A_HOP_MAY_REACH,
                "the best build reaches " + Math.round(furthest) + " blocks (" + build + "), past the "
                        + Math.round(MOST_A_HOP_MAY_REACH) + " the world is across");
        check(helper, spare > 0, "and there is budget left for panels and the backpack: " + round(spare) + " dB");

        check(helper, AntennaMast.measure(helper.getLevel(), helper.absolutePos(ABOVE_THE_FRAME)).feeder()
                == Feeder.NONE, "a controller with nothing on it has no feeder");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cableTakesBackSomeOfWhatHeightBought(GameTestHelper helper) {
        Antenna thin = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 24,
                Set.of(F), true, Feeder.THIN);
        check(helper, near(thin.grossGainDb(), 15.563, 0.01), "the height is worth 15.6 dB: " + thin.grossGainDb());
        check(helper, near(thin.feedlineDb(), 6.504, 0.01), "the cable costs 6.5 of it: " + thin.feedlineDb());
        check(helper, near(thin.gainDb(), 9.059, 0.01), "leaving 9.1 dB: " + thin.gainDb());

        Antenna hardline = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 24,
                Set.of(F), true, Feeder.HARDLINE);
        check(helper, hardline.gainDb() > thin.gainDb(), "better cable is worth more at the same height");
        check(helper, Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 24,
                Set.of(F), true).gainDb() > hardline.gainDb(), "and no feeder at all is worth more still");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aMastPastItsBestGetsWorseTheTallerItIs(GameTestHelper helper) {
        check(helper, Feeder.THIN.bestMastBlocks() == 32, "thin cable is at its best at 32 blocks");
        check(helper, Feeder.SHIELDED.bestMastBlocks() == 64, "shielded at 64: every grade doubles the last");
        check(helper, Feeder.HARDLINE.bestMastBlocks() == 128, "hardline at 128, which is inside what a mast may be");
        for (Feeder feeder : Feeder.values()) {
            if (feeder == Feeder.NONE) continue;
            check(helper, feeder.bestMastBlocks() <= AntennaMast.MOST_BLOCKS,
                    feeder + " peaks at " + feeder.bestMastBlocks() + ", past the " + AntennaMast.MOST_BLOCKS
                            + " blocks a mast may be, so building taller would only ever help");
        }

        int best = Feeder.THIN.bestMastBlocks();
        double atBest = gainOn(best), shorter = gainOn(best - 12), taller = gainOn(best + 24);
        check(helper, atBest > shorter && atBest > taller,
                "and it is a peak: " + shorter + " then " + atBest + " then " + taller);
        check(helper, Math.abs(gainOn(105)) < 0.2, "105 blocks of it is worth nothing: " + gainOn(105));
        check(helper, gainOn(160) < -10, "and past that it is worse than no mast at all: " + gainOn(160));
        check(helper, atBest - gainOn(20) < 1.0 && atBest - gainOn(49) < 1.0,
                "the peak is a broad one, so nobody has to do arithmetic to build well: 20 costs "
                        + round(atBest - gainOn(20)) + " dB and 49 costs " + round(atBest - gainOn(49)));
        helper.succeed();
    }

    private static String whatStays(GameTestHelper helper, BlockPos foot) {
        StringBuilder found = new StringBuilder();
        for (int up = 1; up <= 24; up++) {
            BlockPos at = helper.absolutePos(foot.above(up));
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos beside = at.relative(side);
                net.minecraft.world.level.block.state.BlockState state = helper.getLevel().getBlockState(beside);
                if (state.isAir() || state.getBlock() instanceof dev.openchannel.block.MastBlock) continue;
                if (state.isFaceSturdy(helper.getLevel(), beside, side.getOpposite())) {
                    found.append(" [").append(up).append(' ').append(side).append(' ')
                            .append(state.getBlock().getName().getString()).append(" at ").append(beside).append(']');
                }
            }
        }
        return found.isEmpty() ? "nothing" : found.toString();
    }

    private static String round(double db) {
        return String.format(java.util.Locale.ROOT, "%.2f", db);
    }

    private static double gainOn(int mastBlocks) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, mastBlocks, Set.of(F), true,
                Feeder.THIN).gainDb();
    }

    @GameTest(template = "empty")
    public static void betterCableCarriesAPairFurther(GameTestHelper helper) {
        SignalModel signal = SignalModel.forRange(256, 12);
        double thin = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 24, Set.of(F), true,
                Feeder.THIN).fullQualityBlocks(signal);
        double hardline = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 24, Set.of(F), true,
                Feeder.HARDLINE).fullQualityBlocks(signal);
        OpenChannel.LOGGER.info("A pair of 24-block masts holds full quality to {} blocks on thin cable and {} on "
                + "hardline", Math.round(thin), Math.round(hardline));
        check(helper, Math.abs(thin - 518) < 10, "thin cable: about 518 blocks, " + Math.round(thin));
        check(helper, Math.abs(hardline - 1590) < 15, "hardline: about 1,590 blocks, " + Math.round(hardline));
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aRunIsOnlyAsGoodAsItsWorstCable(GameTestHelper helper) {
        BlockPos foot = ABOVE_THE_FRAME;
        putUp(helper, foot, AntennaMast.FREE_RISE, ModBlocks.HARDLINE_MAST.get());
        helper.runAfterDelay(2, () -> {
            check(helper, AntennaMast.measure(helper.getLevel(), helper.absolutePos(foot)).feeder()
                    == Feeder.HARDLINE, "all hardline to start with");
            helper.setBlock(foot.above(8), ModBlocks.ANTENNA_MAST.get());
            helper.runAfterDelay(2, () -> {
                check(helper, AntennaMast.measure(helper.getLevel(), helper.absolutePos(foot)).feeder()
                        == Feeder.THIN, "and one thin section spoils the whole run");
                Antenna antenna = standingAt(helper, foot);
                check(helper, antenna != null && antenna.feeder() == Feeder.THIN,
                        "which is what gets written down");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void cableAboveTheLastStayIsNotChargedFor(GameTestHelper helper) {
        BlockPos foot = ABOVE_THE_FRAME;
        putUp(helper, foot, AntennaMast.FREE_RISE, ModBlocks.HARDLINE_MAST.get());
        for (int i = AntennaMast.FREE_RISE + 1; i <= AntennaMast.FREE_RISE + 6; i++) {
            helper.setBlock(foot.above(i), ModBlocks.ANTENNA_MAST.get());
        }
        helper.runAfterDelay(2, () -> {
            AntennaMast.Measure mast = AntennaMast.measure(helper.getLevel(), helper.absolutePos(foot));
            check(helper, mast.counted() == AntennaMast.FREE_RISE,
                    "counted to the free rise: " + mast.counted() + ", stayed by " + whatStays(helper, foot));
            check(helper, mast.standing() == AntennaMast.FREE_RISE + 6, "standing higher: " + mast.standing());
            check(helper, mast.feeder() == Feeder.HARDLINE,
                    "and the thin blocks above it are charged for nothing: " + mast.feeder());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void mastOnItsOwnIsNotAnAntenna(GameTestHelper helper) {
        BlockPos loose = new BlockPos(4, 1, 4);
        for (int i = 0; i < 4; i++) helper.setBlock(loose.above(i), ModBlocks.ANTENNA_MAST.get());
        helper.runAfterDelay(2, () -> {
            check(helper, standingAt(helper, loose) == null, "a bare stack of mast is not an antenna");
            check(helper, AntennaMast.controllerBelow(helper.getLevel(), helper.absolutePos(loose.above(3))) == null,
                    "and it has no controller to report to");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void noAntennasRelayNothing(GameTestHelper helper) {
        Relay empty = relay(List.of());
        check(helper, empty.isEmpty(), "no antennas");
        check(helper, empty.bestTo(empty.reachFrom(List.of(Vec3.ZERO), F), new Vec3(10, 0, 0)) == 0f,
                "and nothing gets relayed");
        helper.succeed();
    }
}
